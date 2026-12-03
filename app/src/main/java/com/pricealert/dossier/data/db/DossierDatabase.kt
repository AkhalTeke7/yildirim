package com.pricealert.dossier.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Index
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.ColumnInfo
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Journal trades — the website keeps these in localStorage; on device Room owns them. */
@Entity(tableName = "trades", indices = [Index(value = ["externalId"], unique = true)])
data class TradeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pair: String,
    val direction: String,
    val strategy: String,
    val entry: String,
    val exit: String,
    val pnl: String,
    val result: String,
    val note: String,
    val imagePath: String?,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "''") val timeframe: String = "",
    @ColumnInfo(defaultValue = "''") val risk: String = "",
    @ColumnInfo(defaultValue = "''") val entryReason: String = "",
    @ColumnInfo(defaultValue = "''") val exitReason: String = "",
    @ColumnInfo(defaultValue = "''") val emotion: String = "",
    @ColumnInfo(defaultValue = "''") val mistake: String = "",
    @ColumnInfo(defaultValue = "''") val externalId: String = "",
    @ColumnInfo(defaultValue = "''") val journalDate: String = "",
    @ColumnInfo(defaultValue = "'[]'") val strategiesJson: String = "[]",
    @ColumnInfo(defaultValue = "''") val tags: String = "",
    @ColumnInfo(defaultValue = "'[]'") val imagesJson: String = "[]",
    /**
     * The stop the position tool carried when the chart was sent to the journal.
     * Entry and exit already had columns; without this one the stop was drawn on
     * the picture and then lost, so the risk was only ever readable in `note`.
     */
    @ColumnInfo(defaultValue = "''") val stop: String = "",
    /**
     * The target the plan pointed at, kept apart from [exit] on purpose.
     *
     * [exit] is what the price *did* — a fill. A position tool still open on the
     * chart has a target it has not reached, and writing that number into [exit]
     * made the card show ENTRY, STOP and EXIT together on an entry whose result
     * was still `OPEN`: it read as a take-profit that had been hit and a stop at
     * the same time. A number that has not happened yet belongs in its own field.
     */
    @ColumnInfo(defaultValue = "''") val target: String = "",
    /**
     * The journal this entry is filed under — `live` (the chart rail), `backtest`
     * (a replay capture), or the id of a custom journal the trader created.
     * Room keeps the SQL default even after this lands so an upgrade never loses rows.
     */
    @ColumnInfo(defaultValue = "'live'") val journal: String = "live",
    /**
     * Every position box the chart carried when the entry was filed, as JSON.
     *
     * [entry] / [stop] / [target] can only describe one plan, and a chart with
     * several position tools has several. Filing the first box alone made the
     * journal settle the whole entry against that one box — and lose what the
     * candles had already decided for the others, so a box that had clearly been
     * stopped was filed as nothing at all while a sibling was still running.
     * Each box keeps its own levels and its own result here, and the entry is
     * settled from all of them. `[]` for a row that was typed by hand.
     */
    @ColumnInfo(defaultValue = "'[]'") val positionBoxesJson: String = "[]",
)

/** A journal folder: built-ins (`live`, `backtest`) plus any the trader creates. */
@Entity(tableName = "journal_folders")
data class JournalFolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long = 0L,
    /** 1 for Backtest/Live — built-ins cannot be renamed or deleted. */
    @ColumnInfo(defaultValue = "0") val builtin: Int = 0,
)

@Dao
interface TradeDao {
    @Query("SELECT * FROM trades ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades ORDER BY createdAt DESC")
    suspend fun allOnce(): List<TradeEntity>

    @Query("SELECT * FROM trades WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): TradeEntity?

    @Query("SELECT * FROM trades WHERE externalId = :externalId LIMIT 1")
    suspend fun byExternalId(externalId: String): TradeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(trade: TradeEntity): Long

    @Update
    suspend fun update(trade: TradeEntity)

    @Delete
    suspend fun delete(trade: TradeEntity)

    @Query("DELETE FROM trades")
    suspend fun clear()

    @Query("UPDATE trades SET strategy = :newName WHERE strategy = :oldName")
    suspend fun renameStrategy(oldName: String, newName: String)

    @Query("UPDATE trades SET journal = :to WHERE journal = :from")
    suspend fun rehomeJournal(from: String, to: String): Int
}

@Dao
interface JournalFolderDao {
    @Query("SELECT * FROM journal_folders ORDER BY builtin DESC, CASE id WHEN 'live' THEN 0 WHEN 'backtest' THEN 1 ELSE 2 END, createdAt ASC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<JournalFolderEntity>>

    @Query("SELECT * FROM journal_folders ORDER BY builtin DESC, CASE id WHEN 'live' THEN 0 WHEN 'backtest' THEN 1 ELSE 2 END, createdAt ASC, name COLLATE NOCASE ASC")
    suspend fun allOnce(): List<JournalFolderEntity>

    @Query("SELECT * FROM journal_folders WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): JournalFolderEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(folder: JournalFolderEntity)

    @Update
    suspend fun update(folder: JournalFolderEntity)

    @Query("DELETE FROM journal_folders WHERE id = :id AND builtin = 0")
    suspend fun deleteCustom(id: String): Int
}

/** Strategies managed by the trader; each trade stores the selected strategy name. */
@Entity(tableName = "journal_strategies")
data class JournalStrategyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val entryRules: String,
    val exitRules: String,
    val createdAt: Long,
)

@Dao
interface JournalStrategyDao {
    @Query("SELECT * FROM journal_strategies ORDER BY createdAt ASC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<JournalStrategyEntity>>

    @Query("SELECT * FROM journal_strategies ORDER BY createdAt ASC, name COLLATE NOCASE ASC")
    suspend fun allOnce(): List<JournalStrategyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(strategy: JournalStrategyEntity)

    @Query("DELETE FROM journal_strategies WHERE id = :id")
    suspend fun delete(id: String)
}

/** Locally-stored price alerts — owned entirely by the on-device Room database. */
@Entity(tableName = "alerts")
data class AlertEntity(
    @PrimaryKey val id: String,
    val pair: String,
    val target: Double,
    val targetInputValue: String,
    val targetPrecision: Int,
    val note: String,
    val channel: String,
    val symbol: String,
    /** "price" (a level crossing) or "time" (a vertical level: the clock fires it). */
    @ColumnInfo(defaultValue = "'price'") val kind: String = KIND_PRICE,
    val state: String,           // "up" (price must rise to target) or "down"
    val currentPrice: Double?,
    val enabled: Int = 1,
    val createdAt: String,
    /** The SQL default stays unchanged for Room schema compatibility; new alerts use none. */
    @ColumnInfo(defaultValue = "'mss5m'") val confirmationMode: String = "none",
    /** JSON encoding of StructureConfirmationConfig (zone radius + pivot filters). */
    @ColumnInfo(defaultValue = "'{}'") val confirmationConfig: String = "{}",
    /** Epoch ms when the zone was reached; 0 = still waiting for the zone. */
    @ColumnInfo(defaultValue = "0") val armedAt: Long = 0L,
    /** Open time of the last closed 1m candle pushed into the detector. */
    @ColumnInfo(defaultValue = "0") val lastClosedBarTime: Long = 0L,
    /** Persisted MarketStructureState JSON; empty until the first warm-up. */
    @ColumnInfo(defaultValue = "''") val structureState: String = "",
    /** Human-readable last pattern outcome, e.g. "Sweep rejected" / "Invalid break". */
    @ColumnInfo(defaultValue = "''") val lastStructureEvent: String = "",
    /**
     * Epoch ms a time alert fires at. A time alert has no price: `target` keeps
     * the epoch for the shared rows, and this column is the clock the engine
     * compares against, so the two kinds never drift apart.
     */
    @ColumnInfo(defaultValue = "0") val triggerTime: Long = 0L,
) {
    val isTimeAlert: Boolean get() = kind == KIND_TIME
    companion object {
        const val KIND_PRICE = "price"
        const val KIND_TIME = "time"
    }
}

@Dao
interface AlertDao {
    @Query("SELECT * FROM alerts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts ORDER BY createdAt DESC")
    suspend fun allOnce(): List<AlertEntity>

    @Query("SELECT * FROM alerts WHERE enabled = 1")
    suspend fun enabledOnce(): List<AlertEntity>

    /** Time alerts due at [now] or earlier; the room stays the single source. */
    @Query("SELECT * FROM alerts WHERE enabled = 1 AND kind = 'time' AND triggerTime > 0 AND triggerTime <= :now")
    suspend fun dueTimeAlerts(now: Long): List<AlertEntity>

    /** The nearest armed time alert, so the alarm can be scheduled ahead. */
    @Query("SELECT * FROM alerts WHERE enabled = 1 AND kind = 'time' AND triggerTime > :now ORDER BY triggerTime ASC LIMIT 1")
    suspend fun nextTimeAlert(now: Long): AlertEntity?

    @Query("SELECT * FROM alerts WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): AlertEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alert: AlertEntity)

    /**
     * Stage 1 of a two-stage alert. The `armedAt = 0` guard makes arming
     * idempotent even if a REST check and a live tick race each other.
     */
    @Query(
        "UPDATE alerts SET armedAt = :armedAt, lastClosedBarTime = 0, structureState = '', " +
            "lastStructureEvent = :status WHERE id = :id AND enabled = 1 AND armedAt = 0 " +
            "AND target = :target AND state = :direction AND confirmationConfig = :config AND confirmationMode = 'mss1m'"
    )
    suspend fun arm(id: String, armedAt: Long, status: String, target: Double, direction: String, config: String): Int

    /** A pause toggle never resurrects a row that was concurrently triggered/deleted. */
    @Query(
        "UPDATE alerts SET enabled = :enabled, " +
            "armedAt = CASE WHEN :enabled = 1 THEN 0 ELSE armedAt END, " +
            "lastClosedBarTime = CASE WHEN :enabled = 1 THEN 0 ELSE lastClosedBarTime END, " +
            "structureState = CASE WHEN :enabled = 1 THEN '' ELSE structureState END, " +
            "lastStructureEvent = CASE WHEN :enabled = 1 THEN '' ELSE lastStructureEvent END WHERE id = :id"
    )
    suspend fun setEnabled(id: String, enabled: Int): Int

    @Query(
        "UPDATE alerts SET lastClosedBarTime = :barTime, structureState = :state, " +
            "lastStructureEvent = :status WHERE id = :id AND enabled = 1 AND armedAt = :armedAt AND confirmationMode = 'mss1m'"
    )
    suspend fun saveStructure(id: String, armedAt: Long, barTime: Long, state: String, status: String): Int

    /** Claim-on-fire: only the caller that deletes the still-armed row may notify. */
    @Query("DELETE FROM alerts WHERE id = :id AND enabled = 1 AND armedAt = :armedAt AND confirmationMode = 'mss1m'")
    suspend fun deleteIfArmed(id: String, armedAt: Long): Int

    /** Claim a normal price crossing only if its evaluated settings are still current. */
    @Query(
        "DELETE FROM alerts WHERE id = :id AND enabled = 1 AND armedAt = 0 AND confirmationMode = 'none' " +
            "AND target = :target AND state = :direction AND targetPrecision = :precision " +
            "AND targetInputValue = :targetInput AND note = :note AND channel = :channel AND symbol = :symbol"
    )
    suspend fun deleteIfPriceAlert(
        id: String, target: Double, direction: String, precision: Int,
        targetInput: String, note: String, channel: String, symbol: String,
    ): Int

    /** Claim a time alert only if its clock is still exactly the one that fired. */
    @Query(
        "DELETE FROM alerts WHERE id = :id AND enabled = 1 AND kind = 'time' " +
            "AND triggerTime = :triggerTime AND channel = :channel"
    )
    suspend fun deleteIfTimeAlert(id: String, triggerTime: Long, channel: String): Int

    @Query("DELETE FROM alerts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM alerts")
    suspend fun clear()
}

/** Triggered crossings — the local replacement for /api/triggered. */
@Entity(tableName = "triggered_events")
data class TriggeredEntity(
    @PrimaryKey val id: String,
    val pair: String,
    val target: String,
    val note: String,
    val channel: String,
    val source: String,
    val triggeredAt: String,
    val chartImagePath: String? = null,
)

@Dao
interface TriggeredDao {
    @Query("SELECT * FROM triggered_events ORDER BY triggeredAt DESC")
    fun observeAll(): Flow<List<TriggeredEntity>>

    @Query("SELECT * FROM triggered_events ORDER BY triggeredAt DESC")
    suspend fun allOnce(): List<TriggeredEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: TriggeredEntity)

    @Query("SELECT COUNT(*) FROM triggered_events")
    suspend fun count(): Int

    @Query("DELETE FROM triggered_events")
    suspend fun clear()
}

/** User-created AI skills; the six built-in skills live in code. */
@Entity(tableName = "custom_skills")
data class SkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tagline: String,
    val rune: String,
    val systemPrompt: String,
)

@Dao
interface SkillDao {
    @Query("SELECT * FROM custom_skills ORDER BY name ASC")
    fun observeAll(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM custom_skills ORDER BY name ASC")
    suspend fun allOnce(): List<SkillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(skill: SkillEntity)

    @Query("DELETE FROM custom_skills WHERE id = :id")
    suspend fun delete(id: String)
}

/** One chat thread per skill — mirrors the website's per-skill storage. */
@Entity(tableName = "ai_messages")
data class AiMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val skillId: String,
    val role: String,
    val content: String,
    val time: String,
)

@Dao
interface AiMessageDao {
    @Query("SELECT * FROM ai_messages WHERE skillId = :skillId ORDER BY id ASC")
    fun observeThread(skillId: String): Flow<List<AiMessageEntity>>

    @Query("SELECT * FROM ai_messages WHERE skillId = :skillId ORDER BY id ASC")
    suspend fun threadOnce(skillId: String): List<AiMessageEntity>

    @Insert
    suspend fun insert(message: AiMessageEntity): Long

    @Query("DELETE FROM ai_messages WHERE skillId = :skillId")
    suspend fun clearThread(skillId: String)

    @Query("SELECT * FROM ai_messages ORDER BY skillId ASC, id ASC")
    suspend fun allOnce(): List<AiMessageEntity>

    @Query("DELETE FROM ai_messages")
    suspend fun clearAll(): Int
}

@Database(
    entities = [
        TradeEntity::class,
        AlertEntity::class,
        TriggeredEntity::class,
        SkillEntity::class,
        AiMessageEntity::class,
        JournalStrategyEntity::class,
    IndicatorScriptEntity::class,
    ChartIndicatorEntity::class,
    JournalFolderEntity::class,
    ],
    version = 14,
    exportSchema = false,
)
abstract class DossierDatabase : RoomDatabase() {
    abstract fun tradeDao(): TradeDao
    abstract fun journalFolderDao(): JournalFolderDao
    abstract fun alertDao(): AlertDao
    abstract fun triggeredDao(): TriggeredDao
    abstract fun skillDao(): SkillDao
    abstract fun aiMessageDao(): AiMessageDao
    abstract fun journalStrategyDao(): JournalStrategyDao
    abstract fun indicatorScriptDao(): IndicatorScriptDao
    abstract fun chartIndicatorDao(): ChartIndicatorDao

    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN timeframe TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN risk TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN entryReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN exitReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN emotion TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN mistake TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS journal_strategies (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "description TEXT NOT NULL, " +
                        "entryRules TEXT NOT NULL, " +
                        "exitRules TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL)"
                )
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN externalId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN journalDate TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN strategiesJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE trades ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN imagesJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("UPDATE trades SET externalId = 'legacy-' || id WHERE externalId = ''")
                db.execSQL("UPDATE trades SET journalDate = strftime('%Y-%m-%d', createdAt / 1000, 'unixepoch', 'localtime') WHERE journalDate = ''")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_trades_externalId ON trades(externalId)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE triggered_events ADD COLUMN chartImagePath TEXT")
            }
        }

        /**
         * Adds the indicator platform: a saved Pine library plus per-chart
         * attachments (independent tables on purpose, see IndicatorEntities.kt).
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS indicator_scripts (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "code TEXT NOT NULL, " +
                        "version INTEGER NOT NULL, " +
                        "builtIn INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS chart_indicators (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "scriptId TEXT, " +
                        "symbol TEXT NOT NULL, " +
                        "interval TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "code TEXT NOT NULL, " +
                        "settingsJson TEXT NOT NULL, " +
                        "visible INTEGER NOT NULL, " +
                        "overlay INTEGER NOT NULL, " +
                        "sortOrder INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_chart_indicators_symbol_interval " +
                        "ON chart_indicators(symbol, interval)"
                )
            }
        }

        /**
         * Repairs databases that were created before the `(symbol, interval)` index
         * was part of [ChartIndicatorEntity].
         *
         * Two shapes exist in the wild at version 6:
         *  - upgraded from 5 -> 6: MIGRATION_5_6 created the index (the entity used to
         *    disagree with it, which is what crashed startup with
         *    "Migration didn't properly handle: chart_indicators"),
         *  - created fresh at 6 by Room from the old entity: the table has no index.
         *
         * `IF NOT EXISTS` makes the migration a no-op for the first shape.
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_chart_indicators_symbol_interval " +
                        "ON chart_indicators(symbol, interval)"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alerts ADD COLUMN confirmationMode TEXT NOT NULL DEFAULT 'mss5m'")
                db.execSQL("ALTER TABLE alerts ADD COLUMN confirmationConfig TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE alerts ADD COLUMN armedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE alerts ADD COLUMN lastClosedBarTime INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE alerts ADD COLUMN structureState TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE alerts ADD COLUMN lastStructureEvent TEXT NOT NULL DEFAULT ''")
                // Pre-v8 alerts were ordinary price alerts, not explicit MSS choices.
                db.execSQL("UPDATE alerts SET confirmationMode = 'none'")
            }
        }

        /** v8 had no opt-in selector: existing alerts return to ordinary price alerts. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE alerts SET confirmationMode = 'none', armedAt = 0, " +
                    "lastClosedBarTime = 0, structureState = '', lastStructureEvent = '' " +
                    "WHERE confirmationMode = 'mss5m'")
            }
        }

        /**
         * Adds the time-alert kind. Existing rows stay ordinary price alerts
         * (`kind = 'price'`, `triggerTime = 0`), so nothing already armed changes
         * meaning or starts firing on the clock.
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alerts ADD COLUMN kind TEXT NOT NULL DEFAULT 'price'")
                db.execSQL("ALTER TABLE alerts ADD COLUMN triggerTime INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN stop TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Built-in journals: the ones the replay and the chart rail file into.
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS journal_folders (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        builtin INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent())
                db.execSQL("INSERT OR IGNORE INTO journal_folders (id, name, createdAt, builtin) VALUES ('live', 'Live', 0, 1)")
                db.execSQL("INSERT OR IGNORE INTO journal_folders (id, name, createdAt, builtin) VALUES ('backtest', 'Backtest', 0, 1)")
                // Existing entries were filed from the live chart rail — the replay
                // path keeps its own label only from this build on.
                db.execSQL("ALTER TABLE trades ADD COLUMN journal TEXT NOT NULL DEFAULT 'live'")
            }
        }

        /**
         * Separates the plan's target from the trade's exit.
         *
         * Before this, an entry filed from a position tool that was still open
         * carried the *target* in `exit`, so the card printed ENTRY, STOP and
         * EXIT on a trade whose result was `OPEN` — a take-profit that looked
         * hit next to a stop that had also not happened. New rows keep the two
         * apart; existing rows are left exactly as saved, because there is no
         * way to tell a previewed target from a real fill after the fact.
         */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN target TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * Keeps every position box of a multi-position entry, not just the first.
         *
         * Existing rows are left exactly as saved: a hand-typed trade has one plan
         * in `entry` / `stop` / `target` and no boxes, and that is still how it
         * settles. Only captures filed from this build on carry the list.
         */
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN positionBoxesJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        @Volatile private var instance: DossierDatabase? = null

        fun get(context: Context): DossierDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DossierDatabase::class.java,
                    "price_alert_dossier.db",
                ).addMigrations(
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
