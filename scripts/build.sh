#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
platform="$(bash scripts/fetch-javafx.sh | tail -n 1)"
lib=".build/$platform/lib"
out=".build/$platform"
mkdir -p "$out/classes" "$out/input"
javac --release 21 -encoding UTF-8 --module-path "$lib" --add-modules javafx.controls,com.sun.jna -d "$out/classes" src/main/java/*.java *Test.java
for test in Test CaptureTest HttpTest InsightsTest IPv6Test OwnersTest UnixTest WorkbenchTest; do
 java -ea --module-path "$lib" --add-modules javafx.controls,com.sun.jna -cp "$out/classes" "$test"
done
cp "$lib/"*.jar "$out/input/"
cp theme.css "$out/classes/"
cat >"$out/manifest.mf" <<'MANIFEST'
Manifest-Version: 1.0
Main-Class: Launcher
Class-Path: javafx-base.jar javafx-graphics.jar javafx-controls.jar jna.jar

MANIFEST
jar --create --file "$out/input/NetCat.jar" --manifest "$out/manifest.mf" -C "$out/classes" .
cp demo.pcapng http-demo.pcap ipv6-demo.pcapng LICENSE-JNA.txt LICENSE-OpenJFX.txt "$out/input/"
echo "Built $out/input/NetCat.jar"
