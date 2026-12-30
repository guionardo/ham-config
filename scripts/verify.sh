#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
./gradlew --no-daemon clean test assembleDebug assembleRelease
