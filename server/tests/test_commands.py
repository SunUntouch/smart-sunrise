"""Command lifecycle, waiting commands, rate limit and delete codes (clock injected)."""

import threading
import time
import unittest
from unittest import mock

from sunrise_mcp.commands import MAX_RECORDS, WAITING_LIMIT_MS, QueueError
from sunrise_mcp.tools import ToolError, fmt_time
from tests.helpers import SNAPSHOT, make_service, result


class LifecycleTest(unittest.TestCase):
    def setUp(self):
        self.service, self.clock, self.ids = make_service()
        self.queue = self.service.queue

    def test_pending_delivered_done(self):
        record = self.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        self.assertEqual(record.status, "pending")
        self.clock.advance(1000)
        cmd = self.queue.next_for_bridge()
        self.assertEqual(cmd["id"], record.id)
        self.assertEqual(cmd["expiresAt"] - cmd["issuedAt"], 90_000)
        self.assertEqual(record.status, "delivered")
        self.assertIsNone(self.queue.next_for_bridge())
        self.queue.accept_result(result(record.id, snapshot=SNAPSHOT))
        self.assertEqual(record.status, "done")
        self.assertEqual([s for _, s, _ in record.history], ["pending", "delivered", "done"])
        self.assertEqual(self.queue.snapshot, SNAPSHOT)
        with self.assertRaises(QueueError):
            self.queue.accept_result(result(record.id))

    def test_refused_keeps_reason(self):
        record = self.queue.enqueue("run.stop", {"alarmId": 65}, "claude")
        self.queue.next_for_bridge()
        self.queue.accept_result(result(record.id, "refused", "not_running"))
        self.assertEqual((record.status, record.reason), ("refused", "not_running"))
        self.assertIn("nichts geändert", self.service.status_line(record))

    def test_not_reached_when_bridge_never_polled(self):
        record = self.queue.enqueue("alarm.disable", {"alarmId": 65}, "claude")
        self.clock.advance(89_999)
        self.assertEqual(self.queue.get(record.id).status, "pending")
        self.clock.advance(1)
        self.assertEqual(self.queue.get(record.id).status, "not_reached")
        self.assertIn("am Handy hat sich nichts geändert", self.service.status_line(record))
        self.assertIsNone(self.queue.next_for_bridge(), "an expired command is never handed out")

    def test_expired_when_bridge_polled_but_did_not_fetch_it(self):
        first = self.queue.enqueue("alarm.disable", {"alarmId": 65}, "claude")
        second = self.queue.enqueue("alarm.enable", {"alarmId": 66}, "claude")
        self.clock.advance(1000)
        self.queue.next_for_bridge()  # fetches only the first one
        self.clock.advance(90_000)
        self.assertEqual(self.queue.get(second.id).status, "expired")
        self.assertEqual(self.queue.get(first.id).status, "delivered")
        self.assertIn("am Handy hat sich nichts geändert", self.service.status_line(second))

    def test_delivered_without_result_is_reported_as_unknown(self):
        record = self.queue.enqueue("alarm.disable", {"alarmId": 65}, "claude")
        self.queue.next_for_bridge()
        self.clock.advance(200_000)
        self.assertEqual(self.queue.get(record.id).status, "delivered")
        self.assertIn("Ausgang unbekannt", self.service.status_line(record))

    def test_unknown_result_id(self):
        with self.assertRaises(QueueError):
            self.queue.accept_result(result("nope"))


class WaitingTest(unittest.TestCase):
    def setUp(self):
        self.service, self.clock, self.ids = make_service()
        self.queue = self.service.queue
        self.record = self.queue.enqueue("alarm.disable", {"alarmId": 65}, "claude")
        self.queue.next_for_bridge()
        self.queue.accept_result(result(self.record.id, "waiting_for_phone", snapshot=SNAPSHOT))

    def test_second_result_finishes_a_waiting_command(self):
        self.queue.accept_result(result(self.record.id, "waiting_for_phone"))
        self.assertEqual(self.record.status, "waiting_for_phone")
        self.clock.advance(60_000)
        self.queue.accept_result(result(self.record.id, "refused", "rejected"))
        self.assertEqual((self.record.status, self.record.reason), ("refused", "rejected"))
        self.assertIn("am Handy abgelehnt, nichts geändert", self.service.status_line(self.record))
        with self.assertRaises(QueueError):
            self.queue.accept_result(result(self.record.id, "done"))

    def test_befehl_status_asks_the_phone_and_takes_the_outcome(self):
        text = self.service.call("claude", "befehl_status", {"id": self.record.id})
        self.assertIn("waiting_for_phone", text)
        self.assertIn("Nachfrage beim Handy gestellt", text)
        question = self.queue.open_status_question(self.record.id)
        self.assertEqual(question.op, "command.status")
        # Asking again does not queue a second question.
        self.service.call("claude", "befehl_status", {"id": self.record.id})
        self.assertEqual(len([r for r in self.queue.records_since(0) if r.op == "command.status"]), 1)
        self.queue.next_for_bridge()
        outcome = {"commandId": self.record.id, "status": "refused", "reason": "approval_timeout",
                   "at": self.clock.now}
        self.queue.accept_result(result(question.id, snapshot=SNAPSHOT, outcome=outcome))
        self.assertEqual((self.record.status, self.record.reason), ("refused", "approval_timeout"))
        text = self.service.call("claude", "befehl_status", {"id": self.record.id})
        self.assertIn("niemand hat am Handy getippt, nichts geändert", text)
        self.assertIn("waiting_for_phone", text, "the history shows the waiting step")

    def test_waiting_outcome_does_not_overwrite(self):
        question = self.queue.enqueue("command.status", {"commandId": self.record.id}, "claude")
        self.queue.next_for_bridge()
        outcome = {"commandId": self.record.id, "status": "waiting_for_phone", "reason": None, "at": self.clock.now}
        self.queue.accept_result(result(question.id, outcome=outcome))
        self.assertEqual(self.record.status, "waiting_for_phone")

    def test_waiting_without_news_stays_and_is_never_retried(self):
        self.clock.advance(WAITING_LIMIT_MS + 1)
        text = self.service.call("claude", "befehl_status", {"id": self.record.id})
        self.assertIn("wartet, Ausgang unbekannt", text)
        self.assertNotIn("Nachfrage", text)
        self.assertEqual(self.record.status, "waiting_for_phone")
        self.assertIsNone(self.queue.next_for_bridge())


class LostResultTest(unittest.TestCase):
    """The phone is asked for the outcome of a command it fetched and never answered (smart-sunrise#165)."""

    def setUp(self):
        self.service, self.clock, _ = make_service()
        self.queue = self.service.queue
        self.record = self.queue.enqueue("alarm.create", {"time": "06:30"}, "claude")
        self.queue.next_for_bridge()
        self.clock.advance(300_000)

    def _status(self):
        return self.service.call("claude", "befehl_status", {"id": self.record.id})

    def _ask(self):
        """Ask for the status and fetch the question like the bridge; returns its ID."""
        self.assertIn("Nachfrage beim Handy gestellt", self._status())
        question = self.queue.next_for_bridge()
        self.assertEqual((question["op"], question["args"]), ("command.status", {"commandId": self.record.id}))
        return question["id"]

    def _phone_knows(self, status, reason=None):
        """Ask, and let the log of the phone answer with ``status``."""
        outcome = {"commandId": self.record.id, "status": status, "reason": reason, "at": self.clock.now - 299_000}
        self.queue.accept_result(result(self._ask(), outcome=outcome))

    def test_outcome_is_taken_over(self):
        for status, reason in (("done", None), ("refused", "group_disabled"), ("failed", None)):
            with self.subTest(status=status):
                self.setUp()
                self._phone_knows(status, reason)
                self.assertEqual((self.record.status, self.record.reason), (status, reason))
                self.assertNotIn("Nachfrage", self._status())
                self.assertEqual([r.op for r in self.queue.records_since(0)], ["command.status", "alarm.create"],
                                 "the command itself is never sent again")

    def test_waiting_for_a_tap_is_taken_over_and_asked_on(self):
        self._phone_knows("waiting_for_phone")
        self.assertEqual(self.record.status, "waiting_for_phone")
        self.clock.advance(60_000)
        self._phone_knows("refused", "rejected")
        self.assertEqual((self.record.status, self.record.reason), ("refused", "rejected"))

    def test_unknown_command_leaves_the_outcome_open(self):
        self.queue.accept_result(result(self._ask(), "refused", "unknown_command"))
        self.assertEqual(self.record.status, "delivered")
        text = self._status()
        self.assertIn("nicht ausgeführt oder nicht mehr im Protokoll", text)
        self.assertIn("Ausgang bleibt unbekannt", text)
        self.assertNotIn("Nachfrage", text, "the answer would be the same")
        self.assertIsNone(self.queue.next_for_bridge())
        # Should the real result come after all, it counts.
        self.queue.accept_result(result(self.record.id))
        self.assertIn("done – ausgeführt", self._status())

    def test_lost_answer_to_the_question_is_asked_again(self):
        self._ask()
        self.clock.advance(10_000)
        self._status()
        self.assertIsNone(self.queue.next_for_bridge(), "the first question is still open")
        self.clock.advance(200_000)
        self._ask()

    def test_late_result_after_the_outcome_changes_nothing_but_the_state(self):
        for late in ("done", "failed", "waiting_for_phone"):
            with self.subTest(late=late):
                self.setUp()
                self._phone_knows("done")
                history = list(self.record.history)
                snapshot = {**SNAPSHOT, "takenAt": self.clock.now}
                self.queue.accept_result(result(self.record.id, late, snapshot=snapshot))
                self.assertEqual((self.record.status, self.record.history), ("done", history))
                self.assertEqual(self.queue.snapshot, snapshot)
                with self.assertRaises(QueueError):
                    self.queue.accept_result(result(self.record.id))

    def test_late_waiting_result_after_the_same_outcome(self):
        self._phone_knows("waiting_for_phone")
        self.queue.accept_result(result(self.record.id, "waiting_for_phone"))
        self.assertEqual(self.record.status, "waiting_for_phone")
        self.queue.accept_result(result(self.record.id))
        self.assertEqual(self.record.status, "done")

    def test_outcome_of_another_command_than_asked_about_is_ignored(self):
        other = self.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        self.queue.next_for_bridge()
        outcome = {"commandId": other.id, "status": "done", "reason": None, "at": self.clock.now}
        self.queue.accept_result(result(self._ask(), outcome=outcome))
        self.assertEqual((self.record.status, other.status), ("delivered", "delivered"))


class RateLimitTest(unittest.TestCase):
    def test_twenty_changing_commands_per_hour(self):
        service, clock, _ = make_service()
        queue = service.queue
        for _ in range(20):
            self.assertEqual(queue.enqueue("alarm.enable", {"alarmId": 65}, "claude").status, "pending")
            clock.advance(1000)
        refused = queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        self.assertEqual((refused.status, refused.reason), ("refused", "rate_limited"))
        self.assertIn("rate_limited", service.call("claude", "wecker_ausschalten", {"id": 65}))
        # Reading does not count.
        self.assertEqual(queue.enqueue("state.snapshot", {}, "claude").status, "pending")
        # The refused command is never handed out.
        handed = []
        while (cmd := queue.next_for_bridge()) is not None:
            handed.append(cmd["id"])
        self.assertNotIn(refused.id, handed)
        # The window slides.
        clock.advance(3_600_000 - 20_000)
        self.assertEqual(queue.enqueue("alarm.enable", {"alarmId": 65}, "claude").status, "pending")


class ReadingTest(unittest.TestCase):
    """Reading is limited, shared and served last, and pushes out no open command (smart-sunrise#162)."""

    def setUp(self):
        self.service, self.clock, _ = make_service()
        self.queue = self.service.queue

    def _fresh(self, client="zhun"):
        return self.service.call(client, "wecker_liste", {"frisch": True})

    def _answer(self, **kwargs):
        """Fetch one command like the bridge and answer it."""
        command = self.queue.next_for_bridge()
        self.queue.accept_result(result(command["id"], **kwargs))
        return command

    def _reads(self):
        return [r for r in self.queue.records_since(0) if r.op == "state.snapshot"]

    def _use_up(self, client="zhun"):
        for _ in range(60):
            self._fresh(client)
            self._answer(snapshot={**SNAPSHOT, "takenAt": self.clock.now})
            self.clock.advance(1000)

    def test_sixty_reading_commands_per_client_and_hour(self):
        start = self.clock.now
        self._use_up()
        self.clock.advance(600_000)
        text = self._fresh()
        self.assertEqual(len(self._reads()), 60, "the 61st is not queued")
        self.assertIsNone(self.queue.next_for_bridge())
        self.assertIn("Nicht frisch", text)
        self.assertIn("60 Lesebefehle", text)
        self.assertIn(f"Stand: {fmt_time(start + 59_000)}", text)
        self.assertIn("Work", text)
        self.assertIn("state.snapshot", self._fresh("claude"), "each client has a limit of its own")
        self.assertEqual(self.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude").status, "pending")

        self.clock.now = start + 3_600_000 - 1
        self.assertIn("Nicht frisch", self._fresh(), "refused questions do not count, the first one still does")
        self.clock.now = start + 3_600_000
        self.assertIn("state.snapshot", self._fresh())

    def test_both_reading_commands_count_together(self):
        waiting = self.queue.enqueue("alarm.disable", {"alarmId": 65}, "claude")
        self._answer(status="waiting_for_phone")
        self._use_up()
        text = self.service.call("zhun", "befehl_status", {"id": waiting.id})
        self.assertNotIn("Nachfrage beim Handy gestellt", text)
        self.assertIn("60 Lesebefehle", text)
        self.assertIsNone(self.queue.next_for_bridge())
        text = self.service.call("claude", "befehl_status", {"id": waiting.id})
        self.assertIn("Nachfrage beim Handy gestellt", text)

    def test_open_snapshot_question_is_shared_between_clients(self):
        pokes = []
        self.service.poker = mock.Mock(poke=lambda: pokes.append(1))
        for client in ("zhun", "claude", "zhun"):
            self.assertIn("Befehl c-1 ", self._fresh(client))
        self.assertEqual((len(self._reads()), len(pokes)), (1, 1))
        self.queue.next_for_bridge()
        self.clock.advance(119_000)
        self._fresh("claude")
        self.assertEqual(len(self._reads()), 1, "fetched, the answer may still come")
        self.clock.advance(2_000)
        self._fresh("claude")
        self.assertEqual(len(self._reads()), 2, "the answer got lost")

    def test_shared_questions_do_not_count(self):
        for _ in range(100):
            self._fresh()
        self._answer(snapshot=SNAPSHOT)
        self.assertIn("state.snapshot", self._fresh())

    def test_everybody_who_shares_a_question_gets_its_answer(self):
        self.service.wait_s = 10
        texts = {}
        threads = [threading.Thread(target=lambda c=client: texts.update({c: self._fresh(c)}))
                   for client in ("zhun", "claude")]
        settle, entered = self.queue.wait_settled, threading.Barrier(3)

        def wait_settled(*args):
            entered.wait(5)
            return settle(*args)

        with mock.patch.object(self.queue, "wait_settled", wait_settled):
            for thread in threads:
                thread.start()
            entered.wait(5)
            self._answer(snapshot=SNAPSHOT)
            for thread in threads:
                thread.join(5)
        self.assertEqual(len(self._reads()), 1)
        for client in ("zhun", "claude"):
            self.assertTrue(texts[client].startswith("Stand: "), texts[client])
            self.assertIn("Work", texts[client])

    def test_changing_commands_come_first(self):
        def enqueue(op, args, client="claude"):
            self.clock.advance(1)
            return self.queue.enqueue(op, args, client).id

        read_1 = enqueue("state.snapshot", {}, "zhun")
        read_2 = enqueue("command.status", {"commandId": "x"}, "zhun")
        change_1 = enqueue("alarm.enable", {"alarmId": 65})
        change_2 = enqueue("run.stop", {"alarmId": 65})
        self.assertEqual([self.queue.next_for_bridge()["id"] for _ in range(4)], [change_1, change_2, read_1, read_2])

    def test_open_commands_are_never_pushed_out(self):
        waiting = self.queue.enqueue("alarm.disable", {"alarmId": 65}, "claude")
        self._answer(status="waiting_for_phone")
        delivered = self.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        self.queue.next_for_bridge()
        pending = self.queue.enqueue("alarm.enable", {"alarmId": 66}, "claude")
        for _ in range(MAX_RECORDS + 50):  # over the limit after the first ones: closed at once
            self.queue.enqueue("alarm.enable", {"alarmId": 67}, "claude")
        for record in (waiting, delivered, pending):
            self.assertIs(self.queue.get(record.id), record)
        self.assertEqual(len(self.queue.records_since(0)), MAX_RECORDS)

        self.clock.advance(WAITING_LIMIT_MS + 1)
        for _ in range(MAX_RECORDS):
            self.queue.enqueue("alarm.enable", {"alarmId": 67}, "claude")
        self.assertIsNone(self.queue.get(waiting.id), "given up, so it makes room like any other")
        self.assertIsNone(self.queue.get(delivered.id))
        self.assertEqual(len(self.queue.records_since(0)), MAX_RECORDS)


class DeleteCodeTest(unittest.TestCase):
    def setUp(self):
        self.service, self.clock, _ = make_service()
        self.queue = self.service.queue
        self.queue.put_snapshot(SNAPSHOT)

    def _code(self):
        text = self.service.call("claude", "wecker_loeschen_vorschau", {"id": 65})
        self.assertIn("Work", text)
        self.assertEqual(self.queue.records_since(0), [], "the preview deletes nothing")
        return text.split("Bestätigungscode: ")[1][:6]

    def test_code_works_once(self):
        code = self._code()
        text = self.service.call("claude", "wecker_loeschen_bestaetigen", {"code": code})
        self.assertIn("alarm.delete", text)
        deletes = [r for r in self.queue.records_since(0) if r.op == "alarm.delete"]
        self.assertEqual([r.command["args"] for r in deletes], [{"alarmId": 65}])
        with self.assertRaises(ToolError):
            self.service.call("claude", "wecker_loeschen_bestaetigen", {"code": code})
        self.assertEqual(len([r for r in self.queue.records_since(0) if r.op == "alarm.delete"]), 1)

    def test_code_expires_after_two_minutes(self):
        code = self._code()
        self.clock.advance(120_000)
        with self.assertRaisesRegex(ToolError, "abgelaufen"):
            self.service.call("claude", "wecker_loeschen_bestaetigen", {"code": code})
        self.assertEqual(self.queue.records_since(0), [])
        with self.assertRaises(ToolError):
            self.service.call("claude", "wecker_loeschen_bestaetigen", {"code": code})

    def test_code_still_valid_just_before_expiry(self):
        code = self._code()
        self.clock.advance(119_999)
        self.service.call("claude", "wecker_loeschen_bestaetigen", {"code": code})
        self.assertEqual(len(self.queue.records_since(0)), 1)

    def test_unknown_code(self):
        with self.assertRaises(ToolError):
            self.service.call("claude", "wecker_loeschen_bestaetigen", {"code": "000000"})


class ReadToolsTest(unittest.TestCase):
    def test_cache_answers_with_stand(self):
        service, _, _ = make_service()
        self.assertIn("Noch kein Stand", service.call("zhun", "wecker_liste", {}))
        service.queue.put_snapshot(SNAPSHOT)
        self.assertIn("Stand: ", service.call("zhun", "wecker_liste", {}))
        text = service.call("zhun", "naechster_wecker", {})
        self.assertIn("Weckzeit", text)
        self.assertIn("Lichtstart", text)
        self.assertIn("kein Wecker", service.call("zhun", "laufstatus", {}))
        self.assertEqual(service.queue.records_since(0), [], "cache answers queue nothing")

    def test_frisch_queues_a_snapshot_command(self):
        service, _, _ = make_service()
        text = service.call("zhun", "wecker_liste", {"frisch": True})
        self.assertIn("state.snapshot", text)
        self.assertEqual([r.op for r in service.queue.records_since(0)], ["state.snapshot"])

    def test_older_snapshot_does_not_replace_newer(self):
        service, _, _ = make_service()
        service.queue.put_snapshot(SNAPSHOT)
        service.queue.put_snapshot({**SNAPSHOT, "alarms": [], "takenAt": SNAPSHOT["takenAt"] - 1})
        self.assertEqual(service.queue.snapshot, SNAPSHOT)

    def test_snapshot_from_the_future_is_ignored(self):
        service, clock, _ = make_service()
        service.queue.put_snapshot({**SNAPSHOT, "takenAt": clock.now + 120_001})
        self.assertIsNone(service.queue.snapshot)
        clock.advance(3_600_000)
        fresh = {**SNAPSHOT, "alarms": [], "takenAt": clock.now + 120_000}
        service.queue.put_snapshot(fresh)
        self.assertEqual(service.queue.snapshot, fresh, "two minutes ahead are still fine")

    def test_snapshot_from_the_future_in_a_result_leaves_the_rest_of_the_result(self):
        service, clock, _ = make_service()
        service.queue.put_snapshot(SNAPSHOT)
        record = service.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        service.queue.next_for_bridge()
        ahead = {**SNAPSHOT, "alarms": [], "takenAt": clock.now + 5 * 86_400_000}
        service.queue.accept_result(result(record.id, snapshot=ahead))
        self.assertEqual(record.status, "done")
        self.assertIsNone(record.snapshot, "its times come from a wrong clock")
        self.assertEqual(service.queue.snapshot, SNAPSHOT)

    def test_fresh_list_without_a_usable_snapshot_says_so(self):
        service, clock, _ = make_service()
        service.queue.put_snapshot(SNAPSHOT)
        ahead = {**SNAPSHOT, "alarms": [], "takenAt": clock.now + 5 * 86_400_000}

        def answer(*_):
            question = service.queue.next_for_bridge()
            return service.queue.accept_result(result(question["id"], snapshot=ahead))

        with mock.patch.object(service.queue, "wait_settled", answer):
            text = service.call("zhun", "wecker_liste", {"frisch": True})
        self.assertIn("Nicht frisch", text)
        self.assertIn("Work", text)

    def test_snapshot_slightly_ahead_does_not_block_the_ones_after_the_clock_is_right_again(self):
        service, clock, _ = make_service()
        service.queue.put_snapshot({**SNAPSHOT, "takenAt": clock.now + 100_000})
        clock.advance(10_000)
        right = {**SNAPSHOT, "alarms": [], "takenAt": clock.now}
        service.queue.put_snapshot(right)
        self.assertEqual(service.queue.snapshot, right)

    def test_snapshot_taken_while_both_clocks_were_ahead_does_not_block_later_ones(self):
        service, clock, _ = make_service()
        clock.advance(5 * 86_400_000)
        service.queue.put_snapshot({**SNAPSHOT, "takenAt": clock.now})
        clock.advance(-5 * 86_400_000)
        right = {**SNAPSHOT, "alarms": [], "takenAt": clock.now}
        service.queue.put_snapshot(right)
        self.assertEqual(service.queue.snapshot, right)

    def test_protokoll(self):
        service, _, _ = make_service()
        service.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        self.assertIn("claude alarm.enable", service.call("zhun", "protokoll", {"stunden": 1}))


def _local_ms(day, hour, minute=0):
    """Epoch milliseconds of a time in June 2026 in the local time zone, whichever the tests run in."""
    return int(time.mktime((2026, 6, day, hour, minute, 0, 0, 0, -1)) * 1000)


class OldStateTest(unittest.TestCase):
    """An old state names its day, and a past run is never the next one (smart-sunrise#164)."""

    def setUp(self):
        self.service, self.clock, _ = make_service()
        self.alarm = {**SNAPSHOT["alarms"][0],
                      "nextRun": {"lightStart": _local_ms(18, 6), "alarmTime": _local_ms(18, 6, 30)}}

    def _state(self, taken, *alarms, run=None):
        self.clock.now = taken
        self.service.queue.put_snapshot({"alarms": list(alarms or [self.alarm]), "run": run, "takenAt": taken})

    def _call(self, tool, **args):
        return self.service.call("claude", tool, args)

    def test_state_of_today_shows_the_time_only(self):
        self._state(_local_ms(18, 0, 1))
        self.clock.now = _local_ms(18, 5)
        for tool in ("wecker_liste", "naechster_wecker", "laufstatus"):
            self.assertRegex(self._call(tool), r"^Stand: 00:01[. ]")
        self.assertIn("Nächster Wecker: #65 Work – Weckzeit Do 18.06. 06:30, Lichtstart Do 18.06. 06:00",
                      self._call("naechster_wecker"))
        self.assertIn("(Stand: 00:01)", self._call("wecker_loeschen_vorschau", id=65))

    def test_day_ends_at_local_midnight(self):
        self._state(_local_ms(17, 23, 59))
        self.clock.now = _local_ms(18, 0, 1)
        for tool in ("wecker_liste", "naechster_wecker", "laufstatus"):
            self.assertRegex(self._call(tool), r"^Stand: Mi 17\.06\. 23:59, gestern[. ]")

    def test_old_state_names_day_and_age(self):
        self._state(_local_ms(14, 7, 5))
        self.clock.now = _local_ms(18, 5)
        for tool in ("wecker_liste", "naechster_wecker", "laufstatus"):
            self.assertRegex(self._call(tool), r"^Stand: So 14\.06\. 07:05, vor 4 Tagen[. ]")
        self.assertIn("(Stand: So 14.06. 07:05, vor 4 Tagen)", self._call("wecker_loeschen_vorschau", id=65))

    def test_past_run_is_never_the_next_one(self):
        self._state(_local_ms(17, 22))
        self.clock.now = _local_ms(18, 6, 30)
        text = self._call("naechster_wecker")
        self.assertNotIn("Nächster Wecker:", text)
        self.assertIn("zu alt", text)
        self.assertIn("#65 Work", text)
        for text in (self._call("wecker_liste"), self._call("wecker_loeschen_vorschau", id=65)):
            self.assertNotIn("nächster Lauf Do", text)
            self.assertIn("Lauf Do 18.06. 06:30 ist vorbei", text)

    def test_later_run_of_another_alarm_is_not_called_the_next_one(self):
        # The alarm whose run is over may well ring again before the other one.
        later = {**self.alarm, "id": 66, "name": "Trip", "nextRun": {"lightStart": None, "alarmTime": _local_ms(20, 9)}}
        self._state(_local_ms(17, 22), self.alarm, later)
        self.clock.now = _local_ms(18, 12)
        text = self._call("naechster_wecker")
        self.assertNotIn("Nächster Wecker:", text)
        self.assertIn("#66 Trip", text)
        self.assertIn("davor", text)

    def test_running_alarm_of_an_old_state_is_not_reported_as_running(self):
        run = {"alarmId": 65, "phase": "SNOOZED", "snoozeCount": 1, "snoozeUntil": _local_ms(18, 6, 39),
               "taskRequired": False}
        self._state(_local_ms(18, 6, 31), {**self.alarm, "nextRun": None}, run=run)
        text = self._call("laufstatus")
        self.assertIn("Wecker #65 läuft", text)
        self.assertIn("schlummert bis 06:39", text)
        self.clock.now = _local_ms(18, 6, 40)
        text = self._call("laufstatus")
        self.assertNotIn("#65 läuft", text)
        self.assertIn("nicht bekannt", text)
        self.clock.now = _local_ms(20, 6)
        self.assertNotIn("#65 läuft", self._call("laufstatus"))
        self.assertIn("bis Do 18.06. 06:39", self._call("laufstatus"))

    def test_no_running_alarm_is_only_claimed_while_the_state_can_know(self):
        self._state(_local_ms(18, 0, 1))
        self.clock.now = _local_ms(18, 5, 59)
        self.assertIn("Gerade läuft kein Wecker", self._call("laufstatus"))
        self.clock.now = _local_ms(18, 6)  # the light was to start now, and no news came
        self.assertNotIn("Gerade läuft kein Wecker", self._call("laufstatus"))
        self.assertIn("nicht bekannt", self._call("laufstatus"))

    def test_history_of_an_older_command_names_the_day(self):
        self.clock.now = _local_ms(17, 23, 59)
        record = self.service.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        self.assertIn("  23:59 pending", self._call("befehl_status", id=record.id))
        self.clock.now = _local_ms(18, 0, 5)
        self.assertIn("  Mi 17.06. 23:59 pending", self._call("befehl_status", id=record.id))


if __name__ == "__main__":
    unittest.main()
