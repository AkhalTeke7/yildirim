package com.pricealert.dossier.data.admin

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** The last config the admin Worker handed out. */
data class GateState(
    /** feature key -> message shown when it is off. A key that is absent is ON. */
    val disabled: Map<String, String> = emptyMap(),
    val maintenance: Boolean = false,
    val maintenanceMessage: String = "",
    /** The installed build is older than the minimum the admin allows. */
    val updateRequired: Boolean = false,
    val updateUrl: String = "",
) {
    fun enabled(key: String): Boolean = key !in disabled
}

/**
 * The single place the rest of the app asks "is this feature allowed right now?".
 *
 * Fails OPEN: no network, no config yet, a malformed reply, an unknown key — all mean
 * "enabled", so an outage of the admin Worker can never take the app down. The last
 * good answer is cached on disk, so a feature that was switched off stays off after a
 * restart even while offline.
 */
object FeatureGate {
    private const val PREFS = "admin_gate"
    private const val KEY_STATE = "state"

    private val _state = MutableStateFlow(GateState())
    val state: StateFlow<GateState> = _state

    @Volatile private var loaded = false

    /** Safe to call from any thread, any number of times. */
    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STATE, null)
                if (raw != null) _state.value = decode(JSONObject(raw))
            }
            loaded = true
        }
    }

    fun isEnabled(key: String): Boolean = _state.value.enabled(key)

    /** Text for a blocked feature: the admin's own message, or a neutral default. */
    fun message(key: String): String =
        _state.value.disabled[key]?.takeIf { it.isNotBlank() }
            ?: "This feature is temporarily turned off by the administrator."

    fun update(context: Context, next: GateState) {
        _state.value = next
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_STATE, encode(next).toString()).apply()
        }
    }

    private fun encode(s: GateState) = JSONObject()
        .put("disabled", JSONObject(s.disabled))
        .put("maintenance", s.maintenance)
        .put("maintenanceMessage", s.maintenanceMessage)
        .put("updateRequired", s.updateRequired)
        .put("updateUrl", s.updateUrl)

    private fun decode(o: JSONObject): GateState {
        val d = o.optJSONObject("disabled")
        val map = buildMap { d?.keys()?.forEach { put(it, d.optString(it)) } }
        return GateState(
            disabled = map,
            maintenance = o.optBoolean("maintenance"),
            maintenanceMessage = o.optString("maintenanceMessage"),
            updateRequired = o.optBoolean("updateRequired"),
            updateUrl = o.optString("updateUrl"),
        )
    }
}
