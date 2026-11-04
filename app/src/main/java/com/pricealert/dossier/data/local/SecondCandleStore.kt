package com.pricealert.dossier.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Locally observed quote candles, not historical data supplied by TradingView. */
class SecondCandleStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "second-candles.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE second_candles (
            symbol TEXT NOT NULL, time INTEGER NOT NULL,
            open REAL NOT NULL, high REAL NOT NULL, low REAL NOT NULL, close REAL NOT NULL,
            first_tick INTEGER NOT NULL, last_tick INTEGER NOT NULL,
            PRIMARY KEY (symbol, time)) WITHOUT ROWID""")
        db.execSQL("CREATE INDEX second_candles_time ON second_candles(time)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private var lastPrune = 0L

    /** Store every observed tick. Expired ticks and implausible future timestamps are ignored. */
    @Synchronized
    fun record(symbol: String, tickTime: Long, price: Double, now: Long = System.currentTimeMillis()): Boolean {
        if (symbol.isBlank() || !price.isFinite() || price <= 0 || tickTime < now - RETENTION_MS || tickTime > now + 60_000L) return false
        val bucket = Math.floorDiv(tickTime, 1000L) * 1000L
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("INSERT OR IGNORE INTO second_candles VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf(symbol, bucket, price, price, price, price, tickTime, tickTime))
            db.execSQL("""UPDATE second_candles SET
                open = CASE WHEN ? < first_tick THEN ? ELSE open END,
                high = MAX(high, ?), low = MIN(low, ?),
                close = CASE WHEN ? >= last_tick THEN ? ELSE close END,
                first_tick = MIN(first_tick, ?), last_tick = MAX(last_tick, ?)
                WHERE symbol = ? AND time = ?""",
                arrayOf(tickTime, price, price, price, tickTime, price, tickTime, tickTime, symbol, bucket))
            if (lastPrune == 0L || now - lastPrune >= PRUNE_INTERVAL_MS || now < lastPrune) {
                db.execSQL("DELETE FROM second_candles WHERE time < ?", arrayOf(now - RETENTION_MS))
                lastPrune = now
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    /** Fetch up to the requested number of 1s/5s/10s buckets, oldest first. */
    @Synchronized
    fun read(symbol: String, duration: Long, limit: Int, now: Long = System.currentTimeMillis()): List<Candle> {
        require(duration in setOf(1_000L, 5_000L, 10_000L))
        val cutoff = now - RETENTION_MS
        // At most duration/1000 source candles fit in a target bucket. Selecting
        // the newest rows also works for sparse markets with long empty gaps.
        val sourceLimit = limit.coerceIn(1, 86_400) * (duration / 1000L).toInt()
        val grouped = linkedMapOf<Long, Candle>()
        readableDatabase.rawQuery(
            "SELECT time, open, high, low, close FROM (SELECT time, open, high, low, close FROM second_candles WHERE symbol = ? AND time >= ? AND time <= ? ORDER BY time DESC LIMIT ?) ORDER BY time",
            arrayOf(symbol, cutoff.toString(), now.toString(), sourceLimit.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val time = cursor.getLong(0)
                val bucket = Math.floorDiv(time, duration) * duration
                val open = cursor.getDouble(1)
                val high = cursor.getDouble(2)
                val low = cursor.getDouble(3)
                val close = cursor.getDouble(4)
                val old = grouped[bucket]
                grouped[bucket] = if (old == null) Candle(bucket, open, high, low, close)
                    else old.copy(high = maxOf(old.high, high), low = minOf(old.low, low), close = close)
            }
        }
        return grouped.values.toList().takeLast(limit)
    }

    /** Rebuild one target bucket from persisted seconds, including out-of-order ticks. */
    @Synchronized
    fun readBucket(symbol: String, duration: Long, tickTime: Long): Candle? {
        val bucket = Math.floorDiv(tickTime, duration) * duration
        var result: Candle? = null
        readableDatabase.rawQuery(
            "SELECT open, high, low, close FROM second_candles WHERE symbol = ? AND time >= ? AND time < ? ORDER BY time",
            arrayOf(symbol, bucket.toString(), (bucket + duration).toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val old = result
                val open = cursor.getDouble(0); val high = cursor.getDouble(1)
                val low = cursor.getDouble(2); val close = cursor.getDouble(3)
                result = if (old == null) Candle(bucket, open, high, low, close)
                    else old.copy(high = maxOf(old.high, high), low = minOf(old.low, low), close = close)
            }
        }
        return result
    }

    /** Prune all symbols at startup too, including those no longer subscribed. */
    @Synchronized
    fun prune(now: Long = System.currentTimeMillis()) {
        writableDatabase.execSQL("DELETE FROM second_candles WHERE time < ?", arrayOf(now - RETENTION_MS))
        lastPrune = now
    }

    companion object {
        const val RETENTION_MS = 24L * 60L * 60L * 1000L
        private const val PRUNE_INTERVAL_MS = 60_000L
    }
}
