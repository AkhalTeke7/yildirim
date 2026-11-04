package androidx.room
annotation class Dao
annotation class Entity(val tableName: String = "", val indices: Array<Index> = [])
annotation class Index(val value: Array<String>)
annotation class Insert(val onConflict: Int = 0)
object OnConflictStrategy { const val REPLACE = 1 }
annotation class PrimaryKey
annotation class Query(val value: String)
annotation class Update
