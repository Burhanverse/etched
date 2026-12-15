#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

PKG="com.etched.browser"
APK="app/build/outputs/apk/release/app-release.apk"
if [[ "${1:-}" == "--debug" ]]; then
    APK="app/build/outputs/apk/debug/app-debug.apk"
fi

if [[ ! -f "$APK" ]]; then
    echo "$APK:1 [SMOKE-APK] APK not found; build :app first"
    exit 1
fi

ADB_SERIAL="${ADB_SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')}"
if [[ -z "${ADB_SERIAL:-}" ]]; then
    echo "smoke.sh:1 [SMOKE-DEVICE] no adb device connected"
    exit 1
fi

adb -s "$ADB_SERIAL" install -r "$APK" >/dev/null
adb -s "$ADB_SERIAL" logcat -c

# 1. Launch and load test page
adb -s "$ADB_SERIAL" shell am start -W -a android.intent.action.VIEW -d "https://example.org" "$PKG/.MainActivity" >/dev/null
sleep 3

# 2. Open & dismiss menu, then kill & relaunch
adb -s "$ADB_SERIAL" shell input keyevent 82
sleep 0.5
adb -s "$ADB_SERIAL" shell input keyevent 4
sleep 0.5
adb -s "$ADB_SERIAL" shell am force-stop "$PKG"
sleep 0.5
adb -s "$ADB_SERIAL" shell am start -W -n "$PKG/.MainActivity" >/dev/null
sleep 2

TOP_ACT="$(adb -s "$ADB_SERIAL" shell dumpsys window | grep -E "m(CurrentFocus|FocusedApp).*$PKG/" | head -n1 || true)"
if [[ -z "$TOP_ACT" ]]; then
    TOP_ACT="$(adb -s "$ADB_SERIAL" shell dumpsys activity top | grep -E "ACTIVITY $PKG/" | head -n1 || true)"
fi
if [[ -z "$TOP_ACT" ]]; then
    echo "smoke.sh:1 [SMOKE-TOP] $PKG/.MainActivity not active after relaunch"
    exit 1
fi

CRASHES="$(adb -s "$ADB_SERIAL" logcat -d -s AndroidRuntime:E | grep -E "FATAL EXCEPTION|Process: $PKG" || true)"
ANRS="$(adb -s "$ADB_SERIAL" logcat -d -s ActivityManager:E | grep "ANR in $PKG" || true)"
if [[ -n "$CRASHES" || -n "$ANRS" ]]; then
    echo "smoke.sh:1 [SMOKE-CRASH] crash or ANR detected in logcat"
    exit 1
fi

echo "PASS smoke: $PKG launched, survived relaunch, 0 crashes/ANRs on $ADB_SERIAL"
