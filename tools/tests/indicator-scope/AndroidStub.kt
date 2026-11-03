package android.content

import java.io.File
import java.io.InputStream

open class Context {
    companion object { const val MODE_PRIVATE = 0 }
    val assets = Assets()
    private val preferences = mutableMapOf<String, SharedPreferences>()
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = preferences.getOrPut(name) { SharedPreferences() }
}
class Assets {
    fun list(path: String): Array<String> = File("app/src/main/assets/$path").list() ?: emptyArray()
    fun open(path: String): InputStream = File("app/src/main/assets/$path").inputStream()
}
class SharedPreferences {
    private val values = mutableMapOf<String, Boolean>()
    fun getBoolean(key: String, fallback: Boolean): Boolean = values[key] ?: fallback
    fun edit() = Editor(values)
    class Editor(private val values: MutableMap<String, Boolean>) {
        private val pending = mutableMapOf<String, Boolean>()
        fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        fun commit(): Boolean { values.putAll(pending); return true }
    }
}
