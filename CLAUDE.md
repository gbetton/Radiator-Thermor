# Instructions for Claude

Android app (Kotlin, Jetpack Compose) for controlling Thermor radiators through Overkiz/Cozytouch.
The full rules are in [CONTRIBUTING.md](CONTRIBUTING.md) and [docs/CONVENTIONS.md](docs/CONVENTIONS.md);
follow them on every change. The essentials:

## Workflow for every issue

1. Read the issue live with `gh issue view <n>`. Never save issues to local files: they can change.
2. Start from an up-to-date `main`: `git fetch origin && git switch -c <type>/<n>-<short-description> origin/main`
   (`type`: feature, fix, chore, docs, refactor, test). Never commit on `main`.
3. Make small, focused commits. Each one must build and pass the checks on its own, and its message
   must end its summary line with `(#<n>)`.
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
   `.github/pull_request_template.md`: `Closes #<n>`, what changed, and how to test it.
7. Review comments (read them with `gh api`, including pending reviews): never add new commits for them.
   Fold each change into the commit it belongs to (`git commit --fixup=<sha>` + `git rebase -i --autosquash
   origin/main`, or `edit` in an interactive rebase), rerun the checks on every rewritten commit, then
   `git push --force-with-lease`.
8. Never merge a pull request yourself: the user merges it with "Rebase and merge" (never squash or merge
   commit) once CI passes and it has been reviewed, possibly by its author. After a base pull request is merged,
   move stacked branches onto `origin/main` with `git rebase --onto` and force-push them with lease.

## Outdated versions

When a build, CI run or tool reports an outdated version (Gradle, Android Gradle Plugin, Kotlin, GitHub
Actions, libraries, tools), do not just mention it: create a GitHub issue for the upgrade with `gh issue create`,
then implement it on its own branch and pull request, following the workflow above.

## Code

- Organize code by feature: `feature/<name>/` with `<Name>Screen`, `<Name>ViewModel` and `data/`.
- No hard-coded user-facing strings, no `!!`, and a comment explaining every suppressed rule.
- Add or update tests with every change: unit tests in `app/src/test`, instrumented tests in `app/src/androidTest`.
- Never commit secrets, keystores or `local.properties`.
