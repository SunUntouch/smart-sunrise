"""HTTP front: the MCP endpoint ``/mcp`` (Streamable HTTP, JSON answers) and the bridge endpoints ``/bridge/*``.

Request logs name method, path and status only; headers (and so tokens) are never logged.
"""

import json
import logging
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from . import __version__, auth, protocol
from .commands import QueueError
from .tools import ToolError

log = logging.getLogger(__name__)

MAX_BODY = 256 * 1024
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


def handle_rpc(service, client, msg):
    """Answer one JSON-RPC message for ``client``; ``None`` for notifications."""
    if not isinstance(msg, dict) or msg.get("jsonrpc") != "2.0" or not isinstance(msg.get("method"), str):
        return _rpc_error(msg.get("id") if isinstance(msg, dict) else None, -32600, "Invalid Request")
    rpc_id, method, params = msg.get("id"), msg["method"], msg.get("params") or {}
    if "id" not in msg:
        return None
    if method == "initialize":
        asked = params.get("protocolVersion") if isinstance(params, dict) else None
        version = asked if asked in PROTOCOL_VERSIONS else PROTOCOL_VERSIONS[0]
        result = {"protocolVersion": version, "capabilities": {"tools": {"listChanged": False}},
                  "serverInfo": {"name": "sunrise-mcp", "version": __version__},
                  "instructions": "Fernsteuerung des Smart-Sunrise-Weckers. Nur Status done heißt ausgeführt."}
    elif method == "ping":
        result = {}
    elif method == "tools/list":
        result = {"tools": [t.listing() for t in service.tools_for(client)]}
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

    def log_message(self, fmt, *args):  # noqa: D401 - BaseHTTPRequestHandler API
        """Log without headers: only method, path and status reach the log."""
        log.info("%s %s", self.address_string(), fmt % args)

    def _send(self, status, body=None):
        data = b"" if body is None else json.dumps(body, ensure_ascii=False).encode()
        self.send_response(status)
        if body is not None:
            self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _read_json(self):
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0 or length > MAX_BODY:
            raise ValueError("bad body length")
        return json.loads(self.rfile.read(length))

    def _device_ok(self):
        token = auth.bearer_token(self.headers.get("Authorization"))
        if auth.device_token_valid(self.server.config.device_token_path, token):
            return True
        self._send(401, {"error": "unauthorized"})
        return False

    def do_GET(self):  # noqa: N802 - BaseHTTPRequestHandler API
        """``GET /bridge/next``; ``GET /mcp`` is not offered (no server-sent events)."""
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
