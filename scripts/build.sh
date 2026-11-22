#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
for lab in lab01-sequential-server lab02-concurrent-server lab03-live-metrics-challenge; do
    mkdir -p "$lab/build"
    javac --release 21 -encoding UTF-8 -d "$lab/build" "$lab"/src/main/java/*.java
    echo "Built $lab"
done
