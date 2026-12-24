package org.fossify.gallery.helpers

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getIntValue
import org.fossify.commons.extensions.getLongValue
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.getStringValue
import org.fossify.commons.extensions.isGif
import org.fossify.commons.extensions.isRawFast
import org.fossify.commons.extensions.isSvg
import org.fossify.commons.extensions.isVideoFast
import org.fossify.commons.helpers.FAVORITES
import org.fossify.commons.helpers.SORT_BY_COUNT
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.commons.helpers.SORT_BY_DATE_TAKEN
import org.fossify.commons.helpers.SORT_BY_NAME
import org.fossify.commons.helpers.SORT_BY_PATH
import org.fossify.commons.helpers.SORT_BY_SIZE
import org.fossify.commons.helpers.isRPlus
import org.fossify.gallery.extensions.isSortingAscending
import org.fossify.gallery.R
import org.fossify.gallery.extensions.checkAppendingHidden
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.dateTakensDB
import org.fossify.gallery.extensions.directoryDB
import org.fossify.gallery.extensions.favoritesDB
import org.fossify.gallery.extensions.getNoMediaFoldersSync
import org.fossify.gallery.extensions.getPathLocation
import org.fossify.gallery.extensions.mediaDB
import org.fossify.gallery.models.AlbumCover
import org.fossify.gallery.models.Directory
import org.fossify.gallery.models.DirectoryAggregate
import org.fossify.gallery.models.Medium
import java.util.Locale
import kotlin.math.roundToInt

@Suppress("TooManyFunctions")
object MediaSyncEngine {
    const val MEDIA_TYPE_IMAGE_VAL = 1
    const val MEDIA_TYPE_VIDEO_VAL = 3
    private const val MS_PER_SECOND = 1000L
    private const val DELTA_LOOKBACK_SEC = 2L

    private val syncMutex = Mutex()
    private val _syncVersion = MutableStateFlow(0L)
    val syncVersion: StateFlow<Long> = _syncVersion.asStateFlow()

    data class SyncResult(
        val changed: Boolean,
        val upserted: Int,
        val deleted: Int,
        val skippedNoPermission: Boolean = false
    )

    private data class Snapshot(
        val version: String,
        val generation: Long,
        val nowSec: Long
    )

    private data class DeltaSyncOutcome(
        val upserted: Int,
        val deleted: Int,
        val affectedFolders: Set<String>
    )

    fun parseTypeBitmask(distinctTypes: String?): Int {
        if (distinctTypes.isNullOrBlank()) {
            return 0
        }
        var mask = 0
        for (part in distinctTypes.split(',')) {
            val typeValue = part.trim().toIntOrNull()
            if (typeValue != null) {
                mask = mask or typeValue
            }
        }
        return mask
    }

    fun computeBucketId(folderPath: String): Int {
        return folderPath.trimEnd('/').lowercase(Locale.ROOT).hashCode()
    }

    fun resolveMediaType(path: String, mediaStoreType: Int, mimeType: String?): Int {
        return when {
            mimeType.equals("image/svg+xml", ignoreCase = true) || path.isSvg() -> TYPE_SVGS
            mediaStoreType == MEDIA_TYPE_VIDEO_VAL || path.isVideoFast() -> TYPE_VIDEOS
            mimeType.equals("image/gif", ignoreCase = true) || path.isGif() -> TYPE_GIFS
            path.isRawFast() -> TYPE_RAWS
            else -> TYPE_IMAGES
        }
    }

    fun buildMediaStoreSelection(): String {
        val base = "(${MediaStore.Files.FileColumns.MEDIA_TYPE} IN ($MEDIA_TYPE_IMAGE_VAL, $MEDIA_TYPE_VIDEO_VAL) " +
            "OR ${MediaStore.Files.FileColumns.MIME_TYPE} = 'image/svg+xml') " +
            "AND ${MediaStore.MediaColumns.SIZE} > 0 " +
            "AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
        return if (isRPlus()) "$base AND ${MediaStore.MediaColumns.IS_TRASHED} = 0" else base
    }

    fun hasReadPermission(context: Context): Boolean {
        if (isRPlus() && Environment.isExternalStorageManager()) {
            return true
        }
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return perms.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    suspend fun syncIncremental(context: Context, forceFull: Boolean = false): SyncResult {
        val appContext = context.applicationContext
        if (!hasReadPermission(appContext)) {
            return SyncResult(changed = false, upserted = 0, deleted = 0, skippedNoPermission = true)
        }
        return withContext(GalleryDispatchers.ioMediaStore) {
            syncMutex.withLock {
                performSyncLocked(appContext, forceFull)
            }
        }
    }

    private fun performSyncLocked(context: Context, forceFull: Boolean): SyncResult {
        val config = context.config
        val snapshot = readSnapshot(context)
        val hasDirectories = try {
            context.directoryDB.getDirectoryCount() > 0
        } catch (_: Exception) {
            false
        }
        if (canSkipSync(forceFull, hasDirectories, snapshot, config)) {
            return SyncResult(changed = false, upserted = 0, deleted = 0)
        }

        val doFull = shouldRunFullSync(forceFull, hasDirectories, snapshot, config)
        val outcome = try {
            if (doFull) {
                runFullSync(context)
            } else {
                runDeltaSync(context, config.lastMediaStoreGeneration, config.lastMediaSyncSec)
            }
        } catch (_: Exception) {
            return SyncResult(changed = false, upserted = 0, deleted = 0)
        }

        persistSyncSnapshot(config, snapshot)
        val changed = outcome.upserted > 0 || outcome.deleted > 0 || doFull
        if (changed) {
            _syncVersion.value += 1L
        }
        return SyncResult(changed = changed, upserted = outcome.upserted, deleted = outcome.deleted)
    }

    private fun canSkipSync(
        forceFull: Boolean,
        hasDirectories: Boolean,
        snapshot: Snapshot,
        config: Config
    ): Boolean {
        if (forceFull || !hasDirectories || snapshot.version != config.lastMediaStoreVersion) {
            return false
        }
        return isRPlus() && snapshot.generation > 0L && snapshot.generation == config.lastMediaStoreGeneration
    }

    private fun shouldRunFullSync(
        forceFull: Boolean,
        hasDirectories: Boolean,
        snapshot: Snapshot,
        config: Config
    ): Boolean {
        return forceFull ||
            !hasDirectories ||
            config.lastMediaStoreVersion.isEmpty() ||
            config.lastMediaStoreVersion != snapshot.version
    }

    private fun persistSyncSnapshot(config: Config, snapshot: Snapshot) {
        config.lastMediaStoreVersion = snapshot.version
        if (snapshot.generation > 0L) {
            config.lastMediaStoreGeneration = snapshot.generation
        }
        config.lastMediaSyncSec = snapshot.nowSec
    }

    private fun readSnapshot(context: Context): Snapshot {
        val version = try {
            MediaStore.getVersion(context)
        } catch (_: Exception) {
            ""
        }
        val generation = if (isRPlus()) {
            try {
                MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL)
            } catch (_: Exception) {
                0L
            }
        } else {
            0L
        }
        return Snapshot(version, generation, System.currentTimeMillis() / MS_PER_SECOND)
    }

    private fun runFullSync(context: Context): DeltaSyncOutcome {
        val favoriteSet = loadFavoriteSet(context)
        val dateTakenOverrides = loadDateTakenOverrides(context)
        val selection = buildMediaStoreSelection()
        val fetched = queryMediaFromStore(context, selection, null, favoriteSet, dateTakenOverrides)
        val upserted = context.mediaDB.upsertMedia(fetched.media)
        val (deletedCount, deletedFolders) = reconcileDeletions(context, fetched.seenIds)
        val affected = HashSet<String>(fetched.affectedFolders.size + deletedFolders.size)
        affected.addAll(fetched.affectedFolders)
        affected.addAll(deletedFolders)
        rebuildDirectories(context, targetFolders = null)
        return DeltaSyncOutcome(upserted = upserted, deleted = deletedCount, affectedFolders = affected)
    }

    private fun runDeltaSync(
        context: Context,
        lastGeneration: Long,
        lastSyncSec: Long
    ): DeltaSyncOutcome {
        val baseSelection = buildMediaStoreSelection()
        val (deltaSelection, deltaArgs) = if (isRPlus() && lastGeneration > 0L) {
            "$baseSelection AND ${MediaStore.MediaColumns.GENERATION_MODIFIED} > ?" to
                arrayOf(lastGeneration.toString())
        } else {
            val cutoff = (lastSyncSec - DELTA_LOOKBACK_SEC).coerceAtLeast(0L)
            "$baseSelection AND ${MediaStore.MediaColumns.DATE_MODIFIED} >= ?" to
                arrayOf(cutoff.toString())
        }
        val favoriteSet = loadFavoriteSet(context)
        val dateTakenOverrides = loadDateTakenOverrides(context)
        val delta = queryMediaFromStore(context, deltaSelection, deltaArgs, favoriteSet, dateTakenOverrides)
        val upserted = context.mediaDB.upsertMedia(delta.media)
        val allLiveIds = queryAllLiveIds(context, baseSelection)
        val (deletedCount, deletedFolders) = reconcileDeletions(context, allLiveIds)
        val affected = HashSet<String>(delta.affectedFolders.size + deletedFolders.size)
        affected.addAll(delta.affectedFolders)
        affected.addAll(deletedFolders)
        if (affected.isNotEmpty()) {
            rebuildDirectories(context, targetFolders = affected)
        }
        return DeltaSyncOutcome(upserted = upserted, deleted = deletedCount, affectedFolders = affected)
    }

    private data class StoreQueryResult(
        val media: ArrayList<Medium>,
        val seenIds: HashSet<Long>,
        val affectedFolders: HashSet<String>
    )

    private fun queryMediaFromStore(
        context: Context,
        selection: String,
        selectionArgs: Array<String>?,
        favoriteSet: Set<String>,
        dateTakenOverrides: Map<String, Long>
    ): StoreQueryResult {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        )
        val media = ArrayList<Medium>()
        val seenIds = HashSet<Long>()
        val affectedFolders = HashSet<String>()
        context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
            parseStoreCursor(cursor, favoriteSet, dateTakenOverrides, media, seenIds, affectedFolders)
        }
        return StoreQueryResult(media, seenIds, affectedFolders)
    }

    private fun parseStoreCursor(
        cursor: Cursor,
        favoriteSet: Set<String>,
        dateTakenOverrides: Map<String, Long>,
        media: ArrayList<Medium>,
        seenIds: HashSet<Long>,
        affectedFolders: HashSet<String>
    ) {
        if (!cursor.moveToFirst()) {
            return
        }
        do {
            val medium = parseStoreCursorRow(cursor, favoriteSet, dateTakenOverrides, seenIds)
            if (medium != null) {
                media.add(medium)
                affectedFolders.add(medium.parentPath)
            }
        } while (cursor.moveToNext())
    }

    private fun parseStoreCursorRow(
        cursor: Cursor,
        favoriteSet: Set<String>,
        dateTakenOverrides: Map<String, Long>,
        seenIds: HashSet<Long>
    ): Medium? {
        val id = cursor.getLongValue(MediaStore.Files.FileColumns._ID)
        val path = cursor.getStringValue(MediaStore.MediaColumns.DATA)
        if (path.isNullOrEmpty()) {
            return null
        }
        seenIds.add(id)
        val size = cursor.getLongValue(MediaStore.MediaColumns.SIZE)
        if (size <= 0L) {
            return null
        }
        val name = cursor.getStringValue(MediaStore.MediaColumns.DISPLAY_NAME)
            ?.takeIf { it.isNotEmpty() } ?: path.getFilenameFromPath()
        val parentPath = path.getParentPath()
        val modifiedMs = cursor.getLongValue(MediaStore.MediaColumns.DATE_MODIFIED) * MS_PER_SECOND
        val rawTaken = cursor.getLongValue(MediaStore.MediaColumns.DATE_TAKEN)
        val pathLower = path.lowercase(Locale.ROOT)
        val dateTakenMs = dateTakenOverrides[pathLower] ?: if (rawTaken > 0L) rawTaken else modifiedMs
        val mimeType = cursor.getStringValue(MediaStore.MediaColumns.MIME_TYPE)
        val storeType = cursor.getIntValue(MediaStore.Files.FileColumns.MEDIA_TYPE)
        val type = resolveMediaType(path, storeType, mimeType)
        val durationMs = cursor.getIntValue(MediaStore.MediaColumns.DURATION)
        val durationSec = if (type == TYPE_VIDEOS) (durationMs / MS_PER_SECOND.toDouble()).roundToInt() else 0
        return Medium(
            id = null,
            name = name,
            path = path,
            parentPath = parentPath,
            modified = modifiedMs,
            taken = dateTakenMs,
            size = size,
            type = type,
            videoDuration = durationSec,
            isFavorite = favoriteSet.contains(pathLower),
            deletedTS = 0L,
            mediaStoreId = id
        )
    }

    private fun queryAllLiveIds(context: Context, selection: String): HashSet<Long> {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(MediaStore.Files.FileColumns._ID)
        val liveIds = HashSet<Long>()
        context.contentResolver.query(uri, projection, selection, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
            if (idIdx >= 0 && cursor.moveToFirst()) {
                do {
                    liveIds.add(cursor.getLong(idIdx))
                } while (cursor.moveToNext())
            }
        }
        return liveIds
    }

    private fun reconcileDeletions(context: Context, liveIds: Set<Long>): Pair<Int, Set<String>> {
        val existingRows = context.mediaDB.getAllMediaStoreIds()
        val stalePaths = ArrayList<String>()
        val affectedFolders = HashSet<String>()
        for (row in existingRows) {
            if (!liveIds.contains(row.mediaStoreId)) {
                stalePaths.add(row.path)
                affectedFolders.add(row.parentPath)
            }
        }
        if (stalePaths.isNotEmpty()) {
            context.mediaDB.deleteMediaByPathsBatched(stalePaths)
        }
        return stalePaths.size to affectedFolders
    }

    private fun rebuildDirectories(context: Context, targetFolders: Set<String>?) {
        val mediaDB = context.mediaDB
        val directoryDB = context.directoryDB
        val aggregates = if (targetFolders == null) {
            mediaDB.getDirectoryAggregates()
        } else {
            targetFolders.chunked(DB_DELETE_BATCH_SIZE).flatMap { chunk ->
                mediaDB.getDirectoryAggregatesForPaths(chunk)
            }
        }
        val thumbnails = if (targetFolders == null) {
            mediaDB.getDirectoryLatestThumbnails()
        } else {
            targetFolders.chunked(DB_DELETE_BATCH_SIZE).flatMap { chunk ->
                mediaDB.getDirectoryLatestThumbnailsForPaths(chunk)
            }
        }.associateBy { it.parentPath.lowercase(Locale.ROOT) }

        val config = context.config
        val albumCovers = config.parseAlbumCovers().associateBy { it.path.lowercase(Locale.ROOT) }
        val hiddenString = context.getString(R.string.hidden)
        val includedFolders = config.includedFolders
        val noMediaFolders = context.getNoMediaFoldersSync()
        val isAscending = config.directorySorting.isSortingAscending()

        val dirsToUpsert = aggregates.map { agg ->
            buildDirectoryFromAggregate(
                context = context,
                agg = agg,
                tmbFallback = thumbnails[agg.parentPath.lowercase(Locale.ROOT)]?.path.orEmpty(),
                albumCovers = albumCovers,
                hiddenString = hiddenString,
                includedFolders = includedFolders,
                noMediaFolders = noMediaFolders,
                isAscending = isAscending,
                dirSorting = config.directorySorting
            )
        }
        if (dirsToUpsert.isNotEmpty()) {
            directoryDB.upsertDirectories(dirsToUpsert)
        }
        val activeLower = aggregates.mapTo(HashSet(aggregates.size)) { it.parentPath.lowercase(Locale.ROOT) }
        val staleDirs = if (targetFolders != null) {
            targetFolders.filter { !activeLower.contains(it.lowercase(Locale.ROOT)) }
        } else {
            val tempFolderPath = config.tempFolderPath
            directoryDB.getAll().mapNotNull { dir ->
                val isSpecial = dir.path == FAVORITES || dir.path == RECYCLE_BIN || dir.path == tempFolderPath
                if (!isSpecial && !activeLower.contains(dir.path.lowercase(Locale.ROOT))) dir.path else null
            }
        }
        if (staleDirs.isNotEmpty()) {
            staleDirs.chunked(DB_DELETE_BATCH_SIZE).forEach { chunk ->
                directoryDB.deleteDirPaths(chunk)
            }
        }
        syncSpecialDirectories(context, albumCovers, mediaDB.getFavoritesCount(), mediaDB.getDeletedMediaCount())
    }

    private fun syncSpecialDirectories(
        context: Context,
        albumCovers: Map<String, AlbumCover>,
        favoritesCount: Long,
        deletedCount: Long
    ) {
        val dirDB = context.directoryDB
        if (favoritesCount == 0L) {
            dirDB.deleteDirPath(FAVORITES)
        } else {
            val favorites = context.mediaDB.getFavorites()
            val favTmb = albumCovers[FAVORITES.lowercase(Locale.ROOT)]?.tmb?.takeIf { it.isNotEmpty() }
                ?: favorites.firstOrNull()?.path.orEmpty()
            if (favTmb.isNotEmpty()) {
                val favDir = Directory(
                    id = null,
                    path = FAVORITES,
                    tmb = favTmb,
                    name = context.getString(org.fossify.commons.R.string.favorites),
                    mediaCnt = favoritesCount.toInt(),
                    modified = 0L,
                    taken = 0L,
                    size = 0L,
                    location = LOCATION_INTERNAL,
                    types = favorites.fold(0) { acc, m -> acc or m.type },
                    sortValue = favoritesCount.toString()
                )
                dirDB.upsertDirectories(listOf(favDir))
            }
        }
        if (deletedCount == 0L) {
            dirDB.deleteDirPath(RECYCLE_BIN)
        }
    }

    @Suppress("LongParameterList")
    private fun buildDirectoryFromAggregate(
        context: Context,
        agg: DirectoryAggregate,
        tmbFallback: String,
        albumCovers: Map<String, AlbumCover>,
        hiddenString: String,
        includedFolders: MutableSet<String>,
        noMediaFolders: ArrayList<String>,
        isAscending: Boolean,
        dirSorting: Int
    ): Directory {
        val path = agg.parentPath
        val name = context.checkAppendingHidden(path, hiddenString, includedFolders, noMediaFolders)
        val tmb = albumCovers[path.lowercase(Locale.ROOT)]?.tmb?.takeIf { it.isNotEmpty() } ?: tmbFallback
        val modified = if (isAscending) agg.minModified else agg.maxModified
        val taken = if (isAscending) agg.minTaken else agg.maxTaken
        val sortValue = when {
            dirSorting and SORT_BY_NAME != 0 -> name
            dirSorting and SORT_BY_PATH != 0 -> path
            dirSorting and SORT_BY_SIZE != 0 -> agg.totalSize.toString()
            dirSorting and SORT_BY_COUNT != 0 -> agg.mediaCount.toString()
            dirSorting and SORT_BY_DATE_MODIFIED != 0 -> modified.toString()
            dirSorting and SORT_BY_DATE_TAKEN != 0 -> taken.toString()
            else -> "0"
        }
        return Directory(
            id = null,
            path = path,
            tmb = tmb,
            name = name,
            mediaCnt = agg.mediaCount,
            modified = modified,
            taken = taken,
            size = agg.totalSize,
            location = context.getPathLocation(path),
            types = parseTypeBitmask(agg.distinctTypes),
            sortValue = sortValue
        )
    }

    private fun loadFavoriteSet(context: Context): HashSet<String> {
        return try {
            context.favoritesDB.getAllFavoritePaths().mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        } catch (_: Exception) {
            HashSet()
        }
    }

    private fun loadDateTakenOverrides(context: Context): HashMap<String, Long> {
        val map = HashMap<String, Long>()
        try {
            for (dt in context.dateTakensDB.getAllDateTakens()) {
                map[dt.fullPath.lowercase(Locale.ROOT)] = dt.taken
            }
        } catch (_: Exception) {
        }
        return map
    }
}
