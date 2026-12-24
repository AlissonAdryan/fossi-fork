package org.fossify.gallery.helpers

import android.content.Context
import org.fossify.commons.extensions.getFilenameExtension
import org.fossify.commons.extensions.humanizePath
import org.fossify.commons.helpers.DAY_SECONDS
import org.fossify.gallery.R
import org.fossify.gallery.extensions.config
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailSection
import java.time.ZoneId
import java.util.Locale

class MediaSeparatorMapper(
    private val grouping: Int,
    private val dateFormatPattern: String,
    private val todayLabel: String,
    private val yesterdayLabel: String,
    private val unknownLabel: String,
    private val fileTypeLabelProvider: (Int) -> String,
    private val folderLabelProvider: (String) -> String,
    private val sectionCounts: Map<String, Int> = emptyMap(),
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault()
) {
    private val bucketer = FastDateBucketer(zoneId)
    private val todayStr = bucketer.formatDay(nowMs, dateFormatPattern)
    private val yesterdayStr = bucketer.formatDay(nowMs - DAY_SECONDS * MS_PER_SECOND, dateFormatPattern)
    private val showCount = grouping and GROUP_SHOW_FILE_COUNT != 0
    private val isModifiedDate = grouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 ||
        grouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0
    private val isDailyDate = grouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 ||
        grouping and GROUP_BY_DATE_TAKEN_DAILY != 0
    private val isMonthlyDate = grouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0 ||
        grouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0

    val isGroupingEnabled: Boolean = grouping and GROUP_BY_NONE == 0

    fun separatorBetween(before: Medium?, after: Medium?): ThumbnailSection? {
        if (!isGroupingEnabled || after == null || isSameGroup(before, after)) {
            return null
        }
        val title = formatSectionTitle(after)
        return ThumbnailSection(title)
    }

    private fun isSameGroup(before: Medium?, after: Medium): Boolean {
        if (before == null) {
            return false
        }
        return when {
            isDailyDate || isMonthlyDate -> dateBucketStart(before) == dateBucketStart(after)
            grouping and GROUP_BY_FILE_TYPE != 0 -> before.type == after.type
            grouping and GROUP_BY_FOLDER != 0 -> before.parentPath.equals(after.parentPath, ignoreCase = true)
            grouping and GROUP_BY_EXTENSION != 0 -> {
                before.name.getFilenameExtension().equals(after.name.getFilenameExtension(), ignoreCase = true)
            }
            else -> true
        }
    }

    private fun formatSectionTitle(item: Medium): String {
        val baseTitle = when {
            isDailyDate -> {
                val dayStart = bucketer.getDayStartMs(itemTimestamp(item))
                val formatted = bucketer.formatDay(dayStart, dateFormatPattern)
                when {
                    formatted == todayStr -> todayLabel
                    formatted == yesterdayStr -> yesterdayLabel
                    formatted.isEmpty() -> unknownLabel
                    else -> formatted
                }
            }
            isMonthlyDate -> {
                val monthStart = bucketer.getMonthStartMs(itemTimestamp(item))
                bucketer.formatMonth(monthStart).ifEmpty { unknownLabel }
            }
            grouping and GROUP_BY_FILE_TYPE != 0 -> fileTypeLabelProvider(item.type)
            grouping and GROUP_BY_FOLDER != 0 -> folderLabelProvider(item.parentPath).ifEmpty { unknownLabel }
            grouping and GROUP_BY_EXTENSION != 0 -> {
                item.name.getFilenameExtension().uppercase(Locale.ROOT).ifEmpty { unknownLabel }
            }
            else -> unknownLabel
        }
        if (!showCount) {
            return baseTitle
        }
        val count = sectionCounts[sectionCountKey(item)] ?: return baseTitle
        return "$baseTitle ($count)"
    }

    private fun sectionCountKey(item: Medium): String {
        return when {
            isDailyDate -> bucketer.formatDay(bucketer.getDayStartMs(itemTimestamp(item)), ISO_DATE_PATTERN)
            isMonthlyDate -> bucketer.formatDay(bucketer.getMonthStartMs(itemTimestamp(item)), ISO_MONTH_PATTERN)
            grouping and GROUP_BY_FILE_TYPE != 0 -> item.type.toString()
            grouping and GROUP_BY_FOLDER != 0 -> item.parentPath.lowercase(Locale.ROOT)
            grouping and GROUP_BY_EXTENSION != 0 -> item.name.getFilenameExtension().lowercase(Locale.ROOT)
            else -> ""
        }
    }

    private fun dateBucketStart(item: Medium): Long {
        val ts = itemTimestamp(item)
        return if (isDailyDate) bucketer.getDayStartMs(ts) else bucketer.getMonthStartMs(ts)
    }

    private fun itemTimestamp(item: Medium): Long {
        return if (isModifiedDate) item.modified else item.taken
    }

    companion object {
        private const val MS_PER_SECOND = 1000L
        const val ISO_DATE_PATTERN = "yyyy-MM-dd"
        const val ISO_MONTH_PATTERN = "yyyy-MM"

        fun fromContext(
            context: Context,
            grouping: Int,
            sectionCounts: Map<String, Int> = emptyMap()
        ): MediaSeparatorMapper {
            val res = context.resources
            return MediaSeparatorMapper(
                grouping = grouping,
                dateFormatPattern = context.config.dateFormat,
                todayLabel = res.getString(org.fossify.commons.R.string.today),
                yesterdayLabel = res.getString(org.fossify.commons.R.string.yesterday),
                unknownLabel = res.getString(org.fossify.commons.R.string.unknown),
                fileTypeLabelProvider = { type ->
                    val stringId = when (type) {
                        TYPE_IMAGES -> R.string.images
                        TYPE_VIDEOS -> R.string.videos
                        TYPE_GIFS -> R.string.gifs
                        TYPE_RAWS -> R.string.raw_images
                        TYPE_SVGS -> R.string.svgs
                        else -> R.string.portraits
                    }
                    res.getString(stringId)
                },
                folderLabelProvider = { path -> context.humanizePath(path) },
                sectionCounts = sectionCounts
            )
        }
    }
}
