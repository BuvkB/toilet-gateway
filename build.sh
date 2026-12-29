#!/usr/bin/env bash
# Cross-platform build script for Toilet Bridge (macOS & Linux, local & GitHub Actions).
# User-specific parameters (localKey/deviceId/MAC etc.) are configured at runtime in the app GUI.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

PROP_FILE="$ROOT/local.properties"
prop() {
  if [ -f "$PROP_FILE" ]; then
    local line
    line="$(grep -E "^$1=" "$PROP_FILE" | tail -n 1 || true)"
    line="${line#*=}"
    printf '%s' "${line%$'\r'}"
  fi
}

SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(prop sdk.dir)}}"
if [ -z "$SDK_DIR" ]; then
  for d in "$ROOT/../android-sdk" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk" "/opt/android-sdk" "/usr/lib/android-sdk"; do
    [ -d "$d" ] && SDK_DIR="$d" && break
  done
fi
[ -n "$SDK_DIR" ] && [ -d "$SDK_DIR" ] || { echo "ERROR: Android SDK not found. Set ANDROID_HOME or sdk.dir in local.properties" >&2; exit 1; }

BUILD_TOOLS_VER="${BUILD_TOOLS_VERSION:-34.0.0}"
if [ ! -d "$SDK_DIR/build-tools/$BUILD_TOOLS_VER" ]; then
  BUILD_TOOLS_VER="$(ls "$SDK_DIR/build-tools" 2>/dev/null | sort -V | tail -1)"
fi
BT="$SDK_DIR/build-tools/$BUILD_TOOLS_VER"
ANDROID_JAR=""
for p in 33 34 35 32; do
  if [ -f "$SDK_DIR/platforms/android-$p/android.jar" ]; then ANDROID_JAR="$SDK_DIR/platforms/android-$p/android.jar"; break; fi
done
if [ -z "$ANDROID_JAR" ]; then
  ANDROID_JAR="$(find "$SDK_DIR/platforms" -maxdepth 2 -name android.jar 2>/dev/null | sort | tail -1)"
fi
[ -x "$BT/aapt2" ] || { echo "ERROR: build-tools not found in $SDK_DIR/build-tools" >&2; exit 1; }
[ -f "$ANDROID_JAR" ] || { echo "ERROR: platform android.jar not found in $SDK_DIR/platforms" >&2; exit 1; }

# JDK 17
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  JAVA="$JAVA_HOME/bin"
elif [ -d "$ROOT/../jdk17/amazon-corretto-17.jdk/Contents/Home/bin" ]; then
  export JAVA_HOME="$ROOT/../jdk17/amazon-corretto-17.jdk/Contents/Home"
  JAVA="$JAVA_HOME/bin"
elif command -v javac >/dev/null 2>&1; then
  JAVAC_BIN="$(command -v javac)"
  JAVA="$(cd "$(dirname "$JAVAC_BIN")" && pwd)"
  export JAVA_HOME="$(cd "$JAVA/.." && pwd)"
else
  echo "ERROR: JDK 17 not found. Install JDK 17 and set JAVA_HOME." >&2; exit 1
fi

# Read version from manifest
VERSION_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$ROOT/app/src/main/AndroidManifest.xml" | head -n 1)"
VERSION_CODE="$(sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' "$ROOT/app/src/main/AndroidManifest.xml" | head -n 1)"
VERSION_NAME="${VERSION_NAME:-0.3.0}"
VERSION_CODE="${VERSION_CODE:-3}"

# Optional local-only initial prefill values (never committed; empty on public CI builds)
export TB_VN="$VERSION_NAME" TB_VC="$VERSION_CODE"
export TB_DEF_LK="${DEFAULT_LOCAL_KEY:-$(prop default.localKey)}"
export TB_DEF_DID="${DEFAULT_DEVICE_ID:-$(prop default.deviceId)}"
export TB_DEF_UUID="${DEFAULT_UUID:-$(prop default.uuid)}"
export TB_DEF_MAC="${DEFAULT_MAC:-$(prop default.mac)}"

echo "==> Generating WebUi.java / WebConfigUi.java & BuildConfig.java"
python3 "$ROOT/scripts/gen_webui_java.py"

OUT="$ROOT/build"
SRC="$ROOT/app/src/main"
rm -rf "$OUT"
mkdir -p "$OUT/gen/com/toiletbridge" "$OUT/classes" "$OUT/dex"

"$JAVA/javac" -version 2>&1 | head -n 1
echo "==> aapt2"
"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" --manifest "$SRC/AndroidManifest.xml" --java "$OUT/gen" --min-sdk-version 23 --target-sdk-version 28 "$OUT/res.zip"

python3 - <<'PY'
import json, os
root = os.getcwd()
out = os.path.join(root, "build", "gen", "com", "toiletbridge", "BuildConfig.java")
def j(s): return json.dumps(s or "", ensure_ascii=False)
vn = os.environ.get("TB_VN", "0.3.0")
src = (
    "package com.toiletbridge;\n"
    "/** Auto-generated at build time by build.sh. */\n"
    "public final class BuildConfig {\n"
    '    public static final String VERSION_NAME = "' + vn + '";\n'
    '    public static final int VERSION_CODE = ' + os.environ.get("TB_VC", "3") + ';\n'
    '    public static final String DEFAULT_LOCAL_KEY = ' + j(os.environ.get("TB_DEF_LK", "")) + ';\n'
    '    public static final String DEFAULT_DEVICE_ID = ' + j(os.environ.get("TB_DEF_DID", "")) + ';\n'
    '    public static final String DEFAULT_UUID = ' + j(os.environ.get("TB_DEF_UUID", "")) + ';\n'
    '    public static final String DEFAULT_MAC = ' + j(os.environ.get("TB_DEF_MAC", "")) + ';\n'
    "}\n"
)
open(out, "w", encoding="utf-8").write(src)
PY

find "$SRC/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
echo "==> javac"
"$JAVA/javac" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"
"$JAVA/jar" cf "$OUT/classes.jar" -C "$OUT/classes" .

echo "==> d8"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 23 --output "$OUT/dex" "$OUT/classes.jar"
(cd "$OUT/dex" && zip -q -u "$OUT/base.apk" classes.dex)

echo "==> zipalign & apksigner"
"$BT/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

KS="${KEYSTORE_FILE:-$(prop keystore.file)}"
KS="${KS:-$ROOT/toiletbridge.keystore}"
KS_PASS="${KEYSTORE_PASSWORD:-$(prop keystore.password)}"
KEY_ALIAS="${KEY_ALIAS:-$(prop keystore.key.alias)}"
KEY_PASS="${KEY_PASSWORD:-$(prop keystore.key.password)}"
KEYSTORE_PASS_DEFAULT="changeit"
KS_PASS="${KS_PASS:-$KEYSTORE_PASS_DEFAULT}"
KEY_ALIAS="${KEY_ALIAS:-tb}"
KEY_PASS="${KEY_PASS:-$KS_PASS}"

if [ ! -f "$KS" ]; then
  echo "==> Generating local keystore at $KS"
  "$JAVA/keytool" -genkeypair -storetype pkcs12 -keystore "$KS" -storepass "$KS_PASS" -keypass "$KEY_PASS" -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=ToiletBridge,O=Home,C=CN'
fi

export TB_KS_PASS="$KS_PASS" TB_KEY_PASS="$KEY_PASS"
FINAL_APK="$ROOT/toilet-bridge-$VERSION_NAME.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass "env:TB_KS_PASS" --key-pass "env:TB_KEY_PASS" --out "$FINAL_APK" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$FINAL_APK"
echo "==> Built: $FINAL_APK (version $VERSION_NAME, code $VERSION_CODE)"
ls -lh "$FINAL_APK"
