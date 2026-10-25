package com.bilge.weather.widget

import android.content.Context
import android.widget.RemoteViews
import com.bilge.weather.R
import com.bilge.weather.WeatherApp
import com.bilge.weather.data.windDirection
import com.bilge.weather.model.Location
import com.bilge.weather.ui.weather.WeatherIconRenderer
import com.bilge.weather.ui.weather.weatherIconFor
import kotlin.math.roundToInt

/** Fetches the forecast and pushes it into every widget instance. */
object WeatherWidgetUpdater {

    suspend fun update(context: Context, ids: IntArray) {
        if (ids.isEmpty()) return

        val app = context.applicationContext as WeatherApp
        val repo = app.repository
        val last = repo.getLastLocation() ?: Location(
            name = context.getString(R.string.home_title),
            country = null,
            admin1 = null,
            lat = 35.6892,
            lon = 51.3890,
            timezone = "Asia/Tehran",
        )
        val data = try {
            repo.forecast(last.lat, last.lon, last.timezone ?: "Asia/Tehran").getOrNull()
        } catch (_: Exception) {
            null
        }

        val views = RemoteViews(context.packageName, R.layout.widget_weather)

        if (data == null) {
            views.setTextViewText(R.id.widgetCity, last.name)
            views.setTextViewText(R.id.widgetTemp, "—")
            views.setTextViewText(R.id.widgetCondition, context.getString(R.string.widget_no_data))
            views.setTextViewText(R.id.widgetWind, "")
            views.setTextViewText(R.id.widgetUpdated, "")
        } else {
            val c = data.current
            views.setTextViewText(R.id.widgetCity, data.location.name)
            views.setTextViewText(R.id.widgetTemp, "${c.temp.roundToInt()}°")
            views.setTextViewText(R.id.widgetCondition, c.conditionText)
            views.setTextViewText(
                R.id.widgetWind,
                "${windDirection(c.windDeg)} · ${c.windSpeed.roundToInt()} km/h"
            )
            views.setTextViewText(R.id.widgetUpdated, c.updatedAt)
            val iconPx = (36 * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
            views.setImageViewBitmap(
                R.id.widgetIcon,
                WeatherIconRenderer.createBitmap(weatherIconFor(c.conditionCode, c.isDay), iconPx),
            )
        }

        val mgr = android.appwidget.AppWidgetManager.getInstance(context)
        mgr.updateAppWidget(ids, views)
    }
}
