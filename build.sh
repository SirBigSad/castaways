#!/bin/bash
# Castaway hand build: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Zero dependencies, pure Java + framework only.
# Adapted from ~/workspace/factory-game/build.sh (Botworks Valley).
# NOTE: unlike the Botworks template, resources are compiled/linked FIRST
# with --java so R.java exists before javac runs (this app's stubs
# reference R.layout / R.string / R.mipmap; Botworks builds views in code).
# Fails loudly on any step (set -euo pipefail). Re-runnable.
set -euo pipefail
cd "$(dirname "$0")"
export PATH=~/workspace/jdk-full/bin:$PATH
export JAVA_HOME=~/workspace/jdk-full
JAVA=~/workspace/jdk-full/bin/java
JAVAC=~/workspace/jdk-full/bin/javac
SDK=~/workspace/android-sdk
BT=$SDK/build-tools/35.0.0
ANDROID_JAR=$SDK/platforms/android-35/android.jar
PW=$(grep '^password:' KEYSTORE.txt | cut -d' ' -f2)

rm -rf build/classes build/dex build/res-compiled build/apk build/gen
mkdir -p build/classes build/dex build/res-compiled build/apk build/gen

# 1. Resources (generates R.java into build/gen)
$BT/aapt2 compile --dir res -o build/res-compiled/res.zip
$BT/aapt2 link -o build/apk/unsigned.apk \
  -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
  -R build/res-compiled/res.zip --java build/gen \
  -A assets \
  --auto-add-overlay \
  --min-sdk-version 26 --target-sdk-version 35
# NOTE: aapt2 2.19 treats -R inputs with overlay semantics, so values
# resources (strings/colors/styles) need --auto-add-overlay or the link
# fails with "does not override an existing resource". Botworks never hit
# this — it has no values resources.

# 2. Compile app sources (src/) + sim engine (sim/src/) + generated R.java.
#    Engine layout settled 2026-11-27: one public class per file, verified
#    compiling clean by the engine agent.
#    NOTE (v1.4): sim/test/ holds JVM-only probes (ProbeV14, depth probe) —
#    they are NOT shipped: compile sim/src only, never all of sim/.
> build/sources.txt
find src -name '*.java' >> build/sources.txt
find sim/src -name '*.java' >> build/sources.txt
find build/gen -name '*.java' >> build/sources.txt
$JAVAC -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d build/classes @build/sources.txt

# 3. Dex
$JAVA -cp $BT/lib/d8.jar com.android.tools.r8.D8 \
  --lib "$ANDROID_JAR" --min-api 26 --output build/dex \
  $(find build/classes -name '*.class')

# 4. Add dex (resources.arsc stays STORED: aapt2 writes it stored; dex added deflated is fine)
cd build/apk
cp ../dex/classes.dex .
zip -q unsigned.apk classes.dex
rm classes.dex
cd ../..

# 5. Align + sign (ALWAYS zipalign -p -f 4; see ~/AGENTS.md ZIPALIGN rule)
$BT/zipalign -p -f 4 build/apk/unsigned.apk build/apk/aligned.apk
$BT/apksigner sign --ks castaway-release.keystore --ks-pass "pass:$PW" --key-pass "pass:$PW" \
  --ks-key-alias castaway --out Castaway_v1.9.1.apk build/apk/aligned.apk
$BT/apksigner verify --print-certs Castaway_v1.9.1.apk
$BT/aapt2 dump badging Castaway_v1.9.1.apk
# NOTE: no `| head` on the verify/badging lines — with pipefail, head closing
# the pipe SIGPIPEs the producer and the script exits 141 even on success.
ls -la Castaway_v1.9.1.apk
