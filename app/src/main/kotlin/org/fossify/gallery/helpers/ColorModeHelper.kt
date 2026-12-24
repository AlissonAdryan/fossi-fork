package org.fossify.gallery.helpers

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.TransitionDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import org.fossify.commons.helpers.isUpsideDownCakePlus

/**
 * Helper class to manage color modes for HDR and wide color gamut images.
 */
object ColorModeHelper {

    fun isGainmapSupported() = isUpsideDownCakePlus()

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun hasHdrContent(bitmap: Bitmap?): Boolean {
        return bitmap?.hasGainmap() == true
    }

    fun hasWideColorGamut(bitmap: Bitmap?): Boolean {
        return bitmap?.colorSpace?.isWideGamut == true
    }

    fun extractBitmapNoAlloc(drawable: Drawable?): Bitmap? {
        return when (drawable) {
            is BitmapDrawable -> drawable.bitmap
            is TransitionDrawable -> {
                val topIndex = drawable.numberOfLayers - 1
                if (topIndex >= 0) {
                    (drawable.getDrawable(topIndex) as? BitmapDrawable)?.bitmap
                } else {
                    null
                }
            }
            else -> null
        }
    }

    fun resolveColorMode(bitmap: Bitmap?, ultraHdr: Boolean = true): Int {
        return when {
            ultraHdr && isGainmapSupported() && hasHdrContent(bitmap) -> ActivityInfo.COLOR_MODE_HDR
            hasWideColorGamut(bitmap) -> ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
            else -> ActivityInfo.COLOR_MODE_DEFAULT
        }
    }

    fun setColorMode(activity: Activity, colorMode: Int) {
        activity.window.setColorMode(colorMode)
    }

    fun setColorModeForImage(activity: Activity, bitmap: Bitmap?, ultraHdr: Boolean = true) {
        setColorMode(activity = activity, colorMode = resolveColorMode(bitmap, ultraHdr))
    }

    fun setColorModeForDrawable(activity: Activity, drawable: Drawable?, ultraHdr: Boolean = true): Int {
        val colorMode = resolveColorMode(extractBitmapNoAlloc(drawable), ultraHdr)
        setColorMode(activity = activity, colorMode = colorMode)
        return colorMode
    }

    fun resetColorMode(activity: Activity?) {
        activity?.window?.setColorMode(ActivityInfo.COLOR_MODE_DEFAULT)
    }
}
