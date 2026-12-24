package org.fossify.gallery.svg

import android.graphics.Bitmap
import android.graphics.Canvas
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.ResourceDecoder
import com.bumptech.glide.load.engine.Resource
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapResource
import com.bumptech.glide.request.target.Target
import com.caverock.androidsvg.SVG
import com.caverock.androidsvg.SVGParseException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets

class SvgBitmapDecoder(
    private val bitmapPool: BitmapPool
) : ResourceDecoder<InputStream, Bitmap> {

    override fun handles(source: InputStream, options: Options): Boolean {
        if (!source.markSupported()) {
            return false
        }
        source.mark(SVG_HEADER_PEEK_BYTES)
        val isSvg = try {
            val buffer = ByteArray(SVG_HEADER_PEEK_BYTES)
            val bytesRead = source.read(buffer)
            if (bytesRead <= 0) {
                false
            } else {
                val header = String(buffer, 0, bytesRead, StandardCharsets.US_ASCII)
                    .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                    .lowercase()
                header.contains("<svg") || header.contains("<!doctype svg")
            }
        } catch (_: IOException) {
            false
        } finally {
            try {
                source.reset()
            } catch (_: IOException) {
            }
        }
        return isSvg
    }

    @Throws(IOException::class)
    override fun decode(source: InputStream, width: Int, height: Int, options: Options): Resource<Bitmap>? {
        val svg = try {
            SVG.getFromInputStream(source)
        } catch (ex: SVGParseException) {
            throw IOException("Cannot load SVG from stream", ex)
        }

        val (intrinsicW, intrinsicH) = resolveIntrinsicSize(svg)
        if (svg.documentViewBox == null) {
            svg.setDocumentViewBox(0f, 0f, intrinsicW, intrinsicH)
        }
        val (targetW, targetH) = computeTargetSize(intrinsicW, intrinsicH, width, height)
        val bitmap = bitmapPool.get(targetW, targetH, Bitmap.Config.ARGB_8888)
        svg.documentWidth = targetW.toFloat()
        svg.documentHeight = targetH.toFloat()
        svg.renderToCanvas(Canvas(bitmap))
        return BitmapResource.obtain(bitmap, bitmapPool)
    }

    private fun resolveIntrinsicSize(svg: SVG): Pair<Float, Float> {
        val docBox = svg.documentViewBox
        val intrinsicW = when {
            svg.documentWidth > 0f -> svg.documentWidth
            docBox != null && docBox.width() > 0f -> docBox.width()
            else -> DEFAULT_SVG_PX.toFloat()
        }
        val intrinsicH = when {
            svg.documentHeight > 0f -> svg.documentHeight
            docBox != null && docBox.height() > 0f -> docBox.height()
            else -> DEFAULT_SVG_PX.toFloat()
        }
        return intrinsicW to intrinsicH
    }

    private fun computeTargetSize(
        intrinsicW: Float,
        intrinsicH: Float,
        requestedW: Int,
        requestedH: Int
    ): Pair<Int, Int> {
        val maxW = if (requestedW > 0 && requestedW != Target.SIZE_ORIGINAL) requestedW else DEFAULT_SVG_PX
        val maxH = if (requestedH > 0 && requestedH != Target.SIZE_ORIGINAL) requestedH else DEFAULT_SVG_PX
        val scale = minOf(maxW.toFloat() / intrinsicW, maxH.toFloat() / intrinsicH)

        val w = (intrinsicW * scale).toInt().coerceIn(MIN_SVG_PX, MAX_SVG_PX)
        val h = (intrinsicH * scale).toInt().coerceIn(MIN_SVG_PX, MAX_SVG_PX)
        return w to h
    }

    companion object {
        private const val SVG_HEADER_PEEK_BYTES = 512
        private const val MIN_SVG_PX = 64
        private const val DEFAULT_SVG_PX = 512
        private const val MAX_SVG_PX = 2048
    }
}
