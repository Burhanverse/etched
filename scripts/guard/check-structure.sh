#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

STRUCTURE_DOC="docs/STRUCTURE.md"
declare -a VIOLATIONS=()

# 1. STR-MOZILLA: org.mozilla.* only in :engine-gecko
for mod in app browser core-ui engine-api harness; do
    [[ -d "$mod/src/main" ]] || continue
    while IFS= read -r hit; do
        VIOLATIONS+=("${hit%%:*}:${hit#*:}" )
    done < <(grep -rnE "import org\.mozilla\." "$mod/src/main" 2>/dev/null | sed -E 's/^([^:]+):([0-9]+):.*/\1:\2 [STR-MOZILLA] org.mozilla.* outside :engine-gecko/' || true)
done

# 2. STR-UI-DEP: UI/browser modules must not depend on :engine-gecko
for mod in core-ui browser; do
    if [[ -f "$mod/build.gradle.kts" ]]; then
        while IFS= read -r hit; do
            VIOLATIONS+=("$mod/build.gradle.kts:${hit%%:*} [STR-UI-DEP] forbidden dependency on :engine-gecko")
        done < <(grep -nE 'project\(":engine-gecko"\)' "$mod/build.gradle.kts" || true)
    fi
    if [[ -d "$mod/src/main" ]]; then
        while IFS= read -r hit; do
            VIOLATIONS+=("${hit%%:*}:${hit#*:}")
        done < <(grep -rnE "import com\.etched\.browser\.enginegecko\." "$mod/src/main" 2>/dev/null | sed -E 's/^([^:]+):([0-9]+):.*/\1:\2 [STR-UI-DEP] forbidden engine-gecko import/' || true)
    fi
done

# 3. STR-TOP-DIR: new top-level dir must be in docs/STRUCTURE.md
mapfile -t ALLOWED_DIRS < <(grep -oE 'ALLOW_TOP_DIR: [A-Za-z0-9_.-]+' "$STRUCTURE_DOC" | awk '{print $2}')
while IFS= read -r d; do
    base="${d#./}"
    case "$base" in
        .git|.gradle|.kotlin|build) continue ;;
    esac
    found=0
    for a in "${ALLOWED_DIRS[@]}"; do
        if [[ "$base" == "$a" ]]; then
            found=1
            break
        fi
    done
    if [[ "$found" -eq 0 ]]; then
        VIOLATIONS+=("$base:1 [STR-TOP-DIR] top-level directory not listed in docs/STRUCTURE.md")
    fi
done < <(find . -maxdepth 1 -mindepth 1 -type d | sort)

# 4. STR-PACKAGE: Kotlin files must match module package convention + path
check_module_pkg() {
    local mod="$1" root_pkg="$2"
    local base_dir="$mod/src/main/kotlin"
    [[ -d "$base_dir" ]] || return 0
    local f rel dir expected pkg
    while IFS= read -r f; do
        rel="${f#"$base_dir"/}"
        dir="$(dirname "$rel")"
        expected="${dir//\//.}"
        pkg="$(awk '/^package /{print $2; exit}' "$f" || true)"
        if [[ -z "$pkg" ]]; then
            VIOLATIONS+=("$f:1 [STR-PACKAGE] missing package declaration")
        elif [[ "$pkg" != "$root_pkg"* || "$pkg" != "$expected" ]]; then
            VIOLATIONS+=("$f:1 [STR-PACKAGE] package '$pkg' != expected '$expected'")
        fi
    done < <(find "$base_dir" -type f -name "*.kt" | sort)
}

check_module_pkg "engine-api" "com.etched.browser.engineapi"
check_module_pkg "engine-gecko" "com.etched.browser.enginegecko"
check_module_pkg "browser" "com.etched.browser.browser"
check_module_pkg "core-ui" "com.etched.browser.coreui"
check_module_pkg "app" "com.etched.browser"

# 5. STR-REGISTRY: SettingsDestination, EtchedOverlay, BuiltInExtensions
SETTINGS_FILE="core-ui/src/main/kotlin/com/etched/browser/coreui/screens/SettingsScreen.kt"
while IFS= read -r dest; do
    [[ "$dest" == "MAIN" ]] && continue
    if ! grep -q "SettingsDestination\.${dest} ->" "$SETTINGS_FILE"; then
        VIOLATIONS+=("$SETTINGS_FILE:1 [STR-REGISTRY] SettingsDestination.$dest not dispatched")
    fi
done < <(awk '/enum class SettingsDestination \{/,/\}/ { if ($1 ~ /^[A-Z0-9_]+,$/) { gsub(/,/, "", $1); print $1 } }' "$SETTINGS_FILE")

SHELL_FILE="core-ui/src/main/kotlin/com/etched/browser/coreui/EtchedBrowserShell.kt"
while IFS= read -r ov; do
    [[ "$ov" == "NONE" ]] && continue
    if ! grep -q "EtchedOverlay\.${ov}" <(grep -v "^ *${ov}," "$SHELL_FILE"); then
        VIOLATIONS+=("$SHELL_FILE:1 [STR-REGISTRY] EtchedOverlay.$ov not handled")
    fi
done < <(awk '/enum class EtchedOverlay \{/,/\}/ { if ($1 ~ /^[A-Z0-9_]+,$/) { gsub(/,/, "", $1); print $1 } }' "$SHELL_FILE")

XT_REG="engine-api/src/main/kotlin/com/etched/browser/engineapi/BuiltInExtensions.kt"
if [[ -d "app/src/main/assets/extensions" ]]; then
    while IFS= read -r extdir; do
        name="$(basename "$extdir")"
        if ! grep -q "extensions/${name}/" "$XT_REG"; then
            VIOLATIONS+=("$XT_REG:1 [STR-REGISTRY] bundled extension '$name' missing from BuiltInExtensions")
        fi
    done < <(find app/src/main/assets/extensions -maxdepth 1 -mindepth 1 -type d | sort)
fi

total="${#VIOLATIONS[@]}"
if [[ "$total" -gt 0 ]]; then
    limit=35
    for ((i = 0; i < total && i < limit; i++)); do
        echo "${VIOLATIONS[$i]}"
    done
    if [[ "$total" -gt "$limit" ]]; then
        echo "... ($((total - limit)) more)"
    fi
    echo "FAIL check-structure: $total violation(s)"
    exit 1
fi

echo "PASS check-structure: 0 violations"
