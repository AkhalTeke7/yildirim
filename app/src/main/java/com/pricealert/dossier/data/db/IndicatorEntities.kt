package com.pricealert.dossier.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * A Pine Script in the user's indicator library.
 *
 * Library entries and chart attachments are deliberately separate tables: removing
 * an indicator from the chart must never delete the saved script, and deleting a
 * script from the library must not silently break a chart that already uses it
 * (the attachment keeps its own code snapshot).
 */
@Entity(tableName = "indicator_scripts")
data class IndicatorScriptEntity(
    @PrimaryKey val id: String,
    val name: String,
    val code: String,
    /** Detected `//@version=` of the stored code (5 or 6). */
    val version: Int,
    /** Shipped samples cannot be overwritten by accident, but can be duplicated. */
    val builtIn: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * One indicator attached to a symbol. Active attachments use interval `*` for
 * all timeframes; older timeframe-specific rows remain as non-destructive backups.
 *
 * The `(symbol, interval)` index is declared here because [DossierDatabase]'s
 * 5 -> 6 migration already creates it: Room validates the live table against this
 * declaration, so the two must agree or every open fails with "Migration didn't
 * properly handle: chart_indicators".
 */
@Entity(
    tableName = "chart_indicators",
    indices = [Index(value = ["symbol", "interval"])],
)
data class ChartIndicatorEntity(
    @PrimaryKey val id: String,
    /** Null when the library entry was deleted after attaching. */
    val scriptId: String?,
    val symbol: String,
    val interval: String,
    val title: String,
    /** Snapshot of the code at attach time, so the chart keeps drawing. */
    val code: String,
    /** JSON object of input id -> value, kept per chart attachment. */
    val settingsJson: String,
    val visible: Boolean = true,
    val overlay: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long,
)

@Dao
interface IndicatorScriptDao {
    @Query("SELECT * FROM indicator_scripts ORDER BY builtIn DESC, updatedAt DESC")
    fun observeAll(): Flow<List<IndicatorScriptEntity>>

    @Query("SELECT * FROM indicator_scripts ORDER BY builtIn DESC, updatedAt DESC")
    suspend fun allOnce(): List<IndicatorScriptEntity>

    @Query("SELECT * FROM indicator_scripts WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): IndicatorScriptEntity?

    @Query("SELECT COUNT(*) FROM indicator_scripts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(script: IndicatorScriptEntity)

    @Update
    suspend fun update(script: IndicatorScriptEntity)

    @Query("DELETE FROM indicator_scripts WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ChartIndicatorDao {
    @Query("SELECT * FROM chart_indicators WHERE symbol = :symbol AND interval = :interval ORDER BY sortOrder ASC, createdAt ASC")
    fun observeFor(symbol: String, interval: String): Flow<List<ChartIndicatorEntity>>

    @Query("SELECT * FROM chart_indicators WHERE symbol = :symbol AND interval = :interval ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun listFor(symbol: String, interval: String): List<ChartIndicatorEntity>

    @Query("SELECT * FROM chart_indicators ORDER BY createdAt ASC")
    suspend fun allOnce(): List<ChartIndicatorEntity>

    @Query("SELECT * FROM chart_indicators WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): ChartIndicatorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ChartIndicatorEntity)

    @Update
    suspend fun update(item: ChartIndicatorEntity)

    @Query("DELETE FROM chart_indicators WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM chart_indicators")
    suspend fun clear()
}
