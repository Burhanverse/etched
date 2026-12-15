#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

ALLOWLIST="scripts/guard/allowlist.txt"
STAGED_ONLY=0
if [[ "${1:-}" == "--staged" ]]; then
    STAGED_ONLY=1
fi

declare -a ALLOW_RULES=()
declare -a ALLOW_FILES=()
declare -a ALLOW_MATCHES=()
declare -a VIOLATIONS=()

validate_and_load_allowlist() {
    [[ -f "$ALLOWLIST" ]] || return 0
    local line_no=0 line rule file match rid reason
    while IFS= read -r line || [[ -n "$line" ]]; do
        line_no=$((line_no + 1))
        [[ -z "${line// }" || "${line:0:1}" == "#" ]] && continue
        IFS='|' read -r rule file match rid reason <<< "$line"
        if [[ -z "${rule:-}" || -z "${file:-}" || -z "${match:-}" || -z "${rid:-}" || -z "${reason:-}" ]]; then
            echo "$ALLOWLIST:$line_no [ALLOWLIST] expected 5 pipe-separated fields: RULE|FILE|MATCH|RM-ID|REASON"
            exit 1
        fi
        if [[ ! "$rid" =~ ^(RM-[0-9]+|PERM-[A-Z0-9_-]+)$ ]]; then
            echo "$ALLOWLIST:$line_no [ALLOWLIST] invalid roadmap/perm id '$rid'"
            exit 1
        fi
        ALLOW_RULES+=("$rule")
        ALLOW_FILES+=("$file")
        ALLOW_MATCHES+=("$match")
    done < "$ALLOWLIST"
}

is_allowlisted() {
    local rule="$1" file="$2" text="$3" i
    for ((i = 0; i < ${#ALLOW_RULES[@]}; i++)); do
        if [[ "${ALLOW_RULES[$i]}" == "$rule" && "$file" == *"${ALLOW_FILES[$i]}"* && "$text" == *"${ALLOW_MATCHES[$i]}"* ]]; then
            return 0
        fi
    done
    return 1
}

collect_files() {
    local dir="$1" ext_regex="$2"
    if [[ "$STAGED_ONLY" -eq 1 ]]; then
        git diff --cached --name-only --diff-filter=ACM | grep -E "^${dir}/.*(${ext_regex})$" || true
    elif [[ -d "$dir" ]]; then
        find "$dir" -type f | grep -E "(${ext_regex})$" | sort || true
    fi
}

scan_regex() {
    local rule="$1" pattern="$2" files_str="$3" exclude_regex="${4:-}"
    local f hit lineno text
    while IFS= read -r f; do
        [[ -z "$f" || ! -f "$f" ]] && continue
        if [[ -n "$exclude_regex" && "$f" =~ $exclude_regex ]]; then
            continue
        fi
        while IFS= read -r hit; do
            lineno="${hit%%:*}"
            text="${hit#*:}"
            if ! is_allowlisted "$rule" "$f" "$text"; then
                VIOLATIONS+=("$f:$lineno [$rule] ${text#"${text%%[![:space:]]*}"}")
            fi
        done < <(grep -nE "$pattern" "$f" || true)
    done <<< "$files_str"
}

scan_hot_alloc() {
    local files_str="$1" f hit lineno text
    while IFS= read -r f; do
        [[ -z "$f" || ! -f "$f" ]] && continue
        while IFS= read -r hit; do
            [[ -z "$hit" ]] && continue
            lineno="${hit%%:*}"
            text="${hit#*:}"
            if ! is_allowlisted "UI-HOT-ALLOC" "$f" "$text"; then
                VIOLATIONS+=("$f:$lineno [UI-HOT-ALLOC] ${text#"${text%%[![:space:]]*}"}")
            fi
        done < <(awk '
            /override fun (onDraw|onScrollChanged)\(/ { in_hot=1; depth=0 }
            in_hot {
                opens = gsub(/\{/, "{")
                closes = gsub(/\}/, "}")
                depth += opens - closes
                if ($0 ~ /(Paint|Path|PathMeasure|ArrayList|HashMap|StringBuilder|JSONObject)\(|Bitmap\.create/) {
                    print NR ":" $0
                }
                if (depth <= 0 && opens + closes > 0) { in_hot=0 }
            }
        ' "$f" || true)
    done <<< "$files_str"
}

validate_and_load_allowlist

UI_KT="$(collect_files "core-ui/src/main/kotlin" "\.kt")"
UI_MAIN="$(collect_files "core-ui/src/main" "\.(kt|xml)")"
RES_DRAW="$(collect_files "app/src/main/res/drawable" "\.xml")"
RES_VALUES="$(collect_files "(app|core-ui)/src/main/res/values[^/]*" "\.xml")"
APP_KT="$(collect_files "app/src/main/kotlin" "\.kt")"
GECKO_KT="$(collect_files "engine-gecko/src/main/kotlin" "\.kt")"
ALL_SRC="$(collect_files "(app|browser|core-ui|engine-api|engine-gecko)/src/main" "\.(kt|java)")"

scan_regex "UI-COLOR" "0x[0-9a-fA-F]{8}|Color\.parseColor|Color\.rgb|Color\.White|Color\.Black|R\.color\." "$UI_KT" "EtchedTheme\.kt$"
scan_regex "UI-OUTLINE" "Modifier\.border|BorderStroke|OutlinedTextField|OutlinedButton|setStroke|<stroke|borderWidth" "$UI_MAIN"
scan_regex "UI-OUTLINE" "setStroke|<stroke" "$RES_DRAW"
scan_regex "UI-DIVIDER" "HorizontalDivider|VerticalDivider|Divider\(" "$UI_KT"
scan_regex "UI-ICON" "R\.drawable\.|Icons\.(Default|Filled|Outlined|Rounded|Sharp|TwoTone)" "$UI_KT" "SolarIcons\.kt$"
scan_regex "UI-LAYOUT-ANIM" "animateContentSize|animateLayoutChanges|layoutParams\." "$UI_KT"
scan_regex "UI-LAYOUT-ANIM" "animateContentSize|animateLayoutChanges|layoutParams\." "$APP_KT"
scan_hot_alloc "$UI_KT"
scan_hot_alloc "$APP_KT"
scan_hot_alloc "$GECKO_KT"
scan_regex "UI-TEXTURE-VIEW" "BACKEND_TEXTURE_VIEW" "$ALL_SRC"
OVERLAY_PATTERN='\b(AlertDialog|MaterialAlertDialogBuilder|DialogFragment|BottomSheetDialog|BottomSheetDialogFragment|PopupMenu|PopupWindow|ListPopupWindow|DropdownMenu|DropdownMenuItem|Spinner|Toast|DatePickerDialog|TimePickerDialog|ProgressDialog|ModalBottomSheet|registerForContextMenu)\b|Snackbar\.make|\btooltipText\b|\bTooltipCompat\b'
scan_regex "UI-OVERLAY" "$OVERLAY_PATTERN" "$UI_KT" "overlays/"
scan_regex "UI-OVERLAY" "$OVERLAY_PATTERN" "$APP_KT"
scan_regex "UI-OVERLAY-STYLE" "alertDialogTheme|dialogTheme|popupMenuStyle|listPopupWindowStyle|spinnerStyle|snackbarStyle" "$RES_VALUES"

total="${#VIOLATIONS[@]}"
if [[ "$total" -gt 0 ]]; then
    limit=35
    for ((i = 0; i < total && i < limit; i++)); do
        echo "${VIOLATIONS[$i]}"
    done
    if [[ "$total" -gt "$limit" ]]; then
        echo "... ($((total - limit)) more)"
    fi
    echo "FAIL check-ui: $total violation(s)"
    exit 1
fi

echo "PASS check-ui: 0 violations"
