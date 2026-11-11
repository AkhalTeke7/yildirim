package com.pricealert.dossier.ui.nav

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    val settings = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())


    fun setTheme(mode: ThemeMode) = viewModelScope.launch {
        if (mode == ThemeMode.CUSTOM) {
            // A bare "Custom" tap before anything was picked would render the
            // Night palette under a Custom label — seed the night pair instead.
            val current = settings.value
            val hexRegex = Regex("#?[0-9a-fA-F]{6}")
            if (current.themeBackground.matches(hexRegex) && current.themeFilled.matches(hexRegex)) {
                container.settings.setTheme(mode)
                return@launch
            }
            container.settings.setCustomTheme(
                current.themeBackground.ifBlank { "#0A0A0A" },
                current.themeFilled.ifBlank { "#FFFFFF" },
            )
            return@launch
        }
        container.settings.setTheme(mode)
    }

    fun setCustomTheme(backgroundHex: String, filledHex: String) = viewModelScope.launch {
        container.settings.setCustomTheme(backgroundHex, filledHex)
    }

    fun setUiStyle(style: UiStyle) = viewModelScope.launch {
        container.settings.setUiStyle(style)
    }

    fun setHiddenPairs(pairs: List<String>) = viewModelScope.launch {
        container.settings.setHiddenPairs(pairs)
    }
}
