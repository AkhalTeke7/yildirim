package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

internal val LocalFullscreenPlot = staticCompositionLocalOf { false }

private class ChartLayer {
    val entry = mutableStateOf<State<@Composable () -> Unit>?>(null)
}
private val LocalChartLayer = staticCompositionLocalOf<ChartLayer> { error("Missing fullscreen chart host") }

/** The Activity content frame, outside the page's padding, scroll and cutout insets. */
@Composable
internal fun FullscreenChartHost(content: @Composable () -> Unit) {
    val layer = remember { ChartLayer() }
    CompositionLocalProvider(LocalChartLayer provides layer) {
        Box(Modifier.fillMaxSize()) {
            val entry = layer.entry.value
            // Keep the chart's route/replay alive, but don't paint another canvas behind it.
            Box(if (entry == null) Modifier.fillMaxSize() else Modifier.fillMaxSize()
                .drawWithContent { }.clearAndSetSemantics { }) { content() }
            if (entry != null) {
                // Hit-test the entire layer, including empty space around the controls.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { }) { entry.value.invoke() }
            }
        }
    }
}

@Composable
internal fun FullscreenChartLayer(content: @Composable () -> Unit) {
    val layer = LocalChartLayer.current
    // Keep route-scoped owners, theme, and density when rendering at the Activity root.
    val locals = currentCompositionLocalContext
    val entry = rememberUpdatedState<@Composable () -> Unit> {
        CompositionLocalProvider(locals) {
            CompositionLocalProvider(LocalFullscreenPlot provides true, content = content)
        }
    }
    DisposableEffect(layer) {
        layer.entry.value = entry
        onDispose { if (layer.entry.value === entry) layer.entry.value = null }
    }
}
