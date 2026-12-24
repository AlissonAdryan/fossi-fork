package org.fossify.gallery.helpers

import android.view.View
import androidx.viewpager2.widget.ViewPager2

class DefaultPageTransformer : ViewPager2.PageTransformer {
    override fun transformPage(view: View, position: Float) {
        view.translationX = 0f
        view.alpha = 1f
    }
}
