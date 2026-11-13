package androidx.compose.ui.graphics

// Minimal sRGB carrier for the contrast helpers. Compose's real lerp uses a
// different colour space; this checks the contrast contract, not pixel colours.
data class Color(val red: Float, val green: Float, val blue: Float) {
    companion object {
        val Black = Color(0f, 0f, 0f)
        val White = Color(1f, 1f, 1f)
    }
}

fun lerp(start: Color, stop: Color, fraction: Float) = Color(
    start.red + (stop.red - start.red) * fraction,
    start.green + (stop.green - start.green) * fraction,
    start.blue + (stop.blue - start.blue) * fraction,
)
