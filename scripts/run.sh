#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case "$(uname -s)/$(uname -m)" in
 Linux/x86_64) p=linux ;; Linux/aarch64|Linux/arm64) p=linux-aarch64 ;;
 Darwin/x86_64) p=mac ;; Darwin/arm64) p=mac-aarch64 ;;
 *) echo "Unsupported platform" >&2; exit 1 ;;
esac
dir=".build/$p/input"
if [ ! -f "$dir/NetCat.jar" ]; then bash scripts/build.sh; fi
exec java --enable-native-access=ALL-UNNAMED -jar "$dir/NetCat.jar"
