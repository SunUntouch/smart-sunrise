"""Command queue between the MCP tools and the bridge, with snapshot cache, rate limit and delete codes.

Life of a command::

    pending --(bridge fetches)--> delivered --(result)--> done | refused | task_on_phone | failed
       |                                    \\--(result)--> waiting_for_phone --(second result)--> done | refused | ...
       \\--(TTL passed, never fetched)--> not_reached (bridge not seen) | expired (bridge polled, backlog)

Nothing is ever retried. A delivered command without a result and a waiting command without news stay as they are
and are reported as "outcome unknown". A ``command.status`` question can still bring the outcome of both from the log of
the phone.
"""

import json
import logging
import secrets
import threading
import time

from . import protocol

log = logging.getLogger(__name__)

#: How long a command may wait for a tap on the phone (contract), plus a buffer for the follow-up question.
WAITING_LIMIT_MS = 10 * 60_000 + 2 * 60_000
#: After this time past ``expiresAt`` a delivered command without a result counts as "outcome unknown".
DELIVERED_LIMIT_MS = 30_000
#: How long a delete code is valid.
DELETE_CODE_TTL_MS = 2 * 60_000
#: Records kept in memory at most (oldest go first, but never an open one). The rate limits and the times after which a
#: command is given up keep the open ones far below this.
MAX_RECORDS = 1000

#: How far ahead of the server clock a snapshot may be taken (contract, like ``clock_skew`` in the app).
MAX_AHEAD_MS = 120_000

OPEN_STATUSES = frozenset({"pending", "delivered"})


def system_clock_ms():
    """Return the wall clock in epoch milliseconds."""
    return int(time.time() * 1000)


def _is_sendable(command):
    """Return whether ``command`` can be written as the body of ``GET /bridge/next``."""
    try:
        json.dumps(command, ensure_ascii=False).encode()
    except (TypeError, ValueError, RecursionError):
        return False
    return True


class QueueError(Exception):
    """A request to the queue cannot be served; ``code`` is a short machine-readable cause."""

    def __init__(self, code, message):
        super().__init__(message)
        self.code = code


class CommandRecord:
    """Server-side state of one command: the command itself plus status, reason, history and the answer."""

    def __init__(self, command):
        self.command = command
        self.status = "pending"
        self.reason = None
        self.snapshot = None
        self.outcome = None
        #: The phone was asked about this delivered command and does not know it.
        self.unknown_on_phone = False
        #: The final status came from the log of the phone, and the result itself may still turn up.
        self.settled_by_outcome = False
        self.history = [(command["issuedAt"], "pending", None)]

    @property
    def id(self):
        """The command ID."""
        return self.command["id"]

    @property
    def op(self):
        """The operation."""
        return self.command["op"]

    def set_status(self, at, status, reason=None):
        """Move to ``status`` and note it in the history."""
        self.status, self.reason = status, reason
        self.history.append((at, status, reason))


class CommandQueue:
    """Thread-safe queue of commands for the phone.

    :param clock: function returning epoch milliseconds, injectable for tests.
    :param id_factory: function returning a new command ID, injectable for tests.
    :param rate_limit: changing commands allowed in ``rate_window_ms``, all clients together.
    :param read_limit: reading commands allowed in ``rate_window_ms`` for each client.
    """

    def __init__(self, clock=system_clock_ms, id_factory=None, rate_limit=20, rate_window_ms=3_600_000,
                 read_limit=60):
        self.clock = clock
        self.id_factory = id_factory or (lambda: "s-" + secrets.token_hex(8))
        self.rate_limit = rate_limit
        self.rate_window_ms = rate_window_ms
        self.read_limit = read_limit
        self._records = {}
        self._changing_times = []
        self._reading_times = {}
        self._delete_codes = {}
        self._bridge_seen_at = None
        self._snapshot = None
        self._pairing = None
        self._cond = threading.Condition()

    # -- commands ------------------------------------------------------------------------------------------------

    def enqueue(self, op, args, client):
        """Queue a command for ``client`` and return its record.

        A changing command over the rate limit is not queued: its record is ``refused`` with ``rate_limited``.
        A reading command over the limit of ``client`` raises :class:`QueueError` (``read_limited``): nobody asked for
        a change, so there is nothing to keep a record of. See :meth:`ask` for reading.
        Raises :class:`protocol.ProtocolError` for arguments that break the contract.
        """
        with self._cond:
            now = self.clock()
            cmd = protocol.make_command(self.id_factory(), op, args, now, client)
            record = CommandRecord(cmd)
            if protocol.is_changing(op):
                self._changing_times = [t for t in self._changing_times if t > now - self.rate_window_ms]
                if len(self._changing_times) >= self.rate_limit:
                    record.set_status(now, "refused", "rate_limited")
                else:
                    self._changing_times.append(now)
            else:
                times = self._recent_reads(client, now)
                if len(times) >= self.read_limit:
                    raise QueueError("read_limited", "too many reading commands in the last hour")
                times.append(now)
            self._store(record, now)
            return record

    def _recent_reads(self, client, now):
        times = [t for t in self._reading_times.get(client, ()) if t > now - self.rate_window_ms]
        self._reading_times[client] = times
        return times

    def ask(self, op, args, client):
        """Queue the reading command ``op``, or share the same question when one is still open, also of another client.

        Returns the record and whether it is a new one. A shared question does not count for the limit; over the limit
        :class:`QueueError` (``read_limited``) is raised.
        """
        with self._cond:
            record = self._open_question(op, args)
            return (record, False) if record else (self.enqueue(op, args, client), True)

    def next_read_at(self, client):
        """Return when ``client`` may queue a reading command again (now, if it may already)."""
        with self._cond:
            now = self.clock()
            times = self._recent_reads(client, now)
            return now if len(times) < self.read_limit else times[-self.read_limit] + self.rate_window_ms

    def _store(self, record, now):
        self._records[record.id] = record
        surplus = len(self._records) - MAX_RECORDS
        if surplus > 0:
            self._expire(now)
            closed = [r.id for r in self._records.values() if r is not record and not self._is_open(r, now)]
            for key in closed[:surplus]:
                del self._records[key]

    def _is_open(self, record, now):
        """Return whether news about ``record`` can still come: not fetched, or an answer or a tap is not overdue."""
        return (record.status in OPEN_STATUSES or record.status == "waiting_for_phone") \
            and not self.outcome_unknown(record, now)

    def _expire(self, now):
        for record in self._records.values():
            if record.status == "pending" and record.command["expiresAt"] <= now:
                seen = self._bridge_seen_at is not None and self._bridge_seen_at >= record.command["issuedAt"]
                record.set_status(record.command["expiresAt"], "expired" if seen else "not_reached")

    def next_for_bridge(self):
        """Hand the oldest pending command to the bridge and mark it ``delivered``; ``None`` when there is none.

        Changing commands go first, so that reading never makes one wait until it expires.
        A command that cannot be written as JSON never leaves the server, so it ends as ``refused`` / ``invalid``
        instead of counting as delivered. The checks in ``enqueue`` should not let one in.
        """
        with self._cond:
            now = self.clock()
            self._bridge_seen_at = now
            self._expire(now)
            pending = [r for r in self._records.values() if r.status == "pending"]
            for record in sorted(pending, key=lambda r: not protocol.is_changing(r.op)):  # keeps the order within both
                self._cond.notify_all()
                if not _is_sendable(record.command):
                    log.error("command %s cannot be sent, refused", record.id)
                    record.set_status(now, "refused", "invalid")
                    continue
                record.set_status(now, "delivered")
                return dict(record.command)
            return None

    def accept_result(self, result):
        """Take a result from the bridge and return the record it belongs to.

        A delivered command takes any result. A ``waiting_for_phone`` command takes a second result with its
        final status (a repeated ``waiting_for_phone`` changes nothing). A ``command.status`` answer carries its
        ``outcome`` over to the command it asks about, see :meth:`_take_outcome`. The first result that comes after such
        an outcome is taken without an error, but only its snapshot counts: the log of the phone knows better than a
        result that was late, which may be an older step or a ``failed`` of the bridge.
        Raises :class:`protocol.ProtocolError` or :class:`QueueError` (``unknown`` / ``conflict``).
        """
        protocol.validate_result(result)
        with self._cond:
            now = self.clock()
            record = self._records.get(result["id"])
            if record is None:
                raise QueueError("unknown", "no command with this id")
            snapshot = result["snapshot"]
            if snapshot is not None and not self._update_snapshot(snapshot, now):
                snapshot = None
            if record.status == "delivered":
                record.set_status(now, result["status"], result["reason"])
                record.snapshot, record.outcome = snapshot, result["outcome"]
                record.unknown_on_phone = False
            elif record.status == "waiting_for_phone":
                if result["status"] != "waiting_for_phone":
                    record.set_status(now, result["status"], result["reason"])
                    record.snapshot = snapshot or record.snapshot
            elif record.settled_by_outcome:
                record.settled_by_outcome = False
            else:
                raise QueueError("conflict", f"command is {record.status}, no result expected")
            if record.op == "command.status":
                self._take_outcome(record.command["args"]["commandId"], result)
            self._cond.notify_all()
            return record

    def _take_outcome(self, command_id, answer):
        """Carry the ``answer`` to a question about ``command_id`` over to that command.

        A delivered command, whose result got lost, takes any outcome, a waiting one only a final one. When the phone
        does not know a delivered command, that is noted; its status stays, as nobody knows the outcome.
        """
        target, outcome = self._records.get(command_id), answer["outcome"]
        if target is None:
            return
        if outcome is None:
            if answer["reason"] == "unknown_command" and target.status == "delivered":
                target.unknown_on_phone = True
        elif outcome["commandId"] == command_id:
            final = outcome["status"] in protocol.FINAL_APP_STATUSES
            if target.status == "delivered" or (target.status == "waiting_for_phone" and final):
                target.set_status(outcome["at"], outcome["status"], outcome["reason"])
                target.settled_by_outcome = final

    def get(self, command_id):
        """Return the record of ``command_id`` or ``None``."""
        with self._cond:
            self._expire(self.clock())
            return self._records.get(command_id)

    def records_since(self, since_ms):
        """Return the records issued at or after ``since_ms``, newest first."""
        with self._cond:
            self._expire(self.clock())
            found = [r for r in self._records.values() if r.command["issuedAt"] >= since_ms]
            return sorted(found, key=lambda r: r.command["issuedAt"], reverse=True)

    def open_status_question(self, command_id):
        """Return an open ``command.status`` record about ``command_id``, or ``None``."""
        with self._cond:
            return self._open_question("command.status", {"commandId": command_id})

    def _open_question(self, op, args):
        """Return the same command without an answer yet, or ``None``. One whose answer is overdue does not count."""
        now = self.clock()
        self._expire(now)
        return next((r for r in self._records.values() if r.op == op and r.command["args"] == args
                     and r.status in OPEN_STATUSES and self._is_open(r, now)), None)

    def outcome_unknown(self, record, now=None):
        """Return whether ``record`` waits for news that is overdue (it stays as it is, nothing is retried)."""
        now = self.clock() if now is None else now
        if record.status == "waiting_for_phone":
            since = next(at for at, status, _ in reversed(record.history) if status == "waiting_for_phone")
            return now > since + WAITING_LIMIT_MS
        if record.status == "delivered":
            return record.unknown_on_phone or now > record.command["expiresAt"] + DELIVERED_LIMIT_MS
        return False

    def wait_settled(self, command_id, timeout_s):
        """Block up to ``timeout_s`` seconds (real time) until the command left ``pending``/``delivered``."""
        deadline = time.monotonic() + timeout_s
        with self._cond:
            record = self._records.get(command_id)  # held on to, as others may push it out once it is settled
            while True:
                self._expire(self.clock())
                if record is None or record.status not in OPEN_STATUSES:
                    return record
                left = deadline - time.monotonic()
                if left <= 0:
                    return record
                self._cond.wait(min(left, 1.0))

    # -- snapshot cache ------------------------------------------------------------------------------------------

    def _update_snapshot(self, snapshot, now):
        """Cache ``snapshot`` unless it is older than the cached one. Return ``False`` for one from the future: it
        comes from a wrong clock, so nothing in it can be trusted to be new, and it would block all later ones."""
        taken = snapshot["takenAt"]
        if taken > now + MAX_AHEAD_MS:
            log.warning("snapshot taken %s s ahead of the server clock ignored", (taken - now) // 1000)
            return False
        # A cached snapshot that lies ahead of the clock was taken by a clock that has been set back since: it does
        # not block one with a proper time.
        cached = self._snapshot["takenAt"] if self._snapshot else None
        if cached is None or taken >= cached or taken <= now < cached:
            self._snapshot = snapshot
        return True

    def set_pairing(self, device_hash):
        """Note the current pairing; a new one drops the cached snapshot, which came from the phone paired before.

        ``pair`` runs in a process of its own and only writes the token file, so the HTTP side calls this with the
        content of the file on every request. ``None`` (no file, not readable) changes nothing.
        """
        with self._cond:
            if device_hash is not None and device_hash != self._pairing:
                if self._snapshot is not None:
                    log.info("new pairing, cached snapshot dropped")
                self._pairing, self._snapshot = device_hash, None

    def put_snapshot(self, snapshot):
        """Store a snapshot the bridge sent unasked (one older than the cache or from the future is ignored)."""
        protocol.validate_snapshot(snapshot)
        with self._cond:
            self._update_snapshot(snapshot, self.clock())

    @property
    def snapshot(self):
        """The newest snapshot or ``None``."""
        with self._cond:
            return self._snapshot

    # -- delete codes --------------------------------------------------------------------------------------------

    def new_delete_code(self, alarm_id, client):
        """Return a one-time code that confirms deleting ``alarm_id`` within two minutes."""
        with self._cond:
            now = self.clock()
            self._delete_codes = {c: v for c, v in self._delete_codes.items() if v[2] > now}
            while True:
                code = f"{secrets.randbelow(1_000_000):06d}"
                if code not in self._delete_codes:
                    break
            self._delete_codes[code] = (alarm_id, client, now + DELETE_CODE_TTL_MS)
            return code

    def take_delete_code(self, code, client):
        """Use up ``code`` and return its alarm ID; raise :class:`QueueError` when it is unknown or expired."""
        with self._cond:
            entry = self._delete_codes.pop(code, None) if isinstance(code, str) else None
            if entry is None or entry[1] != client:
                if entry is not None:
                    self._delete_codes[code] = entry
                raise QueueError("unknown", "unknown or already used code")
            if entry[2] <= self.clock():
                raise QueueError("expired", "code expired")
            return entry[0]
