#!/usr/bin/env bash
set -euo pipefail
source "$(dirname -- "${BASH_SOURCE[0]}")/env.sh"
jar="$PROJECT_DIR/performance-tests/target/performance-tests-1.0.0-all.jar"
[[ -f "$jar" ]] || { echo "Run scripts/build.sh first" >&2; exit 1; }
cd "$PROJECT_DIR"
exec "$JAVA_BIN" -XX:ActiveProcessorCount=4 -jar "$jar" "$@"
