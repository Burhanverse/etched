#!/usr/bin/env bash
# Copyright 2026 Etched Browser
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

if [ "$#" -lt 1 ] || [ "$#" -gt 2 ]; then
    echo "Usage: $0 <path-to-apk> [mapping-file]" >&2
    exit 2
fi

apk="$1"
mapping="${2:-}"
if [ -z "$mapping" ] && [ -f "${apk}.mapping" ]; then
    mapping="${apk}.mapping"
fi

if [ ! -f "$apk" ]; then
    echo "FAIL: APK not found: $apk" >&2
    exit 1
fi

sdk_root="${ANDROID_HOME:-$HOME/Android/Sdk}"
bt_dir=$(ls -d "$sdk_root"/build-tools/* 2>/dev/null | sort -V | tail -n1 || true)
if [ -z "$bt_dir" ]; then
    echo "FAIL: Android SDK build-tools not found under $sdk_root" >&2
    exit 1
fi

apksigner="$bt_dir/apksigner"
aapt2="$bt_dir/aapt2"
dexdump="$bt_dir/dexdump"

failures=0
record_fail() {
    failures=$((failures + 1))
}

# 1. Signature verification + SHA-256
sig_out=""
if sig_out=$("$apksigner" verify --print-certs "$apk" 2>&1); then
    sha256=$(printf '%s\n' "$sig_out" | sed -n 's/.*SHA-256 digest: \([0-9a-fA-F]*\).*/\1/p' | head -n1)
    echo "PASS [1/6] apksigner verify (SHA-256: ${sha256:-unknown})"
else
    echo "FAIL [1/6] apksigner verify failed"
    record_fail
fi

# 2. Badging: package, label, no Aerium in label
badging=$("$aapt2" dump badging "$apk" 2>/dev/null || true)
pkg=$(printf '%s\n' "$badging" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -n1)
label=$(printf '%s\n' "$badging" | sed -n "s/^application-label:'\([^']*\)'.*/\1/p" | head -n1)
aerium_label=$(printf '%s\n' "$badging" | grep -i "^application-label.*aerium" || true)

if [ "$pkg" = "com.etched.browser" ] && [ "$label" = "Etched" ] && [ -z "$aerium_label" ]; then
    echo "PASS [2/6] badging: package=$pkg label=$label"
else
    echo "FAIL [2/6] badging: package=${pkg:-none} label=${label:-none} (expected com.etched.browser / Etched, no Aerium)"
    record_fail
fi

# Extract DEX & META-INF once for checks 3, 4, 5
tmpdir=$(mktemp -d)
trap 'rm -rf "$tmpdir"' EXIT
unzip -q -o "$apk" 'classes*.dex' 'META-INF/services/*' -d "$tmpdir" 2>/dev/null || true

dex_classes_file="$tmpdir/dex_classes.txt"
: > "$dex_classes_file"
for dex in "$tmpdir"/classes*.dex; do
    [ -f "$dex" ] || continue
    "$dexdump" -f "$dex" 2>/dev/null | grep "Class descriptor" >> "$dex_classes_file" || true
done

# 3. DEX contains EtchedUiProvider
if grep -q "Lcom/etched/browser/ui/EtchedUiProvider;" "$dex_classes_file"; then
    echo "PASS [3/6] dex contains com.etched.browser.ui.EtchedUiProvider"
else
    echo "FAIL [3/6] dex missing com.etched.browser.ui.EtchedUiProvider"
    record_fail
fi

# 4. ServiceLoader / @ServiceImpl registration + optional R8 mapping
svc_file="$tmpdir/META-INF/services/com.aeriumbrowser.android.api.UiProvider"
has_svc_file=0
has_service_impl=0
if [ -f "$svc_file" ] && grep -qE "EtchedUiProvider|EtchedUiService" "$svc_file"; then
    has_svc_file=1
fi
if grep -q "Lcom/etched/browser/bridge/EtchedUiService;" "$dex_classes_file"; then
    has_service_impl=1
fi

map_ok=1
map_note="no mapping file"
if [ -n "$mapping" ] && [ -f "$mapping" ]; then
    if grep -qE "^com\.etched\.browser\.(ui\.EtchedUiProvider|bridge\.EtchedUiService) ->" "$mapping"; then
        map_note="R8 mapping kept"
    else
        map_ok=0
        map_note="R8 mapping missing EtchedUiProvider/EtchedUiService"
    fi
fi

if { [ "$has_svc_file" = 1 ] || [ "$has_service_impl" = 1 ]; } && [ "$map_ok" = 1 ]; then
    echo "PASS [4/6] UiProvider registration present (service_file=$has_svc_file service_impl=$has_service_impl, $map_note)"
else
    echo "FAIL [4/6] UiProvider registration missing (service_file=$has_svc_file service_impl=$has_service_impl, $map_note)"
    record_fail
fi

# 5. No references to AeriumUiProvider
aerium_ref=0
if grep -q "Lcom/aeriumbrowser/android/ui/AeriumUiProvider;" "$dex_classes_file"; then
    aerium_ref=1
fi
if grep -qr "com\.aeriumbrowser\.android\.ui\.AeriumUiProvider" "$tmpdir/META-INF/services" 2>/dev/null; then
    aerium_ref=1
fi
if [ -n "$mapping" ] && [ -f "$mapping" ] && grep -q "com\.aeriumbrowser\.android\.ui\.AeriumUiProvider" "$mapping"; then
    aerium_ref=1
fi

if [ "$aerium_ref" = 0 ]; then
    echo "PASS [5/6] no references to com.aeriumbrowser.android.ui.AeriumUiProvider"
else
    echo "FAIL [5/6] found forbidden reference to com.aeriumbrowser.android.ui.AeriumUiProvider"
    record_fail
fi

# 6. Metadata summary (size, ABIs, minSdk/targetSdk)
size_bytes=$(wc -c < "$apk" | tr -d '[:space:]')
size_mb=$(awk -v b="$size_bytes" 'BEGIN { printf "%.2f MB", b / (1024 * 1024) }')
abis=$(unzip -Z1 "$apk" 2>/dev/null | sed -n 's|^lib/\([^/]*\)/.*|\1|p' | sort -u | paste -sd, - || true)
min_sdk=$(printf '%s\n' "$badging" | sed -n "s/.*sdkVersion:'\([^']*\)'.*/\1/p" | head -n1)
target_sdk=$(printf '%s\n' "$badging" | sed -n "s/.*targetSdkVersion:'\([^']*\)'.*/\1/p" | head -n1)

echo "PASS [6/6] size=$size_mb ($size_bytes B) abis=${abis:-none} minSdk=${min_sdk:-?} targetSdk=${target_sdk:-?}"

if [ "$failures" -gt 0 ]; then
    exit 1
fi
