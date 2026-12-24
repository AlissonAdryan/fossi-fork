package org.fossify.gallery.helpers

import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.Key
import com.bumptech.glide.request.RequestOptions
import kotlin.math.abs

class GridThumbnailPreloader(
    private val requestManager: RequestManager,
    private val throttleListener: GlideScrollThrottleListener,
    private val itemCountProvider: () -> Int,
    private val modelProvider: (Int) -> Any?,
    private val optionsProvider: () -> RequestOptions,
    private val bucketSizeProvider: () -> Int,
    private val signatureProvider: ((Int) -> Key?)? = null
) : RecyclerView.OnScrollListener() {

    private var lastEnd = -1
    private var lastStart = -1

    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
        val delta = if (abs(dy) >= abs(dx)) dy else dx
        val shouldSkip = delta == 0 ||
            throttleListener.isPaused ||
            abs(delta) > GlideScrollThrottleListener.DEFAULT_PAUSE_THRESHOLD_PX
        val lm = if (shouldSkip) null else recyclerView.layoutManager as? LinearLayoutManager
        val total = itemCountProvider()
        if (lm == null || total <= 0) {
            return
        }

        val first = lm.findFirstVisibleItemPosition()
        val last = lm.findLastVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) {
            return
        }

        val spanCount = (lm as? GridLayoutManager)?.spanCount ?: 1
        val (rangeStart, rangeEnd) = computePreloadRange(delta, first, last, spanCount * 2, total)
        if (rangeStart < rangeEnd) {
            preloadRange(rangeStart, rangeEnd)
        }
    }

    private fun computePreloadRange(
        delta: Int,
        first: Int,
        last: Int,
        preloadAhead: Int,
        total: Int
    ): Pair<Int, Int> {
        return if (delta > 0) {
            val start = maxOf(last + 1, lastEnd)
            val end = minOf(total, last + 1 + preloadAhead)
            lastEnd = end
            lastStart = first
            start to end
        } else {
            val end = minOf(first, lastStart)
            val start = maxOf(0, first - preloadAhead)
            lastStart = start
            lastEnd = last
            start to end
        }
    }

    private fun preloadRange(rangeStart: Int, rangeEnd: Int) {
        val options = optionsProvider()
        val bucket = bucketSizeProvider()
        for (pos in rangeStart until rangeEnd) {
            val model = modelProvider(pos) ?: continue
            var req = requestManager.asBitmap().load(model).apply(options)
            val signature = signatureProvider?.invoke(pos)
            if (signature != null) {
                req = req.signature(signature)
            }
            if (bucket > 0) {
                req.preload(bucket, bucket)
            } else {
                req.preload()
            }
        }
    }
}
