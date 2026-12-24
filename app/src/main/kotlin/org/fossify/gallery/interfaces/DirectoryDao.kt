package org.fossify.gallery.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import org.fossify.gallery.helpers.DB_UPSERT_BATCH_SIZE
import org.fossify.gallery.helpers.RECYCLE_BIN
import org.fossify.gallery.models.Directory
import java.util.Locale

@Dao
@Suppress("TooManyFunctions")
interface DirectoryDao {
    @Query(
        "SELECT id, path, thumbnail, filename, media_count, last_modified, date_taken, " +
            "size, location, media_types, sort_value FROM directories"
    )
    fun getAll(): List<Directory>

    @Query("SELECT COUNT(*) FROM directories")
    fun getDirectoryCount(): Int

    @Query(
        "SELECT id, path, thumbnail, filename, media_count, last_modified, date_taken, " +
            "size, location, media_types, sort_value FROM directories WHERE path IN (:paths)"
    )
    fun getByPaths(paths: List<String>): List<Directory>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(directory: Directory)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(directories: List<Directory>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertAllIgnore(directories: List<Directory>)

    @Update
    fun updateAll(directories: List<Directory>)

    @Query("DELETE FROM directories WHERE path = :path")
    fun deleteDirPath(path: String)

    @Query("DELETE FROM directories WHERE path IN (:paths)")
    fun deleteDirPaths(paths: List<String>)

    @Query(
        "UPDATE OR REPLACE directories SET thumbnail = :thumbnail, media_count = :mediaCnt, " +
            "last_modified = :lastModified, date_taken = :dateTaken, size = :size, " +
            "media_types = :mediaTypes, sort_value = :sortValue WHERE path = :path"
    )
    fun updateDirectory(
        path: String,
        thumbnail: String,
        mediaCnt: Int,
        lastModified: Long,
        dateTaken: Long,
        size: Long,
        mediaTypes: Int,
        sortValue: String
    )

    @Query("UPDATE directories SET thumbnail = :thumbnail, filename = :name, path = :newPath WHERE path = :oldPath")
    fun updateDirectoryAfterRename(thumbnail: String, name: String, newPath: String, oldPath: String)

    @Query("DELETE FROM directories WHERE path = '$RECYCLE_BIN'")
    fun deleteRecycleBin()

    @Query("SELECT thumbnail FROM directories WHERE path = :path")
    fun getDirectoryThumbnail(path: String): String?

    @Transaction
    fun upsertDirectories(incoming: List<Directory>): Int {
        if (incoming.isEmpty()) {
            return 0
        }
        var written = 0
        for (chunk in incoming.chunked(DB_UPSERT_BATCH_SIZE)) {
            val existingByPath = getByPaths(chunk.map { it.path })
                .associateBy { it.path.lowercase(Locale.ROOT) }
            val toInsert = ArrayList<Directory>()
            val toUpdate = ArrayList<Directory>()
            for (item in chunk) {
                val existing = existingByPath[item.path.lowercase(Locale.ROOT)]
                if (existing == null) {
                    toInsert.add(item.copy(id = null))
                } else if (hasDirectoryChanged(existing, item)) {
                    toUpdate.add(item.copy(id = existing.id))
                }
            }
            if (toUpdate.isNotEmpty()) {
                updateAll(toUpdate)
                written += toUpdate.size
            }
            if (toInsert.isNotEmpty()) {
                insertAllIgnore(toInsert)
                written += toInsert.size
            }
        }
        return written
    }

    private fun hasDirectoryChanged(existing: Directory, incoming: Directory): Boolean {
        return existing.tmb != incoming.tmb ||
            existing.name != incoming.name ||
            existing.mediaCnt != incoming.mediaCnt ||
            existing.modified != incoming.modified ||
            existing.taken != incoming.taken ||
            existing.size != incoming.size ||
            existing.location != incoming.location ||
            existing.types != incoming.types ||
            existing.sortValue != incoming.sortValue
    }
}
