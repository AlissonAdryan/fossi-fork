package org.fossify.gallery.helpers

import java.text.Normalizer
import java.util.Arrays
import java.util.Locale

object FastAlphanumericComparator : Comparator<String> {
    private const val ASCII_LIMIT = 128
    private const val ASCII_CASE_DELTA = 32
    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        val lenA = a.length
        val lenB = b.length
        var result = 0

        while (i < lenA && j < lenB && result == 0) {
            val ca = a[i]
            val cb = b[j]

            if (isAsciiDigit(ca) && isAsciiDigit(cb)) {
                var endI = i
                while (endI < lenA && isAsciiDigit(a[endI])) endI++
                var endJ = j
                while (endJ < lenB && isAsciiDigit(b[endJ])) endJ++

                result = compareNumericSlice(a, b, i, endI, j, endJ)
                i = endI
                j = endJ
            } else {
                val fa = foldAsciiLower(ca)
                val fb = foldAsciiLower(cb)
                if (fa != fb) {
                    result = fa.compareTo(fb)
                } else {
                    i++
                    j++
                }
            }
        }

        return if (result != 0) result else lenA.compareTo(lenB)
    }

    fun normalizeForSort(input: String): String {
        var hasNonAscii = false
        for (idx in input.indices) {
            if (input[idx].code >= ASCII_LIMIT) {
                hasNonAscii = true
                break
            }
        }
        if (!hasNonAscii) {
            return input
        }
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(normalized, "").lowercase(Locale.getDefault())
    }

    fun <T> sortByKey(
        items: MutableList<T>,
        numeric: Boolean,
        descending: Boolean,
        keyExtractor: (T) -> String
    ) {
        val size = items.size
        if (size <= 1) {
            return
        }

        // Schwartzian transform: extract and normalize sort keys once in O(N)
        val keys = Array(size) { idx -> normalizeForSort(keyExtractor(items[idx])) }
        val indices = arrayOfNulls<Int>(size)
        for (idx in 0 until size) {
            indices[idx] = idx
        }

        @Suppress("UNCHECKED_CAST")
        val typedIndices = indices as Array<Int>
        Arrays.sort(typedIndices) { idxA, idxB ->
            val cmp = if (numeric) {
                compare(keys[idxA], keys[idxB])
            } else {
                keys[idxA].compareTo(keys[idxB], ignoreCase = true)
            }
            if (descending) -cmp else cmp
        }

        val snapshot = ArrayList<T>(items)
        for (pos in 0 until size) {
            items[pos] = snapshot[typedIndices[pos]]
        }
    }

    private fun compareNumericSlice(
        a: String,
        b: String,
        startI: Int,
        endI: Int,
        startJ: Int,
        endJ: Int
    ): Int {
        var sigI = startI
        while (sigI < endI && a[sigI] == '0') sigI++
        var sigJ = startJ
        while (sigJ < endJ && b[sigJ] == '0') sigJ++

        val sigLenA = endI - sigI
        val sigLenB = endJ - sigJ
        var result = sigLenA.compareTo(sigLenB)

        if (result == 0) {
            var offset = 0
            while (offset < sigLenA && result == 0) {
                result = a[sigI + offset].compareTo(b[sigJ + offset])
                offset++
            }
        }

        // Numerically equal: break ties by shorter leading-zero count first
        return if (result != 0) result else (endI - startI).compareTo(endJ - startJ)
    }

    private fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'

    private fun foldAsciiLower(c: Char): Char =
        if (c in 'A'..'Z') (c.code + ASCII_CASE_DELTA).toChar() else c
}
