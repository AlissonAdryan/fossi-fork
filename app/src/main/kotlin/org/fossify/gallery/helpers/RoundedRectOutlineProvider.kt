package org.fossify.gallery.helpers

import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider

class RoundedRectOutlineProvider(val radiusPx: Float) : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        if (view.width > 0 && view.height > 0) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }
}

fun View.applyGpuRoundedCorners(radiusPx: Float) {
    if (radiusPx > 0f) {
        val current = outlineProvider
        if (current !is RoundedRectOutlineProvider || current.radiusPx != radiusPx || !clipToOutline) {
            outlineProvider = RoundedRectOutlineProvider(radiusPx)
            clipToOutline = true
        }
    } else if (clipToOutline) {
        clipToOutline = false
        outlineProvider = ViewOutlineProvider.BACKGROUND
    }
}
