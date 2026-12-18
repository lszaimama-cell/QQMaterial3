#!/usr/bin/env bash
# Build the module without Gradle/Android Studio.
# Required env: ANDROID_JAR (platform android.jar, API <= 30 works with old aapt),
# XPOSED_JAR (api-82.jar), D8_JAR (r8.jar containing com.android.tools.r8.D8).
# Always signs with signing/qqm3.jks so updates keep the same signature.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_JAR="${ANDROID_JAR:?set ANDROID_JAR}"
XPOSED_JAR="${XPOSED_JAR:?set XPOSED_JAR}"
D8_JAR="${D8_JAR:?set D8_JAR}"
KEYSTORE="${KEYSTORE:-$ROOT/signing/qqm3.jks}"
VERSION="$(sed -n 's/.*versionName = "\(.*\)"/\1/p' "$ROOT/app/build.gradle.kts" | head -1)"
BUILD="$ROOT/build"
OUT="$BUILD/QQMaterial3-${VERSION}.apk"

[ -f "$KEYSTORE" ] || { echo "missing keystore: $KEYSTORE" >&2; exit 1; }
rm -rf "$BUILD/classes" "$BUILD/dex" "$BUILD/base.apk" "$BUILD/aligned.apk"
mkdir -p "$BUILD/classes" "$BUILD/dex"

javac -source 8 -target 8 -encoding UTF-8 -cp "$ANDROID_JAR:$XPOSED_JAR" \
  -d "$BUILD/classes" $(find "$ROOT/app/src/main/java" -name '*.java')
java -cp "$D8_JAR" com.android.tools.r8.D8 --min-api 26 --lib "$ANDROID_JAR" \
  --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class')

python3 - "$ROOT" "$BUILD" <<'PY'
import sys, pathlib
root, build = sys.argv[1], sys.argv[2]
s = pathlib.Path(root, 'app/src/main/AndroidManifest.xml').read_text(encoding='utf-8')
s = s.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="io.github.qqmaterial3">\n'
    '    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="30" />')
pathlib.Path(build, 'AndroidManifest.xml').write_text(s, encoding='utf-8')
PY

aapt package -f -M "$BUILD/AndroidManifest.xml" -S "$ROOT/app/src/main/res" \
  -A "$ROOT/app/src/main/assets" -I "$ANDROID_JAR" -F "$BUILD/base.apk"
(cd "$BUILD/dex" && aapt add ../base.apk classes.dex >/dev/null)
zipalign -f 4 "$BUILD/base.apk" "$BUILD/aligned.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" "$BUILD/aligned.apk"
apksigner verify --print-certs "$OUT" | head -2
echo "built $OUT"
