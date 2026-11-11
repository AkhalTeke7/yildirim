package com.pricealert.dossier.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pricealert.dossier.data.indicators.HiddenIndicators
import com.pricealert.dossier.ui.i18n.AppLanguage
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "price_alert_settings")

/** One locally-saved credential set per AI provider — keys never leave the phone. */
data class ProviderConfig(
    val id: String,
    val apiKey: String = "",
    val model: String = "",
    val baseUrl: String = "",
    val active: Boolean = false,
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.NIGHT,
    /** Which of the two coexisting UIs the phone itself draws. Bento is the phone's default. */
    val uiStyle: UiStyle = UiStyle.BENTO,
    /** `#RRGGBB` of the page when themeMode == CUSTOM; empty until picked. */
    val themeBackground: String = "",
    /** `#RRGGBB` of the filled controls when themeMode == CUSTOM; empty until picked. */
    val themeFilled: String = "",
    val language: AppLanguage = AppLanguage.EN,
    val hiddenPairs: List<String> = emptyList(),
    val activeProvider: String = "demo",
    val providers: Map<String, ProviderConfig> = emptyMap(),
    val telegramBotToken: String = "",
    val telegramChatId: String = "",
    val baleBotToken: String = "",
    val baleChatId: String = "",
    /** ARGB colour of an up candle / a down candle, chosen in the chart toolbar. */
    val candleBull: Long = 0xFF0AB312,
    val candleBear: Long = 0xFF0F0F0F,
    val candleAppearance: CandleAppearance = CandleAppearance(),
    /** Chart surface: `steel` (light grey) or `night` (dark). */
    val chartSkin: String = "steel",
    /** ARGB colour behind the candles; 0 = the skin's own surface. */
    val chartBackground: Long = 0L,
    /** User drawings per symbol as one JSON object. */
    val chartDrawings: String = "{}",
    /** The pre-trade checklist sheet: pair, setup, timeframe and ticked answers. */
    val checklist: String = "{}",
    /**
     * Indicators the trader switched off on a chart, per `symbol|interval`.
     * Hiding is a chart decision and has to survive leaving the tab: it used to
     * live in `remember`, so switching tabs brought every indicator back.
     * JSON object of scope -> list of attachment ids, so a hidden overlay stays
     * hidden for that instrument and timeframe only.
     */
    val hiddenIndicators: String = "{}",
    /**
     * Drawing tools the trader pinned with a star, in pin order.
     *
     * The rail groups its tools now (pointer / lines / shapes / positions), and a
     * pinned tool also appears as its own row above the groups — the phone twin of
     * the web palette's starred tools. Stored as comma-separated `DrawingTool.id`
     * values so an unknown or retired id is simply skipped when read.
     */
    val pinnedDrawingTools: String = "",
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val UI_STYLE = stringPreferencesKey("ui_style")
        val THEME_BACKGROUND = stringPreferencesKey("theme_background_hex")
        val THEME_FILLED = stringPreferencesKey("theme_filled_hex")
        val LANGUAGE = stringPreferencesKey("ui_language")
        val HIDDEN_PAIRS = stringPreferencesKey("hidden_pairs")
        val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        val TELEGRAM_TOKEN = stringPreferencesKey("telegram_bot_token")
        val TELEGRAM_CHAT = stringPreferencesKey("telegram_chat_id")
        val BALE_TOKEN = stringPreferencesKey("bale_bot_token")
        val BALE_CHAT = stringPreferencesKey("bale_chat_id")
        val PROVIDERS = stringPreferencesKey("ai_providers_json")
        val CANDLE_BULL = longPreferencesKey("candle_bull_color")
        val CANDLE_BEAR = longPreferencesKey("candle_bear_color")
        val CANDLE_APPEARANCE = stringPreferencesKey("candle_appearance_json")
        val CHART_DRAWINGS = stringPreferencesKey("chart_drawings_json")
        val CHART_SKIN = stringPreferencesKey("chart_skin")
        val CHART_BACKGROUND = longPreferencesKey("chart_background")
        val CHECKLIST = stringPreferencesKey("pre_trade_checklist_json")
        val HIDDEN_INDICATORS = stringPreferencesKey("hidden_chart_indicators_json")
        val PINNED_DRAWING_TOOLS = stringPreferencesKey("pinned_drawing_tools")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = runCatching {
                ThemeMode.valueOf(p[Keys.THEME] ?: ThemeMode.NIGHT.name)
            }.getOrDefault(ThemeMode.NIGHT),
            uiStyle = runCatching {
                UiStyle.valueOf(p[Keys.UI_STYLE] ?: UiStyle.BENTO.name)
            }.getOrDefault(UiStyle.BENTO),
            themeBackground = p[Keys.THEME_BACKGROUND].orEmpty(),
            themeFilled = p[Keys.THEME_FILLED].orEmpty(),
            language = AppLanguage.fromTag(p[Keys.LANGUAGE]),
            hiddenPairs = p[Keys.HIDDEN_PAIRS]
                ?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
            activeProvider = p[Keys.ACTIVE_PROVIDER] ?: "demo",
            providers = decodeProviders(p[Keys.PROVIDERS]),
            telegramBotToken = p[Keys.TELEGRAM_TOKEN].orEmpty(),
            telegramChatId = p[Keys.TELEGRAM_CHAT].orEmpty(),
            baleBotToken = p[Keys.BALE_TOKEN].orEmpty(),
            baleChatId = p[Keys.BALE_CHAT].orEmpty(),
            candleBull = p[Keys.CANDLE_BULL] ?: 0xFF0AB312,
            candleBear = p[Keys.CANDLE_BEAR] ?: 0xFF0F0F0F,
            candleAppearance = CandleAppearance.decode(p[Keys.CANDLE_APPEARANCE], p[Keys.CANDLE_BULL] ?: 0xFF0AB312, p[Keys.CANDLE_BEAR] ?: 0xFF0F0F0F),
            chartSkin = p[Keys.CHART_SKIN] ?: "steel",
            chartBackground = p[Keys.CHART_BACKGROUND] ?: 0L,
            chartDrawings = p[Keys.CHART_DRAWINGS] ?: "{}",
            checklist = p[Keys.CHECKLIST] ?: "{}",
            hiddenIndicators = p[Keys.HIDDEN_INDICATORS] ?: "{}",
            pinnedDrawingTools = p[Keys.PINNED_DRAWING_TOOLS] ?: "",
        )
    }

    suspend fun setTheme(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME] = mode.name }
    }

    /** The phone-wide choice between the two UIs; both keep their own themes. */
    suspend fun setUiStyle(style: UiStyle) {
        context.dataStore.edit { it[Keys.UI_STYLE] = style.name }
    }

    /** The custom pair: both colors, one write, and the mode flip to CUSTOM. */
    suspend fun setCustomTheme(backgroundHex: String, filledHex: String) {
        fun normalize(value: String): String? {
            val raw = value.trim().removePrefix("#")
            if (!Regex("[0-9a-fA-F]{6}").matches(raw)) return null
            return "#" + raw.uppercase()
        }
        val background = normalize(backgroundHex) ?: return
        val filled = normalize(filledHex) ?: return
        context.dataStore.edit {
            it[Keys.THEME_BACKGROUND] = background
            it[Keys.THEME_FILLED] = filled
            it[Keys.THEME] = ThemeMode.CUSTOM.name
        }
    }

    /** Chart skin plus the candle pair that goes with it, in one write. */
    suspend fun setChartSkin(id: String, bull: Long, bear: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CHART_SKIN] = id
            val appearance = CandleAppearance.decode(prefs[Keys.CANDLE_APPEARANCE], prefs[Keys.CANDLE_BULL] ?: 0xFF0AB312, prefs[Keys.CANDLE_BEAR] ?: 0xFF0F0F0F)
            prefs[Keys.CANDLE_APPEARANCE] = appearance.withColors(bull, bear).encode()
            prefs[Keys.CANDLE_BULL] = bull
            prefs[Keys.CANDLE_BEAR] = bear
        }
    }

    /** Chart background override; 0 goes back to the skin's own surface. */
    suspend fun setChartBackground(argb: Long) {
        context.dataStore.edit { prefs ->
            if (argb == 0L) prefs.remove(Keys.CHART_BACKGROUND) else prefs[Keys.CHART_BACKGROUND] = argb
        }
    }

    suspend fun setCandleColors(bull: Long, bear: Long) = updateCandleAppearance { it.withColors(bull, bear) }

    suspend fun updateCandleAppearance(transform: (CandleAppearance) -> CandleAppearance) {
        context.dataStore.edit { prefs ->
            val current = CandleAppearance.decode(prefs[Keys.CANDLE_APPEARANCE], prefs[Keys.CANDLE_BULL] ?: 0xFF0AB312, prefs[Keys.CANDLE_BEAR] ?: 0xFF0F0F0F)
            val next = transform(current)
            prefs[Keys.CANDLE_APPEARANCE] = next.encode()
            prefs[Keys.CANDLE_BULL] = next.bodyUp
            prefs[Keys.CANDLE_BEAR] = next.bodyDown
        }
    }

    /** Stores the pre-trade checklist: what is planned and what has been ticked. */
    suspend fun setChecklist(json: String) {
        context.dataStore.edit { prefs -> prefs[Keys.CHECKLIST] = json }
    }

    /** Read and modify the shared checklist in one DataStore transaction. */
    suspend fun updateChecklist(transform: (String) -> String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CHECKLIST] = transform(prefs[Keys.CHECKLIST] ?: "{}")
        }
    }

    /** Stores the whole drawing map (one JSON object keyed by symbol). */
    suspend fun setChartDrawings(json: String) {
        context.dataStore.edit { prefs -> prefs[Keys.CHART_DRAWINGS] = json }
    }

    /** Modify the map within the DataStore transaction, without clobbering another chart. */
    suspend fun updateChartDrawings(transform: (String) -> String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CHART_DRAWINGS] = transform(prefs[Keys.CHART_DRAWINGS] ?: "{}")
        }
    }

    /**
     * Pins or unpins one drawing tool, inside the DataStore transaction.
     *
     * The rail and the toolbar both read [AppSettings.pinnedDrawingTools], so a pin
     * made from either surface is the same pin — and reading the current value in
     * the transaction means two quick taps cannot drop one of them.
     */
    suspend fun togglePinnedDrawingTool(id: String) {
        if (id.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.PINNED_DRAWING_TOOLS] ?: "")
                .split(',').map(String::trim).filter(String::isNotEmpty).toMutableList()
            if (!current.remove(id)) current += id
            prefs[Keys.PINNED_DRAWING_TOOLS] = current.joinToString(",")
        }
    }

    suspend fun setHiddenPairs(pairs: List<String>) {
        context.dataStore.edit { it[Keys.HIDDEN_PAIRS] = pairs.joinToString(",") }
    }

    /**
     * Hides or shows one attachment, atomically.
     *
     * The change is applied *inside* DataStore's own transaction, reading the
     * current map there rather than before the write: two eyes tapped in quick
     * succession (or the phone and the dashboard at once) each read the map
     * before the other's write and the second one dropped the first.
     */
    suspend fun setIndicatorHidden(symbol: String, interval: String, id: String, hidden: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.HIDDEN_INDICATORS] = HiddenIndicators.setHidden(
                prefs[Keys.HIDDEN_INDICATORS], symbol, interval, id, hidden,
            )
        }
    }

    suspend fun setActiveProvider(id: String) {
        context.dataStore.edit { it[Keys.ACTIVE_PROVIDER] = id }
    }

    suspend fun saveTelegram(token: String, chat: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TELEGRAM_TOKEN] = token.trim()
            prefs[Keys.TELEGRAM_CHAT] = chat.trim()
        }
    }

    suspend fun saveBale(token: String, chat: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BALE_TOKEN] = token.trim()
            prefs[Keys.BALE_CHAT] = chat.trim()
        }
    }

    suspend fun saveMessaging(
        telegramToken: String,
        telegramChat: String,
        baleToken: String,
        baleChat: String,
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TELEGRAM_TOKEN] = telegramToken.trim()
            prefs[Keys.TELEGRAM_CHAT] = telegramChat.trim()
            prefs[Keys.BALE_TOKEN] = baleToken.trim()
            prefs[Keys.BALE_CHAT] = baleChat.trim()
        }
    }

    suspend fun saveProvider(config: ProviderConfig, makeActive: Boolean) {
        context.dataStore.edit { prefs ->
            val current = decodeProviders(prefs[Keys.PROVIDERS]).toMutableMap()
            if (config.apiKey.isBlank() && config.baseUrl.isBlank() && config.model.isBlank()) {
                current.remove(config.id)
            } else {
                current[config.id] = config
            }
            prefs[Keys.PROVIDERS] = encodeProviders(current)
            if (makeActive) prefs[Keys.ACTIVE_PROVIDER] = config.id
        }
    }

    suspend fun removeProvider(id: String) {
        context.dataStore.edit { prefs ->
            val current = decodeProviders(prefs[Keys.PROVIDERS]).toMutableMap()
            current.remove(id)
            prefs[Keys.PROVIDERS] = encodeProviders(current)
            if (prefs[Keys.ACTIVE_PROVIDER] == id) prefs[Keys.ACTIVE_PROVIDER] = "demo"
        }
    }

    private fun decodeProviders(raw: String?): Map<String, ProviderConfig> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            obj.keys().asSequence().associateWith { key ->
                val o = obj.getJSONObject(key)
                ProviderConfig(
                    id = key,
                    apiKey = o.optString("apiKey"),
                    model = o.optString("model"),
                    baseUrl = o.optString("baseUrl"),
                    active = o.optBoolean("active"),
                )
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeProviders(map: Map<String, ProviderConfig>): String {
        val obj = JSONObject()
        map.forEach { (id, c) ->
            obj.put(id, JSONObject()
                .put("apiKey", c.apiKey)
                .put("model", c.model)
                .put("baseUrl", c.baseUrl)
                .put("active", c.active))
        }
        return obj.toString()
    }
}
