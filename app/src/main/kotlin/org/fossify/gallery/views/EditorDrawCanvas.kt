package org.fossify.gallery.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.gallery.R
import org.fossify.gallery.models.PaintOptions

/**
 * Finished strokes are baked into [committedBitmap], so drawing a frame costs one bitmap and one path no matter how
 * many strokes there are. The strokes are kept as vectors too, for undo and for exporting in the original resolution.
 */
class EditorDrawCanvas(context: Context, attrs: AttributeSet) : View(context, attrs) {
    companion object {
        private const val INITIAL_STROKES_CAPACITY = 50
        private const val DEFAULT_STROKE_WIDTH = 40f
        private const val DOT_SIZE = 2
        private const val MAX_BRUSH_PERCENT = 100f
    }

    /** A finished stroke, neither the path nor the paint options change anymore. */
    private class Stroke(val path: Path, val options: PaintOptions)

    /** Everything needed for exporting the drawing on a background thread, while the view can still be used. */
    class Drawing internal constructor(
        private val width: Int,
        private val height: Int,
        private val draw: (Canvas) -> Unit
    ) {
        /** Draws the strokes over a mutable [target], scaling them from the size of the view. */
        fun renderInto(target: Bitmap) {
            val canvas = Canvas(target)
            canvas.withScale(target.width / width.toFloat(), target.height / height.toFloat()) {
                draw(this)
            }
            // images with transparency are saved over a white background
            canvas.drawColor(Color.WHITE, BlendMode.DST_OVER)
            canvas.setBitmap(null)
        }
    }

    private var mCurX = 0f
    private var mCurY = 0f
    private var mStartX = 0f
    private var mStartY = 0f
    private var mWasMultitouch = false

    private val mStrokes = ArrayDeque<Stroke>(INITIAL_STROKES_CAPACITY)
    private var mPath = Path()
    private var mPaintOptions = PaintOptions(context.getProperPrimaryColor(), DEFAULT_STROKE_WIDTH)
    private val mPaint = createStrokePaint()

    private var backgroundBitmap: Bitmap? = null
    private var committedBitmap: Bitmap? = null
    private var committedCanvas: Canvas? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val committed = committedBitmap
        if (committed != null) {
            canvas.drawBitmap(committed, 0f, 0f, null)
        } else {
            // only until the background gets loaded
            mStrokes.forEach { canvas.drawStroke(it.path, it.options, mPaint) }
        }

        canvas.drawStroke(mPath, mPaintOptions, mPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mWasMultitouch = false
                mStartX = x
                mStartY = y
                actionDown(x, y)
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && !mWasMultitouch) {
                    actionMove(x, y)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> actionUp()
            MotionEvent.ACTION_POINTER_DOWN -> mWasMultitouch = true
        }

        invalidate()
        return true
    }

    private fun actionDown(x: Float, y: Float) {
        mPath.reset()
        mPath.moveTo(x, y)
        mCurX = x
        mCurY = y
    }

    private fun actionMove(x: Float, y: Float) {
        mPath.quadTo(mCurX, mCurY, (x + mCurX) / 2, (y + mCurY) / 2)
        mCurX = x
        mCurY = y
    }

    private fun actionUp() {
        if (!mWasMultitouch) {
            mPath.lineTo(mCurX, mCurY)

            // draw a dot on click
            if (mStartX == mCurX && mStartY == mCurY) {
                mPath.lineTo(mCurX, mCurY + DOT_SIZE)
                mPath.lineTo(mCurX + 1, mCurY + DOT_SIZE)
                mPath.lineTo(mCurX + 1, mCurY)
            }
        }

        // a multitouch without any movement draws nothing, do not make undo stop at it
        if (!mPath.isEmpty) {
            val stroke = Stroke(mPath, mPaintOptions)
            mStrokes.addLast(stroke)
            committedCanvas?.drawStroke(stroke.path, stroke.options, mPaint)
            mPaintOptions = mPaintOptions.copy()
        }
        mPath = Path()
    }

    fun updateColor(newColor: Int) {
        mPaintOptions.color = newColor
    }

    fun updateBrushSize(newBrushSize: Int) {
        mPaintOptions.strokeWidth = resources.getDimension(R.dimen.full_brush_size) * (newBrushSize / MAX_BRUSH_PERCENT)
    }

    fun updateBackgroundBitmap(bitmap: Bitmap) {
        backgroundBitmap = bitmap
        val committed = createBitmap(bitmap.width, bitmap.height)
        committedBitmap = committed
        committedCanvas = Canvas(committed)
        redrawCommittedBitmap()
        invalidate()
    }

    private fun redrawCommittedBitmap() {
        val canvas = committedCanvas ?: return
        canvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)
        backgroundBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        mStrokes.forEach { canvas.drawStroke(it.path, it.options, mPaint) }
    }

    /** Has to be called on the UI thread, the result can be used anywhere. */
    fun getDrawing(): Drawing? {
        val background = backgroundBitmap ?: return null
        val strokes = mStrokes.toList()
        return Drawing(background.width, background.height) { canvas ->
            val paint = createStrokePaint()
            strokes.forEach { canvas.drawStroke(it.path, it.options, paint) }
        }
    }

    /** The drawing in the resolution of the screen. */
    fun getBitmap(): Bitmap {
        val bitmap = createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        draw(canvas)
        return bitmap
    }

    fun undo() {
        if (mStrokes.removeLastOrNull() == null) {
            return
        }

        redrawCommittedBitmap()
        invalidate()
    }
}

private fun createStrokePaint() = Paint().apply {
    style = Paint.Style.STROKE
    strokeJoin = Paint.Join.ROUND
    strokeCap = Paint.Cap.ROUND
    isAntiAlias = true
}

private fun Canvas.drawStroke(path: Path, options: PaintOptions, paint: Paint) {
    paint.color = options.color
    paint.strokeWidth = options.strokeWidth
    drawPath(path, paint)
}
