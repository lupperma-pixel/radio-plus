#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to an Android 35 platform android.jar}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to the Android SDK build-tools directory}"
rm -rf build
mkdir -p build/{gen,classes,dex}
"$BUILD_TOOLS/aapt2" compile --dir src/main/res -o build/res.zip
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest src/main/AndroidManifest.xml --java build/gen -o build/resources.apk build/res.zip
if [[ -n "${ECJ_JAR:-}" ]]; then
  find src/main/java build/gen -name '*.java' -print0 | xargs -0 java -jar "$ECJ_JAR" -encoding UTF-8 -source 1.8 -target 1.8 -classpath "$ANDROID_JAR" -d build/classes
else
  find src/main/java build/gen -name '*.java' -print0 | xargs -0 javac -encoding UTF-8 -source 8 -target 8 -classpath "$ANDROID_JAR" -d build/classes
fi
find build/classes -name '*.class' -print0 | xargs -0 "$BUILD_TOOLS/d8" --min-api 26 --lib "$ANDROID_JAR" --output build/dex
cp build/resources.apk build/unaligned.apk
(cd build/dex && zip -q ../unaligned.apk classes*.dex)
"$BUILD_TOOLS/zipalign" -f 4 build/unaligned.apk build/RadioPlus-unsigned.apk
if [[ -n "${RADIOPLUS_KEYSTORE:-}" ]]; then
  : "${RADIOPLUS_KEY_PASSWORD:?Set RADIOPLUS_KEY_PASSWORD}"
  "$BUILD_TOOLS/apksigner" sign --ks "$RADIOPLUS_KEYSTORE" --ks-key-alias radioplus --ks-pass env:RADIOPLUS_KEY_PASSWORD --key-pass env:RADIOPLUS_KEY_PASSWORD --out downloads/RadioPlus.apk build/RadioPlus-unsigned.apk
  "$BUILD_TOOLS/apksigner" verify --verbose --print-certs downloads/RadioPlus.apk
fi
