package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@Suppress("MagicNumber")
class DurationFormatCacheTest {

    @Test
    fun formatsBoundaryAndStandardDurations() {
        assertEquals("00:00", DurationFormatCache.format(0))
        assertEquals("00:05", DurationFormatCache.format(5))
        assertEquals("00:59", DurationFormatCache.format(59))
        assertEquals("01:00", DurationFormatCache.format(60))
        assertEquals("01:05", DurationFormatCache.format(65))
        assertEquals("09:59", DurationFormatCache.format(599))
        assertEquals("59:59", DurationFormatCache.format(3599))
        assertEquals("1:01:01", DurationFormatCache.format(3661))
    }

    @Test
    fun clampsNegativeInputToZero() {
        assertEquals("00:00", DurationFormatCache.format(-10))
    }

    @Test
    fun reusesCachedStringInstance() {
        val first = DurationFormatCache.format(125)
        val second = DurationFormatCache.format(125)
        assertSame(first, second)
    }
}
