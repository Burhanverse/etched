#!/bin/bash
# Copyright 2026 Etched Browser
# SPDX-License-Identifier: GPL-3.0-only
# Sourced inside chromium/src on resumed CI stages by aerium-browser-core/build.sh

python3 "$SCRIPT_DIR/refresh.py" copy --label "etched ui" "$AERIUM_UI_DIR/ui" "etched/ui"
python3 "$SCRIPT_DIR/refresh.py" copy --label "etched api-ext" "$AERIUM_UI_DIR/api-ext" "etched/api-ext"
python3 "$SCRIPT_DIR/refresh.py" copy --label "etched bridge" "$AERIUM_UI_DIR/engine/bridge" "etched/bridge"

python3 "$SCRIPT_DIR/refresh.py" refresh --src . --cache out/aerium-pristine \
    --base "$SCRIPT_DIR/patches" "$SCRIPT_DIR/patches" "$AERIUM_UI_DIR/engine/patches"
