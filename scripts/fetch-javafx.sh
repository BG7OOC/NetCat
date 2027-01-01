#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case "$(uname -s)/$(uname -m)" in
 Linux/x86_64) platform=linux ;;
 Linux/aarch64|Linux/arm64) platform=linux-aarch64 ;;
 Darwin/x86_64) platform=mac ;;
 Darwin/arm64) platform=mac-aarch64 ;;
 *) echo "Unsupported platform: $(uname -s)/$(uname -m)" >&2; exit 1 ;;
esac
dir=".build/$platform/lib"
mkdir -p "$dir"
for module in base graphics controls; do
 file="$dir/javafx-$module.jar"
 if [ ! -s "$file" ]; then
  url="https://repo.maven.apache.org/maven2/org/openjfx/javafx-$module/21.0.5/javafx-$module-21.0.5-$platform.jar"
  curl --fail --location --retry 2 "$url" -o "$file.tmp"
  mv "$file.tmp" "$file"
 fi
done
cp lib/jna.jar "$dir/jna.jar"
printf '%s\n' "$platform"
