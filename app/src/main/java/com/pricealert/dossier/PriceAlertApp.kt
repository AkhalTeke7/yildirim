package com.pricealert.dossier

import android.app.Application
import com.pricealert.dossier.alert.AlarmPlayer
import com.pricealert.dossier.alert.TradingViewStreamService
import com.pricealert.dossier.alert.AlertEngine
import com.pricealert.dossier.data.SettingsStore
import com.pricealert.dossier.data.ai.AiEngine
import com.pricealert.dossier.data.ai.AiTools
import com.pricealert.dossier.data.db.DossierDatabase
import com.pricealert.dossier.data.indicators.IndicatorStore
import com.pricealert.dossier.data.local.BotDeliveryApi
import com.pricealert.dossier.data.local.ChartHistory
import com.pricealert.dossier.data.local.EventsApi
import com.pricealert.dossier.data.local.PriceApi
import com.pricealert.dossier.data.local.TradingViewChartFeed
import com.pricealert.dossier.data.local.TradingViewQuoteFeed
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import android.util.Log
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
    lateinit var chartFeed: TradingViewChartFeed
        private set
    /** Request-driven OHLC history for the on-device terminal. */
    lateinit var chartHistory: ChartHistory
        private set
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
    /** Pine indicator library + per-chart attachments. */
    lateinit var indicators: IndicatorStore
        private set

    /**
     * A failure in one background job (a dead socket, a foreground-service start
     * blocked by the OS, a malformed feed frame) must never take the whole process
     * down before the first screen is drawn — that is exactly what a "black screen
     * then it closes" looks like. Jobs are isolated and every miss is logged.
     */
    private val crashGuard = CoroutineExceptionHandler { _, error ->
        Log.e("Yildirim", "background task failed", error)
        CrashReport.writeNow(this, error)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + crashGuard)

    override fun onCreate() {
        super.onCreate()
        CrashReport.install(this)
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
        settings = SettingsStore(this)
        botDelivery = BotDeliveryApi(http, settings)
        priceApi = PriceApi(http)
        // The feed polls the REST snapshot whenever the socket goes quiet, so the
        // app never ends up with "no quote" and armed alerts keep being evaluated.
        tradingViewFeed = TradingViewQuoteFeed(http) { priceApi.fetchPrices() }
        chartFeed = TradingViewChartFeed(http)
        chartHistory = ChartHistory(http)
        eventsApi = EventsApi(http)
        aiEngine = AiEngine(http)
        db = DossierDatabase.get(this)
        indicators = IndicatorStore(this, db.indicatorScriptDao(), db.chartIndicatorDao())
        aiTools = AiTools(this)
        alertEngine = AlertEngine(this)

        runCatching { AlarmPlayer.ensureChannel(this) }
            .onFailure { Log.e("Yildirim", "notification channel setup failed", it) }
        appScope.launch {
            runCatching { TradingViewStreamService.sync(this@PriceAlertApp) }
                .onFailure { Log.e("Yildirim", "foreground monitor sync failed", it) }
        }
        // Safety net: alerts are evaluated in-process even when the foreground
        // service could not be started (battery saver, notification permission,
        // OEM task killers). The engine is mutex-guarded, so both paths are safe.
        appScope.launch {
            tradingViewFeed.ticks.collect { quote ->
                runCatching { alertEngine.processQuote(quote) }
            }
        }
    }
}
