package org.fossify.gallery.helpers

import kotlin.math.ceil
import kotlin.math.max

// images are subsampled by powers of two, so nothing can be saved above half of the resolution
private const val MAX_SAMPLED_SCALE = 0.5

/**
 * @return the smallest size with the proportions of [area] that still covers [wanted], or null if decoding the area in
 * a lower resolution would not be possible
 */
fun getCropSamplingSize(area: ImageSize, wanted: ImageSize): ImageSize? {
    if (area.width <= 0 || area.height <= 0) {
        return null
    }

    val scale = max(wanted.width / area.width.toDouble(), wanted.height / area.height.toDouble())
    return if (scale > 0 && scale <= MAX_SAMPLED_SCALE) {
        ImageSize(ceil(area.width * scale).toInt(), ceil(area.height * scale).toInt())
    } else {
        null
    }
}

/** Size of a wallpaper created from [area] that fills the whole height of the screen. */
fun getWallpaperSize(area: ImageSize, wantedHeight: Int): ImageSize? {
    if (area.width <= 0 || area.height <= 0 || wantedHeight <= 0) {
        return null
    }

    val ratio = wantedHeight / area.height.toDouble()
    return ImageSize((area.width * ratio).toInt().coerceAtLeast(1), wantedHeight)
}
