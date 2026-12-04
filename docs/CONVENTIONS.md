# Project conventions

These are the defaults for this project. Change them through a pull request that also updates this document.

## Technical decisions

| Topic | Decision | Reason |
| --- | --- | --- |
| Language | Kotlin only | Standard for modern Android development |
| UI | Jetpack Compose with Material 3 | Declarative UI, no XML layouts to maintain |
| Build | Gradle Kotlin DSL with a version catalog (`gradle/libs.versions.toml`) | Typed build scripts and one place for dependency versions |
| SDK levels | `minSdk 26`, `targetSdk 37`, `compileSdk 37.2` | API 26+ covers almost all active devices and brings `java.time` and adaptive icons. `compileSdk` follows what the AndroidX libraries require; raising `targetSdk` changes runtime behavior, so it is done separately |
| Toolchain | Gradle 9, Android Gradle Plugin 9 with built-in Kotlin, Kotlin 2.4 | Current stable versions; outdated versions are upgraded through a dedicated issue |
| Java toolchain | JDK 17 | Required by the Android Gradle Plugin |
| Modules | A single `:app` module | Enough for an app of this size; split into modules only when build time or boundaries require it |
| Formatting | ktlint (official style) through Spotless | Formatting is automatic and never discussed in review |
| Static analysis | detekt (default rules + `config/detekt/detekt.yml`) and Android Lint (warnings as errors) | Catches code smells and Android-specific issues early |
| Networking | OkHttp with kotlinx.serialization; coroutines for asynchronous work | Small, well-known libraries; MockWebServer tests the HTTP flows on the JVM |
| Dependency injection | Manual: `AppContainer`, held by `RadiatorApplication`, and `ViewModel` factories | Enough for a single-module app; no framework or code generation to maintain |
| Secret storage | Values encrypted with an AES-GCM key from the Android Keystore (`KeystoreStringCipher`) | AndroidX `EncryptedSharedPreferences` is deprecated; the key never leaves the Keystore |
| Background work | WorkManager periodic work for the status bar icon (every 15 minutes at least, the shortest period Android allows); exact `AlarmManager` alarms for automatic stops, which hand the stop to expedited WorkManager work and are set again after a reboot (`RECEIVE_BOOT_COMPLETED`) | Periodic work survives app restarts and reboots and respects battery limits; a stop must happen at its time, which only exact alarms guarantee while the phone sleeps (`SCHEDULE_EXACT_ALARM`, granted by the user in "Alarms & reminders") |
| Secret scanning | gitleaks (default rules) over the whole git history in CI, with a pinned and checksum-verified release | Catches a committed key, token or password before it is merged; the history is scanned because a removed secret is still published in older commits |
| Tests | JUnit 4 for unit tests; AndroidX Test + Compose UI Test for instrumented tests | The default, well-supported Android test stack |
| Test coverage | JaCoCo through the Android Gradle Plugin (`enableUnitTestCoverage`, `enableAndroidTestCoverage`) and `jacocoDebug*Report` tasks that report unit tests, instrumented tests and both together over the same classes; summarized in CI by `scripts/coverage-summary.py` | No extra plugin or external service; shown in the CI summary and on each pull request. No minimum is enforced yet |

## Code style

- Formatting is defined by [`.editorconfig`](../.editorconfig) and enforced by `./gradlew spotlessCheck`.
  Run `./gradlew spotlessApply` before committing instead of formatting by hand.
- Maximum line length: 120 characters.
- Use trailing commas in multi-line parameter and argument lists.
- Prefer immutable data (`val`, read-only collections, `data class`).
- No `!!`: handle nullability explicitly.
- No hard-coded user-facing strings: put them in `res/values/strings.xml`.
- Keep functions small; detekt flags overly long or complex code.
- Comment *why*, not *what*. Public APIs that are not self-explanatory get a KDoc comment.
- Suppressing a lint or detekt rule (`@Suppress`, `tools:ignore`) requires a comment that explains why.

## Naming

| Element | Convention | Example |
| --- | --- | --- |
| Packages | lowercase, no underscores | `com.gbetton.radiator.feature.login` |
| Classes, interfaces, objects | `PascalCase` | `RadiatorRepository` |
| Functions, properties, variables | `camelCase` | `refreshRadiators()` |
| Constants (`const val`, top-level immutable values) | `UPPER_SNAKE_CASE` | `DEFAULT_END_TIME` |
| Composable functions | `PascalCase`, noun describing the UI | `RadiatorList`, `LoginScreen` |
| Screens / ViewModels | `<Name>Screen`, `<Name>ViewModel` | `LoginScreen`, `LoginViewModel` |
| Interfaces and implementations | interface without prefix, implementation describes how | `RadiatorRepository`, `OverkizRadiatorRepository` |
| Test classes | `<ClassUnderTest>Test` | `LoginViewModelTest` |
| Test functions | describe the behavior, backticks allowed | `` `setpoint is hidden when radiator is off`() `` |
| Resources | `snake_case` with type prefix | `ic_radiator`, `login_title`, `screen_padding` |

## Project organization

Code is organized **by feature**, with shared code in dedicated packages:

```
com.gbetton.radiator
├── MainActivity.kt          entry point
├── ui/theme/                Compose theme (colors, typography)
├── ui/component/            composables shared by several screens
├── core/                    code shared by several features (network, storage, utilities)
└── feature/<name>/          one package per feature, e.g. feature/login, feature/radiators
    ├── <Name>Screen.kt      composables
    ├── <Name>ViewModel.kt   UI state and events
    └── data/                repositories and data sources for this feature
```

- UI code (composables) does not call the network or storage directly; it goes through a ViewModel.
- Business logic lives outside composables, so it can be unit tested on the JVM.
- Tests mirror the package structure of the code they test.

## Tests

| Kind | Location | Runs on | Command |
| --- | --- | --- | --- |
| Unit tests | `app/src/test/` | Local JVM | `./gradlew testDebugUnitTest` |
| Instrumented tests | `app/src/androidTest/` | Device or emulator | `./gradlew connectedDebugAndroidTest` |

- Test logic with unit tests first; use instrumented tests for UI and Android framework behavior.
- Every bug fix comes with a test that fails without the fix, when practical.

## Security

- Never commit credentials, tokens, keystores or `local.properties`.
- Secrets stored on the device must be encrypted. App backups exclude shared preferences
  (see `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml`).
