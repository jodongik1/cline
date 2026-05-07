#!/usr/bin/env bash
# Build the Cline JetBrains plugin zip.
#
# Usage:
#   ./scripts/build-jetbrains-artifact.sh                    # build only
#   ./scripts/build-jetbrains-artifact.sh --bundle-core      # also bundle dist-standalone/ for cline-core
#
# Output: jetbrains/build/distributions/cline-jetbrains-<version>.zip
#         (with --bundle-core, the zip additionally contains a cline-core/ directory.)

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JB_DIR="$REPO_ROOT/jetbrains"

BUNDLE_CORE=false
for arg in "$@"; do
    case "$arg" in
        --bundle-core) BUNDLE_CORE=true ;;
        -h|--help)
            sed -n '2,9p' "$0"
            exit 0
            ;;
        *) echo "Unknown argument: $arg" >&2; exit 2 ;;
    esac
done

echo "==> Building JetBrains plugin"
cd "$JB_DIR"
./gradlew --no-daemon clean test buildPlugin

ZIP="$(ls "$JB_DIR/build/distributions/"*.zip | head -n1)"
echo "    Built: $ZIP"

if [ "$BUNDLE_CORE" = true ]; then
    echo "==> Building cline-core (standalone)"
    cd "$REPO_ROOT"
    npm run compile-standalone

    if [ ! -d "$REPO_ROOT/dist-standalone" ]; then
        echo "    ERROR: dist-standalone/ not produced by compile-standalone" >&2
        exit 1
    fi

    echo "==> Embedding cline-core into the plugin zip"
    STAGE="$(mktemp -d)"
    trap 'rm -rf "$STAGE"' EXIT
    unzip -q "$ZIP" -d "$STAGE"
    PLUGIN_ROOT="$(find "$STAGE" -mindepth 1 -maxdepth 1 -type d | head -n1)"
    mkdir -p "$PLUGIN_ROOT/cline-core"
    cp -R "$REPO_ROOT/dist-standalone/." "$PLUGIN_ROOT/cline-core/"

    OUT="${ZIP%.zip}-with-core.zip"
    rm -f "$OUT"
    (cd "$STAGE" && zip -qr "$OUT" .)
    echo "    Built: $OUT"
fi

echo "==> Done"
