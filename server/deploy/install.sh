#!/bin/bash
# Installs or updates sunrise-mcp as a systemd service. Run from the unpacked server folder: sudo bash deploy/install.sh
# Idempotent: keeps /etc/sunrise-mcp/env and existing client tokens, adds a token for a missing client. Never prints a
# token. On the first run it writes an env template and stops: fill in at least SUNRISE_MCP_PUBLIC_URL, then run again.
set -euo pipefail
cd "$(dirname "$0")/.."

CLIENTS="claude zhun"   # one bearer token per MCP client, groups are fixed in sunrise_mcp/auth.py
CONF=/etc/sunrise-mcp
ENV_FILE=$CONF/env
TOKENS=$CONF/clients.json

id sunrisemcp >/dev/null 2>&1 || useradd --system --home-dir /nonexistent --no-create-home --shell /usr/sbin/nologin sunrisemcp

install -d -m 755 /opt/sunrise-mcp
rm -rf /opt/sunrise-mcp/sunrise_mcp
cp -r sunrise_mcp /opt/sunrise-mcp/
install -d -m 755 /opt/sunrise-mcp/deploy
install -m 755 deploy/pair.sh /opt/sunrise-mcp/deploy/pair.sh
find /opt/sunrise-mcp -name __pycache__ -prune -exec rm -rf {} +
chown -R root:root /opt/sunrise-mcp
chmod -R u=rwX,go=rX /opt/sunrise-mcp

install -d -m 750 -o root -g sunrisemcp "$CONF"
if [ ! -f "$ENV_FILE" ]; then
    umask 077
    cat > "$ENV_FILE" <<'EOF'
# sunrise-mcp settings (see server/README.md). Root 600: systemd reads it before switching to the service user.
SUNRISE_MCP_PUBLIC_URL=https://sunrise.example.org
SUNRISE_MCP_HOST=127.0.0.1
SUNRISE_MCP_PORT=8765
SUNRISE_MCP_CLIENT_TOKENS=/etc/sunrise-mcp/clients.json
SUNRISE_MCP_DEVICE_TOKEN=/var/lib/sunrise-mcp/device-token
# Poke through Home Assistant (optional; without it the bridge only finds commands when it is poked otherwise):
#SUNRISE_MCP_HA_URL=http://127.0.0.1:8123
#SUNRISE_MCP_HA_TOKEN=
#SUNRISE_MCP_HA_PHONE=
EOF
fi
chown root:root "$ENV_FILE"
chmod 600 "$ENV_FILE"
if grep -q '^SUNRISE_MCP_PUBLIC_URL=https://sunrise.example.org$' "$ENV_FILE"; then
    echo "Fill in $ENV_FILE (at least SUNRISE_MCP_PUBLIC_URL), then run this script again." >&2
    exit 1
fi

# Client tokens: JSON {"claude": "...", "zhun": "..."}, readable by the service (read on every request).
python3 - "$TOKENS" $CLIENTS <<'EOF'
import json, os, secrets, sys
path, clients = sys.argv[1], sys.argv[2:]
data = {}
if os.path.exists(path):
    with open(path, encoding="utf-8") as fh:
        data = json.load(fh)
added = [c for c in clients if c not in data]
for client in added:
    data[client] = secrets.token_urlsafe(32)
if added or not os.path.exists(path):
    tmp = path + ".tmp"
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o640)
    with os.fdopen(fd, "w", encoding="utf-8") as fh:
        json.dump(data, fh, indent=2)
    os.replace(tmp, path)
print("client tokens:", ", ".join(sorted(data)), "(new: " + (", ".join(added) or "none") + ")")
EOF
chown root:sunrisemcp "$TOKENS"
chmod 640 "$TOKENS"

install -m 644 deploy/sunrise-mcp.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable sunrise-mcp >/dev/null
systemctl restart sunrise-mcp
sleep 1
systemctl is-active sunrise-mcp
