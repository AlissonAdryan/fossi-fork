package org.fossify.gallery.helpers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import com.davemorrissey.labs.subscaleview.ImageRegionDecoder
import java.util.Locale

class PicassoRegionDecoder(
    val showHighestQuality: Boolean,
    val screenWidth: Int,
    val screenHeight: Int,
    val minTileDpi: Int
) : ImageRegionDecoder {
    companion object {
        fun isOpaqueJpegUri(uriString: String, mimeType: String?): Boolean {
            if (mimeType.equals("image/jpeg", ignoreCase = true) || mimeType.equals("image/jpg", ignoreCase = true)) {
                return true
            }
            val clean = uriString.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
            return clean.endsWith(".jpg") || clean.endsWith(".jpeg")
        }
    }

    private var decoder: BitmapRegionDecoder? = null
    private var isOpaqueJpeg = false
    private val decoderLock = Any()

    override fun init(context: Context, uri: Uri): Point {
        val targetUri = if (uri.scheme == "file") {
            Uri.parse(uri.toString().replace("%", "%25").replace("#", "%23"))
        } else {
            uri
        }
        val mimeType = try {
            context.contentResolver.getType(targetUri)
        } catch (_: Exception) {
            null
        }
        isOpaqueJpeg = isOpaqueJpegUri(targetUri.toString(), mimeType)

        val created = openDecoder(context, targetUri)
            ?: error("Could not initialize BitmapRegionDecoder for $targetUri")
        synchronized(decoderLock) {
            decoder = created
            return Point(created.width, created.height)
        }
    }

    @Suppress("DEPRECATION")
    private fun openDecoder(context: Context, targetUri: Uri): BitmapRegionDecoder? {
        val fromPfd = try {
            context.contentResolver.openFileDescriptor(targetUri, "r")?.use { pfd ->
                BitmapRegionDecoder.newInstance(pfd.fileDescriptor, false)
            }
        } catch (_: Exception) {
            null
        }
        if (fromPfd != null) {
            return fromPfd
        }
        return context.contentResolver.openInputStream(targetUri)?.use { stream ->
            BitmapRegionDecoder.newInstance(stream, false)
        }
    }

    override fun decodeRegion(sRect: Rect, sampleSize: Int): Bitmap {
        synchronized(decoderLock) {
            val activeDecoder = decoder?.takeIf { !it.isRecycled }
                ?: error("BitmapRegionDecoder is not initialized or already recycled")

            var newSampleSize = sampleSize
            if (!showHighestQuality && minTileDpi == LOW_TILE_DPI && shouldDoubleSampleSize(sRect, sampleSize)) {
                newSampleSize *= 2
            }

            val options = BitmapFactory.Options().apply {
                inSampleSize = newSampleSize
                inPreferredConfig = if (DeviceTierProfile.isLowTier && isOpaqueJpeg) {
                    Bitmap.Config.RGB_565
                } else {
                    Bitmap.Config.ARGB_8888
                }
            }
            return activeDecoder.decodeRegion(sRect, options)
                ?: error("Region decoder returned null bitmap - format may not be supported")
        }
    }

    private fun shouldDoubleSampleSize(rect: Rect, sampleSize: Int): Boolean {
        val sameOrientation = (rect.width() > rect.height() && screenWidth > screenHeight) ||
            (rect.height() > rect.width() && screenHeight > screenWidth)
        val exceedsScreen = rect.width() / sampleSize > screenWidth || rect.height() / sampleSize > screenHeight
        return sameOrientation && exceedsScreen
    }

    override fun isReady(): Boolean = synchronized(decoderLock) {
        decoder?.isRecycled == false
    }

    override fun recycle() {
        synchronized(decoderLock) {
            decoder?.takeIf { !it.isRecycled }?.recycle()
            decoder = null
        }
    }
}
