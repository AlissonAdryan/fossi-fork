package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("MagicNumber")
class VideoSeekThrottlerTest {
    @Test
    fun `drag switches to fast seek, throttles rapid moves to 60ms, and finishes with exact seek`() {
        val throttler = VideoSeekThrottler(throttleMs = 60L)
        val events = ArrayList<String>()
        val seeks = ArrayList<Long>()
        var scheduledDelay: Long? = null
        var scheduledAction: (() -> Unit)? = null
        var canceled = false

        throttler.onDragStart { events.add("fast") }
        assertEquals(listOf("fast"), events)

        throttler.onDragSeek(
            positionMs = 1000L,
            nowMs = 100L,
            onSeekNow = { seeks.add(it) },
            onScheduleDelayed = { d, a ->
                scheduledDelay = d
                scheduledAction = a
            }
        )
        assertEquals(listOf(1000L), seeks)
        assertNull(scheduledAction)

        throttler.onDragSeek(
            positionMs = 1200L,
            nowMs = 120L,
            onSeekNow = { seeks.add(it) },
            onScheduleDelayed = { d, a ->
                scheduledDelay = d
                scheduledAction = a
            }
        )
        throttler.onDragSeek(
            positionMs = 1500L,
            nowMs = 135L,
            onSeekNow = { seeks.add(it) },
            onScheduleDelayed = { d, a ->
                scheduledDelay = d
                scheduledAction = a
            }
        )
        assertEquals(listOf(1000L), seeks)
        assertEquals(40L, scheduledDelay)

        scheduledAction!!.invoke()
        assertEquals(listOf(1000L, 1500L), seeks)

        throttler.onDragEnd(
            finalPositionMs = 1550L,
            onCancelScheduled = { canceled = true },
            onSetExactSeek = { events.add("exact") },
            onSeekExact = { seeks.add(it) }
        )
        assertTrue(canceled)
        assertEquals(listOf("fast", "exact"), events)
        assertEquals(listOf(1000L, 1500L, 1550L), seeks)
    }

    @Test
    fun `cancel prevents pending delayed seek from firing`() {
        val throttler = VideoSeekThrottler(throttleMs = 60L)
        val seeks = ArrayList<Long>()
        var pending: (() -> Unit)? = null
        var canceled = false

        throttler.onDragStart { }
        throttler.onDragSeek(100L, 0L, { seeks.add(it) }, { _, a -> pending = a })
        throttler.onDragSeek(500L, 10L, { seeks.add(it) }, { _, a -> pending = a })
        assertFalse(canceled)

        throttler.cancel { canceled = true }
        pending?.invoke()
        assertTrue(canceled)
        assertEquals(listOf(100L), seeks)
    }
}
