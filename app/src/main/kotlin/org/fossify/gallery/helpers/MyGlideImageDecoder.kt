package org.fossify.gallery.helpers

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.bitmap.Rotate
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.signature.ObjectKey
import com.davemorrissey.labs.subscaleview.ImageDecoder

class MyGlideImageDecoder(val degrees: Int, val signature: ObjectKey) : ImageDecoder {
    companion object {
        private const val FULL_CIRCLE_DEGREES = 360

        fun normalizeRotationDegrees(degrees: Int): Int {
            return ((-degrees % FULL_CIRCLE_DEGREES) + FULL_CIRCLE_DEGREES) % FULL_CIRCLE_DEGREES
        }
    }

    override fun decode(context: Context, uri: Uri): Bitmap {
        val appContext = context.applicationContext
        val maxSide = DeviceTierProfile.maxTileSizePx
        val useRgb565 = DeviceTierProfile.isLowTier && PicassoRegionDecoder.isOpaqueJpegUri(uri.toString(), null)
        val decodeFormat = if (useRgb565) DecodeFormat.PREFER_RGB_565 else DecodeFormat.PREFER_ARGB_8888
        val normalizedDegrees = normalizeRotationDegrees(degrees)

        val options = RequestOptions()
            .format(decodeFormat)
            .diskCacheStrategy(DiskCacheStrategy.NONE)
            .skipMemoryCache(true)
            .disallowHardwareConfig()
            .signature(signature)
            .fitCenter()

        val model: Any = if (uri.scheme == "file") {
            uri.path ?: uri.toString().substringAfter("file://")
        } else {
            uri
        }

        val glide = Glide.with(appContext)
        val request = glide.asBitmap().load(model).apply(options)
        val transformed = if (normalizedDegrees != 0) {
            request.transform(Rotate(normalizedDegrees))
        } else {
            request
        }

        val futureTarget = transformed.submit(maxSide, maxSide)
        return try {
            val bitmap = futureTarget.get()
            bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, false) ?: bitmap
        } finally {
            glide.clear(futureTarget)
        }
    }
}
