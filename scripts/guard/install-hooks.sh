#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

HOOK_DIR="$(git rev-parse --git-path hooks)"
mkdir -p "$HOOK_DIR"

cat > "$HOOK_DIR/pre-commit" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
if [[ "${ETCHED_SKIP_GUARD_HOOKS:-0}" == "1" ]]; then
    echo "WARN: skipping pre-commit guard hooks (ETCHED_SKIP_GUARD_HOOKS=1)"
    exit 0
fi
bash scripts/guard/check-ui.sh --staged
bash scripts/guard/check-structure.sh
bash scripts/guard/check-docs.sh --staged
EOF

cat > "$HOOK_DIR/pre-push" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
if [[ "${ETCHED_SKIP_GUARD_HOOKS:-0}" == "1" ]]; then
    echo "WARN: skipping pre-push guard hooks (ETCHED_SKIP_GUARD_HOOKS=1)"
    exit 0
fi
bash scripts/guard/check-all.sh
EOF

chmod +x "$HOOK_DIR/pre-commit" "$HOOK_DIR/pre-push"
echo "Installed opt-in git hooks in $HOOK_DIR (bypass: ETCHED_SKIP_GUARD_HOOKS=1)"
