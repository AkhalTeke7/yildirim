package com.pricealert.dossier.backtest

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.pricealert.dossier.data.local.Candle

/**
 * App-private, indexed M1 store. Each downloaded day is committed atomically.
 *
 * Import is one transaction with **one compiled statement** bound per row: that is
 * the fast path on Android (the JNI crossing is what costs, so the statement is
 * compiled once, never per row). [DukascopyDownload] decodes Dukascopy's day
 * files into plain candle lists, so nothing here knows which provider wrote them;
 * the database is named after the replay, not after the vendor it started with.
 */
internal class ReplayStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "replay-m1.db", null, 1) {
    companion object {
        /** Rows between cancellation checks: small enough to feel instant. */
        private const val CANCEL_STRIDE = 2_048

        @Volatile private var shared: ReplayStore? = null
        fun instance(context: Context): ReplayStore = shared ?: synchronized(this) {
            shared ?: ReplayStore(context.applicationContext).also { shared = it }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bars (symbol TEXT NOT NULL, time INTEGER NOT NULL, o REAL NOT NULL, h REAL NOT NULL, l REAL NOT NULL, c REAL NOT NULL, v REAL NOT NULL, PRIMARY KEY(symbol,time)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE periods (symbol TEXT NOT NULL, period TEXT NOT NULL, PRIMARY KEY(symbol,period)) WITHOUT ROWID")
    }

    /**
     * The bar guard is (re)created on every open, not only for a new database.
     *
     * A trigger lives inside the file, so a phone that already holds `replay-m1.db`
     * keeps the body it was created with — a fix written only in [onCreate] would
     * reach new installs and nobody else. Dropping and recreating it here is
     * idempotent and costs one statement per open; the tables are untouched.
     *
     * A revised minute is skipped, not raised: the provider re-publishes the
     * trailing months on every download, and `RAISE(ABORT)` turned one changed bar
     * into a failed day, a failed month and a download that stopped with SQLite's
     * message on screen. The first copy of a bar still wins.
     */
    override fun onOpen(db: SQLiteDatabase) {
        db.execSQL("DROP TRIGGER IF EXISTS reject_conflicting")
        db.execSQL("""CREATE TRIGGER reject_conflicting BEFORE INSERT ON bars WHEN EXISTS
            (SELECT 1 FROM bars WHERE symbol=NEW.symbol AND time=NEW.time AND (o!=NEW.o OR h!=NEW.h OR l!=NEW.l OR c!=NEW.c OR v!=NEW.v))
            BEGIN SELECT RAISE(IGNORE); END""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { error("Unsupported historical database upgrade") }

    fun downloaded(symbol: String, period: String): Boolean = readableDatabase.rawQuery("SELECT 1 FROM periods WHERE symbol=? AND period=?", arrayOf(symbol, period)).use { it.moveToFirst() }

    /**
     * Commits one provider day inside a single transaction.
     *
     * [checkCancelled] is consulted every [CANCEL_STRIDE] rows, so pressing cancel
     * rolls the day back promptly instead of leaving the app busy until a whole
     * day of minutes finished. A repeated *or revised* minute is ignored, never
     * overwritten: the first honest copy of a bar wins, and a provider revision
     * cannot abort the download it arrived in.
     */
    fun importDay(
        symbol: String,
        day: String,
        bars: List<Candle>,
        progress: (Int) -> Unit = {},
        checkCancelled: () -> Unit,
    ): Int {
        if (bars.isEmpty()) return 0
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            val stmt = db.compileStatement("INSERT OR IGNORE INTO bars(symbol,time,o,h,l,c,v) VALUES(?,?,?,?,?,?,?)")
            var n = 0
            try {
                stmt.bindString(1, symbol)
                for (bar in bars) {
                    if (n % CANCEL_STRIDE == 0) checkCancelled()
                    n++
                    stmt.bindLong(2, bar.time)
                    stmt.bindDouble(3, bar.open)
                    stmt.bindDouble(4, bar.high)
                    stmt.bindDouble(5, bar.low)
                    stmt.bindDouble(6, bar.close)
                    stmt.bindDouble(7, bar.volume)
                    stmt.executeInsert()
                }
            } finally { stmt.close() }
            checkCancelled()
            db.execSQL("INSERT OR IGNORE INTO periods(symbol,period) VALUES(?,?)", arrayOf(symbol, day))
            db.setTransactionSuccessful()
            progress(n)
            return n
        } finally { db.endTransaction() }
    }

    fun deleteSymbol(symbol: String) {
        require(DukascopyProtocol.supported(symbol))
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM bars WHERE symbol=?", arrayOf(symbol))
            db.execSQL("DELETE FROM periods WHERE symbol=?", arrayOf(symbol))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** How many days of [month] (`YYYY-MM`) are already stored. */
    fun storedDays(symbol: String, month: String): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM periods WHERE symbol=? AND period LIKE ?", arrayOf(symbol, "$month-%")).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    fun first(symbol: String): Candle? = queryOne("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? ORDER BY time LIMIT 1", arrayOf(symbol))
    fun atOrAfter(symbol: String, time: Long): Candle? = queryOne("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? AND time>=? ORDER BY time LIMIT 1", arrayOf(symbol, time.toString()))
    fun next(symbol: String, time: Long): Candle? = queryOne("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? AND time>? ORDER BY time LIMIT 1", arrayOf(symbol, time.toString()))
    /** The newest stored bar: the replay's progress measures against it. */
    fun last(symbol: String): Candle? = queryOne("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? ORDER BY time DESC LIMIT 1", arrayOf(symbol))
    private fun queryOne(sql: String, args: Array<String>): Candle? = readableDatabase.rawQuery(sql, args).use { if (it.moveToFirst()) Candle(it.getLong(0), it.getDouble(1), it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5)) else null }
    fun window(symbol: String, time: Long, limit: Int = 500): List<Candle> {
        val result = mutableListOf<Candle>()
        readableDatabase.rawQuery("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? AND time<=? ORDER BY time DESC LIMIT ?", arrayOf(symbol, time.toString(), limit.coerceIn(1, 5000).toString())).use { c ->
            while (c.moveToNext()) result.add(Candle(c.getLong(0), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getDouble(5)))
        }
        return result.asReversed()
    }

    /** M1 bars strictly after [after] and before [until], oldest first. */
    fun range(symbol: String, after: Long, until: Long, limit: Int): List<Candle> {
        val result = mutableListOf<Candle>()
        readableDatabase.rawQuery(
            "SELECT time,o,h,l,c,v FROM bars WHERE symbol=? AND time>? AND time<? ORDER BY time LIMIT ?",
            arrayOf(symbol, after.toString(), until.toString(), limit.coerceIn(1, ReplayClock.CONTEXT_MAX_BARS).toString()),
        ).use { c ->
            while (c.moveToNext()) result.add(Candle(c.getLong(0), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getDouble(5)))
        }
        return result
    }

    /**
     * Aggregates a calendar lookback into the selected replay timeframe. Only the
     * most recent [ReplayClock.CONTEXT_MAX_BARS] chart candles are returned, so a
     * 1M replay still has days of context without pushing 130,000 candles at the
     * chart or the browser.
     *
     * The bucketing happens inside SQLite: one indexed pass groups the window,
     * and at most [ReplayClock.CONTEXT_MAX_BARS] rows cross into Kotlin (the
     * first open and last close of each bucket resolve against the covering
     * `(symbol, time)` primary key). Reading up to MAX_CONTEXT_M1 M1 rows into
     * candle objects — the old path — made every timeframe switch take seconds
     * on months of data. Bucket math matches [aggregateRevealed]: UTC−5 buckets,
     * partial buckets at the window edges stay partial.
     */
    fun aggregate(symbol: String, from: Long, until: Long, minutes: Int): List<Candle> {
        val span = ReplayClock.duration(minutes)
        val offset = ReplayClock.OFFSET_MS
        val sql = """
            SELECT bucket,
                   (SELECT o FROM bars first_bar WHERE first_bar.symbol = ? AND first_bar.time >= bucket AND first_bar.time >= $from AND first_bar.time < bucket + $span AND first_bar.time < $until ORDER BY first_bar.time LIMIT 1),
                   mxh, mnl,
                   (SELECT c FROM bars last_bar WHERE last_bar.symbol = ? AND last_bar.time >= bucket AND last_bar.time >= $from AND last_bar.time < bucket + $span AND last_bar.time < $until ORDER BY last_bar.time DESC LIMIT 1),
                   sv
            FROM (
                SELECT (time - $offset) / $span * $span + $offset AS bucket,
                       MAX(h) AS mxh, MIN(l) AS mnl, SUM(v) AS sv
                FROM bars
                WHERE symbol = ? AND time >= $from AND time < $until
                GROUP BY bucket
                ORDER BY bucket DESC
                LIMIT ${ReplayClock.CONTEXT_MAX_BARS}
            ) newest
            ORDER BY bucket
        """.trimIndent()
        val candles = mutableListOf<Candle>()
        readableDatabase.rawQuery(sql, arrayOf(symbol, symbol, symbol)).use { c ->
            while (c.moveToNext()) {
                candles.add(Candle(c.getLong(0), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getDouble(5)))
            }
        }
        return candles
    }

}
