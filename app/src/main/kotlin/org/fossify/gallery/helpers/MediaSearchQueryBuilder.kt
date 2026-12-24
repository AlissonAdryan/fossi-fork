package org.fossify.gallery.helpers

import androidx.sqlite.db.SimpleSQLiteQuery
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.util.Locale

data class ParsedSearchQuery(
    val rawQuery: String,
    val ftsTokens: List<String>,
    val rawTextTokens: List<String>,
    val smartTokens: List<String>,
    val typeFilterMask: Int,
    val favoritesOnly: Boolean,
    val minDateTakenMs: Long?,
    val maxDateTakenMs: Long?,
    val prefixBoostToken: String?,
    val isSmartOnly: Boolean
)

data class SqlQuerySpec(
    val sql: String,
    val args: List<Any>
) {
    fun toSupportQuery() = SimpleSQLiteQuery(sql, args.toTypedArray())
}

@Suppress("TooManyFunctions")
object MediaSearchQueryBuilder {
    private const val MIN_YEAR = 1970
    private const val MAX_YEAR = 2100
    private const val MIN_MONTH = 1
    private const val MAX_MONTH = 12
    private const val LIKE_ESCAPE_CLAUSE = "ESCAPE '\\'"
    private val YEAR_MONTH_REGEX = Regex("^(\\d{4})[-/](\\d{1,2})$")
    private val YEAR_REGEX = Regex("^\\d{4}$")
    private val SPLIT_REGEX = Regex("[\\s_\\-./,:;()\\[\\]\"'*!?]+")

    private val MONTH_MAP = mapOf(
        "janeiro" to Month.JANUARY.value, "january" to Month.JANUARY.value, "jan" to Month.JANUARY.value,
        "fevereiro" to Month.FEBRUARY.value, "february" to Month.FEBRUARY.value,
        "fev" to Month.FEBRUARY.value, "feb" to Month.FEBRUARY.value,
        "marco" to Month.MARCH.value, "march" to Month.MARCH.value, "mar" to Month.MARCH.value,
        "abril" to Month.APRIL.value, "april" to Month.APRIL.value,
        "abr" to Month.APRIL.value, "apr" to Month.APRIL.value,
        "maio" to Month.MAY.value, "may" to Month.MAY.value, "mai" to Month.MAY.value,
        "junho" to Month.JUNE.value, "june" to Month.JUNE.value, "jun" to Month.JUNE.value,
        "julho" to Month.JULY.value, "july" to Month.JULY.value, "jul" to Month.JULY.value,
        "agosto" to Month.AUGUST.value, "august" to Month.AUGUST.value,
        "ago" to Month.AUGUST.value, "aug" to Month.AUGUST.value,
        "setembro" to Month.SEPTEMBER.value, "september" to Month.SEPTEMBER.value,
        "set" to Month.SEPTEMBER.value, "sep" to Month.SEPTEMBER.value,
        "outubro" to Month.OCTOBER.value, "october" to Month.OCTOBER.value,
        "out" to Month.OCTOBER.value, "oct" to Month.OCTOBER.value,
        "novembro" to Month.NOVEMBER.value, "november" to Month.NOVEMBER.value, "nov" to Month.NOVEMBER.value,
        "dezembro" to Month.DECEMBER.value, "december" to Month.DECEMBER.value,
        "dez" to Month.DECEMBER.value, "dec" to Month.DECEMBER.value
    )

    private val TYPE_KEYWORD_MAP = mapOf(
        "video" to TYPE_VIDEOS,
        "videos" to TYPE_VIDEOS,
        "gif" to TYPE_GIFS,
        "gifs" to TYPE_GIFS,
        "raw" to TYPE_RAWS,
        "raws" to TYPE_RAWS,
        "dng" to TYPE_RAWS,
        "svg" to TYPE_SVGS,
        "svgs" to TYPE_SVGS,
        "foto" to (TYPE_IMAGES or TYPE_PORTRAITS),
        "fotos" to (TYPE_IMAGES or TYPE_PORTRAITS),
        "photo" to (TYPE_IMAGES or TYPE_PORTRAITS),
        "photos" to (TYPE_IMAGES or TYPE_PORTRAITS),
        "imagem" to (TYPE_IMAGES or TYPE_PORTRAITS),
        "imagens" to (TYPE_IMAGES or TYPE_PORTRAITS),
        "image" to (TYPE_IMAGES or TYPE_PORTRAITS),
        "images" to (TYPE_IMAGES or TYPE_PORTRAITS)
    )

    private val FAVORITE_KEYWORDS = setOf("favorito", "favoritos", "favorite", "favorites", "fav")

    private class ParseState {
        val ftsTokens = ArrayList<String>()
        val rawTextTokens = ArrayList<String>()
        val smartTokens = ArrayList<String>()
        var typeFilterMask = 0
        var favoritesOnly = false
        var year: Int? = null
        var month: Int? = null
    }

    fun parseQuery(
        rawQuery: String,
        nowYear: Int = LocalDate.now().year,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ParsedSearchQuery {
        val trimmed = rawQuery.trim()
        val state = ParseState()
        for (chunk in trimmed.split(Regex("\\s+"))) {
            if (chunk.isNotEmpty()) {
                processChunk(chunk, state)
            }
        }
        val dateBounds = computeDateBounds(state.year, state.month, nowYear, zoneId)
        val hasSmartFilter = state.typeFilterMask != 0 || state.favoritesOnly || dateBounds != null
        val isSmartOnly = state.ftsTokens.isEmpty() && hasSmartFilter
        val boostToken = state.rawTextTokens.firstOrNull()
            ?: state.smartTokens.firstOrNull()
            ?: sanitizeToken(trimmed).takeIf { it.isNotEmpty() }

        return ParsedSearchQuery(
            rawQuery = trimmed,
            ftsTokens = state.ftsTokens,
            rawTextTokens = state.rawTextTokens,
            smartTokens = state.smartTokens,
            typeFilterMask = state.typeFilterMask,
            favoritesOnly = state.favoritesOnly,
            minDateTakenMs = dateBounds?.first,
            maxDateTakenMs = dateBounds?.second,
            prefixBoostToken = boostToken,
            isSmartOnly = isSmartOnly
        )
    }

    private fun processChunk(chunk: String, state: ParseState) {
        val yearMonthMatch = YEAR_MONTH_REGEX.matchEntire(chunk)
        if (yearMonthMatch != null) {
            val y = yearMonthMatch.groupValues[1].toIntOrNull()
            val m = yearMonthMatch.groupValues[2].toIntOrNull()
            if (isValidYearMonth(y, m)) {
                state.year = y
                state.month = m
                state.smartTokens.add(y.toString())
                return
            }
        }

        val parts = chunk.split(SPLIT_REGEX).filter { it.isNotEmpty() }
        for (part in parts) {
            processToken(part, state)
        }
    }

    private fun isValidYearMonth(year: Int?, month: Int?): Boolean {
        return year != null && year in MIN_YEAR..MAX_YEAR && month != null && month in MIN_MONTH..MAX_MONTH
    }

    private fun processToken(part: String, state: ParseState) {
        val clean = sanitizeToken(part)
        if (clean.isEmpty()) {
            return
        }
        val typeMask = TYPE_KEYWORD_MAP[clean]
        val monthNum = MONTH_MAP[clean]
        val yearNum = if (YEAR_REGEX.matches(clean)) clean.toIntOrNull() else null
        when {
            typeMask != null -> {
                state.typeFilterMask = state.typeFilterMask or typeMask
                state.smartTokens.add(clean)
            }
            FAVORITE_KEYWORDS.contains(clean) -> {
                state.favoritesOnly = true
                state.smartTokens.add(clean)
            }
            yearNum != null && yearNum in MIN_YEAR..MAX_YEAR -> {
                state.year = yearNum
                state.smartTokens.add(clean)
            }
            monthNum != null -> {
                state.month = monthNum
                state.smartTokens.add(clean)
            }
            else -> {
                state.ftsTokens.add(clean)
                state.rawTextTokens.add(clean)
            }
        }
    }

    private fun computeDateBounds(
        year: Int?,
        month: Int?,
        nowYear: Int,
        zoneId: ZoneId
    ): Pair<Long, Long>? {
        if (year == null && month == null) {
            return null
        }
        return if (month != null) {
            val targetYear = year ?: nowYear
            val start = LocalDate.of(targetYear, month, 1)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
            val end = LocalDate.of(targetYear, month, 1).plusMonths(1)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
            start to end
        } else {
            val targetYear = year!!
            val start = LocalDate.of(targetYear, 1, 1)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
            val end = LocalDate.of(targetYear + 1, 1, 1)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
            start to end
        }
    }

    fun buildPrimarySql(
        parsed: ParsedSearchQuery,
        parentPath: String?,
        allowedTypeMask: Int,
        showHidden: Boolean,
        limit: Int? = SEARCH_RESULT_LIMIT,
        blockedParentPaths: List<String> = emptyList(),
        favoritesOnlyScope: Boolean = false,
        recycleBinOnly: Boolean = false,
        customOrderBy: String? = null,
        customOrderByArgs: List<Any> = emptyList()
    ): SqlQuerySpec {
        val args = ArrayList<Any>()
        val sql = StringBuilder()
        sql.append(
            "SELECT media.id, media.filename, media.full_path, media.parent_path, " +
                "media.last_modified, media.date_taken, media.size, media.type, " +
                "media.video_duration, media.is_favorite, media.deleted_ts, media.media_store_id " +
                "FROM media "
        )
        if (parsed.ftsTokens.isNotEmpty()) {
            sql.append("INNER JOIN media_fts ON media.id = media_fts.docid ")
        }
        sql.append(if (recycleBinOnly) "WHERE media.deleted_ts != 0 " else "WHERE media.deleted_ts = 0 ")
        appendCommonFilters(
            sql,
            args,
            parentPath,
            allowedTypeMask,
            showHidden,
            blockedParentPaths,
            favoritesOnlyScope,
            recycleBinOnly
        )

        if (parsed.isSmartOnly) {
            appendSmartOnlyPredicate(sql, args, parsed)
        } else {
            if (parsed.ftsTokens.isNotEmpty()) {
                sql.append("AND media_fts MATCH ? ")
                args.add(buildFtsMatchExpr(parsed.ftsTokens))
            }
            appendSmartFilters(sql, args, parsed, "AND")
        }

        appendOrderingAndLimit(sql, args, parsed.prefixBoostToken, limit, customOrderBy, customOrderByArgs)
        return SqlQuerySpec(sql.toString(), args)
    }

    fun buildLikeFallbackSql(
        parsed: ParsedSearchQuery,
        parentPath: String?,
        allowedTypeMask: Int,
        showHidden: Boolean,
        limit: Int? = SEARCH_RESULT_LIMIT,
        blockedParentPaths: List<String> = emptyList(),
        favoritesOnlyScope: Boolean = false,
        recycleBinOnly: Boolean = false,
        customOrderBy: String? = null,
        customOrderByArgs: List<Any> = emptyList()
    ): SqlQuerySpec? {
        if (parsed.rawTextTokens.isEmpty()) {
            return null
        }
        val args = ArrayList<Any>()
        val sql = StringBuilder()
        sql.append(
            "SELECT media.id, media.filename, media.full_path, media.parent_path, " +
                "media.last_modified, media.date_taken, media.size, media.type, " +
                "media.video_duration, media.is_favorite, media.deleted_ts, media.media_store_id " +
                "FROM media "
        )
        sql.append(if (recycleBinOnly) "WHERE media.deleted_ts != 0 " else "WHERE media.deleted_ts = 0 ")
        appendCommonFilters(
            sql,
            args,
            parentPath,
            allowedTypeMask,
            showHidden,
            blockedParentPaths,
            favoritesOnlyScope,
            recycleBinOnly
        )
        for (token in parsed.rawTextTokens) {
            sql.append("AND media.filename LIKE ? $LIKE_ESCAPE_CLAUSE ")
            args.add("%${escapeLike(token)}%")
        }
        appendSmartFilters(sql, args, parsed, "AND")
        appendOrderingAndLimit(sql, args, parsed.prefixBoostToken, limit, customOrderBy, customOrderByArgs)
        return SqlQuerySpec(sql.toString(), args)
    }

    private fun appendCommonFilters(
        sql: StringBuilder,
        args: MutableList<Any>,
        parentPath: String?,
        allowedTypeMask: Int,
        showHidden: Boolean,
        blockedParentPaths: List<String>,
        favoritesOnlyScope: Boolean,
        recycleBinOnly: Boolean
    ) {
        sql.append("AND (media.type & ?) != 0 ")
        args.add(allowedTypeMask)
        if (favoritesOnlyScope) {
            sql.append("AND media.is_favorite = 1 ")
        } else if (!parentPath.isNullOrEmpty() && !recycleBinOnly) {
            sql.append("AND media.parent_path = ? ")
            args.add(parentPath)
        }
        if (!showHidden && !recycleBinOnly) {
            sql.append("AND media.full_path NOT LIKE '%/.%' ")
        }
        if (blockedParentPaths.isNotEmpty()) {
            val capped = blockedParentPaths.take(MediaPagingQueryBuilder.MAX_SQL_BLOCKED_PATHS)
            val placeholders = capped.joinToString(",") { "?" }
            sql.append("AND media.parent_path NOT IN (").append(placeholders).append(") ")
            args.addAll(capped)
        }
    }

    private fun appendSmartOnlyPredicate(
        sql: StringBuilder,
        args: MutableList<Any>,
        parsed: ParsedSearchQuery
    ) {
        val smartClauses = ArrayList<String>()
        val smartArgs = ArrayList<Any>()
        collectSmartClauses(parsed, smartClauses, smartArgs)
        if (smartClauses.isEmpty()) {
            return
        }
        val smartJoined = smartClauses.joinToString(" AND ")
        if (parsed.smartTokens.isNotEmpty()) {
            sql.append("AND (($smartJoined) OR media.id IN (SELECT docid FROM media_fts WHERE media_fts MATCH ?)) ")
            args.addAll(smartArgs)
            args.add(buildFtsMatchExpr(parsed.smartTokens))
        } else {
            sql.append("AND ($smartJoined) ")
            args.addAll(smartArgs)
        }
    }

    private fun appendSmartFilters(
        sql: StringBuilder,
        args: MutableList<Any>,
        parsed: ParsedSearchQuery,
        conjunction: String
    ) {
        val smartClauses = ArrayList<String>()
        val smartArgs = ArrayList<Any>()
        collectSmartClauses(parsed, smartClauses, smartArgs)
        if (smartClauses.isNotEmpty()) {
            sql.append("$conjunction ${smartClauses.joinToString(" AND ")} ")
            args.addAll(smartArgs)
        }
    }

    private fun collectSmartClauses(
        parsed: ParsedSearchQuery,
        clauses: MutableList<String>,
        args: MutableList<Any>
    ) {
        if (parsed.typeFilterMask != 0) {
            clauses.add("(media.type & ?) != 0")
            args.add(parsed.typeFilterMask)
        }
        if (parsed.favoritesOnly) {
            clauses.add("media.is_favorite = 1")
        }
        val minMs = parsed.minDateTakenMs
        val maxMs = parsed.maxDateTakenMs
        if (minMs != null && maxMs != null) {
            clauses.add("media.date_taken >= ? AND media.date_taken < ?")
            args.add(minMs)
            args.add(maxMs)
        }
    }

    private fun appendOrderingAndLimit(
        sql: StringBuilder,
        args: MutableList<Any>,
        boostToken: String?,
        limit: Int?,
        customOrderBy: String?,
        customOrderByArgs: List<Any>
    ) {
        when {
            !customOrderBy.isNullOrBlank() -> {
                sql.append("ORDER BY ").append(customOrderBy)
                args.addAll(customOrderByArgs)
            }
            !boostToken.isNullOrEmpty() -> {
                sql.append("ORDER BY CASE WHEN media.filename LIKE ? $LIKE_ESCAPE_CLAUSE THEN 0 ELSE 1 END, ")
                sql.append("media.date_taken DESC")
                args.add("${escapeLike(boostToken)}%")
            }
            else -> sql.append("ORDER BY media.date_taken DESC")
        }
        if (limit != null) {
            sql.append(" LIMIT ?")
            args.add(limit.coerceAtLeast(1))
        }
    }

    fun sanitizeToken(raw: String): String {
        val normalized = FastAlphanumericComparator.normalizeForSort(raw)
        val out = StringBuilder(normalized.length)
        for (ch in normalized) {
            if (ch.isLetterOrDigit()) {
                out.append(ch.lowercaseChar())
            }
        }
        return out.toString()
    }

    private fun buildFtsMatchExpr(tokens: List<String>): String {
        return tokens.joinToString(" ") { "$it*" }
    }

    fun escapeLike(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }
}
