#!/usr/bin/env bash
# Tests for check-commit-messages.sh. Run: scripts/check-commit-messages-test.sh
set -uo pipefail
check="$(dirname "$0")/check-commit-messages.sh"
failures=0

expect() {
  local expected=$1 summary=$2
  if "$check" --message "$summary" > /dev/null; then actual=valid; else actual=invalid; fi
  if [[ $actual != "$expected" ]]; then
    echo "FAIL: expected $expected, got $actual: $summary"
    failures=$((failures + 1))
  fi
}

expect valid 'feat(login): add Cozytouch login form to landing page (#2)'
expect valid 'fix(radiators): hide setpoint while radiator is off (#3)'
expect valid 'build(deps): upgrade Kotlin to 2.4 (#9)'
expect valid 'docs: describe the issue templates'
expect valid 'feat(api)!: drop support for Android 7'
expect valid 'refactor(core-network): rename helpers'
expect valid 'ci: check commit messages'

expect invalid 'Add Cozytouch login form to landing page (#2)'
expect invalid 'feature(login): add form'
expect invalid 'Feat(login): add form'
expect invalid 'feat(Login): add form'
expect invalid 'feat(login) add form'
expect invalid 'feat(login):add form'
expect invalid 'feat(login): Add form'
expect invalid 'feat: add form.'
expect invalid 'feat: add form. (#2)'
expect invalid 'fixup! feat: add form'
expect invalid 'feat: add a description that is far too long to fit on a single summary line (#2)'
expect invalid ''

if ((failures)); then
  echo "$failures test(s) failed"
  exit 1
fi
echo "All commit message tests passed"
