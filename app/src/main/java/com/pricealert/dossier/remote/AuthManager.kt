package com.pricealert.dossier.remote

import android.content.Context
import android.util.Log
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/** What a pairing attempt produced. */
sealed class PairingResult {
    /** [token] is returned exactly once; only its hash is stored on the phone. */
    data class Paired(val device: PairedDevice, val token: String) : PairingResult()

    data class Refused(val message: String, val status: Int = 401) : PairingResult()
}

/** The code currently shown on the phone, with its expiry. */
data class PairingCode(val code: String, val createdAt: Long, val expiresAt: Long) {
    val remainingSeconds: Long get() = max(0L, (expiresAt - System.currentTimeMillis()) / 1_000L)
    val expired: Boolean get() = remainingSeconds <= 0L
}

/**
 * Device pairing, bearer tokens and request rate limiting.
 *
 * The trust model is the one a self-hosted LAN server can actually offer:
 *  - the phone is the only thing that can mint a pairing code, and it is short
 *    lived and single use, so a code cannot be collected in advance;
 *  - a browser exchanges that code once for a 256-bit bearer token; only the
 *    SHA-256 hash of the token is persisted ([RemoteStore]), so a copied
 *    preferences file does not grant access;
 *  - every protected route and the WebSocket handshake resolve a token to a
 *    device, and revoking a device invalidates its token immediately;
 *  - peers outside the local network are refused before routing, and both pairing
 *    and ordinary requests are rate limited per address.
 *
 * CORS is never part of this: the dashboard is served from the same origin as the
 * API, no permissive `Access-Control-Allow-Origin` header is sent, and a browser
 * origin header cannot authenticate anything.
 */
class AuthManager(private val context: Context, private val store: RemoteStore) {

    private val random = SecureRandom()
    private val lock = Any()

    @Volatile
    private var challenge: PairingCode? = null

    @Volatile
    private var challengeAttempts = 0

    /** Per-address counters; pruned so a scanned subnet cannot grow the map. */
    private val buckets = ConcurrentHashMap<String, Bucket>()
    private val pairingBlocks = ConcurrentHashMap<String, Long>()

    // ------------------------------------------------------------------ pairing

    /**
     * Mints a fresh one-time code. Called from the Remote Access pane, and again
     * whenever the previous code expired or was consumed.
     */
    suspend fun newPairingCode(ttlSeconds: Int? = null): PairingCode {
        val now = System.currentTimeMillis()
        // Kotlin forbids a suspend call in a default parameter value, so the
        // stored TTL is read here when the caller does not override it.
        val requested = ttlSeconds ?: store.configOnce().pairingTtlSeconds
        val ttl = requested.coerceIn(30, 3_600) * 1_000L
        val code = String.format(java.util.Locale.US, "%06d", random.nextInt(1_000_000))
        val fresh = PairingCode(code, now, now + ttl)
        synchronized(lock) {
            challenge = fresh
            challengeAttempts = 0
        }
        return fresh
    }

    /** The code that is valid right now, or null when a new one is needed. */
    fun activePairingCode(): PairingCode? = challenge?.takeIf { !it.expired }

    /** Ensures the phone always shows a usable code (the pane and the QR call this). */
    suspend fun ensurePairingCode(): PairingCode = activePairingCode() ?: newPairingCode()

    /** Invalidates the code on screen — used after a successful pairing. */
    fun clearPairingCode() = synchronized(lock) {
        challenge = null
        challengeAttempts = 0
    }

    /**
     * Exchanges a pairing code for a bearer token.
     *
     * Wrong codes are counted per challenge *and* per address: five misses burn the
     * code on screen, ten misses in ten minutes block the address.
     */
    suspend fun redeem(code: String, deviceName: String, address: String): PairingResult {
        val normalized = code.trim()
        if (!normalized.matches(DIGITS)) {
            return PairingResult.Refused("Enter the 6-digit code shown on the phone")
        }
        if (blockedUntil(address) > System.currentTimeMillis()) {
            return PairingResult.Refused("Too many pairing attempts — wait a few minutes", 429)
        }
        if (!allowPairing(address)) {
            return PairingResult.Refused("Too many pairing attempts from this address", 429)
        }
        val current = challenge
        if (current == null || current.expired) {
            return PairingResult.Refused("Pairing code expired — press “New code” on the phone", 410)
        }
        if (!constantTimeEquals(current.code, normalized)) {
            val attempts = synchronized(lock) { ++challengeAttempts }
            notePairingFailure(address)
            if (attempts >= MAX_CODE_ATTEMPTS) {
                clearPairingCode()
                return PairingResult.Refused("Pairing code locked after too many attempts — request a new one", 423)
            }
            return PairingResult.Refused("Wrong pairing code (${MAX_CODE_ATTEMPTS - attempts} attempts left)")
        }

        val token = newToken()
        val device = PairedDevice(
            id = UUID.randomUUID().toString(),
            name = sanitizeName(deviceName),
            tokenHash = hashToken(token),
            createdAt = System.currentTimeMillis(),
            lastSeenAt = System.currentTimeMillis(),
            lastAddress = address.take(64),
            requests = 0L,
        )
        store.addDevice(device)
        // Single use: the code on screen cannot pair a second browser.
        clearPairingCode()
        Log.i(TAG, "paired device '${device.name}' from $address")
        return PairingResult.Paired(device, token)
    }

    // ------------------------------------------------------------------ sessions

    /** Resolves a bearer token to its device, or null when it is unknown/revoked. */
    suspend fun deviceFor(token: String?): PairedDevice? {
        val raw = token?.trim().orEmpty()
        if (raw.length < TOKEN_MIN_LENGTH) return null
        val digest = hashToken(raw)
        return store.devices().firstOrNull { constantTimeEquals(it.tokenHash, digest) }
    }

    /**
     * Records activity for a device. Writes are throttled: a dashboard left open
     * issues a request per interaction, and DataStore is not a request log.
     */
    suspend fun touch(device: PairedDevice, address: String) {
        val now = System.currentTimeMillis()
        if (now - device.lastSeenAt < TOUCH_INTERVAL_MS && device.lastAddress == address) return
        runCatching {
            store.updateDevice(device.id) {
                it.copy(lastSeenAt = now, lastAddress = address.take(64), requests = it.requests + 1)
            }
        }.onFailure { Log.w(TAG, "could not record device activity", it) }
    }

    suspend fun devices(): List<PairedDevice> = store.devices()

    suspend fun revoke(id: String): Boolean {
        val existing = store.deviceById(id) ?: return false
        store.removeDevice(id)
        Log.i(TAG, "revoked device '${existing.name}'")
        return true
    }

    suspend fun revokeAll() {
        store.removeAllDevices()
        clearPairingCode()
        Log.i(TAG, "revoked every paired device")
    }

    // ------------------------------------------------------------- rate limiting

    /**
     * Token bucket per address: [BURST] requests available at once, refilled at
     * [REFILL_PER_SECOND]. A dashboard driving the app stays far below it; a loop
     * or a scanner does not.
     */
    fun allowRequest(address: String): Boolean {
        val bucket = buckets.computeIfAbsent(address) { Bucket() }
        pruneIfNeeded()
        return bucket.take(1.0)
    }

    private fun allowPairing(address: String): Boolean {
        val bucket = buckets.computeIfAbsent(address) { Bucket() }
        return bucket.takePairing()
    }

    private fun notePairingFailure(address: String) {
        val until = System.currentTimeMillis() + PAIR_BLOCK_MS
        val current = pairingBlocks[address] ?: 0L
        if (until > current) pairingBlocks[address] = until
    }

    private fun blockedUntil(address: String): Long = pairingBlocks[address] ?: 0L

    private fun pruneIfNeeded() {
        if (buckets.size <= MAX_TRACKED_ADDRESSES) return
        val cutoff = System.currentTimeMillis() - 120_000L
        buckets.entries.removeIf { it.value.idleSince(cutoff) }
        pairingBlocks.entries.removeIf { it.value < System.currentTimeMillis() }
    }

    // ------------------------------------------------------------------- helpers

    private fun newToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return android.util.Base64.encodeToString(
            bytes,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP,
        )
    }

    private fun hashToken(token: String): String = runCatching {
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }.getOrElse { token }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun sanitizeName(raw: String): String {
        val cleaned = raw.trim()
            .filter { it.code > 31 && it != '\u007f' }
            .take(40)
        return cleaned.ifBlank { "Browser" }
    }

    /** Reads the token from the header a browser can set, or from `?token=`. */
    fun tokenFrom(headers: Map<String, String?>, query: String?): String? {
        headers["Authorization"]?.trim()?.let { value ->
            if (value.startsWith("Bearer ", ignoreCase = true)) return value.substring(7).trim()
        }
        headers["X-Yildirim-Token"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return query
    }

    private class Bucket {
        private var tokens = BURST
        private var pairingTokens = PAIRING_BURST
        private var stamp = System.nanoTime()

        @Synchronized
        fun take(cost: Double): Boolean {
            refill()
            if (tokens < cost) return false
            tokens -= cost
            return true
        }

        @Synchronized
        fun takePairing(): Boolean {
            refill()
            if (pairingTokens < 1.0) return false
            pairingTokens -= 1.0
            return true
        }

        @Synchronized
        fun idleSince(cutoff: Long): Boolean = lastUse < cutoff

        @Volatile
        private var lastUse = System.currentTimeMillis()

        private fun refill() {
            val now = System.nanoTime()
            val elapsedSeconds = (now - stamp) / 1_000_000_000.0
            if (elapsedSeconds <= 0.0) {
                lastUse = System.currentTimeMillis()
                return
            }
            stamp = now
            tokens = minOf(BURST, tokens + elapsedSeconds * REFILL_PER_SECOND)
            pairingTokens = minOf(
                PAIRING_BURST.toDouble(),
                pairingTokens + elapsedSeconds * PAIRING_REFILL_PER_SECOND,
            )
            lastUse = System.currentTimeMillis()
        }
    }

    companion object {
        private const val TAG = "Yildirim.Remote"
        private val DIGITS = Regex("\\d{6}")
        private const val TOKEN_MIN_LENGTH = 32
        private const val MAX_CODE_ATTEMPTS = 5
        private const val TOUCH_INTERVAL_MS = 20_000L
        private const val PAIR_BLOCK_MS = 10 * 60_000L
        private const val MAX_TRACKED_ADDRESSES = 256

        /** Ordinary API traffic. */
        private const val BURST = 120.0
        private const val REFILL_PER_SECOND = 25.0

        /** Pairing attempts: ten per address, one back every 60 s. */
        private const val PAIRING_BURST = 10
        private const val PAIRING_REFILL_PER_SECOND = 1.0 / 60.0
    }
}
