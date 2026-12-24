package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.ZoneId
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class FastDateBucketerTest {

    private fun calendarDayStart(ts: Long, zoneId: ZoneId, resetDays: Boolean): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone(zoneId), Locale.ENGLISH).apply {
            timeInMillis = ts
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (resetDays) {
                set(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return cal.timeInMillis
    }

    @Test
    fun matchesCalendarMidnightAndMonthStart() {
        val zones = listOf(ZoneId.of("UTC"), ZoneId.of("America/Sao_Paulo"), ZoneId.of("America/New_York"))
        val timestamps = listOf(
            1_700_000_000_000L, // 2023-11-14
            1_700_000_123_456L, // same day
            1_709_164_800_000L, // leap day 2024-02-29 UTC
            1_709_251_199_999L, // end of leap day UTC
            1_710_054_000_000L, // US DST spring forward 2024-03-10
            1_730_613_600_000L, // US DST fall back 2024-11-03
            1_735_689_599_999L  // 2024-12-31 23:59:59.999 UTC
        )

        for (zone in zones) {
            val bucketer = FastDateBucketer(zone)
            for (ts in timestamps) {
                assertEquals(
                    "Day mismatch in $zone for $ts",
                    calendarDayStart(ts, zone, false),
                    bucketer.getDayStartMs(ts)
                )
                assertEquals(
                    "Month mismatch in $zone for $ts",
                    calendarDayStart(ts, zone, true),
                    bucketer.getMonthStartMs(ts)
                )
            }
        }
    }

    @Test
    fun formatsDayAndMonthConsistently() {
        val bucketer = FastDateBucketer(ZoneId.of("UTC"))
        val dayTs = bucketer.getDayStartMs(1_709_164_800_000L) // 2024-02-29
        assertEquals("2024-02-29", bucketer.formatDay(dayTs, "yyyy-MM-dd", Locale.ENGLISH))
        assertEquals("February 2024", bucketer.formatMonth(dayTs, Locale.ENGLISH))
        assertNotEquals(dayTs, bucketer.getDayStartMs(dayTs + 86_400_000L))
    }
}
