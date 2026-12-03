#!/usr/bin/env bash
# Regenerates the screenshots of the user guide (docs/user-guide/*.png) on a running emulator or device.
#
# Usage: scripts/update-user-guide-screenshots.sh
# With several devices connected, choose one with ANDROID_SERIAL, for example ANDROID_SERIAL=emulator-5554.
#
# The screens are drawn with made-up radiators (see UserGuideScreenshots), so no account is needed.
# Use the same emulator each time (Pixel 9, API 37) so the images keep the same size and colors.
set -euo pipefail

cd "$(dirname "$0")/.."
# The SDK's adb, else the one on the PATH, else the default SDK location on macOS.
if [[ -n ${ANDROID_HOME:-} ]]; then
  adb=$ANDROID_HOME/platform-tools/adb
else
  adb=$(command -v adb || echo "$HOME/Library/Android/sdk/platform-tools/adb")
fi
remote_dir=/sdcard/Android/data/com.gbetton.radiator/files/user-guide
local_dir=docs/user-guide

./gradlew -q installDebug installDebugAndroidTest
"$adb" shell rm -rf "$remote_dir"

# Run through am instrument rather than connectedDebugAndroidTest, which uninstalls the app, and its
# files with it, before they can be copied.
result=$("$adb" shell am instrument -w -e userGuide true -e class com.gbetton.radiator.UserGuideScreenshots \
  com.gbetton.radiator.test/androidx.test.runner.AndroidJUnitRunner)
echo "$result" | tail -3
if [[ $result != *"OK ("* ]]; then
  echo "The screenshot test failed" >&2
  exit 1
fi

# Copied to a temporary folder first, so the current screenshots stay if nothing comes back.
pulled=$(mktemp -d)
trap 'rm -rf "$pulled"' EXIT
"$adb" pull "$remote_dir/." "$pulled" > /dev/null
if ! compgen -G "$pulled/*.png" > /dev/null; then
  echo "No screenshot was produced" >&2
  exit 1
fi
rm -rf "$local_dir"
mkdir -p "$local_dir"
cp "$pulled"/*.png "$local_dir"
ls "$local_dir"
