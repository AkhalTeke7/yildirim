package com.pricealert.dossier.ui.markets

import android.content.Context
import android.graphics.Typeface
import com.pricealert.dossier.R

internal fun DrawingNoteStyle.typeface(context: Context): Typeface {
    val base = when (fontFamily) {
        "Serif" -> Typeface.SERIF
        "Inter" -> context.resources.getFont(R.font.inter_variable)
        "JetBrains Mono" -> context.resources.getFont(R.font.jetbrains_mono_variable)
        else -> context.resources.getFont(R.font.vazirmatn_variable)
    }
    val italic = fontStyle == "italic"
    return if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(base, fontWeight, italic)
        else Typeface.create(base, (if (italic) Typeface.ITALIC else 0) or (if (fontWeight >= 600) Typeface.BOLD else 0))
}
