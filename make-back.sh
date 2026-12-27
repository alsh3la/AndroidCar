#!/bin/bash
# Builds the version of an older commit again with a higher number, so that Android installs it over
# a newer version and keeps the settings. Usage: ./make-back.sh <commit> <number> <keystore> <password-file>
set -euo pipefail
cd "$(dirname "$0")"
W=$(mktemp -d); trap 'git worktree remove --force "$W"' EXIT
git worktree add -q --detach "$W" "$1"
sed -i "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$2\"/" "$W/AndroidManifest.xml"
"$W/build.sh" "$3" "$4"
mkdir -p out; cp "$W/out/bluetooth-plus.apk" out/back.apk
