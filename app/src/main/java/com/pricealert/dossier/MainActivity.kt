package com.pricealert.dossier

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.data.admin.AdminNav
import com.pricealert.dossier.ui.CrashScreen
import com.pricealert.dossier.ui.nav.AppScaffold
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.data.ThemePreview
import com.pricealert.dossier.ui.theme.PriceAlertTheme
import com.pricealert.dossier.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A tapped announcement notification asks for a screen (the inbox).
        AdminNav.handle(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A cold start caused by tapping an announcement notification routes to the inbox.
        AdminNav.handle(intent)

        // A crash during the previous launch is kept on disk; render it instead of
        // letting the app die again into a black window.
        val previousCrash = CrashReport.read(this)

        // Everything below draws the first frame; if that throws, this callback never
        // runs and the crash recorded by CrashReport stays "fresh" for the next launch.
        android.view.Choreographer.getInstance().postFrameCallback {
            CrashReport.markHealthy(this)
        }

        setContent {
            var crash by remember { mutableStateOf(previousCrash) }
            val report = crash
            if (report != null) {
                // Deliberately independent of the app graph: no ViewModel, no
                // DataStore, no database. Whatever failed on the way up, this screen
                // still renders.
                PriceAlertTheme(mode = ThemeMode.NIGHT) {
                    CrashScreen(
                        report = report,
                        onDismiss = {
                            CrashReport.clear(this@MainActivity)
                            crash = null
                        },
                    )
                }
            } else {
                val appViewModel: AppViewModel = viewModel()
                val settings by appViewModel.settings.collectAsState()
                val preview by ThemePreview.override.collectAsState()
                // A theme preview (custom colour picker open) is session-only and
                // overrides the persisted mode for as long as it is set.
                val effectiveMode = if (preview != null) ThemeMode.CUSTOM else settings.themeMode
                val effectiveBackground = preview?.first ?: settings.themeBackground
                val effectiveFilled = preview?.second ?: settings.themeFilled
                PriceAlertTheme(mode = effectiveMode, customBackground = effectiveBackground, customFilled = effectiveFilled) {
                    // NOTE: no try/catch here on purpose. The Compose compiler
                    // rejects "try catch around composable function invocations",
                    // so a composition failure cannot be caught at this level. The
                    // global handler in CrashReport persists it instead, and the
                    // next launch renders the trace above.
                    AppScaffold(appViewModel)
                }
            }
        }
    }
}
