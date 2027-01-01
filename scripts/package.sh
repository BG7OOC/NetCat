#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
bash scripts/build.sh
case "$(uname -s)/$(uname -m)" in
 Linux/x86_64) p=linux ;; Linux/aarch64|Linux/arm64) p=linux-aarch64 ;;
 Darwin/x86_64) p=mac ;; Darwin/arm64) p=mac-aarch64 ;;
 *) echo "Unsupported platform" >&2; exit 1 ;;
esac
out=".build/$p"
dest="dist/$p"
if [ -e "$dest/NetCat" ] || [ -e "$dest/NetCat.app" ]; then
 echo "Move the existing $dest application before packaging." >&2; exit 1
fi
mkdir -p "$dest"
jpackage --type app-image --name NetCat --app-version 2.3.0 \
 --input "$out/input" --dest "$dest" --main-jar NetCat.jar --main-class Launcher \
 --java-options "--enable-native-access=ALL-UNNAMED" \
 --add-modules java.se,jdk.unsupported,jdk.unsupported.desktop,jdk.charsets,jdk.localedata
echo "Application image: $dest"
