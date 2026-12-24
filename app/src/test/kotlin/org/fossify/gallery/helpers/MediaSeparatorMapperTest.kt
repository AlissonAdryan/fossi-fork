package org.fossify.gallery.helpers

import androidx.paging.PagingData
import androidx.paging.insertSeparators
import androidx.paging.testing.asSnapshot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

@Suppress("MagicNumber")
class MediaSeparatorMapperTest {
    private val utc = ZoneOffset.UTC
    private val nowMs = Instant.parse("2026-12-24T15:00:00Z").toEpochMilli()
    private val yesterdayMs = Instant.parse("2026-12-23T12:00:00Z").toEpochMilli()
    private val olderDayMs = Instant.parse("2026-12-10T09:30:00Z").toEpochMilli()
    private val previousMonthMs = Instant.parse("2026-11-15T08:00:00Z").toEpochMilli()

    private fun medium(
        id: Long,
        name: String = "img_$id.jpg",
        parentPath: String = "/storage/DCIM/Camera",
        taken: Long = nowMs,
        modified: Long = taken,
        type: Int = TYPE_IMAGES
    ) = Medium(
        id = id,
        name = name,
        path = "$parentPath/$name",
        parentPath = parentPath,
        modified = modified,
        taken = taken,
        size = 1024L,
        type = type,
        videoDuration = 0,
        isFavorite = false,
        deletedTS = 0L,
        mediaStoreId = id
    )

    private fun mapper(
        grouping: Int,
        sectionCounts: Map<String, Int> = emptyMap()
    ) = MediaSeparatorMapper(
        grouping = grouping,
        dateFormatPattern = "yyyy-MM-dd",
        todayLabel = "Today",
        yesterdayLabel = "Yesterday",
        unknownLabel = "Unknown",
        fileTypeLabelProvider = { type -> if (type == TYPE_VIDEOS) "Videos" else "Images" },
        folderLabelProvider = { path -> path.substringAfterLast('/') },
        sectionCounts = sectionCounts,
        nowMs = nowMs,
        zoneId = utc
    )

    @Test
    fun `daily date grouping emits Today, Yesterday, and formatted date without duplicates`() {
        val m = mapper(GROUP_BY_DATE_TAKEN_DAILY or GROUP_DESCENDING)
        assertTrue(m.isGroupingEnabled)

        val todayA = medium(1L, taken = nowMs)
        val todayB = medium(2L, taken = nowMs - 3_600_000L)
        val yesterday = medium(3L, taken = yesterdayMs)
        val older = medium(4L, taken = olderDayMs)

        assertEquals("Today", m.separatorBetween(null, todayA)?.title)
        assertNull(m.separatorBetween(todayA, todayB))
        assertEquals("Yesterday", m.separatorBetween(todayB, yesterday)?.title)
        assertEquals("2026-12-10", m.separatorBetween(yesterday, older)?.title)
        assertNull(m.separatorBetween(older, null))
    }

    @Test
    fun `monthly grouping and section counts format expected headers`() {
        val counts = mapOf("2026-12" to 2, "2026-11" to 1)
        val m = mapper(
            grouping = GROUP_BY_DATE_TAKEN_MONTHLY or GROUP_SHOW_FILE_COUNT,
            sectionCounts = counts
        )
        val decA = medium(1L, taken = nowMs)
        val decB = medium(2L, taken = olderDayMs)
        val nov = medium(3L, taken = previousMonthMs)

        val firstTitle = m.separatorBetween(null, decA)?.title
        assertNotNullTitleWithSuffix(firstTitle, "(2)")
        assertNull(m.separatorBetween(decA, decB))
        val novTitle = m.separatorBetween(decB, nov)?.title
        assertNotNullTitleWithSuffix(novTitle, "(1)")
    }

    @Test
    fun `disabled grouping never emits separators`() {
        val m = mapper(GROUP_BY_NONE)
        assertFalse(m.isGroupingEnabled)
        assertNull(m.separatorBetween(null, medium(1L)))
        assertNull(m.separatorBetween(medium(1L, taken = nowMs), medium(2L, taken = olderDayMs)))
    }

    @Test
    fun `file type and folder groupings separate correctly`() {
        val typeMapper = mapper(GROUP_BY_FILE_TYPE or GROUP_SHOW_FILE_COUNT, mapOf(TYPE_IMAGES.toString() to 5))
        val img = medium(1L, type = TYPE_IMAGES)
        val vid = medium(2L, type = TYPE_VIDEOS)
        assertEquals("Images (5)", typeMapper.separatorBetween(null, img)?.title)
        assertEquals("Videos", typeMapper.separatorBetween(img, vid)?.title)

        val folderMapper = mapper(
            GROUP_BY_FOLDER or GROUP_SHOW_FILE_COUNT,
            mapOf("/storage/dcim/camera" to 10)
        )
        val camA = medium(1L, parentPath = "/storage/DCIM/Camera")
        val camB = medium(2L, parentPath = "/storage/dcim/camera")
        val down = medium(3L, parentPath = "/storage/Download")
        assertEquals("Camera (10)", folderMapper.separatorBetween(null, camA)?.title)
        assertNull(folderMapper.separatorBetween(camA, camB))
        assertEquals("Download", folderMapper.separatorBetween(camB, down)?.title)
    }

    @Test
    fun `PagingData insertSeparators produces interleaved sections and media snapshot`() = runTest {
        val items = listOf<ThumbnailItem>(
            medium(1L, taken = nowMs),
            medium(2L, taken = nowMs - 60_000L),
            medium(3L, taken = yesterdayMs),
            medium(4L, taken = olderDayMs)
        )
        val m = mapper(GROUP_BY_DATE_TAKEN_DAILY or GROUP_DESCENDING)
        val pagingData = PagingData.from(items).insertSeparators { before, after ->
            m.separatorBetween(before as? Medium, after as? Medium)
        }
        val snapshot = flowOf(pagingData).asSnapshot()
        assertEquals(7, snapshot.size)
        assertEquals("Today", (snapshot[0] as ThumbnailSection).title)
        assertEquals(1L, (snapshot[1] as Medium).id)
        assertEquals(2L, (snapshot[2] as Medium).id)
        assertEquals("Yesterday", (snapshot[3] as ThumbnailSection).title)
        assertEquals(3L, (snapshot[4] as Medium).id)
        assertEquals("2026-12-10", (snapshot[5] as ThumbnailSection).title)
        assertEquals(4L, (snapshot[6] as Medium).id)
    }

    private fun assertNotNullTitleWithSuffix(title: String?, suffix: String) {
        assertTrue("Expected non-null title ending with $suffix, got $title", title != null && title.endsWith(suffix))
    }
}
