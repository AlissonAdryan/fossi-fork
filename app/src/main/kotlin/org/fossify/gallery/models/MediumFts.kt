package org.fossify.gallery.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

@Fts4(
    contentEntity = Medium::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61
)
@Entity(tableName = "media_fts")
data class MediumFts(
    @ColumnInfo(name = "filename") val filename: String,
    @ColumnInfo(name = "parent_path") val parentPath: String
)
