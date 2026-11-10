#!/usr/bin/env bash
# Compiles the real JournalSnapshotPreview.kt — the send sheet's SNAPSHOT box —
# against small stubs and runs it with the real coroutines runtime. This is the
# check that would have caught "the preview says Rendering… for as long as the
# market is open" before the APK was built.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT

compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
coroutines="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"

bash "$compiler" -cp "$coroutines" \
  app/src/main/java/com/pricealert/dossier/ui/journal/JournalSnapshotPreview.kt \
  tools/tests/native-journal-preview/*.kt \
  -include-runtime -d "$tmp/test.jar"

"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 \
  -cp "$tmp/test.jar:$coroutines" com.pricealert.dossier.ui.journal.SnapshotPreviewTestKt
