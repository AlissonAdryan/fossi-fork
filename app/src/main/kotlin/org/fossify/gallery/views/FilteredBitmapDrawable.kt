package org.fossify.gallery.views

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import org.fossify.gallery.helpers.GpuFilter

/**
 * Draws a shared [bitmap] through a [GpuFilter]. The pixels are never copied, switching filters only changes the paint.
 */
class FilteredBitmapDrawable(private val bitmap: Bitmap, private val filter: GpuFilter) : Drawable() {
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = filter.colorFilter
    }
    private val vignetteBounds = RectF()
    private var vignettePaint: Paint? = null

    override fun onBoundsChange(bounds: Rect) {
        vignetteBounds.set(bounds)
        vignettePaint = filter.createVignettePaint(vignetteBounds)
    }

    override fun draw(canvas: Canvas) {
        if (bitmap.isRecycled) {
            return
        }

        canvas.drawBitmap(bitmap, null, bounds, bitmapPaint)
        vignettePaint?.let { canvas.drawRect(vignetteBounds, it) }
    }

    override fun getIntrinsicWidth() = bitmap.width

    override fun getIntrinsicHeight() = bitmap.height

    override fun setAlpha(alpha: Int) {
        bitmapPaint.alpha = alpha
        invalidateSelf()
    }

    // the filter is what this drawable is for, do not let tints replace it
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
