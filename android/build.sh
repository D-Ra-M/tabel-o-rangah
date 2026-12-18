#!/bin/bash
# JDK 17+, Android SDK Platform 35 and Build Tools 35.0.0.
set -euo pipefail
cd "$(dirname "$0")/.."
tools=${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.0}
platform=${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir -p "$out"/{assets,res,classes}
cp -R assets/{css,js,icons,vendor,index.html} "$out/assets/"
cp android/android.js "$out/assets/js/pwa.js"
cp android/history.js android/transfer.js android/bridge.js android/library.js android/vault.js android/folders.js "$out/assets/js/"
cp android/library.css "$out/assets/css/"
sed -i '/rel="manifest"/d; /data-click="downloadFullBackup"/d; /data-click="fabRestore"/d; /<script src="js\/logic.js"/i <script data-capability="__TABEL_CAPABILITY__" src="js/bridge.js"></script>' "$out/assets/index.html"
sed -i '/<\/head>/i <link rel="stylesheet" href="css/library.css">' "$out/assets/index.html"
sed -i '/js\/app.js/i <script src="js/history.js"></script><script src="js/transfer.js"></script><script src="js/vault.js"></script><script src="js/folders.js"></script><script src="js/library.js"></script>' "$out/assets/index.html"
cp -R android/res/. "$out/res/"
"$tools/aapt" package -f -M android/AndroidManifest.xml -I "$platform" -S "$out/res" -A "$out/assets" -F "$out/base.apk"
compiler=(javac)
if [[ -n ${ECJ:-} ]]; then compiler=(java -jar "$ECJ" -proc:none); fi
"${compiler[@]}" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$platform:$tools/core-lambda-stubs.jar" -d "$out/classes" android/*.java
java -cp "$tools/lib/d8.jar" com.android.tools.r8.R8 --release --pg-conf android/r8.pro --min-api 26 --lib "$platform" --output "$out" "$out"/classes/ru/dram/tabel/*.class
(cd "$out" && zip -q base.apk classes.dex)
"$tools/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
key=${KEYSTORE:-$HOME/.android/debug.keystore}
if [[ ! -f $key && -z ${KEYSTORE:-} ]]; then
    mkdir -p "$(dirname "$key")"
    keytool -genkeypair -keystore "$key" -storepass android -alias androiddebugkey -keypass android \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug"
fi
if [[ -z ${KEYSTORE:-} ]]; then export STORE_PASS=android; fi
"$tools/apksigner" sign --ks "$key" --ks-pass env:STORE_PASS --out ../Tabel-3.7.apk "$out/aligned.apk"
"$tools/apksigner" verify --verbose ../Tabel-3.7.apk
"$tools/aapt" dump permissions ../Tabel-3.7.apk
