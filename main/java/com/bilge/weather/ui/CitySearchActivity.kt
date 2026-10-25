package com.bilge.weather.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.bilge.weather.R
import com.bilge.weather.databinding.ActivityCitySearchBinding
import com.bilge.weather.data.WeatherRepository
import com.bilge.weather.model.GeocodeResult
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob

class CitySearchActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCitySearchBinding
    private lateinit var repo: WeatherRepository
    private val scope = kotlinx.coroutines.CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val app = application as com.bilge.weather.WeatherApp
        repo = app.repository

        val adapter = CityAdapter { res ->
            val intent = Intent().apply {
                putExtra("lat", res.latitude)
                putExtra("lon", res.longitude)
                putExtra("name", res.name)
                putExtra("tz", res.timezone ?: "Asia/Tehran")
            }
            setResult(RESULT_OK, intent)
            finish()
        }
        binding.listCities.adapter = adapter
        binding.listCities.layoutManager = LinearLayoutManager(this)

        binding.inputCity.addTextChangedListener(object : TextWatcher {
            private var job: kotlinx.coroutines.Job? = null
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                job?.cancel()
                if (s?.isNotBlank() == true) {
                    binding.txtEmpty.visibility = android.view.View.GONE
                    job = scope.launch {
                        val result = repo.searchCities(s.toString())
                        val list = result.getOrNull().orEmpty()
                        if (result.isSuccess) {
                            adapter.submitList(list)
                            binding.txtEmpty.visibility =
                                if (list.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                            if (list.isEmpty()) binding.txtEmpty.text = getString(R.string.no_city_found)
                        } else {
                            adapter.submitList(emptyList())
                            binding.txtEmpty.visibility = android.view.View.VISIBLE
                            binding.txtEmpty.text = getString(R.string.search_failed)
                        }
                    }
                } else {
                    adapter.submitList(emptyList())
                    binding.txtEmpty.visibility = android.view.View.GONE
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    inner class CityAdapter(private val onClick: (GeocodeResult) -> Unit) :
        androidx.recyclerview.widget.ListAdapter<GeocodeResult, CityViewHolder>(
            object : androidx.recyclerview.widget.DiffUtil.ItemCallback<GeocodeResult>() {
                override fun areItemsTheSame(oldItem: GeocodeResult, newItem: GeocodeResult) =
                    oldItem.id == newItem.id

                override fun areContentsTheSame(oldItem: GeocodeResult, newItem: GeocodeResult) =
                    oldItem == newItem
            }) {

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): CityViewHolder {
            val v = android.view.LayoutInflater.from(parent.context)
                .inflate(android.R.layout.simple_list_item_2, parent, false)
            return CityViewHolder(v)
        }

        override fun onBindViewHolder(holder: CityViewHolder, position: Int) {
            val item = getItem(position)
            holder.text1.text = item.name
            holder.text2.text = listOfNotNull(item.admin1, item.country).joinToString("،")
            holder.itemView.setOnClickListener { onClick(item) }
        }
    }

    class CityViewHolder(v: android.view.View) :
        androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val text1: android.widget.TextView = v.findViewById(android.R.id.text1)
        val text2: android.widget.TextView = v.findViewById(android.R.id.text2)
    }
}
