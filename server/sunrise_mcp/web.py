"""HTTP front: the MCP endpoint ``/mcp`` (Streamable HTTP, JSON answers) and the bridge endpoints ``/bridge/*``.

Request logs name method, path and status only; headers (and so tokens) are never logged.
"""

import json
import logging
import traceback
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from . import __version__, auth, protocol
from .commands import QueueError
from .tools import ToolError

log = logging.getLogger(__name__)

MAX_BODY = 256 * 1024
#: Text of an unexpected error for an agent. The error may have come after a command was queued.
INTERNAL_ERROR = "Interner Fehler im Server. Ob ein Befehl gestellt wurde, zeigt das Werkzeug protokoll."
PROTOCOL_VERSIONS = ("2025-06-18", "2025-03-26", "2024-11-05")


class AppConfig:
    """Paths and settings the HTTP handlers need.

    :param client_tokens_path: JSON file ``{"claude": "<token>", "zhun": "<token>"}``.
    :param device_token_path: file with the hash of the bridge token (written by ``pair``).
    :param allowed_origins: ``Origin`` values accepted on ``/mcp`` (requests without ``Origin`` always pass).
    """

    def __init__(self, client_tokens_path, device_token_path, allowed_origins=()):
        self.client_tokens_path = client_tokens_path
        self.device_token_path = device_token_path
        self.allowed_origins = frozenset(allowed_origins)


def _rpc_error(rpc_id, code, message):
    return {"jsonrpc": "2.0", "id": rpc_id, "error": {"code": code, "message": message}}


def _log_unexpected(what, exc):
    """Log an unexpected error by its class and place only: its message could hold a value of the request."""
    places = [f"{frame.name}:{frame.lineno}" for frame in traceback.extract_tb(exc.__traceback__)[-4:]]
    log.error("%s failed: %s in %s", what, type(exc).__name__, " > ".join(places))


def handle_rpc(service, client, msg):
    """Answer one JSON-RPC message for ``client``; ``None`` for notifications. An unexpected error becomes a JSON-RPC
    internal error, so that the client gets an answer and the other messages of a batch run."""
    try:
        return _dispatch(service, client, msg)
    except Exception as exc:  # the safety net
        _log_unexpected("rpc message", exc)
        return _rpc_error(_rpc_id(msg), -32603, INTERNAL_ERROR)


def _rpc_id(msg):
    """The ID to answer ``msg`` under: a string, a number or ``None`` (also for an ID JSON-RPC does not allow)."""
    rpc_id = msg.get("id") if isinstance(msg, dict) else None
    return rpc_id if isinstance(rpc_id, (str, int, float)) and not isinstance(rpc_id, bool) else None


def _dispatch(service, client, msg):
    if not isinstance(msg, dict) or msg.get("jsonrpc") != "2.0" or not isinstance(msg.get("method"), str):
        return _rpc_error(_rpc_id(msg), -32600, "Invalid Request")
    rpc_id, method, params = _rpc_id(msg), msg["method"], msg.get("params") or {}
    if rpc_id is None and msg.get("id") is not None:
        return _rpc_error(None, -32600, "Invalid Request")
    if "id" not in msg:
        return None
    if method == "initialize":
        asked = params.get("protocolVersion") if isinstance(params, dict) else None
        version = asked if asked in PROTOCOL_VERSIONS else PROTOCOL_VERSIONS[0]
        result = {"protocolVersion": version, "capabilities": {"tools": {"listChanged": False}},
                  "serverInfo": {"name": "sunrise-mcp", "version": __version__},
                  "instructions": service.instructions_for(client)}
    elif method == "ping":
        result = {}
    elif method == "tools/list":
        result = {"tools": service.listing_for(client)}
    elif method == "tools/call":
        if not isinstance(params, dict) or not isinstance(params.get("name"), str):
            return _rpc_error(rpc_id, -32602, "params.name missing")
        try:
            text, is_error = service.call(client, params["name"], params.get("arguments") or {}), False
        except ToolError as exc:
            text, is_error = str(exc), True
        result = {"content": [{"type": "text", "text": text}], "isError": is_error}
    else:
        return _rpc_error(rpc_id, -32601, "Method not found")
    return {"jsonrpc": "2.0", "id": rpc_id, "result": result}


class Handler(BaseHTTPRequestHandler):
    """Request handler; ``server.service`` and ``server.config`` are set by :func:`make_server`."""

    server_version = "sunrise-mcp"
    protocol_version = "HTTP/1.1"
    # Seconds a connection may wait for bytes, between requests and within one. Without it a body shorter than its
    # Content-Length, or a client that never finishes its headers, holds a thread forever. Longer than the 2 minutes a
    # reverse proxy such as Caddy keeps an idle upstream connection by default, so that the proxy always closes an idle
    # connection first and never sends a request into one that the server is closing. Nothing here streams or waits
    # longer: there are no server-sent events, and /bridge/next answers at once.
    timeout = 300

    def log_message(self, fmt, *args):  # noqa: D401 - BaseHTTPRequestHandler API
        """Log without headers: only method, path and status reach the log."""
        log.info("%s %s", self.address_string(), fmt % args)

    def _body_left_unread(self):
        """True if the request carries a body that this handler has not read (yet)."""
        if self.headers.get("Transfer-Encoding"):
            return getattr(self, "_body_read_for", None) is not self.headers
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            return True
        return length != 0 and getattr(self, "_body_read_for", None) is not self.headers

    def _guarded(self, handle):
        """Run ``handle`` and answer an unexpected error with 500 instead of dropping the connection."""
        self._answer_started = False
        try:
            handle()
        except OSError:
            raise  # the connection itself failed or timed out, so nobody is left to answer
        except Exception as exc:  # the safety net
            _log_unexpected(f"{self.command} request", exc)
            if self._answer_started:
                self.close_connection = True
            else:
                self._send(500, _rpc_error(None, -32603, INTERNAL_ERROR) if self.path == "/mcp"
                           else {"error": "internal error"})

    def _send(self, status, body=None):
        # A text of a request that comes back in an answer may hold half an emoji, which UTF-8 cannot carry: it becomes
        # a "?". Commands for the bridge are checked before (CommandQueue.next_for_bridge).
        data = b"" if body is None else json.dumps(body, ensure_ascii=False).encode(errors="replace")
        self._answer_started = True
        self.send_response(status)
        if body is not None:
            self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        # An answer sent before the body was read (refused token, unknown path, bad length) would leave that body on
        # the connection, and the next request on it would start with those bytes. A reverse proxy reuses connections
        # for requests of different clients, so a client without a token could prefix another client's request
        # (request desync). Such a connection is closed instead.
        if self._body_left_unread():
            self.send_header("Connection", "close")
            self.close_connection = True
        self.end_headers()
        self.wfile.write(data)

    def _read_json(self):
        length = int(self.headers.get("Content-Length") or 0)
        if self.headers.get("Transfer-Encoding") or length <= 0 or length > MAX_BODY:
            raise ValueError("bad body length")
        data = self.rfile.read(length)
        self._body_read_for = self.headers
        try:
            return json.loads(data)
        except RecursionError as exc:
            raise ValueError("nested too deeply") from exc

    def _note_pairing(self):
        self.server.service.queue.set_pairing(auth.stored_device_hash(self.server.config.device_token_path))

    def _device_ok(self):
        token = auth.bearer_token(self.headers.get("Authorization"))
        if auth.device_token_valid(self.server.config.device_token_path, token):
            self._note_pairing()
            return True
        self._send(401, {"error": "unauthorized"})
        return False

    def do_GET(self):  # noqa: N802 - BaseHTTPRequestHandler API
        """``GET /bridge/next``; ``GET /mcp`` is not offered (no server-sent events)."""
        self._guarded(self._get)

    def _get(self):
        if self.path == "/bridge/next":
            if self._device_ok():
                cmd = self.server.service.queue.next_for_bridge()
                self._send(200, cmd) if cmd else self._send(204)
        elif self.path == "/mcp":
            self._send(405, {"error": "method not allowed"})
        else:
            self._send(404, {"error": "not found"})

    def do_DELETE(self):  # noqa: N802 - BaseHTTPRequestHandler API
        """No sessions to end."""
        self._send(405 if self.path == "/mcp" else 404, {"error": "not supported"})

    def do_POST(self):  # noqa: N802 - BaseHTTPRequestHandler API
        """``POST /mcp``, ``/bridge/result`` and ``/bridge/snapshot``."""
        self._guarded(self._post)

    def _post(self):
        if self.path == "/mcp":
            self._post_mcp()
        elif self.path in ("/bridge/result", "/bridge/snapshot"):
            if self._device_ok():
                self._post_bridge()
        else:
            self._send(404, {"error": "not found"})

    def _post_bridge(self):
        queue = self.server.service.queue
        try:
            body = self._read_json()
            if not self._device_ok():  # paired anew while the body was on its way: it comes from the old phone
                return
            if self.path == "/bridge/result":
                record = queue.accept_result(body)
                log.info("result for %s: %s %s", record.id, record.status, record.reason or "")
            else:
                queue.put_snapshot(body)
        except (ValueError, protocol.ProtocolError) as exc:
            self._send(400, {"error": "bad request", "detail": str(exc)})
        except QueueError as exc:
            self._send(404 if exc.code == "unknown" else 409, {"error": exc.code})
        else:
            self._send(204)

    def _post_mcp(self):
        origin = self.headers.get("Origin")
        if origin is not None and origin not in self.server.config.allowed_origins:
            self._send(403, {"error": "origin not allowed"})
            return
        try:
            tokens = auth.load_client_tokens(self.server.config.client_tokens_path)
        except (OSError, ValueError):
            log.error("client token file cannot be read")
            self._send(500, {"error": "server misconfigured"})
            return
        client = auth.client_for_token(tokens, auth.bearer_token(self.headers.get("Authorization")))
        if client is None:
            self._send(401, {"error": "unauthorized"})
            return
        self._note_pairing()
        try:
            msg = self._read_json()
        except ValueError:
            self._send(400, _rpc_error(None, -32700, "Parse error"))
            return
        if isinstance(msg, list):
            answers = [a for a in (handle_rpc(self.server.service, client, m) for m in msg) if a is not None]
            self._send(200, answers) if answers else self._send(202)
            return
        answer = handle_rpc(self.server.service, client, msg)
        self._send(200, answer) if answer is not None else self._send(202)


def make_server(service, config, host="127.0.0.1", port=8765):
    """Create the threading HTTP server (``port=0`` picks a free port)."""
    server = ThreadingHTTPServer((host, port), Handler)
    server.daemon_threads = True
    server.service, server.config = service, config
    return server
