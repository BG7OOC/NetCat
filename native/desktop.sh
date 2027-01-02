#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
export GRAALVM_HOME="${GRAALVM_HOME:-$JAVA_HOME}"
export JAVA_HOME="$GRAALVM_HOME"
export PATH="$JAVA_HOME/bin:$PATH"
mvn -B -Pnative -DskipTests package gluonfx:build
