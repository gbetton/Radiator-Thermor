# Radiator Thermor

Android app for controlling Thermor radiators through the Overkiz platform with a Cozytouch account.

## User guide

The app is in French: the labels below are quoted as they appear on screen, with their meaning.
The screenshots show made-up radiators.

### Sign in

<img src="docs/user-guide/login.png" alt="Sign-in screen" width="270" align="right">

Sign in with the email address and password of your Cozytouch account, then tap **Se connecter** (sign in).

- **Se souvenir de moi** (remember me) keeps your credentials, encrypted on the phone. The app then signs in on
  its own: at launch, behind a **Connexion…** (signing in) screen (see [Signing in on its own](#signing-in-on-its-own)),
  and whenever the session expires. It also
  lets the app check your radiators in the background for the status bar icon (see
  [Status bar icon](#status-bar-icon)). If signing in on its own fails, the sign-in screen says so, with the form
  filled in.
- **Supprimer les identifiants enregistrés** (delete saved credentials) erases them from the phone.
- **Mot de passe oublié ?** (forgot password) opens the [password reset](#reset-a-forgotten-password).
- **Créer un compte** (create an account) opens the [account creation](#create-an-account).

<br clear="right">

### Signing in on its own

<img src="docs/user-guide/reconnecting.png" alt="Signing in on its own" width="270" align="right">

When you chose **Se souvenir de moi**, the app opens on this **Connexion…** (signing in) screen while it signs
in with your saved credentials, then shows the radiator list. If signing in fails, the sign-in screen says
**La reconnexion automatique a échoué.** (signing in on its own failed) with the reason, the form filled in.
After you log out from the settings, the app opens on the sign-in screen instead, until you sign in again.

<br clear="right">

### Radiator list

<img src="docs/user-guide/radiators.png" alt="Radiator list" width="270" align="right">

Once signed in, the app lists the radiators of your account, grouped by state:

- radiators that are on (**Allumé**) come first, then those that are off (**Éteint**), then those Overkiz cannot
  reach (**Hors ligne**, offline);
- within each group, radiators are listed by room, until you choose another order: long-press a card, then drag
  it up or down. A card only moves within its group, and the app keeps your order, also after a restart. With
  TalkBack, use the **Monter** and **Descendre** actions of a card;
- when a room has several radiators, each card also shows the radiator's own name;
- a radiator that is on shows the measured room temperature, an arrow, then its setpoint in orange; a radiator
  that is off shows only the measured temperature.

The list refreshes every minute while it is open. Pull it down to refresh it at once.

<br clear="right">

### Turn a radiator on or off and change its setpoint

<img src="docs/user-guide/setpoint-change.png" alt="Setpoint being changed" width="270" align="right">

- The switch on each card turns the radiator on or off.
- While a radiator is on, **−** and **+** lower or raise its setpoint by 0.5 °C, from 7 °C to the radiator's
  maximum. Press as many times as needed: the setpoint is sent 2 seconds after your last press.

The app shows a change only once the radiator confirms it. Until then, a progress indicator replaces the switch
and the chosen setpoint shows in white, as in the bedroom (**Chambre**) here; it turns orange once confirmed.

<br clear="right">

### Turn a radiator off at an end time

<img src="docs/user-guide/end-time.png" alt="End time changed" width="270" align="right">

Each radiator that is on shows its end time, **Arrêt à 23:00** (stop at 23:00) by default: the app turns the
radiator off at that time, even when the app is closed.

- Turning a radiator on schedules its stop. If its end time has already passed today, the app first moves it to
  half an hour from now, rounded to the nearest half hour.
- Tap the end time to change it, on a clock dial or with the keyboard, then tap **Valider** (confirm). A time that
  has passed today means tomorrow. A message above the card says how long the radiator will stay on, here
  **Chambre restera allumé encore 2 h 30** (the bedroom will stay on for another 2 h 30).
- A grayed end time is not scheduled, for example when the radiator was turned on outside the app: tap it to
  schedule the stop.
- Once the radiator is off, by hand or at its end time, its end time goes back to 23:00.

The stop is exact only with the *Alarms & reminders* permission: the first time a stop is scheduled, the app opens
that setting. Without it, the stop may come a few minutes late. A stop needs **Se souvenir de moi** at sign-in, so
the app can reach the radiator while it is closed; if it fails, the card says so in red and a notification tells
you the radiator is still on.

<br clear="right">

### Status bar icon

While at least one radiator is on, a flame icon stays in the status bar. Its notification lists the rooms that
are heating, in the order of the list; tapping it opens the app. On Android 13 and later, the app asks for
permission to show it.

The icon follows the radiator list while the app is open. When the app is closed, it is refreshed in the
background, if you chose **Se souvenir de moi** at sign-in.

On Pixel phones, the icon of this silent notification shows only if *Hide silent notifications in status bar* is
turned off in the phone's notification settings.

### Settings

<img src="docs/user-guide/settings.png" alt="Settings" width="270" align="right">

The gear icon at the top of the radiator list opens the settings (**Réglages**).

**Actualisation de l’icône** (icon refresh) sets how often the background check refreshes the status bar icon:
every 15 minutes, every 30 minutes or every hour.

The icon to the right of the **Réglages** title logs you out (**Se déconnecter**) and returns to the sign-in
screen. Your credentials stay saved to fill the form in, but the app no longer signs in on its own until you sign
in again. While automatic stops are scheduled (see [Turn a radiator off at an end time](#turn-a-radiator-off-at-an-end-time)),
logging out is refused: turn those radiators off first.

<br clear="right">

### Remove a radiator

The **Radiateurs** section of the settings (see the screenshot above) lists your radiators. The trash icon next to
a radiator removes it from your Cozytouch account and bridge, after you confirm with **Supprimer** (remove);
**Annuler** (cancel) keeps it. The radiator then disappears from the app and from the Cozytouch app: to get it
back, add it again with **+** (see [Add a radiator](#add-a-radiator)).

### Add a radiator

| 1. Prepare | 2. Search | 3. Room |
| --- | --- | --- |
| <img src="docs/user-guide/add-radiator-1-prepare.png" alt="Add a radiator, preparation step" width="230"> | <img src="docs/user-guide/add-radiator-2-search.png" alt="Add a radiator, search step" width="230"> | <img src="docs/user-guide/add-radiator-3-room.png" alt="Add a radiator, room step" width="230"> |

The **+** icon of the radiator list adds a Thermor radiator connected via io through your Cozytouch bridge, one
radiator at a time:

1. On the radiator, open Menu > Paramétrages > Connectivité > Connexion, then tap **Rechercher le radiateur**
   (search for the radiator).
2. The bridge looks for the radiator showing its connection screen. This can take a minute.
3. Choose the radiator's room (**Pièce**): a room without a radiator yet, or **Nouvelle pièce** (new room) with
   its name. Then tap **Ajouter** (add).

You are back on the radiator list, which shows **Radiateur ajouté.** (radiator added) and the new radiator. Other
devices and connection methods are not supported. To put a radiator in a room that already has io radiators, use
the Cozytouch app.

### Add a Cozytouch bridge

| 1. Plug in | 2. PIN |
| --- | --- |
| <img src="docs/user-guide/add-bridge-1-prepare.png" alt="Add a bridge, plug-in step" width="230"> | <img src="docs/user-guide/add-bridge-2-pin.png" alt="Add a bridge, PIN step" width="230"> |

When your account has no Cozytouch bridge yet, **+** first adds one (**Ajouter un bridge**):

1. Plug the bridge in and connect it to your Internet box, wait until its light stays on, then tap **Suivant**
   (next).
2. Type the 12-digit PIN printed on the bridge's label, or tap **Scanner le QR code** (scan the QR code) to read
   it, then tap **Ajouter le bridge** (add the bridge). This can take a few minutes.

The radiator flow then opens, to add your first radiator. If your account has no home yet, as when it was created
from this app, the app creates one named « Maison ».

### Create an account

<img src="docs/user-guide/create-account.png" alt="Account creation" width="270" align="right">

From the sign-in screen, **Créer un compte** creates a Cozytouch account:

1. Type your email address, then choose a password and type it again (**Confirmer le mot de passe**).
2. Check **J’accepte les conditions générales d’utilisation de Cozytouch** (I accept the Cozytouch terms of use).
   **Lire les conditions générales d’utilisation** opens them in the browser.
3. Tap **Créer le compte** (create the account).

The sign-in screen then shows your address: type your password and sign in. To see radiators, the account still
needs a Cozytouch bridge, paired in the Cozytouch app.

<br clear="right">

### Reset a forgotten password

| 1. Email address | 2. Code | 3. New password |
| --- | --- | --- |
| <img src="docs/user-guide/password-reset-1-email.png" alt="Password reset, email step" width="230"> | <img src="docs/user-guide/password-reset-2-code.png" alt="Password reset, code step" width="230"> | <img src="docs/user-guide/password-reset-3-new-password.png" alt="Password reset, new password step" width="230"> |

From the sign-in screen, **Mot de passe oublié ?** resets your Cozytouch password in three steps:

1. Check your email address, then tap **Envoyer le code** (send the code).
2. Type the 6-digit code you received by email, then tap **Valider le code** (check the code).
   **Renvoyer le code** sends a new one.
3. Type your new password twice, then tap **Enregistrer** (save).

You are back on the sign-in screen, with your email address filled in: sign in with the new password.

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
   git clone https://github.com/gbetton/Radiator-Thermor.git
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
| `./gradlew jacocoDebugReport` | Test coverage of the unit and instrumented tests together (needs a device or emulator); `jacocoDebugUnitTestReport` and `jacocoDebugAndroidTestReport` give each kind on its own. Reports in `app/build/reports/jacoco/` |

Run everything CI runs, except the instrumented tests, before pushing:

```sh
./gradlew spotlessCheck detekt lintDebug testDebugUnitTest assembleDebug
```

Reports are written to `build/reports/` (detekt) and `app/build/reports/` (lint, tests).

## Continuous integration

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on every pull request and on every push to `main`:

1. A secret scan of the whole git history with [gitleaks](https://github.com/gitleaks/gitleaks) (API keys, tokens,
   private keys, passwords...). To run it locally, install gitleaks and run `gitleaks git --redact .`. A value that
   is not a secret is allowed, with the reason, in [`.gitleaks.toml`](.gitleaks.toml).
2. Formatting (`spotlessCheck`), detekt, Android Lint, unit tests, the debug build and an unsigned release build.
3. Instrumented tests on an API 37 emulator.

These jobs must pass before a pull request can be merged.

The emulator job also measures the test coverage (lines, branches and instructions) of the unit tests, the
instrumented tests and both together, with the detail by package. It is shown in the summary of the CI run and, on a
pull request, in a comment that is updated on every push; the HTML reports are in the `instrumented-test-reports`
artifact. To get the same summary locally:

```sh
./gradlew jacocoDebugUnitTestReport jacocoDebugAndroidTestReport jacocoDebugReport
scripts/coverage-summary.py Unit=app/build/reports/jacoco/debugUnitTest/report.xml \
  Instrumented=app/build/reports/jacoco/debugAndroidTest/report.xml All=app/build/reports/jacoco/debug/report.xml
```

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
docs/user-guide/   screenshots of the user guide, generated by scripts/update-user-guide-screenshots.sh
scripts/           helper scripts (commit message check, user guide screenshots)
```

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) for the branch, commit and pull request workflow, and
[docs/CONVENTIONS.md](docs/CONVENTIONS.md) for code style, naming and project organization.
