"""Command queue between the MCP tools and the bridge, with snapshot cache, rate limit and delete codes.

Life of a command::

    pending --(bridge fetches)--> delivered --(result)--> done | refused | task_on_phone | failed
       |                                    \\--(result)--> waiting_for_phone --(second result)--> done | refused | ...
       \\--(TTL passed, never fetched)--> not_reached (bridge not seen) | expired (bridge polled, backlog)

Nothing is ever retried. A delivered command without a result and a waiting command without news stay as they are
and are reported as "outcome unknown".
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
#: Records kept in memory at most (oldest go first).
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
    :param rate_limit: changing commands allowed in ``rate_window_ms``.
    """

    def __init__(self, clock=system_clock_ms, id_factory=None, rate_limit=20, rate_window_ms=3_600_000):
        self.clock = clock
        self.id_factory = id_factory or (lambda: "s-" + secrets.token_hex(8))
        self.rate_limit = rate_limit
        self.rate_window_ms = rate_window_ms
        self._records = {}
        self._changing_times = []
        self._delete_codes = {}
        self._bridge_seen_at = None
        self._snapshot = None
        self._pairing = None
        self._cond = threading.Condition()

    # -- commands ------------------------------------------------------------------------------------------------

    def enqueue(self, op, args, client):
        """Queue a command for ``client`` and return its record.

        A changing command over the rate limit is not queued: its record is ``refused`` with ``rate_limited``.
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
            self._store(record)
            return record

    def _store(self, record):
        self._records[record.id] = record
        if len(self._records) > MAX_RECORDS:
            for key in list(self._records)[: len(self._records) - MAX_RECORDS]:
                del self._records[key]

    def _expire(self, now):
        for record in self._records.values():
            if record.status == "pending" and record.command["expiresAt"] <= now:
                seen = self._bridge_seen_at is not None and self._bridge_seen_at >= record.command["issuedAt"]
                record.set_status(record.command["expiresAt"], "expired" if seen else "not_reached")

    def next_for_bridge(self):
        """Hand the oldest pending command to the bridge and mark it ``delivered``; ``None`` when there is none.

        A command that cannot be written as JSON never leaves the server, so it ends as ``refused`` / ``invalid``
        instead of counting as delivered. The checks in ``enqueue`` should not let one in.
        """
        with self._cond:
            now = self.clock()
            self._bridge_seen_at = now
            self._expire(now)
            for record in self._records.values():
                if record.status == "pending":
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
        final status (a repeated ``waiting_for_phone`` changes nothing). A done ``command.status`` answer carries
        its ``outcome`` over to the waiting command it asks about. Raises :class:`protocol.ProtocolError` or
        :class:`QueueError` (``unknown`` / ``conflict``).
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
            elif record.status == "waiting_for_phone":
                if result["status"] != "waiting_for_phone":
                    record.set_status(now, result["status"], result["reason"])
                    record.snapshot = snapshot or record.snapshot
            else:
                raise QueueError("conflict", f"command is {record.status}, no result expected")
            outcome = result["outcome"]
            if record.op == "command.status" and outcome is not None:
                target = self._records.get(outcome["commandId"])
                if (target is not None and target.status == "waiting_for_phone"
                        and outcome["status"] in protocol.FINAL_APP_STATUSES):
                    target.set_status(outcome["at"], outcome["status"], outcome["reason"])
            self._cond.notify_all()
            return record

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
        """Return a pending or delivered ``command.status`` record about ``command_id``, or ``None``."""
        with self._cond:
            self._expire(self.clock())
            for record in self._records.values():
                if (record.op == "command.status" and record.status in OPEN_STATUSES
                        and record.command["args"].get("commandId") == command_id):
                    return record
            return None

    def outcome_unknown(self, record):
        """Return whether ``record`` waits for news that is overdue (it stays as it is, nothing is retried)."""
        now = self.clock()
        if record.status == "waiting_for_phone":
            since = next(at for at, status, _ in reversed(record.history) if status == "waiting_for_phone")
            return now > since + WAITING_LIMIT_MS
        if record.status == "delivered":
            return now > record.command["expiresAt"] + DELIVERED_LIMIT_MS
        return False

    def wait_settled(self, command_id, timeout_s):
        """Block up to ``timeout_s`` seconds (real time) until the command left ``pending``/``delivered``."""
        deadline = time.monotonic() + timeout_s
        with self._cond:
            while True:
                self._expire(self.clock())
                record = self._records.get(command_id)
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
