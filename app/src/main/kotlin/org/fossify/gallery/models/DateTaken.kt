package org.fossify.gallery.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Date Taken in the MediaStore is unreliable and hard to work with, keep the values in an own database
// It is used at sorting files by date taken, checking EXIF file by file would be way too slow
@Entity(
    tableName = "date_takens",
    indices = [
        Index(value = ["full_path"], unique = true, name = "index_date_takens_full_path"),
        Index(value = ["parent_path"], name = "index_date_takens_parent_path")
    ]
)
data class DateTaken(
    @PrimaryKey(autoGenerate = true) var id: Int?,
    @ColumnInfo(name = "full_path", collate = ColumnInfo.NOCASE) var fullPath: String,
    @ColumnInfo(name = "filename") var filename: String,
    @ColumnInfo(name = "parent_path", collate = ColumnInfo.NOCASE) var parentPath: String,
    @ColumnInfo(name = "date_taken") var taken: Long,
    @ColumnInfo(name = "last_fixed") var lastFixed: Int,
    @ColumnInfo(name = "last_modified") var lastModified: Long
)
