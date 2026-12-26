#!/usr/bin/env bash
# Builds the APK with the plain Android SDK tools (no Gradle needed).
#   ANDROID_SDK  path to an SDK holding platforms/android-34 and build-tools (default ~/Android/Sdk)
#   D8_JAR       optional newer r8.jar (from Google Maven) if the SDK d8 is too old for your JDK
#   KEYSTORE     signing keystore (created on first run if missing; keep it to install updates)
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK:-$HOME/Android/Sdk}"
JAR="$SDK/platforms/android-34/android.jar"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
KEYSTORE="${KEYSTORE:-$PWD/keystore/bayt-adhan.jks}"
KEYPASS="${KEYPASS:-baytadhan}"
SRC=app/src/main
OUT=build
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== resources"
"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest "$SRC/AndroidManifest.xml" -A "$SRC/assets" \
  --java "$OUT/gen" -o "$OUT/base.apk" "$OUT/res.zip"

echo "== java"
javac -nowarn -Xlint:-options -source 8 -target 8 -proc:none -encoding UTF-8 -bootclasspath "$JAR" -d "$OUT/classes" \
  $(find "$SRC/java" "$OUT/gen" -name '*.java')

echo "== dex"
(cd "$OUT/classes" && jar cf ../classes.jar .)
if [ -n "${D8_JAR:-}" ]; then D8=(java -cp "$D8_JAR" com.android.tools.r8.D8); else D8=("$BT/d8"); fi
"${D8[@]}" --release --min-api 26 --lib "$JAR" --output "$OUT/dex" "$OUT/classes.jar"

echo "== package"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && zip -q -j ../unaligned.apk classes.dex)
"$BT/zipalign" -p -f 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
  echo "== creating signing key at $KEYSTORE (keep it: updates must be signed with the same key)"
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KEYPASS" -keypass "$KEYPASS" -alias bayt \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Bayt Adhan" >/dev/null
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KEYPASS" --ks-key-alias bayt --out "$OUT/bayt-adhan.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/bayt-adhan.apk"
echo "== done: $OUT/bayt-adhan.apk ($(du -h "$OUT/bayt-adhan.apk" | cut -f1))"
