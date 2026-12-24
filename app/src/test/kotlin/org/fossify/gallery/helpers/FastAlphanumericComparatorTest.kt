package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FastAlphanumericComparatorTest {

    @Test
    fun comparesNumericRunsNaturally() {
        assertTrue(FastAlphanumericComparator.compare("IMG_2.jpg", "IMG_10.jpg") < 0)
        assertTrue(FastAlphanumericComparator.compare("IMG_10.jpg", "IMG_2.jpg") > 0)
        assertEquals(0, FastAlphanumericComparator.compare("IMG_42.jpg", "img_42.jpg"))
    }

    @Test
    fun handlesLeadingZerosAndHugeNumbers() {
        assertTrue(FastAlphanumericComparator.compare("file_01.jpg", "file_2.jpg") < 0)
        assertTrue(FastAlphanumericComparator.compare("file_1.jpg", "file_01.jpg") < 0)
        val hugeA = "a_999999999999999999999999999998.jpg"
        val hugeB = "a_999999999999999999999999999999.jpg"
        assertTrue(FastAlphanumericComparator.compare(hugeA, hugeB) < 0)
    }

    @Test
    fun asciiFastPathReturnsSameInstance() {
        val ascii = "IMG_20251224_123456.jpg"
        assertSame(ascii, FastAlphanumericComparator.normalizeForSort(ascii))
    }

    @Test
    fun sortByKeyHandlesUnicodeAndDescending() {
        val items = mutableListOf("IMG_10", "Árvore", "arvore_2", "IMG_2", "beta")
        FastAlphanumericComparator.sortByKey(items, numeric = true, descending = false) { it }
        assertEquals(listOf("Árvore", "arvore_2", "beta", "IMG_2", "IMG_10"), items)

        FastAlphanumericComparator.sortByKey(items, numeric = true, descending = true) { it }
        assertEquals(listOf("IMG_10", "IMG_2", "beta", "arvore_2", "Árvore"), items)
    }

    @Test
    fun sortByKeyFiftyThousandItemsMatchesNaturalOrder() {
        val count = 50_000
        val items = ArrayList<String>(count)
        for (i in count downTo 1) {
            items.add("IMG_$i.jpg")
        }
        FastAlphanumericComparator.sortByKey(items, numeric = true, descending = false) { it }
        assertEquals("IMG_1.jpg", items.first())
        assertEquals("IMG_2.jpg", items[1])
        assertEquals("IMG_10.jpg", items[9])
        assertEquals("IMG_50000.jpg", items.last())
    }
}
