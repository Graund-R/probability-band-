#!/bin/bash
set -eu
tools="${ANDROID_HOME}/build-tools/35.0.0"
jar="${ANDROID_HOME}/platforms/android-35/android.jar"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir "$out/classes"
"$tools/aapt2" compile --dir res -o "$out/res.zip"
"$tools/aapt2" link -I "$jar" --manifest AndroidManifest.xml -A assets -o "$out/base.apk" "$out/res.zip"
javac --release 8 -classpath "$jar" -d "$out/classes" src/*.java
"$tools/d8" --min-api 26 --lib "$jar" --output "$out" "$out"/classes/ru/graund/probabilityband/*.class
jar uf "$out/base.apk" -C "$out" classes.dex
"$tools/zipalign" 4 "$out/base.apk" "$out/aligned.apk"
if [[ "${UNSIGNED:-0}" == 1 ]]; then
  cp "$out/aligned.apk" Polosa-0.9-unsigned.apk
  "$tools/zipalign" -c 4 Polosa-0.9-unsigned.apk
  "$tools/aapt2" dump badging Polosa-0.9-unsigned.apk | head -n 2
  exit 0
fi
"$tools/apksigner" sign --ks "$KEYSTORE" --ks-pass env:STOREPASS --out Polosa-0.9.apk "$out/aligned.apk"
"$tools/apksigner" verify --verbose Polosa-0.9.apk
