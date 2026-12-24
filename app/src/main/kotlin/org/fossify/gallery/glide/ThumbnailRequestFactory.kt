package org.fossify.gallery.glide

import android.graphics.drawable.Drawable
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestOptions
import org.fossify.gallery.helpers.TYPE_IMAGES
import org.fossify.gallery.helpers.TYPE_VIDEOS

object ThumbnailRequestFactory {
    const val BUCKET_SMALL = 192
    const val BUCKET_MEDIUM = 256
    const val BUCKET_LARGE = 384
    const val BUCKET_XLARGE = 512

    private val baseCropRgb565 by lazy {
        RequestOptions()
            .priority(Priority.LOW)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_RGB_565)
            .centerCrop()
            .dontAnimate()
    }

    private val baseFitRgb565 by lazy {
        RequestOptions()
            .priority(Priority.LOW)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_RGB_565)
            .fitCenter()
            .dontAnimate()
    }

    private val baseCropArgb by lazy {
        RequestOptions()
            .priority(Priority.LOW)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_ARGB_8888)
            .centerCrop()
            .dontAnimate()
    }

    private val baseFitArgb by lazy {
        RequestOptions()
            .priority(Priority.LOW)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_ARGB_8888)
            .fitCenter()
            .dontAnimate()
    }

    fun computeBucketSize(screenWidthPx: Int, spanCount: Int): Int {
        val rawCellPx = screenWidthPx / spanCount.coerceAtLeast(1)
        return when {
            rawCellPx <= BUCKET_SMALL -> BUCKET_SMALL
            rawCellPx <= BUCKET_MEDIUM -> BUCKET_MEDIUM
            rawCellPx <= BUCKET_LARGE -> BUCKET_LARGE
            else -> BUCKET_XLARGE
        }
    }

    fun getBaseOptions(cropThumbnails: Boolean, needsAlpha: Boolean): RequestOptions {
        return when {
            cropThumbnails && needsAlpha -> baseCropArgb
            cropThumbnails -> baseCropRgb565
            needsAlpha -> baseFitArgb
            else -> baseFitRgb565
        }
    }

    fun needsAlphaFormat(path: String): Boolean {
        return path.endsWith(".png", ignoreCase = true) ||
            path.endsWith(".webp", ignoreCase = true) ||
            path.endsWith(".svg", ignoreCase = true) ||
            path.endsWith(".gif", ignoreCase = true)
    }

    fun shouldUseMediaStoreThumbnail(mediaStoreId: Long, type: Int, path: String): Boolean {
        return mediaStoreId > 0L &&
            (type == TYPE_IMAGES || type == TYPE_VIDEOS) &&
            !path.startsWith("content://")
    }

    fun buildOptions(
        cropThumbnails: Boolean,
        needsAlpha: Boolean,
        bucketSizePx: Int,
        placeholder: Drawable? = null
    ): RequestOptions {
        var opts = getBaseOptions(cropThumbnails, needsAlpha)
        if (bucketSizePx > 0) {
            opts = opts.override(bucketSizePx, bucketSizePx)
        }
        if (placeholder != null) {
            opts = opts.placeholder(placeholder)
        }
        return opts
    }
}
