package org.fossify.gallery.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Remembers the content of a file, so that looking for duplicates again does not have to read it once more. */
@Entity(tableName = "file_hashes")
data class FileHash(
    @PrimaryKey
    @ColumnInfo(name = "full_path", collate = ColumnInfo.NOCASE) val path: String,
    @ColumnInfo(name = "size") val size: Long,
    @ColumnInfo(name = "last_modified") val modified: Long,
    @ColumnInfo(name = "last_changed") val changed: Long,
    @ColumnInfo(name = "quick_hash") val quickHash: String,
    // only known if another file had the same quick hash
    @ColumnInfo(name = "full_hash") val fullHash: String?
)
