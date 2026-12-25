# Smart Sunrise: notes for coding agents

Android alarm clock that wakes with a sunrise on the screen. It is a real alarm for real people: a silent alarm is the
worst bug there is. Kotlin, Jetpack Compose, Room, DataStore. Read `docs/architecture.md` before changing behaviour.

## Commands

JDK 17 or newer and the Android SDK (`ANDROID_HOME` or `local.properties`) are needed.

- Full check, the same as the CI: `./gradlew detektAll assembleDebug lintDebug testDebugUnitTest`
- One test class: `./gradlew :app:testDebugUnitTest --tests "*GuardWindowTest"`
- Permissions of the release APKs: `./gradlew assembleRelease`, then `scripts/check_permissions.py`, see
  "Permissions" in `CONTRIBUTING.md`
- Python tests: `python3 -m unittest discover -s server -t server`, and the same with `scripts`

Lint stays at zero warnings and detekt at zero new findings. Fix a finding; nothing new goes into a baseline.

## Modules

- `app`: the alarm clock. `domain` is pure Kotlin without Android, `ui` makes no alarm decisions. It never gets the
  INTERNET permission.
- `bridge`: a separate app for the remote control, the only one with network access.
- `server`: Python MCP server for the remote control. The contract of all three is `docs/remote-protocol.md`, with
  examples that the tests read.

## Pitfalls

- Every change to when an alarm rings goes through `AlarmController`, never directly through `AlarmRepository`, or the
  stored alarm and the system alarm disagree.
- The fallbacks under "Reliability" in `docs/architecture.md` look redundant and are not. Keep them.
- Build wake-up times from calendar dates, never by adding hours (daylight saving).
- A database version that was installed anywhere is final: raise the version and add an `AutoMigration`. `AlarmEntity`
  is used by two databases, so both need it.
- Catch `CancellationException` first and rethrow it when catching `Exception` around a suspend call.
- Every UI text exists in English and German (`values`, `values-de`).
- Robolectric tests need a JDK that can replace open files on Windows; the one of Android Studio works.
- Do not weaken a test to make it pass. The tests of the alarm rules were checked by breaking the rules on purpose.

## Working here

- Code, comments, docs and commit messages are in English. User-facing changes get a line in `CHANGELOG.md`.
- GitHub is only a mirror: never merge or push there. Style and releases: `CONTRIBUTING.md`; database, translations and
  device tests: `docs/development.md`.
- This repository is public: no private paths, host names, device IDs or personal data.
