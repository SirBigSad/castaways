#!/bin/bash
# Builds the Castaway APK on a CI runner (no Gradle): aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Signs with the release key when KEYSTORE_BASE64 / KEYSTORE_PASSWORD are provided as secrets;
# otherwise signs with a throwaway debug key (installable only after uninstalling the released app).
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?no Android SDK}}"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
PLATFORM="$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)"
ANDROID_JAR="$PLATFORM/android.jar"
VERSION="$(grep -o 'android:versionName="[^"]*"' AndroidManifest.xml | cut -d'"' -f2)"
OUT="Castaway_v${VERSION}.apk"
echo "build-tools: $BT  platform: $PLATFORM  version: $VERSION"

rm -rf build && mkdir -p build/classes build/dex build/res-compiled build/apk build/gen
"$BT/aapt2" compile --dir res -o build/res-compiled/res.zip
"$BT/aapt2" link -o build/apk/unsigned.apk -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
  -R build/res-compiled/res.zip --java build/gen -A assets --auto-add-overlay \
  --min-sdk-version 26 --target-sdk-version 35 ${BUILD_NUMBER:+--version-code $((1000 + BUILD_NUMBER))}
find src sim/src build/gen -name '*.java' > build/sources.txt
javac -nowarn -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d build/classes @build/sources.txt
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output build/dex $(find build/classes -name '*.class')
(cd build/apk && cp ../dex/classes.dex . && zip -q unsigned.apk classes.dex && rm classes.dex)
"$BT/zipalign" -p -f 4 build/apk/unsigned.apk build/apk/aligned.apk

if [ -n "${KEYSTORE_BASE64:-}" ] && [ -n "${KEYSTORE_PASSWORD:-}" ]; then
  echo "$KEYSTORE_BASE64" | base64 -d > build/release.keystore
  "$BT/apksigner" sign --ks build/release.keystore --ks-pass "pass:$KEYSTORE_PASSWORD" \
    --key-pass "pass:$KEYSTORE_PASSWORD" --ks-key-alias "${KEY_ALIAS:-castaway}" --out "$OUT" build/apk/aligned.apk
  rm -f build/release.keystore
  echo "signed with the release key"
else
  keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android -alias debug \
    -dname "CN=Castaway Debug" -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
  OUT="Castaway_v${VERSION}-debug.apk"
  "$BT/apksigner" sign --ks build/debug.keystore --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias debug --out "$OUT" build/apk/aligned.apk
  echo "signed with a throwaway debug key (no release secrets set)"
fi
"$BT/apksigner" verify --print-certs "$OUT"
ls -la "$OUT"
cp "$OUT" Castaway.apk
