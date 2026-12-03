package com.pricealert.dossier.ui.journal

import android.net.Uri
import androidx.compose.runtime.Composable
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.TradeEntity

internal data class EditorCall(
    val initial: TradeEntity?,
    val strategies: List<String>,
    val journals: List<JournalFolderEntity>,
    val defaultJournal: String,
    val onAddStrategy: (String) -> Unit,
    val onStoreImage: suspend (Uri) -> String?,
    val onSave: (TradeEntity) -> Unit,
    val includeBentoFields: Boolean,
)
internal var lastEditorCall: EditorCall? = null

// The actual shared form is a Compose UI. This carrier checks the production
// wrapper's parameter forwarding without pretending to render that form.
@Composable
internal fun JournalTradeForm(
    initial: TradeEntity?,
    strategies: List<String>,
    journals: List<JournalFolderEntity>,
    defaultJournal: String,
    onAddStrategy: (String) -> Unit,
    onStoreImage: suspend (Uri) -> String?,
    onSave: (TradeEntity) -> Unit,
    includeBentoFields: Boolean = false,
    scrollable: Boolean = true,
    showHeader: Boolean = true,
) {
    lastEditorCall = EditorCall(initial, strategies, journals, defaultJournal, onAddStrategy, onStoreImage, onSave, includeBentoFields)
}
