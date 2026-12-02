# Instructions for Claude

Android app (Kotlin, Jetpack Compose) for controlling Thermor radiators through Overkiz/Cozytouch.
The full rules are in [CONTRIBUTING.md](CONTRIBUTING.md) and [docs/CONVENTIONS.md](docs/CONVENTIONS.md);
follow them on every change. The essentials:

## Workflow for every change

A change that affects features (new or changed user-visible behavior, a bug fix, or a dependency or toolchain
upgrade, which can break features) needs a GitHub issue. Other changes (refactoring, tooling, documentation,
tests) may be made without an issue: skip the issue-related steps below.

1. If there is an issue, read it live with `gh issue view <n>`. Never save issues to local files: they can change.
   When you create one with `gh issue create`, follow the sections of the matching template in
   `.github/ISSUE_TEMPLATE/` and add it to the "Radiateur" project: `gh` does not apply issue forms.
2. Start from an up-to-date `main`: `git fetch origin && git switch -c <type>/<n>-<short-description> origin/main`
   (`type`: feature, fix, chore, docs, refactor, test; drop `<n>-` without an issue). Never commit on `main`.
3. Make small, focused commits. Each one must build and pass the checks on its own. Its message follows
   [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/), as detailed in CONTRIBUTING.md:
   `<type>[(<scope>)][!]: <description>` (`feat`, `fix`, `docs`, `refactor`, `test`, `build`, `ci`, `chore`...),
   and with an issue, its summary line ends with `(#<n>)`.
4. Before each commit, run:
   ```sh
   ./gradlew spotlessApply
   ./gradlew spotlessCheck detekt lintDebug testDebugUnitTest assembleDebug
   ```
   Also run `./gradlew connectedDebugAndroidTest` (emulator) for UI or Android-specific changes.
5. Before opening a pull request that changes the app, have the user test it: start the emulator (or reuse the
   running one), install the build with `./gradlew installDebug`, launch the app, then ask the user to test the
   change and say what to check. Open the pull request only once the user confirms it works; if they report a
   problem, fix it in the relevant commit and ask again.
6. Rebase on `origin/main` before pushing, then open a pull request with `gh pr create` that fills in
   `.github/pull_request_template.md`: `Closes #<n>` (or `None` without an issue), what changed, and how to test it.
7. Review comments (read them with `gh api`, including pending reviews): never add new commits for them.
   Fold each change into the commit it belongs to (`git commit --fixup=<sha>` + `git rebase -i --autosquash
   origin/main`, or `edit` in an interactive rebase), rerun the checks on every rewritten commit, then
   `git push --force-with-lease`.
8. Never merge a pull request yourself: the user merges it with "Rebase and merge" (never squash or merge
   commit) once CI passes and it has been reviewed, possibly by its author. After a base pull request is merged,
   move stacked branches onto `origin/main` with `git rebase --onto` and force-push them with lease.

## User interface choices

For every new screen, component or visual element, and for every change to an existing one (icon, colors, layout,
wording, images, and so on), propose several options to the user before implementing it, for example as mockups,
screenshots or short descriptions, and wait for their choice. Do not pick a design on your own, even for a small
change.

When the user chooses between user interface options (icon, colors, layout, wording, images, and so on), record
the decision in the description of the related GitHub issue, in a dedicated `## User interface choices` section:
read the current description live (`gh issue view <n> --json body`), add the section or extend it, then save it
with `gh issue edit <n> --body-file <file>`. Do not post the decision as a comment. For each choice, say which
option was chosen and describe it, list the rejected alternatives, and link the proposals. The issue then keeps
the reason for the design, even after review threads are resolved.

## User guide

The [user guide](README.md#user-guide) in README.md describes the main features, with screenshots and without
the error cases. Keep it up to date in the same pull request as any change to a feature or to the user interface:

- update its text: new or changed features, labels, behaviors;
- regenerate the screenshots with `ANDROID_SERIAL=emulator-5554 scripts/update-user-guide-screenshots.sh` (on the
  Pixel 9 API 37 emulator, so the images stay comparable), and look at them before committing;
- for a new screen or a new state worth showing, add it to `UserGuideScreenshots` (made-up data only, never a real
  account) and to the guide.

## Outdated versions

When a build, CI run or tool reports an outdated version (Gradle, Android Gradle Plugin, Kotlin, GitHub
Actions, libraries, tools), do not just mention it: create a GitHub issue for the upgrade with `gh issue create`,
then implement it on its own branch and pull request, following the workflow above.

## Code

- Organize code by feature: `feature/<name>/` with `<Name>Screen`, `<Name>ViewModel` and `data/`.
- No hard-coded user-facing strings, no `!!`, and a comment explaining every suppressed rule.
- Add or update tests with every change: unit tests in `app/src/test`, instrumented tests in `app/src/androidTest`.
- Never commit secrets, keystores or `local.properties`.
