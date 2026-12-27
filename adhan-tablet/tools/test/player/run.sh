#!/usr/bin/env bash
# Tests the Quran player and the phone remote without a tablet (needs Maven and aapt2).
#   ./run.sh          run the tests
#   ./run.sh serve    keep the phone app's server running at http://localhost:8765 for 10 minutes
set -euo pipefail
cd "$(dirname "$0")"
MAIN="$PWD/../../../app/src/main"
WORK="${WORK:-$PWD/../../../build/player-test}"
AAPT2="${AAPT2:-aapt2}"
JAR="$HOME/.m2/repository/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar"
[ -f "$JAR" ] || mvn -q ${MVN_ARGS:-} dependency:get -Dartifact=org.robolectric:android-all:14-robolectric-10818077 -Dtransitive=false
rm -rf "$WORK/java" "$WORK/test" "$WORK/resources"
mkdir -p "$WORK/java" "$WORK/test" "$WORK/resources/com/android/tools"
WORK="$(cd "$WORK" && pwd)"
"$AAPT2" compile --dir "$MAIN/res" -o "$WORK/res.zip"
"$AAPT2" link -I "$JAR" --manifest "$MAIN/AndroidManifest.xml" -A "$MAIN/assets" --java "$WORK/java" -o "$WORK/app.apk" "$WORK/res.zip"
cp -r "$MAIN/java/." "$WORK/java/"
cp -r src/. stubs/androidx "$WORK/test/"
cat > "$WORK/resources/com/android/tools/test_config.properties" <<P
android_merged_manifest=$MAIN/AndroidManifest.xml
android_merged_assets=$MAIN/assets
android_resource_apk=$WORK/app.apk
android_custom_package=app.bayt.adhan
P
OPENS="--add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.io=ALL-UNNAMED ${JVM_ARGS:-}"
if [ "${1:-}" = serve ]; then
  mvn -q ${MVN_ARGS:-} test -Dwork="$WORK" -Dtest=ServeForBrowser -DjvmArgs="$OPENS -Dserve=true"
else
  mvn -q ${MVN_ARGS:-} test -Dwork="$WORK" -Dtest='*Test' -DjvmArgs="$OPENS" -Dsurefire.useFile=false
fi
