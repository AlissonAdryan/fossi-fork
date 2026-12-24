package org.fossify.gallery.helpers

class VideoSeekThrottler(
    private val throttleMs: Long = VIDEO_SEEK_THROTTLE_MS
) {
    private var lastSeekTimeMs = Long.MIN_VALUE
    private var pendingPositionMs: Long? = null
    private var isDragging = false

    fun onDragStart(onSetFastSeek: () -> Unit) {
        isDragging = true
        pendingPositionMs = null
        lastSeekTimeMs = Long.MIN_VALUE
        onSetFastSeek()
    }

    fun onDragSeek(
        positionMs: Long,
        nowMs: Long,
        onSeekNow: (Long) -> Unit,
        onScheduleDelayed: (Long, () -> Unit) -> Unit
    ) {
        val elapsed = if (lastSeekTimeMs == Long.MIN_VALUE) throttleMs else nowMs - lastSeekTimeMs
        if (elapsed >= throttleMs) {
            pendingPositionMs = null
            lastSeekTimeMs = nowMs
            onSeekNow(positionMs)
            return
        }
        val shouldSchedule = pendingPositionMs == null
        pendingPositionMs = positionMs
        if (shouldSchedule) {
            val delay = (throttleMs - elapsed).coerceAtLeast(1L)
            onScheduleDelayed(delay) {
                val target = pendingPositionMs
                pendingPositionMs = null
                if (target != null && isDragging) {
                    lastSeekTimeMs = nowMs + delay
                    onSeekNow(target)
                }
            }
        }
    }

    fun onDragEnd(
        finalPositionMs: Long,
        onCancelScheduled: () -> Unit,
        onSetExactSeek: () -> Unit,
        onSeekExact: (Long) -> Unit
    ) {
        isDragging = false
        pendingPositionMs = null
        lastSeekTimeMs = Long.MIN_VALUE
        onCancelScheduled()
        onSetExactSeek()
        onSeekExact(finalPositionMs)
    }

    fun cancel(onCancelScheduled: () -> Unit) {
        isDragging = false
        pendingPositionMs = null
        lastSeekTimeMs = Long.MIN_VALUE
        onCancelScheduled()
    }
}
