#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to platforms/android-35/android.jar}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to Android build-tools 35.0.0}"
: "${FOUR_KEYSTORE:?Set FOUR_KEYSTORE to a private signing keystore}"
: "${FOUR_PASS:?Set FOUR_PASS for signing}"
D=$(mktemp -d)
trap 'rm -rf "$D"' EXIT
mkdir -p "$D"/{classes,dex,gen}
"$BUILD_TOOLS/aapt2" compile --dir res -o "$D/res.zip"
mkdir "$D/assets"
cp stock.tsv "$D/assets/"
cp ../../release/g1x-drive328.bin "$D/assets/drive328.bin"
cp ../../release/DRIVE328-LICENSE.txt "$D/assets/"
bash native/build_native.sh "$D/native"
cp "$D/native/NOTICE.txt" "$D/assets/"
mkdir -p "$D/lib/arm64-v8a"
cp "$D/native/libneuralfour.so" "$D/lib/arm64-v8a/"
python3 ../../release/empty_cab_templates.py "$D/assets"
"$BUILD_TOOLS/aapt2" link -A "$D/assets" -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java "$D/gen" -o "$D/base.apk" "$D/res.zip"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$ANDROID_JAR:$BUILD_TOOLS/core-lambda-stubs.jar" -d "$D/classes" src/*.java "$D"/gen/io/github/fredericxs/neuralfour/R.java
"$BUILD_TOOLS/d8" --min-api 26 --lib "$ANDROID_JAR" --output "$D/dex" "$D"/classes/io/github/fredericxs/neuralfour/*.class
zip -qj "$D/base.apk" "$D/dex/classes.dex"
(cd "$D" && zip -q base.apk lib/arm64-v8a/libneuralfour.so)
"$BUILD_TOOLS/zipalign" -P 16 -f 4 "$D/base.apk" "$D/aligned.apk"
OUT=../../release/NeuralFour-0.9.0.apk
"$BUILD_TOOLS/apksigner" sign --ks "$FOUR_KEYSTORE" --ks-pass env:FOUR_PASS --out "$OUT" "$D/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$OUT"
sha256sum "$OUT"
