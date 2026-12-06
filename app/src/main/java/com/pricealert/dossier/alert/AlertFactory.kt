package com.pricealert.dossier.alert

import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.normalizeNumber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Single source of truth for creating alerts — shared by the Alert form,
 * the Markets drag-line chart and AI-confirmed proposals. Mirrors the
 * website's getAlertInput()/makeAlert() validation and state decision.
 */
object AlertFactory {

    val CHANNELS = listOf("Phone", "Telegram", "Bale")

    suspend fun create(
        app: PriceAlertApp,
        pair: String,
        targetRaw: String,
        note: String,
        channel: String,
        editingId: String? = null,
        confirmationConfig: StructureConfirmationConfig? = null,
        confirmationMode: String? = null,
        triggerDirection: String? = null,
    ): Result<AlertEntity> {
        val normalized = normalizeNumber(targetRaw)
        val target = normalized.toDoubleOrNull()
        val meta = TRACKED_PAIRS.firstOrNull { it.pair == pair }
        when {
            meta == null -> return Result.failure(IllegalArgumentException("Unknown pair: $pair"))
            target == null || !target.isFinite() || target <= 0 ->
                return Result.failure(IllegalArgumentException("Enter a valid target price (e.g. 4168 or 1.2334)"))
            note.length > 500 ->
                return Result.failure(IllegalArgumentException("Note is limited to 500 characters"))
        }
        val safeChannel = channel.ifBlank { CHANNELS.first() }.let { c ->
            if (c in CHANNELS) c else CHANNELS.first()
        }
        return try {
            val precision = (normalized.split('.').getOrNull(1) ?: "").length
            // Prefer the already-streaming price (instant, no network round trip),
            // then the REST snapshot. Only when both fail is the direction guessed.
            val livePrice = app.tradingViewFeed.quotes.value[meta!!.symbol]?.price
                ?: runCatching { app.priceApi.fetchPrices()[meta.symbol]?.price }.getOrNull()
            val state = when (triggerDirection?.lowercase(Locale.ROOT)) {
                "above", "up" -> "up"
                "below", "down" -> "down"
                null, "", "target" -> if (livePrice == null || livePrice < target) "up" else "down"
                else -> return Result.failure(IllegalArgumentException("Unknown alert direction"))
            }
            val existing = editingId?.let { app.db.alertDao().byId(it) }
            val rawMode = confirmationMode ?: existing?.confirmationMode ?: StructureConfirmationConfig.MODE_NONE
            val inlineCfg = if (rawMode.startsWith("${StructureConfirmationConfig.MODE_MSS_1M}:")) {
                StructureCodec.config(rawMode.removePrefix("${StructureConfirmationConfig.MODE_MSS_1M}:"))
            } else null
            val mode = if (inlineCfg != null) StructureConfirmationConfig.MODE_MSS_1M else rawMode
            val config = (confirmationConfig ?: inlineCfg ?: existing?.let { StructureCodec.config(it.confirmationConfig) }
                ?: StructureConfirmationConfig.MSS_1M).normalized()
            if (mode !in setOf(StructureConfirmationConfig.MODE_NONE, StructureConfirmationConfig.MODE_MSS_1M)) {
                return Result.failure(IllegalArgumentException("Unknown alert condition: $mode"))
            }
            val entity = AlertEntity(
                id = editingId ?: UUID.randomUUID().toString(),
                pair = pair,
                target = target,
                targetInputValue = normalized,
                targetPrecision = precision,
                note = note.trim(),
                channel = safeChannel,
                symbol = meta.symbol,
                state = state,
                currentPrice = livePrice,
                enabled = 1,
                createdAt = existing?.createdAt ?: isoNow(),
                confirmationMode = mode,
                confirmationConfig = StructureCodec.config(config),
            )
            app.db.alertDao().upsert(entity)
            TradingViewStreamService.sync(app)
            Result.success(entity)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * A time alert: a vertical level on the chart, fired by the clock.
     *
     * It deliberately shares the alerts table with price alerts (one list, one
     * delivery path, one pause switch) but never inherits a price: `target` is the
     * epoch so the shared rows stay numeric, and `triggerTime` is the column the
     * engine compares. No quote is needed, so none is fetched.
     */
    suspend fun createTime(
        app: PriceAlertApp,
        pair: String,
        triggerTime: Long,
        note: String,
        channel: String,
        editingId: String? = null,
    ): Result<AlertEntity> {
        val meta = TRACKED_PAIRS.firstOrNull { it.pair == pair }
        when {
            meta == null -> return Result.failure(IllegalArgumentException("Unknown pair: $pair"))
            triggerTime <= 0L ->
                return Result.failure(IllegalArgumentException("Pick the moment the alert should fire"))
            triggerTime <= System.currentTimeMillis() ->
                return Result.failure(IllegalArgumentException("That moment has already passed"))
            note.length > 500 ->
                return Result.failure(IllegalArgumentException("Note is limited to 500 characters"))
        }
        val safeChannel = channel.ifBlank { CHANNELS.first() }.let { c ->
            if (c in CHANNELS) c else CHANNELS.first()
        }
        return try {
            val existing = editingId?.let { app.db.alertDao().byId(it) }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
                timeZone = TimeZone.getDefault()
            }.format(Date(triggerTime))
            val entity = AlertEntity(
                id = editingId ?: UUID.randomUUID().toString(),
                pair = pair,
                target = triggerTime.toDouble(),
                targetInputValue = stamp,
                targetPrecision = 0,
                note = note.trim(),
                channel = safeChannel,
                symbol = meta.symbol,
                kind = AlertEntity.KIND_TIME,
                state = "time",
                currentPrice = null,
                enabled = 1,
                createdAt = existing?.createdAt ?: isoNow(),
                confirmationMode = StructureConfirmationConfig.MODE_NONE,
                triggerTime = triggerTime,
            )
            app.db.alertDao().upsert(entity)
            TradingViewStreamService.sync(app)
            Result.success(entity)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun isoNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }
}
