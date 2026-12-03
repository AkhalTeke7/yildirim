#!/usr/bin/env bash
# Compile the production journal model, editor delegation, icon resolver and
# contrast helpers with tiny Android/Compose stubs; no Android SDK is needed.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-}"
if [[ -z "$compiler" ]]; then
  if [[ -f node_modules/kotlin-compiler/bin/kotlinc ]]; then
    compiler="node_modules/kotlin-compiler/bin/kotlinc"
  else
    compiler="$(command -v kotlinc || true)"
  fi
fi
if [[ -z "$compiler" ]]; then
  echo 'Kotlin compiler not found; install kotlinc or set KOTLINC to its path.' >&2
  exit 1
fi
python3 - "$tmp" <<'PY'
from pathlib import Path
import sys
out = Path(sys.argv[1])
source = Path('app/src/main/java/com/pricealert/dossier/ui/components/BentoIcons.kt').read_text()
start = source.index('private val MATERIAL_TO_LINE:')
end = source.index('\n@Composable\nfun BentoIcon(', start)
(out / 'IconMapping.kt').write_text('package com.pricealert.dossier.ui.components\nimport java.util.Locale\n' + source[start:end] + '\n')
source = Path('app/src/main/java/com/pricealert/dossier/ui/journal/JournalBentoPresentation.kt').read_text()
start = source.index('private fun journalReadableGround(')
end = source.index('\nprivate data class JournalLeafPlacement(', start)
helpers = source[start:end].replace('private fun journalReadable', 'internal fun journalReadable')
(out / 'ColorHelpers.kt').write_text('package com.pricealert.dossier.ui.journal\nimport androidx.compose.ui.graphics.Color\nimport androidx.compose.ui.graphics.lerp\nimport com.pricealert.dossier.ui.theme.contrastRatio\n' + helpers)
source = Path('app/src/main/java/com/pricealert/dossier/ui/theme/CustomPalette.kt').read_text()
start = source.index('fun wcagLuminance(')
end = source.index('\n/** Blend ', start)
(out / 'Contrast.kt').write_text('package com.pricealert.dossier.ui.theme\nimport androidx.compose.ui.graphics.Color\nimport kotlin.math.pow\n' + source[start:end])
source = Path('app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt').read_text()
start = source.index('@Composable\ninternal fun BentoJournalTradeEditor(')
end = source.index('\n@OptIn(ExperimentalMaterial3Api::class)', start)
(out / 'EditorWrapper.kt').write_text('''package com.pricealert.dossier.ui.journal
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.ColumnScope
import android.net.Uri
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.bento.BentoGradientCard
import com.pricealert.dossier.ui.bento.BentoTone
''' + source[start:end])
source = Path('app/src/main/java/com/pricealert/dossier/ui/bento/BentoJournalScreen.kt').read_text()
start = source.index('    if (ui.editorOpen) {', source.index('fun BentoJournalScreen('))
end = source.index('\n    }\n}\n\n@Composable\nprivate fun BentoJournalFilterSheet(', start)
invocation = source[start:end]
# The editor overlay now owns a small state holder; the test drives the same
# production branch through local parameters instead of composing the screen.
invocation = invocation.replace('ui.editorOpen', 'editorOpen').replace('ui.editingTrade', 'editingTrade')
invocation = invocation.replace('BentoSheet(', 'BentoWorkspaceSheet(')
(out / 'EditorInvocation.kt').write_text('''package com.pricealert.dossier.ui.bento
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.journal.BentoJournalTradeEditor
import com.pricealert.dossier.ui.journal.JournalFilters
internal fun exerciseJournalEditor(
    editorOpen: Boolean, editingTrade: TradeEntity?, strategies: List<FakeStrategy>,
    folders: List<JournalFolderEntity>, filters: JournalFilters,
    viewModel: FakeJournalViewModel, dismissEditor: () -> Unit,
) {
''' + invocation + '\n    }\n}\n')
source = Path('app/src/main/java/com/pricealert/dossier/ui/journal/JournalShareCard.kt').read_text()
start = source.index('internal data class TradeCardText(')
end = source.index('\nprivate val RTL_TEXT', start)
(out / 'ShareModel.kt').write_text('''package com.pricealert.dossier.ui.journal
import com.pricealert.dossier.data.db.TradeEntity
import java.text.NumberFormat
import java.util.Locale
''' + source[start:end] + '\n')
PY
bash "$compiler" \
  app/src/main/java/com/pricealert/dossier/ui/journal/JournalModels.kt \
  app/src/main/java/com/pricealert/dossier/data/journal/JournalPositionBoxes.kt \
  app/src/main/java/com/pricealert/dossier/data/sessions/MarketSessions.kt \
  tools/tests/bento-journal/TradeStub.kt tools/tests/bento-journal/NumberStub.kt \
  tools/tests/bento-journal/JsonStub.kt tools/tests/bento-journal/JournalTest.kt \
  tools/tests/bento-journal/ColorStub.kt tools/tests/bento-journal/CardColorTest.kt \
  tools/tests/bento-journal/BentoCardStub.kt tools/tests/bento-journal/ColumnScopeStub.kt tools/tests/bento-journal/UriStub.kt \
  tools/tests/bento-journal/ComposeStub.kt tools/tests/bento-journal/FormStub.kt \
  tools/tests/bento-journal/EditorWiringTest.kt \
  "$tmp/IconMapping.kt" "$tmp/ColorHelpers.kt" "$tmp/Contrast.kt" \
  "$tmp/EditorWrapper.kt" "$tmp/EditorInvocation.kt" "$tmp/ShareModel.kt" -include-runtime -d "$tmp/journal-test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/journal-test.jar"
