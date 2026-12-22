# Development

How to report bugs and ideas (pull requests are not accepted) is described in [CONTRIBUTING.md](../CONTRIBUTING.md),
security problems are reported as described in [SECURITY.md](../SECURITY.md), and user-facing changes are listed in
[CHANGELOG.md](../CHANGELOG.md).

## Build

Requires the Android SDK and JDK 17 or newer. The JDK bundled with Android Studio works.

```
./gradlew assembleDebug
```

## Checks

The GitHub CI (`.github/workflows/ci.yml`) runs `./gradlew assembleDebug lintDebug testDebugUnitTest`. The project
goal is zero lint warnings. Several unit tests use Robolectric, which downloads an Android runtime jar from Maven
Central on its first run. It then builds the unsigned release APKs and checks their permissions against
`config/allowed-permissions/` with `scripts/check_permissions.py` (see [Permissions](../CONTRIBUTING.md#permissions)),
and runs the Python tests of `server/` and `scripts/`.

`.nachtlauf-pruefung` runs the same tasks for unattended night runs in a sandbox VM: it is read from `main` before a
run, so a run cannot weaken its own check. No emulator or UI tests run there; screen changes are checked by hand.

## Version numbers

The version name `X.Y.Z` and the version code live in `gradle.properties` (`appVersionName`, `appVersionCode`). The code
is `X * 10000 + Y * 100 + Z` (1.0.0 is 10000). The build stops with a message if the two do not match, for any other
form of the name, and for a minor or patch above 99. See [Releasing](../CONTRIBUTING.md#releasing).

## Changing the database

Never change the columns of a database version that has been installed anywhere, also not on a test device. Room
then refuses to open the database and the app crashes, which would also stop alarms.

Instead, raise the version, add an `AutoMigration`, and commit the exported schema in `app/schemas`.

The templates of alarms live in `TemplateDatabase`, a file of their own with the same `AlarmEntity`, so that a template can never be planned. A new column in `AlarmEntity` therefore needs a new version and an `AutoMigration` there as well.

## Testing on a device

The debug build has the application ID `de.sununtouch.smartsunrise.debug` and the name "Smart Sunrise Debug", with an
orange corner on its icon, so it installs next to the release app (`de.sununtouch.smartsunrise`) and never replaces the
real alarms. Its classes keep the package `de.sununtouch.smartsunrise`: write component names in full, as the short form
`-n de.sununtouch.smartsunrise.debug/.X` would look for the class `de.sununtouch.smartsunrise.debug.X`. Out of the box
the debug app answers no requests of other apps (setting alarms or timers, showing them, stopping them), so that Android
does not offer two alarm clocks; turn them on in its settings to test them. Its own test alarms ring as usual. A debug
build talks only to the debug bridge of the remote control (`de.sununtouch.smartsunrise.bridge.debug`).

Debug builds contain `TestAlarmReceiver`, which plans a real run within seconds. All times are seconds from now,
moved together so that the alarm wakes on a whole minute (up to 59 seconds later than asked), and its source lists
the other extras. `TestTimerReceiver` does the same for a timer. With a volume of 0, both can be
tested without anyone hearing them:

```
adb shell am broadcast -n de.sununtouch.smartsunrise.debug/de.sununtouch.smartsunrise.debug.TestAlarmReceiver \
    --ei wakeIn 120 --ei screenIn 2 --ei volume 5 --es effect MANDELBROT --es quality HIGH --ez rotation true
adb shell am broadcast -n de.sununtouch.smartsunrise.debug/de.sununtouch.smartsunrise.debug.TestTimerReceiver --ei timerIn 20 --ei volume 0
adb shell am broadcast -n de.sununtouch.smartsunrise.debug/de.sununtouch.smartsunrise.debug.TestTimerReceiver --ez stop true --ei volume 70
```

## Bundled map data

| File | Source | License |
| --- | --- | --- |
| `res/raw/world_land.txt` | [Natural Earth](https://www.naturalearthdata.com) 1:110m land, reduced to one decimal | Public domain |
| `res/raw/world_cities.txt` | [GeoNames](https://www.geonames.org) cities15000, reduced to name, country, zone, position and population | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), credited in the about dialog |
| `res/raw/zone_places.txt` | `zone.tab` and `zone1970.tab` of the time zone database | Public domain |

## Bundled recordings

All are unchanged files from Wikimedia Commons under CC0, the last two also confirmed at LaSonotheque, where they come from. Licenses on Wikimedia Commons are only claims of whoever uploaded a file, so a new recording needs its origin checked at the source as well, and its page checked for a deletion request:

| File | Recording | Author |
| --- | --- | --- |
| `res/raw/bird_forest.ogg` | [Waidachswald Oberschefflenz Abend](https://commons.wikimedia.org/wiki/File:Waidachswald_Oberschefflenz_Abend_20250616_2005.ogg) | Evillan |
| `res/raw/bird_sparrows.ogg` | [Réveil des oiseaux](https://commons.wikimedia.org/wiki/File:R%C3%A9veil_des_oiseaux.ogg) | Joseph Sardin |
| `res/raw/sea_waves.ogg` | [Vagues et Sternes](https://lasonotheque.org/detail-0267-mer-vagues-moyennes-et-mouettes.html), from its [copy on Commons](https://commons.wikimedia.org/wiki/File:DenisChardonnet_-_Vagues_et_Sternes.ogg) | Denis Chardonnet |

## Bundled icons

Icons with "Material Icons" in a comment at the top of `res/drawable/ic_*.xml` come from [Material Icons](https://github.com/google/material-design-icons) by Google under the Apache License 2.0. The comment names the original and says "changed" if it was changed, as the license asks for that. All other icons were drawn for this app. No fonts are bundled, the clock widget uses those of the system.

## License texts

The texts in `res/raw/license_*.txt` are shown on the about page, as the licenses ask for a copy with the app. `license_gpl_3.txt` is a copy of `LICENSE`, and a test checks that they match. A new library with another license needs its text there and a credit in the README and on the about page. All libraries in the app are under the Apache License 2.0, except for `datastore-preferences-external-protobuf`, which contains Protocol Buffers (BSD-3-Clause). The noise hash in the light play shader comes from webgl-noise (MIT), so its text is there too.

## Store graphics

The pictures for the stores and the README are made by two scripts, so that they can be taken again after a change of the UI:

```
python tools/store_screenshots.py emulator-5554
python tools/store_frames.py Roboto-Regular.ttf
```

The first one fills the debug build on an emulator (Android 13 or newer, without Google Play) with example alarms and takes six screenshots in English and German, which F-Droid reads from `app/fastlane/`. **It replaces all alarms and settings of the app**, so it refuses to run on anything but an emulator. The second one draws the framed versions for Google Play (`docs/store/play/`), the link picture of the repository (`docs/store/social-preview.png`, uploaded by hand in the GitHub settings), the icon and the feature graphic. Both need Python with Pillow.

## Manual pictures

The pictures of the manual (`docs/manual/images/<de|en>/<name>-<dark|light>.png`) come from a third script on the same kind of emulator, with the same warning:

```
python tools/manual_screenshots.py emulator-5554 [--locale de-DE|en-US] [--theme dark|light] [--only timer,card-menu]
```

Each `<name>` belongs to a picture in `docs/manual/de.md` and `en.md`, which shows the dark or the light one by the colour scheme of the reader (`<picture>` with `prefers-color-scheme`). The script finds the buttons by the texts in `strings.xml`, so it stops with a message that lists what is on the screen when a screen changed. The pictures are saved at half the width of the screen, with 256 colours. For the first picture (`welcome-permissions`) it installs the debug build anew, as the app greets only a fresh install. A whole run takes about half an hour; take single pictures again with `--only`.

The pictures of the remote control (`remote-settings`, `bridge-main`, `bridge-pair-dialog`, `remote-approval`,
`remote-undo`) also need the debug build of the bridge (`./gradlew :bridge:assembleDebug`), which the script installs
and pairs with the made-up server `sunrise.example.org`, so no request ever leaves the emulator for a real one. The
notifications come from the debug-only `TestRemoteReceiver` of the app, which runs a command through the executor as
the bridge would. Their header names the debug build ("Smart Sunrise Debug"). If changing the language of the emulator
crashes it (the script restarts the system for that), set `persist.sys.locale` with `su 0 setprop`, stop the emulator
and start it cold: the script then finds the language already set.

## Release signing

Signing credentials are never stored in this repository. To sign release builds, add the path of a properties file
to the untracked `local.properties`:

```
keystore.properties=/path/to/smart-sunrise-keystore.properties
```

The file must define `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it, release builds are unsigned.

## Reproducible release builds

F-Droid builds the app itself and ships the release APK with our signature only if its own build has exactly the same
bytes. That holds as long as these rules are kept:

- Build the release APK from a fresh clone at the release tag, with no local changes: the APK contains the commit hash
  (`META-INF/version-control-info.textproto`). A `git worktree` does not count as a clone: the Android Gradle plugin
  finds no git there and writes `generate_error_reason: NO_VALID_GIT_FOUND` into that file instead.
- The text files in `app/src/main/res/raw` are checked out with LF on every system (`.gitattributes`). A checkout made
  before that rule still has CRLF on Windows: delete those files and run `git checkout -- app/src/main/res/raw`.
- `app/proguard-rules.pro` and `bridge/proguard-rules.pro` keep the signature of `emitAbort` in kotlinx.coroutines,
  because R8 9.5 otherwise picks one of two variants by thread timing.
- Sign with the signing config of Gradle, as described above, or with `apksigner` from build-tools 34. F-Droid cannot
  copy a signature made with `apksigner` 35 or newer onto its own build.

Checked on 17.12.2026 with 1.0.0 plus these rules: ten Windows builds (JDK 23) and a Linux build in F-Droid's build
server image (JDK 21) gave the same APK, and a Gradle-signed APK passed F-Droid's signature copy check against the
Linux build. `fdroid build` itself gave the same APK as the plain Linux build. Checked again on 20.12.2026 for both
apps with the bridge screen of smart-sunrise#88 (Compose): `fdroid build`, two plain Linux builds and a build from a
fresh Windows clone gave the same APK for each app (details in `docs/store/fdroid/README.md`, "Checked").

The bridge (`bridge/`) is released with the same tag and must be reproducible in the same way, because the remote
control relies on both apps having the same signer. With a reproducible build F-Droid ships both APKs with our
signature (`Binaries` and `AllowedAPKSigningKeys` in `docs/store/fdroid/`; a version whose build does not match is not
published), so the permission `REMOTE_CONTROL` with protection level `signature` holds, the release list
`remote_allowed_cert_sha256` of the app needs only our fingerprint, and `knownSigner` is not needed. If F-Droid ever
signed the apps with keys of its own (one per app), the bridge would be locked out: Android would no longer grant it
`REMOTE_CONTROL`, and the app would refuse it. The fingerprint of F-Droid's key for the bridge would then have to go
into `remote_allowed_cert_sha256`, and the permission would need `knownSigner` with that certificate, which works only
from Android 12 on. A bridge and an app from different sources never work together.
