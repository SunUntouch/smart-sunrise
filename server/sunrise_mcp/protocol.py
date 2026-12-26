"""Command and result format of the remote control protocol (``docs/remote-protocol.md``).

The server checks every command it builds against the same rules as the app, so that a bug on the server side
ends as an error here instead of a ``refused: invalid`` on the phone.
"""

import json
import re

#: Time to live of a command in milliseconds.
TTL_MS = 90_000

#: Group of each operation (1 read, 2 switch, 3 edit, 4 running alarm).
OP_GROUPS = {
    "state.snapshot": 1,
    "command.status": 1,
    "alarm.enable": 2,
    "alarm.disable": 2,
    "alarm.skip_next": 2,
    "alarm.cancel_skip": 2,
    "alarm.create": 3,
    "alarm.update": 3,
    "alarm.delete": 3,
    "run.snooze": 4,
    "run.end_light": 4,
    "run.stop": 4,
}

#: Status values the app sets.
APP_STATUSES = frozenset({"done", "refused", "waiting_for_phone", "task_on_phone", "failed"})
#: Status values only the server sets.
SERVER_STATUSES = frozenset({"not_reached", "expired"})
#: Final status values of a command answered by the app.
FINAL_APP_STATUSES = frozenset({"done", "refused", "task_on_phone", "failed"})

#: Every ``reason`` of a refused command.
REASONS = frozenset({
    "invalid", "clock_skew", "expired", "replay", "group_disabled", "rate_limited", "unknown_alarm", "locked",
    "not_running", "run_passed", "cannot_snooze", "rejected", "approval_timeout", "unknown_command",
    "one_time", "alarm_off", "already_snoozing", "no_light",
})

_ALARM_ID_ONLY = {"alarm.enable", "alarm.disable", "alarm.skip_next", "alarm.cancel_skip", "alarm.delete",
                  "run.snooze", "run.end_light", "run.stop"}
_EDIT_FIELDS = ("time", "days", "name", "light", "leadMinutes")
_TIME_RE = re.compile(r"([01][0-9]|2[0-3]):[0-5][0-9]")
_DATE_RE = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}")
#: Half of a surrogate pair (a broken emoji). JSON can carry it as an escape, UTF-8 cannot, so it can never be sent.
_LONE_SURROGATE_RE = re.compile("[\ud800-\udfff]")
#: Latest time (year 2999) that every platform can turn into a local date.
_MAX_EPOCH_MS = 32_500_000_000_000


class ProtocolError(ValueError):
    """A command, result or snapshot breaks the contract."""


def is_changing(op):
    """Return whether ``op`` changes something on the phone (groups 2 to 4), which counts for the rate limit."""
    return OP_GROUPS[op] >= 2


def _is_int(value):
    return isinstance(value, int) and not isinstance(value, bool)


def is_sendable_text(value):
    """Return whether the string ``value`` can be written as UTF-8, which half of an emoji cannot."""
    return _LONE_SURROGATE_RE.search(value) is None


def _check_text(value, what):
    if not isinstance(value, str) or not is_sendable_text(value):
        raise ProtocolError(f"{what} must be a string of whole characters")


def _check_epoch_ms(value, what):
    if not _is_int(value) or not 0 <= value <= _MAX_EPOCH_MS:
        raise ProtocolError(f"{what} must be epoch milliseconds")


def _check_id_string(value, what):
    if not isinstance(value, str) or not 1 <= len(value) <= 64:
        raise ProtocolError(f"{what} must be a string of 1 to 64 characters")
    _check_text(value, what)


def _check_field(key, value):
    if key == "alarmId":
        if not _is_int(value) or value <= 0:
            raise ProtocolError("alarmId must be an integer > 0")
    elif key == "commandId":
        _check_id_string(value, "commandId")
    elif key == "time":
        if not isinstance(value, str) or not _TIME_RE.fullmatch(value):
            raise ProtocolError("time must be HH:MM")
    elif key == "days":
        if (not isinstance(value, list) or not all(_is_int(d) and 1 <= d <= 7 for d in value)
                or len(set(value)) != len(value)):
            raise ProtocolError("days must be distinct integers 1 to 7")
    elif key == "name":
        if not isinstance(value, str) or len(value) > 100:
            raise ProtocolError("name must be a string of at most 100 characters")
        _check_text(value, "name")
    elif key == "light":
        if not isinstance(value, bool):
            raise ProtocolError("light must be a boolean")
    elif key == "leadMinutes":
        if not _is_int(value) or not 0 <= value <= 120:
            raise ProtocolError("leadMinutes must be an integer 0 to 120")


def validate_args(op, args):
    """Check the arguments of ``op``; raise :class:`ProtocolError` when they break the contract."""
    if op not in OP_GROUPS:
        raise ProtocolError(f"unknown op {op!r}")
    if not isinstance(args, dict):
        raise ProtocolError("args must be an object")
    if op == "state.snapshot":
        allowed, required = set(), set()
    elif op == "command.status":
        allowed, required = {"commandId"}, {"commandId"}
    elif op in _ALARM_ID_ONLY:
        allowed, required = {"alarmId"}, {"alarmId"}
    elif op == "alarm.create":
        allowed, required = set(_EDIT_FIELDS), {"time"}
    else:  # alarm.update
        allowed, required = {"alarmId", *_EDIT_FIELDS}, {"alarmId"}
    unknown = set(args) - allowed
    if unknown:
        raise ProtocolError(f"unknown args {sorted(unknown)}")
    missing = required - set(args)
    if missing:
        raise ProtocolError(f"missing args {sorted(missing)}")
    if op == "alarm.update" and not any(k in args for k in _EDIT_FIELDS):
        raise ProtocolError("alarm.update needs at least one field to change")
    for key, value in args.items():
        _check_field(key, value)


def validate_command(cmd):
    """Check a parsed command object; raise :class:`ProtocolError` when the app would refuse it as ``invalid``."""
    if not isinstance(cmd, dict):
        raise ProtocolError("command must be an object")
    _check_id_string(cmd.get("id"), "id")
    op = cmd.get("op")
    if not isinstance(op, str) or op not in OP_GROUPS:
        raise ProtocolError("unknown op")
    validate_args(op, cmd.get("args", {}))
    issued, expires = cmd.get("issuedAt"), cmd.get("expiresAt")
    if not _is_int(issued) or not _is_int(expires):
        raise ProtocolError("issuedAt and expiresAt must be integers")
    if not issued < expires <= issued + TTL_MS:
        raise ProtocolError("expiresAt must lie after issuedAt, at most 90 s")
    _check_id_string(cmd.get("client"), "client")


def parse_command(text):
    """Parse and check a command JSON text; raise :class:`ProtocolError` for broken JSON too."""
    try:
        cmd = json.loads(text)
    except ValueError as exc:
        raise ProtocolError("not JSON") from exc
    validate_command(cmd)
    return cmd


def make_command(command_id, op, args, issued_at, client):
    """Build a checked command that expires :data:`TTL_MS` after ``issued_at`` (epoch milliseconds)."""
    cmd = {
        "id": command_id,
        "op": op,
        "args": dict(args),
        "issuedAt": issued_at,
        "expiresAt": issued_at + TTL_MS,
        "client": client,
    }
    validate_command(cmd)
    return cmd


def _check_snapshot_alarm(alarm):
    if not isinstance(alarm, dict):
        raise ProtocolError("snapshot.alarms must be a list of objects")
    for key in ("id", "leadMinutes"):
        if not _is_int(alarm.get(key)):
            raise ProtocolError(f"alarm {key} must be an integer")
    for key in ("enabled", "light"):
        if not isinstance(alarm.get(key), bool):
            raise ProtocolError(f"alarm {key} must be a boolean")
    _check_text(alarm.get("name"), "alarm name")
    if not isinstance(alarm.get("time"), str) or not _TIME_RE.fullmatch(alarm["time"]):
        raise ProtocolError("alarm time must be HH:MM")
    days = alarm.get("days")
    if not isinstance(days, list) or not all(_is_int(d) and 1 <= d <= 7 for d in days):
        raise ProtocolError("alarm days must be integers 1 to 7")
    skipped = alarm.get("skippedDate")
    if skipped is not None and not (isinstance(skipped, str) and _DATE_RE.fullmatch(skipped)):
        raise ProtocolError("alarm skippedDate must be null or YYYY-MM-DD")
    if alarm.get("lock") is not None:
        _check_text(alarm["lock"], "alarm lock")
    next_run = alarm.get("nextRun")
    if next_run is not None:
        if not isinstance(next_run, dict):
            raise ProtocolError("nextRun must be null or hold alarmTime")
        _check_epoch_ms(next_run.get("alarmTime"), "nextRun.alarmTime")
        if next_run.get("lightStart") is not None:
            _check_epoch_ms(next_run["lightStart"], "nextRun.lightStart")


def validate_snapshot(snap):
    """Check every field of a snapshot that a tool shows; raise :class:`ProtocolError` when one breaks the contract.

    Unknown fields and unknown values of ``lock`` and ``phase`` pass, so that a newer app can add some.
    """
    if not isinstance(snap, dict):
        raise ProtocolError("snapshot must be an object")
    if not isinstance(snap.get("alarms"), list):
        raise ProtocolError("snapshot.alarms must be a list of objects")
    for alarm in snap["alarms"]:
        _check_snapshot_alarm(alarm)
    run = snap.get("run")
    if run is not None:
        if not isinstance(run, dict):
            raise ProtocolError("snapshot.run must be an object or null")
        for key in ("alarmId", "snoozeCount"):
            if not _is_int(run.get(key)):
                raise ProtocolError(f"run.{key} must be an integer")
        _check_text(run.get("phase"), "run.phase")
        if run.get("snoozeUntil") is not None:
            _check_epoch_ms(run["snoozeUntil"], "run.snoozeUntil")
        if not isinstance(run.get("taskRequired"), bool):
            raise ProtocolError("run.taskRequired must be a boolean")
    _check_epoch_ms(snap.get("takenAt"), "snapshot.takenAt")


def _check_status_reason(status, reason, statuses):
    if not isinstance(status, str) or status not in statuses:
        raise ProtocolError(f"unknown status {status!r}")
    if status == "refused":
        if not isinstance(reason, str) or reason not in REASONS:
            raise ProtocolError(f"unknown reason {reason!r}")
    elif reason is not None:
        raise ProtocolError("reason must be null unless refused")


def validate_result(res):
    """Check a result the bridge posts: five keys, status and reason by the contract, snapshot and outcome."""
    if not isinstance(res, dict):
        raise ProtocolError("result must be an object")
    keys = {"id", "status", "reason", "snapshot", "outcome"}
    if set(res) != keys:
        raise ProtocolError("result must have exactly the keys id, status, reason, snapshot, outcome")
    if not isinstance(res["id"], str) or len(res["id"]) > 64:
        raise ProtocolError("result id must be a string")
    _check_status_reason(res["status"], res["reason"], APP_STATUSES)
    if res["snapshot"] is not None:
        validate_snapshot(res["snapshot"])
    outcome = res["outcome"]
    if outcome is not None:
        if res["status"] != "done":
            raise ProtocolError("outcome only on done")
        if not isinstance(outcome, dict) or set(outcome) != {"commandId", "status", "reason", "at"}:
            raise ProtocolError("outcome must have commandId, status, reason, at")
        _check_id_string(outcome["commandId"], "outcome.commandId")
        _check_status_reason(outcome["status"], outcome["reason"], APP_STATUSES)
        _check_epoch_ms(outcome["at"], "outcome.at")
