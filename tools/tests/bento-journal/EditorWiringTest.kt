package com.pricealert.dossier.ui.bento

import android.net.Uri
import androidx.compose.runtime.Composable
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.journal.JournalFilters
import com.pricealert.dossier.ui.journal.lastEditorCall
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

internal data class FakeStrategy(val name: String)
internal class FakeJournalViewModel {
    var added = ""
    var saved: TradeEntity? = null
    fun addStrategy(name: String): Int { added = name; return 1 }
    suspend fun storeImage(uri: Uri): String? = "stored:${uri.value}"
    fun saveTrade(trade: TradeEntity): Int { saved = trade; return 1 }
}
internal var lastSheetTitle: String? = null
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun BentoWorkspaceSheet(title: String, eyebrow: String?, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    check(eyebrow == "Trading Journal")
    lastSheetTitle = title
    content()
}

private fun store(block: suspend () -> String?): String? {
    var stored: Result<String?>? = null
    block.startCoroutine(object : Continuation<String?> {
        override val context = EmptyCoroutineContext
        override fun resumeWith(result: Result<String?>) { stored = result }
    })
    return checkNotNull(stored).getOrThrow()
}

internal fun checkEditorWiring() {
    val vm = FakeJournalViewModel()
    val folders = listOf(JournalFolderEntity("live", "Live"), JournalFolderEntity("backtest", "Backtest"))
    val strategies = listOf(FakeStrategy("Breakout"), FakeStrategy("Retest"))
    var dismissed = 0
    val dismiss: () -> Unit = { dismissed++ }
    lastEditorCall = null
    exerciseJournalEditor(false, null, strategies, folders, JournalFilters(), vm, dismiss)
    check(lastEditorCall == null) { "Closed editor must not mount the form" }

    exerciseJournalEditor(true, null, strategies, folders, JournalFilters(journal = "backtest"), vm, dismiss)
    val create = checkNotNull(lastEditorCall)
    check(lastSheetTitle == "New trade" && create.initial == null)
    check(create.strategies == listOf("Breakout", "Retest") && create.journals == folders)
    check(create.includeBentoFields && create.defaultJournal == "backtest")
    create.onAddStrategy("Range")
    check(vm.added == "Range")
    check(store { create.onStoreImage(Uri("chart")) } == "stored:chart")
    val trade = TradeEntity(id = 9, pair = "Custom / USD", journal = "backtest")
    create.onSave(trade)
    check(vm.saved == trade && dismissed == 1)

    exerciseJournalEditor(true, trade, strategies, folders, JournalFilters(journal = ""), vm, dismiss)
    val edit = checkNotNull(lastEditorCall)
    check(lastSheetTitle == "Edit trade" && edit.initial === trade && edit.defaultJournal == "live")
    edit.onSave(trade)
    check(vm.saved === trade && dismissed == 2)
}
