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
at the release tag: `app/fastlane/metadata/android/` for the app, `bridge/fastlane/metadata/android/` for the bridge
(<https://f-droid.org/en/docs/All_About_Descriptions_Graphics_and_Screenshots/>). There is no root `fastlane/` on purpose:
fdroidserver would read it for every app of the repository. A `<subdir>/fastlane/` folder is read only for its own
app, by fdroidserver master since July 2025 (the 2.4 releases do not read it at all).

## What the drafts rely on

- **Version:** both apps take `appVersionName` and `appVersionCode` from `gradle.properties`, so one tag `vX.Y.Z`
  releases both. `UpdateCheckData` reads the two values from there. So every new tag also brings a new bridge
  version to F-Droid, even when only the app changed. Until the first tag that contains the bridge,
  `fdroid checkupdates` reports for the bridge "current version is newer" (its placeholder 1.1.0 against 1.0.0).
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

1. **Version and commit in the `Builds` blocks:** the app block holds 1.0.0, the bridge block placeholders (1.1.0 and
   the tag name as commit). Both get the version of the release that is submitted and the full commit hash of its
   tag.
2. **Bridge listing:** screenshots (`bridge/fastlane/metadata/android/<locale>/images/phoneScreenshots/`, the bridge
   has its real screen since smart-sunrise#88) and a changelog `changelogs/<versionCode>.txt` per release in both
   locales. The icon (`images/icon.png`) is drawn from the launcher icon by `storeIcon()` in
   `bridge/src/test/.../ui/BridgeScreenshotTest.kt` (`-Pscreenshots`); draw it again when the launcher icon changes.
3. **Repeat the build check at the tag that is submitted:** the recipe in "Checked" below, with the unchanged draft.
   Dependencies move on between releases (a new R8 can bring back a race like the `emitAbort` one), so the check at
   1.0.0 does not cover a later tag. Only F-Droid's own build server is still untested.
4. **Policies:** re-read the inclusion policy (six months of public development, counted from 18 December 2026, when
   the repository became public) and say openly in the request that the code is written with Claude. F-Droid has no
   rule on AI-written code yet; an anti-feature for it is under discussion
   (<https://gitlab.com/fdroid/admin/-/work_items/641>), so look there again before the request.

## Checked

On 20 December 2026, at the tag `v1.0.0`, with the app draft exactly as it is here (public GitHub repository,
`Binaries` and `AllowedAPKSigningKeys` included), in a throwaway container of `fdroidserver:buildserver-trixie`
(JDK 21, fdroidserver master of 16 December 2026, fdroiddata `config/` of 20 December 2026):

- `fdroid readmeta` and `fdroid lint` find nothing in either draft, and `fdroid rewritemeta` leaves both unchanged.
- `fdroid checkupdates` of the app finds the tag `v1.0.0` and 1.0.0 / 10000, the values already in the draft.
- `fdroid build --on-server` of the app succeeded in about 10 minutes (2.5 CPUs). Its scanner found nothing, and the
  build itself downloaded the release APK through `Binaries`: "compared built binary to supplied reference binary
  successfully", "supplied reference binary has allowed signer 5a4d14af…".
- Cross-check by hand: all 192 entries of the F-Droid build equal those of `smart-sunrise-1.0.0.apk` from the GitHub
  release; the signature of the release APK, copied with `apksigcopier` onto the F-Droid build, verifies with
  `apksigner` 34 and gives a file byte for byte the same as the release APK. The release APK has no dependency info
  block in its signing block (only the v2 signature and padding), and `version-control-info.textproto` names the
  tag's commit.

Before that, on 20 December 2026, at commit `a731a03` (version 1.0.0 / 10000 for both apps), in a throwaway container
of the same image, with these drafts plus a test `Builds` entry for that commit:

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
