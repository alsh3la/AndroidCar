#!/bin/bash
# Builds the sample app. Needs what ../../build.sh needs. Usage: presets/sample-app/build.sh <keystore> <password-file>
set -euo pipefail
cd "$(dirname "$0")"
A=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/classes
aapt package -f -M AndroidManifest.xml -S res -I "$A" -F out/base.apk
javac -encoding UTF-8 -nowarn -source 8 -target 8 -bootclasspath "$A" -d out/classes $(find src -name '*.java')
dalvik-exchange --dex --output=out/classes.dex out/classes
(cd out && aapt add base.apk classes.dex >/dev/null)
zipalign -f 4 out/base.apk out/aligned.apk
apksigner sign --ks "$1" --ks-pass "file:$2" --min-sdk-version 21 --out ../files/sample-app.apk out/aligned.apk
