#!/usr/bin/env bash
# Build the Android Mixin translator tool and source archive into release/.
# Usage: scripts/package.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT}"

MVN="./mvnw"
if [ ! -x "${MVN}" ]; then
  MVN="mvn"
fi
VERSION="$(python3 - <<'PY'
import xml.etree.ElementTree as ET
root = ET.parse("pom.xml").getroot()
print(root.find("{*}version").text.strip())
PY
)"
NAME="sheep-android-mixin-${VERSION}"

# 1) Build shared core/API/runtime classes and regenerate the embedded runtime DEX.
"${MVN}" -q -B -pl sheep-mobile-runtime -am compile
bash scripts/build-mobile-runtime.sh

# 2) Build the standalone patcher/translator fat jar.
"${MVN}" -q -B -T1 -pl sheep-mobile-patcher,examples/example-mobile-mixin -am package -DskipTests

rm -rf release
mkdir -p release
JAR="release/${NAME}-translator.jar"
cp sheep-mobile-patcher/target/sheep-mobile-patcher.jar "${JAR}"
( cd release && sha256sum "${NAME}-translator.jar" > "${NAME}-translator.jar.sha256" )

# 3) Create the source archive from tracked/non-ignored working-tree files.
SRC_ZIP="$(pwd)/release/${NAME}-src.zip"
python3 - "${ROOT}" "${SRC_ZIP}" "${NAME}" <<'PY'
import os
import subprocess
import sys
import zipfile

root, out_zip, prefix = sys.argv[1], sys.argv[2], sys.argv[3]
raw = subprocess.check_output(
    ["git", "-C", root, "ls-files", "--cached", "--others", "--exclude-standard", "-z"]
)
files = []
for item in raw.split(b"\0"):
    if not item:
        continue
    rel = item.decode("utf-8")
    full = os.path.join(root, rel)
    if os.path.isfile(full) and not os.path.islink(full):
        files.append((rel, full))
files.sort(key=lambda pair: pair[0])
if not files:
    raise SystemExit("no source files found for source archive")
with zipfile.ZipFile(out_zip, "w", zipfile.ZIP_DEFLATED) as zf:
    zf.writestr(zipfile.ZipInfo(prefix + "/"), "")
    for rel, full in files:
        zf.write(full, prefix + "/" + rel)
print("source archive files:", len(files))
PY
( cd release && sha256sum "${NAME}-src.zip" > "${NAME}-src.zip.sha256" )

python3 - "${JAR}" <<'PY'
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1]) as archive:
    names = set(archive.namelist())
required = "sheep/mobile/patcher/MixinTranslator.class"
if required not in names:
    raise SystemExit(f"translator jar is missing {required}")
PY
echo "[package] release artifacts:"
ls -lh release
( cd release && cat "${NAME}-translator.jar.sha256" "${NAME}-src.zip.sha256" )
