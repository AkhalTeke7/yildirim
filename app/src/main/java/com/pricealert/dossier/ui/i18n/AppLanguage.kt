package com.pricealert.dossier.ui.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection

/** The persisted UI language. Market symbols, prices and API identifiers stay English. */
enum class AppLanguage(val tag: String, val label: String) {
    EN("en", "English"),
    FA("fa", "فارسی");

    val layoutDirection: LayoutDirection
        get() = if (this == FA) LayoutDirection.Rtl else LayoutDirection.Ltr

    companion object {
        fun fromTag(value: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(value?.trim(), ignoreCase = true) } ?: EN
    }
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.EN }
