package com.pricealert.dossier.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pricealert.dossier.data.ai.providerById
import com.pricealert.dossier.data.indicators.HiddenIndicators
import com.pricealert.dossier.ui.i18n.AppLanguage
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "price_alert_settings")

/** One locally-saved credential set — keys never leave the phone. */
data class ProviderConfig(
    val id: String,
    val apiKey: String = "",
    val model: String = "",
    val baseUrl: String = "",
    val active: Boolean = false,
)

/**
 * A named credential. A provider can hold several — a personal key next to a
 * work key, two accounts with different quotas — and each carries its own model,
 * because that is what the key pays for. The name is what the list shows, so two
 * OpenAI keys are told apart before either is used.
 *
 * [id] is stable (the provider id for the first key, then `openai-2`, `openai-3`
 * …) and is what [AppSettings.activeKey] points at; [providerId] says which
 * catalogue entry the credential speaks to.
 */
data class ProviderKey(
    val id: String,
    val providerId: String,
    val name: String,
    val apiKey: String = "",
    val model: String = "",
    val baseUrl: String = "",
)

fun ProviderKey.toConfig(): ProviderConfig =
    ProviderConfig(id = providerId, apiKey = apiKey, model = model, baseUrl = baseUrl)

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
    /** Every named credential, in the order they were added. */
    val keys: List<ProviderKey> = emptyList(),
    /** The credential chat uses: a [ProviderKey.id], or `demo` for the free channel. */
    val activeKey: String = "demo",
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
) {
    fun keyById(id: String): ProviderKey? = keys.firstOrNull { it.id == id }

    fun keysFor(providerId: String): List<ProviderKey> = keys.filter { it.providerId == providerId }

    /** The provider's first credential — what a one-key screen means by "the key". */
    fun primaryKey(providerId: String): ProviderKey? = keysFor(providerId).firstOrNull()

    /** The credential chat is using; null means the keyless demo channel. */
    val activeKeyOrNull: ProviderKey? get() = keyById(activeKey)

    /** The catalogue id behind [activeKey] — a key's provider, or `demo`. */
    val activeProviderId: String
        get() = activeKeyOrNull?.providerId ?: activeKey.ifBlank { "demo" }

    /**
     * The one-key view of the vault, for the screens that predate named keys:
     * each provider's first credential. New screens read [keys] directly.
     */
    val providers: Map<String, ProviderConfig>
        get() = keys.groupBy { it.providerId }
            .mapValues { (_, list) -> list.first().toConfig() }

    /** Kept for those same screens: the provider, not the credential, is active. */
    val activeProvider: String get() = activeProviderId
}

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
        val PROVIDER_KEYS = stringPreferencesKey("ai_provider_keys_json")
        val ACTIVE_KEY = stringPreferencesKey("ai_active_key")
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
            keys = decodeKeys(p[Keys.PROVIDER_KEYS], p[Keys.PROVIDERS]),
            activeKey = activeKeyOf(p[Keys.ACTIVE_KEY], p[Keys.ACTIVE_PROVIDER], p[Keys.PROVIDER_KEYS], p[Keys.PROVIDERS]),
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

    /**
     * Saves a credential. Without [keyId] it updates the provider's first key, or
     * creates one when the provider has none; [newKey] always creates one, which
     * is how a second key for the same provider is added. Names are numbered
     * here, so two OpenAI keys arrive as "OpenAI" and "OpenAI 2" and can be
     * renamed afterwards.
     */
    suspend fun saveKey(
        providerId: String,
        apiKey: String,
        model: String,
        baseUrl: String,
        keyId: String? = null,
        name: String = "",
        makeActive: Boolean = false,
        newKey: Boolean = false,
    ): ProviderKey? {
        var saved: ProviderKey? = null
        context.dataStore.edit { prefs ->
            val current = decodeKeys(prefs[Keys.PROVIDER_KEYS], prefs[Keys.PROVIDERS]).toMutableList()
            val existing = keyId?.let { id -> current.firstOrNull { it.id == id } }
            val target = if (newKey || existing == null) null else existing
            val next = when {
                target != null -> target.copy(
                    name = name.trim().ifBlank { target.name },
                    apiKey = apiKey.ifBlank { target.apiKey },
                    model = model.ifBlank { target.model },
                    baseUrl = baseUrl.ifBlank { target.baseUrl },
                )
                else -> ProviderKey(
                    id = autoKeyId(providerId, current),
                    providerId = providerId,
                    name = name.trim().ifBlank { autoKeyName(providerId, current) },
                    apiKey = apiKey,
                    model = model,
                    baseUrl = baseUrl,
                )
            }
            if (next.apiKey.isBlank() && next.baseUrl.isBlank() && next.model.isBlank()) {
                // An empty save for a provider with nothing stored is a no-op, not
                // a nameless ghost entry.
                saved = null
            } else {
                val index = current.indexOfFirst { it.id == next.id }
                if (index >= 0) current[index] = next else current.add(next)
                prefs[Keys.PROVIDER_KEYS] = encodeKeys(current)
                if (makeActive) prefs[Keys.ACTIVE_KEY] = next.id
                saved = next
            }
        }
        return saved
    }

    /**
     * "OpenAI", then "OpenAI 2", "OpenAI 3" — numbered by the lowest free number,
     * so deleting the second key and adding another reuses the name. The user can
     * rename it afterwards; this is only what the list reads as to start with.
     */
    private fun autoKeyName(providerId: String, keys: List<ProviderKey>): String {
        val base = providerById(providerId)?.name ?: providerId
        val taken = keys.filter { it.providerId == providerId }.map { it.name }.toSet()
        if (base !in taken) return base
        var index = 2
        while ("$base $index" in taken) index++
        return "$base $index"
    }

    /** The provider id for its first key, then `openai-2`, `openai-3` … */
    private fun autoKeyId(providerId: String, keys: List<ProviderKey>): String {
        val taken = keys.map { it.id }.toSet()
        if (providerId !in taken) return providerId
        var index = 2
        while ("$providerId-$index" in taken) index++
        return "$providerId-$index"
    }

    suspend fun renameKey(keyId: String, name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = decodeKeys(prefs[Keys.PROVIDER_KEYS], prefs[Keys.PROVIDERS]).toMutableList()
            val index = current.indexOfFirst { it.id == keyId }
            if (index >= 0) {
                current[index] = current[index].copy(name = clean)
                prefs[Keys.PROVIDER_KEYS] = encodeKeys(current)
            }
        }
    }

    suspend fun removeKey(keyId: String) {
        context.dataStore.edit { prefs ->
            val current = decodeKeys(prefs[Keys.PROVIDER_KEYS], prefs[Keys.PROVIDERS]).toMutableList()
            if (current.removeAll { it.id == keyId }) {
                prefs[Keys.PROVIDER_KEYS] = encodeKeys(current)
            }
            // Explicitly `demo`, not an absent preference: the old
            // `active_provider` still exists behind it and would win the fallback.
            if (prefs[Keys.ACTIVE_KEY].orEmpty() == keyId) prefs[Keys.ACTIVE_KEY] = "demo"
        }
    }

    suspend fun setActiveKey(keyId: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_KEY] = keyId.trim().ifBlank { "demo" }
        }
    }

    // ---- the one-key API the older screens and routes still speak ----------

    /** Upserts the provider's first credential; `clear` semantics live in the routes. */
    suspend fun saveProvider(config: ProviderConfig, makeActive: Boolean) {
        val existing = currentKeys().firstOrNull { it.providerId == config.id }
        if (config.apiKey.isBlank() && config.baseUrl.isBlank() && config.model.isBlank()) {
            removeProvider(config.id)
            return
        }
        saveKey(
            providerId = config.id,
            apiKey = config.apiKey,
            model = config.model,
            baseUrl = config.baseUrl,
            keyId = existing?.id,
            makeActive = makeActive,
        )
    }

    /** Drops every credential of one provider. */
    suspend fun removeProvider(id: String) {
        context.dataStore.edit { prefs ->
            val current = decodeKeys(prefs[Keys.PROVIDER_KEYS], prefs[Keys.PROVIDERS])
            val kept = current.filterNot { it.providerId == id || it.id == id }
            if (kept.size != current.size) prefs[Keys.PROVIDER_KEYS] = encodeKeys(kept)
            val active = prefs[Keys.ACTIVE_KEY] ?: prefs[Keys.ACTIVE_PROVIDER]
            if (active == id || kept.none { it.id == active }) prefs[Keys.ACTIVE_KEY] = "demo"
        }
    }

    /** Old callers name a provider; activation means its first credential. */
    suspend fun setActiveProvider(id: String) {
        val key = currentKeys().firstOrNull { it.providerId == id }
            ?: currentKeys().firstOrNull { it.id == id }
        setActiveKey(key?.id ?: if (id == "demo") "demo" else id)
    }

    private suspend fun currentKeys(): List<ProviderKey> = settings.first().keys

    // ---- storage ------------------------------------------------------------

    /**
     * Named credentials, with the pre-name layout read as the first step of the
     * migration: `ai_providers_json` held one config per provider, so each of
     * those becomes that provider's first key (same id, catalogue name, same
     * active flag). The first write stores the new list and the old object stops
     * being read.
     */
    private fun decodeKeys(rawKeys: String?, rawLegacy: String?): List<ProviderKey> {
        if (!rawKeys.isNullOrBlank()) {
            return runCatching {
                val array = JSONArray(rawKeys)
                (0 until array.length()).mapNotNull { index ->
                    val o = array.optJSONObject(index) ?: return@mapNotNull null
                    val providerId = o.optString("providerId").ifBlank { return@mapNotNull null }
                    ProviderKey(
                        id = o.optString("id").ifBlank { providerId },
                        providerId = providerId,
                        name = o.optString("name").ifBlank { providerById(providerId)?.name ?: providerId },
                        apiKey = o.optString("apiKey"),
                        model = o.optString("model"),
                        baseUrl = o.optString("baseUrl"),
                    )
                }
            }.getOrDefault(emptyList())
        }
        if (rawLegacy.isNullOrBlank()) return emptyList()
        return runCatching {
            val obj = JSONObject(rawLegacy)
            obj.keys().asSequence().mapNotNull { id ->
                val o = runCatching { obj.getJSONObject(id) }.getOrNull() ?: return@mapNotNull null
                val key = ProviderKey(
                    id = id,
                    providerId = id,
                    name = providerById(id)?.name ?: id,
                    apiKey = o.optString("apiKey"),
                    model = o.optString("model"),
                    baseUrl = o.optString("baseUrl"),
                )
                key.takeIf { it.apiKey.isNotBlank() || it.baseUrl.isNotBlank() || it.model.isNotBlank() }
            }.toList()
        }.getOrDefault(emptyList())
    }

    /** `ai_active_key`, or the old `active_provider` pointing at the migrated list. */
    private fun activeKeyOf(rawKey: String?, rawLegacyProvider: String?, rawKeys: String?, rawLegacy: String?): String {
        if (!rawKey.isNullOrBlank()) return rawKey
        val legacy = rawLegacyProvider.orEmpty().trim()
        if (legacy.isEmpty() || legacy == "demo") return "demo"
        val keys = decodeKeys(rawKeys, rawLegacy)
        return keys.firstOrNull { it.id == legacy }?.id
            ?: keys.firstOrNull { it.providerId == legacy }?.id
            ?: legacy
    }

    private fun encodeKeys(keys: List<ProviderKey>): String {
        val array = JSONArray()
        keys.forEach { key ->
            array.put(JSONObject()
                .put("id", key.id)
                .put("providerId", key.providerId)
                .put("name", key.name)
                .put("apiKey", key.apiKey)
                .put("model", key.model)
                .put("baseUrl", key.baseUrl))
        }
        return array.toString()
    }
}
