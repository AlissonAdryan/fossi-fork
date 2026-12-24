package org.fossify.gallery.models

import androidx.room.ColumnInfo

/** A file sharing its size with at least one other file, according to the database. */
data class DuplicateCandidate(
    @ColumnInfo(name = "full_path") val path: String,
    @ColumnInfo(name = "parent_path") val parentPath: String,
    @ColumnInfo(name = "filename") val name: String,
    @ColumnInfo(name = "last_modified") val modified: Long,
    @ColumnInfo(name = "size") val size: Long,
    @ColumnInfo(name = "type") val type: Int,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long
)

/** The state of a file at the storage, the content cannot be changed without changing the stamp too. */
data class FileStamp(
    val size: Long,
    val modified: Long,
    val changed: Long,
    val device: Long,
    val inode: Long
)

data class DuplicateFile(
    val media: DuplicateCandidate,
    val stamp: FileStamp
) {
    val path get() = media.path
}

/** Files with exactly the same content, the first one is the best one to keep. */
data class DuplicateGroup(
    val hash: String,
    val files: List<DuplicateFile>
) {
    val fileSize get() = files.first().stamp.size

    val reclaimableSize get() = fileSize * (files.size - 1)
}
