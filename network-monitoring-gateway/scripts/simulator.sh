#!/usr/bin/env bash
set -euo pipefail
source "$(dirname -- "${BASH_SOURCE[0]}")/env.sh"
jar="$PROJECT_DIR/device-simulator/target/device-simulator-1.0.0-all.jar"
[[ -f "$jar" ]] || { echo "Run scripts/build.sh first" >&2; exit 1; }
exec "$JAVA_BIN" -jar "$jar" "$@"
