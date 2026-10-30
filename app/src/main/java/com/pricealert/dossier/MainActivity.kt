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
import com.pricealert.dossier.ui.CrashScreen
import com.pricealert.dossier.ui.nav.AppScaffold
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.ui.theme.PriceAlertTheme
import com.pricealert.dossier.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // A crash during the previous launch is kept on disk; render it instead of
        // letting the app die again into a black window.
        val previousCrash = CrashReport.read(this)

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
                PriceAlertTheme(mode = settings.themeMode) {
                    // Catches a throw from the very first composition so the user
                    // gets the message on screen instead of an empty window.
                    try {
                        AppScaffold(appViewModel)
                    } catch (error: Throwable) {
                        CrashReport.writeNow(this@MainActivity, error)
                        crash = formatThrowable(error)
                    }
                }
            }
        }
    }
}

private fun formatThrowable(error: Throwable): String =
    buildString {
        appendLine("YILDIRIM RUNTIME ERROR")
        appendLine("====================")
        appendLine("screen    : first composition")
        appendLine()
        append(
            java.io.StringWriter().also { writer ->
                java.io.PrintWriter(writer).use { error.printStackTrace(it) }
            }.toString(),
        )
    }
