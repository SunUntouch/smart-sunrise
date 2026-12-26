# sunrise-mcp

MCP server that lets an agent read and change the alarms of Smart Sunrise from outside (smart-sunrise#4). It queues
commands; the bridge app on the phone fetches them, hands them to the app and posts the results back. The wire format
is the contract in [`../docs/remote-protocol.md`](../docs/remote-protocol.md).

Python 3.11 or newer, standard library only, no dependencies. How to run it as a
service behind a reverse proxy is described under [Deploy](#deploy).

```
agent --MCP--> /mcp --queue--> GET /bridge/next <-- bridge (phone) --> Smart Sunrise app
                 |                POST /bridge/result, /bridge/snapshot <--'
                 '--poke--> Home Assistant notify.mobile_app_<phone> --broadcast "POLL"--> bridge
```

## Run

```sh
cd server
export SUNRISE_MCP_CLIENT_TOKENS=/etc/sunrise-mcp/clients.json
export SUNRISE_MCP_DEVICE_TOKEN=/var/lib/sunrise-mcp/device-token
export SUNRISE_MCP_PUBLIC_URL=https://sunrise.example.org
python3 -m sunrise_mcp pair    # prints smartsunrise-bridge://pair?u=<url>&t=<token> once
python3 -m sunrise_mcp serve
```

| Variable | Meaning |
|---|---|
| `SUNRISE_MCP_CLIENT_TOKENS` | JSON file `{"claude": "<token>", "zhun": "<token>"}`, at least 16 characters each. Read on every request. |
| `SUNRISE_MCP_DEVICE_TOKEN` | File with the SHA-256 of the bridge token, written by `pair`. Read on every request, so a new `pair` locks the old token out at once and drops the cached snapshot of the phone paired before. |
| `SUNRISE_MCP_PUBLIC_URL` | URL the bridge reaches the server at; goes into the pairing link. |
| `SUNRISE_MCP_HOST`, `SUNRISE_MCP_PORT` | Listen address, default `127.0.0.1:8765` (TLS comes from the reverse proxy). |
| `SUNRISE_MCP_HA_URL`, `SUNRISE_MCP_HA_TOKEN`, `SUNRISE_MCP_HA_PHONE` | Home Assistant URL, long-lived token and the `<phone>` of `notify.mobile_app_<phone>`. Without them there is no poke. |
| `SUNRISE_MCP_WAIT_SECONDS` | How long a tool waits for the phone before it answers with the open status, default 20. |
| `SUNRISE_MCP_ALLOWED_ORIGINS` | Comma-separated `Origin` values allowed on `/mcp`. Requests without `Origin` pass; any other `Origin` gets 403. |

Tokens never appear in the log: request lines name method, path and status only, and the poke logs HTTP status codes.

**The server clock must run on NTP.** `issuedAt` comes from the server clock, and the app refuses a command that lies
more than 120 s ahead of the phone (`clock_skew`). The other way round, the server ignores a snapshot taken more than
120 s ahead of its own clock. The tools show times in the time zone of the host, and "today" ends at its midnight.

## Deploy

[`deploy/`](deploy/) holds a systemd unit and two scripts for a Debian-like host with Python 3.11 or newer. Everything
specific to one installation (URL, Home Assistant, tokens) stays in `/etc/sunrise-mcp/`, never in this folder.

1. Copy the `server/` folder to the host and run `sudo bash deploy/install.sh` in it. The first run creates the
   system user `sunrisemcp`, copies the code to `/opt/sunrise-mcp`, writes the template `/etc/sunrise-mcp/env` (root
   600) and stops.
2. Fill in `/etc/sunrise-mcp/env`: at least `SUNRISE_MCP_PUBLIC_URL`, and the three `SUNRISE_MCP_HA_*` values for the
   poke. Use a Home Assistant user of its own without admin rights for the long-lived token.
3. Run `sudo bash deploy/install.sh` again. It creates a token per client in `/etc/sunrise-mcp/clients.json` (never
   printed; existing tokens are kept), installs the unit `sunrise-mcp.service` (hardened, `ProtectSystem=strict`, no
   capabilities) and starts it. Run the script again after every update of the code. When an update of the contract adds a
   `reason`, update the server before the app: a result with a reason the server does not know is refused (400) and lost.
4. Put a reverse proxy with a certificate that Android trusts in front of it: the bridge only talks https and trusts
   only the system certificates. Pass on only the four paths the server answers, and only from the home network or a
   VPN. An example for Caddy:

   ```
   sunrise.example.org {
       @outside not remote_ip private_ranges
       handle @outside {
           respond 403
       }
       @api path /mcp /bridge/next /bridge/result /bridge/snapshot
       handle @api {
           reverse_proxy 127.0.0.1:8765
       }
       handle {
           respond 404
       }
   }
   ```

   The `private_ranges` guard only works when Caddy sees the real address of the client. A Caddy in Docker with a
   published port may see the Docker gateway instead, itself a private address, and would let everyone in: run it with
   host networking, or set `trusted_proxies` / `client_ip` to match your setup. A containerised Caddy must also proxy to
   the address of the host, not to `127.0.0.1`, and the router must not forward this port from the internet.

5. Pair the bridge: `sudo bash /opt/sunrise-mcp/deploy/pair.sh` prints the pairing link once. It holds the device
   token: open it only on the phone (or show it as a QR code there) and confirm the host in the bridge. A new run
   locks the old token out.
6. Give each agent its token from `clients.json` and the URL `https://<host>/mcp` (MCP over Streamable HTTP, header
   `Authorization: Bearer <token>`).
7. The poke needs the Home Assistant companion app on the phone, registered as `mobile_app_<phone>`. Without the
   three `SUNRISE_MCP_HA_*` values the bridge only fetches when "Fetch now" is tapped on its screen. See also the
   [remote control section of the README](../README.md#remote-control-and-the-bridge).

The logs go to the journal: `journalctl -u sunrise-mcp`. They name method, path and status, never a token.

## Clients and tools

Each client has a token and fixed groups (`auth.CLIENT_GROUPS`): `claude` groups 1 to 4, `zhun` group 1 only. Tools of
other groups are not listed in `tools/list` for that client, and calling them fails. A client without any write group (2 to 4) also gets a read-only sentence in the `instructions` of `initialize` and at the end of every tool description (some MCP clients ignore `instructions`); a client with some write groups gets the missing ones named in `instructions`.

| Group | Tools |
|---|---|
| 1 read | `wecker_liste(frisch?)`, `naechster_wecker()`, `laufstatus()`, `befehl_status(id)`, `protokoll(stunden?)` |
| 2 switch | `wecker_einschalten(id)`, `wecker_ausschalten(id)`, `naechsten_lauf_aussetzen(id)`, `aussetzen_zuruecknehmen(id)` |
| 3 edit | `wecker_anlegen(uhrzeit, tage?, name?, licht?, vorlauf_min?)`, `wecker_aendern(id, ...)`, `wecker_loeschen_vorschau(id)`, `wecker_loeschen_bestaetigen(code)` |
| 4 running alarm | `schlummern(id)`, `licht_aus(id)`, `stoppen(id)` |

Reading tools answer from the last snapshot ("Stand: HH:MM"); one that is not from today names its day and age. A run that
is over is never called the next one: `naechster_wecker` and `laufstatus` then say that the snapshot is too old.
`wecker_liste(frisch=true)` queues a `state.snapshot` first, or shares one that is still open.
Deleting takes two steps: the preview gives a six-digit code that works once within two minutes.

## Endpoints

- `POST /mcp`: MCP over Streamable HTTP with JSON answers (`initialize`, `ping`, `tools/list`, `tools/call`).
  `Authorization: Bearer <client token>`. There is no SSE stream (`GET /mcp` is 405) and no session.
- `GET /bridge/next`: the oldest pending changing command, else the oldest reading one (200), or nothing (204).
  `Authorization: Bearer <device token>`.
- `POST /bridge/result`: a result by the contract (five keys). 204, 400 broken, 404 unknown ID, 409 no result expected.
- `POST /bridge/snapshot`: a snapshot the bridge sends unasked. One older than the cached snapshot, or taken more
  than 120 s ahead of the server clock, is ignored.

Broken input always gets an answer: 400 for a body that is not usable JSON (also one nested too deeply), a tool error for
arguments that do not fit the schema of the tool, and 500 or a JSON-RPC internal error (-32603) for anything unexpected.
The log then names the class of the error and the lines it came through, never its message, which could hold a value of the
request.

## Life of a command

```
pending --fetched--> delivered --result--> done | refused(+reason) | task_on_phone | failed
   |                                  '--> waiting_for_phone --second result / outcome--> done | refused | ...
   '--TTL 90 s over--> not_reached (bridge did not poll at all) | expired (bridge polled, command was not fetched)
```

- Over 20 changing commands in the sliding hour, a command is not queued and ends as `refused` / `rate_limited`.
  Reading does not count here.
- Each client may queue 60 reading commands (`state.snapshot` and `command.status` together) in the sliding hour. Beyond
  that none is queued, and the tool answers from what the server knows and says so. A question that is still open is
  shared, also between clients, and does not count again.
- The server keeps 1000 commands. The oldest go first, but never one that is still open: not fetched, no result yet
  (until 30 s after its TTL), or waiting for a tap (up to 12 minutes).
- A `waiting_for_phone` command takes a later `POST /bridge/result` with its final status, or the `outcome` of a
  `command.status` answer. `befehl_status` on a waiting command queues such a `command.status` question (once). After
  10 minutes plus 2 minutes buffer without news it stays waiting and is reported as "outcome unknown".
- A delivered command without a result after its TTL plus 30 s is reported as "outcome unknown" as well. `befehl_status`
  asks the phone about it in the same way and takes over the `outcome`, also `waiting_for_phone`. If the phone does not
  know the command (`unknown_command`), it was not carried out or is no longer in the log of the phone, and the outcome
  stays unknown. A result that turns up after its outcome was taken over gets a 204, but its status no longer counts.
- A connection that breaks while `GET /bridge/next` sends a command leaves it delivered: nobody can tell whether the bridge
  got it, and `befehl_status` finds out.
- Nothing is ever retried by the server.

The queue, the snapshot cache and the log live in memory: a restart forgets them (the phone keeps its own log).

## Poke

`notify.build_poke_payload()` holds the Home Assistant payload (`command_broadcast_intent` to
`de.sununtouch.smartsunrise.bridge`, action `de.sununtouch.smartsunrise.bridge.action.POLL`, high priority, content
only "POLL"). It is the only place to change once the Doze trial confirmed the format. The poke goes directly to Home
Assistant, never through an HTTP proxy from the environment. A failed poke is logged and changes nothing.

## Tests

```sh
python3 -m unittest discover -s server -t server   # from the repository root
```

The contract test reads every file in `docs/remote-protocol/examples/` and builds each valid command through the MCP
tools; each file under `invalid/` must be refused.
