package com.pricealert.dossier

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.ui.nav.AppScaffold
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.ui.theme.PriceAlertTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val appViewModel: AppViewModel = viewModel()
            val settings by appViewModel.settings.collectAsState()
            PriceAlertTheme(mode = settings.themeMode) {
                AppScaffold(appViewModel)
            }
        }
    }
}
