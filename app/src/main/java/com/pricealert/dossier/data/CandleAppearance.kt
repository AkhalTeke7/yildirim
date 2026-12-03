package com.pricealert.dossier.data

import org.json.JSONObject

/** Independent candle parts; missing legacy fields inherit the saved body colours. */
data class CandleAppearance(
    val bodyUp: Long = 0xFF0AB312,
    val bodyDown: Long = 0xFF0F0F0F,
    val borderUp: Long = bodyUp,
    val borderDown: Long = bodyDown,
    val wickUp: Long = bodyUp,
    val wickDown: Long = bodyDown,
    val showBody: Boolean = true,
    val showBorder: Boolean = true,
    val showWick: Boolean = true,
    val previousClose: Boolean = false,
    /**
     * True once the trader picked the candles themselves — a preset, a swatch or
     * two literal colours.
     *
     * It is the one thing the six colour fields cannot say on their own: a fresh
     * install and a trader who deliberately chose Ink both end up on
     * `#0AB312` / `#0F0F0F`, and Bento's automatic lime/rose pair may only stand
     * in for the first of them. Persisted with the rest of the appearance, and
     * absent (false) in every payload written before it existed, which is exactly
     * the "nothing chosen yet" case it distinguishes.
     */
    val custom: Boolean = false,
) {
    fun withColors(up: Long, down: Long) = copy(bodyUp = up, bodyDown = down, borderUp = up, borderDown = down, wickUp = up, wickDown = down)
    fun encode(): String = JSONObject()
        .put("bodyUp", bodyUp).put("bodyDown", bodyDown)
        .put("borderUp", borderUp).put("borderDown", borderDown)
        .put("wickUp", wickUp).put("wickDown", wickDown)
        .put("showBody", showBody).put("showBorder", showBorder).put("showWick", showWick)
        .put("previousClose", previousClose)
        .put("custom", custom).toString()

    companion object {
        fun decode(raw: String?, up: Long = 0xFF0AB312, down: Long = 0xFF0F0F0F): CandleAppearance {
            val fallback = CandleAppearance(bodyUp = up, bodyDown = down)
            return runCatching {
                val o = JSONObject(raw ?: "{}")
                val bodyUp = o.optLong("bodyUp", up); val bodyDown = o.optLong("bodyDown", down)
                CandleAppearance(bodyUp, bodyDown, o.optLong("borderUp", bodyUp), o.optLong("borderDown", bodyDown),
                    o.optLong("wickUp", bodyUp), o.optLong("wickDown", bodyDown),
                    o.optBoolean("showBody", true), o.optBoolean("showBorder", true), o.optBoolean("showWick", true),
                    o.optBoolean("previousClose", false), o.optBoolean("custom", false))
            }.getOrDefault(fallback)
        }
    }
}
