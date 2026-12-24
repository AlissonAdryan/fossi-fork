package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.security.MessageDigest

class FileHasherTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val hasher = FileHasher()

    private fun createFile(content: ByteArray) = temporaryFolder.newFile().apply { writeBytes(content) }.path

    private fun createContent(size: Int) = ByteArray(size) { (it * 31 % 251).toByte() }

    private fun sha256(content: ByteArray) = MessageDigest.getInstance("SHA-256").digest(content).toHexString()

    @Test
    fun fullHashCoversFilesBiggerThanTheBuffer() {
        val content = createContent(700_001)
        assertEquals(sha256(content), hasher.fullHash(createFile(content), content.size.toLong()))
    }

    @Test
    fun quickHashCoversSmallFilesCompletely() {
        listOf(1, 100, LIMIT - 1, LIMIT).forEach { size ->
            val content = createContent(size)
            assertEquals(sha256(content), hasher.quickHash(createFile(content), size.toLong()))
        }
    }

    @Test
    fun quickHashOfBigFilesUsesBothEndsOnly() {
        val content = createContent(LIMIT * 4)
        val original = hasher.quickHash(createFile(content), content.size.toLong())

        fun hashWithChangedByte(index: Int): String {
            val changed = content.copyOf().also { it[index] = (it[index] + 1).toByte() }
            return hasher.quickHash(createFile(changed), changed.size.toLong())
        }

        assertNotEquals(original, hashWithChangedByte(0))
        assertNotEquals(original, hashWithChangedByte(content.size - 1))
        assertEquals(original, hashWithChangedByte(content.size / 2))
    }

    @Test
    fun hasherCanBeReusedAfterAnError() {
        val content = createContent(1000)
        val path = createFile(content)
        assertThrows(IOException::class.java) { hasher.fullHash(path, 2000) }
        assertThrows(IOException::class.java) { hasher.fullHash("$path.missing", 1000) }
        assertEquals(sha256(content), hasher.fullHash(path, 1000))
    }

    @Test
    fun readingCanBeInterrupted() {
        var reads = 0
        val interrupted = FileHasher { check(++reads <= 2) }
        val content = createContent(1_000_000)
        assertThrows(IllegalStateException::class.java) { interrupted.fullHash(createFile(content), 1_000_000) }
        assertEquals(3, reads)
    }

    private companion object {
        const val LIMIT = FileHasher.QUICK_HASH_SIZE.toInt()
    }
}
