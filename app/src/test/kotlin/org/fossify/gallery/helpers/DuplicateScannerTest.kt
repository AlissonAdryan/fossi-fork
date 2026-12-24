package org.fossify.gallery.helpers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.fossify.gallery.models.DuplicateCandidate
import org.fossify.gallery.models.DuplicateGroup
import org.fossify.gallery.models.FileHash
import org.fossify.gallery.models.FileStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections

class DuplicateScannerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val storage = FakeStorage()
    private val hashStore = FakeHashStore()

    private class FakeStorage : DuplicateScanner.Storage {
        val inodes = HashMap<String, Long>()
        val changes = HashMap<String, Long>()
        var isReliable = true
        var onStamp: (String) -> Unit = {}

        override fun getStamp(path: String): FileStamp? {
            onStamp(path)
            val file = File(path)
            if (!file.exists()) {
                return null
            }
            return FileStamp(file.length(), 1L, changes[path] ?: 0L, 1L, inodes[path] ?: path.hashCode().toLong())
        }

        override fun hasReliableStamps(path: String) = isReliable
    }

    private class FakeHashStore : DuplicateScanner.HashStore {
        val hashes: MutableMap<String, FileHash> = Collections.synchronizedMap(HashMap())

        override fun find(paths: List<String>) = paths.mapNotNull { hashes[it] }

        override suspend fun save(hashes: List<FileHash>) {
            hashes.forEach { this.hashes[it.path] = it }
        }
    }

    private fun createFile(name: String, content: ByteArray): DuplicateCandidate {
        val file = File(temporaryFolder.root, name)
        file.writeBytes(content)
        return DuplicateCandidate(file.path, file.parent!!, name, 1L, file.length(), TYPE_IMAGES, false, 0L)
    }

    private fun content(size: Int, changedIndex: Int = -1) = ByteArray(size) {
        if (it == changedIndex) 1 else 0
    }

    private fun createScanner(parallelism: Int = 2) =
        DuplicateScanner(storage, hashStore, Dispatchers.IO, parallelism)

    private suspend fun scan(vararg groups: List<DuplicateCandidate>): List<DuplicateGroup> {
        return createScanner().scan(groups.toList()).toList().flatMap { it.foundGroups }
    }

    private fun List<DuplicateGroup>.names() = map { group -> group.files.map { it.media.name }.sorted() }

    @Test
    fun findsIdenticalFilesOnly() = runTest {
        val found = scan(
            listOf(
                createFile("a", content(BIG)),
                createFile("b", content(BIG)),
                createFile("other start", content(BIG, 0)),
                createFile("other middle", content(BIG, BIG / 2))
            )
        )
        assertEquals(listOf(listOf("a", "b")), found.names())
        assertEquals(BIG.toLong(), found.single().reclaimableSize)
    }

    @Test
    fun sameSizeCanContainMultipleGroups() = runTest {
        val found = scan(
            listOf(
                createFile("a", content(100)),
                createFile("b", content(100, 5)),
                createFile("c", content(100)),
                createFile("d", content(100, 5))
            )
        )
        assertEquals(setOf(listOf("a", "c"), listOf("b", "d")), found.names().toSet())
    }

    @Test
    fun everyCheckedFileIsReported() = runTest {
        val groups = (1..40).map { size ->
            listOf(createFile("a$size", content(size)), createFile("b$size", content(size)))
        }
        val updates = createScanner(parallelism = 3).scan(groups).toList()
        assertEquals(80, updates.sumOf { it.checkedFiles })
        assertEquals(40, updates.sumOf { it.foundGroups.size })
        assertEquals(80, hashStore.hashes.size)
    }

    @Test
    fun missingAndResizedFilesAreIgnored() = runTest {
        val files = listOf("a", "b", "c").map { createFile(it, content(100)) }
        File(files[0].path).delete()
        File(files[1].path).writeBytes(content(50))
        assertTrue(scan(files).isEmpty())
    }

    @Test
    fun sameFileAtTwoPathsIsNotADuplicate() = runTest {
        val files = listOf("a", "b").map { createFile(it, content(100)) }
        files.forEach { storage.inodes[it.path] = 7L }
        assertTrue(scan(files).isEmpty())
    }

    @Test
    fun unknownInodesDoNotHideDuplicates() = runTest {
        val files = listOf("a", "b").map { createFile(it, content(100)) }
        files.forEach { storage.inodes[it.path] = 0L }
        assertEquals(1, scan(files).size)
    }

    @Test
    fun cachedHashesAreUsedUntilTheFileChanges() = runTest {
        val files = listOf("a", "b").map { createFile(it, content(BIG)) }
        assertEquals(1, scan(files).size)

        // the stamp stays the same, so the new content is not noticed
        File(files[0].path).writeBytes(content(BIG, 0))
        assertEquals(1, scan(files).size)

        storage.changes[files[0].path] = 1L
        assertTrue(scan(files).isEmpty())
    }

    @Test
    fun unreliableStampsAreVerifiedByReadingTheEndsAgain() = runTest {
        storage.isReliable = false
        val files = listOf("a", "b").map { createFile(it, content(BIG)) }
        assertEquals(1, scan(files).size)

        File(files[0].path).writeBytes(content(BIG, 0))
        assertTrue(scan(files).isEmpty())
    }

    @Test
    fun filesChangedWhileReadingAreIgnored() = runTest {
        val files = listOf("a", "b").map { createFile(it, content(100)) }
        var stamps = 0L
        storage.onStamp = { if (it == files[0].path) storage.changes[it] = ++stamps }
        assertTrue(scan(files).isEmpty())
        assertTrue(files[0].path !in hashStore.hashes)
    }

    @Test
    fun cancelledScanKeepsTheAlreadyKnownHashes() = runTest {
        val groups = (1..500).map { size ->
            listOf(createFile("a$size", content(size)), createFile("b$size", content(size)))
        }
        createScanner(parallelism = 1).scan(groups).first()
        assertTrue(hashStore.hashes.isNotEmpty())
        assertTrue(hashStore.hashes.size < 1000)
    }

    @Test
    fun nothingToScan() = runTest {
        assertTrue(scan().isEmpty())
    }

    private companion object {
        const val BIG = 200_000
    }
}
