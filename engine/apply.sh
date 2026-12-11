#!/bin/bash
# Copyright 2026 Etched Browser
# SPDX-License-Identifier: GPL-3.0-only
# Sourced inside chromium/src by aerium-browser-core/build.sh

mkdir -p etched
rm -rf etched/ui etched/api-ext etched/bridge
cp -r "$AERIUM_UI_DIR/ui" etched/ui
cp -r "$AERIUM_UI_DIR/api-ext" etched/api-ext
cp -r "$AERIUM_UI_DIR/engine/bridge" etched/bridge

etched_patches=("$AERIUM_UI_DIR"/engine/patches/*.patch)
if [ -e "${etched_patches[0]}" ]; then
    for patch in "${etched_patches[@]}"; do
        if ! git am -3 --whitespace=nowarn "$patch"; then
            echo "[etched] FATAL: patch $(basename "$patch") did not apply" >&2
            git am --abort || true
            exit 1
        fi
    done
    echo "[etched] patches applied: ${#etched_patches[@]}"
else
    echo "[etched] patches applied: 0"
fi

while IFS= read -r etched_dir; do
    etched_repo=${etched_dir#"$AERIUM_UI_DIR/engine/patches/"}
    etched_count=0
    for patch in "$etched_dir"/*.patch; do
        [ -e "$patch" ] || continue
        if ! git -C "$etched_repo" am -3 --whitespace=nowarn "$patch"; then
            echo "[etched] FATAL: patch $etched_repo/$(basename "$patch") did not apply" >&2
            git -C "$etched_repo" am --abort || true
            exit 1
        fi
        etched_count=$((etched_count + 1))
    done
    echo "[etched] patches applied in $etched_repo: $etched_count"
done < <(find "$AERIUM_UI_DIR/engine/patches" -mindepth 2 -name '*.patch' -printf '%h\n' | sort -u)

unset etched_patches etched_dir etched_repo etched_count
