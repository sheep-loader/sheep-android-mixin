#!/usr/bin/env bash
# Builds the Android runtime DEX embedded in sheep-mobile-patcher.
# Requires: Maven build of sheep-core/sheep-api/sheep-mobile-runtime classes, JDK, Android d8.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
D8="${D8:-}"
if [ -z "$D8" ]; then
  for cand in "$SDK"/build-tools/*/d8; do
    if [ -x "$cand" ]; then D8="$cand"; fi
  done
fi
if [ -z "$D8" ] || [ ! -x "$D8" ]; then
  echo "d8 not found; set D8 or ANDROID_HOME" >&2
  exit 1
fi
ANDROID_JAR="${ANDROID_JAR:-}"
if [ -z "$ANDROID_JAR" ]; then
  for cand in "$SDK"/platforms/android-*/android.jar; do
    if [ -f "$cand" ]; then ANDROID_JAR="$cand"; fi
  done
fi
if [ -z "$ANDROID_JAR" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "android.jar not found; set ANDROID_JAR or ANDROID_HOME" >&2
  exit 1
fi
GDX_JAR="${GDX_JAR:-$(find "$HOME/.m2/repository/com/badlogicgames/gdx/gdx" -name 'gdx-1.12.1.jar' | head -1)}"
if [ -z "$GDX_JAR" ] || [ ! -f "$GDX_JAR" ]; then
  echo "libGDX core jar not found; set GDX_JAR" >&2
  exit 1
fi

BUILD="$ROOT/build/mobile-runtime"
rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/out"
for mod in sheep-core sheep-api sheep-mobile-runtime; do
  if [ ! -d "$mod/target/classes" ]; then
    echo "missing $mod/target/classes; run mvn compile first" >&2
    exit 1
  fi
  (cd "$mod/target/classes" && find . -name '*.class' ! -path './sheep/api/mixin/*' -print0 | while IFS= read -r -d '' f; do
     mkdir -p "$BUILD/classes/$(dirname "$f")"
     cp "$f" "$BUILD/classes/$f"
   done)
done
# Copy non-class resources needed at runtime (none required, but keep parity for future).
(
  cd "$BUILD/classes"
  jar cf "$BUILD/runtime-input.jar" .
)
D8_EXTRA=()
if [ -n "${D8_XMX:-}" ]; then
  D8_EXTRA+=("-JXmx${D8_XMX}")
fi
"$D8" "${D8_EXTRA[@]}" --min-api 26 --release --lib "$ANDROID_JAR" --lib "$GDX_JAR" --output "$BUILD/out" "$BUILD/runtime-input.jar"
OUT="$ROOT/sheep-mobile-patcher/src/main/resources/sheep/mobile/runtime.dex"
mkdir -p "$(dirname "$OUT")"
cp "$BUILD/out/classes.dex" "$OUT"
if [ -f "$BUILD/out/classes2.dex" ]; then
  echo "WARNING: runtime produced multiple dex files" >&2
fi
echo "runtime dex: $OUT ($(wc -c < "$OUT") bytes)"
