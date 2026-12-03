package com.pricealert.dossier.ui.bento

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether a Bento chart is currently filling the window.
 *
 * The full-screen chart is a `Dialog`, so it paints over whatever the document
 * still has underneath. That is deliberate — the shell is what the trader
 * returns to — but it means the document behind it must stop drawing the parts
 * that would otherwise peek out from under the dialog on a device whose window
 * animation, cutout padding or OEM shell lets a sliver through: the brand header
 * sat over the top-left corner of the reference landscape capture for exactly
 * that reason.
 *
 * One flag, written by the chart that opens the dialog and read by the shell
 * around it. It is process state rather than saved state: a trader cannot be
 * inside full screen on a cold start, and a value left at `true` would hide the
 * header on the next launch.
 */
object BentoChartHost {
    private val _fullscreen = MutableStateFlow(false)

    /** True while any Bento chart owns the window. */
    val fullscreen: StateFlow<Boolean> = _fullscreen

    fun setFullscreen(open: Boolean) {
        _fullscreen.value = open
    }
}

/**
 * The chart's own view of the flag.
 *
 * Returns the setter it must call when its full-screen state changes, and keeps
 * the flag false whenever the composable leaves the composition, so a route
 * change can never leave the document's chrome hidden behind a closed dialog.
 */
@Composable
fun BentoChartFullscreenReporter(): (Boolean) -> Unit {
    // Leaving the route — or the whole screen — drops the flag. Reading it from a
    // disposed composable would hide the header of the next destination.
    DisposableEffect(Unit) { onDispose { BentoChartHost.setFullscreen(false) } }
    return { open -> BentoChartHost.setFullscreen(open) }
}

/** Collects the flag for the shell that surrounds the chart's route. */
@Composable
fun rememberBentoChartFullscreen(): Boolean {
    var open by mutableStateOf(BentoChartHost.fullscreen.value)
    LaunchedEffect(Unit) { BentoChartHost.fullscreen.collect { open = it } }
    return open
}
