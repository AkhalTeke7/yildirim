package android.util

import java.util.concurrent.CopyOnWriteArrayList

object Log {
    val warnings = CopyOnWriteArrayList<String>()

    fun w(tag: String, message: String, error: Throwable): Int {
        warnings += "$tag: $message (${error.javaClass.simpleName})"
        return 0
    }
}
