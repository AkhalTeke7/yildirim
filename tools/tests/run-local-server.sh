#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
coroutines="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"

bash "$compiler" -nowarn -cp "$coroutines" \
    tools/tests/local-server/*.kt \
    app/src/main/java/com/pricealert/dossier/remote/RemoteHostname.kt \
    app/src/main/java/com/pricealert/dossier/remote/LocalServer.kt \
    app/src/main/java/com/pricealert/dossier/remote/ServerManager.kt \
    app/src/main/java/com/pricealert/dossier/remote/ServerService.kt \
    -include-runtime -d "$tmp/test.jar"

"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$coroutines" com.pricealert.dossier.remote.LocalServerTestKt
