## Issue

<!-- `Closes #<n>` for a feature, bug fix or upgrade; `None` for a change without an issue (refactoring, tooling, docs, tests...). -->

Closes #

## What changed

<!-- Summary of the change and why it is needed. -->

## How to test

<!-- Steps a reviewer can follow to verify the change, including the expected result. -->

1.

## Checklist

- [ ] The branch is named `<type>/<issue>-<description>` (or `<type>/<description>` without an issue) and is up to
      date with `main`
- [ ] Each commit is small, builds on its own, follows Conventional Commits and references the issue number when
      there is one
- [ ] `./gradlew spotlessCheck detekt lintDebug testDebugUnitTest assembleDebug` passes locally
- [ ] Tests are added or updated for the change
- [ ] Documentation is updated if needed
- [ ] For a feature or user interface change: the user guide in README.md and its screenshots
      (`scripts/update-user-guide-screenshots.sh`) are updated
