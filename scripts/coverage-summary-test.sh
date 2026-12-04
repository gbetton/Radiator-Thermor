#!/usr/bin/env bash
# Tests for coverage-summary.py. Run: scripts/coverage-summary-test.sh
set -uo pipefail
summary="$(dirname "$0")/coverage-summary.py"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0

cat > "$work/report.xml" <<'EOF'
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<!DOCTYPE report PUBLIC "-//JACOCO//DTD Report 1.1//EN" "report.dtd">
<report name="debug">
  <package name="com/example/b">
    <counter type="INSTRUCTION" missed="10" covered="30"/>
    <counter type="BRANCH" missed="0" covered="4"/>
    <counter type="LINE" missed="1" covered="3"/>
  </package>
  <package name="com/example/a">
    <counter type="INSTRUCTION" missed="40" covered="0"/>
    <counter type="LINE" missed="6" covered="0"/>
  </package>
  <counter type="INSTRUCTION" missed="50" covered="30"/>
  <counter type="BRANCH" missed="0" covered="4"/>
  <counter type="LINE" missed="7" covered="3"/>
</report>
EOF

sed -e 's/covered="30"/covered="20"/g' -e 's/missed="10"/missed="20"/' "$work/report.xml" > "$work/other.xml"

output=$("$summary" "Unit=$work/other.xml" "All=$work/report.xml")

expect_line() {
  if ! grep -qxF -- "$1" <<< "$output"; then
    echo "FAIL: missing line: $1"
    failures=$((failures + 1))
  fi
}

expect_line '## Test coverage'
# One row of totals per report, in the given order.
expect_line '| Unit | 30.0 % (3/10) | 100.0 % (4/4) | 28.6 % (20/70) |'
expect_line '| All | 30.0 % (3/10) | 100.0 % (4/4) | 37.5 % (30/80) |'
if [[ $(grep -n '^| Unit' <<< "$output" | cut -d: -f1) -gt $(grep -n '^| All' <<< "$output" | cut -d: -f1) ]]; then
  echo "FAIL: reports are not in the given order"
  failures=$((failures + 1))
fi
# The last report is detailed by package, sorted by name; a package without branches shows a dash.
expect_line '<details><summary>By package (All)</summary>'
expect_line '| `com.example.a` | 0.0 % | – | 0.0 % |'
expect_line '| `com.example.b` | 75.0 % | 100.0 % | 75.0 % |'
if [[ $(grep -n 'com.example.a' <<< "$output" | cut -d: -f1) -gt $(grep -n 'com.example.b' <<< "$output" | cut -d: -f1) ]]; then
  echo "FAIL: packages are not sorted by name"
  failures=$((failures + 1))
fi

for args in "" "$work/report.xml" "=$work/report.xml" "All="; do
  # shellcheck disable=SC2086 # An empty string must give no argument at all.
  if "$summary" $args > /dev/null 2>&1; then
    echo "FAIL: expected a usage error for arguments: '$args'"
    failures=$((failures + 1))
  fi
done

if ((failures > 0)); then
  echo "$failures test(s) failed"
  exit 1
fi
echo "All coverage summary tests passed"
