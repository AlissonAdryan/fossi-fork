package org.fossify.gallery.models

import androidx.room.ColumnInfo

data class MediaSyncMeta(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "full_path") val path: String,
    @ColumnInfo(name = "last_modified") val modified: Long,
    @ColumnInfo(name = "date_taken") val taken: Long,
    @ColumnInfo(name = "size") val size: Long,
    @ColumnInfo(name = "type") val type: Int,
    @ColumnInfo(name = "video_duration") val videoDuration: Int,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long
)

data class MediaIdPath(
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long,
    @ColumnInfo(name = "full_path") val path: String,
    @ColumnInfo(name = "parent_path") val parentPath: String
)

data class DirectoryAggregate(
    @ColumnInfo(name = "parent_path") val parentPath: String,
    @ColumnInfo(name = "media_count") val mediaCount: Int,
    @ColumnInfo(name = "total_size") val totalSize: Long,
    @ColumnInfo(name = "min_modified") val minModified: Long,
    @ColumnInfo(name = "max_modified") val maxModified: Long,
    @ColumnInfo(name = "min_taken") val minTaken: Long,
    @ColumnInfo(name = "max_taken") val maxTaken: Long,
    @ColumnInfo(name = "distinct_types") val distinctTypes: String?
)

data class DirectoryThumbnailRow(
    @ColumnInfo(name = "parent_path") val parentPath: String,
    @ColumnInfo(name = "full_path") val path: String,
    @ColumnInfo(name = "latest_modified") val latestModified: Long
)

data class SectionCountRow(
    @ColumnInfo(name = "section_key") val sectionKey: String,
    @ColumnInfo(name = "item_count") val itemCount: Int
)
