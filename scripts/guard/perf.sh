#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

PKG="com.etched.browser"
PERF_LOG="docs/perf-log.md"
APPEND=0
MANUAL=0

for arg in "$@"; do
    case "$arg" in
        --append) APPEND=1 ;;
        --manual) MANUAL=1 ;;
    esac
done

ADB_SERIAL="${ADB_SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')}"
if [[ -z "${ADB_SERIAL:-}" ]]; then
    echo "perf.sh:1 [PERF-DEVICE] no adb device connected"
    exit 1
fi

adb -s "$ADB_SERIAL" shell dumpsys gfxinfo "$PKG" reset >/dev/null
adb -s "$ADB_SERIAL" shell am start -W -n "$PKG/.MainActivity" >/dev/null

if [[ "$MANUAL" -eq 1 ]]; then
    echo "Scroll and open/close menu for ~15s, then press Enter..."
    read -r
else
    for _ in 1 2 3; do
        adb -s "$ADB_SERIAL" shell input swipe 600 1800 600 700 250
        sleep 0.5
        adb -s "$ADB_SERIAL" shell input swipe 600 700 600 1800 250
        sleep 0.5
    done
fi

GFX="$(adb -s "$ADB_SERIAL" shell dumpsys gfxinfo "$PKG")"
JANK_PCT="$(echo "$GFX" | grep -m1 "Janky frames:" | sed -nE 's/.*\(([0-9.]+)%\).*/\1/p')"
P90="$(echo "$GFX" | grep -m1 "90th percentile:" | grep -oE '[0-9]+' | tail -n1)"
P99="$(echo "$GFX" | grep -m1 "99th percentile:" | grep -oE '[0-9]+' | tail -n1)"

if [[ -z "${JANK_PCT:-}" ]]; then
    echo "perf.sh:1 [PERF-PARSE] failed to parse Janky frames from gfxinfo"
    exit 1
fi

LAST_JANK="$(awk -F'|' '/^\| [0-9]{4}-/ { gsub(/ /, "", $5); val=$5 } END { print val }' "$PERF_LOG")"
echo "Device $ADB_SERIAL: jank=${JANK_PCT}% p90=${P90:-0}ms p99=${P99:-0}ms (baseline=${LAST_JANK:-none}%)"

if [[ -n "${LAST_JANK:-}" ]]; then
    REGRESSED="$(awk -v cur="$JANK_PCT" -v base="$LAST_JANK" 'BEGIN { print (cur > base * 1.5) ? 1 : 0 }')"
    if [[ "$REGRESSED" -eq 1 ]]; then
        echo "$PERF_LOG:1 [PERF-REGRESS] jank ${JANK_PCT}% > 1.5x baseline ${LAST_JANK}%"
        exit 1
    fi
fi

if [[ "$APPEND" -eq 1 ]]; then
    printf '| %s | local | %s | %s | %s | %s | Automated perf.sh run |\n' \
        "$(date +%Y-%m-%d)" "$ADB_SERIAL" "$JANK_PCT" "${P90:-0}" "${P99:-0}" >> "$PERF_LOG"
fi

echo "PASS perf: jank=${JANK_PCT}% within 1.5x threshold"
