#!/usr/bin/env bash
# Build webview (standalone) + JetBrains plugin, then launch the IDE sandbox.
#
# Usage:
#   ./scripts/run-jetbrains-sandbox.sh              # full build + runIde
#   ./scripts/run-jetbrains-sandbox.sh --skip-webview   # skip webview build
#   ./scripts/run-jetbrains-sandbox.sh --skip-plugin    # skip plugin build (just runIde)
#   ./scripts/run-jetbrains-sandbox.sh --run-only       # skip both builds (just runIde)

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JB_DIR="$REPO_ROOT/jetbrains"

SKIP_WEBVIEW=false
SKIP_PLUGIN=false
for arg in "$@"; do
    case "$arg" in
        --skip-webview) SKIP_WEBVIEW=true ;;
        --skip-plugin) SKIP_PLUGIN=true ;;
        --run-only) SKIP_WEBVIEW=true; SKIP_PLUGIN=true ;;
        -h|--help)
            sed -n '2,8p' "$0"
            exit 0
            ;;
        *) echo "Unknown argument: $arg" >&2; exit 2 ;;
    esac
done

if [ "$SKIP_WEBVIEW" = false ]; then
    echo "==> Building webview (standalone platform)"
    cd "$REPO_ROOT"
    PLATFORM=standalone npm run build:webview
fi

if [ "$SKIP_PLUGIN" = false ]; then
    echo "==> Building JetBrains plugin"
    cd "$JB_DIR"
    ./gradlew build -x test
fi

echo "==> Launching IDE sandbox (runIde)"
cd "$JB_DIR"
./gradlew runIde
