package com.pricealert.dossier.ui.nav

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.ui.i18n.AppLanguage
import com.pricealert.dossier.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    val settings = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun setLanguage(language: AppLanguage) = viewModelScope.launch {
        container.settings.setLanguage(language)
    }

    fun setTheme(mode: ThemeMode) = viewModelScope.launch {
        container.settings.setTheme(mode)
    }

    fun setHiddenPairs(pairs: List<String>) = viewModelScope.launch {
        container.settings.setHiddenPairs(pairs)
    }
}
