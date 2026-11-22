#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
lab01=session04-java-nio/lab01-nio-server
lab02=session04-java-nio/lab02-freeze-the-loop
mkdir -p "$lab01/build" "$lab02/build"
javac --release 21 -encoding UTF-8 -d "$lab01/build" "$lab01"/src/main/java/*.java
javac --release 21 -encoding UTF-8 -cp "$lab01/build" -d "$lab02/build" "$lab02"/src/main/java/*.java
echo 'Built Session 04 Lab 01 and Lab 02'
