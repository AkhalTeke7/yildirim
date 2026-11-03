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
) {
    fun withColors(up: Long, down: Long) = copy(bodyUp = up, bodyDown = down, borderUp = up, borderDown = down, wickUp = up, wickDown = down)
    fun encode(): String = JSONObject()
        .put("bodyUp", bodyUp).put("bodyDown", bodyDown)
        .put("borderUp", borderUp).put("borderDown", borderDown)
        .put("wickUp", wickUp).put("wickDown", wickDown)
        .put("showBody", showBody).put("showBorder", showBorder).put("showWick", showWick)
        .put("previousClose", previousClose).toString()

    companion object {
        fun decode(raw: String?, up: Long = 0xFF0AB312, down: Long = 0xFF0F0F0F): CandleAppearance {
            val fallback = CandleAppearance(bodyUp = up, bodyDown = down)
            return runCatching {
                val o = JSONObject(raw ?: "{}")
                val bodyUp = o.optLong("bodyUp", up); val bodyDown = o.optLong("bodyDown", down)
                CandleAppearance(bodyUp, bodyDown, o.optLong("borderUp", bodyUp), o.optLong("borderDown", bodyDown),
                    o.optLong("wickUp", bodyUp), o.optLong("wickDown", bodyDown),
                    o.optBoolean("showBody", true), o.optBoolean("showBorder", true), o.optBoolean("showWick", true),
                    o.optBoolean("previousClose", false))
            }.getOrDefault(fallback)
        }
    }
}
