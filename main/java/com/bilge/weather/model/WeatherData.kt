package com.bilge.weather.model

import com.google.gson.annotations.SerializedName

/*─────────────────────────────────────────────────────────────
  Open-Meteo response models (primary source).
  Fields match /v1/forecast exactly so Gson maps them 1:1.
─────────────────────────────────────────────────────────────*/

data class WeatherResponse(
    val latitude: Double,
    val longitude: Double,
    val generationtime_ms: Double,
    val utc_offset_seconds: Int,
    val timezone: String,
    val timezone_abbrev: String,
    val elevation: Double,
    val current: CurrentWeather,
    val hourly: HourlyWeather,
    val daily: DailyWeather,
)

data class CurrentWeather(
    val time: String,
    val interval: Int,
    val temperature_2m: Float,
    val relative_humidity_2m: Int,
    val apparent_temperature: Float,
    val is_day: Int,
    val precipitation: Float,
    val weather_code: Int,
    val cloud_cover: Int,
    val pressure_msl: Float,
    val surface_pressure: Float,
    val wind_speed_10m: Float,
    val wind_direction_10m: Float,
    val wind_gusts_10m: Float,
    val uv_index: Float,
)

data class HourlyWeather(
    val time: List<String>,
    val temperature_2m: List<Float>,
    val relative_humidity_2m: List<Int>,
    val apparent_temperature: List<Float>,
    val precipitation_probability: List<Int>,
    val weather_code: List<Int>,
    val cloud_cover: List<Int>,
    val wind_speed_10m: List<Float>,
    val wind_direction_10m: List<Float>,
    val uv_index: List<Float>,
    val is_day: List<Int>,
)

data class DailyWeather(
    val time: List<String>,
    val weather_code: List<Int>,
    val temperature_2m_max: List<Float>,
    val temperature_2m_min: List<Float>,
    val apparent_temperature_max: List<Float>,
    val apparent_temperature_min: List<Float>,
    val sunrise: List<String>,
    val sunset: List<String>,
    val daylight_duration: List<Float>,
    val uv_index_max: List<Float>,
    val precipitation_sum: List<Float>,
    val precipitation_probability_max: List<Int>,
    val wind_speed_10m_max: List<Float>,
    val wind_direction_10m_dominant: List<Float>,
)

/*─────────────────────────────────────────────────────────────
  Air quality (Open-Meteo air-quality API).
─────────────────────────────────────────────────────────────*/

data class AirQualityResponse(
    val latitude: Double,
    val longitude: Double,
    val current: AirQualityCurrent,
)

data class AirQualityCurrent(
    val time: String,
    val pm2_5: Float?,
    val pm10: Float?,
    val carbon_monoxide: Float?,
    val nitrogen_dioxide: Float?,
    val sulphur_dioxide: Float?,
    val ozone: Float?,
    val uv_index: Float?,
)

/*─────────────────────────────────────────────────────────────
  Geocoding (Open-Meteo geocoding API).
─────────────────────────────────────────────────────────────*/

data class GeocodeResponse(
    val results: List<GeocodeResult> = emptyList(),
)

data class GeocodeResult(
    val id: Int,
    val name: String,
    val country: String?,
    val admin1: String?,
    val latitude: Double,
    val longitude: Double,
    val timezone: String?,
)

/*─────────────────────────────────────────────────────────────
  OpenWeatherMap fallback (One Call 3.0) — optional key.
─────────────────────────────────────────────────────────────*/

data class OwmResponse(
    val lat: Float,
    val lon: Float,
    val timezone: String,
    val current: OwmCurrent,
    val hourly: List<OwmHour>,
    val daily: List<OwmDay>,
)

data class OwmCurrent(
    val dt: Long,
    val temp: Float,
    val feels_like: Float,
    val pressure: Int,
    val humidity: Int,
    val dew_point: Float,
    val uvi: Float,
    val clouds: Int,
    val wind_speed: Float,
    val wind_deg: Float,
    val wind_gust: Float?,
    val weather: List<OwmWeather>,
)

data class OwmHour(
    val dt: Long,
    val temp: Float,
    val feels_like: Float,
    val pressure: Int,
    val humidity: Int,
    val cloud: Int,
    val wind_speed: Float,
    val wind_deg: Float,
    val pop: Float,
    val uvi: Float,
    val weather: List<OwmWeather>,
)

data class OwmDay(
    val dt: Long,
    val sunrise: Long,
    val sunset: Long,
    val moonrise: Long,
    val moonset: Long,
    val temp: OwmTemp,
    val feels_like: OwmFeelsLike,
    val pressure: Int,
    val humidity: Int,
    val dew_point: Float,
    val wind_speed: Float,
    val wind_deg: Float,
    val wind_gust: Float?,
    val uvi: Float,
    val clouds: Int,
    val pop: Float,
    val weather: List<OwmWeather>,
)

data class OwmTemp(val day: Float, val min: Float, val max: Float, val night: Float, val eve: Float, val morn: Float)
data class OwmFeelsLike(val day: Float, val night: Float, val eve: Float, val morn: Float)
data class OwmWeather(val id: Int, val main: String, val description: String, val icon: String)

/*─────────────────────────────────────────────────────────────
  Domain model used by the UI (source-agnostic).
─────────────────────────────────────────────────────────────*/

data class Location(
    val name: String,
    val country: String?,
    val admin1: String?,
    val lat: Double,
    val lon: Double,
    val timezone: String?,
)

data class Current(
    val temp: Float,
    val feelsLike: Float,
    val conditionCode: Int,
    val conditionText: String,
    val humidity: Int,
    val pressure: Float,
    val windSpeed: Float,
    val windDeg: Float,
    val windGust: Float?,
    val uv: Float,
    val cloudCover: Int,
    val precip: Float,
    val isDay: Boolean,
    val updatedAt: String,
)

data class HourForecast(
    val time: String,
    val temp: Float,
    val conditionCode: Int,
    val pop: Int,
    val isDay: Boolean,
)

data class DayForecast(
    val date: String,
    val weekday: String,
    val tempMax: Float,
    val tempMin: Float,
    val conditionCode: Int,
    val pop: Int,
    val sunrise: String,
    val sunset: String,
    val windSpeedMax: Float,
    val windDegDominant: Float,
)

data class WeatherData(
    val location: Location,
    val current: Current,
    val hourly: List<HourForecast>,
    val daily: List<DayForecast>,
    val source: String,
    val sourceReliability: Float,
    val updatedAtMillis: Long,
)

/*─────────────────────────────────────────────────────────────
  Repository result.
─────────────────────────────────────────────────────────────*/

sealed class WeatherResult {
    data class Success(val data: WeatherData) : WeatherResult()
    data class Error(val message: String, val throwable: Throwable? = null) : WeatherResult()
    object Loading : WeatherResult()
}
