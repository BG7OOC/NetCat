#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p target/core
javac -encoding UTF-8 -d target/core src/main/java/{NetCatCLI,LocalLab,Transactions,Packet,IPv6,Owner,Insights,WriterNG}.java
native-image -Ob --no-fallback -J-Xmx3200m -cp target/core -o target/NetCatCLI NetCatCLI
