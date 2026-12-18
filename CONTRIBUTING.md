# Contributing

Thanks for your interest in Smart Sunrise. Bug reports, ideas and pull requests are welcome.

## Reporting bugs and ideas

Open an issue with the [bug report](.github/ISSUE_TEMPLATE/bug_report.yml) or the
[feature request](.github/ISSUE_TEMPLATE/feature_request.yml) form. Security problems are reported privately, as
described in the [security policy](SECURITY.md).

## Building

You need the Android SDK and JDK 17 or newer; the JDK bundled with Android Studio works.

```
./gradlew assembleDebug
```

Release builds are unsigned unless you set up your own signing, see [Release signing](docs/development.md#release-signing).

## Tests and checks

Before opening a pull request, run the same tasks as the CI:

```
./gradlew assembleDebug lintDebug testDebugUnitTest
```

- All three must pass, and the goal is zero lint warnings.
- New logic gets unit tests in `app/src/test`. Several tests use Robolectric, which downloads an Android runtime jar
  from Maven Central on its first run.
- Screens are checked by hand on a device or emulator; the debug receivers described under
  [Testing on a device](docs/development.md#testing-on-a-device) start a real alarm within seconds.
- A change of the database needs a new version and an `AutoMigration`, see
  [Changing the database](docs/development.md#changing-the-database). Alarms must survive every update.

## How pull requests are merged

The main copy of this repository lives on the maintainer's own server, and GitHub mirrors its `main` branch. An
accepted pull request is therefore merged there by hand and then closed on GitHub, so it shows as "closed" instead of
"merged". Your commits keep your name.

Commit messages may end with a `Refs: inbox/...` line; it points to the maintainer's private issue tracker. You
do not need it in your own commits.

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
  `app/src/main/res/values-de/strings.xml` (German).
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

## License

Smart Sunrise is licensed under the GNU General Public License v3.0 or later (`GPL-3.0-or-later`). By contributing,
you agree that your contribution is licensed under the same terms.
