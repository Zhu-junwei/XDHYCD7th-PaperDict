#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
BUILD="$ROOT/build"
OUT_DIR="$ROOT/dist"

JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-arm64}"
export PATH="$JAVA_HOME/bin:$PATH"
JAVAC="$JAVA_HOME/bin/javac"
JAVA="$JAVA_HOME/bin/java"
KEYTOOL="$JAVA_HOME/bin/keytool"

ANDROID_JAR="${ANDROID_JAR:-/root/.local/android-tools/android-34.jar}"
R8_JAR="${R8_JAR:-/root/.local/android-tools/r8.jar}"
KEYSTORE="${KEYSTORE:-$ROOT/paperdict-release.jks}"
KEY_ALIAS="${KEY_ALIAS:-paperdict}"
KEYSTORE_PASS="${KEYSTORE_PASS:-paperdict123}"
KEY_PASS="${KEY_PASS:-paperdict123}"
APK_OUT="$OUT_DIR/现代汉语词典第7版-纸书版.apk"

rm -rf "$BUILD"
mkdir -p "$BUILD/res_flat" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$OUT_DIR"

echo "==> [1/6] Compiling resources with aapt2..."
aapt2 compile --dir "$APP/res" -o "$BUILD/res_flat/resources.zip"

echo "==> [2/6] Linking resources & manifest with aapt2..."
aapt2 link \
    -I "$ANDROID_JAR" \
    --manifest "$APP/AndroidManifest.xml" \
    -A "$APP/assets" \
    -0 gz \
    --min-sdk-version 23 \
    --target-sdk-version 34 \
    --version-code 3 \
    --version-name "1.2.0" \
    --java "$BUILD/gen" \
    -o "$BUILD/unaligned.apk" \
    "$BUILD/res_flat/resources.zip"

echo "==> [3/6] Compiling Java sources with javac..."
find "$APP/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
"$JAVAC" \
    --release 11 \
    -encoding UTF-8 \
    -classpath "$ANDROID_JAR" \
    -d "$BUILD/classes" \
    @"$BUILD/sources.txt"

echo "==> [4/6] Dexing bytecode with D8 (min-api 23)..."
CLASS_FILES=$(find "$BUILD/classes" -name "*.class")
"$JAVA" -Xmx1024m -cp "$R8_JAR" com.android.tools.r8.D8 \
    --release \
    --min-api 23 \
    --lib "$ANDROID_JAR" \
    --output "$BUILD/dex" \
    $CLASS_FILES

echo "==> [5/6] Packaging classes.dex & zipaligning..."
python3 - "$BUILD/unaligned.apk" "$BUILD/dex/classes.dex" <<'PY'
import sys, zipfile
apk_path, dex_path = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk_path, "a", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
    zf.write(dex_path, "classes.dex")
PY

zipalign -p -f 4 "$BUILD/unaligned.apk" "$BUILD/aligned.apk"

echo "==> [6/6] Signing APK (v1 + v2 + v3) with apksigner..."
if [ ! -f "$KEYSTORE" ]; then
    "$KEYTOOL" -genkeypair -v \
        -keystore "$KEYSTORE" \
        -alias "$KEY_ALIAS" \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -storepass "$KEYSTORE_PASS" \
        -keypass "$KEY_PASS" \
        -dname "CN=XDHYCD7th PaperDict, OU=OpenSource, O=PaperDict, L=Beijing, C=CN"
fi

apksigner sign \
    --ks "$KEYSTORE" \
    --ks-key-alias "$KEY_ALIAS" \
    --ks-pass "pass:$KEYSTORE_PASS" \
    --key-pass "pass:$KEY_PASS" \
    --out "$APK_OUT" \
    "$BUILD/aligned.apk"

echo "==> Verifying signed APK..."
apksigner verify --verbose "$APK_OUT"
aapt dump badging "$APK_OUT" | head -n 20
ls -lh "$APK_OUT"
if [ -d "/sdcard/Download" ]; then
    cp "$APK_OUT" "/sdcard/Download/$(basename "$APK_OUT")"
    echo "==> Synced to /sdcard/Download/$(basename "$APK_OUT")"
fi
echo "==> BUILD SUCCEEDED: $APK_OUT"
