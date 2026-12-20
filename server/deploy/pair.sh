#!/bin/bash
# Creates a new device token as the service user and prints the pairing link (the old token stops working at once).
# Run: sudo bash /opt/sunrise-mcp/deploy/pair.sh   The link holds the token: show it only to the phone (open it there
# or as a QR code), do not paste it anywhere else.
set -euo pipefail
set -a
# shellcheck disable=SC1091
. /etc/sunrise-mcp/env
set +a
install -d -m 700 -o sunrisemcp -g sunrisemcp "$(dirname "$SUNRISE_MCP_DEVICE_TOKEN")"
cd /opt/sunrise-mcp
exec setpriv --reuid=sunrisemcp --regid=sunrisemcp --clear-groups \
    env -i PATH=/usr/bin:/bin \
    SUNRISE_MCP_DEVICE_TOKEN="$SUNRISE_MCP_DEVICE_TOKEN" SUNRISE_MCP_PUBLIC_URL="$SUNRISE_MCP_PUBLIC_URL" \
    /usr/bin/python3 -s -m sunrise_mcp pair
