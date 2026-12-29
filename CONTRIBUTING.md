# Contributing

**English** · [Deutsch](#beitragen)

Thanks for your interest in Smart Sunrise. Bug reports, ideas and **pull requests are very welcome**.
Smart Sunrise is maintained by one person in their spare time, so an answer can take a while.

- **Bugs and ideas:** open an issue with the [bug report](.github/ISSUE_TEMPLATE/bug_report.yml) or the
  [feature request](.github/ISSUE_TEMPLATE/feature_request.yml) form. A clear description, the app version and the
  Android version help most; a proposed fix in words is welcome too.
- **Security problems:** report them privately, as described in the [security policy](SECURITY.md).
- **Translations:** a new language is welcome, see [Translating](#translating).
- **Pull requests:** small fixes can come directly. For anything bigger, please open an issue first, so that nobody works
  in vain. An alarm clock has to be reliable, so please say what you tested. AI help is fine, as long as you understand
  and have tested the change. The notes below explain how to build and test.

### Translating

Smart Sunrise is in English and German. Translations into more languages are planned through
[Weblate](https://weblate.org), a website where texts are translated in the browser, without any code or pull request.
The project is not set up there yet. If you would like to translate, please open an issue with the
[feature request](.github/ISSUE_TEMPLATE/feature_request.yml) form and name the language first, so that nobody
translates in vain.

- **Unfinished is fine:** a text without a translation shows in English.
- **When a language comes into the app:** once about 90 % of its texts are translated.
- **Right-to-left languages** such as Arabic or Hebrew are not possible for now: the screens were never checked for them.
- **The manual** stays in English and German; only the texts of the two apps and of their store pages are translated.
- **Placeholders** such as `%1$s` or `%d` stand for a name or a number. They stay as they are, but may move within the
  sentence.
- **Credit:** translators are named in the credits of the README and of the app, if they like. Translations are under
  the same license as the app.

## Beitragen

[English](#contributing) · **Deutsch**

Danke für dein Interesse an Smart Sunrise. Fehlermeldungen, Ideen und **Pull Requests sind sehr willkommen**.
Smart Sunrise wird von einer Person in der Freizeit gepflegt, eine Antwort kann also etwas dauern.

- **Fehler und Ideen:** ein Issue mit dem Formular [Fehlerbericht](.github/ISSUE_TEMPLATE/bug_report.yml) oder
  [Funktionswunsch](.github/ISSUE_TEMPLATE/feature_request.yml) öffnen. Am meisten helfen eine klare Beschreibung,
  die App-Version und die Android-Version; ein Lösungsvorschlag in Worten ist auch willkommen.
- **Sicherheitsprobleme:** bitte nicht öffentlich, sondern wie in der [Sicherheitsrichtlinie](SECURITY.md)
  beschrieben melden.
- **Übersetzungen:** Eine neue Sprache ist willkommen, siehe [Übersetzen](#übersetzen).
- **Pull Requests:** Kleine Korrekturen gern direkt. Bei Größerem bitte zuerst ein Issue öffnen, damit niemand umsonst
  arbeitet. Auf einen Wecker muss man sich verlassen können: Schreib deshalb bitte dazu, was du getestet hast. KI-Hilfe
  ist in Ordnung, solange du die Änderung verstehst und getestet hast. Die Hinweise unten (auf Englisch) erklären Bauen
  und Testen.

### Übersetzen

Smart Sunrise gibt es auf Englisch und Deutsch. Übersetzungen in weitere Sprachen sind über
[Weblate](https://weblate.org) geplant, eine Website, auf der man Texte im Browser übersetzt, ganz ohne Code und ohne
Pull Request. Dort ist das Projekt noch nicht eingerichtet. Wenn du übersetzen möchtest, öffne bitte zuerst ein Issue mit
dem Formular [Funktionswunsch](.github/ISSUE_TEMPLATE/feature_request.yml) und nenne die Sprache, damit niemand umsonst
übersetzt.

- **Unfertig ist in Ordnung:** Ein Text ohne Übersetzung erscheint auf Englisch.
- **Wann eine Sprache in die App kommt:** sobald etwa 90 % ihrer Texte übersetzt sind.
- **Sprachen, die von rechts nach links laufen**, etwa Arabisch oder Hebräisch, gehen vorerst nicht: Die Bildschirme
  wurden dafür nie geprüft.
- **Das Handbuch** bleibt auf Englisch und Deutsch; übersetzt werden nur die Texte der beiden Apps und ihrer Store-Seiten.
- **Platzhalter** wie `%1$s` oder `%d` stehen für einen Namen oder eine Zahl. Sie bleiben, wie sie sind, dürfen aber im
  Satz an eine andere Stelle.
- **Nennung:** Wer übersetzt, wird auf Wunsch in den Credits der README und der App genannt. Übersetzungen stehen unter
  derselben Lizenz wie die App.

---

The rest of this file is for building and changing the app.

## Building

You need the Android SDK and JDK 17 or newer; the JDK bundled with Android Studio works.

```
./gradlew assembleDebug
```

Release builds are unsigned unless you set up your own signing, see [Release signing](docs/development.md#release-signing).

## Tests and checks

Before committing, run the same tasks as the CI:

```
./gradlew detektAll assembleDebug lintDebug testDebugUnitTest
```

- All four must pass, and the goal is zero lint warnings. detekt fails for every new finding, see
  [Static analysis](docs/development.md#static-analysis).
- New logic gets unit tests in `app/src/test`. Several tests use Robolectric, which downloads an Android runtime jar
  from Maven Central on its first run.
- Screens are checked by hand on a device or emulator; the debug receivers described under
  [Testing on a device](docs/development.md#testing-on-a-device) start a real alarm within seconds.
- A change of the database needs a new version and an `AutoMigration`, see
  [Changing the database](docs/development.md#changing-the-database). Alarms must survive every update.

## Permissions

The CI also builds the unsigned release APKs and checks their permissions against an allowlist, one per APK:
`config/allowed-permissions/app.txt` for the app and `config/allowed-permissions/bridge.txt` for the bridge app of the
remote control. The check reads the finished APK, so it also catches a permission that a library brings in through
the manifest merger. To run it locally (it needs Python 3 and finds `aapt2` in the Android SDK):

```
./gradlew assembleRelease
python3 scripts/check_permissions.py app/build/outputs/apk/release/*.apk config/allowed-permissions/app.txt
python3 scripts/check_permissions.py bridge/build/outputs/apk/release/*.apk config/allowed-permissions/bridge.txt
python3 -m unittest discover -s scripts -t scripts
```

- A permission in the APK that is not on its list fails the build. If you need a new permission, add it to the right
  list with a comment why; if a dependency brought it, remove it there instead
  (`tools:node="remove"` in the manifest).
- A listed permission that is no longer in the APK only gives a hint; remove it from the list.
- The app never gets INTERNET. Everything that talks to the network belongs to the bridge app, the only APK with
  INTERNET on its list.

## Where the code lives

The main copy of this repository lives on the maintainer's own server, and GitHub mirrors its `main` branch, so
changes made directly on GitHub would be overwritten. Accepted pull requests are therefore merged there and reach GitHub
with the next sync. Commit messages may end with a `Refs: inbox/...` line; it points
to the maintainer's private issue tracker.

## Code style

- Kotlin with Jetpack Compose, formatted like the existing code: the Kotlin coding conventions with four spaces.
- Names are written out and explain themselves (`remainingSeconds`, not `remSec`).
- Public and internal declarations get KDoc, and comments explain why the code works the way it does where the code
  cannot show it, especially around alarms and their fallbacks (see [Reliability](docs/architecture.md#reliability)).
- Code, comments, commit messages and documentation are in English. Commit messages describe the change in plain
  words, starting with a verb, such as "Add a timer and a configurable clock widget".
- User-facing changes get a line under `[Unreleased]` in the [changelog](CHANGELOG.md).

## Texts in the app

The app is in English and German from the start, and both are required for every change:

- No hard-coded text in the UI: every text is a string resource.
- Each new or changed string goes into both `app/src/main/res/values/strings.xml` (English) and
  `app/src/main/res/values-de/strings.xml` (German), those of the bridge app into the same files under `bridge/`.
- Other languages may be incomplete and are not edited here, see [Translations](docs/development.md#translations). A text
  that is removed or gets other placeholders in English has to go from every `values-*/strings.xml`.
- Screen readers need labels too: content descriptions and state texts count as UI texts.

## Bundled data and media

Recordings, map data and other third-party files need a license that allows bundling, checked at the original
source and credited in the README and the about dialog, as described under
[Choosing recordings](docs/architecture.md#choosing-recordings).

## Releasing

The version is set in two lines of `gradle.properties`:

```properties
appVersionName=1.0.0
appVersionCode=10000
```

To release, raise the name (major for very significant changes, minor for new features, patch for fixes; minor and
patch go up to 99), set the code to `major * 10000 + minor * 100 + patch`, and update the version at the top of the
README. The build stops and names the right code if the two lines do not match. The code is written out because F-Droid
reads it from this file and cannot calculate it.

A release goes through these steps, in this order:

1. **Version:** raise the name (see above), set the code, and update the version at the top of the README.
2. **Changes:** turn the `[Unreleased]` section of [CHANGELOG.md](CHANGELOG.md) into `[X.Y.Z] - date` and start a new,
   empty `[Unreleased]` above it. Write a short summary for the app stores into
   `app/fastlane/metadata/android/en-US/changelogs/<code>.txt` and `.../de-DE/changelogs/<code>.txt` (at most 500
   characters each, `<code>` is the version code, for example `10001.txt`). F-Droid shows these files.
3. **Build:** build the signed release APK from a fresh clone of that commit, with no local changes, as described in
   [Reproducible release builds](docs/development.md#reproducible-release-builds). Keep the R8 mapping file
   (`app/build/outputs/mapping/release/mapping.txt`) that belongs to it.
4. **Test:** check the APK on an emulator with a restored backup, then use it on a real phone for at least one night.
   Only then tag: someone may install a published release at once, and Android does not accept a lower version as an
   update.
5. **Tag:** an annotated tag `vX.Y.Z` on exactly the commit the APK was built from. F-Droid builds the app from this tag.
6. **GitHub release:** for the existing tag, titled "Smart Sunrise X.Y.Z", with the store summary in English and
   German, a link to the changelog section, the SHA-256 of the APK and of the signing certificate. Attach the APK as
   `smart-sunrise-X.Y.Z.apk` and the mapping file as `mapping-X.Y.Z.zip`. Obtainium picks up the release from here.

## License

Smart Sunrise is licensed under the GNU General Public License v3.0 or later (`GPL-3.0-or-later`); forks and changed
versions stay under the same terms.
