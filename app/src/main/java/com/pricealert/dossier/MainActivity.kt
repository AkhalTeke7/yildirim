package com.pricealert.dossier

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.admin.AdminNav
import com.pricealert.dossier.ui.markets.FullscreenChartHost
import com.pricealert.dossier.ui.CrashScreen
import com.pricealert.dossier.ui.nav.AppScaffold
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.data.ThemePreview
import com.pricealert.dossier.ui.theme.PriceAlertTheme
import com.pricealert.dossier.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    /**
     * Registered as a field, not inside a composable: `registerForActivityResult`
     * must run before the activity reaches STARTED. The result needs no handling
     * here — AdminNotifier and the alert notifier re-check the permission on every
     * post, so a grant takes effect immediately and a denial costs nothing.
     */
    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /**
     * Notifications are this app's whole point (price alerts *and* admin
     * announcements), but POST_NOTIFICATIONS used to be requested only from the
     * alerts screen and the inbox. A trader who watched the chart and never armed
     * an alert never granted it, so every announcement was silently dropped —
     * AdminNotifier.show() just returned false. Ask once at startup so a fresh
     * install can receive a broadcast without doing anything first.
     *
     * Android 12 and below grant this at install time; TIRAMISU (33) is when it
     * became a runtime permission.
     */
    private fun askForNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A tapped announcement notification asks for a screen (the inbox).
        AdminNav.handle(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // enableEdgeToEdge() draws the app behind the status/navigation bars, but it
        // does NOT opt the window into the display cutout. Without this, the activity
        // letterboxes around the notch — worst in landscape, where the cutout sits on a
        // side edge — so a strip of the page (the brand header) stays visible around the
        // full-screen chart and rotation never reaches the glass edge. ALWAYS (Android
        // 11+) / SHORT_EDGES (9–10) makes the activity itself full-bleed in both
        // orientations.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
            }
        }
        // A cold start caused by tapping an announcement notification routes to the inbox.
        AdminNav.handle(intent)
        askForNotificationsIfNeeded()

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
                // Deliberately independent of the ViewModel / database graph; only
                // the already-initialized settings store is read, so a crash on the
                // way up still renders — in whichever UI style the phone chose.
                val app = applicationContext as PriceAlertApp
                val crashSettings by app.settings.settings.collectAsState(initial = AppSettings())
                PriceAlertTheme(
                    mode = crashSettings.themeMode,
                    uiStyle = crashSettings.uiStyle,
                    customBackground = crashSettings.themeBackground,
                    customFilled = crashSettings.themeFilled,
                ) {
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
                PriceAlertTheme(
                    mode = effectiveMode,
                    uiStyle = settings.uiStyle,
                    customBackground = effectiveBackground,
                    customFilled = effectiveFilled,
                ) {
                    // NOTE: no try/catch here on purpose. The Compose compiler
                    // rejects "try catch around composable function invocations",
                    // so a composition failure cannot be caught at this level. The
                    // global handler in CrashReport persists it instead, and the
                    // next launch renders the trace above.
                    FullscreenChartHost { AppScaffold(appViewModel) }
                }
            }
        }
    }
}
