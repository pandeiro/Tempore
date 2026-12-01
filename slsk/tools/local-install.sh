#!/usr/bin/env bash
# Builds the tempus release flavor and installs it over whatever is on the device.
#
# Why this exists: local builds default to -PtemporeRc=1 (versionCode baseCode*10000+1),
# which sits below every automated release, so `adb install -r` over a phone running a
# CI build fails with INSTALL_FAILED_VERSION_DOWNGRADE. This resolves the newest published
# `-tempore.N` from GitHub, builds with N+1 (still in the same baseCode block) and installs.
#
# Usage: slsk/tools/local-install.sh [--degoogled]
# Env:   ANDROID_HOME (defaults to ~/.android/sdk)
set -euo pipefail
cd "$(dirname "$0")/../.."

flavor=tempus
case "${1:-}" in
  --degoogled) flavor=degoogled ;;
  "") ;;
  *) echo "usage: $0 [--degoogled]" >&2; exit 2 ;;
esac

: "${ANDROID_HOME:=$HOME/.android/sdk}"
export ANDROID_HOME
adb="$ANDROID_HOME/platform-tools/adb"
[ -x "$adb" ] || { echo "adb not found under $ANDROID_HOME" >&2; exit 1; }
[ -f slsk/keystore/local.properties ] || { echo "missing slsk/keystore/local.properties" >&2; exit 1; }

repo=$(gh repo view --json nameWithOwner -q .nameWithOwner)
latest_rc=0
for tag in $(gh release list -R "$repo" -L 100 --json tagName -q '.[].tagName'); do
  rc="${tag##*-tempore.}"
  [[ "$rc" =~ ^[0-9]+$ ]] || continue
  [ "$rc" -gt "$latest_rc" ] && latest_rc="$rc"
done
rc=$((latest_rc + 1))
[ "$rc" -lt 10000 ] || { echo "rc=$rc would overflow baseCode*10000+N" >&2; exit 1; }

echo "newest published rc=$latest_rc -> building with -PtemporeRc=$rc"
./gradlew ":app:assemble${flavor^}Release" "-PtemporeRc=$rc"

apk="app/build/outputs/apk/$flavor/release/app-$flavor-release.apk"
"$adb" install -r "$apk"
"$adb" shell am start -n com.github.pandeiro.tempore/com.eddyizm.tempus.ui.activity.MainActivity >/dev/null 2>&1 || true
"$adb" shell dumpsys package com.github.pandeiro.tempore | grep -m2 -E "versionName|versionCode"
