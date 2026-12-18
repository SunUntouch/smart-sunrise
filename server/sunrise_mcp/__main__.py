"""Command line: ``python3 -m sunrise_mcp serve`` and ``python3 -m sunrise_mcp pair``.

Settings come from environment variables (see ``server/README.md``).
"""

import argparse
import logging
import os
import sys
from urllib.parse import quote

from . import auth
from .web import AppConfig, make_server
from .notify import HaPoker
from .commands import CommandQueue
from .tools import SunriseService


def _env(name, default=None, required=False):
    value = os.environ.get(name, default)
    if required and not value:
        sys.exit(f"environment variable {name} is not set")
    return value


def pair_link(public_url, token):
    """The link the bridge app opens to pair: ``smartsunrise-bridge://pair?u=<url>&t=<token>``."""
    return f"smartsunrise-bridge://pair?u={quote(public_url, safe='')}&t={quote(token, safe='')}"


def cmd_pair(_args):
    """Create a new device token (the old one stops working) and print the pairing link."""
    path = _env("SUNRISE_MCP_DEVICE_TOKEN", required=True)
    url = _env("SUNRISE_MCP_PUBLIC_URL", required=True)
    token = auth.pair_device(path)
    logging.getLogger("sunrise_mcp").info("new device token created, the old one is invalid now")
    print(pair_link(url, token))
    return 0


def cmd_serve(_args):
    """Run the HTTP server until interrupted."""
    ha_url, ha_token, phone = (_env("SUNRISE_MCP_HA_URL"), _env("SUNRISE_MCP_HA_TOKEN"),
                               _env("SUNRISE_MCP_HA_PHONE"))
    poker = HaPoker(ha_url, ha_token, phone) if ha_url and ha_token and phone else None
    if poker is None:
        logging.warning("Home Assistant not configured: no poke, the bridge only finds commands when it polls")
    service = SunriseService(CommandQueue(), poker, wait_s=float(_env("SUNRISE_MCP_WAIT_SECONDS", "20")))
    origins = [o for o in _env("SUNRISE_MCP_ALLOWED_ORIGINS", "").split(",") if o]
    config = AppConfig(_env("SUNRISE_MCP_CLIENT_TOKENS", required=True),
                       _env("SUNRISE_MCP_DEVICE_TOKEN", required=True), origins)
    server = make_server(service, config, _env("SUNRISE_MCP_HOST", "127.0.0.1"),
                         int(_env("SUNRISE_MCP_PORT", "8765")))
    logging.info("listening on %s:%s", *server.server_address[:2])
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


def main(argv=None):
    """Entry point."""
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    parser = argparse.ArgumentParser(prog="sunrise_mcp", description="MCP server for Smart Sunrise")
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("serve", help="run the server").set_defaults(fn=cmd_serve)
    sub.add_parser("pair", help="new device token and pairing link").set_defaults(fn=cmd_pair)
    args = parser.parse_args(argv)
    return args.fn(args)


if __name__ == "__main__":
    sys.exit(main())
