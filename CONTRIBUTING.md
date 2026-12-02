# Contributing

Every change goes through a pull request. Nobody works directly on `main`.

A change that affects features (user-visible behavior of the app, a bug fix, or a dependency or toolchain upgrade,
which can break features) starts from a GitHub issue. Other changes (refactoring, tooling, documentation, tests) may
skip the issue: a pull request that explains the
change is enough. Create an issue anyway when the change needs discussion or approval before work starts.

## Workflow

1. For a feature, a bug fix or an upgrade, pick or create an issue that describes the change. Create it from one of
   the [issue templates](.github/ISSUE_TEMPLATE) (Feature, Bug or Upgrade): they add the issue to the "Radiateur"
   project. Blank issues are disabled.
2. Create a branch for it from an up-to-date `main` (see [Branches](#branches)).
3. Make small, focused commits (see [Commits](#commits)).
4. Run the local checks:
   ```sh
   ./gradlew spotlessApply
   ./gradlew spotlessCheck detekt lintDebug testDebugUnitTest assembleDebug
   ```
   Also run `./gradlew connectedDebugAndroidTest` when you change UI or Android-specific code.
5. Push the branch and open a pull request (see [Pull requests](#pull-requests)).
6. Address review comments by rewriting the branch's commits (see [Review feedback](#review-feedback)), keep CI green,
   and merge once reviewed.

## Branches

- **One branch per issue** (or per change, when it has no issue). Create it from the current integration branch, `main`.
- **Never commit directly to `main`.** `main` only changes through merged pull requests.
- **Name:** `<type>/<issue-number>-<short-description>`, or `<type>/<short-description>` when there is no issue,
  in lowercase kebab-case.
  - `type` is one of `feature`, `fix`, `chore`, `docs`, `refactor`, `test`.
  - Examples: `feature/2-cozytouch-login`, `fix/14-crash-on-empty-list`, `refactor/extract-http-client`.
- **Keep it short-lived.** Aim to merge within a few days. Split large issues into several pull requests.
- **Keep it in sync.** Rebase on `main` regularly, and always before asking for review:
  ```sh
  git fetch origin
  git rebase origin/main
  ```
- The remote branch is deleted automatically after it is merged; delete your local copy too.

## Commits

- **Small and focused:** one logical change per commit. If the message needs "and", consider splitting it.
- **Functional:** each commit builds and passes the checks, so any commit can be checked out or reverted on its own.
- **Conventional:** every commit message follows [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/).
  CI checks the summary line of every commit in a pull request; run the same check locally with
  `scripts/check-commit-messages.sh origin/main HEAD`.
- **Linked:** when the change has an issue, every commit message references its number.

Format:

```
<type>[(<scope>)][!]: <description> (#<issue>, only when there is one)

[Optional body explaining what changed and why, wrapped at 72 characters.]

[Optional footers, e.g. BREAKING CHANGE: <what breaks>]
```

- **Type** (required, lowercase):

  | Type | Use for |
  | --- | --- |
  | `feat` | a new feature or a change to one |
  | `fix` | a bug fix |
  | `docs` | documentation only |
  | `style` | formatting, no change in behavior |
  | `refactor` | code change that neither fixes a bug nor adds a feature |
  | `perf` | performance improvement |
  | `test` | adding or fixing tests |
  | `build` | build system, Gradle, dependencies and toolchain upgrades |
  | `ci` | GitHub Actions workflows |
  | `chore` | other maintenance that touches neither the app nor its tests |
  | `revert` | reverting an earlier commit |

- **Scope** (optional, lowercase): the feature or area changed, e.g. `login`, `radiators`, `theme`, `deps`.
- **Description** (required): imperative mood, starts with a lowercase letter, no final period; the whole summary line
  stays under 72 characters, including the issue reference.
- **Breaking change:** add `!` before the colon and/or a `BREAKING CHANGE: <description>` footer, for example when an
  upgrade drops support for an Android version or erases stored data.
- **Footers** follow the [git trailer](https://git-scm.com/docs/git-interpret-trailers) format (`Token: value`), such as
  `Co-Authored-By:` or `Refs: #12`.

Examples:

```
feat(login): add Cozytouch login form to landing page (#2)
feat(login): store credentials encrypted with the Android Keystore (#2)
fix(radiators): hide setpoint while radiator is off (#3)
build(deps): upgrade Kotlin to 2.4 (#9)
refactor(core): rename network helpers for clarity
docs: describe the issue templates
```

Do not commit generated files, build outputs, `local.properties`, keystores or secrets.

## Pull requests

- **Every change goes through a pull request**, targeting `main`.
- **Link the issue, if any:** put `Closes #<issue>` in the description (or `Refs #<issue>` when the PR only covers part
  of it). Without an issue, write `None` and explain the motivation under "What changed".
- **Keep it small and reviewable:** one concern per PR; ideally under about 400 changed lines, excluding generated files.
- **Describe it clearly:** fill in the [pull request template](.github/pull_request_template.md) with what changed, why, and how to test it.
- **Update the user guide:** a change to a feature or to the user interface also updates the
  [user guide](README.md#user-guide) in the same pull request: its text, and its screenshots, regenerated with
  `scripts/update-user-guide-screenshots.sh` on the Pixel 9 API 37 emulator. A new screen or state worth showing is
  added to `UserGuideScreenshots`, with made-up data only.
- **Merge requirements:**
  - all CI checks pass;
  - a review of the whole change. The reviewer can be another contributor or **the author of the pull request**:
    authors may review their own pull request, reading the diff on GitHub as a reviewer would and leaving comments
    to address before merging;
  - the branch is up to date with `main`;
  - all review conversations are resolved.
- **Merge with "Rebase and merge"**: every commit of the branch is replayed on top of `main`, so the history stays
  linear and keeps each small, working step. Do not squash, and do not create merge commits.
- **Stacked pull requests:** a pull request may target another pull request's branch when it depends on it. Rebase
  merging gives the merged commits new hashes, so after the base pull request is merged, move the dependent branch
  onto `main` and push it again:
  ```sh
  git fetch origin
  git rebase --onto origin/main <old-base-branch-tip> <dependent-branch>
  git push --force-with-lease
  ```
  Then check that the pull request targets `main`.

### Review feedback

Review changes are folded into the commits they belong to. **Do not add "fix review" commits**, so that each commit
stays a complete, working step once the branch is merged.

1. Change the code, then attach the change to the commit that introduced it:
   ```sh
   git commit --fixup=<commit-sha>
   git rebase -i --autosquash origin/main
   ```
   To change a commit's message or content in place, mark it `edit` during an interactive rebase instead.
2. Run the local checks on the rewritten branch.
3. Push with `git push --force-with-lease`. Never use a plain `--force`: `--force-with-lease` refuses to overwrite
   commits someone else pushed in the meantime.
4. Reply to each review comment with what changed. Reviewers can use GitHub's "Compare" link on the force-push event
   to see the difference.

### Recommended repository settings

A repository admin should protect `main` in *Settings → Branches* (or with a ruleset):

- Require a pull request before merging, with **0 required approvals**: GitHub does not let authors approve their own
  pull request, and the author may be the reviewer.
- Require the `CI` status checks to pass, and the branch to be up to date.
- Require conversation resolution before merging.
- Block force pushes and deletions.
- In *Settings → General → Pull Requests*: allow rebase merging only (disable merge commits and squash merging),
  and automatically delete head branches after merge.
- Require linear history.
