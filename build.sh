#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
build_tools_version="${BUILD_TOOLS_VERSION:-30.0.3}"
compile_sdk="${COMPILE_SDK:-30}"
build_tools="${BUILD_TOOLS_DIR:-${sdk:+$sdk/build-tools/$build_tools_version}}"
android_jar="${ANDROID_JAR:-${sdk:+$sdk/platforms/android-$compile_sdk/android.jar}}"

fail() { printf 'Error: %s\n' "$*" >&2; exit 1; }
[[ -n "$build_tools" && -n "$android_jar" ]] || fail 'Set ANDROID_HOME to your Android SDK (see README.md).'
[[ -f "$android_jar" ]] || fail "Android platform jar not found: $android_jar"
for tool in aapt zipalign; do
  [[ -x "$build_tools/$tool" ]] || fail "Android build tool not executable: $build_tools/$tool"
done
for library in d8.jar apksigner.jar; do
  [[ -f "$build_tools/lib/$library" ]] || fail "Android build library not found: $library"
done

java_tool() {
  if [[ -n "${JAVA_HOME:-}" ]]; then
    [[ -x "$JAVA_HOME/bin/$1" ]] || fail "JDK tool not executable: $JAVA_HOME/bin/$1"
    printf '%s\n' "$JAVA_HOME/bin/$1"
  else
    command -v "$1" || fail "Install JDK 17 and set JAVA_HOME; missing tool: $1"
  fi
}
java="$(java_tool java)"
javac="$(java_tool javac)"
jar="$(java_tool jar)"
keytool="$(java_tool keytool)"

out="$project_dir/build"
mkdir -p -- "$out"
work="$(mktemp -d "$out/linux-work.XXXXXXXX")"
cleanup() {
  # Only delete the temporary directory created by this invocation.
  case "$work" in "$out"/linux-work.*) rm -rf -- "$work" ;; esac
}
trap cleanup EXIT
mkdir -p -- "$work/classes" "$work/tests" "$work/dex"
mapfile -d '' sources < <(find "$project_dir/src" -type f -name '*.java' -print0 | sort -z)
(( ${#sources[@]} > 0 )) || fail 'No Java sources found.'

"$javac" -encoding UTF-8 --release 8 -classpath "$android_jar" -d "$work/classes" "${sources[@]}"
"$javac" -encoding UTF-8 -d "$work/tests" \
  "$project_dir/src/local/otoscope/viewer/FrameAssembler.java" \
  "$project_dir/src/local/otoscope/viewer/CameraStream.java" \
  "$project_dir/src/local/otoscope/viewer/AutoConnectPolicy.java" \
  "$project_dir/test/ProtocolTest.java" "$project_dir/test/AutoConnectPolicyTest.java"
"$java" -Djava.awt.headless=true -cp "$work/tests" local.otoscope.viewer.ProtocolTest
"$java" -Djava.awt.headless=true -cp "$work/tests" local.otoscope.viewer.AutoConnectPolicyTest
"$jar" cf "$work/classes.jar" -C "$work/classes" .
"$java" -cp "$build_tools/lib/d8.jar" com.android.tools.r8.D8 \
  --lib "$android_jar" --min-api 29 --output "$work/dex" "$work/classes.jar"
"$build_tools/aapt" package -f -M "$project_dir/AndroidManifest.xml" -I "$android_jar" -F "$work/unsigned.apk"
(cd -- "$work/dex" && "$build_tools/aapt" add "$work/unsigned.apk" classes.dex)
"$build_tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"

key="$out/local-signing.jks"
if [[ ! -f "$key" ]]; then
  "$keytool" -genkeypair -noprompt -keystore "$key" -storepass android -keypass android \
    -alias viewer -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=Local Otoscope Viewer'
fi
"$java" -jar "$build_tools/lib/apksigner.jar" sign --ks "$key" \
  --ks-pass pass:android --key-pass pass:android --out "$out/otoscope-viewer.apk" "$work/aligned.apk"
"$java" -jar "$build_tools/lib/apksigner.jar" verify "$out/otoscope-viewer.apk"
printf 'Built %s\n' "$out/otoscope-viewer.apk"
