package com.pricealert.dossier.backtest

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.pricealert.dossier.data.local.Candle
import java.io.File

/** App-private, indexed M1 store. Each download is committed atomically. */
internal class HistDataStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "histdata-m1.db", null, 1) {
    companion object {
        @Volatile private var shared: HistDataStore? = null
        fun instance(context: Context): HistDataStore = shared ?: synchronized(this) {
            shared ?: HistDataStore(context.applicationContext).also { shared = it }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bars (symbol TEXT NOT NULL, time INTEGER NOT NULL, o REAL NOT NULL, h REAL NOT NULL, l REAL NOT NULL, c REAL NOT NULL, v REAL NOT NULL, PRIMARY KEY(symbol,time)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE periods (symbol TEXT NOT NULL, period TEXT NOT NULL, PRIMARY KEY(symbol,period)) WITHOUT ROWID")
        db.execSQL("""CREATE TRIGGER reject_conflicting BEFORE INSERT ON bars WHEN EXISTS
            (SELECT 1 FROM bars WHERE symbol=NEW.symbol AND time=NEW.time AND (o!=NEW.o OR h!=NEW.h OR l!=NEW.l OR c!=NEW.c OR v!=NEW.v))
            BEGIN SELECT RAISE(ABORT,'conflicting historical candle'); END""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { error("Unsupported historical database upgrade") }

    fun downloaded(symbol: String, period: String): Boolean = readableDatabase.rawQuery("SELECT 1 FROM periods WHERE symbol=? AND period=?", arrayOf(symbol, period)).use { it.moveToFirst() }

    fun importArchive(
        symbol: String,
        period: String,
        file: File,
        progress: (Int) -> Unit = {},
        checkCancelled: () -> Unit,
    ): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val stmt = db.compileStatement("INSERT OR IGNORE INTO bars(symbol,time,o,h,l,c,v) VALUES(?,?,?,?,?,?,?)")
            var n = 0
            try {
                n = file.inputStream().use { input -> HistDataProtocol.readArchive(input, symbol, period, progress = progress) { bar ->
                    if (n++ % 1024 == 0) checkCancelled()
                    stmt.bindString(1, symbol); stmt.bindLong(2, bar.time)
                    stmt.bindDouble(3, bar.open); stmt.bindDouble(4, bar.high); stmt.bindDouble(5, bar.low); stmt.bindDouble(6, bar.close); stmt.bindDouble(7, bar.volume)
                    stmt.executeInsert()
                } }
            } finally { stmt.close() }
            checkCancelled()
            db.execSQL("INSERT OR IGNORE INTO periods(symbol,period) VALUES(?,?)", arrayOf(symbol, period))
            db.setTransactionSuccessful()
            return n
        } finally { db.endTransaction() }
    }

    fun deleteSymbol(symbol: String) {
        require(HistDataProtocol.supported(symbol))
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM bars WHERE symbol=?", arrayOf(symbol))
            db.execSQL("DELETE FROM periods WHERE symbol=?", arrayOf(symbol))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun first(symbol: String): Candle? = queryOne("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? ORDER BY time LIMIT 1", arrayOf(symbol))
    fun atOrAfter(symbol: String, time: Long): Candle? = queryOne("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? AND time>=? ORDER BY time LIMIT 1", arrayOf(symbol, time.toString()))
    fun next(symbol: String, time: Long): Candle? = queryOne("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? AND time>? ORDER BY time LIMIT 1", arrayOf(symbol, time.toString()))
    private fun queryOne(sql: String, args: Array<String>): Candle? = readableDatabase.rawQuery(sql, args).use { if (it.moveToFirst()) Candle(it.getLong(0), it.getDouble(1), it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5)) else null }
    fun window(symbol: String, time: Long, limit: Int = 500): List<Candle> {
        val result = mutableListOf<Candle>()
        readableDatabase.rawQuery("SELECT time,o,h,l,c,v FROM bars WHERE symbol=? AND time<=? ORDER BY time DESC LIMIT ?", arrayOf(symbol, time.toString(), limit.coerceIn(1, 5000).toString())).use { c ->
            while (c.moveToNext()) result.add(Candle(c.getLong(0), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getDouble(5)))
        }
        return result.asReversed()
    }
}
