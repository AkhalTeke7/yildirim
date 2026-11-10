package androidx.compose.ui.graphics

import android.graphics.Bitmap

class ImageBitmap(val label: String) {
    override fun toString() = "ImageBitmap($label)"
}

fun Bitmap.asImageBitmap(): ImageBitmap = ImageBitmap(label)
