#!/usr/bin/env bash
# Build the debug APK, install it on the running emulator and (re)start the app.
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
ADB=~/Android/Sdk/platform-tools/adb
./gradlew :app:assembleDebug --console=plain -q 2>&1 | grep -E '^e: |error:' && exit 1 || true
$ADB install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
$ADB shell am force-stop app.philosophyreader
$ADB shell am start -n app.philosophyreader/.MainActivity >/dev/null
echo deployed
