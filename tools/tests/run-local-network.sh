#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" -nowarn tools/tests/local-network/*.kt app/src/main/java/com/pricealert/dossier/remote/LocalNetwork.kt -include-runtime -d "$tmp/test.jar"
java -jar "$tmp/test.jar"
