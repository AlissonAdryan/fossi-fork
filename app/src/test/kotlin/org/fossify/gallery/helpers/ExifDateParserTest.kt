package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

class ExifDateParserTest {
    private val parser = ExifDateParser(Locale.US)

    @Test
    fun `parses every known format`() {
        val expected = GregorianCalendar(2018, Calendar.SEPTEMBER, 5, 15, 9, 5).timeInMillis
        assertEquals(expected, parser.parse("2018:09:05 15:09:05"))
        assertEquals(expected, parser.parse("2018-09-05T15:09:05"))
        assertEquals(expected, parser.parse("2018/09/05 15:09:05"))
        assertEquals(expected, parser.parse("2018:09:05 15:09:05"))
    }

    @Test
    fun `ignores damaged dates`() {
        assertNull(parser.parse(""))
        assertNull(parser.parse("2018:09:05"))
        assertNull(parser.parse("2018x09x05 15:09:05"))
        assertNull(parser.parse("    :  :     :  :  "))
    }
}
