package org.fossify.gallery.helpers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import org.fossify.gallery.R
import kotlin.math.min

/**
 * A photo filter described by a single 4x5 color matrix and an optional vignette, so it can be evaluated by the GPU for
 * previews and by Skia for exports, without ever pulling the pixels into the Java heap.
 *
 * @param matrix row-major 4x5 [android.graphics.ColorMatrix] values, null keeps the colors untouched
 * @param vignetteAlpha strength of the darkened edges, 0..255
 */
class GpuFilter(
    val name: String,
    private val matrix: FloatArray? = null,
    val vignetteAlpha: Int = 0
) {
    val isIdentity get() = matrix == null && vignetteAlpha == 0

    /** Shared by every drawable using this filter, it is immutable. */
    val colorFilter: ColorMatrixColorFilter? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        matrix?.let { ColorMatrixColorFilter(it) }
    }

    /** Evaluates the matrix for one opaque pixel, mirrors what the GPU does. */
    fun transform(red: Int, green: Int, blue: Int): IntArray {
        val values = matrix ?: return intArrayOf(red, green, blue)
        return IntArray(COLOR_CHANNELS) { channel ->
            val row = channel * MATRIX_COLUMNS
            val alphaPart = values[row + COLOR_CHANNELS] * MAX_CHANNEL
            val result = values[row] * red + values[row + 1] * green + values[row + 2] * blue + alphaPart +
                values[row + MATRIX_COLUMNS - 1]
            result.toInt().coerceIn(0, MAX_CHANNEL)
        }
    }

    /** Creates a paint darkening the edges of [bounds], or null if this filter has no vignette. */
    fun createVignettePaint(bounds: RectF): Paint? {
        if (vignetteAlpha == 0 || bounds.isEmpty) {
            return null
        }

        val colors = IntArray(VIGNETTE_ALPHAS.size) {
            Color.argb(VIGNETTE_ALPHAS[it] * vignetteAlpha / MAX_CHANNEL, 0, 0, 0)
        }
        val stops = FloatArray(VIGNETTE_RADII.size) { VIGNETTE_RADII[it] / VIGNETTE_RADII.last() }
        val gradient = RadialGradient(0f, 0f, VIGNETTE_RADII.last(), colors, stops, Shader.TileMode.CLAMP)
        gradient.setLocalMatrix(Matrix().apply {
            setScale(bounds.width() / 2f, bounds.height() / 2f)
            postTranslate(bounds.centerX(), bounds.centerY())
        })

        return Paint().apply {
            shader = gradient
            isDither = true
        }
    }

    /**
     * Bakes the filter into a mutable software [bitmap]. Works in place through one small strip, so exporting a photo
     * needs barely more memory than decoding it.
     */
    fun applyTo(bitmap: Bitmap) {
        if (isIdentity) {
            return
        }

        val canvas = Canvas(bitmap)
        colorFilter?.let { applyColorsInPlace(bitmap, canvas, it) }
        val bounds = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        createVignettePaint(bounds)?.let { canvas.drawRect(bounds, it) }
        canvas.setBitmap(null)
    }

    private fun applyColorsInPlace(bitmap: Bitmap, canvas: Canvas, filter: ColorMatrixColorFilter) {
        val stripHeight = min(EXPORT_STRIP_HEIGHT, bitmap.height)
        val config = bitmap.config ?: Bitmap.Config.ARGB_8888
        val colorSpace = bitmap.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB)
        val strip = createBitmap(bitmap.width, stripHeight, config, true, colorSpace)
        val stripCanvas = Canvas(strip)
        val copyPaint = Paint().apply { blendMode = BlendMode.SRC }
        val filterPaint = Paint().apply {
            blendMode = BlendMode.SRC
            colorFilter = filter
        }

        val source = Rect()
        val target = Rect()
        var top = 0
        while (top < bitmap.height) {
            val height = min(stripHeight, bitmap.height - top)
            source.set(0, top, bitmap.width, top + height)
            target.set(0, 0, bitmap.width, height)
            stripCanvas.drawBitmap(bitmap, source, target, copyPaint)
            canvas.drawBitmap(strip, target, source, filterPaint)
            top += height
        }

        stripCanvas.setBitmap(null)
        strip.recycle()
    }

    companion object {
        private const val COLOR_CHANNELS = 3
        private const val MATRIX_COLUMNS = 5
        private const val MAX_CHANNEL = 255
        private const val EXPORT_STRIP_HEIGHT = 256

        // Darkness of the vignette by the distance from the center, 1.0 is the middle of an edge
        private val VIGNETTE_RADII = floatArrayOf(0f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f, 1.1f, 1.2f, 1.3f, 1.4142f)
        private val VIGNETTE_ALPHAS = intArrayOf(0, 0, 2, 9, 28, 64, 113, 162, 209, 237, 249, 253)
    }
}

/**
 * Replaces the JNI based filter library. Its filters were tone curves combined with saturation, brightness and contrast
 * changes, each matrix is the least squares fit of the original one over the whole RGB cube.
 */
@Suppress("MagicNumber")
object GpuColorMatrixFilterPack {
    fun getFilters(context: Context): List<GpuFilter> {
        return getFilters(
            noFilterName = context.getString(org.fossify.commons.R.string.none),
            names = context.resources.getStringArray(R.array.editor_filter_names)
        )
    }

    fun getFilters(noFilterName: String, names: Array<String>): List<GpuFilter> {
        require(names.size == PRESETS.size) { "Every filter needs a name" }
        val filters = ArrayList<GpuFilter>(PRESETS.size + 1)
        filters.add(GpuFilter(noFilterName))
        PRESETS.forEachIndexed { index, preset ->
            filters.add(GpuFilter(names[index], preset.matrix, preset.vignetteAlpha))
        }
        return filters
    }

    private class Preset(val matrix: FloatArray, val vignetteAlpha: Int = 0)

    /** Each row lists the red, green and blue factors followed by the offset. */
    private fun rgb(red: FloatArray, green: FloatArray, blue: FloatArray) = floatArrayOf(
        red[0], red[1], red[2], 0f, red[3],
        green[0], green[1], green[2], 0f, green[3],
        blue[0], blue[1], blue[2], 0f, blue[3],
        0f, 0f, 0f, 1f, 0f
    )

    private fun row(red: Float, green: Float, blue: Float, offset: Float) = floatArrayOf(red, green, blue, offset)

    private fun gray(red: Float, green: Float, blue: Float, offset: Float): FloatArray {
        val row = row(red, green, blue, offset)
        return rgb(row, row, row)
    }

    // The order has to match R.array.editor_filter_names
    private val PRESETS = listOf(
        // Struck
        Preset(
            rgb(
                row(1.076f, 0.001f, 0.001f, -27.7f),
                row(0.001f, 1.065f, 0.001f, -21.5f),
                row(0.003f, 0.004f, 1.054f, -11.3f)
            )
        ),
        // Clarendon
        Preset(
            rgb(
                row(1.238f, 0.028f, 0.028f, -42.8f),
                row(0.037f, 1.207f, 0.034f, -25.5f),
                row(-0.007f, -0.005f, 1.661f, -34.4f)
            )
        ),
        // Old man
        Preset(
            rgb(
                row(1.119f, 0.086f, 0.086f, 21.1f),
                row(0.086f, 1.118f, 0.086f, 21.1f),
                row(0.086f, 0.086f, 1.119f, 11.1f)
            ),
            vignetteAlpha = 100
        ),
        // Mars
        Preset(
            rgb(
                row(1.258f, 0.029f, 0.023f, -26.7f),
                row(0.026f, 1.258f, 0.026f, -26.8f),
                row(0.023f, 0.029f, 1.254f, -26.2f)
            )
        ),
        // Rise
        Preset(
            rgb(
                row(1.157f, 0.039f, 0.032f, 40f),
                row(0.040f, 1.233f, 0.041f, 16.4f),
                row(0.028f, 0.035f, 1.122f, 62f)
            ),
            vignetteAlpha = 200
        ),
        // April
        Preset(
            rgb(
                row(1.299f, 0.022f, 0.017f, -20.5f),
                row(0.026f, 1.263f, 0.026f, -32.1f),
                row(0.010f, 0.016f, 1.386f, -13.3f)
            ),
            vignetteAlpha = 150
        ),
        // Amazon
        Preset(
            rgb(
                row(1.2f, 0f, 0f, -26f),
                row(0f, 1.2f, 0f, -26f),
                row(-0.021f, -0.031f, 1.164f, 25.5f)
            )
        ),
        // Starlit
        Preset(
            rgb(
                row(1.277f, 0.022f, 0.021f, -51.7f),
                row(0.023f, 1.272f, 0.022f, -51.4f),
                row(0.019f, 0.024f, 1.275f, -51.6f)
            )
        ),
        // Whisper
        Preset(
            rgb(
                row(1.282f, -0.011f, -0.006f, -50.1f),
                row(-0.002f, 1.476f, -0.003f, -80.4f),
                row(-0.001f, -0.001f, 1.483f, -76.7f)
            )
        ),
        // Lime
        Preset(
            rgb(
                row(1f, 0f, 0f, 0f),
                row(0f, 1f, 0f, 0f),
                row(-0.015f, -0.012f, 1.019f, -28.5f)
            )
        ),
        // Haan
        Preset(
            rgb(
                row(1.145f, 0.018f, 0.014f, 36.7f),
                row(0.007f, 1.028f, 0.007f, 67.2f),
                row(0.014f, 0.018f, 1.142f, 37.1f)
            ),
            vignetteAlpha = 200
        ),
        // Blue mess
        Preset(
            rgb(
                row(1.027f, 0.033f, 0.027f, -10.7f),
                row(0f, 1f, 0f, 30f),
                row(0f, 0f, 1f, 30f)
            )
        ),
        // Adele
        Preset(gray(0.328f, 0.327f, 0.328f, 2f)),
        // Cruz
        Preset(gray(0.415f, 0.414f, 0.415f, -11.1f)),
        // Metropolis
        Preset(gray(0.447f, 0.451f, 0.450f, 22f)),
        // Audrey
        Preset(
            rgb(
                row(0.411f, 0.409f, 0.411f, -2f),
                row(0.415f, 0.414f, 0.415f, -11.1f),
                row(0.415f, 0.414f, 0.415f, -11.1f)
            )
        )
    )
}
