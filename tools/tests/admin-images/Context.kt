package android.content
class Context { val storage = mutableMapOf<String, String>() }
class Prefs(private val context: Context) {
    fun getString(key: String, fallback: String?): String? = context.storage[key] ?: fallback
    fun edit() = Editor(context)
}
class Editor(private val context: Context) {
    fun putString(key: String, value: String) = apply { context.storage[key] = value }
    fun remove(key: String) = apply { context.storage.remove(key) }
    fun apply() = Unit
}
