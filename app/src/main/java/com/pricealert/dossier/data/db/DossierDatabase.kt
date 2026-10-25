package com.pricealert.dossier.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Journal trades — the website keeps these in localStorage; on device Room owns them. */
@Entity(tableName = "trades")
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
)

@Dao
interface TradeDao {
    @Query("SELECT * FROM trades ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades ORDER BY createdAt DESC")
    suspend fun allOnce(): List<TradeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(trade: TradeEntity): Long

    @Update
    suspend fun update(trade: TradeEntity)

    @Delete
    suspend fun delete(trade: TradeEntity)

    @Query("DELETE FROM trades")
    suspend fun clear()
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
    val state: String,           // "up" (price must rise to target) or "down"
    val currentPrice: Double?,
    val enabled: Int = 1,
    val createdAt: String,
)

@Dao
interface AlertDao {
    @Query("SELECT * FROM alerts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts ORDER BY createdAt DESC")
    suspend fun allOnce(): List<AlertEntity>>

    @Query("SELECT * FROM alerts WHERE enabled = 1")
    suspend fun enabledOnce(): List<AlertEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alert: AlertEntity)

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
    suspend fun threadOnce(skillId: String): List<AiMessageEntity>>

    @Insert
    suspend fun insert(message: AiMessageEntity): Long

    @Query("DELETE FROM ai_messages WHERE skillId = :skillId")
    suspend fun clearThread(skillId: String)
}

@Database(
    entities = [
        TradeEntity::class,
        AlertEntity::class,
        TriggeredEntity::class,
        SkillEntity::class,
        AiMessageEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class DossierDatabase : RoomDatabase() {
    abstract fun tradeDao(): TradeDao
    abstract fun alertDao(): AlertDao
    abstract fun triggeredDao(): TriggeredDao
    abstract fun skillDao(): SkillDao
    abstract fun aiMessageDao(): AiMessageDao

    companion object {
        @Volatile private var instance: DossierDatabase? = null

        fun get(context: Context): DossierDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DossierDatabase::class.java,
                    "price_alert_dossier.db",
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
