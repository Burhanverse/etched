#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

RUN_DEVICE=0
STAGED_FLAG=""
for arg in "$@"; do
    case "$arg" in
        --device) RUN_DEVICE=1 ;;
        --staged) STAGED_FLAG="--staged" ;;
    esac
done

if [[ -z "${JAVA_HOME:-}" && -d "/home/aqua/.sdkman/candidates/java/21.0.6-tem" ]]; then
    export JAVA_HOME="/home/aqua/.sdkman/candidates/java/21.0.6-tem"
fi

run_check() {
    local name="$1"
    shift
    local out rc=0
    out="$("$@" 2>&1)" || rc=$?
    if [[ "$rc" -eq 0 ]]; then
        printf '| %-18s | PASS |\n' "$name"
        return 0
    else
        printf '| %-18s | FAIL |\n' "$name"
        echo "$out" | tail -n 35
        return 1
    fi
}

FAILS=0
echo "| Check              | Status |"
echo "|--------------------|--------|"
run_check "check-ui" bash scripts/guard/check-ui.sh ${STAGED_FLAG:+"$STAGED_FLAG"} || FAILS=$((FAILS + 1))
run_check "check-structure" bash scripts/guard/check-structure.sh || FAILS=$((FAILS + 1))
run_check "check-docs" bash scripts/guard/check-docs.sh ${STAGED_FLAG:+"$STAGED_FLAG"} || FAILS=$((FAILS + 1))
run_check "unit-tests" nice -n 15 ionice -c 3 ./gradlew \
    :engine-api:test :browser:testDebugUnitTest :core-ui:testDebugUnitTest \
    --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g" -q || FAILS=$((FAILS + 1))

if [[ "$RUN_DEVICE" -eq 1 ]]; then
    run_check "device-smoke" bash scripts/guard/smoke.sh || FAILS=$((FAILS + 1))
fi

if [[ "$FAILS" -gt 0 ]]; then
    echo "FAIL check-all: $FAILS check(s) failed"
    exit 1
fi
echo "PASS check-all"
