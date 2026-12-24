package org.fossify.gallery.helpers

import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.RequestManager
import kotlin.math.abs

class GlideScrollThrottleListener(
    private val requestManager: RequestManager,
    private val pauseThresholdPx: Int = DEFAULT_PAUSE_THRESHOLD_PX,
    private val resumeThresholdPx: Int = DEFAULT_RESUME_THRESHOLD_PX
) : RecyclerView.OnScrollListener() {

    private var isPausedByVelocity = false
    private var isFastScrolling = false

    val isPaused: Boolean
        get() = isPausedByVelocity || isFastScrolling

    override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
        when (newState) {
            RecyclerView.SCROLL_STATE_IDLE, RecyclerView.SCROLL_STATE_DRAGGING -> {
                isPausedByVelocity = false
                updatePauseState()
            }
        }
    }

    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
        if (recyclerView.scrollState != RecyclerView.SCROLL_STATE_SETTLING) {
            return
        }
        val velocity = maxOf(abs(dx), abs(dy))
        if (!isPausedByVelocity && velocity > pauseThresholdPx) {
            isPausedByVelocity = true
            updatePauseState()
        } else if (isPausedByVelocity && velocity < resumeThresholdPx) {
            isPausedByVelocity = false
            updatePauseState()
        }
    }

    fun setFastScrolling(active: Boolean) {
        if (isFastScrolling != active) {
            isFastScrolling = active
            updatePauseState()
        }
    }

    private fun updatePauseState() {
        val shouldPause = isPausedByVelocity || isFastScrolling
        if (shouldPause) {
            if (!requestManager.isPaused) {
                requestManager.pauseRequests()
            }
        } else if (requestManager.isPaused) {
            requestManager.resumeRequests()
        }
    }

    companion object {
        const val DEFAULT_PAUSE_THRESHOLD_PX = 90
        const val DEFAULT_RESUME_THRESHOLD_PX = 25
    }
}
