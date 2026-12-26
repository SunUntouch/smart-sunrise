# Remote control protocol

Contract between the MCP server on the home server, the bridge app on the phone and Smart Sunrise (smart-sunrise#4).
The server queues commands, the bridge fetches them and hands each one to the app with `ContentProvider.call()`, and
the app answers with a result. The JSON files under [`remote-protocol/examples/`](remote-protocol/examples/) are part of
this contract: the app (Kotlin), the bridge (Kotlin) and the server (Python) all test against the same files.

Implemented in the app by `de.sununtouch.smartsunrise.remote` (`RemoteJson`, `RemoteCommandExecutor`) and
`domain/GuardWindow.kt`, in the bridge by the module [`bridge/`](../bridge/src/main/java/de/sununtouch/smartsunrise/bridge/)
(see [The bridge](#the-bridge)), on the server by [`server/`](../server/README.md) (sunrise-mcp).

## Command

```json
{
  "id": "c-17",
  "op": "alarm.skip_next",
  "args": { "alarmId": 65 },
  "issuedAt": 1781762400000,
  "expiresAt": 1781762490000,
  "client": "claude"
}
```

| Key | Type | Rule |
|---|---|---|
| `id` | string | 1 to 64 characters, unique per command. Used for replay protection, approval and undo. |
| `op` | string | One of the operations below. |
| `args` | object | The arguments of the operation. May be left out when the operation has none. |
| `issuedAt` | integer | Epoch milliseconds, when the server issued the command. At most 120 s ahead of the clock of the phone. |
| `expiresAt` | integer | Epoch milliseconds. `issuedAt < expiresAt <= issuedAt + 90000` (the TTL is 90 s). |
| `client` | string | 1 to 64 characters, who asked, such as `claude`. Goes into the log. |

Numbers must be JSON integers: `65.5`, `"65"` and `true` are not. Other keys on the top level are ignored, so that the
server can add fields later. Inside `args`, an unknown key makes the command invalid, as a field the app does not
understand must never be dropped silently.

## Operations

| Group | Op | Args |
|---|---|---|
| 1 read | `state.snapshot` | none |
| 1 read | `command.status` | `commandId` |
| 2 | `alarm.enable` | `alarmId` |
| 2 | `alarm.disable` | `alarmId` |
| 2 | `alarm.skip_next` | `alarmId` |
| 2 | `alarm.cancel_skip` | `alarmId` |
| 3 | `alarm.create` | `time`, optional `days`, `name`, `light`, `leadMinutes` |
| 3 | `alarm.update` | `alarmId` and at least one of `time`, `days`, `name`, `light`, `leadMinutes` |
| 3 | `alarm.delete` | `alarmId` |
| 4 | `run.snooze` | `alarmId` of the running alarm |
| 4 | `run.end_light` | `alarmId` of the running alarm |
| 4 | `run.stop` | `alarmId` of the running alarm |

Arguments:

- `alarmId`: integer > 0.
- `commandId`: string, the `id` of an earlier command, 1 to 64 characters.
- `time`: `"HH:MM"`, 24 hours, two digits each (`"06:30"`, not `"6:30"`).
- `days`: array of distinct integers 1 to 7, Monday = 1. An empty array means a one-time alarm.
- `name`: string, at most 100 characters.
- `light`: boolean, whether the screen light runs before the alarm.
- `leadMinutes`: integer 0 to 120, how many minutes the light starts before the alarm.

`alarm.update` changes only the fields it names. `alarm.create` creates the alarm switched on, with the app defaults
for everything not given (name empty, one-time, light on, 30 minutes lead).

Each group is switched on separately on the phone; all four are off by default.

## Result

```json
{ "id": "c-17", "status": "done", "reason": null, "snapshot": { "...": "..." }, "outcome": null }
```

All five keys are always present. `id` is the ID of the command, or `""` when it could not be read.

| `status` | Set by | Meaning |
|---|---|---|
| `done` | app | The command ran. |
| `refused` | app | Refused, `reason` tells why. Nothing changed. |
| `waiting_for_phone` | app | The command weakens a run that is close or in progress, see guard window. It waits up to 10 minutes for a tap on the phone. |
| `task_on_phone` | app | `run.stop` of an alarm with a dismiss task: the task was requested on the phone (a heads-up notification asks for it while the screen is on), the alarm rings until it is solved. |
| `failed` | app | An error inside the app, for example a database write, or the run could not be reached (group 4). The alarm stays as it was. |
| `not_reached` | server only | The phone did not fetch the command. |
| `expired` | server only | The command expired before the phone fetched it. |

`reason` is set for `refused` only, otherwise `null`:

| `reason` | Meaning |
|---|---|
| `invalid` | The command breaks a rule of this document. |
| `clock_skew` | `issuedAt` lies more than 120 s ahead of the clock of the phone: one of the two clocks is wrong. |
| `expired` | `expiresAt` lies before the time of the phone. |
| `replay` | A command with this `id` was already seen in the last 24 hours. |
| `group_disabled` | The group of the operation is switched off. |
| `rate_limited` | More than 20 changing commands in the sliding hour. Reading does not count in the app; the server limits it for each client, see [Reading](#reading). |
| `unknown_alarm` | No alarm has this `alarmId`. |
| `locked` | The alarm is locked (`DELETE` or `FULL`): from outside, only reading is allowed then. |
| `not_running` | Group 4: the named alarm does not run (any more). Never passed on to the next alarm. |
| `run_passed` | `alarm.skip_next`: the run that was the next one when the command was issued is over. The run after it is never skipped instead. |
| `alarm_off` | `alarm.skip_next` of an alarm that is switched off: there is no run to skip. |
| `one_time` | `alarm.skip_next` of a one-time alarm: it has no run after the next one, so `alarm.disable` is what calls it off. |
| `cannot_snooze` | `run.snooze` of an alarm that cannot snooze (any more), for example after its last allowed snooze, or that is still in its light and has not rung yet. |
| `already_snoozing` | `run.snooze` of an alarm that snoozes already. The snooze is not moved on. |
| `no_light` | `run.end_light` while no light of this run is on: the alarm rings, snoozes in the dark, or its light was ended before. |
| `rejected` | Only in an `outcome`: the command waited for a tap, and the user rejected it on the phone. |
| `approval_timeout` | Only in an `outcome`: the command waited for a tap, and nobody tapped within 10 minutes. |
| `unknown_command` | `command.status` asks about an `id` the log of the app does not hold (never seen, or pushed out). |

`snapshot` is the state after the command, for `done`, `waiting_for_phone`, `task_on_phone` and `failed`, and `null`
for `refused` or when the state could not be read.

`outcome` is set for a `done` answer to `command.status` only, otherwise `null`:

```json
{ "commandId": "c-4", "status": "refused", "reason": "rejected", "at": 1781813100000 }
```

It holds the latest status of the command asked about, with `reason` by the same rule as above and `at` in epoch
milliseconds. A command that waits shows `waiting_for_phone`; once the user taps or the 10 minutes pass, it shows
`done`, `task_on_phone`, `failed`, or `refused` with `rejected`, `approval_timeout` or the reason of a check that failed
on approval (the group, the alarm, its lock and, for `alarm.skip_next`, the run it means are checked again then). A replay of an `id` does not count as its
outcome.

### Waiting for the phone

`waiting_for_phone` is not the end of a command. The server asks with `command.status` until the outcome is no longer
`waiting_for_phone`, at most 10 minutes plus one more question. Each question is a new command with its own `id`, so
it is checked like any other (group 1 must be on) but does not count for the rate limit of changing commands.

### Lost results

A result can get lost on its way back, for example when the Wi-Fi drops right after the app ran the command. The server
then asks the same way with `command.status` about a command that the bridge fetched and never answered, once somebody
wants to know its outcome, and takes over the answer, also `waiting_for_phone`. With `unknown_command` the outcome
stays unknown: the command never reached the app, or it was pushed out of the log. The server never sends the command
again.

### Reading

Reading (group 1) never pushes out a change:

- The server queues at most 60 reading commands for each client in the sliding hour. Beyond that it queues none and
  answers from what it knows, saying that this is not fresh.
- A `state.snapshot` that no answer has come for yet is shared: asking again queues no second one.
- The bridge gets changing commands first, see [Server endpoints](#server-endpoints-for-the-bridge).
- The server never forgets a command that is still open (not fetched, no result yet, or waiting for a tap) to make room.
- The log in the app keeps changing and reading commands apart, see [Undo and log](#undo-and-log-in-the-app).

## Snapshot

```json
{
  "alarms": [
    {
      "id": 65, "name": "Work", "time": "06:30", "days": [1, 2, 3, 4, 5], "enabled": true,
      "skippedDate": null, "lock": "NONE", "leadMinutes": 30, "light": true, "hasTask": false,
      "nextRun": { "lightStart": 1781843400000, "alarmTime": 1781845200000 }
    }
  ],
  "run": { "alarmId": 65, "phase": "RINGING", "snoozeCount": 0, "snoozeUntil": null, "taskRequired": false },
  "takenAt": 1781762401500
}
```

- `skippedDate`: `"YYYY-MM-DD"` of a skipped run, or `null`.
- `lock`: `NONE`, `DELETE` or `FULL`.
- `nextRun`: the run as it is planned on the phone, so a run stopped during its light no longer shows. `null` when the
  alarm is off. `lightStart` is `null` without a screen light. Epoch milliseconds.
- `run`: the run in progress or `null`. `phase` is `LIGHT`, `RINGING` or `SNOOZED`; `LIGHT` lasts until the alarm rings,
  also after `run.end_light`. `snoozeUntil` epoch milliseconds or `null`.
- `takenAt`: epoch milliseconds.

## Transport on the phone

The app serves the bridge through `RemoteControlProvider`, authority `de.sununtouch.smartsunrise.remote`
(`<application ID>.remote`, so `de.sununtouch.smartsunrise.debug.remote` in a debug build), with
`ContentProvider.call()` only (`query`, `insert`, `update` and `delete` throw `UnsupportedOperationException`):

| `method` | `arg` | Answer under the bundle key `result` |
|---|---|---|
| `execute` | the command JSON | the result JSON of the command |
| `snapshot` | none | a result with `id` `""`: `done` with the snapshot while group 1 is on, else `refused` with `group_disabled` |
| anything else | ignored | a result with `id` `""`, `refused` with `invalid` |

Two checks guard the provider, and a caller that fails either gets a `SecurityException` without any change:

1. Android lets only apps holding `de.sununtouch.smartsunrise.permission.REMOTE_CONTROL` (`protectionLevel="signature"`;
   `<application ID>.permission.REMOTE_CONTROL`, in a debug build `de.sununtouch.smartsunrise.debug.permission.REMOTE_CONTROL`)
   in. A call from the shell (`adb shell content call`) fails here.
2. `RemoteCallerVerifier` compares the SHA-256 fingerprint of the signing certificate of the calling package with the
   string array `remote_allowed_cert_sha256`. The release list holds the fingerprint of the release key that signs the
   app and the bridge (an empty list refuses every call); debug builds have their own list under `app/src/debug/res`.
   This second layer still holds should the first one ever be widened. F-Droid is to ship both apps as reproducible
   builds with the release signature, so `signature` holds and `knownSigner` is not needed; what a store key of its
   own would break is described in [development.md](development.md#reproducible-release-builds).

The way back is an explicit broadcast to the package `de.sununtouch.smartsunrise.bridge` (from a debug build to
`de.sununtouch.smartsunrise.bridge.debug`, so a debug app and a debug bridge only talk to each other) with the receiver
permission `REMOTE_CONTROL` above, sent only while group 1 is on and the bridge is installed:

| Action | When | Extras |
|---|---|---|
| `de.sununtouch.smartsunrise.bridge.action.CHANGED` | an alarm or the run changed, from wherever | none |
| `de.sununtouch.smartsunrise.bridge.action.CONFIRMED` | a waiting command was approved or rejected on the phone | `commandId` (string) |

The broadcasts carry no state: the bridge reads it with `execute` (`state.snapshot`, `command.status`). An approval that
times out sends nothing; the bridge asks by itself after 10 minutes.

## Order of checks in the app

1. Read the command (`invalid`).
2. `issuedAt` more than 120 s after now (`clock_skew`), then `expiresAt` before now (`expired`).
3. ID seen in the last 24 hours (`replay`). From here on the ID counts as seen, whatever follows.
4. Group switched off (`group_disabled`).
5. Rate limit for changing commands (`rate_limited`). A command that passes counts, whatever follows.
6. Alarm unknown (`unknown_alarm`).
7. Alarm locked (`locked`); group 4 also: alarm not running (`not_running`), for `run.snooze` an alarm that snoozes
   already (`already_snoozing`), then one that cannot snooze or has not rung yet (`cannot_snooze`), and for
   `run.end_light` no light to end (`no_light`). `alarm.skip_next` also: the alarm is off (`alarm_off`), a one-time
   alarm (`one_time`), then the run it means is over (`run_passed`).
8. Guard window (`waiting_for_phone`).
9. Run it.

## Guard window

A command is weakening when the next run of its alarm lies later afterwards or is gone: switching off, skipping,
deleting, a later time, fewer days. A new time or new days are weakening too when the alarm then rings more than 2 hours
before that run and no longer at it: moved from 06:30 to 22:05 of the evening before, it would ring once at 22:05 and
stay silent in the morning. Changes from outside that can still be undone count together, so several small steps are
measured from the time before the first of them. Switching on, creating and a time up to 2 hours earlier are never
weakening.

A weakening command waits for a tap on the phone when the next run before the change, as it is planned (like `nextRun`
of the snapshot), lies within `guardHours` from now, the edge included (a run exactly `guardHours` ahead is inside).
`guardHours` is set on the phone: 0 (off, nothing waits) or 2 to 24, default 12. A command that waits is approved or
rejected on the phone within 10 minutes, and otherwise dropped (`approval_timeout`). The app never
retries anything on its own.

While the alarm runs:

| Command | `LIGHT` | `RINGING` | `SNOOZED` |
|---|---|---|---|
| `alarm.disable`, `alarm.skip_next`, `alarm.delete` | waits | waits | waits |
| another change that would end the snooze | - | - | waits |
| `run.stop` | waits with the guard window on, as the alarm would not ring at all | runs | runs |
| `run.snooze` | refused (`cannot_snooze`) | runs | refused (`already_snoozing`) |
| `run.end_light` | runs, the alarm still rings; refused (`no_light`) once the light has been ended | refused (`no_light`) | runs while the snooze keeps its light on, else refused (`no_light`) |

The first two rows hold while the guard window is on, and without it as long as group 4 is off: only group 4 may silence
a run in progress without a tap. With the guard window off and group 4 on, they run at once. `alarm.skip_next` of a
one-time alarm is refused (`one_time`) in every phase.

### Which run `alarm.skip_next` means

It means the run that was the next one at `issuedAt`: the run in progress if there is one, else the next regular run.
Skipping a run in progress stops it, and skipping a snooze of a repeating alarm ends only the snooze. When the run meant
is over by the time the command arrives or is approved, the command is refused with `run_passed`. One gap remains: the
phone does not store when a run was stopped during its light, so a command issued during the light that arrives after
such a stop, at most 90 s later, skips the run after it.

## Undo and log (in the app)

Before each change the app keeps the full previous alarm, also of one that is deleted. Undoing a command puts it back
exactly, under the same ID; a created alarm goes away. This is possible until the next run of the alarm, at most 24
hours, and only while the alarm is still as the command left it: after a later change, on the phone or by another
command, nothing is undone and the notification says so. Every command goes into a log on the phone with time, client,
op, status and reason: the last 200 changing and, apart from them, the last 50 reading commands.

## Example files

- `examples/<name>.json`: `{"command": {...}, "result": {...}}`, at least one per operation. The result shows what
  the app answers in the situation the file name describes (`.waiting`, `.locked`, `.task`, ...); the snapshot values
  and the clock of the phone are illustrative.
- `examples/invalid/*.json`: a command, or a broken JSON text, that the app must answer with
  `{"status": "refused", "reason": "invalid"}` without changing anything.

## The bridge

The module `bridge/` is a separate app, `de.sununtouch.smartsunrise.bridge` (`.bridge.debug` in a debug build, which
talks only to the debug app). It is the only part on the phone with the INTERNET permission. It holds
`<app>.permission.REMOTE_CONTROL` and needs the same signing key as the app; the app holds that permission too, because
the receivers of the bridge let only senders with it in.

- **Poke:** `de.sununtouch.smartsunrise.bridge.action.POLL`, sent by the Home Assistant companion app
  (`command_broadcast_intent`, see `server/sunrise_mcp/notify.py`). It carries nothing and only starts a fetch. Fetches
  start at least 5 s apart; a poke within that time is not dropped but fetches once the 5 s are over.
- **Fetch:** `GET /bridge/next` until 204 (at most 30 commands per poke), each command goes to `execute` unchanged
  (also an expired one: the app decides), and each answer goes to `POST /bridge/result` unchanged. When the app cannot
  be reached, the bridge reports `failed`; an answer with `id` `""` goes under the ID the bridge could read. Nothing is
  retried, and every request has a 10 s timeout.
- **Report:** after `CHANGED` or `CONFIRMED` the bridge waits 5 s, so that changes close together go out once, then
  reads `snapshot` and posts it to `POST /bridge/snapshot` (nothing while group 1 is off). For each `CONFIRMED` it first
  asks the app with its own `command.status` (client `bridge`) and posts the final outcome as the second result of the
  waiting command.
- **Background:** the receivers only schedule a job; on Android 12 and later it is expedited, which Doze does not hold
  back (smart-sunrise#83: started within milliseconds in deep Doze). The battery setting "no restrictions" and, on
  HyperOS, autostart are needed.
- **Home network:** Android 17 drops every request into the home network until `ACCESS_LOCAL_NETWORK` is granted.
  Without it the bridge makes no request at all and records the state `local_network_denied`.
- **Pairing:** `smartsunrise-bridge://pair?u=<https-url>&t=<token>` (from `python3 -m sunrise_mcp pair`). Only https,
  and the token must look like one of the server. Any page can open such a link, so the bridge names the host and pairs
  only after a tap; a new pairing replaces the old one. The token is encrypted with a key in the Android Keystore and
  never written to the log, and the bridge keeps no backup.
- **State:** the result of the last contact (`ok`, `not_paired`, `local_network_denied`, `unauthorized`,
  `server_unreachable`, `app_unreachable`), the time of the last answer of the server and the last 10 commands (op,
  client, status) are kept for the screen of the bridge. A new pairing or removing it clears them.

## Server endpoints for the bridge

The server (sunrise-mcp, [`server/`](../server/README.md)) offers the bridge three endpoints. Each one needs
`Authorization: Bearer <device token>`, the token of the pairing; the server keeps only its SHA-256, and a new pairing
locks the old token out at once. The server listens on plain HTTP on the local host and expects a reverse proxy in
front of it for TLS; the bridge itself only talks https.

| Request | Body | Answers |
|---|---|---|
| `GET /bridge/next` | none | 200 with the oldest pending changing command, else the oldest pending reading one (the command JSON above), 204 when none waits |
| `POST /bridge/result` | a result (five keys) | 204 taken; 400 broken; 404 unknown `id`; 409 no result expected for this `id` |
| `POST /bridge/snapshot` | a snapshot | 204 taken (one older than the cached snapshot, or taken more than 120 s ahead of the clock of the server, is ignored); 400 broken |

A snapshot inside a result follows the same rule: one from the future is ignored, the rest of the result counts. A new
pairing drops the cached snapshot.

Every endpoint answers 401 without a valid device token, any other path 404. A body must come with `Content-Length`,
at most 256 KiB; `Transfer-Encoding` (a chunked body) is refused with 400. An answer sent before the body of its request
was read, such as a 401, a 404 or a refused length, carries `Connection: close` and the server closes the connection.
Otherwise the unread body would stay on a connection that a reverse proxy reuses for other clients, and the next
request on it would start with those bytes (request desync). The bridge sends each body with a fixed length, follows
no redirect, and sends every request once with a 10 s timeout.

The agents talk to the same server on `POST /mcp` with tokens of their own; see [`server/README.md`](../server/README.md).
