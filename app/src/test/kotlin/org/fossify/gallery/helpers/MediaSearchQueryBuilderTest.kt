package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MediaSearchQueryBuilderTest {
    private val utc = ZoneOffset.UTC

    @Test
    fun `parseQuery strips FTS operators and punctuation safely`() {
        val parsed = MediaSearchQueryBuilder.parseQuery("viagem* \"praia\" OR (sol!) NOT_chuv@")
        assertEquals(listOf("viagem", "praia", "or", "sol", "not", "chuv"), parsed.ftsTokens)
        assertFalse(parsed.isSmartOnly)

        val spec = MediaSearchQueryBuilder.buildPrimarySql(
            parsed = parsed,
            parentPath = null,
            allowedTypeMask = TYPE_IMAGES or TYPE_VIDEOS,
            showHidden = false,
            limit = 50
        )
        assertTrue(spec.sql.contains("INNER JOIN media_fts ON media.id = media_fts.docid"))
        assertTrue(spec.sql.contains("media_fts MATCH ?"))
        assertTrue(spec.args.contains("viagem* praia* or* sol* not* chuv*"))
    }

    @Test
    fun `parseQuery recognizes portuguese and english media type keywords`() {
        val videoParsed = MediaSearchQueryBuilder.parseQuery("vídeo")
        assertEquals(TYPE_VIDEOS, videoParsed.typeFilterMask)
        assertTrue(videoParsed.isSmartOnly)

        val gifParsed = MediaSearchQueryBuilder.parseQuery("gif")
        assertEquals(TYPE_GIFS, gifParsed.typeFilterMask)

        val rawParsed = MediaSearchQueryBuilder.parseQuery("dng")
        assertEquals(TYPE_RAWS, rawParsed.typeFilterMask)

        val svgParsed = MediaSearchQueryBuilder.parseQuery("svg")
        assertEquals(TYPE_SVGS, svgParsed.typeFilterMask)

        val photoParsed = MediaSearchQueryBuilder.parseQuery("foto favorito")
        assertEquals(TYPE_IMAGES or TYPE_PORTRAITS, photoParsed.typeFilterMask)
        assertTrue(photoParsed.favoritesOnly)
        assertTrue(photoParsed.isSmartOnly)
    }

    @Test
    fun `parseQuery handles year, year-month, and month date ranges`() {
        val yearParsed = MediaSearchQueryBuilder.parseQuery("2024", nowYear = 2026, zoneId = utc)
        assertEquals(
            LocalDate.of(2024, 1, 1).atStartOfDay(utc).toInstant().toEpochMilli(),
            yearParsed.minDateTakenMs
        )
        assertEquals(
            LocalDate.of(2025, 1, 1).atStartOfDay(utc).toInstant().toEpochMilli(),
            yearParsed.maxDateTakenMs
        )

        val ymParsed = MediaSearchQueryBuilder.parseQuery("2025-02", nowYear = 2026, zoneId = utc)
        assertEquals(
            LocalDate.of(2025, 2, 1).atStartOfDay(utc).toInstant().toEpochMilli(),
            ymParsed.minDateTakenMs
        )
        assertEquals(
            LocalDate.of(2025, 3, 1).atStartOfDay(utc).toInstant().toEpochMilli(),
            ymParsed.maxDateTakenMs
        )

        val monthParsed = MediaSearchQueryBuilder.parseQuery("março", nowYear = 2026, zoneId = utc)
        assertEquals(
            LocalDate.of(2026, 3, 1).atStartOfDay(utc).toInstant().toEpochMilli(),
            monthParsed.minDateTakenMs
        )
        assertEquals(
            LocalDate.of(2026, 4, 1).atStartOfDay(utc).toInstant().toEpochMilli(),
            monthParsed.maxDateTakenMs
        )
    }

    @Test
    fun `buildPrimarySql uses OR FTS match for smart-only queries and AND for combined queries`() {
        val smartOnly = MediaSearchQueryBuilder.parseQuery("video 2024", nowYear = 2026, zoneId = utc)
        val smartSpec = MediaSearchQueryBuilder.buildPrimarySql(
            parsed = smartOnly,
            parentPath = null,
            allowedTypeMask = TYPE_IMAGES or TYPE_VIDEOS,
            showHidden = true,
            limit = 100
        )
        assertFalse(smartSpec.sql.contains("INNER JOIN media_fts"))
        assertTrue(smartSpec.sql.contains("OR media.id IN (SELECT docid FROM media_fts WHERE media_fts MATCH ?)"))
        assertTrue(smartSpec.sql.contains("(media.type & ?) != 0"))
        assertTrue(smartSpec.sql.contains("media.date_taken >= ? AND media.date_taken < ?"))

        val combined = MediaSearchQueryBuilder.parseQuery("praia video 2024", nowYear = 2026, zoneId = utc)
        val combinedSpec = MediaSearchQueryBuilder.buildPrimarySql(
            parsed = combined,
            parentPath = "/storage/emulated/0/DCIM/Camera",
            allowedTypeMask = TYPE_IMAGES or TYPE_VIDEOS,
            showHidden = false,
            limit = 200
        )
        assertTrue(combinedSpec.sql.contains("INNER JOIN media_fts ON media.id = media_fts.docid"))
        assertTrue(combinedSpec.sql.contains("AND media.parent_path = ?"))
        assertTrue(combinedSpec.sql.contains("AND media.full_path NOT LIKE '%/.%'"))
        assertTrue(combinedSpec.sql.contains("AND media_fts MATCH ?"))
        assertTrue(combinedSpec.sql.contains("AND (media.type & ?) != 0"))
        assertTrue(combinedSpec.sql.contains("LIMIT ?"))
    }

    @Test
    fun `buildLikeFallbackSql escapes LIKE wildcards and returns null for smart-only`() {
        val smartOnly = MediaSearchQueryBuilder.parseQuery("favoritos", nowYear = 2026, zoneId = utc)
        assertNull(
            MediaSearchQueryBuilder.buildLikeFallbackSql(
                parsed = smartOnly,
                parentPath = null,
                allowedTypeMask = TYPE_IMAGES,
                showHidden = false
            )
        )

        val escaped = MediaSearchQueryBuilder.escapeLike("a_b%c\\d")
        assertEquals("a\\_b\\%c\\\\d", escaped)

        val textParsed = MediaSearchQueryBuilder.parseQuery("ferias praia")
        val fallback = MediaSearchQueryBuilder.buildLikeFallbackSql(
            parsed = textParsed,
            parentPath = null,
            allowedTypeMask = TYPE_IMAGES or TYPE_VIDEOS,
            showHidden = false,
            limit = 50
        )
        assertNotNull(fallback)
        assertTrue(fallback!!.sql.contains("media.filename LIKE ? ESCAPE '\\'"))
        assertTrue(fallback.args.contains("%ferias%"))
        assertTrue(fallback.args.contains("%praia%"))
    }

    @Test
    fun `buildPrimarySql supports unlimited paging, blocked paths, scopes, and customOrderBy`() {
        val parsed = MediaSearchQueryBuilder.parseQuery("praia", nowYear = 2026, zoneId = utc)
        val favSpec = MediaSearchQueryBuilder.buildPrimarySql(
            parsed = parsed,
            parentPath = null,
            allowedTypeMask = TYPE_IMAGES,
            showHidden = false,
            limit = null,
            blockedParentPaths = listOf("/storage/emulated/0/Private", "/storage/emulated/0/Secret"),
            favoritesOnlyScope = true,
            customOrderBy = "media.date_taken DESC, media.id DESC",
            customOrderByArgs = emptyList()
        )
        assertFalse(favSpec.sql.contains("LIMIT ?"))
        assertTrue(favSpec.sql.contains("AND media.is_favorite = 1"))
        assertTrue(favSpec.sql.contains("AND media.parent_path NOT IN (?,?)"))
        assertTrue(favSpec.sql.endsWith("ORDER BY media.date_taken DESC, media.id DESC"))
        assertTrue(favSpec.args.contains("/storage/emulated/0/Private"))
        assertTrue(favSpec.args.contains("/storage/emulated/0/Secret"))

        val binSpec = MediaSearchQueryBuilder.buildPrimarySql(
            parsed = parsed,
            parentPath = "/ignored",
            allowedTypeMask = TYPE_IMAGES or TYPE_VIDEOS,
            showHidden = false,
            limit = null,
            recycleBinOnly = true
        )
        assertTrue(binSpec.sql.contains("WHERE media.deleted_ts != 0"))
        assertFalse(binSpec.sql.contains("AND media.parent_path = ?"))
        assertFalse(binSpec.sql.contains("NOT LIKE '%/.%'"))
        assertFalse(binSpec.sql.contains("LIMIT ?"))

        val fallback = MediaSearchQueryBuilder.buildLikeFallbackSql(
            parsed = parsed,
            parentPath = null,
            allowedTypeMask = TYPE_IMAGES,
            showHidden = false,
            limit = null,
            blockedParentPaths = listOf("/storage/blocked"),
            customOrderBy = "media.filename COLLATE NOCASE ASC, media.id ASC"
        )
        assertNotNull(fallback)
        assertFalse(fallback!!.sql.contains("LIMIT ?"))
        assertTrue(fallback.sql.contains("AND media.parent_path NOT IN (?)"))
        assertTrue(fallback.sql.endsWith("ORDER BY media.filename COLLATE NOCASE ASC, media.id ASC"))
    }
}
