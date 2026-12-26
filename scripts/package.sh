#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="0.9.0"
NAME="sheep-loader-${VERSION}"
DIST="${ROOT}/dist/${NAME}"

PC_ONLY=0
if [ "${1:-}" = "--pc-only" ] || [ "${SHEEP_PACKAGE_PC_ONLY:-0}" = "1" ]; then
  PC_ONLY=1
fi

PC_MODULES="sheep-core,sheep-loader,sheep-api,sheep-installer,examples/example-code-mod,examples/example-data-mod,examples/example-mixin-mod"

cd "${ROOT}"
if [ "$PC_ONLY" = "1" ]; then
  echo "[package] PC-only mode: building desktop loader/installer modules only"
  mvn -q -T1 -pl "${PC_MODULES}" -am package
else
  # 1. Build shared core/API/runtime classes and assemble the Android runtime DEX embedded in the patcher.
  mvn -q -pl sheep-mobile-runtime -am compile
  bash scripts/build-mobile-runtime.sh
  # 2. Build all modules (includes sheep-mobile-patcher fat jar and example mods).
  mvn -q package
fi

rm -rf "${DIST}"
mkdir -p "${DIST}/payload/loader" "${DIST}/payload/api" "${DIST}/payload/adapters" "${DIST}/payload/lib" "${DIST}/docs" "${DIST}/examples"

cp sheep-installer/target/sheep-installer.jar "${DIST}/sheep-installer.jar"
if [ "$PC_ONLY" != "1" ]; then
  cp sheep-mobile-patcher/target/sheep-mobile-patcher.jar "${DIST}/sheep-mobile-patcher.jar"
fi
cp sheep-loader/target/sheep-agent.jar "${DIST}/payload/loader/sheep-agent.jar"
cp sheep-api/target/sheep-api.jar "${DIST}/payload/api/sheep-api.jar"
cp adapters/*.json "${DIST}/payload/adapters/"
cp runtime-libs/*.jar "${DIST}/payload/lib/"
cp scripts/install.bat scripts/uninstall.bat scripts/install.sh scripts/uninstall.sh "${DIST}/"
chmod +x "${DIST}/install.sh" "${DIST}/uninstall.sh"
cp README.md LICENSE LICENSE-CLOSED-SOURCE.md "${DIST}/"
if [ "$PC_ONLY" = "1" ]; then
  for doc in docs/*.md; do
    [ "$(basename "$doc")" = "MOBILE.md" ] && continue
    cp "$doc" "${DIST}/docs/"
  done
else
  cp docs/*.md "${DIST}/docs/"
fi
cp examples/example-code-mod/target/example-code-mod.jar "${DIST}/examples/"
cp examples/example-data-mod/target/example-data-mod.jar "${DIST}/examples/"
cp examples/example-mixin-mod/target/example-mixin-mod.jar "${DIST}/examples/"
if [ "$PC_ONLY" != "1" ]; then
  mkdir -p "${DIST}/examples/example-mobile-data-mod"
  # Mobile examples: data mod folder + JVM code mod converted to a DEX mod jar by the patcher tool.
  cp -r examples/example-mobile-data-mod/. "${DIST}/examples/example-mobile-data-mod/"
  java -Xmx1g -jar "${DIST}/sheep-mobile-patcher.jar" pack-mod \
    examples/example-mobile-code-mod/target/example-mobile-code-mod.jar \
    -o "${DIST}/examples/example-mobile-code-mod-android.jar"
fi
printf '%s\n' "${VERSION}" > "${DIST}/VERSION"

find "${DIST}" -name '*.tmp' -delete

if [ "$PC_ONLY" = "1" ]; then
  python3 scripts/verify-release.py "${DIST}" --pc-only
else
  python3 scripts/verify-release.py "${DIST}"
fi
echo "[package] ${DIST}"
