#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

STAGED_ONLY=0
if [[ "${1:-}" == "--staged" ]]; then
    STAGED_ONLY=1
fi

declare -a VIOLATIONS=()

# 1. DOC-SYNC: staged production code changes require FEATURES.md and ROADMAP.md
if [[ "$STAGED_ONLY" -eq 1 ]]; then
    staged_files="$(git diff --cached --name-only)"
    if echo "$staged_files" | grep -qE '^(app|core-ui|browser|engine-api|engine-gecko)/src/main/'; then
        if ! echo "$staged_files" | grep -qx 'docs/FEATURES.md'; then
            VIOLATIONS+=("docs/FEATURES.md:1 [DOC-SYNC] code staged under */src/main/ without docs/FEATURES.md")
        fi
        if ! echo "$staged_files" | grep -qx 'docs/ROADMAP.md'; then
            VIOLATIONS+=("docs/ROADMAP.md:1 [DOC-SYNC] code staged under */src/main/ without docs/ROADMAP.md")
        fi
    fi

    # 4. DOC-MANUAL-TEST: new RM-XX in staged ROADMAP.md requires docs/manual-test.md
    if echo "$staged_files" | grep -qx 'docs/ROADMAP.md'; then
        new_rm_ids="$(git diff --cached -U0 -- docs/ROADMAP.md | grep -E '^\+[^+]' | grep -oE 'RM-[0-9]+' | sort -u || true)"
        if [[ -n "$new_rm_ids" ]] && ! echo "$staged_files" | grep -qx 'docs/manual-test.md'; then
            VIOLATIONS+=("docs/manual-test.md:1 [DOC-MANUAL-TEST] new ROADMAP id(s) staged without docs/manual-test.md")
        fi
    fi
fi

# 2. DOC-PLACEHOLDER: every PLACEHOLDER(...) must have a valid RM-XX present in ROADMAP.md
while IFS= read -r hit; do
    [[ -z "$hit" ]] && continue
    file="${hit%%:*}"
    rest="${hit#*:}"
    lineno="${rest%%:*}"
    text="${rest#*:}"
    if [[ "$text" =~ PLACEHOLDER\((RM-[0-9]+)\) ]]; then
        rm_id="${BASH_REMATCH[1]}"
        if ! grep -q "$rm_id" docs/ROADMAP.md; then
            VIOLATIONS+=("$file:$lineno [DOC-PLACEHOLDER] $rm_id not found in docs/ROADMAP.md")
        fi
    else
        VIOLATIONS+=("$file:$lineno [DOC-PLACEHOLDER] PLACEHOLDER marker missing RM-XX id")
    fi
done < <(grep -rn "PLACEHOLDER(" app/src/main browser/src/main core-ui/src/main engine-api/src/main engine-gecko/src/main 2>/dev/null || true)

# 3. DOC-EVIDENCE: every [x] item in docs/FEATURES.md must cite an existing file
lineno=0
while IFS= read -r line || [[ -n "$line" ]]; do
    lineno=$((lineno + 1))
    [[ "$line" =~ ^-\ \[x\]\  ]] || continue
    tokens="$(echo "$line" | grep -oE '[A-Za-z0-9_./-]+\.(kt|xml|yml|js|sh)' || true)"
    if [[ -z "$tokens" ]]; then
        VIOLATIONS+=("docs/FEATURES.md:$lineno [DOC-EVIDENCE] checked feature missing source file evidence")
        continue
    fi
    found_any=0
    while IFS= read -r tok; do
        [[ -z "$tok" ]] && continue
        if [[ -f "$tok" ]] || find app browser core-ui engine-api engine-gecko scripts .github -type f -name "$(basename "$tok")" 2>/dev/null | grep -q .; then
            found_any=1
            break
        fi
    done <<< "$tokens"
    if [[ "$found_any" -eq 0 ]]; then
        VIOLATIONS+=("docs/FEATURES.md:$lineno [DOC-EVIDENCE] cited file(s) not found in repo")
    fi
done < docs/FEATURES.md

total="${#VIOLATIONS[@]}"
if [[ "$total" -gt 0 ]]; then
    limit=35
    for ((i = 0; i < total && i < limit; i++)); do
        echo "${VIOLATIONS[$i]}"
    done
    if [[ "$total" -gt "$limit" ]]; then
        echo "... ($((total - limit)) more)"
    fi
    echo "FAIL check-docs: $total violation(s)"
    exit 1
fi

echo "PASS check-docs: 0 violations"
