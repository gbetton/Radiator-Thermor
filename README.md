# Radiator Thermor

Android app for controlling Thermor radiators through the Overkiz platform with a Cozytouch account.

## Requirements

| Tool | Version |
| --- | --- |
| JDK | 17 (Temurin recommended) |
| Android Studio | Rabbit 2 (2026.2.2) or newer, required by Android Gradle Plugin 9.5 |
| Android SDK | Platform 37.2, Build-Tools 36.0.0 (Gradle installs missing packages once their licenses are accepted) |
| Gradle | Provided by the wrapper (`./gradlew`), do not install it separately |

The app compiles against API 37.2, targets API 37 (Android 17) and supports devices from API 26 (Android 8.0).

## Setup

1. Clone the repository:
   ```sh
   git clone https://github.com/labot07/Radiator-Thermor.git
   cd Radiator-Thermor
   ```
2. Point Gradle to your Android SDK. Android Studio does this automatically when the project is opened.
   From the command line, set `ANDROID_HOME` or create `local.properties` (it is git-ignored):
   ```properties
   sdk.dir=/path/to/Android/sdk
   ```
3. Open the project in Android Studio, or build it from the command line (see below).

## Build and run

```sh
./gradlew assembleDebug     # build the debug APK (app/build/outputs/apk/debug/)
./gradlew installDebug      # install it on a connected device or running emulator
```

In Android Studio, select the `app` run configuration and press Run.

## Quality checks

| Command | What it does |
| --- | --- |
| `./gradlew spotlessApply` | Formats Kotlin, Gradle scripts and other text files |
| `./gradlew spotlessCheck` | Fails if any file is not formatted |
| `./gradlew detekt` | Kotlin static analysis (`config/detekt/detekt.yml`) |
| `./gradlew lintDebug` | Android Lint; warnings are treated as errors |
| `./gradlew testDebugUnitTest` | Local JVM unit tests (`app/src/test`) |
| `./gradlew connectedDebugAndroidTest` | Instrumented tests on a device or emulator (`app/src/androidTest`) |

Run everything CI runs, except the instrumented tests, before pushing:

```sh
./gradlew spotlessCheck detekt lintDebug testDebugUnitTest assembleDebug
```

Reports are written to `build/reports/` (detekt) and `app/build/reports/` (lint, tests).

## Continuous integration

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on every pull request and on every push to `main`:

1. Formatting (`spotlessCheck`), detekt, Android Lint, unit tests, the debug build and an unsigned release build.
2. Instrumented tests on an API 37 emulator.

Both jobs must pass before a pull request can be merged.

## Releases

Pushing a tag `vMAJOR.MINOR.PATCH` runs the CI. If every check passes, a third job builds a signed APK and App Bundle
and publishes them in a GitHub release with generated release notes.

```sh
git switch main && git pull
git tag v1.2.0
git push origin v1.2.0
```

The version name comes from the tag (`1.2.0`) and the version code is derived from it
(`major * 10000 + minor * 100 + patch`, here `10200`), so each release must use a higher version than the last.

### Signing setup (once)

1. Create the release keystore and keep it, with its passwords, somewhere safe and backed up.
   If it is lost, already installed apps can no longer be updated.
   ```sh
   keytool -genkeypair -v -keystore release.jks -alias radiator -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Store it in the repository secrets. Never commit it (`*.jks` is git-ignored).
   ```sh
   base64 -i release.jks | gh secret set RELEASE_KEYSTORE_BASE64
   gh secret set RELEASE_KEYSTORE_PASSWORD
   gh secret set RELEASE_KEY_ALIAS      # e.g. radiator
   gh secret set RELEASE_KEY_PASSWORD
   ```

To build a signed release locally, set the same variables, with `RELEASE_KEYSTORE_FILE` pointing to the keystore file:

```sh
RELEASE_KEYSTORE_FILE=/path/to/release.jks RELEASE_KEYSTORE_PASSWORD=... RELEASE_KEY_ALIAS=radiator \
RELEASE_KEY_PASSWORD=... ./gradlew assembleRelease -PappVersionName=1.2.0
```

Without these variables, `assembleRelease` produces an unsigned APK.

## Project layout

```
app/
  src/main/        application code and resources
  src/test/        local JVM unit tests
  src/androidTest/ instrumented tests (device/emulator)
config/detekt/     detekt rules
gradle/            version catalog (libs.versions.toml) and wrapper
docs/              project conventions and decisions
```

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) for the branch, commit and pull request workflow, and
[docs/CONVENTIONS.md](docs/CONVENTIONS.md) for code style, naming and project organization.
