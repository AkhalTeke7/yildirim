package android.content
import java.io.File
open class Context { val applicationContext: Context get() = this; val cacheDir get()=File("/tmp") }
