package org.fossify.gallery.helpers

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

/** Parses the dates stored in EXIF, reusing the formatters. Not thread safe. */
class ExifDateParser(private val locale: Locale = Locale.getDefault()) {
    private val formatters = HashMap<String, SimpleDateFormat>()

    /** @return milliseconds since the epoch, null if the date is not valid */
    fun parse(dateTime: String): Long? {
        if (dateTime.length <= TIME_SEPARATOR_INDEX) {
            return null
        }

        // some formats contain a "T" in the middle, some don't
        // sample dates: 2015-07-26T14:55:23, 2018:09:05 15:09:05
        val timeSeparator = if (dateTime[TIME_SEPARATOR_INDEX] == 'T') "'T'" else " "
        val dateSeparator = dateTime[DATE_SEPARATOR_INDEX]
        return try {
            val pattern = "yyyy${dateSeparator}MM${dateSeparator}dd${timeSeparator}kk:mm:ss"
            formatters.getOrPut(pattern) { SimpleDateFormat(pattern, locale) }.parse(dateTime)?.time
        } catch (_: ParseException) {
            null
        } catch (_: IllegalArgumentException) {
            // damaged metadata resulted in an invalid pattern
            null
        }
    }

    companion object {
        private const val DATE_SEPARATOR_INDEX = 4
        private const val TIME_SEPARATOR_INDEX = 10
    }
}
