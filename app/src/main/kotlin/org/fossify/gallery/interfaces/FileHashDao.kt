package org.fossify.gallery.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import org.fossify.gallery.models.FileHash

@Dao
interface FileHashDao {
    @Query("SELECT * FROM file_hashes WHERE full_path IN (:paths)")
    fun getByPaths(paths: List<String>): List<FileHash>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(hashes: List<FileHash>)

    @Query("DELETE FROM file_hashes WHERE full_path NOT IN (SELECT full_path FROM media WHERE deleted_ts = 0)")
    fun deleteOrphans()
}
