#!/usr/bin/env bash
set -euo pipefail
source "$(dirname -- "${BASH_SOURCE[0]}")/env.sh"
case "${1:-}" in
  platform) module=gateway-platform-threads ;;
  virtual) module=gateway-virtual-threads ;;
  nio) module=gateway-nio ;;
  *) echo "Usage: $0 platform|virtual|nio [--port 7100 ...]" >&2; exit 2 ;;
esac
shift
jar="$PROJECT_DIR/$module/target/$module-1.0.0-all.jar"
[[ -f "$jar" ]] || { echo "Run scripts/build.sh first" >&2; exit 1; }
exec "$JAVA_BIN" -jar "$jar" "$@"
