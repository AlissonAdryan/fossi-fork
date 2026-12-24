package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RecycleBinCleanerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var bin: File

    @Before
    fun setUp() {
        bin = temporaryFolder.newFolder("files")
    }

    private fun createBinFile(path: String) = File(bin, path).apply {
        parentFile!!.mkdirs()
        writeText("content")
    }

    @Test
    fun itemsExpireAfterExactlyThirtyDays() {
        val now = 100 * DAY
        assertEquals(70 * DAY, RecycleBinCleaner.getExpirationCutoff(now))
    }

    @Test
    fun startedDaysCountAsWholeOnes() {
        assertEquals(30, RecycleBinCleaner.getDaysLeft(DAY, DAY))
        assertEquals(30, RecycleBinCleaner.getDaysLeft(DAY, DAY + 1))
        assertEquals(29, RecycleBinCleaner.getDaysLeft(DAY, 2 * DAY))
        assertEquals(1, RecycleBinCleaner.getDaysLeft(DAY, 31 * DAY - 1))
        assertEquals(0, RecycleBinCleaner.getDaysLeft(DAY, 31 * DAY))
    }

    @Test
    fun daysLeftStayInRangeWhenTheClockChanges() {
        assertEquals(30, RecycleBinCleaner.getDaysLeft(50 * DAY, DAY))
        assertEquals(0, RecycleBinCleaner.getDaysLeft(DAY, 5000 * DAY))
    }

    @Test
    fun binIsCheckedOnceADay() {
        assertFalse(RecycleBinCleaner.isCheckDue(lastCheck = 10 * DAY, now = 11 * DAY - 1))
        assertTrue(RecycleBinCleaner.isCheckDue(lastCheck = 10 * DAY, now = 11 * DAY))
        assertTrue(RecycleBinCleaner.isCheckDue(lastCheck = 10 * DAY, now = 9 * DAY))
    }

    @Test
    fun deletesFilesAndTheFoldersLeftEmpty() {
        val expired = createBinFile("storage/emulated/0/DCIM/Trip/a.jpg")
        val kept = createBinFile("storage/emulated/0/Pictures/b.jpg")

        val path = "recycle_bin/storage/emulated/0/DCIM/Trip/a.jpg"
        assertEquals(listOf(path), RecycleBinCleaner.deleteBinFiles(bin, listOf(path)))

        assertFalse(expired.exists())
        assertFalse(File(bin, "storage/emulated/0/DCIM").exists())
        assertTrue(kept.exists())
    }

    @Test
    fun neverDeletesTheBinItself() {
        createBinFile("a.jpg")
        RecycleBinCleaner.deleteBinFiles(bin, listOf("recycle_bin/a.jpg", "recycle_bin/", "recycle_bin"))
        assertTrue(bin.exists())
    }

    @Test
    fun missingFilesAreReportedAsDeleted() {
        val path = "recycle_bin/storage/emulated/0/missing.jpg"
        assertEquals(listOf(path), RecycleBinCleaner.deleteBinFiles(bin, listOf(path)))
    }

    @Test
    fun filesOutsideOfTheBinAreNeverTouched() {
        val outside = temporaryFolder.newFile("important.jpg")
        val paths = listOf(
            outside.absolutePath,
            "recycle_bin/../important.jpg",
            "recycle_bin/storage/../../important.jpg",
            "recycle_binary/important.jpg"
        )

        assertEquals(emptyList<String>(), RecycleBinCleaner.deleteBinFiles(bin, paths))
        assertTrue(outside.exists())
    }

    @Test
    fun foldersAreNotDeleted() {
        val file = createBinFile("storage/emulated/0/b.jpg")
        assertEquals(emptyList<String>(), RecycleBinCleaner.deleteBinFiles(bin, listOf("recycle_bin/storage")))
        assertTrue(file.exists())
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
