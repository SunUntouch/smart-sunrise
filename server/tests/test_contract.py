"""Contract test: every example of docs/remote-protocol/examples is read, and the server builds the same commands."""

import unittest

from sunrise_mcp import protocol
from sunrise_mcp.tools import REASON_TEXT, ToolError
from tests.helpers import EXAMPLES, load, make_service, result

_REVERSE_EDIT = {"time": "uhrzeit", "days": "tage", "name": "name", "light": "licht", "leadMinutes": "vorlauf_min"}
_ALARM_TOOLS = {
    "alarm.enable": "wecker_einschalten", "alarm.disable": "wecker_ausschalten",
    "alarm.skip_next": "naechsten_lauf_aussetzen", "alarm.cancel_skip": "aussetzen_zuruecknehmen",
    "run.snooze": "schlummern", "run.end_light": "licht_aus", "run.stop": "stoppen",
}


def _generate(service, clock, ids, command):
    """Produce ``command`` through the MCP tools, the way an agent would, and return the queued record."""
    op, args, client = command["op"], command["args"], command["client"]
    clock.now = command["issuedAt"]
    if op == "command.status":
        # A waiting command to ask about, issued ten minutes earlier.
        clock.now = command["issuedAt"] - 600_000
        ids.queued.append(args["commandId"])
        waiting = service.queue.enqueue("alarm.disable", {"alarmId": 65}, client)
        service.queue.next_for_bridge()
        service.queue.accept_result({"id": waiting.id, "status": "waiting_for_phone", "reason": None,
                                     "snapshot": None, "outcome": None})
        clock.now = command["issuedAt"]
        ids.queued.append(command["id"])
        service.call(client, "befehl_status", {"id": args["commandId"]})
    else:
        ids.queued.append(command["id"])
        if op == "state.snapshot":
            service.call(client, "wecker_liste", {"frisch": True})
        elif op in _ALARM_TOOLS:
            service.call(client, _ALARM_TOOLS[op], {"id": args["alarmId"]})
        elif op == "alarm.create":
            service.call(client, "wecker_anlegen", {_REVERSE_EDIT[k]: v for k, v in args.items()})
        elif op == "alarm.update":
            tool_args = {_REVERSE_EDIT[k]: v for k, v in args.items() if k != "alarmId"}
            service.call(client, "wecker_aendern", {"id": args["alarmId"], **tool_args})
        elif op == "alarm.delete":
            text = service.call(client, "wecker_loeschen_vorschau", {"id": args["alarmId"]})
            code = text.split("Bestätigungscode: ")[1][:6]
            service.call(client, "wecker_loeschen_bestaetigen", {"code": code})
    return service.queue.get(command["id"])


class ContractTest(unittest.TestCase):
    def test_examples_exist_for_every_op(self):
        ops = {load(p)["command"]["op"] for p in EXAMPLES.glob("*.json")}
        self.assertEqual(ops, set(protocol.OP_GROUPS))
        for name in ("command.status.json", "command.status.rejected.json", "command.status.unknown.json",
                     "run.snooze.cannot_snooze.json", "alarm.disable.clock_skew.json",
                     "run.stop.waiting.json", "alarm.skip_next.run_passed.json",
                     "alarm.skip_next.one_time.json", "alarm.skip_next.alarm_off.json",
                     "run.snooze.already_snoozing.json", "run.end_light.no_light.json"):
            self.assertTrue((EXAMPLES / name).is_file(), name)
        self.assertTrue(list((EXAMPLES / "invalid").glob("command-status-*.json")))

    def test_valid_examples_are_read_and_generated(self):
        files = sorted(EXAMPLES.glob("*.json"))
        self.assertGreater(len(files), 10)
        for path in files:
            with self.subTest(example=path.name):
                example = load(path)
                command, res = example["command"], example["result"]
                protocol.validate_command(command)
                protocol.validate_result(res)
                self.assertEqual(set(res), {"id", "status", "reason", "snapshot", "outcome"})

                service, clock, ids = make_service()
                record = _generate(service, clock, ids, command)
                self.assertIsNotNone(record, "the tool did not queue the command")
                self.assertEqual(record.command, command)
                self.assertEqual(service.queue.next_for_bridge(), command)
                service.queue.accept_result(res)
                self.assertEqual((record.status, record.reason), (res["status"], res["reason"]))
                if res["outcome"] is not None and res["outcome"]["status"] != "waiting_for_phone":
                    target = service.queue.get(res["outcome"]["commandId"])
                    self.assertEqual((target.status, target.reason),
                                     (res["outcome"]["status"], res["outcome"]["reason"]))

    def test_additional_fields_of_a_newer_app_pass(self):
        snap = load(EXAMPLES / "run.snooze.json")["result"]["snapshot"]
        snap["new"] = {"a": 1}
        snap["run"].update(phase="PAUSED", new=1)
        snap["alarms"][0].update(lock="SOME", new=[1])
        protocol.validate_snapshot(snap)

    def test_every_reason_has_a_german_text(self):
        self.assertEqual(set(REASON_TEXT), protocol.REASONS)

    def test_refusals_tell_the_agent_what_to_do_instead(self):
        for op, tool, reason, hint in [
                ("alarm.skip_next", "naechsten_lauf_aussetzen", "one_time", "wecker_ausschalten"),
                ("alarm.skip_next", "naechsten_lauf_aussetzen", "alarm_off", "ausgeschaltet"),
                ("run.snooze", "schlummern", "already_snoozing", "schlummert schon"),
                ("run.end_light", "licht_aus", "no_light", "kein Licht")]:
            with self.subTest(reason=reason):
                service, _, _ = make_service()
                record = service.queue.enqueue(op, {"alarmId": 65}, "claude")
                service.queue.next_for_bridge()
                service.queue.accept_result(result(record.id, "refused", reason))
                self.assertIn(hint, service.status_line(record))
                self.assertIn("nichts geändert", service.status_line(record))
                listing = next(t for t in service.listing_for("claude") if t["name"] == tool)
                self.assertIn(reason, listing["description"])

    def test_invalid_examples_are_refused(self):
        files = sorted((EXAMPLES / "invalid").glob("*.json"))
        self.assertGreater(len(files), 10)
        for path in files:
            with self.subTest(example=path.name):
                with self.assertRaises(protocol.ProtocolError):
                    protocol.parse_command(path.read_text(encoding="utf-8"))

    def test_server_cannot_build_invalid_commands(self):
        service, _, _ = make_service()
        for tool, args in [("wecker_einschalten", {"id": "65"}), ("wecker_anlegen", {"uhrzeit": "6:30"}),
                           ("wecker_anlegen", {"uhrzeit": "06:30", "tage": [1, 1]}),
                           ("wecker_aendern", {"id": 65}), ("wecker_aendern", {"id": 65, "vorlauf_min": -5})]:
            with self.subTest(tool=tool, args=args):
                with self.assertRaises(ToolError):
                    service.call("claude", tool, args)
        self.assertEqual(service.queue.records_since(0), [])


if __name__ == "__main__":
    unittest.main()
