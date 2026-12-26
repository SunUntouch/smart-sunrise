"""Client tokens (MCP) and the device token (bridge). Tokens are compared with :func:`hmac.compare_digest` and
never logged."""

import hashlib
import hmac
import json
import logging
import os
import secrets

log = logging.getLogger(__name__)

#: Tool groups each client may use. Clients not named here get no access.
CLIENT_GROUPS = {
    "claude": frozenset({1, 2, 3, 4}),
    "zhun": frozenset({1}),
}


def load_client_tokens(path):
    """Read ``{"<client>": "<token>", ...}`` from ``path``; unknown client names and empty tokens are skipped."""
    with open(path, encoding="utf-8") as fh:
        data = json.load(fh)
    tokens = {}
    for client, token in data.items():
        if client not in CLIENT_GROUPS:
            log.warning("client %r in the token file has no groups, skipped", client)
        elif not isinstance(token, str) or len(token) < 16:
            log.warning("token of client %r is missing or shorter than 16 characters, skipped", client)
        else:
            tokens[client] = token
    return tokens


def bearer_token(header_value):
    """Return the token of an ``Authorization: Bearer <token>`` header, or ``None``."""
    if not header_value or not header_value.startswith("Bearer "):
        return None
    return header_value[len("Bearer "):].strip() or None


def client_for_token(tokens, presented):
    """Return the client whose token equals ``presented`` (constant-time per entry), or ``None``."""
    if not presented:
        return None
    found = None
    for client, token in tokens.items():
        if hmac.compare_digest(token.encode(), presented.encode()):
            found = client
    return found


def _hash(token):
    return hashlib.sha256(token.encode()).hexdigest()


def pair_device(path):
    """Create a new device token, store only its SHA-256 in ``path`` (the old token stops working) and return it."""
    token = secrets.token_urlsafe(32)
    tmp = path + ".tmp"
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as fh:
        fh.write(_hash(token) + "\n")
    os.replace(tmp, path)
    return token


def stored_device_hash(path):
    """Return the hash of the current device token, which changes with every pairing, or ``None`` without one."""
    try:
        with open(path, encoding="utf-8") as fh:
            return fh.read().strip() or None
    except OSError:
        return None


def device_token_valid(path, presented):
    """Return whether ``presented`` is the current device token (the file is read on every call)."""
    if not presented:
        return False
    stored = stored_device_hash(path)
    return stored is not None and hmac.compare_digest(stored, _hash(presented))
