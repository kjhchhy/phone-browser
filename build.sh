#!/bin/bash
set -e
cd "$(dirname "$0")"
SDK=$HOME/android-sdk
BT=$SDK/build-tools/35.0.0
PLAT=$SDK/platforms/android-34/android.jar
JDK=$HOME/.hermes/tools/jdk21
export PATH="$JDK/bin:$PATH"
[ -f jniLibs/arm64-v8a/libcloudflared.so ] || bash scripts/get-cloudflared.sh
rm -rf build
mkdir -p build/classes
$JDK/bin/javac -nowarn -encoding utf-8 --release 8 -classpath "$PLAT" -d build/classes $(find src -name '*.java')
$BT/d8 --lib "$PLAT" --min-api 26 --output build $(find build/classes -name '*.class')
$BT/aapt2 link -o build/base.apk -I "$PLAT" --manifest AndroidManifest.xml -A assets --min-sdk-version 26 --target-sdk-version 34 --version-code 17 --version-name 0.17
python3 - <<'P'
import zipfile
z = zipfile.ZipFile('build/base.apk', 'a', zipfile.ZIP_DEFLATED)
z.write('build/classes.dex', 'classes.dex')
z.write('jniLibs/arm64-v8a/libcloudflared.so', 'lib/arm64-v8a/libcloudflared.so')
z.close()
P
$BT/zipalign -f 4 build/base.apk build/aligned.apk
[ -f k.jks ] || $JDK/bin/keytool -genkeypair -keystore k.jks -alias ego -storepass android -keypass android -dname "CN=egophone" -keyalg RSA -keysize 2048 -validity 3650
$BT/apksigner sign --ks k.jks --ks-pass pass:android --key-pass pass:android --out build/phone-browser.apk build/aligned.apk
$BT/apksigner verify build/phone-browser.apk
ls -la build/phone-browser.apk
