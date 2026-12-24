package org.fossify.gallery.helpers

import org.fossify.commons.helpers.FAVORITES
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.commons.helpers.SORT_BY_NAME
import org.fossify.commons.helpers.SORT_BY_PATH
import org.fossify.commons.helpers.SORT_BY_RANDOM
import org.fossify.commons.helpers.SORT_BY_SIZE
import org.fossify.commons.helpers.SORT_DESCENDING

data class MediaQuerySpec(
    val path: String,
    val showAll: Boolean,
    val allowedTypeMask: Int,
    val showHidden: Boolean,
    val sorting: Int,
    val grouping: Int,
    val scrollHorizontally: Boolean,
    val blockedParentPaths: List<String> = emptyList(),
    val randomSeed: Long = 0L
)

@Suppress("TooManyFunctions")
object MediaPagingQueryBuilder {
    const val MAX_SQL_BLOCKED_PATHS = 400
    private const val RANDOM_LCG_MULT = 1103515245L
    private const val RANDOM_MASK = 2147483647L
    private const val MS_PER_SECOND = 1000L
    private const val MEDIA_COLUMNS =
        "media.id, media.filename, media.full_path, media.parent_path, " +
            "media.last_modified, media.date_taken, media.size, media.type, " +
            "media.video_duration, media.is_favorite, media.deleted_ts, media.media_store_id"

    fun buildPagedSql(spec: MediaQuerySpec): SqlQuerySpec {
        val args = ArrayList<Any>()
        val sql = StringBuilder("SELECT ").append(MEDIA_COLUMNS).append(" FROM media WHERE ")
        appendWhereClause(sql, args, spec)
        val effectiveGrouping = resolveEffectiveGrouping(spec.grouping, spec.scrollHorizontally)
        val orderBy = buildOrderByClause(spec.sorting, effectiveGrouping, spec.randomSeed, args)
        sql.append(" ORDER BY ").append(orderBy)
        return SqlQuerySpec(sql.toString(), args)
    }

    fun buildCountSql(pagedSpec: SqlQuerySpec): SqlQuerySpec {
        return SqlQuerySpec("SELECT COUNT(*) FROM (${pagedSpec.sql})", pagedSpec.args)
    }

    fun buildWindowedSql(pagedSpec: SqlQuerySpec, limit: Int, offset: Int): SqlQuerySpec {
        val sql = "SELECT * FROM (${pagedSpec.sql}) LIMIT ? OFFSET ?"
        return SqlQuerySpec(sql, pagedSpec.args + listOf(limit.coerceAtLeast(1), offset.coerceAtLeast(0)))
    }

    fun buildPathOnlySql(pagedSpec: SqlQuerySpec): SqlQuerySpec {
        return SqlQuerySpec("SELECT full_path FROM (${pagedSpec.sql})", pagedSpec.args)
    }

    fun buildSectionCountsSql(spec: MediaQuerySpec): SqlQuerySpec? {
        val effectiveGrouping = resolveEffectiveGrouping(spec.grouping, spec.scrollHorizontally)
        if (effectiveGrouping and GROUP_SHOW_FILE_COUNT == 0 || effectiveGrouping and GROUP_BY_NONE != 0) {
            return null
        }
        val groupExpr = buildSectionGroupExpr(effectiveGrouping) ?: return null
        val args = ArrayList<Any>()
        val sql = StringBuilder("SELECT ")
            .append(groupExpr)
            .append(" AS section_key, COUNT(*) AS item_count FROM media WHERE ")
        appendWhereClause(sql, args, spec)
        sql.append(" GROUP BY section_key")
        return SqlQuerySpec(sql.toString(), args)
    }

    fun buildOrderByClause(
        sorting: Int,
        effectiveGrouping: Int,
        randomSeed: Long,
        args: MutableList<Any>
    ): String {
        val groupDir = if (effectiveGrouping and GROUP_DESCENDING != 0) "DESC" else "ASC"
        val sortDir = if (sorting and SORT_DESCENDING != 0) "DESC" else "ASC"
        if (effectiveGrouping and GROUP_BY_NONE != 0) {
            return buildItemOrderExpr(sorting, sortDir, randomSeed, args)
        }
        val alignedExpr = resolveIndexAlignedOrder(sorting, effectiveGrouping, groupDir, sortDir)
        if (alignedExpr != null) {
            return alignedExpr
        }
        val prefix = buildGroupOrderPrefix(effectiveGrouping, groupDir)
        val itemOrder = buildItemOrderExpr(sorting, sortDir, randomSeed, args)
        return if (prefix != null) "$prefix, $itemOrder" else itemOrder
    }

    fun resolveEffectiveGrouping(grouping: Int, scrollHorizontally: Boolean): Int {
        return if (scrollHorizontally) GROUP_BY_NONE else grouping
    }

    private fun appendWhereClause(sql: StringBuilder, args: MutableList<Any>, spec: MediaQuerySpec) {
        val isRecycleBin = spec.path == RECYCLE_BIN
        sql.append(if (isRecycleBin) "media.deleted_ts != 0" else "media.deleted_ts = 0")
        if (spec.path == FAVORITES) {
            sql.append(" AND media.is_favorite = 1")
        } else if (!spec.showAll && !isRecycleBin && spec.path.isNotEmpty()) {
            sql.append(" AND media.parent_path = ?")
            args.add(spec.path)
        }
        sql.append(" AND (media.type & ?) != 0")
        args.add(spec.allowedTypeMask)
        if (!spec.showHidden && !isRecycleBin) {
            sql.append(" AND media.full_path NOT LIKE '%/.%'")
        }
        if (spec.blockedParentPaths.isNotEmpty()) {
            val capped = spec.blockedParentPaths.take(MAX_SQL_BLOCKED_PATHS)
            val placeholders = capped.joinToString(",") { "?" }
            sql.append(" AND media.parent_path NOT IN (").append(placeholders).append(")")
            args.addAll(capped)
        }
    }

    private fun buildItemOrderExpr(
        sorting: Int,
        sortDir: String,
        randomSeed: Long,
        args: MutableList<Any>
    ): String {
        return when {
            sorting and SORT_BY_RANDOM != 0 -> {
                args.add(randomSeed and RANDOM_MASK)
                "((media.id * $RANDOM_LCG_MULT + ?) & $RANDOM_MASK) ASC"
            }
            sorting and SORT_BY_NAME != 0 -> "media.filename COLLATE NOCASE $sortDir, media.id $sortDir"
            sorting and SORT_BY_PATH != 0 -> "media.full_path COLLATE NOCASE $sortDir, media.id $sortDir"
            sorting and SORT_BY_SIZE != 0 -> "media.size $sortDir, media.id $sortDir"
            sorting and SORT_BY_DATE_MODIFIED != 0 -> "media.last_modified $sortDir, media.id $sortDir"
            else -> "media.date_taken $sortDir, media.id $sortDir"
        }
    }

    private fun resolveIndexAlignedOrder(
        sorting: Int,
        grouping: Int,
        groupDir: String,
        sortDir: String
    ): String? {
        if (groupDir != sortDir) {
            return null
        }
        val isDateTakenGroup = grouping and GROUP_BY_DATE_TAKEN_DAILY != 0 ||
            grouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0
        if (isDateTakenGroup && isDateTakenSort(sorting)) {
            return "media.date_taken $sortDir, media.id $sortDir"
        }
        val isModifiedGroup = grouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 ||
            grouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0
        if (isModifiedGroup && sorting and SORT_BY_DATE_MODIFIED != 0) {
            return "media.last_modified $sortDir, media.id $sortDir"
        }
        return null
    }

    private fun buildGroupOrderPrefix(grouping: Int, groupDir: String): String? {
        return when {
            grouping and GROUP_BY_DATE_TAKEN_DAILY != 0 ->
                "date(media.date_taken / $MS_PER_SECOND, 'unixepoch', 'localtime') $groupDir"
            grouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0 ->
                "strftime('%Y-%m', media.date_taken / $MS_PER_SECOND, 'unixepoch', 'localtime') $groupDir"
            grouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 ->
                "date(media.last_modified / $MS_PER_SECOND, 'unixepoch', 'localtime') $groupDir"
            grouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0 ->
                "strftime('%Y-%m', media.last_modified / $MS_PER_SECOND, 'unixepoch', 'localtime') $groupDir"
            grouping and GROUP_BY_FILE_TYPE != 0 -> "media.type $groupDir"
            grouping and GROUP_BY_FOLDER != 0 -> "media.parent_path COLLATE NOCASE $groupDir"
            else -> null
        }
    }

    private fun buildSectionGroupExpr(grouping: Int): String? {
        return when {
            grouping and GROUP_BY_DATE_TAKEN_DAILY != 0 ->
                "date(media.date_taken / $MS_PER_SECOND, 'unixepoch', 'localtime')"
            grouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0 ->
                "strftime('%Y-%m', media.date_taken / $MS_PER_SECOND, 'unixepoch', 'localtime')"
            grouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 ->
                "date(media.last_modified / $MS_PER_SECOND, 'unixepoch', 'localtime')"
            grouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0 ->
                "strftime('%Y-%m', media.last_modified / $MS_PER_SECOND, 'unixepoch', 'localtime')"
            grouping and GROUP_BY_FILE_TYPE != 0 -> "CAST(media.type AS TEXT)"
            grouping and GROUP_BY_FOLDER != 0 -> "LOWER(media.parent_path)"
            else -> null
        }
    }

    private fun isDateTakenSort(sorting: Int): Boolean {
        val nonTakenFlags = SORT_BY_NAME or SORT_BY_PATH or SORT_BY_SIZE or
            SORT_BY_DATE_MODIFIED or SORT_BY_RANDOM
        return (sorting and nonTakenFlags) == 0
    }
}
