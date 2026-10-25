package com.bilge.weather.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.bilge.weather.R
import com.bilge.weather.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.settings)

        binding.txtInfo.text = """
            منابع دادهٔ آب‌وهوا
            • Open-Meteo (اصلی — رایگان، بدون کلید، مناسب ایران)
            • OpenWeatherMap One Call 3.0 (پشتیبان، فقط با کلید API)
            • سازمان هواشناسی کشور (پشتیبان — در ایران معمولاً در دسترس نیست)

            برای فعال‌کردن OpenWeatherMap مقدار OPENWEATHER_API_KEY را در
            فایل weather/build.gradle.kts تنظیم کنید.

            داده‌های نمایش‌داده‌شده از مدل‌های هواشناسی جهانی می‌آیند و
            جایگزین اعلام رسمی هواشناسی نیستند.
        """.trimIndent()
    }
}
