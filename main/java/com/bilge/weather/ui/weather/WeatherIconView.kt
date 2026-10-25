package com.bilge.weather.ui.weather

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.bilge.weather.R
import kotlin.math.min

/**
 * Draws a weather icon using [WeatherIconRenderer].
 *
 * The same view is used in the hero card (animated) and in the hourly/daily
 * rows (static). The animation only runs while the view is attached, visible
 * and [animated] is true, so scrolling lists stay cheap.
 */
class WeatherIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var condition: WeatherIconCondition = WeatherIconCondition.SUNNY
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var animated: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                syncAnimation()
            }
        }

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { invalidate() }
    }

    init {
        attrs?.let {
            val a = context.obtainStyledAttributes(it, R.styleable.WeatherIconView)
            animated = a.getBoolean(R.styleable.WeatherIconView_weatherAnimated, false)
            a.recycle()
        }
    }

    fun setCondition(condition: WeatherIconCondition, animated: Boolean = this.animated) {
        this.condition = condition
        this.animated = animated
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val save = canvas.save()
        canvas.translate((width - size) / 2f, (height - size) / 2f)
        WeatherIconRenderer.draw(
            canvas = canvas,
            sizePx = size,
            condition = condition,
            timeMs = if (animated) SystemClock.uptimeMillis() else 0L,
            animated = animated,
        )
        canvas.restoreToCount(save)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimation()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnimation()
    }

    private fun syncAnimation() {
        val shouldRun = animated && isAttachedToWindow && visibility == VISIBLE &&
            windowVisibility == VISIBLE
        if (shouldRun) {
            if (!animator.isStarted) animator.start()
        } else if (animator.isStarted) {
            animator.cancel()
        }
    }
}
