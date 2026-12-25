#!/bin/bash
# Builds and signs bluetooth-plus.apk. Needs the Ubuntu packages aapt, apksigner, zipalign,
# libandroid-23-java, dalvik-exchange and a JDK. Usage: ./build.sh <keystore> <password-file>
set -euo pipefail
cd "$(dirname "$0")"
A=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/classes out/gen
aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -I "$A" -F out/base.apk
javac -encoding UTF-8 -nowarn -source 8 -target 8 -bootclasspath "$A" -d out/classes $(find src out/gen -name '*.java')
dalvik-exchange --dex --output=out/classes.dex out/classes
(cd out && aapt add base.apk classes.dex >/dev/null)
zipalign -f 4 out/base.apk out/aligned.apk
apksigner sign --ks "$1" --ks-pass "file:$2" --min-sdk-version 21 --out out/bluetooth-plus.apk out/aligned.apk
apksigner verify --verbose out/bluetooth-plus.apk | head -4
