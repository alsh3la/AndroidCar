#!/bin/bash
# Runs the Remote against the car app's phone link, each in a simulated device of its own. Build both
# apps first. LIB and SDK are as in ../../test/run.sh. Usage: LIB=... SDK=... remote/test/test.sh
set -uo pipefail
export LC_ALL=C.UTF-8
cd "$(dirname "$0")"
A=${ANDROID:-/usr/lib/android-sdk/platforms/android-23/android.jar}
J=$(ls "$LIB"/*.jar | tr '\n' ':'); NEW=$(ls "$SDK"/*-14-*.jar | head -1)
O=$(mktemp -d); trap 'rm -rf "$O"' EXIT
mkdir -p "$O/hand" "$O"/{car,remote}/com/android/tools out
config() { printf 'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=%s\n' "$1/AndroidManifest.xml" "$1/out/base.apk" "$2" > "$3/com/android/tools/test_config.properties"; }
config "$(cd ../..; pwd)" app.btplus.car "$O/car"; config "$(cd ..; pwd)" app.btplus.remote "$O/remote"
javac -nowarn -d "$O/car" -cp "$A" ../../test/t/StickProvider.java
(cd ../../test; javac -nowarn -d "$O/car" -cp "$O/car:$NEW:$J../out/classes:$A" $(find t android androidx com -name '*.java' ! -name StickProvider.java)) &
javac -nowarn -d "$O/remote" -cp "$NEW:$J../out/classes:$A" RemoteTest.java $(find ../../test/androidx -name '*.java') & wait
run() { java -Dhand="$O/hand" -Drobolectric.offline=true -Drobolectric.dependency.dir="$SDK" "$@" 2>&1; }
(cd ../../test; run -cp "$O/car:${J}../out/classes:$A" t.One serve) > "$O/car.log" & run -cp "$O/remote:${J}../out/classes:$A" r.RemoteTest | grep -vE 'JAVA_|^WARN'; touch "$O/hand/stop"; wait
grep -A8 ' ok=' "$O/car.log"; cat "$O/hand/result"
