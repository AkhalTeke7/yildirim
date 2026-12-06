package com.pricealert.dossier.ui.theme

import android.content.res.Configuration
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.createComposeRule
import com.pricealert.dossier.ui.bento.BentoTileCard
import com.pricealert.dossier.ui.bento.BentoTone
import com.pricealert.dossier.ui.bento.bentoToneInk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PaletteContentColorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun lightAppKeepsItsInksWithSystemNightEnabled() {
        compose.setContent {
            val night = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            }
            CompositionLocalProvider(LocalConfiguration provides night) {
                for (skin in UiStyle.values()) {
                    PriceAlertTheme(ThemeMode.DAY, uiStyle = skin) {
                        assertEquals(Dossier.colors.bone, LocalContentColor.current)
                        assertEquals(Dossier.colors.onAccent, MaterialTheme.colorScheme.onSecondary)
                        assertEquals(Dossier.colors.onDanger, MaterialTheme.colorScheme.onError)
                        if (skin == UiStyle.BENTO) {
                            for (tone in listOf(BentoTone.LIME, BentoTone.NAVY)) {
                                BentoTileCard(tone = tone) {
                                    assertEquals(bentoToneInk(tone), LocalContentColor.current)
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }
}
