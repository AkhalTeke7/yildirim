package android.graphics

import java.io.File

/** A "bitmap" is the text the stub renderer wrote, so a test can tell which picture it is. */
class Bitmap(val label: String)

object BitmapFactory {
    /** Set to make the next decodes fail the way a corrupt file or an exhausted heap does. */
    @Volatile var failure: (() -> Throwable)? = null

    fun decodeFile(pathName: String?): Bitmap? {
        failure?.let { throw it() }
        val file = File(pathName ?: return null)
        return if (file.isFile) Bitmap(file.readText()) else null
    }
}
