#!/usr/bin/env bash
# Copyright 2026 Etched Browser
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

if [ "$#" -lt 1 ] || [ "$#" -gt 2 ]; then
    echo "Usage: $0 <run-id> [owner/repo]" >&2
    exit 2
fi

run_id="$1"
repo="${2:-}"
if [ -z "$repo" ] && [ -f "engine/core.pin" ]; then
    repo=$(sed -n 's/^AERIUM_CORE_REPO=//p' engine/core.pin | head -n1 | tr -d '[:space:]')
fi
repo="${repo:-burhancodes/aerium-browser-core}"

json=$(gh run view "$run_id" --repo "$repo" --json status,conclusion,createdAt,updatedAt,jobs)

python3 - "$run_id" "$repo" "$json" <<'PY'
import json, sys
from datetime import datetime

run_id, repo, raw = sys.argv[1], sys.argv[2], sys.argv[3]
data = json.loads(raw)

def parse_ts(val):
    if not val:
        return None
    return datetime.fromisoformat(val.replace("Z", "+00:00"))

def fmt_ts(val):
    dt = parse_ts(val)
    return dt.strftime("%m-%d %H:%M") if dt else "-"

jobs = data.get("jobs") or []
starts = [parse_ts(j.get("startedAt")) for j in jobs if j.get("startedAt")]
ends = [parse_ts(j.get("completedAt")) for j in jobs if j.get("completedAt")]
t0 = min(starts) if starts else parse_ts(data.get("createdAt"))
t1 = max(ends) if ends else parse_ts(data.get("updatedAt"))
wall_min = f"{(t1 - t0).total_seconds() / 60:.1f}" if (t0 and t1) else "-"

resume_ran = "no"
for j in jobs:
    for s in (j.get("steps") or []):
        name = (s.get("name") or "").lower()
        if any(k in name for k in ("restore", "resume", "artifact")):
            resume_ran = "yes"
            break
    if resume_ran == "yes":
        break

status = data.get("status") or "-"
conclusion = data.get("conclusion") or "-"
print(f"Run {run_id} ({repo}) | {status}/{conclusion} | wall={wall_min}m | resume_step={resume_ran}")
print(f"{'JOB':<24} {'STATE':<18} {'STARTED':<12} {'COMPLETED':<12} {'MIN':>6}")

max_rows = 35
for j in jobs[:max_rows]:
    name = (j.get("name") or "-")[:24]
    st = j.get("status") or "-"
    co = j.get("conclusion") or "-"
    state = f"{st}/{co}"[:18]
    sa = fmt_ts(j.get("startedAt"))
    ca = fmt_ts(j.get("completedAt"))
    dt0 = parse_ts(j.get("startedAt"))
    dt1 = parse_ts(j.get("completedAt"))
    mins = f"{(dt1 - dt0).total_seconds() / 60:.1f}" if (dt0 and dt1) else "-"
    print(f"{name:<24} {state:<18} {sa:<12} {ca:<12} {mins:>6}")

if len(jobs) > max_rows:
    print(f"... ({len(jobs) - max_rows} more jobs omitted)")
PY
