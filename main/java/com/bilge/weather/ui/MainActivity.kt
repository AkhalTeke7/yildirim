package com.bilge.weather.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bilge.weather.R
import com.bilge.weather.WeatherApp
import com.bilge.weather.data.WeatherRepository
import com.bilge.weather.data.weatherCondition
import com.bilge.weather.data.windDirection
import com.bilge.weather.databinding.ActivityMainBinding
import com.bilge.weather.ui.weather.WeatherIconView
import com.bilge.weather.ui.weather.weatherIconFor
import com.bilge.weather.model.DayForecast
import com.bilge.weather.model.HourForecast
import com.bilge.weather.model.Location
import com.bilge.weather.model.WeatherData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var repo: WeatherRepository
    private lateinit var hourAdapter: HourAdapter
    private lateinit var dayAdapter: DayAdapter

    private var currentLat = 35.6892
    private var currentLon = 51.3890
    private var currentTz = "Asia/Tehran"
    private var currentCity = "تهران"
    private var currentIsDay = true
    private var selectedHourPosition = 0
    private var selectedDayPosition = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as WeatherApp
        repo = app.repository

        hourAdapter = HourAdapter()
        dayAdapter = DayAdapter()
        binding.listHourly.adapter = hourAdapter
        binding.listHourly.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.listDaily.adapter = dayAdapter
        binding.listDaily.layoutManager = LinearLayoutManager(this)

        // Tabs
        val tabs = binding.tabs
        tabs.addTab(tabs.newTab().setText(R.string.hourly))
        tabs.addTab(tabs.newTab().setText(R.string.weekly))
        tabs.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) {
                val showHourly = tab.position == 0
                binding.sectionHourly.visibility = if (showHourly) View.VISIBLE else View.GONE
                binding.sectionDaily.visibility = if (showHourly) View.GONE else View.VISIBLE
            }

            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) = Unit
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) = Unit
        })
        binding.sectionHourly.visibility = View.VISIBLE
        binding.sectionDaily.visibility = View.GONE

        binding.btnRefresh.setOnClickListener { loadWeather(showToast = true) }
        binding.fabChangeCity.setOnClickListener {
            startActivityForResult(Intent(this, CitySearchActivity::class.java), 1001)
        }

        // Request location if needed, then load
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                2001
            )
        } else {
            startLocationAndLoad()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2001 && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startLocationAndLoad()
        } else {
            loadFromPrefs()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001 && resultCode == RESULT_OK && data != null) {
            currentLat = data.getDoubleExtra("lat", 35.6892)
            currentLon = data.getDoubleExtra("lon", 51.3890)
            currentTz = data.getStringExtra("tz") ?: "Asia/Tehran"
            currentCity = data.getStringExtra("name") ?: currentCity
            repo.saveLastLocation(
                Location(currentCity, null, null, currentLat, currentLon, currentTz)
            )
            loadWeather(showToast = false)
        }
    }

    private fun startLocationAndLoad() {
        val mgr = getSystemService(LOCATION_SERVICE) as LocationManager
        var last: android.location.Location? = null
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            last = mgr.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: mgr.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }
        if (last != null) {
            currentLat = last.latitude
            currentLon = last.longitude
            currentTz = "Asia/Tehran"
        }
        loadWeather(showToast = false)
    }

    private fun loadFromPrefs() {
        val last = repo.getLastLocation()
        if (last != null) {
            currentLat = last.lat
            currentLon = last.lon
            currentTz = last.timezone ?: "Asia/Tehran"
            currentCity = last.name
        }
        loadWeather(showToast = false)
    }

    private fun loadWeather(showToast: Boolean) {
        binding.progressOverlay.visibility = View.VISIBLE
        scope.launch {
            val result = try {
                repo.forecast(currentLat, currentLon, currentTz)
            } catch (e: Exception) {
                Result.failure<WeatherData>(e)
            }
            binding.progressOverlay.visibility = View.GONE
            result.onSuccess { bindData(it) }
            result.onFailure { error ->
                if (showToast) {
                    Toast.makeText(
                        this@MainActivity,
                        error.message ?: getString(R.string.err_no_network),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun bindData(d: WeatherData) {
        currentCity = d.location.name
        binding.txtCity.text = d.location.name
        binding.txtUpdated.text = getString(R.string.updated_at) + " " + d.current.updatedAt
        binding.txtHumidity.text = "${d.current.humidity}%"
        binding.txtPressure.text = "${d.current.pressure.toInt()} hPa"
        binding.txtUv.text = "${d.current.uv.roundToInt()}"
        binding.txtPrecip.text = "${d.current.precip} mm"
        binding.txtSunrise.text = d.daily.firstOrNull()?.sunrise ?: "-"
        binding.txtSunset.text = d.daily.firstOrNull()?.sunset ?: "-"

        currentIsDay = d.current.isDay
        selectedHourPosition = 0
        selectedDayPosition = -1
        bindHeroFromCurrent(d)

        hourAdapter.submitList(d.hourly)
        dayAdapter.submitList(d.daily)

        repo.saveLastLocation(
            Location(
                name = d.location.name,
                country = d.location.country,
                admin1 = d.location.admin1,
                lat = d.location.lat,
                lon = d.location.lon,
                timezone = d.location.timezone
            )
        )
    }

    private fun bindHeroFromCurrent(d: WeatherData) {
        binding.txtTemp.text = "${d.current.temp.roundToInt()}°"
        binding.txtCondition.text = d.current.conditionText
        binding.txtFeels.text = getString(R.string.feels_like) + " ${d.current.feelsLike.roundToInt()}°"
        binding.txtWind.text = windDirection(d.current.windDeg)
        binding.txtWindSpeed.text = "${d.current.windSpeed.roundToInt()} km/h"
        applyWeatherTheme(d.current.conditionCode, d.current.isDay)
    }

    private fun bindHeroFromHour(item: HourForecast) {
        binding.txtTemp.text = "${item.temp.roundToInt()}°"
        binding.txtCondition.text = weatherCondition(item.conditionCode).fa
        binding.txtFeels.text = item.time
        applyWeatherTheme(item.conditionCode, item.isDay)
    }

    private fun bindHeroFromDay(item: DayForecast) {
        binding.txtTemp.text = "${item.tempMax.roundToInt()}°"
        binding.txtCondition.text = weatherCondition(item.conditionCode).fa
        binding.txtFeels.text = "${item.tempMin.roundToInt()}° / ${item.tempMax.roundToInt()}°"
        binding.txtWind.text = windDirection(item.windDegDominant)
        binding.txtWindSpeed.text = "${item.windSpeedMax.roundToInt()} km/h"
        applyWeatherTheme(item.conditionCode, isDay = true)
    }

    /** Applies the forecast condition to the animated sky + hero icon. */
    private fun applyWeatherTheme(code: Int, isDay: Boolean) {
        val icon = weatherIconFor(code, isDay)
        binding.weatherBg.setWeather(icon, isDay)
        binding.imgCondition.setCondition(icon, animated = true)
    }

    // ── adapters ──

    inner class HourAdapter : ListAdapter<HourForecast, HourViewHolder>(HOUR_DIFF) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HourViewHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_hour, parent, false)
            return HourViewHolder(v)
        }

        override fun onBindViewHolder(holder: HourViewHolder, position: Int) {
            val item = getItem(position)
            holder.txtTime.text = item.time
            holder.txtTemp.text = "${item.temp.roundToInt()}°"
            holder.txtPop.text = "${item.pop}%"
            holder.img.setCondition(weatherIconFor(item.conditionCode, item.isDay))
            holder.itemView.isSelected = position == selectedHourPosition
            holder.itemView.setOnClickListener {
                val previous = selectedHourPosition
                selectedHourPosition = position
                selectedDayPosition = -1
                if (previous in 0 until itemCount) notifyItemChanged(previous)
                notifyItemChanged(position)
                bindHeroFromHour(item)
            }
        }
    }

    inner class DayAdapter : ListAdapter<DayForecast, DayViewHolder>(DAY_DIFF) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DayViewHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_day, parent, false)
            return DayViewHolder(v)
        }

        override fun onBindViewHolder(holder: DayViewHolder, position: Int) {
            val item = getItem(position)
            holder.txtWeekday.text =
                if (position == 0) getString(R.string.day_today) else item.weekday
            holder.txtMax.text = "${item.tempMax.roundToInt()}°"
            holder.txtMin.text = "${item.tempMin.roundToInt()}°"
            holder.txtPop.text = "${item.pop}%"
            holder.txtWind.text = windDirection(item.windDegDominant)
            holder.img.setCondition(weatherIconFor(item.conditionCode, true))
            holder.itemView.isSelected = position == selectedDayPosition
            holder.itemView.setOnClickListener {
                val previous = selectedDayPosition
                selectedDayPosition = position
                if (previous in 0 until itemCount) notifyItemChanged(previous)
                notifyItemChanged(position)
                bindHeroFromDay(item)
            }
        }
    }

    class HourViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val txtTime: TextView = v.findViewById(R.id.txtHourTime)
        val txtTemp: TextView = v.findViewById(R.id.txtHourTemp)
        val txtPop: TextView = v.findViewById(R.id.txtHourPop)
        val img: WeatherIconView = v.findViewById(R.id.imgHour)
    }

    class DayViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val txtWeekday: TextView = v.findViewById(R.id.txtDayWeekday)
        val txtMax: TextView = v.findViewById(R.id.txtDayMax)
        val txtMin: TextView = v.findViewById(R.id.txtDayMin)
        val txtPop: TextView = v.findViewById(R.id.txtDayPop)
        val txtWind: TextView = v.findViewById(R.id.txtDayWind)
        val img: WeatherIconView = v.findViewById(R.id.imgDay)
    }

    companion object {
        private val HOUR_DIFF = object : DiffUtil.ItemCallback<HourForecast>() {
            override fun areItemsTheSame(oldItem: HourForecast, newItem: HourForecast) =
                oldItem.time == newItem.time

            override fun areContentsTheSame(oldItem: HourForecast, newItem: HourForecast) =
                oldItem == newItem
        }

        private val DAY_DIFF = object : DiffUtil.ItemCallback<DayForecast>() {
            override fun areItemsTheSame(oldItem: DayForecast, newItem: DayForecast) =
                oldItem.date == newItem.date

            override fun areContentsTheSame(oldItem: DayForecast, newItem: DayForecast) =
                oldItem == newItem
        }
    }
}
