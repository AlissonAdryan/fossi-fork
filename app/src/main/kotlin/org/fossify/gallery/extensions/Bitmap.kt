package org.fossify.gallery.extensions

import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream

private const val IMAGE_BUFFER_SIZE = 64 * 1024

/** Encodes straight into [out] and closes it. Unlike [Bitmap.compress], failures cannot get unnoticed. */
@Throws(IOException::class)
fun Bitmap.compressInto(out: OutputStream, format: CompressFormat, quality: Int) {
    BufferedOutputStream(out, IMAGE_BUFFER_SIZE).use {
        if (!compress(format, quality, it)) {
            throw IOException("The image could not be encoded")
        }
    }
}
