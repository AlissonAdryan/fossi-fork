package org.fossify.gallery.helpers

import android.view.View
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

class FadePageTransformer : ViewPager2.PageTransformer {
    override fun transformPage(view: View, position: Float) {
        view.translationX = view.width * -position
        view.alpha = when {
            position <= -1f || position >= 1f -> 0f
            position == 0f -> 1f
            else -> 1f - abs(position)
        }
    }
}
