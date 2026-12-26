"""The MCP tools (German names, as the user talks to the agent in German) and their texts.

Each tool belongs to a group (1 read, 2 switch, 3 edit, 4 running alarm). A client sees and calls only the tools of
its groups (:data:`auth.CLIENT_GROUPS`).
"""

import datetime
import logging
import re
import threading
import time

from . import auth, protocol
from .commands import QueueError

log = logging.getLogger(__name__)

GUARDRAILS = (
    " Geländer: Ein abschwächender Befehl (aus, aussetzen, löschen, spätere oder mehr als 2 h frühere Zeit, "
    "weniger Tage) wartet bis zu 10 min auf ein Tippen am Handy (Status waiting_for_phone), wenn der nächste Lauf im "
    "Schutzfenster liegt (am Handy eingestellt, Standard 12 h); ebenso aus, aussetzen und löschen, während der Wecker "
    "läuft, und stoppen während des Lichts. Bis dahin ist nichts geändert. Jede Änderung lässt sich am Handy "
    "rückgängig machen (bis zum nächsten Lauf, höchstens 24 h, und nur solange der Wecker seitdem nicht wieder geändert "
    "wurde). Höchstens 20 ändernde Befehle pro Stunde. "
    "Bei not_reached oder expired hat sich am Handy nichts geändert. Nichts wird automatisch wiederholt. "
    "Berichte den Status ehrlich: nur done heißt ausgeführt."
)

STATUS_TEXT = {
    "pending": "wartet darauf, dass das Handy ihn abholt",
    "delivered": "vom Handy abgeholt, noch kein Ergebnis",
    "done": "ausgeführt",
    "refused": "abgelehnt, am Handy hat sich nichts geändert",
    "waiting_for_phone": "wartet bis zu 10 min auf ein Tippen am Handy (Schutzfenster), noch nichts geändert",
    "task_on_phone": "Aufgabe am Handy angefordert, der Wecker klingelt, bis sie gelöst ist",
    "failed": "Fehler in der App, der Wecker bleibt, wie er war",
    "not_reached": "Handy nicht erreicht, am Handy hat sich nichts geändert",
    "expired": "abgelaufen, bevor das Handy ihn abgeholt hat, am Handy hat sich nichts geändert",
}

REASON_TEXT = {
    "invalid": "ungültiger Befehl, nichts geändert",
    "clock_skew": "Uhr von Server oder Handy falsch, nichts geändert",
    "expired": "kam beim Handy schon abgelaufen an, nichts geändert",
    "replay": "Befehls-ID schon gesehen, nichts geändert",
    "group_disabled": "diese Gruppe ist am Handy ausgeschaltet, nichts geändert",
    "rate_limited": "mehr als 20 ändernde Befehle in der letzten Stunde, nichts geändert",
    "unknown_alarm": "kein Wecker mit dieser ID, nichts geändert",
    "locked": "der Wecker ist gesperrt, von außen ist nur Lesen erlaubt, nichts geändert",
    "not_running": "dieser Wecker läuft gerade nicht, nichts geändert",
    "run_passed": "der gemeinte Lauf ist schon vorbei, nichts ausgesetzt; vor einem neuen Befehl beim "
                  "Menschen nachfragen",
    "alarm_off": "dieser Wecker ist ausgeschaltet, es gibt keinen Lauf zum Aussetzen, nichts geändert; mehr ist nicht "
                 "zu tun, damit er still bleibt",
    "one_time": "einmaliger Wecker ohne weiteren Lauf, nichts geändert; soll er nicht klingeln, stattdessen "
                "wecker_ausschalten nehmen",
    "cannot_snooze": "dieser Wecker kann nicht (mehr) schlummern oder klingelt noch nicht",
    "already_snoozing": "dieser Wecker schlummert schon, die Schlummerzeit wird nicht verlängert, nichts geändert; "
                        "laufstatus zeigt, bis wann er schlummert",
    "no_light": "gerade ist kein Licht dieses Weckers an, nichts geändert; soll der Wecker selbst verstummen, "
                "schlummern oder stoppen nehmen",
    "rejected": "am Handy abgelehnt, nichts geändert",
    "approval_timeout": "niemand hat am Handy getippt, nichts geändert",
    "unknown_command": "das Handy kennt den Befehl nicht, nach dem gefragt wurde: nicht ausgeführt oder nicht mehr im "
                       "Protokoll des Handys",
}

UNKNOWN_WAITING = ("wartet, Ausgang unbekannt: keine Nachricht vom Handy nach 10 min. Wird nie automatisch "
                   "wiederholt, bitte am Handy nachsehen")
UNKNOWN_DELIVERED = ("vom Handy abgeholt, aber kein Ergebnis gekommen: Ausgang unbekannt, vielleicht ist er ausgeführt. "
                     "Wird nie automatisch wiederholt; nicht noch einmal stellen, sondern mit befehl_status beim Handy "
                     "nachfragen oder am Handy nachsehen")
UNKNOWN_ON_PHONE = ("vom Handy abgeholt, aber kein Ergebnis gekommen, und das Handy kennt den Befehl nicht: nicht "
                    "ausgeführt oder nicht mehr im Protokoll des Handys. Ausgang bleibt unbekannt. Wird nie automatisch wiederholt; "
                    "vor einem neuen Befehl mit wecker_liste frisch=true oder am Handy nachsehen")

WEEKDAYS = ["Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"]

_ALARM_ID = {"type": "integer", "minimum": 1, "description": "ID des Weckers (aus wecker_liste)"}
_EDIT_PROPS = {
    "uhrzeit": {"type": "string", "pattern": "^([01][0-9]|2[0-3]):[0-5][0-9]$", "description": "Weckzeit HH:MM"},
    "tage": {"type": "array", "items": {"type": "integer", "minimum": 1, "maximum": 7}, "uniqueItems": True,
             "description": "Wochentage, Montag = 1; leer = einmalig"},
    "name": {"type": "string", "maxLength": 100},
    "licht": {"type": "boolean", "description": "Bildschirmlicht vor dem Wecker"},
    "vorlauf_min": {"type": "integer", "minimum": 0, "maximum": 120, "description": "Minuten Licht vor dem Wecker"},
}
_EDIT_MAP = {"uhrzeit": "time", "tage": "days", "name": "name", "licht": "light", "vorlauf_min": "leadMinutes"}


def _schema(props=None, required=()):
    return {"type": "object", "properties": props or {}, "required": list(required), "additionalProperties": False}


_TYPE_TEXT = {"integer": "eine ganze Zahl", "number": "eine Zahl", "string": "ein Text", "boolean": "true oder false",
              "array": "eine Liste"}
_PYTHON_TYPES = {"integer": int, "number": (int, float), "string": str, "boolean": bool, "array": list}


def check_schema(name, value, schema):
    """Check ``value`` against the parts of JSON Schema the tools use; raise :class:`ToolError` naming ``name``."""
    kind = schema["type"]
    if not isinstance(value, _PYTHON_TYPES[kind]) or (isinstance(value, bool) and kind != "boolean"):
        raise ToolError(f"{name} muss {_TYPE_TEXT[kind]} sein.")
    if kind in ("integer", "number"):
        low, high = schema.get("minimum"), schema.get("maximum")
        if low is not None and not value >= low:
            raise ToolError(f"{name} muss mindestens {low} sein.")
        if high is not None and not value <= high:
            raise ToolError(f"{name} darf höchstens {high} sein.")
    elif kind == "string":
        if not protocol.is_sendable_text(value):
            raise ToolError(f"{name} enthält ein halbes Zeichen (kaputtes Emoji).")
        if len(value) > schema.get("maxLength", len(value)):
            raise ToolError(f"{name} darf höchstens {schema['maxLength']} Zeichen lang sein.")
        if "pattern" in schema and not re.fullmatch(schema["pattern"], value):
            raise ToolError(f"{name} hat das falsche Format: {schema['description']}.")
    elif kind == "array":
        for item in value:
            check_schema(f"Jeder Eintrag von {name}", item, schema["items"])
        if schema.get("uniqueItems") and len(set(value)) != len(value):
            raise ToolError(f"{name} darf keinen Eintrag doppelt haben.")


def fmt_time(epoch_ms, with_day=False):
    """Format epoch milliseconds in the server's local time zone."""
    t = time.localtime(epoch_ms / 1000)
    text = time.strftime("%H:%M", t)
    return f"{WEEKDAYS[t.tm_wday]} {time.strftime('%d.%m.', t)} {text}" if with_day else text


def _local_day(epoch_ms):
    return datetime.date(*time.localtime(epoch_ms / 1000)[:3])


def fmt_when(epoch_ms, now):
    """Format a time, with its day unless it is today (in the server's local time zone)."""
    return fmt_time(epoch_ms, _local_day(epoch_ms) != _local_day(now))


def fmt_stand(snap, now):
    """The time ``snap`` was taken, as "Stand: HH:MM"; one that is not from today also names its day and age."""
    days = (_local_day(now) - _local_day(snap["takenAt"])).days
    age = ", gestern" if days == 1 else f", vor {days} Tagen" if days > 1 else ""
    return f"Stand: {fmt_when(snap['takenAt'], now)}{age}"


def is_outdated(snap, now):
    """Return whether ``snap`` cannot tell (any more) if an alarm runs now: it is not from today, or a light, an alarm
    or the end of a snooze that it names has come since, which the phone would have reported."""
    taken = snap["takenAt"]
    if _local_day(taken) != _local_day(now):
        return True
    runs = [a["nextRun"] for a in snap["alarms"] if a["enabled"] and a.get("nextRun")]
    times = [t for r in runs for t in (r.get("lightStart"), r["alarmTime"])]
    if snap.get("run"):
        times.append(snap["run"].get("snoozeUntil"))
    return any(t is not None and taken < t <= now for t in times)


def fmt_alarm(alarm, now):
    """One line describing an alarm from a snapshot. A run that is over at ``now`` is not called the next one."""
    days = alarm.get("days") or []
    day_text = ",".join(WEEKDAYS[d - 1] for d in sorted(days)) if days else "einmalig"
    parts = [f"#{alarm['id']} {alarm.get('name') or '(ohne Name)'} {alarm.get('time')} {day_text}",
             "an" if alarm.get("enabled") else "aus"]
    if alarm.get("light"):
        parts.append(f"Licht {alarm.get('leadMinutes')} min vorher")
    if alarm.get("skippedDate"):
        parts.append(f"ausgesetzt am {alarm['skippedDate']}")
    if alarm.get("lock") not in (None, "NONE"):
        parts.append(f"Sperre {alarm['lock']}")
    next_run = alarm.get("nextRun")
    if next_run:
        run_text = fmt_time(next_run["alarmTime"], True)
        parts.append(f"nächster Lauf {run_text}" if next_run["alarmTime"] > now
                     else f"Lauf {run_text} ist vorbei, der nächste ist nicht bekannt (Stand zu alt)")
    return ", ".join(parts)


NEW_STATE_HINT = "wecker_liste mit frisch=true holt einen neuen Stand vom Handy."

INSTRUCTIONS = "Fernsteuerung des Smart-Sunrise-Weckers. Nur Status done heißt ausgeführt."

#: Groups that change something (2 switch/skip, 3 create/change/delete, 4 control the running alarm).
WRITE_GROUPS = frozenset({2, 3, 4})
WRITE_GROUP_NAMES = {2: "Wecker ein- oder ausschalten und Läufe aussetzen",
                     3: "Wecker anlegen, ändern oder löschen",
                     4: "den laufenden Wecker steuern (schlummern, Licht beenden, stoppen)"}
READ_ONLY_TEXT = ("Dieser Zugang kann nur lesen. Wecker ändern, aussetzen, löschen oder den laufenden Wecker "
                  "steuern geht nur am Handy oder über einen dafür freigegebenen Zugang; biete nichts anderes an.")
READ_ONLY_NOTE = " Dieser Zugang kann nur lesen: ändern, aussetzen, löschen oder steuern kannst du nicht, biete es nicht an."


class Tool:
    """One MCP tool: name, group, description, input schema and the handler ``fn(service, client, args)``."""

    def __init__(self, name, group, description, schema, fn):
        self.name, self.group, self.description, self.schema, self.fn = name, group, description, schema, fn

    def listing(self, note=""):
        """The entry for ``tools/list``; ``note`` is appended to the description (the read-only note)."""
        return {"name": self.name, "description": self.description + note, "inputSchema": self.schema}


class ToolError(Exception):
    """A tool call that cannot run (bad arguments, no access); the text goes back to the agent."""


class SunriseService:
    """Everything behind the MCP tools: queue, snapshot cache, the poke and the wait for an answer.

    :param queue: the :class:`commands.CommandQueue`.
    :param poker: object with ``poke()`` (see :class:`notify.HaPoker`) or ``None``.
    :param wait_s: how long a tool waits (real time) for the phone to answer before it reports the open status.
    :param poke_async: send the poke in a thread (``False`` in tests).
    """

    def __init__(self, queue, poker=None, wait_s=20.0, poke_async=True):
        self.queue, self.poker, self.wait_s, self.poke_async = queue, poker, wait_s, poke_async

    def tools_for(self, client):
        """The tools ``client`` may see and call."""
        groups = auth.CLIENT_GROUPS.get(client, frozenset())
        return [t for t in TOOLS if t.group in groups]

    def listing_for(self, client):
        """``tools/list`` entries for ``client``. A client without any write group gets the read-only note on each
        description, as some MCP clients ignore the ``instructions`` of ``initialize``."""
        groups = auth.CLIENT_GROUPS.get(client, frozenset())
        note = READ_ONLY_NOTE if groups and not groups & WRITE_GROUPS else ""
        return [t.listing(note) for t in self.tools_for(client)]

    def instructions_for(self, client):
        """The ``instructions`` text of ``initialize`` for ``client``, naming what it may not do."""
        groups = auth.CLIENT_GROUPS.get(client, frozenset())
        text = INSTRUCTIONS
        if not groups & WRITE_GROUPS:
            return text + " " + READ_ONLY_TEXT
        missing = [WRITE_GROUP_NAMES[g] for g in sorted(WRITE_GROUPS - groups)]
        if missing:
            text += (" Dieser Zugang darf nicht: " + "; ".join(missing) + ". Das geht nur am Handy oder über einen "
                     "dafür freigegebenen Zugang; biete nichts davon an.")
        return text

    def call(self, client, name, arguments):
        """Run tool ``name`` for ``client``; return the text answer or raise :class:`ToolError`."""
        tool = next((t for t in self.tools_for(client) if t.name == name), None)
        if tool is None:
            raise ToolError(f"Werkzeug {name!r} gibt es nicht oder es ist für diesen Zugang nicht freigegeben.")
        if not isinstance(arguments, dict):
            raise ToolError("arguments muss ein Objekt sein.")
        allowed = set(tool.schema["properties"])
        unknown = set(arguments) - allowed
        if unknown:
            raise ToolError(f"Unbekannte Argumente: {', '.join(sorted(unknown))}")
        missing = [k for k in tool.schema["required"] if k not in arguments]
        if missing:
            raise ToolError(f"Fehlende Argumente: {', '.join(missing)}")
        for key, value in arguments.items():
            check_schema(key, value, tool.schema["properties"][key])
        return tool.fn(self, client, arguments)

    # -- helpers -------------------------------------------------------------------------------------------------

    def poke(self):
        """Wake the bridge (in a thread unless ``poke_async`` is off). A failed poke changes nothing."""
        if self.poker is None:
            return
        if self.poke_async:
            threading.Thread(target=self.poker.poke, daemon=True).start()
        else:
            self.poker.poke()

    def send(self, client, op, args):
        """Queue a command, poke the phone, wait for an answer and return the record."""
        try:
            record = self.queue.enqueue(op, args, client)
        except protocol.ProtocolError as exc:
            raise ToolError(f"Ungültige Argumente: {exc}") from exc
        log.info("queued %s %s for %s", record.id, op, client)
        if record.status == "pending":
            self.poke()
            record = self.queue.wait_settled(record.id, self.wait_s)
        return record

    def ask(self, client, op, args):
        """Put a reading command to the phone or share an open one, without waiting. Returns its record, or ``None``
        when ``client`` has used up its reading commands of the hour."""
        try:
            record, new = self.queue.ask(op, args, client)
        except protocol.ProtocolError as exc:
            raise ToolError(f"Ungültige Argumente: {exc}") from exc
        except QueueError:
            log.info("%s for %s not queued, reading limit", op, client)
            return None
        if new:
            log.info("queued %s %s for %s", record.id, op, client)
            self.poke()
        return record

    def read_limit_text(self, client):
        """Why the phone was not asked, and from when on it can be asked again."""
        again = fmt_when(self.queue.next_read_at(client), self.queue.clock())
        return (f"Das Handy wurde nicht gefragt: Dieser Zugang hat in der letzten Stunde schon {self.queue.read_limit} "
                f"Lesebefehle gestellt, der nächste geht ab {again}.")

    def status_line(self, record):
        """German one-liner with status and reason of ``record``."""
        if self.queue.outcome_unknown(record):
            text = (UNKNOWN_WAITING if record.status == "waiting_for_phone"
                    else UNKNOWN_ON_PHONE if record.unknown_on_phone else UNKNOWN_DELIVERED)
        else:
            text = STATUS_TEXT[record.status]
        line = f"Befehl {record.id} ({record.op}): {record.status} – {text}"
        if record.reason:
            line += f"; Grund {record.reason}: {REASON_TEXT.get(record.reason, record.reason)}"
        if record.status in ("pending", "delivered") and not self.queue.outcome_unknown(record):
            line += ". Später mit befehl_status nachsehen"
        return line

    def describe(self, record, alarm_id=None):
        """Status line plus the affected alarm from the answer snapshot."""
        text = self.status_line(record)
        if record.snapshot and alarm_id is not None:
            alarm = next((a for a in record.snapshot["alarms"] if a["id"] == alarm_id), None)
            text += "\nJetzt: " + (fmt_alarm(alarm, self.queue.clock()) if alarm else f"Wecker #{alarm_id} gibt es nicht mehr")
        return text

    def snapshot_text(self):
        """The cached alarm list with its "Stand: ..." line, or a hint that none is known yet."""
        snap, now = self.queue.snapshot, self.queue.clock()
        if snap is None:
            return "Noch kein Stand vom Handy bekannt. wecker_liste mit frisch=true holt einen."
        lines = [f"{fmt_stand(snap, now)} (vom Handy, kann veraltet sein)"]
        lines += [fmt_alarm(a, now) for a in snap["alarms"]] or ["Keine Wecker."]
        return "\n".join(lines)


def _alarm_cmd(op):
    def run(service, client, args):
        return service.describe(service.send(client, op, {"alarmId": args["id"]}), args["id"])
    return run


def _wecker_liste(service, client, args):
    if args.get("frisch"):
        record = service.ask(client, "state.snapshot", {})
        if record is None:
            return f"Nicht frisch. {service.read_limit_text(client)}\n{service.snapshot_text()}"
        record = service.queue.wait_settled(record.id, service.wait_s)
        if record.status != "done":
            return service.status_line(record) + "\n" + service.snapshot_text()
        if record.snapshot is None:
            return ("Nicht frisch: Das Handy hat geantwortet, aber ohne brauchbaren Stand (vielleicht geht seine Uhr "
                    "falsch).\n" + service.snapshot_text())
    return service.snapshot_text()


def _naechster_wecker(service, client, args):
    snap, now = service.queue.snapshot, service.queue.clock()
    if snap is None:
        return service.snapshot_text()
    stand = fmt_stand(snap, now)
    runs = sorted((a for a in snap["alarms"] if a["enabled"] and a.get("nextRun")),
                  key=lambda a: a["nextRun"]["alarmTime"])
    if not runs:
        return f"{stand}. Kein Wecker ist eingeschaltet."
    ahead = [a for a in runs if a["nextRun"]["alarmTime"] > now]
    if len(ahead) == len(runs):
        return f"{stand}. Nächster Wecker: {_run_text(ahead[0])}."
    # An alarm whose known run is over may ring again before every other one, so none of them is "the next".
    past = ", ".join(f"#{a['id']} {a['name']} ({fmt_time(a['nextRun']['alarmTime'], True)})"
                     for a in runs if a not in ahead)
    text = f"{stand}. Der Stand ist zu alt, um den nächsten Wecker zu nennen. Schon vorbei: {past}. "
    if ahead:
        text += f"Später bekannt ist {_run_text(ahead[0])}, davor kann aber ein anderer Wecker klingeln. "
    return text + NEW_STATE_HINT


def _run_text(alarm):
    run = alarm["nextRun"]
    light_text = f"Lichtstart {fmt_time(run['lightStart'], True)}" if run.get("lightStart") else "ohne Licht"
    return f"#{alarm['id']} {alarm['name']} – Weckzeit {fmt_time(run['alarmTime'], True)}, {light_text}"


def _laufstatus(service, client, args):
    snap, now = service.queue.snapshot, service.queue.clock()
    if snap is None:
        return service.snapshot_text()
    stand, run, outdated = fmt_stand(snap, now), snap.get("run"), is_outdated(snap, now)
    unknown = f" Ob jetzt ein Wecker läuft, ist nicht bekannt, der Stand ist zu alt. {NEW_STATE_HINT}"
    if not run:
        return f"{stand}. " + ("Zu dieser Zeit lief kein Wecker." + unknown if outdated
                               else "Gerade läuft kein Wecker.")
    text = f"{stand}. " + (f"Zu dieser Zeit lief Wecker #{run['alarmId']}" if outdated
                           else f"Wecker #{run['alarmId']} läuft")
    text += f", Phase {run['phase']}, {run['snoozeCount']}× geschlummert"
    if run.get("snoozeUntil"):
        text += f", schlummert bis {fmt_when(run['snoozeUntil'], now)}"
    if run["taskRequired"]:
        text += ", zum Beenden ist eine Aufgabe am Handy nötig"
    return text + "." + (unknown if outdated else "")


def _befehl_status(service, client, args):
    record = service.queue.get(args["id"])
    if record is None:
        return f"Befehl {args['id']} ist dem Server nicht bekannt (nie gestellt oder schon vergessen)."
    lines = [service.status_line(record), "Verlauf:"]
    now = service.queue.clock()
    lines += [f"  {fmt_when(at, now)} {status}" + (f" ({reason})" if reason else "")
              for at, status, reason in record.history]
    lost = record.status == "delivered" and not record.unknown_on_phone
    if lost or (record.status == "waiting_for_phone" and not service.queue.outcome_unknown(record)):
        question = service.ask(client, "command.status", {"commandId": record.id})
        if question is None:
            lines.append(f"{service.read_limit_text(client)} Der Status oben ist nicht frisch, sondern der letzte "
                         f"bekannte von {fmt_when(record.history[-1][0], now)}.")
        else:
            lines.append(f"Nachfrage beim Handy gestellt (Befehl {question.id}); später erneut befehl_status aufrufen.")
    return "\n".join(lines)


def _protokoll(service, client, args):
    hours = args.get("stunden", 24)
    if not hours > 0:
        raise ToolError("stunden muss größer als 0 sein.")
    records = service.queue.records_since(service.queue.clock() - int(hours * 3_600_000))
    if not records:
        return f"Keine Befehle in den letzten {hours} Stunden (seit dem letzten Serverstart)."
    lines = [f"{fmt_time(r.command['issuedAt'], True)} {r.command['client']} {r.op} {r.id}: {r.status}"
             + (f" ({r.reason})" if r.reason else "") for r in records[:100]]
    return "\n".join(lines)


def _edit_args(args):
    return {_EDIT_MAP[k]: v for k, v in args.items() if k in _EDIT_MAP}


def _wecker_anlegen(service, client, args):
    record = service.send(client, "alarm.create", _edit_args(args))
    text = service.status_line(record)
    if record.snapshot:
        now = service.queue.clock()
        text += "\n" + "\n".join(fmt_alarm(a, now) for a in record.snapshot["alarms"])
    return text


def _wecker_aendern(service, client, args):
    return service.describe(service.send(client, "alarm.update", {"alarmId": args["id"], **_edit_args(args)}),
                            args["id"])


def _wecker_loeschen_vorschau(service, client, args):
    alarm_id = args["id"]
    snap, now = service.queue.snapshot, service.queue.clock()
    alarm = next((a for a in snap["alarms"] if a["id"] == alarm_id), None) if snap else None
    what = (f"{fmt_alarm(alarm, now)} ({fmt_stand(snap, now)})" if alarm
            else f"Wecker #{alarm_id} (nicht im Stand)")
    code = service.queue.new_delete_code(alarm_id, client)
    return (f"Löschen von {what}. Bestätigungscode: {code} (einmalig, 2 Minuten gültig). "
            "Erst nach Rückfrage beim Menschen mit wecker_loeschen_bestaetigen senden.")


def _wecker_loeschen_bestaetigen(service, client, args):
    try:
        alarm_id = service.queue.take_delete_code(args["code"], client)
    except QueueError as exc:
        if exc.code == "expired":
            raise ToolError("Der Code ist abgelaufen (2 Minuten). Nichts gelöscht; neue Vorschau holen.") from exc
        raise ToolError("Unbekannter oder schon benutzter Code. Nichts gelöscht.") from exc
    return service.describe(service.send(client, "alarm.delete", {"alarmId": alarm_id}), alarm_id)


TOOLS = [
    Tool("wecker_liste", 1, "Liste der Wecker aus dem letzten Stand des Handys, mit „Stand: HH:MM“ (nicht von "
         "heute: mit Tag und Alter). frisch=true holt zuerst einen neuen Stand vom Handy (dauert einige Sekunden, "
         "höchstens 60 Lesebefehle je Stunde und Zugang).",
         _schema({"frisch": {"type": "boolean"}}), _wecker_liste),
    Tool("naechster_wecker", 1, "Nächster eingeschalteter Wecker mit Weckzeit und Lichtstart (aus dem letzten Stand). "
         "Ist der Stand dafür zu alt, steht das in der Antwort.",
         _schema(), _naechster_wecker),
    Tool("laufstatus", 1, "Ob gerade ein Wecker läuft (Licht, klingelt, schlummert), aus dem letzten Stand.",
         _schema(), _laufstatus),
    Tool("befehl_status", 1, "Lebenslauf eines früheren Befehls (pending, delivered, done, refused, "
         "waiting_for_phone, task_on_phone, failed, not_reached, expired). Bei waiting_for_phone und wenn nach "
         "delivered kein Ergebnis kam, fragt der Server beim Handy nach (höchstens 60 Lesebefehle je Stunde und "
         "Zugang); danach erneut aufrufen. Ein Befehl ohne Ergebnis kann ausgeführt sein: nicht noch einmal stellen. "
         "not_reached/expired: am Handy hat sich nichts geändert.",
         _schema({"id": {"type": "string", "description": "Befehls-ID"}}, ["id"]), _befehl_status),
    Tool("protokoll", 1, "Befehle der letzten Stunden (Standard 24) mit Client, Operation und Status.",
         _schema({"stunden": {"type": "number", "minimum": 0, "maximum": 168}}), _protokoll),
    Tool("wecker_einschalten", 2, "Schaltet einen Wecker ein." + GUARDRAILS,
         _schema({"id": _ALARM_ID}, ["id"]), _alarm_cmd("alarm.enable")),
    Tool("wecker_ausschalten", 2, "Schaltet einen Wecker aus." + GUARDRAILS,
         _schema({"id": _ALARM_ID}, ["id"]), _alarm_cmd("alarm.disable")),
    Tool("naechsten_lauf_aussetzen", 2, "Setzt nur den nächsten Lauf eines Weckers aus, der sich wiederholt. "
         "one_time: ein einmaliger Wecker hat keinen Lauf danach, dafür wecker_ausschalten nehmen. alarm_off: der "
         "Wecker ist schon aus." + GUARDRAILS,
         _schema({"id": _ALARM_ID}, ["id"]), _alarm_cmd("alarm.skip_next")),
    Tool("aussetzen_zuruecknehmen", 2, "Nimmt das Aussetzen des nächsten Laufs zurück." + GUARDRAILS,
         _schema({"id": _ALARM_ID}, ["id"]), _alarm_cmd("alarm.cancel_skip")),
    Tool("wecker_anlegen", 3, "Legt einen eingeschalteten Wecker an (ohne Angaben: einmalig, Licht an, 30 min "
         "Vorlauf)." + GUARDRAILS, _schema(_EDIT_PROPS, ["uhrzeit"]), _wecker_anlegen),
    Tool("wecker_aendern", 3, "Ändert nur die genannten Felder eines Weckers." + GUARDRAILS,
         _schema({"id": _ALARM_ID, **_EDIT_PROPS}, ["id"]), _wecker_aendern),
    Tool("wecker_loeschen_vorschau", 3, "Erster Schritt zum Löschen: zeigt den Wecker und gibt einen Code "
         "(einmalig, 2 min gültig). Noch nichts gelöscht; erst nach Rückfrage beim Menschen bestätigen.",
         _schema({"id": _ALARM_ID}, ["id"]), _wecker_loeschen_vorschau),
    Tool("wecker_loeschen_bestaetigen", 3, "Löscht den Wecker zum Code aus wecker_loeschen_vorschau." + GUARDRAILS,
         _schema({"code": {"type": "string"}}, ["code"]), _wecker_loeschen_bestaetigen),
    Tool("schlummern", 4, "Schlummern für den gerade klingelnden Wecker (id = laufender Wecker). Gilt nie für "
         "einen anderen Wecker. cannot_snooze: dieser Wecker kann nicht (mehr) schlummern "
         "oder klingelt noch nicht (Licht). already_snoozing: er schlummert schon, die Zeit wird nicht "
         "verlängert." + GUARDRAILS,
         _schema({"id": _ALARM_ID}, ["id"]), _alarm_cmd("run.snooze")),
    Tool("licht_aus", 4, "Beendet das Licht des laufenden Weckers (id = laufender Wecker), nicht den Wecker selbst. "
         "no_light: gerade ist kein Licht an." + GUARDRAILS,
         _schema({"id": _ALARM_ID}, ["id"]), _alarm_cmd("run.end_light")),
    Tool("stoppen", 4, "Stoppt den laufenden Wecker. Hat er eine Aufgabe, wird sie am Handy angefordert "
         "(task_on_phone) und er klingelt weiter, bis sie gelöst ist. Während des Lichts heißt Stoppen, dass er gar "
         "nicht klingelt." + GUARDRAILS,
         _schema({"id": _ALARM_ID}, ["id"]), _alarm_cmd("run.stop")),
]
