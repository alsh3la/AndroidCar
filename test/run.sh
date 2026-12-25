#!/bin/bash
export LC_ALL=C.UTF-8  # files with Arabic names
# Runs the simulated tests, each group in its own process. Build the app first with build.sh.
# LIB: a folder with the Robolectric 4.11.1 and JUnit jars.
# SDK: a folder with Robolectric's android-all-instrumented jars for Android 8.1 and 14.
# Usage: LIB=... SDK=... test/run.sh
set -uo pipefail
cd "$(dirname "$0")"
ANDROID=${ANDROID:-/usr/lib/android-sdk/platforms/android-23/android.jar}
CP=$(ls "$LIB"/*.jar | tr '\n' ':')../out/classes:$ANDROID
OUT=$(mktemp -d); trap 'rm -rf "$OUT"' EXIT
mkdir -p out "$OUT/all"
javac -nowarn -d "$OUT/all" -cp "$(ls "$SDK"/*-14-*.jar | head -1):$CP" $(find t android androidx -name '*.java') || exit 1
# Lets the tests use the app's real manifest, layouts and pictures.
mkdir -p "$OUT/all/com/android/tools"
printf 'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=app.btplus.car\n' \
  "$PWD/../AndroidManifest.xml" "$PWD/../out/base.apk" > "$OUT/all/com/android/tools/test_config.properties"
# The simulator test needs a device without Topway's class.
cp -r "$OUT/all" "$OUT/sim" && rm -rf "$OUT/sim/android/tw"
run() { java -Drobolectric.offline=true -Drobolectric.dependency.dir="$SDK" -cp "$OUT/$1:$CP" "${@:2}" 2>&1 | grep -E ' ok=|Error|UiTest.java'; }
run all t.One calls normal & run all t.One alone names log & run all t.One android81 unreachable &
run all t.One big small demo & run all t.One original update & run all t.One songs online & run all t.One extras demoFiles & run all t.One stickReady lyricFiles & run all t.One home panels callOver & run all t.One keys idle &
run all t.One link grim phoneSongs map fromPhone & run sim t.Two sim & run all t.One guide speed bar autoStart mapLinks savedCovers savedOnStick &
wait
# These need a fresh start and the port of the phone link, so they run one after the other.
run all t.One welcome
run all t.One films
