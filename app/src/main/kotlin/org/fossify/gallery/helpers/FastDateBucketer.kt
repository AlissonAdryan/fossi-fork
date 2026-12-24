package org.fossify.gallery.helpers

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class FastDateBucketer(private val zoneId: ZoneId = ZoneId.systemDefault()) {
    private var cachedDayStartMs = Long.MIN_VALUE
    private var cachedDayEndMs = Long.MIN_VALUE

    private var cachedMonthStartMs = Long.MIN_VALUE
    private var cachedMonthEndMs = Long.MIN_VALUE

    private val formatters = HashMap<String, DateTimeFormatter>()

    fun getDayStartMs(ts: Long): Long {
        if (ts >= cachedDayStartMs && ts < cachedDayEndMs) {
            return cachedDayStartMs
        }
        val date = Instant.ofEpochMilli(ts).atZone(zoneId).toLocalDate()
        cachedDayStartMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        cachedDayEndMs = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return cachedDayStartMs
    }

    fun getMonthStartMs(ts: Long): Long {
        if (ts >= cachedMonthStartMs && ts < cachedMonthEndMs) {
            return cachedMonthStartMs
        }
        val firstOfMonth = Instant.ofEpochMilli(ts).atZone(zoneId).toLocalDate().withDayOfMonth(1)
        cachedMonthStartMs = firstOfMonth.atStartOfDay(zoneId).toInstant().toEpochMilli()
        cachedMonthEndMs = firstOfMonth.plusMonths(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return cachedMonthStartMs
    }

    fun formatDay(tsMs: Long, pattern: String, locale: Locale = Locale.ENGLISH): String {
        val formatter = getFormatter(pattern, locale)
        return formatter.format(Instant.ofEpochMilli(tsMs).atZone(zoneId))
    }

    fun formatMonth(tsMs: Long, locale: Locale = Locale.ENGLISH): String {
        return formatDay(tsMs, MONTH_YEAR_PATTERN, locale)
    }

    private fun getFormatter(pattern: String, locale: Locale): DateTimeFormatter {
        val cacheKey = "$pattern|${locale.toLanguageTag()}"
        return formatters.getOrPut(cacheKey) {
            DateTimeFormatter.ofPattern(pattern, locale)
        }
    }

    companion object {
        const val MONTH_YEAR_PATTERN = "MMMM yyyy"
    }
}
