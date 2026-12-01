#!/usr/bin/env bash
# Checks that commit summaries follow Conventional Commits 1.0.0, as described in CONTRIBUTING.md.
#
# Usage:
#   scripts/check-commit-messages.sh <base> <head>   checks the commits in base..head (merge commits excluded)
#   scripts/check-commit-messages.sh --message <msg> checks a single summary line
set -euo pipefail
export LC_ALL=C.UTF-8

readonly MAX_LENGTH=72
readonly TYPES='feat|fix|docs|style|refactor|perf|test|build|ci|chore|revert'
# <type>[(<scope>)][!]: <description starting with a lowercase letter or digit>
readonly PATTERN="^($TYPES)(\([a-z0-9][a-z0-9-]*\))?!?: [a-z0-9]"

# Prints the problem with a summary line, or nothing when it is valid.
problem() {
  local summary=$1
  if [[ ! $summary =~ $PATTERN ]]; then
    echo "expected '<type>[(<scope>)][!]: <description>', with type one of ${TYPES//|/, }," \
      "a lowercase scope and a description starting with a lowercase letter"
  elif ((${#summary} > MAX_LENGTH)); then
    echo "summary is ${#summary} characters long, the maximum is $MAX_LENGTH"
  elif [[ $summary =~ \.(\ \(#[0-9]+\))?$ ]]; then
    echo "the description must not end with a period"
  fi
}

if [[ ${1:-} == --message ]]; then
  result=$(problem "${2:-}")
  if [[ -n $result ]]; then
    echo "$result"
    exit 1
  fi
  exit 0
fi

if (($# != 2)); then
  echo "usage: $0 <base> <head> | --message <summary>" >&2
  exit 2
fi

failed=0
while IFS= read -r line; do
  sha=${line%% *}
  summary=${line#* }
  result=$(problem "$summary")
  if [[ -n $result ]]; then
    echo "::error::Commit ${sha:0:7} \"$summary\": $result"
    failed=1
  fi
done < <(git log --no-merges --format='%H %s' "$1..$2")

if ((failed)); then
  echo "See the Commits section of CONTRIBUTING.md and https://www.conventionalcommits.org/en/v1.0.0/" >&2
fi
exit "$failed"
