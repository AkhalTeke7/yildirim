package com.bilge.weather.data

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import androidx.core.content.edit
import com.bilge.weather.BuildConfig
import com.bilge.weather.model.*
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import kotlin.math.abs

const val PREFS_LAST_CITY = "last_city"
const val PREFS_LAST_LAT = "last_lat"
const val PREFS_LAST_LON = "last_lon"
const val PREFS_LAST_TZ = "last_tz"

/**
 * چندمنبعی (fallback chain):
 * ۱ Open-Meteo (رایگان، بدون کلید)
 * ۲ OpenWeatherMap One Call 3.0 (فقط اگر کلید تعریف شده باشد)
 */
class WeatherRepository(
    private val context: Context,
    private val http: OkHttpClient,
    private val gson: Gson,
) {
    private val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    /*────────────────────────── city search (geocoding) ─────────────────────────*/
    suspend fun searchCities(query: String): Result<List<GeocodeResult>> =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
                    URLEncoder.encode(query, "UTF-8") +
                    "&count=8&language=fa&format=json"
                val response = http.newCall(Request.Builder().url(url).build()).execute()
                response.use {
                    if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                    val body = it.body?.string() ?: throw IOException("empty body")
                    val resp = gson.fromJson(body, GeocodeResponse::class.java)
                    Result.success(resp.results)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /*────────────────────────── main forecast ───────────────────────────────────*/
    suspend fun forecast(lat: Double, lon: Double, tz: String): Result<WeatherData> =
        withContext(Dispatchers.IO) {
            try {
                return@withContext Result.success(fetchOpenMeteo(lat, lon, tz))
            } catch (openMeteoError: Exception) {
                val apiKey = BuildConfig.OPENWEATHER_API_KEY
                if (apiKey.isNotBlank()) {
                    try {
                        return@withContext Result.success(fetchOpenWeatherMap(lat, lon, apiKey))
                    } catch (_: Exception) {
                        // fall through to the Open-Meteo error below
                    }
                }
                Result.failure(openMeteoError)
            }
        }

    /*────────────────────────── Open-Meteo implementation ───────────────────────*/
    private fun fetchOpenMeteo(lat: Double, lon: Double, tz: String): WeatherData {
        val forecastUrl = buildUrl(
            "https://api.open-meteo.com/v1/forecast",
            mapOf(
                "latitude" to lat.toString(),
                "longitude" to lon.toString(),
                "current" to "temperature_2m,relative_humidity_2m,apparent_temperature," +
                    "is_day,precipitation,weather_code,cloud_cover,pressure_msl," +
                    "wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index",
                "hourly" to "temperature_2m,relative_humidity_2m,apparent_temperature," +
                    "precipitation_probability,weather_code,cloud_cover,wind_speed_10m," +
                    "wind_direction_10m,uv_index,is_day",
                "daily" to "weather_code,temperature_2m_max,temperature_2m_min," +
                    "apparent_temperature_max,apparent_temperature_min,sunrise,sunset," +
                    "uv_index_max,precipitation_sum,precipitation_probability_max," +
                    "wind_speed_10m_max,wind_direction_10m_dominant",
                "timezone" to tz,
                "forecast_days" to "7",
            )
        )
        val resp = executeGson(forecastUrl, WeatherResponse::class.java)

        val saved = getLastLocation()
        val friendlyName = when {
            saved != null &&
                saved.name.isNotBlank() &&
                abs(saved.lat - lat) < 0.02 &&
                abs(saved.lon - lon) < 0.02 -> saved.name

            abs(lat - 35.6892) < 0.01 && abs(lon - 51.3890) < 0.01 -> "تهران"

            else -> String.format(java.util.Locale.US, "%.3f, %.3f", lat, lon)
        }

        val location = Location(
            name = friendlyName,
            country = null,
            admin1 = null,
            lat = lat,
            lon = lon,
            timezone = resp.timezone,
        )

        return WeatherMapper.fromOpenMeteo(location, resp)
    }

    /*────────────────────────── OpenWeatherMap fallback ─────────────────────────*/
    private fun fetchOpenWeatherMap(lat: Double, lon: Double, apiKey: String): WeatherData {
        val url = buildUrl(
            "https://api.openweathermap.org/data/3.0/onecall",
            mapOf(
                "lat" to lat.toString(),
                "lon" to lon.toString(),
                "exclude" to "minutely,alerts",
                "units" to "metric",
                "lang" to "fa",
                "appid" to apiKey,
            )
        )
        val resp = executeGson(url, OwmResponse::class.java)
        return WeatherMapper.fromOpenWeatherMap(resp)
    }

    private fun <T> executeGson(url: String, clazz: Class<T>): T {
        val response = http.newCall(Request.Builder().url(url).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            val body = it.body?.string() ?: throw IOException("empty body")
            return gson.fromJson(body, clazz)
        }
    }

    fun saveLastLocation(location: Location) {
        prefs.edit {
            putString(PREFS_LAST_CITY, location.name)
            putString(PREFS_LAST_LAT, location.lat.toString())
            putString(PREFS_LAST_LON, location.lon.toString())
            putString(PREFS_LAST_TZ, location.timezone ?: "")
        }
    }

    fun getLastLocation(): Location? {
        val lat = prefs.getString(PREFS_LAST_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = prefs.getString(PREFS_LAST_LON, null)?.toDoubleOrNull() ?: return null
        if (lat == 0.0 && lon == 0.0) return null
        return Location(
            name = prefs.getString(PREFS_LAST_CITY, "") ?: "",
            country = null,
            admin1 = null,
            lat = lat,
            lon = lon,
            timezone = prefs.getString(PREFS_LAST_TZ, null),
        )
    }

    private fun buildUrl(base: String, params: Map<String, String>): String {
        val sb = StringBuilder(base).append("?")
        params.entries.forEachIndexed { index, (k, v) ->
            if (index > 0) sb.append("&")
            sb.append(URLEncoder.encode(k, "UTF-8"))
            sb.append("=")
            sb.append(URLEncoder.encode(v, "UTF-8"))
        }
        return sb.toString()
    }
}
