#!/usr/bin/env bash
# Builds Cameras.apk without Gradle. Used because this project was built on a machine with
# no access to Google's Android SDK downloads. In Android Studio, just open the folder instead.
#
# Needs: aapt2, dx (or d8: set D8=/path/to/d8), zipalign, apksigner, javac 8+.
#   ANDROID_JAR   android.jar to compile against (API 29 or newer)
#   LINK_JAR      android.jar whose resource table aapt2 can read (defaults to ANDROID_JAR)
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR="${ANDROID_JAR:?set ANDROID_JAR to an android.jar}"
LINK_JAR="${LINK_JAR:-$ANDROID_JAR}"
DX="${DX:-/usr/lib/android-sdk/build-tools/debian/dx}"
KS="signing/cameras.keystore"
KS_PASS="${KS_PASS:?set KS_PASS to the keystore password}"
SRC=app/src/main
OUT=build
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes"

echo "1/5 resources"
aapt2 compile --dir "$SRC/res" -o "$OUT/res.zip"
# Gradle takes the package name from build.gradle; aapt2 needs it in the manifest.
sed 's|<manifest |<manifest package="com.ratul.cameras" |' "$SRC/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
aapt2 link -I "$LINK_JAR" --manifest "$OUT/AndroidManifest.xml" "$OUT/res.zip" \
  --java "$OUT/gen" --min-sdk-version 24 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0 -o "$OUT/app.unaligned.apk"

echo "2/5 compile"
find "$SRC/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

echo "3/5 dex"
if [ -n "${D8:-}" ]; then
  find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
  "$D8" --min-api 24 --lib "$ANDROID_JAR" --output "$OUT" @"$OUT/classes.txt"
else
  "$DX" --dex --min-sdk-version=24 --output="$OUT/classes.dex" "$OUT/classes"
fi
(cd "$OUT" && zip -q -j app.unaligned.apk classes.dex)

echo "4/5 align"
zipalign -p -f 4 "$OUT/app.unaligned.apk" "$OUT/app.aligned.apk"

echo "5/5 sign"
if [ ! -f "$KS" ]; then
  mkdir -p signing
  keytool -genkeypair -keystore "$KS" -storepass "$KS_PASS" -keypass "$KS_PASS" -alias cameras \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Cameras TV" >/dev/null
fi
apksigner sign --ks "$KS" --ks-pass "pass:$KS_PASS" --ks-key-alias cameras \
  --out "$OUT/Cameras.apk" "$OUT/app.aligned.apk"
apksigner verify "$OUT/Cameras.apk"
ls -la "$OUT/Cameras.apk"
