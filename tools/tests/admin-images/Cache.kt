package android.util
open class LruCache<K, V>(private val max: Int) {
    private val entries = mutableMapOf<K, V>()
    open fun sizeOf(key: K, value: V): Int = 1
    fun get(key: K): V? = entries[key]
    fun put(key: K, value: V): V? = entries.put(key, value)
}
