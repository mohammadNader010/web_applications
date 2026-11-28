#!/usr/bin/env bash
set -euo pipefail
source "$(dirname -- "${BASH_SOURCE[0]}")/env.sh"
exec mvn -f "$PROJECT_DIR/pom.xml" clean verify "$@"
