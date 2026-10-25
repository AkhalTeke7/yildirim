package com.bilge.weather.data

import com.bilge.weather.model.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

/** نقشهٔ کدهای هواشناسی WMO → متن فارسی / تگ وضعیت برای انیمیشن background. */
private val CODES: Map<Int, Condition> = mapOf(
    0 to Condition("صاف", "clear"),
    1 to Condition("کمی ابری", "clear"),
    2 to Condition("کمی ابری", "clouds"),
    3 to Condition("ابری", "clouds"),
    45 to Condition("مه‌آلود", "fog"),
    48 to Condition("مه یخ‌زده", "fog"),
    51 to Condition("باران سبک", "rain"),
    53 to Condition("باران معتدل", "rain"),
    55 to Condition("باران شدید", "rain"),
    56 to Condition("باران یخی", "sleet"),
    57 to Condition("باران یخی شدید", "sleet"),
    61 to Condition("باران", "rain"),
    63 to Condition("باران", "rain"),
    65 to Condition("باران شدید", "rain"),
    66 to Condition("باران و برف مخلوط", "sleet"),
    67 to Condition("باران و برف شدید", "sleet"),
    71 to Condition("برف ریز", "snow"),
    73 to Condition("برف", "snow"),
    75 to Condition("برف شدید", "snow"),
    77 to Condition("دانه برف", "snow"),
    80 to Condition("رگبار", "rain"),
    81 to Condition("رگبار شدید", "rain"),
    82 to Condition("باران بسیار شدید", "rain"),
    85 to Condition("رگبار برف", "snow"),
    86 to Condition("رگبار شدید برف", "snow"),
    95 to Condition("رعد و برق", "storm"),
    96 to Condition("رعد و برق با برف", "storm"),
    99 to Condition("رعد و برق شدید", "storm"),
)

data class Condition(val fa: String, val tag: String)

private object Df {
    val time = SimpleDateFormat("HH:mm", Locale("fa", "IR"))
    val weekday = SimpleDateFormat("EEEE", Locale("fa", "IR"))
    val monthDay = SimpleDateFormat("dd MMM", Locale("fa", "IR"))
    val dayParser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
}

/** جهت باد ۱۶ Sectionی ترکی (ترك جهت هوا) + فارسی در پرانتز. */
fun windDirection(deg: Float): String {
    val dirs = listOf(
        "شمال", "شمال شرقی", "شرق", "جنوب شرقی",
        "جنوب", "جنوب غربی", "غرب", "شمال غربی",
    )
    val d = ((((deg.toInt() % 360) + 360) % 360 + 22) / 45) % 8
    return dirs[d]
}

fun weatherCondition(code: Int): Condition = CODES[code] ?: Condition("نامشخص", "clear")

object WeatherMapper {
    fun fromOpenMeteo(location: Location, resp: WeatherResponse): WeatherData {
        val c = resp.current
        val current = Current(
            temp = c.temperature_2m,
            feelsLike = c.apparent_temperature,
            conditionCode = c.weather_code,
            conditionText = weatherCondition(c.weather_code).fa,
            humidity = c.relative_humidity_2m,
            pressure = c.pressure_msl,
            windSpeed = c.wind_speed_10m,
            windDeg = c.wind_direction_10m,
            windGust = c.wind_gusts_10m,
            uv = c.uv_index,
            cloudCover = c.cloud_cover,
            precip = c.precipitation,
            isDay = c.is_day == 1,
            updatedAt = resp.current.time.substringAfter("T"),
        )
        val currentHour = resp.current.time.substringBefore(":")
        val startIndex = resp.hourly.time
            .indexOfFirst { it.substringBefore(":") == currentHour }
            .coerceAtLeast(0)
        val hourly = resp.hourly.time.indices.drop(startIndex).take(24).map { i ->
            HourForecast(
                time = resp.hourly.time[i].substringAfterLast("T"),
                temp = resp.hourly.temperature_2m[i],
                conditionCode = resp.hourly.weather_code[i],
                pop = resp.hourly.precipitation_probability[i],
                isDay = resp.hourly.is_day[i] == 1,
            )
        }
        val daily = resp.daily.time.indices.map { i ->
            val parsed = try {
                Df.dayParser.parse(resp.daily.time[i])
            } catch (_: Exception) {
                null
            }
            DayForecast(
                date = resp.daily.time[i],
                weekday = if (parsed != null) Df.weekday.format(parsed) else resp.daily.time[i],
                tempMax = resp.daily.temperature_2m_max[i],
                tempMin = resp.daily.temperature_2m_min[i],
                conditionCode = resp.daily.weather_code[i],
                pop = resp.daily.precipitation_probability_max[i],
                sunrise = resp.daily.sunrise[i].substringAfterLast("T"),
                sunset = resp.daily.sunset[i].substringAfterLast("T"),
                windSpeedMax = resp.daily.wind_speed_10m_max[i],
                windDegDominant = resp.daily.wind_direction_10m_dominant[i],
            )
        }.take(7)
        return WeatherData(
            location = location,
            current = current,
            hourly = hourly,
            daily = daily,
            source = "Open-Meteo",
            sourceReliability = 0.95f,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    fun fromOpenWeatherMap(resp: OwmResponse): WeatherData {
        val c = resp.current
        val weatherId = c.weather.firstOrNull()?.id ?: 0
        val condition = when (weatherId) {
            in 200..232 -> Condition("رعد و برق", "storm")
            in 300..321 -> Condition("باران سبک", "rain")
            in 500..531 -> Condition("باران", "rain")
            in 600..622 -> Condition("برف", "snow")
            in 701..781 -> Condition("مه‌آلود", "fog")
            800 -> Condition("صاف", "clear")
            in 801..804 -> Condition("ابری", "clouds")
            else -> Condition("نامشخص", "clear")
        }
        val current = Current(
            temp = c.temp,
            feelsLike = c.feels_like,
            conditionCode = c.weather.firstOrNull()?.id ?: 0,
            conditionText = condition.fa,
            humidity = c.humidity,
            pressure = c.pressure.toFloat(),
            windSpeed = c.wind_speed,
            windDeg = c.wind_deg,
            windGust = c.wind_gust,
            uv = c.uvi,
            cloudCover = c.clouds,
            precip = 0f,
            isDay = true, // OWM current lacks is_day; approximate by sunrise/sunset if needed
            updatedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.getDefault())
                .format(Date(c.dt * 1000)),
        )
        val hourly = resp.hourly.map {
            HourForecast(
                time = SimpleDateFormat("HH:mm", Locale("fa", "IR")).format(Date(it.dt * 1000)),
                temp = it.temp,
                conditionCode = it.weather.firstOrNull()?.id ?: 0,
                pop = (it.pop * 100).toInt(),
                isDay = true,
            )
        }.take(24)
        val daily = resp.daily.map {
            DayForecast(
                date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(it.dt * 1000)),
                weekday = Df.weekday.format(Date(it.dt * 1000)),
                tempMax = it.temp.max,
                tempMin = it.temp.min,
                conditionCode = it.weather.firstOrNull()?.id ?: 0,
                pop = (it.pop * 100).toInt(),
                sunrise = SimpleDateFormat("HH:mm", Locale("fa", "IR")).format(Date(it.sunrise * 1000)),
                sunset = SimpleDateFormat("HH:mm", Locale("fa", "IR")).format(Date(it.sunset * 1000)),
                windSpeedMax = it.wind_speed,
                windDegDominant = it.wind_deg,
            )
        }.take(7)
        return WeatherData(
            location = Location(
                name = resp.lat.toString() + ", " + resp.lon.toString(),
                country = null,
                admin1 = null,
                lat = resp.lat.toDouble(),
                lon = resp.lon.toDouble(),
                timezone = resp.timezone,
            ),
            current = current,
            hourly = hourly,
            daily = daily,
            source = "OpenWeatherMap",
            sourceReliability = 0.9f,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }
}
