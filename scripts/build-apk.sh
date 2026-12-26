#!/usr/bin/env bash
# NOVA AI CALL - manual Android build (no Gradle, no external dependencies).
# Built by Vinay.
#
# Needs: JDK 17 and Android SDK (platform android-35, build-tools 35).
#   export JAVA_HOME=/path/to/jdk17
#   export ANDROID_HOME=/path/to/android-sdk
# Then run: bash scripts/build-apk.sh
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
: "${JAVA_HOME:?Set JAVA_HOME to JDK 17}"
: "${ANDROID_HOME:?Set ANDROID_HOME to Android SDK}"
export PATH="$JAVA_HOME/bin:$PATH"
BUILD_TOOLS="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
PLATFORM="$(find "$ANDROID_HOME/platforms" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
ANDROID_JAR="$PLATFORM/android.jar"
BUILD="$ROOT/android/build/manual"
ASSETS="$BUILD/assets"
OUT_DIR="$ROOT/dist"
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$ASSETS" "$OUT_DIR"
cp "$ROOT/index.html" "$ROOT/styles.css" "$ROOT/app.js" "$ASSETS/"

"$BUILD_TOOLS/aapt2" compile --dir "$ROOT/android/app/src/main/res" -o "$BUILD/compiled-res.zip"
"$BUILD_TOOLS/aapt2" link \
  -o "$BUILD/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/android/app/src/main/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  -A "$ASSETS" \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --version-code 1 \
  --version-name 1.0 \
  "$BUILD/compiled-res.zip"

find "$ROOT/android/app/src/main/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d "$BUILD/classes" @"$BUILD/sources.txt"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$BUILD_TOOLS/d8" --lib "$ANDROID_JAR" --output "$BUILD/dex" @"$BUILD/classes.txt"
python3 - "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', compression=zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
PY
"$BUILD_TOOLS/zipalign" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

# Signing key is generated locally and is NOT part of the published source.
KEYSTORE="$ROOT/android/nova-ai-call.keystore"
if [[ ! -f "$KEYSTORE" ]]; then
  keytool -genkeypair -v -keystore "$KEYSTORE" -storepass android -alias novaaicall -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Vinay, OU=NOVA AI CALL, O=Built by Vinay, L=Bangalore, C=IN" >/dev/null
fi
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT_DIR/NOVA-AI-CALL-by-Vinay.apk" "$BUILD/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT_DIR/NOVA-AI-CALL-by-Vinay.apk"
ls -lh "$OUT_DIR/NOVA-AI-CALL-by-Vinay.apk"
