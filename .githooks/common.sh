#!/bin/sh
# Shared POSIX sh validation helpers for Etched git hooks.

MAX_BLOB_BYTES=5242880

is_internal_or_denied() {
    p="$1"
    pl=$(printf '%s' "$p" | tr '[:upper:]' '[:lower:]')
    base="${p##*/}"

    case "$p" in
        docs/*|scripts/*|.agent/*|.internal/*|harness/*|screenshots/*|concepts/*) return 0 ;;
        */qa/*|qa/*|*/spike/*|spike/*|*/harness/*) return 0 ;;
        test-results/*|reports/*|build/*|*/build/*|.gradle/*|.kotlin/*|tmp/*|scratch/*|out/*|captures/*|release/*) return 0 ;;
        AGENTS.md|CLAUDE.md|GEMINI.md|ROADMAP.md|PARITY.md|UPDATING.md) return 0 ;;
        local.properties|google-services.json|.env|.env.*) return 0 ;;
        */local.properties|*/google-services.json|*/.env|*/.env.*) return 0 ;;
    esac

    case "$base" in
        CHANGELOG-internal*|manual-test*|api-notes*|STRUCTURE*|glass-audit*|*-audit.md|*-bugs.md) return 0 ;;
        *.log|*.logcat|*.trace|*.perfetto|*.hprof|*.pcap|*.har|*.bak|*.orig|*.tmp|*.swp|*.jks|*.keystore) return 0 ;;
    esac

    case "$pl" in
        *.png|*.jpg|*.jpeg|*.webp|*.gif|*.mp4|*.webm)
            case "$p" in
                */res/*|res/*|fastlane/metadata/*) return 1 ;;
            esac
            case "$pl" in
                website/assets/*.webp) return 1 ;;
            esac
            return 0
            ;;
    esac

    return 1
}

is_allowlisted() {
    p="$1"
    allowlist_file="$2"

    case "$p" in
        app/*|gradle/*|build.gradle|build.gradle.*|settings.gradle|settings.gradle.*|gradle.properties|gradlew|gradlew.bat|README.md|LICENSE|.gitignore|.githooks/*|fastlane/*)
            return 0
            ;;
    esac

    if [ -f "$allowlist_file" ]; then
        while IFS= read -r entry || [ -n "$entry" ]; do
            entry=$(printf '%s' "$entry" | sed 's/#.*//; s/^[[:space:]]*//; s/[[:space:]]*$//')
            [ -n "$entry" ] || continue
            case "$entry" in
                */)
                    case "$p" in
                        "$entry"*) return 0 ;;
                    esac
                    ;;
                *)
                    if [ "$p" = "$entry" ]; then
                        return 0
                    fi
                    ;;
            esac
        done < "$allowlist_file"
    fi

    return 1
}

check_path_allowed() {
    p="$1"
    allowlist_file="$2"

    if is_internal_or_denied "$p"; then
        printf 'REJECTED (internal/denied path): %s\n' "$p" >&2
        return 1
    fi
    if ! is_allowlisted "$p" "$allowlist_file"; then
        printf 'REJECTED (outside allowlist): %s\n' "$p" >&2
        return 1
    fi
    return 0
}

scan_diff_for_secrets() {
    LC_ALL=C awk '
        BEGIN { cur = ""; bad = 0 }
        /^\+\+\+ b\// { cur = substr($0, 7); next }
        /^\+\+\+ \/dev\/null/ { cur = ""; next }
        /^\+/ && !/^\+\+\+/ {
            line = substr($0, 2)
            if (line ~ /-----BEGIN [A-Z0-9 ]*PRIVATE[ ]KEY-----/) {
                printf "REJECTED (private key header) in %s\n", cur > "/dev/stderr"
                bad = 1
            }
            if (line ~ /(gh[p]_[A-Za-z0-9]{20,}|gh[o]_[A-Za-z0-9]{20,}|github_pat[_][A-Za-z0-9_]{20,}|AKI[A][0-9A-Z]{16}|AIz[a][0-9A-Za-z_-]{35}|xo[x][baprs]-[A-Za-z0-9-]{10,})/) {
                printf "REJECTED (secret token pattern) in %s\n", cur > "/dev/stderr"
                bad = 1
            }
            if (line ~ /(store[P]assword|key[P]assword)/ &&
                line !~ /releaseStore[P]assword|releaseKey[P]assword|localProps\.getProperty/) {
                printf "REJECTED (hardcoded keystore password) in %s\n", cur > "/dev/stderr"
                bad = 1
            }
            if (cur !~ /\.(txt|svg|patch)$/ &&
                line ~ /(^|[^A-Za-z0-9_\/.-])[A-Za-z0-9+\/]{120,}={0,2}([^A-Za-z0-9_\/.-]|$)/ &&
                line !~ /:\/\//) {
                printf "REJECTED (long base64 secret/keystore string) in %s\n", cur > "/dev/stderr"
                bad = 1
            }
        }
        END { exit bad }
    '
}
