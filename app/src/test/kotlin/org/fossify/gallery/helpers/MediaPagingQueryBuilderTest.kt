package org.fossify.gallery.helpers

import org.fossify.commons.helpers.FAVORITES
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.commons.helpers.SORT_BY_NAME
import org.fossify.commons.helpers.SORT_BY_PATH
import org.fossify.commons.helpers.SORT_BY_RANDOM
import org.fossify.commons.helpers.SORT_BY_SIZE
import org.fossify.commons.helpers.SORT_DESCENDING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("MagicNumber")
class MediaPagingQueryBuilderTest {

    private fun baseSpec(
        path: String = "/storage/emulated/0/DCIM/Camera",
        showAll: Boolean = false,
        allowedTypeMask: Int = TYPE_IMAGES or TYPE_VIDEOS,
        showHidden: Boolean = false,
        sorting: Int = SORT_DESCENDING,
        grouping: Int = GROUP_BY_DATE_TAKEN_DAILY or GROUP_DESCENDING,
        scrollHorizontally: Boolean = false,
        blockedParentPaths: List<String> = emptyList(),
        randomSeed: Long = 0L
    ) = MediaQuerySpec(
        path = path,
        showAll = showAll,
        allowedTypeMask = allowedTypeMask,
        showHidden = showHidden,
        sorting = sorting,
        grouping = grouping,
        scrollHorizontally = scrollHorizontally,
        blockedParentPaths = blockedParentPaths,
        randomSeed = randomSeed
    )

    @Test
    fun `buildPagedSql handles folder, showAll, favorites, and recycle bin scopes`() {
        val folderSpec = MediaPagingQueryBuilder.buildPagedSql(baseSpec())
        assertTrue(folderSpec.sql.contains("media.deleted_ts = 0"))
        assertTrue(folderSpec.sql.contains("AND media.parent_path = ?"))
        assertTrue(folderSpec.sql.contains("AND media.full_path NOT LIKE '%/.%'"))
        assertFalse(folderSpec.sql.contains("LIMIT"))
        assertFalse(folderSpec.sql.trimEnd().endsWith(";"))
        assertEquals("/storage/emulated/0/DCIM/Camera", folderSpec.args[0])

        val showAllSpec = MediaPagingQueryBuilder.buildPagedSql(baseSpec(showAll = true))
        assertFalse(showAllSpec.sql.contains("AND media.parent_path = ?"))

        val favSpec = MediaPagingQueryBuilder.buildPagedSql(baseSpec(path = FAVORITES, showAll = false))
        assertTrue(favSpec.sql.contains("AND media.is_favorite = 1"))
        assertFalse(favSpec.sql.contains("AND media.parent_path = ?"))

        val binSpec = MediaPagingQueryBuilder.buildPagedSql(baseSpec(path = RECYCLE_BIN, showHidden = false))
        assertTrue(binSpec.sql.contains("media.deleted_ts != 0"))
        assertFalse(binSpec.sql.contains("NOT LIKE '%/.%'"))
    }

    @Test
    fun `blockedParentPaths are filtered and capped at MAX_SQL_BLOCKED_PATHS`() {
        val oversized = (1..450).map { "/storage/blocked/$it" }
        val spec = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(showAll = true, blockedParentPaths = oversized)
        )
        assertTrue(spec.sql.contains("AND media.parent_path NOT IN ("))
        val expectedBlockedCount = MediaPagingQueryBuilder.MAX_SQL_BLOCKED_PATHS
        assertEquals(expectedBlockedCount, spec.args.count { it is String && it.startsWith("/storage/blocked/") })
        assertTrue(spec.args.size < 999)
    }

    @Test
    fun `aligned date grouping uses index-friendly ORDER BY without sqlite date functions`() {
        val takenAligned = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(
                sorting = SORT_DESCENDING,
                grouping = GROUP_BY_DATE_TAKEN_DAILY or GROUP_DESCENDING
            )
        )
        assertTrue(takenAligned.sql.endsWith("ORDER BY media.date_taken DESC, media.id DESC"))
        assertFalse(takenAligned.sql.contains("date(media.date_taken"))

        val monthlyAligned = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(
                sorting = SORT_DESCENDING,
                grouping = GROUP_BY_DATE_TAKEN_MONTHLY or GROUP_DESCENDING
            )
        )
        assertTrue(monthlyAligned.sql.endsWith("ORDER BY media.date_taken DESC, media.id DESC"))
        assertFalse(monthlyAligned.sql.contains("strftime("))

        val modifiedAligned = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(
                sorting = SORT_BY_DATE_MODIFIED or SORT_DESCENDING,
                grouping = GROUP_BY_LAST_MODIFIED_DAILY or GROUP_DESCENDING
            )
        )
        assertTrue(modifiedAligned.sql.endsWith("ORDER BY media.last_modified DESC, media.id DESC"))
    }

    @Test
    fun `mismatched grouping and sorting falls back to explicit group expression`() {
        val dailyByName = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(
                sorting = SORT_BY_NAME,
                grouping = GROUP_BY_DATE_TAKEN_DAILY or GROUP_DESCENDING
            )
        )
        assertTrue(dailyByName.sql.contains("date(media.date_taken / 1000, 'unixepoch', 'localtime') DESC"))
        assertTrue(dailyByName.sql.contains("media.filename COLLATE NOCASE ASC, media.id ASC"))

        val monthlyOppositeDir = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(
                sorting = SORT_DESCENDING,
                grouping = GROUP_BY_DATE_TAKEN_MONTHLY
            )
        )
        assertTrue(monthlyOppositeDir.sql.contains("strftime('%Y-%m', media.date_taken / 1000"))

        val byFolderPath = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(
                sorting = SORT_BY_PATH or SORT_DESCENDING,
                grouping = GROUP_BY_FOLDER
            )
        )
        assertTrue(byFolderPath.sql.contains("media.parent_path COLLATE NOCASE ASC"))
        assertTrue(byFolderPath.sql.contains("media.full_path COLLATE NOCASE DESC, media.id DESC"))
    }

    @Test
    fun `random sorting uses deterministic masked seed and horizontal scroll disables grouping`() {
        val seed = 0x1_ABCD_1234L
        val spec = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(
                sorting = SORT_BY_RANDOM,
                grouping = GROUP_BY_DATE_TAKEN_DAILY or GROUP_DESCENDING,
                scrollHorizontally = true,
                randomSeed = seed
            )
        )
        assertEquals(GROUP_BY_NONE, MediaPagingQueryBuilder.resolveEffectiveGrouping(GROUP_BY_FOLDER, true))
        assertTrue(spec.sql.contains("((media.id * 1103515245 + ?) & 2147483647) ASC"))
        assertTrue(spec.args.contains(seed and 2147483647L))
    }

    @Test
    fun `size sort and wrapper builders produce expected SQL`() {
        val paged = MediaPagingQueryBuilder.buildPagedSql(
            baseSpec(sorting = SORT_BY_SIZE or SORT_DESCENDING, grouping = GROUP_BY_NONE)
        )
        assertTrue(paged.sql.endsWith("ORDER BY media.size DESC, media.id DESC"))

        val countSql = MediaPagingQueryBuilder.buildCountSql(paged)
        assertEquals("SELECT COUNT(*) FROM (${paged.sql})", countSql.sql)
        assertEquals(paged.args, countSql.args)

        val windowSql = MediaPagingQueryBuilder.buildWindowedSql(paged, limit = 1000, offset = 250)
        assertEquals("SELECT * FROM (${paged.sql}) LIMIT ? OFFSET ?", windowSql.sql)
        assertEquals(paged.args + listOf(1000, 250), windowSql.args)

        val pathSql = MediaPagingQueryBuilder.buildPathOnlySql(paged)
        assertEquals("SELECT full_path FROM (${paged.sql})", pathSql.sql)
        assertEquals(paged.args, pathSql.args)
    }

    @Test
    fun `buildSectionCountsSql returns null unless count flag and grouping are enabled`() {
        assertNull(
            MediaPagingQueryBuilder.buildSectionCountsSql(
                baseSpec(grouping = GROUP_BY_DATE_TAKEN_DAILY)
            )
        )
        assertNull(
            MediaPagingQueryBuilder.buildSectionCountsSql(
                baseSpec(grouping = GROUP_BY_NONE or GROUP_SHOW_FILE_COUNT)
            )
        )
        assertNull(
            MediaPagingQueryBuilder.buildSectionCountsSql(
                baseSpec(grouping = GROUP_BY_FOLDER or GROUP_SHOW_FILE_COUNT, scrollHorizontally = true)
            )
        )

        val fileTypeCounts = MediaPagingQueryBuilder.buildSectionCountsSql(
            baseSpec(grouping = GROUP_BY_FILE_TYPE or GROUP_SHOW_FILE_COUNT)
        )
        assertNotNull(fileTypeCounts)
        assertTrue(fileTypeCounts!!.sql.contains("CAST(media.type AS TEXT) AS section_key, COUNT(*) AS item_count"))
        assertTrue(fileTypeCounts.sql.endsWith("GROUP BY section_key"))

        val dailyCounts = MediaPagingQueryBuilder.buildSectionCountsSql(
            baseSpec(grouping = GROUP_BY_DATE_TAKEN_DAILY or GROUP_SHOW_FILE_COUNT)
        )
        assertNotNull(dailyCounts)
        assertTrue(dailyCounts!!.sql.contains("date(media.date_taken / 1000, 'unixepoch', 'localtime') AS section_key"))
    }
}
