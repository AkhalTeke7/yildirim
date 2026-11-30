package com.pricealert.dossier

import android.app.Application
import com.pricealert.dossier.alert.AlarmPlayer
import com.pricealert.dossier.alert.TradingViewStreamService
import com.pricealert.dossier.alert.AlertEngine
import com.pricealert.dossier.alert.StructureMonitor
import com.pricealert.dossier.data.SettingsStore
import com.pricealert.dossier.data.admin.AdminSync
import com.pricealert.dossier.data.admin.FeatureGate
import com.pricealert.dossier.data.ai.AiChatRunner
import com.pricealert.dossier.data.ai.AiEngine
import com.pricealert.dossier.data.ai.AiTools
import com.pricealert.dossier.data.db.DossierDatabase
import com.pricealert.dossier.data.journal.JournalNotifier
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.journal.JournalTracker
import com.pricealert.dossier.data.indicators.IndicatorStore
import com.pricealert.dossier.data.local.BotDeliveryApi
import com.pricealert.dossier.data.local.ChartPanes
import com.pricealert.dossier.data.local.EventsApi
import com.pricealert.dossier.data.local.PriceApi
import com.pricealert.dossier.data.local.SecondCandleStore
import com.pricealert.dossier.data.local.TradingViewChartFeed
import com.pricealert.dossier.data.local.TradingViewQuoteFeed
import com.pricealert.dossier.remote.ServerManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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

    /** Split view: the extra panes around [chartFeed], which stays pane 0. */
    lateinit var chartPanes: ChartPanes
        private set
    /** Remote-browser split panes must not alter the phone's selected layout. */
    lateinit var webChartPanes: ChartPanes
        private set
    lateinit var eventsApi: EventsApi
        private set
    lateinit var botDelivery: BotDeliveryApi
        private set
    /** Feature switches and announcements from the Cloudflare admin panel. */
    lateinit var adminSync: AdminSync
        private set
    lateinit var aiEngine: AiEngine
        private set
    lateinit var aiTools: AiTools
        private set
    lateinit var db: DossierDatabase
        private set
    lateinit var alertEngine: AlertEngine
        private set
    lateinit var structureMonitor: StructureMonitor
        private set
    /** Pine indicator library + per-chart attachments. */
    lateinit var indicators: IndicatorStore
        private set

    /**
     * Journal trades, strategies, their images and the JSON backup format.
     *
     * The journal screen and the Remote Access server both write through this one
     * repository, so a trade saved in a browser is a trade saved in Room.
     */
    lateinit var journal: JournalRepository
        private set
    /** Watches quotes against open journal entries and settles them at their levels. */
    lateinit var journalTracker: JournalTracker
        private set

    /**
     * Whether [journalTracker] has been built yet.
     *
     * `isInitialized` is only readable from inside the class that declares the
     * `lateinit`, so the foreground monitor — which can be started by the system
     * before [onCreate] has finished wiring the graph — asks through this.
     */
    val hasJournalTracker: Boolean
        get() = ::journalTracker.isInitialized

    /** One AI chat turn, tool loop included — shared by the AI screen and the server. */
    lateinit var aiChat: AiChatRunner
        private set

    /** The existing native calendar cache, also read by the local web API. */
    val newsEventCache by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { com.pricealert.dossier.data.local.NewsEventCache(this) }

    /**
     * Remote Access: the local HTTP/WebSocket server, its pairings and its live
     * sync. Lazy because it owns a DataStore, a token store and a scope that only
     * matter once the user opens Settings → Remote Access. Constructing it starts
     * nothing — binding a port always goes through [com.pricealert.dossier.remote.ServerService].
     */
    val server: ServerManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { ServerManager(this) }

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
        com.pricealert.dossier.ui.i18n.AppStrings.install(this)
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
        settings = SettingsStore(this)
        FeatureGate.load(this)
        com.pricealert.dossier.data.admin.InboxStore.load(this)
        adminSync = AdminSync(this, http)
        botDelivery = BotDeliveryApi(http, settings)
        priceApi = PriceApi(http)
        // The feed polls the REST snapshot whenever the socket goes quiet, so the
        // app never ends up with "no quote" and armed alerts keep being evaluated.
        tradingViewFeed = TradingViewQuoteFeed(http) { priceApi.fetchPrices() }
        val secondCandles = SecondCandleStore(this)
        appScope.launch {
            while (isActive) {
                runCatching { secondCandles.prune() }
                    .onFailure { Log.w("Yildirim", "could not prune second candles", it) }
                delay(60_000L)
            }
        }
        chartFeed = TradingViewChartFeed(http, secondCandleStore = secondCandles)
        chartPanes = ChartPanes(http, chartFeed)
        // Browser split layout has its own pane set; opening a web multi-chart
        // view must never allocate/close the phone's Compose panes.
        webChartPanes = ChartPanes(http, chartFeed)
        eventsApi = EventsApi(http)
        aiEngine = AiEngine(http)
        db = DossierDatabase.get(this)
        indicators = IndicatorStore(this, db.indicatorScriptDao(), db.chartIndicatorDao())
        journal = JournalRepository(this, db.tradeDao(), db.journalStrategyDao(), db.journalFolderDao())
        // Settles an open journal entry once the price reaches its stop or target.
        // The rules live in JournalResolver; this only supplies the rows, the save
        // and the notification, so the decision itself stays testable off-device.
        journalTracker = JournalTracker(
            openTrades = { journal.tradesOnce() },
            save = { trade -> journal.saveTrade(trade) },
            onSettled = { trade ->
                runCatching { JournalNotifier.show(this@PriceAlertApp, trade) }
                    .onFailure { Log.w("Yildirim", "journal ${trade.id} settled but was not announced", it) }
                // Re-evaluate the monitor: if that was the last open entry and no
                // alert is armed, the service has nothing left to watch.
                runCatching { TradingViewStreamService.sync(this@PriceAlertApp) }
                    .onFailure { Log.w("Yildirim", "could not re-evaluate the monitor after a settle", it) }
            },
        )
        aiTools = AiTools(this)
        aiChat = AiChatRunner(this)
        alertEngine = AlertEngine(this)
        structureMonitor = StructureMonitor(this, http)
        structureMonitor.start()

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
        // Same tick stream, different job: a journal entry that has not been
        // decided is settled when its own stop or target is reached. Kept apart
        // from the alert collector so a bad journal row can never stop an alert.
        //
        // The foreground service runs the same check on the same stream. Both are
        // wanted: the service is what works with the screen off, and this one is
        // the fallback for a process whose service could not be started (battery
        // saver, OEM task killer) — the same belt-and-braces the alert engine uses.
        // Settling twice is not a risk: the tracker holds a mutex and re-reads the
        // row, so the second arrival finds it decided and does nothing.
        appScope.launch {
            journalTracker.watch(tradingViewFeed.ticks)
        }
        // Admin panel: poll for feature switches and announcements for as long as the
        // process lives (the alert foreground service keeps it alive).
        appScope.launch { adminSync.run(this) }
        // Switching Remote Access off in the panel also shuts a running server down.
        appScope.launch {
            FeatureGate.state.collect { gate ->
                if (!gate.enabled("remote_access")) {
                    runCatching { server.shutdown("Turned off by the administrator") }
                }
            }
        }
        // Brings the Remote Access server back only if the user left it on. It
        // starts a foreground service through the OS, never a bare socket, and a
        // refusal (background-start rules, battery saver) is logged, not fatal.
        runCatching { server.resumeIfEnabled(this) }
            .onFailure { Log.e("Yildirim", "remote access resume failed", it) }
    }
}
