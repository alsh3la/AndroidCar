#!/bin/bash
# Builds and signs bluetooth-plus-remote.apk, the remote control for Android phones. It needs what
# ../build.sh needs. Usage: remote/build.sh <keystore> <password-file>
set -euo pipefail
cd "$(dirname "$0")"
A=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/classes out/gen/shared
# The signs and buttons are the car app's own.
for f in Signs IconButton Motion ProgressLine; do
  sed 's/^package app\.btplus\.car;/package app.btplus.remote;/' "../src/app/btplus/car/$f.java" > "out/gen/shared/$f.java"
done
aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -I "$A" -F out/base.apk
javac -encoding UTF-8 -nowarn -source 8 -target 8 -bootclasspath "$A" -d out/classes $(find src out/gen -name '*.java')
dalvik-exchange --dex --output=out/classes.dex out/classes
(cd out && aapt add base.apk classes.dex >/dev/null)
zipalign -f 4 out/base.apk out/aligned.apk
apksigner sign --ks "$1" --ks-pass "file:$2" --min-sdk-version 23 --out out/bluetooth-plus-remote.apk out/aligned.apk
apksigner verify --verbose out/bluetooth-plus-remote.apk | head -4
