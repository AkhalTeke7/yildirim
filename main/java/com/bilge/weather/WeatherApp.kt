package com.bilge.weather

import android.app.Application
import com.bilge.weather.data.WeatherRepository
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import com.google.gson.Gson
import com.google.gson.GsonBuilder

class WeatherApp : Application() {
    lateinit var repository: WeatherRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val logging = HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC)
        val http = OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
        val gson = GsonBuilder().setLenient().create()
        repository = WeatherRepository(this, http, gson)
    }
}
