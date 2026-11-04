package com.pricealert.dossier.ui.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection

/** The UI is English-only. Market symbols, prices and API identifiers stay English. */
enum class AppLanguage(val tag: String, val label: String) {
    EN("en", "English");

    val layoutDirection: LayoutDirection
        get() = LayoutDirection.Ltr

    companion object {
        fun fromTag(value: String?): AppLanguage = EN
    }
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.EN }
