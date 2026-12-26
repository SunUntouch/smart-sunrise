"""HTTP level: groups per client token, the bridge endpoints, the Home Assistant poke, pairing and token-free logs."""

import contextlib
import io
import json
import logging
import re
import os
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from unittest import mock

from sunrise_mcp import __main__ as cli
from sunrise_mcp import auth
from sunrise_mcp.notify import BRIDGE_PACKAGE, POLL_ACTION, HaPoker
from sunrise_mcp.web import AppConfig, Handler, make_server
from tests.helpers import SNAPSHOT, make_service, result

CLAUDE_TOKEN = "claude-token-0123456789abcdef"
ZHUN_TOKEN = "zhun-token-0123456789abcdef"
HA_TOKEN = "ha-long-lived-token-0123456789"

_NO_PROXY = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def _request(url, method="GET", body=None, token=None, headers=None):
    data = None if body is None else (body if isinstance(body, bytes) else json.dumps(body).encode())
    req = urllib.request.Request(url, data=data, method=method, headers=headers or {})
    if data is not None:
        req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with _NO_PROXY.open(req, timeout=5) as resp:
            raw = resp.read()
            return resp.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as exc:
        raw = exc.read()
        return exc.code, json.loads(raw) if raw else None


class _FakeHa(BaseHTTPRequestHandler):
    """Records what the poke sends; answers with ``server.answer``."""

    def do_POST(self):  # noqa: N802
        length = int(self.headers["Content-Length"])
        self.server.calls.append((self.path, self.headers.get("Authorization"), json.loads(self.rfile.read(length))))
        self.send_response(self.server.answer)
        self.send_header("Content-Length", "2")
        self.end_headers()
        self.wfile.write(b"[]")

    def log_message(self, *args):
        pass


def _serve(server):
    thread = threading.Thread(target=server.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True)
    thread.start()
    return thread


class ServerTestCase(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        tokens = os.path.join(self.tmp.name, "clients.json")
        with open(tokens, "w", encoding="utf-8") as fh:
            json.dump({"claude": CLAUDE_TOKEN, "zhun": ZHUN_TOKEN}, fh)
        self.device_path = os.path.join(self.tmp.name, "device")
        self.device_token = auth.pair_device(self.device_path)
        self.ha = ThreadingHTTPServer(("127.0.0.1", 0), _FakeHa)
        self.ha.calls, self.ha.answer = [], 200
        _serve(self.ha)
        self.addCleanup(self.ha.server_close)
        self.addCleanup(self.ha.shutdown)
        poker = HaPoker(f"http://127.0.0.1:{self.ha.server_address[1]}", HA_TOKEN, "pixel")
        self.service, self.clock, self.ids = make_service(poker=poker)
        self.server = make_server(self.service, AppConfig(tokens, self.device_path), port=0)
        _serve(self.server)
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)
        self.base = f"http://127.0.0.1:{self.server.server_address[1]}"

    def rpc(self, token, method, params=None, rpc_id=1):
        msg = {"jsonrpc": "2.0", "id": rpc_id, "method": method}
        if params is not None:
            msg["params"] = params
        return _request(self.base + "/mcp", "POST", msg, token)

    def call_tool(self, token, name, arguments):
        status, body = self.rpc(token, "tools/call", {"name": name, "arguments": arguments})
        self.assertEqual(status, 200)
        return body["result"]


class McpTest(ServerTestCase):
    def test_initialize(self):
        status, body = self.rpc(CLAUDE_TOKEN, "initialize", {"protocolVersion": "2025-06-18", "capabilities": {},
                                                             "clientInfo": {"name": "t", "version": "1"}})
        self.assertEqual(status, 200)
        self.assertEqual(body["result"]["protocolVersion"], "2025-06-18")
        self.assertIn("tools", body["result"]["capabilities"])
        status, _ = _request(self.base + "/mcp", "POST", {"jsonrpc": "2.0", "method": "notifications/initialized"},
                             CLAUDE_TOKEN)
        self.assertEqual(status, 202)

    def test_without_or_with_wrong_token(self):
        self.assertEqual(self.rpc(None, "tools/list")[0], 401)
        self.assertEqual(self.rpc("wrong-token-0123456789", "tools/list")[0], 401)
        self.assertEqual(self.rpc(self.device_token, "tools/list")[0], 401)

    def test_foreign_origin_refused(self):
        status, _ = _request(self.base + "/mcp", "POST", {"jsonrpc": "2.0", "id": 1, "method": "ping"},
                             CLAUDE_TOKEN, {"Origin": "http://evil.example"})
        self.assertEqual(status, 403)

    def test_groups_per_token(self):
        _, body = self.rpc(CLAUDE_TOKEN, "tools/list")
        claude_tools = {t["name"] for t in body["result"]["tools"]}
        self.assertEqual(len(claude_tools), 16)
        _, body = self.rpc(ZHUN_TOKEN, "tools/list")
        zhun_tools = {t["name"] for t in body["result"]["tools"]}
        self.assertEqual(zhun_tools, {"wecker_liste", "naechster_wecker", "laufstatus", "befehl_status", "protokoll"})
        for tool, args in [("wecker_ausschalten", {"id": 65}), ("wecker_anlegen", {"uhrzeit": "06:30"}),
                           ("wecker_loeschen_vorschau", {"id": 65}), ("stoppen", {"id": 65})]:
            with self.subTest(tool=tool):
                res = self.call_tool(ZHUN_TOKEN, tool, args)
                self.assertTrue(res["isError"])
                self.assertIn("nicht freigegeben", res["content"][0]["text"])
        self.assertEqual(self.service.queue.records_since(0), [], "zhun's write attempts queued nothing")
        self.assertEqual(self.ha.calls, [], "and poked nobody")

    def test_descriptions_name_the_guardrails(self):
        _, body = self.rpc(CLAUDE_TOKEN, "tools/list")
        for tool in body["result"]["tools"]:
            if tool["name"] in ("wecker_ausschalten", "wecker_aendern", "wecker_loeschen_bestaetigen", "stoppen"):
                self.assertIn("Schutzfenster", tool["description"])
                self.assertIn("rückgängig", tool["description"])
                self.assertIn("nichts geändert", tool["description"])

    def test_read_only_client_is_told_what_it_cannot_do(self):
        init = {"protocolVersion": "2025-06-18", "capabilities": {}, "clientInfo": {"name": "t", "version": "1"}}
        _, body = self.rpc(ZHUN_TOKEN, "initialize", init)
        text = body["result"]["instructions"]
        self.assertIn("kann nur lesen", text)
        self.assertIn("biete nichts anderes an", text)
        _, body = self.rpc(ZHUN_TOKEN, "tools/list")
        for tool in body["result"]["tools"]:
            with self.subTest(tool=tool["name"]):
                self.assertIn("kann nur lesen", tool["description"])

    def test_full_client_listing_and_instructions_unchanged(self):
        init = {"protocolVersion": "2025-06-18", "capabilities": {}, "clientInfo": {"name": "t", "version": "1"}}
        _, body = self.rpc(CLAUDE_TOKEN, "initialize", init)
        self.assertNotIn("nur lesen", body["result"]["instructions"])
        self.assertNotIn("darf nicht", body["result"]["instructions"])
        _, body = self.rpc(CLAUDE_TOKEN, "tools/list")
        for tool in body["result"]["tools"]:
            with self.subTest(tool=tool["name"]):
                self.assertNotIn("nur lesen", tool["description"])

    def test_client_with_some_write_groups_gets_the_missing_ones_named(self):
        with mock.patch.dict(auth.CLIENT_GROUPS, {"zhun": frozenset({1, 2})}):
            text = self.service.instructions_for("zhun")
            self.assertIn("anlegen, ändern oder löschen", text)
            self.assertIn("laufenden Wecker steuern", text)
            self.assertNotIn("ein- oder ausschalten", text)
            self.assertNotIn("nur lesen", self.service.listing_for("zhun")[0]["description"])


class BridgeTest(ServerTestCase):
    def test_bridge_needs_device_token(self):
        self.assertEqual(_request(self.base + "/bridge/next")[0], 401)
        self.assertEqual(_request(self.base + "/bridge/next", token=CLAUDE_TOKEN)[0], 401)
        self.assertEqual(_request(self.base + "/bridge/snapshot", "POST", SNAPSHOT, ZHUN_TOKEN)[0], 401)

    def test_full_round_trip_with_poke(self):
        self.assertEqual(_request(self.base + "/bridge/next", token=self.device_token)[0], 204)
        res = self.call_tool(CLAUDE_TOKEN, "wecker_ausschalten", {"id": 65})
        self.assertFalse(res["isError"])
        self.assertEqual(len(self.ha.calls), 1)
        path, authorization, payload = self.ha.calls[0]
        self.assertEqual(path, "/api/services/notify/mobile_app_pixel")
        self.assertEqual(authorization, f"Bearer {HA_TOKEN}")
        self.assertEqual(payload["message"], "command_broadcast_intent")
        self.assertEqual(payload["data"]["intent_package_name"], BRIDGE_PACKAGE)
        self.assertEqual(payload["data"]["intent_action"], POLL_ACTION)
        self.assertEqual(payload["data"]["priority"], "high")
        self.assertNotIn("alarm", json.dumps(payload), "the poke carries no command")

        status, cmd = _request(self.base + "/bridge/next", token=self.device_token)
        self.assertEqual((status, cmd["op"], cmd["args"]), (200, "alarm.disable", {"alarmId": 65}))
        status, _ = _request(self.base + "/bridge/result", "POST", result(cmd["id"], snapshot=SNAPSHOT),
                             self.device_token)
        self.assertEqual(status, 204)
        text = self.call_tool(ZHUN_TOKEN, "befehl_status", {"id": cmd["id"]})["content"][0]["text"]
        self.assertIn("done", text)
        self.assertEqual(_request(self.base + "/bridge/result", "POST", result(cmd["id"]), self.device_token)[0], 409)
        self.assertEqual(_request(self.base + "/bridge/result", "POST", result("x"), self.device_token)[0], 404)
        self.assertEqual(_request(self.base + "/bridge/result", "POST", {"id": cmd["id"]}, self.device_token)[0], 400)
        self.assertEqual(_request(self.base + "/bridge/result", "POST", b"{", self.device_token)[0], 400)

    def test_snapshot_endpoint_fills_cache(self):
        self.assertEqual(_request(self.base + "/bridge/snapshot", "POST", SNAPSHOT, self.device_token)[0], 204)
        text = self.call_tool(ZHUN_TOKEN, "wecker_liste", {})["content"][0]["text"]
        self.assertIn("Stand: ", text)
        self.assertIn("Work", text)
        self.assertEqual(_request(self.base + "/bridge/snapshot", "POST", {"alarms": 1}, self.device_token)[0], 400)

    def test_pairing_again_invalidates_the_old_token(self):
        old = self.device_token
        new = auth.pair_device(self.device_path)
        self.assertEqual(_request(self.base + "/bridge/next", token=old)[0], 401)
        self.assertEqual(_request(self.base + "/bridge/next", token=new)[0], 204)
        with open(self.device_path, encoding="utf-8") as fh:
            self.assertNotIn(new, fh.read(), "only a hash is stored")


    def _pair_in_another_process(self):
        """What ``pair`` does: it only writes the token file, the running server gets no call. Returns the token."""
        env = {"SUNRISE_MCP_DEVICE_TOKEN": self.device_path, "SUNRISE_MCP_PUBLIC_URL": "https://example.test"}
        out = io.StringIO()
        with mock.patch.dict(os.environ, env), contextlib.redirect_stdout(out), \
                mock.patch.object(cli.logging, "basicConfig"):
            self.assertEqual(cli.main(["pair"]), 0)
        return out.getvalue().strip().split("&t=")[1]

    def test_pairing_again_drops_the_cached_snapshot(self):
        _request(self.base + "/bridge/snapshot", "POST", SNAPSHOT, self.device_token)
        self.assertIn("Work", self.call_tool(ZHUN_TOKEN, "wecker_liste", {})["content"][0]["text"])
        new = self._pair_in_another_process()
        text = self.call_tool(ZHUN_TOKEN, "wecker_liste", {})["content"][0]["text"]
        self.assertIn("Noch kein Stand", text, "also before the new phone calls")
        older = {**SNAPSHOT, "takenAt": SNAPSHOT["takenAt"] - 1000}
        self.assertEqual(_request(self.base + "/bridge/snapshot", "POST", older, new)[0], 204)
        for _ in range(2):
            self.assertIn("Work", self.call_tool(ZHUN_TOKEN, "wecker_liste", {})["content"][0]["text"])

    def test_body_that_arrives_after_a_new_pairing_is_refused(self):
        read_json = Handler._read_json

        def pair_while_the_body_is_on_its_way(handler):
            self._pair_in_another_process()
            return read_json(handler)

        with mock.patch.object(Handler, "_read_json", pair_while_the_body_is_on_its_way):
            self.assertEqual(_request(self.base + "/bridge/snapshot", "POST", SNAPSHOT, self.device_token)[0], 401)
        self.assertIsNone(self.service.queue.snapshot)


class BrokenInputTest(ServerTestCase):
    """Broken input with a valid token gets a clean answer, never a dropped connection (smart-sunrise#166)."""

    def test_wrong_argument_types_are_refused_by_the_schema(self):
        for tool, args, hint in [
                ("befehl_status", {"id": ["x"]}, "id"), ("befehl_status", {"id": 5}, "id"),
                ("wecker_liste", {"frisch": "nein"}, "frisch"), ("protokoll", {"stunden": "24"}, "stunden"),
                ("protokoll", {"stunden": 169}, "stunden"), ("wecker_einschalten", {"id": True}, "id"),
                ("wecker_einschalten", {"id": 65.0}, "id"), ("wecker_loeschen_vorschau", {"id": 0}, "id"),
                ("wecker_loeschen_bestaetigen", {"code": 123456}, "code"),
                ("wecker_anlegen", {"uhrzeit": "06:30\n"}, "uhrzeit"),
                ("wecker_anlegen", {"uhrzeit": "06:30", "tage": [1, "2"]}, "tage"),
                ("wecker_anlegen", {"uhrzeit": "06:30", "tage": [1, 1]}, "tage"),
                ("wecker_anlegen", {"uhrzeit": "06:30", "name": "x" * 101}, "name"),
                ("wecker_anlegen", {"uhrzeit": "06:30", "licht": 1}, "licht")]:
            with self.subTest(tool=tool, args=args):
                res = self.call_tool(CLAUDE_TOKEN, tool, args)
                self.assertTrue(res["isError"])
                self.assertIn(hint, res["content"][0]["text"])
        self.assertEqual(self.service.queue.records_since(0), [])

    def test_half_an_emoji_is_refused_before_it_is_queued(self):
        for tool, args in [("wecker_anlegen", {"uhrzeit": "06:30", "name": "a\ud83d"}),
                           ("wecker_aendern", {"id": 65, "name": "\ude00"}), ("befehl_status", {"id": "\ud83d"})]:
            with self.subTest(tool=tool):
                res = self.call_tool(CLAUDE_TOKEN, tool, args)
                self.assertTrue(res["isError"])
                self.assertIn("Emoji", res["content"][0]["text"])
        self.assertEqual(_request(self.base + "/bridge/next", token=self.device_token)[0], 204)
        res = self.call_tool(CLAUDE_TOKEN, "wecker_anlegen", {"uhrzeit": "06:30", "name": "a\U0001f600"})
        self.assertFalse(res["isError"], "a whole emoji is fine")
        _, cmd = _request(self.base + "/bridge/next", token=self.device_token)
        self.assertEqual(cmd["args"]["name"], "a\U0001f600")

    def test_half_an_emoji_in_the_echo_of_an_error_still_gets_an_answer(self):
        self.assertTrue(self.call_tool(CLAUDE_TOKEN, "wecker_liste", {"\ud83d": 1})["isError"])
        self.assertTrue(self.call_tool(CLAUDE_TOKEN, "\ud83d", {})["isError"])

    def test_deeply_nested_json(self):
        for deep in (b"[" * 100_000, b'{"a":' * 40_000):
            status, body = _request(self.base + "/mcp", "POST", deep, CLAUDE_TOKEN)
            self.assertEqual((status, body["error"]["code"]), (400, -32700))
            for path in ("/bridge/result", "/bridge/snapshot"):
                self.assertEqual(_request(self.base + path, "POST", deep, self.device_token)[0], 400)

    def test_rpc_id_must_be_a_plain_value(self):
        for rpc_id in ([1], {"a": 1}, True):
            status, body = self.rpc(CLAUDE_TOKEN, "ping", rpc_id=rpc_id)
            self.assertEqual((status, body["id"], body["error"]["code"]), (200, None, -32600))

    def test_snapshot_the_tools_cannot_show_is_refused(self):
        _request(self.base + "/bridge/snapshot", "POST", SNAPSHOT, self.device_token)
        for bad in ({"days": [9]}, {"days": None}, {"time": 630}, {"time": "6:30"}, {"name": None}, {"enabled": 1},
                    {"name": "\ud83d"}, {"nextRun": {"lightStart": None, "alarmTime": 10 ** 30}},
                    {"nextRun": {"lightStart": "06:00", "alarmTime": 1781845200000}}, {"skippedDate": 5}):
            with self.subTest(bad=bad):
                snap = {**SNAPSHOT, "alarms": [{**SNAPSHOT["alarms"][0], **bad}]}
                self.assertEqual(_request(self.base + "/bridge/snapshot", "POST", snap, self.device_token)[0], 400)
        text = self.call_tool(ZHUN_TOKEN, "wecker_liste", {})["content"][0]["text"]
        self.assertIn("Work", text, "the good snapshot is still there")

    def test_status_of_the_wrong_type_in_a_result(self):
        self.assertEqual(_request(self.base + "/bridge/result", "POST", result("x", status=["done"]),
                                  self.device_token)[0], 400)

    def test_unsendable_command_is_not_delivered_and_blocks_nobody(self):
        broken = self.service.queue.enqueue("alarm.create", {"time": "06:30", "name": "a"}, "claude")
        good = self.service.queue.enqueue("alarm.enable", {"alarmId": 65}, "claude")
        broken.command["args"]["name"] = "a\ud83d"  # stands for a gap in the checks
        with self.assertLogs("sunrise_mcp", logging.ERROR):
            status, cmd = _request(self.base + "/bridge/next", token=self.device_token)
        self.assertEqual((status, cmd["id"]), (200, good.id))
        self.assertEqual((broken.status, broken.reason), ("refused", "invalid"))
        self.assertNotIn("delivered", [status for _, status, _ in broken.history])

    def test_unexpected_error_gets_an_answer_without_details(self):
        value = "text of the request"
        with mock.patch.object(self.service.queue, "records_since", side_effect=KeyError(value)), \
                self.assertLogs("sunrise_mcp", logging.ERROR) as logs:
            status, body = self.rpc(CLAUDE_TOKEN, "tools/call", {"name": "protokoll", "arguments": {}}, rpc_id=7)
        self.assertEqual((status, body["id"], body["error"]["code"]), (200, 7, -32603))
        self.assertIn("KeyError", "\n".join(logs.output))
        self.assertNotIn(value, json.dumps(body) + "\n".join(logs.output))

        for path, method, attr in (("/bridge/next", "GET", "next_for_bridge"),
                                   ("/bridge/snapshot", "POST", "put_snapshot")):
            with self.subTest(path=path), \
                    mock.patch.object(self.service.queue, attr, side_effect=KeyError(value)), \
                    self.assertLogs("sunrise_mcp", logging.ERROR) as logs:
                status, body = _request(self.base + path, method, SNAPSHOT if method == "POST" else None,
                                        self.device_token)
                self.assertEqual((status, body), (500, {"error": "internal error"}))
                self.assertNotIn(value, "\n".join(logs.output))

    def test_one_failing_call_of_a_batch_does_not_take_the_others_along(self):
        calls = [{"jsonrpc": "2.0", "id": i, "method": "tools/call", "params": {"name": name, "arguments": {}}}
                 for i, name in enumerate(("protokoll", "naechster_wecker"))]
        with mock.patch.object(self.service.queue, "records_since", side_effect=KeyError("x")), \
                self.assertLogs("sunrise_mcp", logging.ERROR):
            status, body = _request(self.base + "/mcp", "POST", calls, CLAUDE_TOKEN)
        self.assertEqual(status, 200)
        self.assertEqual(["error" in answer for answer in body], [True, False])


class PokeTest(ServerTestCase):
    def test_failed_poke_returns_false_and_changes_nothing(self):
        self.ha.answer = 500
        poker = HaPoker(f"http://127.0.0.1:{self.ha.server_address[1]}", HA_TOKEN, "pixel")
        with self.assertLogs("sunrise_mcp", logging.WARNING) as logs:
            self.assertFalse(poker.poke())
        self.assertNotIn(HA_TOKEN, "\n".join(logs.output))
        unreachable = HaPoker("http://127.0.0.1:9", HA_TOKEN, "pixel", timeout_s=1)
        with self.assertLogs("sunrise_mcp", logging.WARNING):
            self.assertFalse(unreachable.poke())


class KeepAliveTest(ServerTestCase):
    """A body the server did not read must never be taken as the start of the next request on the same connection.

    A reverse proxy (Caddy) reuses its connections to the service for requests of different clients. If a refused
    request left its body unread, those bytes would be parsed as the start of the next request: a client without a
    token could put its own text in front of the request of the bridge or of another client (request desync).
    """

    def _raw(self, payload):
        import socket
        with socket.create_connection(("127.0.0.1", self.server.server_address[1]), timeout=5) as sock:
            sock.sendall(payload)
            chunks = []
            while True:
                try:
                    data = sock.recv(65536)
                except socket.timeout:
                    break
                if not data:
                    break
                chunks.append(data)
            return b"".join(chunks).decode("latin-1")

    def _smuggle_after(self, first):
        body = b"GET /bridge/next HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer " + self.device_token.encode() + b"\r\n\r\n"
        head = first + b"\r\nHost: x\r\nContent-Type: application/json\r\nContent-Length: " + str(len(body)).encode()
        return self._raw(head + b"\r\n\r\n" + body)

    def assert_body_not_parsed(self, answer):
        statuses = re.findall(r"HTTP/1\.1 \d{3} [A-Za-z ]*?(?=\r\n)", answer)
        self.assertEqual(len(statuses), 1, answer)
        self.assertIn("Connection: close", answer)

    def test_refused_without_token_closes_instead_of_parsing_the_body(self):
        self.assert_body_not_parsed(self._smuggle_after(b"POST /mcp HTTP/1.1"))

    def test_refused_bridge_post_closes(self):
        self.assert_body_not_parsed(self._smuggle_after(b"POST /bridge/result HTTP/1.1"))

    def test_unknown_path_closes(self):
        self.assert_body_not_parsed(self._smuggle_after(b"POST /nope HTTP/1.1"))

    def test_read_body_keeps_the_connection(self):
        msg = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "ping"}).encode()
        req = (b"POST /mcp HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer " + CLAUDE_TOKEN.encode()
               + b"\r\nContent-Type: application/json\r\nContent-Length: " + str(len(msg)).encode() + b"\r\n\r\n" + msg)
        answer = self._raw(req + b"GET /nope HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n")
        statuses = re.findall(r"HTTP/1\.1 \d{3} [A-Za-z ]*?(?=\r\n)", answer)
        self.assertEqual(statuses, ["HTTP/1.1 200 OK", "HTTP/1.1 404 Not Found"], answer)


class SocketTimeoutTest(ServerTestCase):
    """A connection that stops sending is closed after ``Handler.timeout`` instead of holding a thread forever."""

    def setUp(self):
        super().setUp()
        patcher = mock.patch.object(Handler, "timeout", 0.5)
        patcher.start()
        self.addCleanup(patcher.stop)

    def _closed_within(self, payload, seconds):
        """Send ``payload``, then wait: True if the server closes the connection within ``seconds``."""
        import socket
        import time
        with socket.create_connection(("127.0.0.1", self.server.server_address[1]), timeout=seconds) as sock:
            sock.sendall(payload)
            started = time.monotonic()
            try:
                while sock.recv(65536):
                    pass
            except socket.timeout:
                return False
            return time.monotonic() - started < seconds

    def test_body_shorter_than_its_length_is_given_up(self):
        head = (b"POST /mcp HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer " + CLAUDE_TOKEN.encode()
                + b"\r\nContent-Type: application/json\r\nContent-Length: 1000\r\n\r\n")
        self.assertTrue(self._closed_within(head + b'{"jsonrpc"', 5))

    def test_unfinished_headers_are_given_up(self):
        self.assertTrue(self._closed_within(b"POST /mcp HTTP/1.1\r\nHost: x\r\n", 5))

    def test_complete_request_is_answered_before_the_timeout(self):
        status, _ = self.rpc(CLAUDE_TOKEN, "ping")
        self.assertEqual(status, 200)


class TimeoutSettingTest(unittest.TestCase):
    def test_server_keeps_idle_connections_longer_than_caddy(self):
        # Caddy keeps an idle upstream connection for 2 minutes by default and must always be the one to close it.
        self.assertGreater(Handler.timeout, 120)


class TokenLogTest(ServerTestCase):
    def test_tokens_never_reach_the_log(self):
        with self.assertLogs("sunrise_mcp", logging.DEBUG) as logs:
            self.rpc(CLAUDE_TOKEN, "tools/list")
            self.rpc("wrong-token-0123456789", "tools/list")
            self.call_tool(CLAUDE_TOKEN, "wecker_einschalten", {"id": 65})
            _, cmd = _request(self.base + "/bridge/next", token=self.device_token)
            _request(self.base + "/bridge/result", "POST", result(cmd["id"]), self.device_token)
            _request(self.base + "/bridge/next", token="wrong-device-token")
            self.ha.answer = 401
            self.call_tool(CLAUDE_TOKEN, "wecker_ausschalten", {"id": 65})
            env = {"SUNRISE_MCP_DEVICE_TOKEN": self.device_path, "SUNRISE_MCP_PUBLIC_URL": "https://example.test/x"}
            out = io.StringIO()
            with mock.patch.dict(os.environ, env), contextlib.redirect_stdout(out), \
                    mock.patch.object(cli.logging, "basicConfig"):
                self.assertEqual(cli.main(["pair"]), 0)
        link = out.getvalue().strip()
        self.assertTrue(link.startswith("smartsunrise-bridge://pair?u=https%3A%2F%2Fexample.test%2Fx&t="))
        new_token = link.split("&t=")[1]
        text = "\n".join(logs.output)
        self.assertIn("GET /bridge/next", text, "requests are logged")
        for secret in (CLAUDE_TOKEN, ZHUN_TOKEN, HA_TOKEN, self.device_token, new_token, "wrong-token-0123456789",
                       "wrong-device-token"):
            self.assertNotIn(secret, text)
        self.assertEqual(_request(self.base + "/bridge/next", token=new_token)[0], 200, "the new token works")


if __name__ == "__main__":
    unittest.main()
