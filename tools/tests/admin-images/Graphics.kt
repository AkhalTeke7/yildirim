package android.graphics

class Bitmap(val byteCount: Int = 1024)
object BitmapFactory {
    class Options { var inJustDecodeBounds = false; var outWidth = 0; var outHeight = 0; var inSampleSize = 1 }
    fun decodeByteArray(bytes: ByteArray, offset: Int, length: Int, options: Options): Bitmap? {
        if (bytes.isEmpty() || length == 0 || offset != 0) return null
        if (options.inJustDecodeBounds) { options.outWidth = 2400; options.outHeight = 1200; return null }
        return Bitmap()
    }
}
