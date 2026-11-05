// The image renderer needs android.graphics; the capture only cares about its
// contract, so this records the call and returns a path.
package com.pricealert.dossier.journal

import android.content.Context
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing

object JournalChartRenderer {
    var lastSymbol: String? = null
    fun render(
        context: Context, candles: List<Candle>, drawings: List<ChartDrawing>,
        symbol: String, timeframeLabel: String, session: String, note: String,
        directions: List<String> = emptyList(),
    ): String? { lastSymbol = symbol; return "/tmp/journal-capture-test.png" }
    fun discard(path: String) {}
}
