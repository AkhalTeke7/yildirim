package com.pricealert.dossier.ui.markets

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.ui.theme.PriceAlertTheme
import com.pricealert.dossier.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test

/** Run on API 30: compiling the Kotlin alone never loads the generated DEX on ART. */
class MarketCardVerifierTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bentoMarketsOpensAndReturnsFromFullscreen() {
        compose.setContent {
            PriceAlertTheme(ThemeMode.NIGHT) {
                FullscreenChartHost { BentoChartWorkspace(viewModel = viewModel()) }
            }
        }
        // Market metadata is local; this check doesn't need live candles or a login.
        val expand = compose.onNodeWithContentDescription("Open the chart full screen")
        expand.performClick()
        compose.onNodeWithContentDescription("Close the full screen chart").performClick()
        expand.assertExists()
    }
}
