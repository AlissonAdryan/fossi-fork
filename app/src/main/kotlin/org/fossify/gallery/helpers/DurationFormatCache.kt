package org.fossify.gallery.helpers

import java.util.concurrent.atomic.AtomicReferenceArray

object DurationFormatCache {
    private const val SECONDS_PER_MINUTE = 60
    private const val SECONDS_PER_HOUR = 3600
    private const val TWO_DIGIT_THRESHOLD = 10
    private const val MM_SS_LENGTH = 5
    private const val H_MM_SS_LENGTH = 8

    private val cache = AtomicReferenceArray<String?>(SECONDS_PER_HOUR)

    fun format(totalSeconds: Int): String {
        val safeSeconds = if (totalSeconds < 0) 0 else totalSeconds
        if (safeSeconds < SECONDS_PER_HOUR) {
            val cached = cache.get(safeSeconds)
            if (cached != null) {
                return cached
            }
            val formatted = formatMinutesSeconds(safeSeconds)
            cache.compareAndSet(safeSeconds, null, formatted)
            return cache.get(safeSeconds) ?: formatted
        }
        return formatHoursMinutesSeconds(safeSeconds)
    }

    private fun formatMinutesSeconds(totalSeconds: Int): String {
        val minutes = totalSeconds / SECONDS_PER_MINUTE
        val seconds = totalSeconds % SECONDS_PER_MINUTE
        return buildString(capacity = MM_SS_LENGTH) {
            appendTwoDigits(minutes)
            append(':')
            appendTwoDigits(seconds)
        }
    }

    private fun formatHoursMinutesSeconds(totalSeconds: Int): String {
        val hours = totalSeconds / SECONDS_PER_HOUR
        val remainder = totalSeconds % SECONDS_PER_HOUR
        val minutes = remainder / SECONDS_PER_MINUTE
        val seconds = remainder % SECONDS_PER_MINUTE
        return buildString(capacity = H_MM_SS_LENGTH) {
            append(hours)
            append(':')
            appendTwoDigits(minutes)
            append(':')
            appendTwoDigits(seconds)
        }
    }

    private fun StringBuilder.appendTwoDigits(value: Int) {
        if (value < TWO_DIGIT_THRESHOLD) {
            append('0')
        }
        append(value)
    }
}
