package android.content

open class Context {
    open val applicationContext: Context get() = this
    open fun getSystemService(name: String): Any? = null
    open fun <T> getSystemService(cls: Class<T>): T = cls.getDeclaredConstructor().newInstance()
    open fun getString(resId: Int): String = "Yildirim"
    open fun startService(intent: Intent): Any? = null
    companion object {
        const val CONNECTIVITY_SERVICE = "connectivity"
    }
}

class Intent(val ctx: Context? = null, val cls: Class<*>? = null) {
    var action: String? = null
    private val extras = mutableMapOf<String, Int>()
    fun setAction(a: String): Intent { action = a; return this }
    fun putExtra(key: String, value: Int): Intent { extras[key] = value; return this }
    fun getIntExtra(key: String, default: Int): Int = extras[key] ?: default
}
