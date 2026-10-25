package com.bilge.weather.ui.weather

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Full-screen animated sky used behind the UI.
 *
 * The gradient and the particles follow the forecast for the selected hour or
 * day, so a rainy hour really does rain behind the glass content sheet.
 */
class WeatherBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var condition: WeatherIconCondition = WeatherIconCondition.SUNNY
        set(value) {
            if (field != value) {
                field = value
                skyShader = null
                if (height > 0) rebuildSkyShader(height)
                invalidate()
            }
        }

    var isDay: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                skyShader = null
                if (height > 0) rebuildSkyShader(height)
                invalidate()
            }
        }

    fun setWeather(condition: WeatherIconCondition, isDay: Boolean) {
        val changed = this.condition != condition || this.isDay != isDay
        this.condition = condition
        this.isDay = isDay
        if (changed) {
            skyShader = null
            if (height > 0) rebuildSkyShader(height)
            invalidate()
        }
    }

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var skyShader: Shader? = null
    private var skyHeight = 0
    private var glowShader: Shader? = null
    private var glowSize = 0
    private val moonPath = Path()
    private var moonSize = 0

    private val rainDrops = List(70) {
        RainDrop(
            x = Random.nextFloat(),
            phase = Random.nextFloat(),
            speed = 0.55f + Random.nextFloat() * 0.75f,
            length = 0.018f + Random.nextFloat() * 0.035f,
            alpha = 0.25f + Random.nextFloat() * 0.45f,
            width = 0.8f + Random.nextFloat() * 1.1f,
        )
    }

    private val snowFlakes = List(46) {
        SnowFlake(
            x = Random.nextFloat(),
            phase = Random.nextFloat(),
            speed = 0.10f + Random.nextFloat() * 0.14f,
            radius = 1.2f + Random.nextFloat() * 2.2f,
            sway = 6f + Random.nextFloat() * 14f,
            alpha = 0.35f + Random.nextFloat() * 0.5f,
        )
    }

    private val stars = List(42) {
        Star(
            x = Random.nextFloat(),
            y = Random.nextFloat() * 0.45f,
            radius = 0.6f + Random.nextFloat() * 1.4f,
            phase = Random.nextFloat(),
        )
    }

    private val clouds = listOf(
        CloudSpec(0.02f, 0.18f, 0.62f, 0.006f, 0.50f),
        CloudSpec(0.55f, 0.27f, 0.48f, 0.010f, 0.38f),
        CloudSpec(0.30f, 0.09f, 0.38f, 0.014f, 0.30f),
        CloudSpec(0.78f, 0.12f, 0.34f, 0.008f, 0.26f),
    )

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { invalidate() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isAttachedToWindow && visibility == VISIBLE) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow) {
            if (!animator.isStarted) animator.start()
        } else if (animator.isStarted) {
            animator.cancel()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        if (h != skyHeight || skyShader == null) {
            skyHeight = h
            rebuildSkyShader(h)
        }
        val glow = (w * 0.34f).toInt()
        if (glow != glowSize || glowShader == null) {
            glowSize = glow
            glowShader = RadialGradient(
                w * 0.74f,
                h * 0.16f,
                glow.toFloat(),
                intArrayOf(
                    Color.argb(120, 255, 225, 150),
                    Color.argb(40, 255, 205, 110),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        val moon = (w * 0.10f).toInt().coerceAtLeast(1)
        if (moon != moonSize || moonPath.isEmpty) {
            moonSize = moon
            buildMoon(w.toFloat(), h.toFloat())
        }
    }

    private fun buildMoon(w: Float, h: Float) {
        val cx = w * 0.74f
        val cy = h * 0.16f
        val r = w * 0.085f
        val outer = Path().apply {
            addOval(RectF(cx - r, cy - r, cx + r, cy + r), Path.Direction.CW)
        }
        val cut = Path().apply {
            addOval(
                RectF(cx - r * 0.45f, cy - r * 1.15f, cx + r * 1.55f, cy + r * 0.85f),
                Path.Direction.CW,
            )
        }
        moonPath.reset()
        moonPath.op(outer, cut, Path.Op.DIFFERENCE)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val t = SystemClock.uptimeMillis() / 1000f

        fill.shader = skyShader
        fill.alpha = 255
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.shader = null

        val night = !isDay
        val condition = condition

        if (condition == WeatherIconCondition.SUNNY ||
            condition == WeatherIconCondition.PARTLY_CLOUDY
        ) {
            if (night) drawMoonAndStars(canvas, w, h, t) else drawSun(canvas, w, h, t)
        } else if (condition == WeatherIconCondition.CLEAR_NIGHT) {
            drawMoonAndStars(canvas, w, h, t)
        }

        when (condition) {
            WeatherIconCondition.SUNNY, WeatherIconCondition.CLEAR_NIGHT -> Unit

            WeatherIconCondition.PARTLY_CLOUDY -> {
                drawClouds(canvas, w, h, t, 0.55f)
            }

            WeatherIconCondition.CLOUDY -> drawClouds(canvas, w, h, t, 0.9f)

            WeatherIconCondition.RAIN -> {
                drawClouds(canvas, w, h, t, 0.85f)
                drawRain(canvas, w, h, t, heavy = false)
            }

            WeatherIconCondition.THUNDERSTORM -> {
                drawClouds(canvas, w, h, t, 1f, stormy = true)
                drawRain(canvas, w, h, t, heavy = true)
                drawLightning(canvas, w, h, t)
            }

            WeatherIconCondition.SNOW -> {
                drawClouds(canvas, w, h, t, 0.7f)
                drawSnow(canvas, w, h, t)
            }

            WeatherIconCondition.FOG -> {
                drawClouds(canvas, w, h, t, 0.4f)
                drawFog(canvas, w, h, t)
            }

            WeatherIconCondition.WIND -> drawWind(canvas, w, h, t)
        }
    }

    // ── sky ──────────────────────────────────────────────────────────────

    private fun rebuildSkyShader(h: Int) {
        val (top, bottom) = palette()
        skyShader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            top, bottom,
            Shader.TileMode.CLAMP,
        )
    }

    private fun palette(): Pair<Int, Int> {
        val night = !isDay
        return when (condition) {
            WeatherIconCondition.SUNNY ->
                if (night) 0xFF0B1B33.toInt() to 0xFF243B5A.toInt()
                else 0xFF2E7BD6.toInt() to 0xFF7EC8F2.toInt()

            WeatherIconCondition.CLEAR_NIGHT -> 0xFF0B1B33.toInt() to 0xFF243B5A.toInt()

            WeatherIconCondition.PARTLY_CLOUDY ->
                if (night) 0xFF11213A.toInt() to 0xFF2C4463.toInt()
                else 0xFF2F7FCF.toInt() to 0xFF8FC7E8.toInt()

            WeatherIconCondition.CLOUDY ->
                if (night) 0xFF1B2633.toInt() to 0xFF344559.toInt()
                else 0xFF5C7080.toInt() to 0xFF9AA9B5.toInt()

            WeatherIconCondition.RAIN ->
                if (night) 0xFF141F2C.toInt() to 0xFF2C3D4E.toInt()
                else 0xFF3C5468.toInt() to 0xFF6D8397.toInt()

            WeatherIconCondition.THUNDERSTORM ->
                if (night) 0xFF0E1520.toInt() to 0xFF232E42.toInt()
                else 0xFF2A3345.toInt() to 0xFF4A5A72.toInt()

            WeatherIconCondition.SNOW ->
                if (night) 0xFF1C2A3A.toInt() to 0xFF3D5169.toInt()
                else 0xFF8199B3.toInt() to 0xFFC9D9E6.toInt()

            WeatherIconCondition.FOG ->
                if (night) 0xFF232C35.toInt() to 0xFF43505C.toInt()
                else 0xFF7C8A96.toInt() to 0xFFB4BEC6.toInt()

            WeatherIconCondition.WIND ->
                if (night) 0xFF122A38.toInt() to 0xFF2C4E5E.toInt()
                else 0xFF35789C.toInt() to 0xFF8FC8DA.toInt()
        }
    }

    // ── sun / moon ───────────────────────────────────────────────────────

    private fun drawSun(canvas: Canvas, w: Float, h: Float, t: Float) {
        val cx = w * 0.74f
        val cy = h * 0.16f
        val pulse = 0.96f + 0.04f * sin(t * 0.9f)

        fill.shader = glowShader
        fill.alpha = 255
        canvas.drawCircle(cx, cy, w * 0.34f * pulse, fill)
        fill.shader = null

        fill.color = Color.argb(235, 255, 223, 140)
        canvas.drawCircle(cx, cy, w * 0.075f * pulse, fill)
    }

    private fun drawMoonAndStars(canvas: Canvas, w: Float, h: Float, t: Float) {
        stars.forEach { star ->
            val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.4f + star.phase * 6.28f))
            fill.color = Color.argb((200 * twinkle).toInt(), 255, 248, 225)
            canvas.drawCircle(star.x * w, star.y * h, star.radius * density, fill)
        }

        val cx = w * 0.74f
        val cy = h * 0.16f
        val r = w * 0.085f
        val save = canvas.save()
        canvas.rotate(-14f, cx, cy)

        fill.color = Color.argb(50, 255, 243, 196)
        canvas.drawCircle(cx, cy, r * 1.7f, fill)

        fill.color = 0xFFFFF3C4.toInt()
        canvas.drawPath(moonPath, fill)

        canvas.restoreToCount(save)
    }

    // ── clouds ───────────────────────────────────────────────────────────

    private fun drawClouds(canvas: Canvas, w: Float, h: Float, t: Float, strength: Float, stormy: Boolean = false) {
        val color = if (stormy) Color.argb(255, 90, 102, 120) else Color.argb(255, 245, 249, 255)
        clouds.forEach { cloud ->
            val travel = (cloud.x + t * cloud.speed) % 1.5f - 0.25f
            val cx = travel * w
            val cy = cloud.y * h
            val size = w * cloud.w
            drawCloudBlob(canvas, cx, cy, size, cloud.alpha * strength, color)
        }
    }

    private fun drawCloudBlob(canvas: Canvas, cx: Float, cy: Float, size: Float, alpha: Float, rgb: Int) {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val r = Color.red(rgb)
        val g = Color.green(rgb)
        val b = Color.blue(rgb)
        fill.color = Color.argb(a, r, g, b)
        canvas.drawCircle(cx - size * 0.20f, cy + size * 0.04f, size * 0.20f, fill)
        canvas.drawCircle(cx, cy - size * 0.02f, size * 0.27f, fill)
        canvas.drawCircle(cx + size * 0.23f, cy + size * 0.06f, size * 0.18f, fill)
        canvas.drawRoundRect(
            cx - size * 0.30f, cy + size * 0.02f,
            cx + size * 0.32f, cy + size * 0.22f,
            size * 0.10f, size * 0.10f, fill,
        )
    }

    // ── rain / snow / fog / wind ─────────────────────────────────────────

    private fun drawRain(canvas: Canvas, w: Float, h: Float, t: Float, heavy: Boolean) {
        val count = if (heavy) rainDrops.size else rainDrops.size - 16
        line.color = Color.argb(200, 190, 222, 255)
        rainDrops.take(count).forEach { drop ->
            val speed = if (heavy) drop.speed * 1.35f else drop.speed
            val progress = (drop.phase + t * speed * 0.42f) % 1.15f - 0.1f
            val x = drop.x * w + progress * w * 0.02f
            val y = progress * h
            val len = drop.length * h
            line.strokeWidth = drop.width * density
            line.color = Color.argb((drop.alpha * 255).toInt(), 200, 226, 255)
            canvas.drawLine(x + len * 0.18f, y - len, x, y, line)
        }
    }

    private fun drawSnow(canvas: Canvas, w: Float, h: Float, t: Float) {
        fill.color = Color.WHITE
        snowFlakes.forEach { flake ->
            val progress = (flake.phase + t * flake.speed * 0.35f) % 1.1f - 0.05f
            val y = progress * h
            val x = flake.x * w + sin((t * 0.35f + flake.phase) * 6.28f) * flake.sway * density
            fill.color = Color.argb((flake.alpha * 255).toInt(), 255, 255, 255)
            canvas.drawCircle(x, y, flake.radius * density, fill)
        }
    }

    private fun drawFog(canvas: Canvas, w: Float, h: Float, t: Float) {
        val bands = listOf(0.20f to 0.55f, 0.27f to 0.40f, 0.34f to 0.30f)
        bands.forEachIndexed { i, (yFrac, alpha) ->
            val drift = sin(t * 0.25f + i * 1.7f) * w * 0.08f
            line.color = Color.argb((alpha * 255).toInt(), 235, 241, 246)
            line.strokeWidth = 16f * density
            canvas.drawLine(-w * 0.2f + drift, yFrac * h, w * 1.2f + drift, yFrac * h, line)
        }
    }

    private fun drawWind(canvas: Canvas, w: Float, h: Float, t: Float) {
        val paths = windPaths
        val phases = listOf(0f, 26f, 52f)
        paths.forEachIndexed { i, base ->
            line.color = Color.argb(90, 230, 246, 255)
            line.strokeWidth = 3f * density
            line.pathEffect = DashPathEffect(
                floatArrayOf(40f * density, 26f * density),
                -(t * 90f + phases[i]) * density,
            )
            val save = canvas.save()
            canvas.translate(0f, i * h * 0.08f)
            val scaled = Path(base)
            scaled.transform(android.graphics.Matrix().apply {
                setScale(w / 300f, w / 300f)
            })
            canvas.drawPath(scaled, line)
            canvas.restoreToCount(save)
        }
        line.pathEffect = null
    }

    private fun drawLightning(canvas: Canvas, w: Float, h: Float, t: Float) {
        val p = (t % 7f) / 7f
        val flash = when {
            p < 0.03f -> 1f
            p < 0.06f -> 0.15f
            p < 0.09f -> 0.75f
            p < 0.16f -> 0.75f - (p - 0.09f) / 0.07f
            else -> 0f
        }
        if (flash <= 0f) return
        fill.color = Color.argb((flash * 60).toInt(), 255, 255, 255)
        canvas.drawRect(0f, 0f, w, h, fill)
    }

    // ── data ─────────────────────────────────────────────────────────────

    private data class RainDrop(
        val x: Float,
        val phase: Float,
        val speed: Float,
        val length: Float,
        val alpha: Float,
        val width: Float,
    )

    private data class SnowFlake(
        val x: Float,
        val phase: Float,
        val speed: Float,
        val radius: Float,
        val sway: Float,
        val alpha: Float,
    )

    private data class Star(
        val x: Float,
        val y: Float,
        val radius: Float,
        val phase: Float,
    )

    private data class CloudSpec(
        val x: Float,
        val y: Float,
        val w: Float,
        val speed: Float,
        val alpha: Float,
    )

    private val windPaths: List<Path> = listOf(
        Path().apply {
            moveTo(10f, 30f)
            cubicTo(120f, 18f, 210f, 55f, 300f, 30f)
        },
        Path().apply {
            moveTo(0f, 50f)
            cubicTo(100f, 62f, 190f, 26f, 300f, 46f)
        },
        Path().apply {
            moveTo(18f, 70f)
            cubicTo(120f, 58f, 200f, 84f, 296f, 64f)
        },
    )
}
