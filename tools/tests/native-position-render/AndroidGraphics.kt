package android.graphics

/** Minimal color parser for compiling the position renderer outside Android. */
object Color {
    fun parseColor(value: String): Int {
        val hex = value.removePrefix("#")
        val parsed = hex.toLong(16)
        return (if (hex.length == 6) parsed or 0xff000000L else parsed).toInt()
    }
}
