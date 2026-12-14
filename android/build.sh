#!/usr/bin/env bash
# Builds and signs Briefing.apk without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/android-sdk}
BT=$SDK/build-tools/35.0.0
JAR=$SDK/platforms/android-34/android.jar

rm -rf build && mkdir -p build/{compiled,gen,classes,dex}
python3 make_icon.py

"$BT/aapt2" compile --dir res -o build/compiled/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$JAR" --manifest AndroidManifest.xml \
  --java build/gen build/compiled/res.zip --auto-add-overlay

javac -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR" -classpath "$JAR" \
  -d build/classes $(find src build/gen -name '*.java')
"$BT/d8" --min-api 24 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')

cp build/unsigned.apk build/with-dex.apk
(cd build/dex && zip -q ../with-dex.apk classes.dex)
"$BT/zipalign" -f -p 4 build/with-dex.apk build/aligned.apk

if [ ! -f briefing.keystore ]; then
  keytool -genkeypair -keystore briefing.keystore -alias briefing -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass ${KEY_PASS:?set KEY_PASS} -keypass ${KEY_PASS:?set KEY_PASS} \
    -dname "CN=Briefing, O=Personal, C=ZA" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks briefing.keystore --ks-pass pass:${KEY_PASS:?set KEY_PASS} --key-pass pass:${KEY_PASS:?set KEY_PASS} \
  --out Briefing.apk build/aligned.apk
"$BT/apksigner" verify --print-certs Briefing.apk | head -3
ls -la Briefing.apk
