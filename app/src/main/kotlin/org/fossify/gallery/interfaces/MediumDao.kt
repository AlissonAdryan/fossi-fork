package org.fossify.gallery.interfaces

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import org.fossify.gallery.helpers.DB_DELETE_BATCH_SIZE
import org.fossify.gallery.helpers.DB_UPSERT_BATCH_SIZE
import org.fossify.gallery.models.DirectoryAggregate
import org.fossify.gallery.models.DirectoryThumbnailRow
import org.fossify.gallery.models.DuplicateCandidate
import org.fossify.gallery.models.MediaIdPath
import org.fossify.gallery.models.MediaSyncMeta
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.SectionCountRow
import java.util.Locale

@Dao
@Suppress("TooManyFunctions")
interface MediumDao {
    @Query(
        "SELECT id, filename, full_path, parent_path, last_modified, date_taken, size, type, " +
            "video_duration, is_favorite, deleted_ts, media_store_id FROM media " +
            "WHERE deleted_ts = 0 AND parent_path = :path"
    )
    fun getMediaFromPath(path: String): List<Medium>

    @Query(
        "SELECT id, filename, full_path, parent_path, last_modified, date_taken, size, type, " +
            "video_duration, is_favorite, deleted_ts, media_store_id FROM media " +
            "WHERE deleted_ts = 0 ORDER BY date_taken DESC"
    )
    fun getAllActiveMedia(): List<Medium>

    @Query(
        "SELECT id, filename, full_path, parent_path, last_modified, date_taken, size, type, " +
            "video_duration, is_favorite, deleted_ts, media_store_id FROM media " +
            "WHERE deleted_ts = 0 ORDER BY date_taken DESC LIMIT :limit"
    )
    fun getRecentActiveMedia(limit: Int): List<Medium>

    @Query(
        "SELECT id, filename, full_path, parent_path, last_modified, date_taken, size, type, " +
            "video_duration, is_favorite, deleted_ts, media_store_id FROM media " +
            "WHERE deleted_ts = 0 AND is_favorite = 1"
    )
    fun getFavorites(): List<Medium>

    @Query("SELECT COUNT(filename) FROM media WHERE deleted_ts = 0 AND is_favorite = 1")
    fun getFavoritesCount(): Long

    @Query(
        "SELECT id, filename, full_path, parent_path, last_modified, date_taken, size, type, " +
            "video_duration, is_favorite, deleted_ts, media_store_id FROM media WHERE deleted_ts != 0"
    )
    fun getDeletedMedia(): List<Medium>

    @Query("SELECT COUNT(filename) FROM media WHERE deleted_ts != 0")
    fun getDeletedMediaCount(): Long

    // the lower bound lets the index skip all of the items which are not in the bin
    @Query("SELECT full_path FROM media WHERE deleted_ts BETWEEN 1 AND :cutoff")
    fun getExpiredRecycleBinPaths(cutoff: Long): List<String>

    @Query("SELECT full_path FROM media WHERE full_path IN (:paths) AND deleted_ts BETWEEN 1 AND :cutoff")
    fun filterExpiredRecycleBinPaths(paths: List<String>, cutoff: Long): List<String>

    @Query(
        "SELECT id, full_path, last_modified, date_taken, size, type, " +
            "video_duration, is_favorite, media_store_id FROM media WHERE full_path IN (:paths)"
    )
    fun getMediaSyncMetaByPaths(paths: List<String>): List<MediaSyncMeta>

    @Query(
        "SELECT id, full_path, last_modified, date_taken, size, type, " +
            "video_duration, is_favorite, media_store_id FROM media " +
            "WHERE deleted_ts = 0 AND parent_path = :parentPath"
    )
    fun getMediaSyncMetaForFolder(parentPath: String): List<MediaSyncMeta>

    @Query("SELECT media_store_id, full_path, parent_path FROM media WHERE deleted_ts = 0 AND media_store_id > 0")
    fun getAllMediaStoreIds(): List<MediaIdPath>

    @Query(
        "SELECT parent_path, COUNT(*) AS media_count, SUM(size) AS total_size, " +
            "MIN(last_modified) AS min_modified, MAX(last_modified) AS max_modified, " +
            "MIN(date_taken) AS min_taken, MAX(date_taken) AS max_taken, " +
            "GROUP_CONCAT(DISTINCT type) AS distinct_types " +
            "FROM media WHERE deleted_ts = 0 GROUP BY parent_path"
    )
    fun getDirectoryAggregates(): List<DirectoryAggregate>

    @Query(
        "SELECT parent_path, COUNT(*) AS media_count, SUM(size) AS total_size, " +
            "MIN(last_modified) AS min_modified, MAX(last_modified) AS max_modified, " +
            "MIN(date_taken) AS min_taken, MAX(date_taken) AS max_taken, " +
            "GROUP_CONCAT(DISTINCT type) AS distinct_types " +
            "FROM media WHERE deleted_ts = 0 AND parent_path IN (:paths) GROUP BY parent_path"
    )
    fun getDirectoryAggregatesForPaths(paths: List<String>): List<DirectoryAggregate>

    @Query(
        "SELECT parent_path, full_path, MAX(last_modified) AS latest_modified " +
            "FROM media WHERE deleted_ts = 0 GROUP BY parent_path"
    )
    fun getDirectoryLatestThumbnails(): List<DirectoryThumbnailRow>

    @Query(
        "SELECT parent_path, full_path, MAX(last_modified) AS latest_modified " +
            "FROM media WHERE deleted_ts = 0 AND parent_path IN (:paths) GROUP BY parent_path"
    )
    fun getDirectoryLatestThumbnailsForPaths(paths: List<String>): List<DirectoryThumbnailRow>

    @RawQuery(observedEntities = [Medium::class])
    fun searchMediaRaw(query: SupportSQLiteQuery): List<Medium>

    @RawQuery(observedEntities = [Medium::class])
    fun getMediaPagingSource(query: SupportSQLiteQuery): PagingSource<Int, Medium>

    @RawQuery
    fun getMediaRaw(query: SupportSQLiteQuery): List<Medium>

    @RawQuery
    fun countMediaRaw(query: SupportSQLiteQuery): Int

    @RawQuery
    fun getSectionCountsRaw(query: SupportSQLiteQuery): List<SectionCountRow>

    @Query("SELECT DISTINCT parent_path FROM media WHERE deleted_ts = 0")
    fun getDistinctActiveParentPaths(): List<String>

    @Query("SELECT full_path FROM media WHERE deleted_ts != 0")
    fun getDeletedMediaPaths(): List<String>

    @Query(
        "SELECT full_path, parent_path, filename, last_modified, size, type, is_favorite, media_store_id FROM media " +
            "WHERE deleted_ts = 0 AND size IN (" +
            "SELECT size FROM media WHERE deleted_ts = 0 AND size > 0 GROUP BY size HAVING COUNT(*) > 1" +
            ") ORDER BY size DESC"
    )
    fun getDuplicateCandidates(): List<DuplicateCandidate>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(medium: Medium)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(media: List<Medium>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertAllIgnore(media: List<Medium>)

    @Update
    fun updateAll(media: List<Medium>)

    @Delete
    fun deleteMedia(vararg medium: Medium)

    @Query("DELETE FROM media WHERE full_path = :path")
    fun deleteMediumPath(path: String)

    @Query("DELETE FROM media WHERE full_path IN (:paths)")
    fun deleteMediaByPaths(paths: List<String>)

    @Query(
        "UPDATE OR REPLACE media SET filename = :newFilename, full_path = :newFullPath, " +
            "parent_path = :newParentPath WHERE full_path = :oldPath"
    )
    fun updateMedium(oldPath: String, newParentPath: String, newFilename: String, newFullPath: String)

    @Query("UPDATE OR REPLACE media SET full_path = :newPath, deleted_ts = :deletedTS WHERE full_path = :oldPath")
    fun updateDeleted(newPath: String, deletedTS: Long, oldPath: String)

    @Query("UPDATE media SET date_taken = :dateTaken WHERE full_path = :path")
    fun updateFavoriteDateTaken(path: String, dateTaken: Long)

    @Query("UPDATE media SET is_favorite = :isFavorite WHERE full_path = :path")
    fun updateFavorite(path: String, isFavorite: Boolean)

    @Query("UPDATE media SET is_favorite = 0")
    fun clearFavorites()

    @Query("DELETE FROM media WHERE deleted_ts != 0")
    fun clearRecycleBin()

    @Transaction
    fun upsertMedia(incoming: List<Medium>): Int {
        if (incoming.isEmpty()) {
            return 0
        }
        var written = 0
        for (chunk in incoming.chunked(DB_UPSERT_BATCH_SIZE)) {
            val existingByPath = getMediaSyncMetaByPaths(chunk.map { it.path })
                .associateBy { it.path.lowercase(Locale.ROOT) }
            val toInsert = ArrayList<Medium>()
            val toUpdate = ArrayList<Medium>()
            for (item in chunk) {
                val existing = existingByPath[item.path.lowercase(Locale.ROOT)]
                if (existing == null) {
                    toInsert.add(item.copy(id = null))
                } else if (hasMediumChanged(existing, item)) {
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

    @Transaction
    fun deleteMediaByPathsBatched(paths: List<String>) {
        if (paths.isEmpty()) {
            return
        }
        for (chunk in paths.chunked(DB_DELETE_BATCH_SIZE)) {
            deleteMediaByPaths(chunk)
        }
    }

    private fun hasMediumChanged(existing: MediaSyncMeta, incoming: Medium): Boolean {
        return existing.modified != incoming.modified ||
            existing.taken != incoming.taken ||
            existing.size != incoming.size ||
            existing.type != incoming.type ||
            existing.videoDuration != incoming.videoDuration ||
            existing.isFavorite != incoming.isFavorite ||
            existing.mediaStoreId != incoming.mediaStoreId
    }
}
