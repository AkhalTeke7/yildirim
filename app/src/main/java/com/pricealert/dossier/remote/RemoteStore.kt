package com.pricealert.dossier.remote

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.remoteAccessStore: DataStore<Preferences> by preferencesDataStore(name = "remote_access")

/**
 * Persistent state of the Remote Access feature.
 *
 * Deliberately a second DataStore file next to [com.pricealert.dossier.data.SettingsStore]
 * and not a new Room table: paired browsers are credentials for this feature, not
 * application data, and the settings store already keeps its structured values as
 * one JSON string (`ai_providers_json`), so the convention is the same. No second
 * database is created and no migration is needed.
 */
class RemoteStore(private val context: Context) {

    private object Keys {
        val PORT = intPreferencesKey("server_port")
        val HOSTNAME = stringPreferencesKey("server_hostname")
        val AUTO_START = booleanPreferencesKey("server_auto_start")
        val DEVICES = stringPreferencesKey("paired_devices_json")
        val PAIRING_TTL_SECONDS = intPreferencesKey("pairing_ttl_seconds")
    }

    val config: Flow<RemoteConfig> = context.remoteAccessStore.data.map { prefs ->
        RemoteConfig(
            port = (prefs[Keys.PORT] ?: DEFAULT_PORT).coerceIn(PORT_RANGE.first, PORT_RANGE.last),
            hostname = runCatching { RemoteHostname.normalize(prefs[Keys.HOSTNAME] ?: RemoteHostname.DEFAULT) }
                .getOrDefault(RemoteHostname.DEFAULT),
            autoStart = prefs[Keys.AUTO_START] ?: false,
            pairingTtlSeconds = (prefs[Keys.PAIRING_TTL_SECONDS] ?: DEFAULT_PAIRING_TTL_SECONDS)
                .coerceIn(60, 3_600),
        )
    }

    suspend fun configOnce(): RemoteConfig = config.first()

    suspend fun setPort(port: Int) {
        val safe = port.coerceIn(PORT_RANGE.first, PORT_RANGE.last)
        context.remoteAccessStore.edit { it[Keys.PORT] = safe }
    }

    suspend fun setHostname(raw: String) {
        val name = RemoteHostname.normalize(raw)
        context.remoteAccessStore.edit { it[Keys.HOSTNAME] = name }
    }

    suspend fun setAutoStart(enabled: Boolean) {
        context.remoteAccessStore.edit { it[Keys.AUTO_START] = enabled }
    }

    suspend fun setPairingTtl(seconds: Int) {
        context.remoteAccessStore.edit { it[Keys.PAIRING_TTL_SECONDS] = seconds.coerceIn(60, 3_600) }
    }

    // ------------------------------------------------------------- paired devices

    suspend fun devices(): List<PairedDevice> = decode(context.remoteAccessStore.data.first()[Keys.DEVICES])

    /**
     * The paired devices as a flow.
     *
     * The Remote Access pane, the foreground notification and every connected
     * browser all watch this, so a revocation on the phone shows up in the
     * dashboard without anyone asking for it — and the other way round.
     */
    val pairedDevices: Flow<List<PairedDevice>> =
        context.remoteAccessStore.data.map { prefs -> decode(prefs[Keys.DEVICES]) }

    suspend fun deviceById(id: String): PairedDevice? = devices().firstOrNull { it.id == id }

    suspend fun deviceByTokenHash(hash: String): PairedDevice? =
        devices().firstOrNull { it.tokenHash == hash }

    suspend fun addDevice(device: PairedDevice) = write { current ->
        // One row per id: re-pairing the same browser replaces its old token.
        (current.filterNot { it.id == device.id } + device)
            .sortedByDescending { it.createdAt }
            .take(MAX_DEVICES)
    }

    suspend fun updateDevice(id: String, transform: (PairedDevice) -> PairedDevice) = write { current ->
        current.map { if (it.id == id) transform(it) else it }
    }

    suspend fun removeDevice(id: String) = write { current -> current.filterNot { it.id == id } }

    suspend fun removeAllDevices() = write { emptyList() }

    private suspend fun write(transform: (List<PairedDevice>) -> List<PairedDevice>) {
        context.remoteAccessStore.edit { prefs ->
            prefs[Keys.DEVICES] = encode(transform(decode(prefs[Keys.DEVICES])))
        }
    }

    private fun decode(raw: String?): List<PairedDevice> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                val hash = o.optString("tokenHash")
                val id = o.optString("id")
                if (hash.isBlank() || id.isBlank()) return@mapNotNull null
                PairedDevice(
                    id = id,
                    name = o.optString("name").ifBlank { "Browser" }.take(60),
                    tokenHash = hash,
                    createdAt = o.optLong("createdAt"),
                    lastSeenAt = o.optLong("lastSeenAt"),
                    lastAddress = o.optString("lastAddress").take(64),
                    requests = o.optLong("requests"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encode(devices: List<PairedDevice>): String {
        val array = JSONArray()
        devices.forEach { device ->
            array.put(
                JSONObject()
                    .put("id", device.id)
                    .put("name", device.name)
                    .put("tokenHash", device.tokenHash)
                    .put("createdAt", device.createdAt)
                    .put("lastSeenAt", device.lastSeenAt)
                    .put("lastAddress", device.lastAddress)
                    .put("requests", device.requests),
            )
        }
        return array.toString()
    }

    companion object {
        const val DEFAULT_PORT = 8080
        val PORT_RANGE = 1024..65535
        const val DEFAULT_PAIRING_TTL_SECONDS = 300
        /** Hard cap so a forgotten browser list can never grow without bound. */
        const val MAX_DEVICES = 24
    }
}

/** What the server listens on, its local name, and whether it comes back. */
data class RemoteConfig(
    val port: Int = RemoteStore.DEFAULT_PORT,
    val hostname: String = RemoteHostname.DEFAULT,
    val autoStart: Boolean = false,
    val pairingTtlSeconds: Int = RemoteStore.DEFAULT_PAIRING_TTL_SECONDS,
)

/**
 * One browser that completed pairing.
 *
 * The bearer token is shown exactly once, at pairing time; only its SHA-256 hash
 * is kept here, so a copy of this file does not hand out access.
 */
data class PairedDevice(
    val id: String,
    val name: String,
    val tokenHash: String,
    val createdAt: Long,
    val lastSeenAt: Long = 0L,
    val lastAddress: String = "",
    val requests: Long = 0L,
)
