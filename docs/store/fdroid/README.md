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

1. **Version and commit in the `Builds` blocks:** the app block holds 1.0.0, the bridge block placeholders. Both get
   the tag of the release that is submitted (full commit hash).
2. **Bridge listing:** screenshots (`bridge/fastlane/metadata/android/<locale>/images/phoneScreenshots/`) once the
   bridge has its real screen, and a changelog `changelogs/<versionCode>.txt` per release in both locales.
3. **Bridge reproducibility:** not yet checked with `fdroid build`. If the bridge pulls in kotlinx.coroutines (for
   example through Compose), it needs the `emitAbort` keep rule of `app/proguard-rules.pro` as well.
4. **Checks:** `fdroid lint` and `fdroid rewritemeta` on both files, `fdroid build` of both apps, and
   `fdroid checkupdates` against the public repository.
5. **Policies:** re-read the inclusion policy (six months of public development, counted from 18 December 2026, when
   the repository became public) and say openly in the request that the code is written with Claude.
