package com.bilge.weather.ui.weather

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Canvas port of the Compose weather icons (WeatherIcons.kt).
 *
 * Everything is drawn in a 100 x 100 coordinate space and scaled to the target
 * size, so the same renderer works for the animated hero, the list rows and the
 * home-screen widget (rendered to a Bitmap).
 */
enum class WeatherIconCondition {
    SUNNY, CLEAR_NIGHT, PARTLY_CLOUDY, CLOUDY, RAIN, THUNDERSTORM, SNOW, FOG, WIND
}

/** WMO weather code + day/night -> drawing condition. */
fun weatherIconFor(code: Int, isDay: Boolean): WeatherIconCondition = when (code) {
    0 -> if (isDay) WeatherIconCondition.SUNNY else WeatherIconCondition.CLEAR_NIGHT
    1, 2 -> if (isDay) WeatherIconCondition.PARTLY_CLOUDY else WeatherIconCondition.CLEAR_NIGHT
    3 -> WeatherIconCondition.CLOUDY
    45, 48 -> WeatherIconCondition.FOG
    in 51..67, in 80..82 -> WeatherIconCondition.RAIN
    in 71..77, in 85..86 -> WeatherIconCondition.SNOW
    in 95..99 -> WeatherIconCondition.THUNDERSTORM
    771, 781 -> WeatherIconCondition.WIND
    else -> WeatherIconCondition.CLOUDY
}

object WeatherIconRenderer {

    private const val TAU = 6.2831855f
    private const val GOLDEN = 0.618034f

    private const val SUN = 0xFFFFC53D.toInt()
    private const val SUN_CORE = 0xFFFFE08A.toInt()
    private const val SUN_GLOW = 0xFFFFB300.toInt()
    private const val MOON = 0xFFFFF3C4.toInt()
    private const val STAR = 0xFFFFF8E1.toInt()
    private const val CLOUD_LIGHT = 0xFFF4F7FA.toInt()
    private const val CLOUD_MID = 0xFFC9D4E0.toInt()
    private const val STORM_CLOUD = 0xFF6B7789.toInt()
    private const val RAIN = 0xFF4FA3F7.toInt()
    private const val SNOW = 0xFFB9E2FF.toInt()
    private const val BOLT = 0xFFFFD43B.toInt()
    private const val FOG = 0xFFB0BCCB.toInt()
    private const val WIND = 0xFF8CC4EE.toInt()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val moonPath: Path by lazy {
        val outer = Path().apply { addOval(RectF(34f, 42f, 82f, 90f), Path.Direction.CW) }
        val cut = Path().apply { addOval(RectF(48f, 35f, 88f, 75f), Path.Direction.CW) }
        Path().apply { op(outer, cut, Path.Op.DIFFERENCE) }
    }

    private val boltPath: Path by lazy {
        Path().apply {
            moveTo(56f, 46f)
            lineTo(40f, 70f)
            lineTo(51f, 70f)
            lineTo(44f, 94f)
            lineTo(68f, 62f)
            lineTo(57f, 62f)
            lineTo(64f, 46f)
            close()
        }
    }

    private val stars = listOf(
        floatArrayOf(76f, 24f, 5f, 0.0f),
        floatArrayOf(26f, 26f, 4f, 0.35f),
        floatArrayOf(82f, 62f, 3.5f, 0.7f),
    )

    private val windPaths: List<Path> by lazy {
        listOf(
            Path().apply {
                moveTo(12f, 40f); lineTo(60f, 40f); cubicTo(78f, 40f, 80f, 20f, 64f, 20f)
            },
            Path().apply {
                moveTo(20f, 56f); lineTo(76f, 56f); cubicTo(92f, 56f, 92f, 76f, 76f, 76f)
            },
            Path().apply {
                moveTo(12f, 72f); lineTo(50f, 72f); cubicTo(64f, 72f, 66f, 88f, 54f, 88f)
            },
        )
    }

    private val windDashes = listOf(
        floatArrayOf(30f, 12f, 0f),
        floatArrayOf(36f, 10f, 17f),
        floatArrayOf(24f, 12f, 31f),
    )

    fun draw(
        canvas: Canvas,
        sizePx: Float,
        condition: WeatherIconCondition,
        timeMs: Long,
        animated: Boolean,
    ) {
        if (sizePx <= 0f) return
        val save = canvas.save()
        val unit = sizePx / 100f
        canvas.scale(unit, unit)

        val spin = loop(timeMs, 14_000, animated)
        val pulse = loop(timeMs, 2_400, animated, reverse = true, smooth = true)
        val drift = loop(timeMs, 3_600, animated, reverse = true, smooth = true)
        val slowDrift = loop(timeMs, 4_200, animated, reverse = true, smooth = true)
        val snowDrift = loop(timeMs, 3_600, animated, reverse = true, smooth = true)
        val fall = loop(timeMs, 1_100, animated)
        val heavyFall = loop(timeMs, 700, animated)
        val stormCycle = loop(timeMs, 2_400, animated, still = 0.05f)
        val snowFall = loop(timeMs, 3_400, animated)
        val fogDrift = loop(timeMs, 4_000, animated)
        val windFlow = loop(timeMs, 1_400, animated)
        val twinkle = loop(timeMs, 2_600, animated)
        val rock = loop(timeMs, 4_200, animated, reverse = true, smooth = true)

        when (condition) {
            WeatherIconCondition.SUNNY -> drawSun(canvas, 50f, 50f, 18f, spin * 360f, pulse)

            WeatherIconCondition.CLEAR_NIGHT -> {
                fill.color = alpha(MOON, 0.12f + 0.06f * rock)
                canvas.drawCircle(46f, 54f, 40f, fill)
                val s = canvas.save()
                canvas.rotate((rock - 0.5f) * 10f, 46f, 54f)
                fill.color = MOON
                canvas.drawPath(moonPath, fill)
                canvas.restoreToCount(s)
                stars.forEach { star ->
                    val t = sin(TAU * (twinkle + star[3])) * 0.5f + 0.5f
                    drawSparkle(
                        canvas,
                        star[0],
                        star[1],
                        star[2] * (0.6f + 0.4f * t),
                        alpha(STAR, 0.3f + 0.7f * t),
                    )
                }
            }

            WeatherIconCondition.PARTLY_CLOUDY -> {
                drawSun(canvas, 38f, 38f, 15f, spin * 360f, pulse)
                drawCloud(canvas, 20f + (drift - 0.5f) * 6f, 38f, 66f, CLOUD_LIGHT)
            }

            WeatherIconCondition.CLOUDY -> {
                val d = slowDrift - 0.5f
                drawCloud(canvas, 38f - d * 6f, 20f, 52f, CLOUD_MID)
                drawCloud(canvas, 10f + d * 8f, 34f, 72f, CLOUD_LIGHT)
            }

            WeatherIconCondition.RAIN -> {
                drawRainDrops(canvas, fall, 6, 54f, 40f, 22f, 80f, RAIN, 9f, 3.2f)
                drawCloud(canvas, 14f + (drift - 0.5f) * 4f, 14f, 72f, CLOUD_MID)
            }

            WeatherIconCondition.THUNDERSTORM -> {
                val p = stormCycle
                val flash = when {
                    p < 0.06f -> 1f
                    p < 0.12f -> 0.2f
                    p < 0.20f -> 1f
                    p < 0.35f -> 1f - (p - 0.20f) / 0.15f
                    else -> 0f
                }
                fill.color = alpha(BOLT, flash * 0.22f)
                canvas.drawCircle(50f, 56f, 46f, fill)
                drawRainDrops(canvas, heavyFall, 5, 54f, 38f, 20f, 82f, RAIN, 9f, 3.2f)
                drawCloud(canvas, 14f, 12f, 72f, blend(STORM_CLOUD, CLOUD_LIGHT, flash * 0.55f))
                fill.color = alpha(BOLT, 0.25f + 0.75f * flash)
                canvas.drawPath(boltPath, fill)
            }

            WeatherIconCondition.SNOW -> {
                val count = 6
                for (i in 0 until count) {
                    val t = (snowFall + (i * GOLDEN) % 1f) % 1f
                    val baseX = 22f + (80f - 22f) * (i + 0.5f) / count
                    val x = baseX + sin((t * 2f + i * 0.37f) * TAU) * 3.2f
                    val y = 56f + t * 38f
                    val a = (t / 0.15f).coerceAtMost(1f) * ((1f - t) / 0.2f).coerceAtMost(1f)
                    drawSnowflake(canvas, x, y, 3.6f, t * 180f, alpha(SNOW, a))
                }
                drawCloud(canvas, 14f + (snowDrift - 0.5f) * 4f, 14f, 72f, CLOUD_MID)
            }

            WeatherIconCondition.FOG -> {
                drawCloud(canvas, 14f + (drift - 0.5f) * 4f, 12f, 72f, CLOUD_MID)
                val bands = listOf(
                    floatArrayOf(22f, 80f, 66f),
                    floatArrayOf(30f, 86f, 77f),
                    floatArrayOf(20f, 70f, 88f),
                )
                bands.forEachIndexed { i, b ->
                    val s = sin(TAU * (fogDrift + i * 0.33f))
                    val dx = s * 6f
                    stroke.color = alpha(FOG, 0.65f + 0.35f * (s * 0.5f + 0.5f))
                    stroke.strokeWidth = 5.5f
                    canvas.drawLine(b[0] + dx, b[2], b[1] + dx, b[2], stroke)
                }
            }

            WeatherIconCondition.WIND -> {
                windPaths.forEachIndexed { i, path ->
                    val on = windDashes[i][0]
                    val off = windDashes[i][1]
                    val phase = -(windFlow * (on + off)) - windDashes[i][2]
                    stroke.color = WIND
                    stroke.strokeWidth = 4.5f
                    stroke.pathEffect = DashPathEffect(floatArrayOf(on, off), phase)
                    canvas.drawPath(path, stroke)
                }
                stroke.pathEffect = null
            }
        }

        canvas.restoreToCount(save)
    }

    /** Static bitmap for RemoteViews (home-screen widget). */
    fun createBitmap(condition: WeatherIconCondition, sizePx: Int): Bitmap {
        val size = sizePx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        draw(canvas, size.toFloat(), condition, 0L, animated = false)
        return bitmap
    }

    // ── drawing primitives (100 x 100 space) ──────────────────────────────

    private fun drawCloud(canvas: Canvas, x: Float, y: Float, w: Float, color: Int) {
        val h = w * 0.6f
        fill.color = color
        fill.shader = null
        canvas.drawCircle(x + w * 0.28f, y + h * 0.62f, h * 0.38f, fill)
        canvas.drawCircle(x + w * 0.52f, y + h * 0.45f, h * 0.50f, fill)
        canvas.drawCircle(x + w * 0.76f, y + h * 0.66f, h * 0.34f, fill)
        canvas.drawRoundRect(
            x + w * 0.12f,
            y + h * 0.62f,
            x + w * 0.88f,
            y + h,
            h * 0.19f,
            h * 0.19f,
            fill,
        )
    }

    private fun drawSun(canvas: Canvas, cx: Float, cy: Float, radius: Float, rotationDeg: Float, pulse: Float) {
        fill.shader = null
        fill.color = alpha(SUN_GLOW, 0.22f)
        canvas.drawCircle(cx, cy, radius * (1.55f + 0.3f * pulse), fill)

        val save = canvas.save()
        canvas.rotate(rotationDeg, cx, cy)
        stroke.color = SUN
        stroke.strokeWidth = radius * 0.24f
        stroke.pathEffect = null
        for (i in 0 until 8) {
            val a = i * (TAU / 8f)
            val inner = radius * 1.38f
            val outer = inner + radius * (if (i % 2 == 0) 0.62f else 0.40f)
            canvas.drawLine(
                cx + cos(a) * inner,
                cy + sin(a) * inner,
                cx + cos(a) * outer,
                cy + sin(a) * outer,
                stroke,
            )
        }
        canvas.restoreToCount(save)

        fill.shader = RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(SUN_CORE, SUN),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius, fill)
        fill.shader = null
    }

    private fun drawRainDrops(
        canvas: Canvas,
        progress: Float,
        count: Int,
        top: Float,
        travel: Float,
        left: Float,
        right: Float,
        color: Int,
        length: Float,
        strokeWidth: Float,
        slant: Float = 0.2f,
    ) {
        stroke.strokeWidth = strokeWidth
        stroke.pathEffect = null
        for (i in 0 until count) {
            val t = (progress + (i * GOLDEN) % 1f) % 1f
            val baseX = left + (right - left) * (i + 0.5f) / count
            val x = baseX - t * travel * slant
            val y = top + t * travel
            val a = (t / 0.15f).coerceAtMost(1f) * ((1f - t) / 0.2f).coerceAtMost(1f)
            stroke.color = alpha(color, a)
            canvas.drawLine(x + slant * length, y - length, x, y, stroke)
        }
    }

    private fun drawSnowflake(canvas: Canvas, cx: Float, cy: Float, r: Float, rotationDeg: Float, color: Int) {
        val save = canvas.save()
        canvas.rotate(rotationDeg, cx, cy)
        stroke.color = color
        stroke.strokeWidth = r * 0.45f
        stroke.pathEffect = null
        for (i in 0 until 3) {
            val a = i * (TAU / 6f)
            val dx = cos(a) * r
            val dy = sin(a) * r
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, stroke)
        }
        canvas.restoreToCount(save)
    }

    private fun drawSparkle(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        stroke.color = color
        stroke.strokeWidth = r * 0.35f
        stroke.pathEffect = null
        canvas.drawLine(cx - r, cy, cx + r, cy, stroke)
        canvas.drawLine(cx, cy - r, cx, cy + r, stroke)
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private fun loop(
        timeMs: Long,
        durationMs: Int,
        animated: Boolean,
        still: Float = 0.3f,
        reverse: Boolean = false,
        smooth: Boolean = false,
    ): Float {
        if (!animated) return still
        var f = ((timeMs % durationMs).toFloat()) / durationMs
        if (reverse) f = 1f - abs(2f * f - 1f)
        if (smooth) f = f * f * (3f - 2f * f)
        return f
    }

    private fun alpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun blend(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * f).toInt()
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * f).toInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * f).toInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f).toInt()
        return Color.argb(a, r, g, b)
    }
}
