package org.fossify.gallery.helpers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Point
import android.net.Uri
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.Target
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Blocking decoders for images that end up being saved. They always use 8 bits per channel in software memory,
 * regardless of the cheaper formats used for displaying on low-end devices.
 */
object EditableBitmapDecoder {
    /** Decodes the image in its full resolution, the result can be drawn into. */
    fun decodeOriginal(context: Context, uri: Uri): Bitmap {
        val decoded = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
            }
        } catch (_: IOException) {
            // Glide knows some extra formats and is more forgiving with damaged files
            decodeWithGlide(context, uri, Target.SIZE_ORIGINAL, Target.SIZE_ORIGINAL)
        }

        return decoded.toEditable()
    }

    /**
     * Decodes the image straight into the requested size, the full resolution never gets into memory.
     *
     * @param requested the wanted size, in the coordinates of the stored (not rotated by EXIF) image
     */
    fun decodeScaled(context: Context, path: String, requested: Point): Bitmap {
        val stored = getStoredSize(path)
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                val decodedSize = ImageSize(info.size.width, info.size.height)
                val target = resolveResizeTarget(decodedSize, stored, ImageSize(requested.x, requested.y))
                decoder.setTargetSize(target.width, target.height)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: IOException) {
            decodeWithGlide(context, path, requested.x, requested.y)
        }
    }

    private fun getStoredSize(path: String): ImageSize? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        return if (options.outWidth > 0 && options.outHeight > 0) {
            ImageSize(options.outWidth, options.outHeight)
        } else {
            null
        }
    }

    private fun decodeWithGlide(context: Context, model: Any, width: Int, height: Int): Bitmap {
        val options = RequestOptions()
            .format(DecodeFormat.PREFER_ARGB_8888)
            .disallowHardwareConfig()
            .skipMemoryCache(true)
            .diskCacheStrategy(DiskCacheStrategy.NONE)

        return Glide.with(context.applicationContext)
            .asBitmap()
            .load(model)
            .apply(options)
            .submit(width, height)
            .get()
    }

    private fun Bitmap.toEditable(): Bitmap {
        if (isMutable && config == Bitmap.Config.ARGB_8888) {
            return this
        }

        val copy = copy(Bitmap.Config.ARGB_8888, true) ?: throw OutOfMemoryError("Could not copy the bitmap")
        recycle()
        return copy
    }
}

data class ImageSize(val width: Int, val height: Int)

/**
 * @param decoded size reported by the decoder, with the EXIF rotation already applied
 * @param stored size of the image as stored in the file, null if unknown
 * @param requested wanted size, relative to [stored]
 * @return size to decode into, always in the proportions of [decoded] so that the image cannot get distorted
 */
fun resolveResizeTarget(decoded: ImageSize, stored: ImageSize?, requested: ImageSize): ImageSize {
    val isTransposed = stored != null &&
        decoded.width != decoded.height &&
        decoded.width == stored.height &&
        decoded.height == stored.width
    val wanted = if (isTransposed) ImageSize(requested.height, requested.width) else requested

    val scale = max(wanted.width / decoded.width.toDouble(), wanted.height / decoded.height.toDouble())
    val width = (decoded.width * scale).roundToInt().coerceAtLeast(1)
    val height = (decoded.height * scale).roundToInt().coerceAtLeast(1)

    // proportional sizes picked by the user are rounded to whole pixels, keep them exact
    val isProportional = abs(width - wanted.width) <= 1 && abs(height - wanted.height) <= 1
    return if (isProportional) {
        // one side of very thin images can get rounded down to nothing
        ImageSize(wanted.width.coerceAtLeast(1), wanted.height.coerceAtLeast(1))
    } else {
        ImageSize(width, height)
    }
}

/** Checks the whole failure, decoders and futures like wrapping the original error. */
fun Throwable.isOutOfMemory(): Boolean {
    return generateSequence(this) { it.cause }
        .take(MAX_CAUSE_DEPTH)
        .any { error ->
            error is OutOfMemoryError || (error is GlideException && error.rootCauses.any { it is OutOfMemoryError })
        }
}

private const val MAX_CAUSE_DEPTH = 10
