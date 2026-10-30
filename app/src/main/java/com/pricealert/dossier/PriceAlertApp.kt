package com.pricealert.dossier

import android.app.Application
import com.pricealert.dossier.alert.AlarmPlayer
import com.pricealert.dossier.alert.TradingViewStreamService
import com.pricealert.dossier.alert.AlertEngine
import com.pricealert.dossier.data.SettingsStore
import com.pricealert.dossier.data.ai.AiEngine
import com.pricealert.dossier.data.ai.AiTools
import com.pricealert.dossier.data.db.DossierDatabase
import com.pricealert.dossier.data.local.BotDeliveryApi
import com.pricealert.dossier.data.local.EventsApi
import com.pricealert.dossier.data.local.PriceApi
<<<<<<< HEAD
=======
import com.pricealert.dossier.data.local.TradingViewChartFeed
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import com.pricealert.dossier.data.local.TradingViewQuoteFeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Tiny manual service locator — every feature runs locally on the device. */
class PriceAlertApp : Application() {

    lateinit var settings: SettingsStore
        private set
    lateinit var priceApi: PriceApi
        private set
    lateinit var tradingViewFeed: TradingViewQuoteFeed
        private set
<<<<<<< HEAD
=======
    lateinit var chartFeed: TradingViewChartFeed
        private set
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    lateinit var eventsApi: EventsApi
        private set
    lateinit var botDelivery: BotDeliveryApi
        private set
    lateinit var aiEngine: AiEngine
        private set
    lateinit var aiTools: AiTools
        private set
    lateinit var db: DossierDatabase
        private set
    lateinit var alertEngine: AlertEngine
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
        settings = SettingsStore(this)
        botDelivery = BotDeliveryApi(http, settings)
        priceApi = PriceApi(http)
        tradingViewFeed = TradingViewQuoteFeed(http)
<<<<<<< HEAD
=======
        chartFeed = TradingViewChartFeed(http)
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        eventsApi = EventsApi(http)
        aiEngine = AiEngine(http)
        db = DossierDatabase.get(this)
        aiTools = AiTools(this)
        alertEngine = AlertEngine(this)

        AlarmPlayer.ensureChannel(this)
        appScope.launch {
            TradingViewStreamService.sync(this@PriceAlertApp)
        }
    }
}
