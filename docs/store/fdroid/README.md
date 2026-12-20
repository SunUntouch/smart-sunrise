# F-Droid metadata drafts

Drafts of the build metadata for the two apps of this repository, in the format of
[fdroiddata](https://gitlab.com/fdroid/fdroiddata):

| File | App |
|---|---|
| `de.sununtouch.smartsunrise.yml` | Smart Sunrise, the alarm clock (`subdir: app`) |
| `de.sununtouch.smartsunrise.bridge.yml` | Smart Sunrise Bridge, the companion of the remote control (`subdir: bridge`) |

They are not used by any build here. At submission time they are copied to `metadata/` of a fork of fdroiddata and
sent as a merge request. Field reference: <https://f-droid.org/en/docs/Build_Metadata_Reference/>.

Store texts and pictures do not live in these files but in the fastlane folders of the repository, which F-Droid reads
at the release tag: `fastlane/metadata/android/` for the app, `bridge/fastlane/metadata/android/` for the bridge
(<https://f-droid.org/en/docs/All_About_Descriptions_Graphics_and_Screenshots/>).

## What the drafts rely on

- **Version:** both apps take `appVersionName` and `appVersionCode` from `gradle.properties`, so one tag `vX.Y.Z`
  releases both. `UpdateCheckData` reads the two values from there.
- **Reproducible build:** `Binaries` points to the signed APKs of the GitHub release, and `AllowedAPKSigningKeys` is the
  SHA-256 of our release certificate (the same key for both apps). F-Droid then ships our own APKs, provided its build
  has the same bytes (see `docs/development.md`, "Reproducible release builds"). The bridge depends on this: the app
  lets only a bridge with its own signature in.
- **Release assets:** `smart-sunrise-<version>.apk` (exists since 1.0.0) and `smart-sunrise-bridge-<version>.apk` (from
  the first release with the bridge on).
- **Donations:** `Liberapay: SunUntouch`, which F-Droid checks against `.github/FUNDING.yml`.
- **Anti-features:** none for either app. The bridge needs a network service, but only `sunrise-mcp`, a free server
  from this repository that the user runs and pairs by URL, so neither "Non-Free Network Services" nor "Tethered
  Network Services" applies (<https://f-droid.org/en/docs/Anti-Features/>).

## Open before the submission

1. **The app's fastlane folder must move to `app/fastlane/metadata/android/`.** fdroidserver reads the root
   `fastlane/` for every app built from the repository, whatever its `subdir`, and reads it after
   `bridge/fastlane/`, so the bridge would get the texts, icon and screenshots of the app. In `<subdir>/fastlane/`
   each folder is read only for its own app (fdroidserver master since July 2025; the 2.4 releases do not read
   `<subdir>/fastlane/` at all). The move touches the README pictures, `tools/store_screenshots.py`,
   `tools/store_frames.py` and a few docs; it has to be in the release that is submitted.
2. **Version and commit in the `Builds` blocks:** the app block holds 1.0.0, the bridge block placeholders (1.1.0 and
   the tag name as commit). Both get the version of the release that is submitted and the full commit hash of its
   tag.
3. **Bridge listing:** screenshots (`bridge/fastlane/metadata/android/<locale>/images/phoneScreenshots/`, the bridge
   has its real screen since smart-sunrise#88) and a changelog `changelogs/<versionCode>.txt` per release in both
   locales. The icon (`images/icon.png`) is drawn from the launcher icon by `storeIcon()` in
   `bridge/src/test/.../ui/BridgeScreenshotTest.kt` (`-Pscreenshots`); draw it again when the launcher icon changes.
4. **Repeat the build check at the release tag:** see "Checked" below; F-Droid's own build server and
   `fdroid checkupdates` need the public repository and the tag.
5. **Policies:** re-read the inclusion policy (six months of public development, counted from 18 December 2026, when
   the repository became public) and say openly in the request that the code is written with Claude.

## Checked

On 20 December 2026, at commit `a731a03` (version 1.0.0 / 10000 for both apps), in a throwaway container of F-Droid's
build server image `fdroidserver:buildserver-trixie` (JDK 21, fdroidserver master of 16 December 2026), with these
drafts plus a test `Builds` entry for that commit:

- `fdroid build --on-server` of both apps succeeded, and its scanner found nothing (it only removes
  `gradle-wrapper.jar`, as always). The app took about 7 minutes, the bridge about 4. `fdroid build --on-server`
  removes `sudo` when it ends, so each app needs a container of its own.
- Both APKs are byte for byte the same as the unsigned release builds from a fresh Windows clone of the same commit, so
  F-Droid can ship our signed APKs (`Binaries`) for both.
- Two plain Linux builds (`./gradlew :app:assembleRelease`, then `:bridge:assembleRelease`, each in a fresh clone)
  gave the same bytes again for each app.
- `fdroid lint` in a sparse checkout of fdroiddata's `config/` finds nothing in either file. The files are in the
  format of `fdroid rewritemeta`, which fdroiddata's CI checks: categories sorted, the long `Binaries` URL on a line
  of its own (with the trailing space after `Binaries:` that rewritemeta writes). The placeholder commit of the
  bridge is the tag name `v1.1.0`, because YAML reads a hash of only zeros as the number 0.
