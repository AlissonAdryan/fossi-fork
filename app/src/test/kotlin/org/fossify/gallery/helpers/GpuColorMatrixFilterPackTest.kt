package org.fossify.gallery.helpers

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class GpuColorMatrixFilterPackTest {
    private val names = readFilterNames()
    private val filters = GpuColorMatrixFilterPack.getFilters("None", names)

    // unit tests run in the module folder
    private fun readFilterNames(): Array<String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/donottranslate.xml"))
        val items = document.getElementsByTagName("item")
        return Array(items.length) { items.item(it).textContent }
    }

    private fun filter(name: String) = filters.first { it.name == name }

    @Test
    fun `starts with a filter that changes nothing`() {
        val none = filters.first()
        assertEquals("None", none.name)
        assertTrue(none.isIdentity)
        assertArrayEquals(intArrayOf(12, 130, 255), none.transform(12, 130, 255))
    }

    @Test
    fun `resources name every filter`() {
        assertEquals(17, filters.size)
        assertEquals(filters.size, filters.map { it.name }.toSet().size)
        assertTrue(filters.drop(1).none { it.isIdentity })
        assertThrows(IllegalArgumentException::class.java) {
            GpuColorMatrixFilterPack.getFilters("None", arrayOf("Struck"))
        }
    }

    @Test
    fun `black and white filters remove all colors`() {
        for (name in listOf("Adele", "Cruz", "Metropolis")) {
            val (red, green, blue) = filter(name).transform(200, 40, 90)
            assertEquals(name, red, green)
            assertEquals(name, green, blue)
        }
    }

    @Test
    fun `results stay in the range of a channel`() {
        for (filter in filters) {
            for (value in listOf(0, 255)) {
                assertTrue(filter.name, filter.transform(value, value, value).all { it in 0..255 })
            }
        }
    }

    @Test
    fun `filters keep the tint of the originals`() {
        // blue mess lifts the greens and blues, clarendon boosts the blues the most
        assertArrayEquals(intArrayOf(98, 130, 130), filter("BlueMess").transform(100, 100, 100))
        val (red, green, blue) = filter("Clarendon").transform(128, 128, 128)
        assertTrue(blue > green && green > red)
    }

    @Test
    fun `only the original vignette filters have one`() {
        val withVignette = filters.filter { it.vignetteAlpha > 0 }.map { it.name }
        assertEquals(listOf("OldMan", "Rise", "April", "Haan"), withVignette)
        assertFalse(filters.any { it.vignetteAlpha !in 0..255 })
    }
}
