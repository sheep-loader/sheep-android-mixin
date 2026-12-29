#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT}"

MVN="./mvnw"
if [ ! -x "${MVN}" ]; then
  MVN="mvn"
fi

"${MVN}" -q -B test
"${MVN}" -q -B package -DskipTests
echo "[build] tests passed; jars built under */target/"
