package org.fossify.gallery.extensions

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.net.Uri
import android.os.Process
import android.provider.MediaStore.Files
import android.provider.MediaStore.Images
import android.widget.ImageView
import androidx.annotation.WorkerThread
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.signature.ObjectKey
import kotlinx.coroutines.launch
import org.fossify.commons.extensions.doesThisOrParentHaveNoMedia
import org.fossify.commons.extensions.getDocumentFile
import org.fossify.commons.extensions.getDoesFilePathExist
import org.fossify.commons.extensions.getDuration
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getLongValue
import org.fossify.commons.extensions.getMimeTypeFromUri
import org.fossify.commons.extensions.getOTGPublicPath
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.getStringValue
import org.fossify.commons.extensions.humanizePath
import org.fossify.commons.extensions.internalStoragePath
import org.fossify.commons.extensions.isGif
import org.fossify.commons.extensions.isImageFast
import org.fossify.commons.extensions.isMediaFile
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.commons.extensions.isPathOnSD
import org.fossify.commons.extensions.isPortrait
import org.fossify.commons.extensions.isRawFast
import org.fossify.commons.extensions.isSvg
import org.fossify.commons.extensions.isVideoFast
import org.fossify.commons.extensions.isWebP
import org.fossify.commons.extensions.otgPath
import org.fossify.commons.extensions.recycleBinPath
import org.fossify.commons.extensions.sdCardPath
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.FAVORITES
import org.fossify.commons.helpers.NOMEDIA
import org.fossify.commons.helpers.SORT_BY_COUNT
import org.fossify.commons.helpers.SORT_BY_CUSTOM
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.commons.helpers.SORT_BY_DATE_TAKEN
import org.fossify.commons.helpers.SORT_BY_NAME
import org.fossify.commons.helpers.SORT_BY_PATH
import org.fossify.commons.helpers.SORT_BY_RANDOM
import org.fossify.commons.helpers.SORT_BY_SIZE
import org.fossify.commons.helpers.SORT_DESCENDING
import org.fossify.commons.helpers.SORT_USE_NUMERIC_VALUE
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.sumByLong
import org.fossify.commons.views.MySquareImageView
import org.fossify.gallery.R
import org.fossify.gallery.asynctasks.GetMediaAsynctask
import org.fossify.gallery.databases.GalleryDatabase
import org.fossify.gallery.glide.MediaThumbnailModel
import org.fossify.gallery.glide.ThumbnailRequestFactory
import org.fossify.gallery.helpers.Config
import org.fossify.gallery.helpers.DB_DELETE_BATCH_SIZE
import org.fossify.gallery.helpers.FastAlphanumericComparator
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.GROUP_BY_DATE_TAKEN_DAILY
import org.fossify.gallery.helpers.GROUP_BY_DATE_TAKEN_MONTHLY
import org.fossify.gallery.helpers.GROUP_BY_LAST_MODIFIED_DAILY
import org.fossify.gallery.helpers.GROUP_BY_LAST_MODIFIED_MONTHLY
import org.fossify.gallery.helpers.IsoTypeReader
import org.fossify.gallery.helpers.LOCATION_INTERNAL
import org.fossify.gallery.helpers.LOCATION_OTG
import org.fossify.gallery.helpers.LOCATION_SD
import org.fossify.gallery.helpers.MediaFetcher
import org.fossify.gallery.helpers.MyWidgetProvider
import org.fossify.gallery.helpers.RECYCLE_BIN
import org.fossify.gallery.helpers.ROUNDED_CORNERS_NONE
import org.fossify.gallery.helpers.SHOW_ALL
import org.fossify.gallery.helpers.SignatureNonceStore
import org.fossify.gallery.helpers.THUMBNAIL_FADE_DURATION_MS
import org.fossify.gallery.helpers.TYPE_GIFS
import org.fossify.gallery.helpers.TYPE_IMAGES
import org.fossify.gallery.helpers.TYPE_PORTRAITS
import org.fossify.gallery.helpers.TYPE_RAWS
import org.fossify.gallery.helpers.TYPE_SVGS
import org.fossify.gallery.helpers.TYPE_VIDEOS
import org.fossify.gallery.interfaces.DateTakensDao
import org.fossify.gallery.interfaces.DirectoryDao
import org.fossify.gallery.interfaces.FavoritesDao
import org.fossify.gallery.interfaces.FileHashDao
import org.fossify.gallery.interfaces.MediumDao
import org.fossify.gallery.interfaces.WidgetsDao
import org.fossify.gallery.models.AlbumCover
import org.fossify.gallery.models.Directory
import org.fossify.gallery.models.Favorite
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

val Context.audioManager get() = getSystemService(Context.AUDIO_SERVICE) as AudioManager

fun Context.getHumanizedFilename(path: String): String {
    val humanized = humanizePath(path)
    return humanized.substring(humanized.lastIndexOf("/") + 1)
}

val Context.config: Config get() = Config.newInstance(applicationContext)

val Context.widgetsDB: WidgetsDao
    get() = GalleryDatabase.getInstance(applicationContext).WidgetsDao()

val Context.mediaDB: MediumDao get() = GalleryDatabase.getInstance(applicationContext).MediumDao()

val Context.directoryDB: DirectoryDao
    get() = GalleryDatabase.getInstance(applicationContext).DirectoryDao()

val Context.favoritesDB: FavoritesDao
    get() = GalleryDatabase.getInstance(applicationContext).FavoritesDao()

val Context.fileHashesDB: FileHashDao
    get() = GalleryDatabase.getInstance(applicationContext).FileHashDao()

val Context.dateTakensDB: DateTakensDao
    get() = GalleryDatabase.getInstance(applicationContext).DateTakensDao()

val Context.recycleBin: File get() = filesDir

fun Context.movePinnedDirectoriesToFront(dirs: ArrayList<Directory>): ArrayList<Directory> {
    val foundFolders = ArrayList<Directory>()
    val pinnedFolders = config.pinnedFolders

    dirs.forEach {
        if (pinnedFolders.contains(it.path)) {
            foundFolders.add(it)
        }
    }

    dirs.removeAll(foundFolders)
    dirs.addAll(0, foundFolders)
    if (config.tempFolderPath.isNotEmpty()) {
        val newFolder = dirs.firstOrNull { it.path == config.tempFolderPath }
        if (newFolder != null) {
            dirs.remove(newFolder)
            dirs.add(0, newFolder)
        }
    }

    if (config.showRecycleBinAtFolders && config.showRecycleBinLast) {
        val binIndex = dirs.indexOfFirst { it.isRecycleBin() }
        if (binIndex != -1) {
            val bin = dirs.removeAt(binIndex)
            dirs.add(bin)
        }
    }
    return dirs
}

@Suppress("UNCHECKED_CAST")
fun Context.getSortedDirectories(source: ArrayList<Directory>): ArrayList<Directory> {
    val sorting = config.directorySorting
    val dirs = source.clone() as ArrayList<Directory>

    if (sorting and SORT_BY_RANDOM != 0) {
        dirs.shuffle()
        return movePinnedDirectoriesToFront(dirs)
    } else if (sorting and SORT_BY_CUSTOM != 0) {
        val newDirsOrdered = ArrayList<Directory>()
        config.customFoldersOrder.split("|||").forEach { path ->
            val index = dirs.indexOfFirst { it.path == path }
            if (index != -1) {
                val dir = dirs.removeAt(index)
                newDirsOrdered.add(dir)
            }
        }

        dirs.mapTo(newDirsOrdered, { it })
        return newDirsOrdered
    }

    val isDescending = sorting and SORT_DESCENDING != 0
    val useNumeric = sorting and SORT_USE_NUMERIC_VALUE != 0
    when {
        sorting and SORT_BY_NAME != 0 -> {
            FastAlphanumericComparator.sortByKey(dirs, useNumeric, isDescending) { dir ->
                if (dir.sortValue.isEmpty()) {
                    dir.sortValue = dir.name.lowercase(Locale.getDefault())
                }
                dir.sortValue
            }
        }

        sorting and SORT_BY_PATH != 0 -> {
            FastAlphanumericComparator.sortByKey(dirs, useNumeric, isDescending) { dir ->
                if (dir.sortValue.isEmpty()) {
                    dir.sortValue = dir.path.lowercase(Locale.getDefault())
                }
                dir.sortValue
            }
        }

        else -> {
            val sortValues = LongArray(dirs.size) { idx ->
                dirs[idx].sortValue.toLongOrNull() ?: 0L
            }
            val indices = arrayOfNulls<Int>(dirs.size)
            for (i in dirs.indices) {
                indices[i] = i
            }
            @Suppress("UNCHECKED_CAST")
            val typedIndices = indices as Array<Int>
            java.util.Arrays.sort(typedIndices) { idxA, idxB ->
                val cmp = sortValues[idxA].compareTo(sortValues[idxB])
                if (isDescending) -cmp else cmp
            }
            val snapshot = ArrayList<Directory>(dirs)
            for (pos in dirs.indices) {
                dirs[pos] = snapshot[typedIndices[pos]]
            }
        }
    }

    return movePinnedDirectoriesToFront(dirs)
}

fun Context.getDirsToShow(
    dirs: ArrayList<Directory>,
    allDirs: ArrayList<Directory>,
    currentPathPrefix: String
): ArrayList<Directory> {
    return if (config.groupDirectSubfolders) {
        dirs.forEach {
            it.subfoldersCount = 0
            it.subfoldersMediaCount = it.mediaCnt
        }

        val filledDirs = fillWithSharedDirectParents(dirs)
        val parentDirs = getDirectParentSubfolders(filledDirs, currentPathPrefix)
        updateSubfolderCounts(filledDirs, parentDirs)

        // show the current folder as an available option too, not just subfolders
        if (currentPathPrefix.isNotEmpty()) {
            val currentFolder = allDirs.firstOrNull {
                parentDirs.firstOrNull {
                    it.path.equals(currentPathPrefix, true)
                } == null && it.path.equals(currentPathPrefix, true)
            }

            currentFolder?.apply {
                subfoldersCount = 1
                parentDirs.add(this)
            }
        }

        getSortedDirectories(parentDirs)
    } else {
        dirs.forEach { it.subfoldersMediaCount = it.mediaCnt }
        dirs
    }
}

private fun String.fastParentPath(): String = substringBeforeLast('/', "")

private fun Context.addParentWithoutMediaFiles(into: ArrayList<Directory>, path: String): Boolean {
    val isSortingAscending = config.sorting.isSortingAscending()
    val subDirs = into.filter { it.path.fastParentPath().equals(path, true) } as ArrayList<Directory>
    val newDirId = max(1000L, into.maxOf { it.id ?: 0L })
    if (subDirs.isNotEmpty()) {
        val lastModified = if (isSortingAscending) {
            subDirs.minByOrNull { it.modified }?.modified
        } else {
            subDirs.maxByOrNull { it.modified }?.modified
        } ?: 0

        val dateTaken = if (isSortingAscending) {
            subDirs.minByOrNull { it.taken }?.taken
        } else {
            subDirs.maxByOrNull { it.taken }?.taken
        } ?: 0

        var mediaTypes = 0
        subDirs.forEach {
            mediaTypes = mediaTypes or it.types
        }

        val directory = Directory(
            id = newDirId + 1,
            path = path,
            tmb = subDirs.first().tmb,
            name = getFolderNameFromPath(path),
            mediaCnt = subDirs.sumOf { it.mediaCnt },
            modified = lastModified,
            taken = dateTaken,
            size = subDirs.sumByLong { it.size },
            location = getPathLocation(path),
            types = mediaTypes,
            sortValue = ""
        )

        directory.containsMediaFilesDirectly = false
        into.add(directory)
        return true
    }
    return false
}

fun Context.fillWithSharedDirectParents(dirs: ArrayList<Directory>): ArrayList<Directory> {
    val allDirs = ArrayList<Directory>(dirs)
    val existingLower = dirs.mapTo(HashSet(dirs.size)) { it.path.lowercase(Locale.ROOT) }
    val childCounts = HashMap<String, Int>()
    for (dir in dirs) {
        val parent = dir.path.fastParentPath()
        if (parent.isNotEmpty()) {
            childCounts[parent] = (childCounts[parent] ?: 0) + 1
        }
    }

    childCounts
        .filter { (parent, count) -> count > 1 && !existingLower.contains(parent.lowercase(Locale.ROOT)) }
        .keys
        .sortedByDescending { it.length }
        .forEach { parent ->
            addParentWithoutMediaFiles(allDirs, parent)
        }
    return allDirs
}

fun Context.getDirectParentSubfolders(
    dirs: ArrayList<Directory>,
    currentPathPrefix: String
): ArrayList<Directory> {
    val folders = dirs.mapTo(HashSet(dirs.size)) { it.path }
    val foldersLower = dirs.mapTo(HashSet(dirs.size)) { it.path.lowercase(Locale.ROOT) }
    val parentCounts = HashMap<String, Int>()
    for (path in folders) {
        val parentLower = path.fastParentPath().lowercase(Locale.ROOT)
        if (parentLower.isNotEmpty()) {
            parentCounts[parentLower] = (parentCounts[parentLower] ?: 0) + 1
        }
    }
    val currentPaths = LinkedHashSet<String>()
    val foldersWithoutMediaFiles = HashSet<String>()

    for (path in folders) {
        if (path == RECYCLE_BIN || path == FAVORITES) {
            continue
        }
        val parent = path.fastParentPath()
        if (currentPathPrefix.isNotEmpty()) {
            if (!path.startsWith(currentPathPrefix, true) || !parent.equals(currentPathPrefix, true)) {
                continue
            }
        }

        val parentLower = parent.lowercase(Locale.ROOT)
        val hasDirectParentOrSibling = parentLower.isNotEmpty() &&
            (foldersLower.contains(parentLower) || (parentCounts[parentLower] ?: 0) > 1)
        if ((currentPathPrefix.isNotEmpty() && path.equals(currentPathPrefix, true)) ||
            parent.equals(currentPathPrefix, true)
        ) {
            currentPaths.add(path)
        } else if (hasDirectParentOrSibling) {
            if (parent.isNotEmpty() && !foldersLower.contains(parentLower)) {
                currentPaths.add(parent)
                if (addParentWithoutMediaFiles(dirs, parent)) {
                    foldersWithoutMediaFiles.add(parent)
                    foldersLower.add(parentLower)
                }
            }
        } else {
            currentPaths.add(path)
        }
    }

    val currentPathsLower = currentPaths.mapTo(HashSet(currentPaths.size)) { it.lowercase(Locale.ROOT) }
    val areDirectSubfoldersAvailable = currentPaths.any { candidate ->
        !foldersWithoutMediaFiles.contains(candidate) &&
            currentPathsLower.contains(candidate.fastParentPath().lowercase(Locale.ROOT)) &&
            !candidate.fastParentPath().equals(candidate, true)
    }

    if (currentPathPrefix.isEmpty() && folders.contains(RECYCLE_BIN)) {
        currentPaths.add(RECYCLE_BIN)
    }

    if (currentPathPrefix.isEmpty() && folders.contains(FAVORITES)) {
        currentPaths.add(FAVORITES)
    }

    if (folders.size == currentPaths.size) {
        return dirs.filter { currentPaths.contains(it.path) } as ArrayList<Directory>
    }

    val dirsToShow = dirs.filter { currentPaths.contains(it.path) } as ArrayList<Directory>
    return if (areDirectSubfoldersAvailable) {
        getDirectParentSubfolders(dirsToShow, currentPathPrefix)
    } else {
        dirsToShow
    }
}

fun Context.updateSubfolderCounts(
    children: ArrayList<Directory>,
    parentDirs: ArrayList<Directory>
) {
    val parentByPath = parentDirs.associateBy { it.path }
    val childPathsLower = children.mapTo(HashSet(children.size)) { it.path.lowercase(Locale.ROOT) }
    for (child in children) {
        var longestSharedPath = ""
        for (parentDir in parentDirs) {
            if (parentDir.path == child.path) {
                longestSharedPath = child.path
                continue
            }

            if (
                child.path.startsWith(parentDir.path, true) &&
                parentDir.path.length > longestSharedPath.length
            ) {
                longestSharedPath = parentDir.path
            }
        }

        val childParent = child.path.fastParentPath()
        val childParentLower = childParent.lowercase(Locale.ROOT)
        parentByPath[longestSharedPath]?.apply {
            if (
                path.equals(child.path, true) ||
                path.equals(childParent, true) ||
                childPathsLower.contains(childParentLower)
            ) {
                if (child.containsMediaFilesDirectly) {
                    subfoldersCount++
                }

                if (path != child.path) {
                    subfoldersMediaCount += child.mediaCnt
                }
            }
        }
    }
}

fun Context.getNoMediaFolders(callback: (folders: ArrayList<String>) -> Unit) {
    ensureBackgroundThread {
        callback(getNoMediaFoldersSync())
    }
}

fun Context.getNoMediaFoldersSync(): ArrayList<String> {
    val folders = ArrayList<String>()

    val uri = Files.getContentUri("external")
    val projection = arrayOf(Files.FileColumns.DATA)
    val selection = "${Files.FileColumns.MEDIA_TYPE} = ? AND ${Files.FileColumns.TITLE} LIKE ?"
    val selectionArgs = arrayOf(Files.FileColumns.MEDIA_TYPE_NONE.toString(), "%$NOMEDIA%")
    val OTGPath = config.OTGPath

    var cursor: Cursor? = null
    try {
        cursor = contentResolver.query(uri, projection, selection, selectionArgs, null)
        if (cursor?.moveToFirst() == true) {
            do {
                val path = cursor.getStringValue(Files.FileColumns.DATA) ?: continue
                val noMediaFile = File(path)
                if (
                    getDoesFilePathExist(noMediaFile.absolutePath, OTGPath)
                    && noMediaFile.name == NOMEDIA
                ) {
                    noMediaFile.parent?.let { folders.add(it) }
                }
            } while (cursor.moveToNext())
        }
    } catch (_: Exception) {
    } finally {
        cursor?.close()
    }

    return folders
}

fun Context.rescanFolderMedia(path: String) {
    ensureBackgroundThread {
        rescanFolderMediaSync(path)
    }
}

fun Context.rescanFolderMediaSync(path: String) {
    getCachedMedia(path) { cached ->
        GetMediaAsynctask(
            context = applicationContext,
            mPath = path,
            isPickImage = false,
            isPickVideo = false,
            showAll = false
        ) { newMedia ->
            GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
                val media = newMedia.filterIsInstance<Medium>()
                val newPaths = media.mapTo(HashSet(media.size)) { it.path.lowercase(Locale.ROOT) }
                val stalePaths = ArrayList<String>()
                for (thumbnailItem in cached) {
                    val mediumPath = (thumbnailItem as? Medium)?.path ?: continue
                    if (!newPaths.contains(mediumPath.lowercase(Locale.ROOT))) {
                        stalePaths.add(mediumPath.replaceFirst(recycleBinPath, RECYCLE_BIN))
                    }
                }
                try {
                    mediaDB.upsertMedia(media)
                    mediaDB.deleteMediaByPathsBatched(stalePaths)
                } catch (_: Exception) {
                }
            }
        }.execute()
    }
}

fun Context.storeDirectoryItems(items: ArrayList<Directory>) {
    val snapshot = ArrayList(items)
    GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
        try {
            directoryDB.upsertDirectories(snapshot)
        } catch (_: Exception) {
        }
    }
}

fun Context.checkAppendingHidden(
    path: String,
    hidden: String,
    includedFolders: MutableSet<String>,
    noMediaFolders: ArrayList<String>
): String {
    val dirName = getFolderNameFromPath(path)
    val folderNoMediaStatuses = HashMap<String, Boolean>()
    noMediaFolders.forEach { folder ->
        folderNoMediaStatuses["$folder/$NOMEDIA"] = true
    }

    return if (
        path.doesThisOrParentHaveNoMedia(folderNoMediaStatuses, null)
        && !path.isThisOrParentIncluded(includedFolders)
    ) {
        "$dirName $hidden"
    } else {
        dirName
    }
}

fun Context.getFolderNameFromPath(path: String): String {
    return when (path) {
        internalStoragePath -> getString(org.fossify.commons.R.string.internal)
        sdCardPath -> getString(org.fossify.commons.R.string.sd_card)
        otgPath -> getString(org.fossify.commons.R.string.usb)
        FAVORITES -> getString(org.fossify.commons.R.string.favorites)
        RECYCLE_BIN -> getString(org.fossify.commons.R.string.recycle_bin)
        else -> path.getFilenameFromPath()
    }
}

@Suppress("LongParameterList")
fun Context.loadImage(
    type: Int,
    path: String,
    target: MySquareImageView,
    horizontalScroll: Boolean,
    animateGifs: Boolean,
    cropThumbnails: Boolean,
    roundCorners: Int,
    signature: ObjectKey,
    skipMemoryCacheAtPaths: Set<String>? = null,
    requestManager: RequestManager? = null,
    mediaStoreId: Long = 0L,
    thumbnailSizePx: Int = 0,
    placeholder: Drawable? = null,
    onError: (() -> Unit)? = null
) {
    target.isHorizontalScrolling = horizontalScroll
    loadImageBase(
        path = path,
        target = target,
        cropThumbnails = cropThumbnails,
        roundCorners = roundCorners,
        signature = signature,
        skipMemoryCacheAtPaths = skipMemoryCacheAtPaths,
        animate = animateGifs && type != TYPE_SVGS,
        requestManager = requestManager,
        type = type,
        mediaStoreId = mediaStoreId,
        thumbnailSizePx = thumbnailSizePx,
        placeholder = placeholder,
        onError = onError
    )
}

fun Context.addTempFolderIfNeeded(dirs: ArrayList<Directory>): ArrayList<Directory> {
    val tempFolderPath = config.tempFolderPath
    return if (tempFolderPath.isNotEmpty()) {
        val directories = ArrayList<Directory>()
        val newFolder = Directory(
            id = null,
            path = tempFolderPath,
            tmb = "",
            name = tempFolderPath.getFilenameFromPath(),
            mediaCnt = 0,
            modified = 0,
            taken = 0,
            size = 0L,
            location = getPathLocation(tempFolderPath),
            types = 0,
            sortValue = ""
        )
        directories.add(newFolder)
        directories.addAll(dirs)
        directories
    } else {
        dirs
    }
}

fun Context.getPathLocation(path: String): Int {
    return when {
        isPathOnSD(path) -> LOCATION_SD
        isPathOnOTG(path) -> LOCATION_OTG
        else -> LOCATION_INTERNAL
    }
}

@SuppressLint("CheckResult")
@Suppress("LongParameterList")
fun Context.loadImageBase(
    path: String,
    target: MySquareImageView,
    cropThumbnails: Boolean,
    roundCorners: Int,
    signature: ObjectKey,
    skipMemoryCacheAtPaths: Set<String>? = null,
    animate: Boolean = false,
    crossFadeDuration: Int = THUMBNAIL_FADE_DURATION_MS,
    requestManager: RequestManager? = null,
    type: Int = TYPE_IMAGES,
    mediaStoreId: Long = 0L,
    thumbnailSizePx: Int = 0,
    placeholder: Drawable? = null,
    onError: (() -> Unit)? = null
) {
    val rm = requestManager ?: Glide.with(target)
    val shouldSkipMemory = skipMemoryCacheAtPaths?.contains(path) == true
    val needsAlpha = type == TYPE_SVGS || ThumbnailRequestFactory.needsAlphaFormat(path)
    val options = ThumbnailRequestFactory.buildOptions(
        cropThumbnails = cropThumbnails,
        needsAlpha = needsAlpha,
        bucketSizePx = thumbnailSizePx,
        placeholder = placeholder
    )
        .signature(signature)
        .skipMemoryCache(shouldSkipMemory)

    val useAnimatedDrawable = animate && roundCorners == ROUNDED_CORNERS_NONE &&
        (type == TYPE_GIFS || path.isGif() || path.isWebP())

    if (useAnimatedDrawable) {
        loadAnimatedThumbnail(rm, path, options, crossFadeDuration, target, onError)
        return
    }

    val useMediaStoreTmb = !shouldSkipMemory &&
        SignatureNonceStore.getRevision(path) == 0 &&
        ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(mediaStoreId, type, path)
    loadStaticThumbnail(rm, path, type, mediaStoreId, useMediaStoreTmb, options, target, onError)
}

@SuppressLint("CheckResult")
private fun loadAnimatedThumbnail(
    rm: RequestManager,
    path: String,
    options: RequestOptions,
    crossFadeDuration: Int,
    target: MySquareImageView,
    onError: (() -> Unit)?
) {
    val builder = rm.load(path)
        .apply(options)
        .decode(Drawable::class.java)
        .transition(getOptionalCrossFadeTransition(crossFadeDuration))
    if (onError != null) {
        builder.listener(ErrorOnlyListener(onError))
    }
    builder.into(target)
}

@SuppressLint("CheckResult")
@Suppress("LongParameterList")
private fun loadStaticThumbnail(
    rm: RequestManager,
    path: String,
    type: Int,
    mediaStoreId: Long,
    useMediaStoreTmb: Boolean,
    options: RequestOptions,
    target: MySquareImageView,
    onError: (() -> Unit)?
) {
    val model: Any = if (useMediaStoreTmb) MediaThumbnailModel(mediaStoreId, path, type) else path
    var builder = rm.asBitmap().load(model).apply(options)
    if (useMediaStoreTmb) {
        var fallback = rm.asBitmap().load(path).apply(options)
        if (onError != null) {
            fallback = fallback.listener(ErrorOnlyListener(onError))
        }
        builder = builder.error(fallback)
    } else if (onError != null) {
        builder = builder.listener(ErrorOnlyListener(onError))
    }
    builder.into(target)
}

private class ErrorOnlyListener<T : Any>(private val onError: () -> Unit) : RequestListener<T> {
    override fun onLoadFailed(
        e: GlideException?,
        model: Any?,
        target: Target<T>,
        isFirstResource: Boolean
    ): Boolean {
        onError()
        return true
    }

    override fun onResourceReady(
        resource: T,
        model: Any,
        target: Target<T>,
        dataSource: DataSource,
        isFirstResource: Boolean
    ): Boolean = false
}

fun Context.getCachedDirectories(
    getVideosOnly: Boolean = false,
    getImagesOnly: Boolean = false,
    forceShowHidden: Boolean = false,
    forceShowExcluded: Boolean = false,
    callback: (ArrayList<Directory>) -> Unit,
) {
    ensureBackgroundThread {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_MORE_FAVORABLE)
        } catch (ignored: Exception) {
        }

        val directories = try {
            directoryDB.getAll() as ArrayList<Directory>
        } catch (e: Exception) {
            ArrayList()
        }

        if (!config.showRecycleBinAtFolders) {
            directories.removeAll { it.isRecycleBin() }
        }

        val shouldShowHidden = config.shouldShowHidden || forceShowHidden
        val excludedPaths = if (config.temporarilyShowExcluded || forceShowExcluded) {
            HashSet()
        } else {
            config.excludedFolders
        }

        val includedPaths = config.includedFolders

        val folderNoMediaStatuses = HashMap<String, Boolean>()
        val noMediaFolders = getNoMediaFoldersSync()
        noMediaFolders.forEach { folder ->
            folderNoMediaStatuses["$folder/$NOMEDIA"] = true
        }

        var filteredDirectories = directories.filter {
            it.path.shouldFolderBeVisible(
                excludedPaths = excludedPaths,
                includedPaths = includedPaths,
                showHidden = shouldShowHidden,
                folderNoMediaStatuses = folderNoMediaStatuses
            ) { path, hasNoMedia ->
                folderNoMediaStatuses[path] = hasNoMedia
            }
        } as ArrayList<Directory>

        val filterMedia = config.filterMedia
        filteredDirectories = (when {
            getVideosOnly -> filteredDirectories.filter { it.types and TYPE_VIDEOS != 0 }
            getImagesOnly -> filteredDirectories.filter { it.types and TYPE_IMAGES != 0 }
            else -> filteredDirectories.filter {
                (filterMedia and TYPE_IMAGES != 0 && it.types and TYPE_IMAGES != 0)
                        || (filterMedia and TYPE_VIDEOS != 0 && it.types and TYPE_VIDEOS != 0)
                        || (filterMedia and TYPE_GIFS != 0 && it.types and TYPE_GIFS != 0)
                        || (filterMedia and TYPE_RAWS != 0 && it.types and TYPE_RAWS != 0)
                        || (filterMedia and TYPE_SVGS != 0 && it.types and TYPE_SVGS != 0)
                        || (filterMedia and TYPE_PORTRAITS != 0 && it.types and TYPE_PORTRAITS != 0)
            }
        }) as ArrayList<Directory>

        if (shouldShowHidden) {
            val hiddenString = resources.getString(R.string.hidden)
            filteredDirectories.forEach {
                val noMediaPath = "${it.path}/$NOMEDIA"
                val hasNoMedia = if (folderNoMediaStatuses.keys.contains(noMediaPath)) {
                    folderNoMediaStatuses[noMediaPath]!!
                } else {
                    it.path.doesThisOrParentHaveNoMedia(folderNoMediaStatuses) { path, hasNoMedia ->
                        val newPath = "$path/$NOMEDIA"
                        folderNoMediaStatuses[newPath] = hasNoMedia
                    }
                }

                it.name = if (hasNoMedia && !it.path.isThisOrParentIncluded(includedPaths)) {
                    "${it.name.removeSuffix(hiddenString).trim()} $hiddenString"
                } else {
                    it.name.removeSuffix(hiddenString).trim()
                }
            }
        }

        val clone = filteredDirectories.clone() as ArrayList<Directory>
        callback(clone.distinctBy { it.path.getDistinctPath() } as ArrayList<Directory>)
        removeInvalidDBDirectories(filteredDirectories)
    }
}

fun Context.getCachedMedia(
    path: String,
    getVideosOnly: Boolean = false,
    getImagesOnly: Boolean = false,
    callback: (ArrayList<ThumbnailItem>) -> Unit
) {
    ensureBackgroundThread {
        val mediaFetcher = MediaFetcher(this)
        val shouldShowHidden = config.shouldShowHidden
        var media = ArrayList<Medium>()

        if (path.isEmpty()) {
            try {
                val allMedia = mediaDB.getAllActiveMedia()
                val excludedPaths = if (config.temporarilyShowExcluded) HashSet() else config.excludedFolders
                val includedPaths = config.includedFolders
                val folderNoMediaStatuses = HashMap<String, Boolean>()
                getNoMediaFoldersSync().forEach { folder ->
                    folderNoMediaStatuses["$folder/$NOMEDIA"] = true
                }
                val visibleFolderCache = HashMap<String, Boolean>()
                media = ArrayList(allMedia.size)
                for (medium in allMedia) {
                    val parent = medium.parentPath
                    val isVisible = visibleFolderCache.getOrPut(parent) {
                        !config.isFolderProtected(parent) && parent.shouldFolderBeVisible(
                            excludedPaths = excludedPaths,
                            includedPaths = includedPaths,
                            showHidden = shouldShowHidden,
                            folderNoMediaStatuses = folderNoMediaStatuses
                        ) { noMediaKey, hasNoMedia ->
                            folderNoMediaStatuses[noMediaKey] = hasNoMedia
                        }
                    }
                    if (isVisible) {
                        media.add(medium)
                    }
                }
            } catch (ignored: Exception) {
            }
        } else {
            val foldersToScan = arrayListOf(path)
            if (path == FAVORITES) {
                media.addAll(mediaDB.getFavorites())
            }

            if (path == RECYCLE_BIN) {
                media.addAll(getUpdatedDeletedMedia())
            }

            if (config.filterMedia and TYPE_PORTRAITS != 0) {
                val foldersToAdd = ArrayList<String>()
                for (folder in foldersToScan) {
                    val allFiles = File(folder).listFiles() ?: continue
                    allFiles.filter { it.name.startsWith("img_", true) && it.isDirectory }.forEach {
                        foldersToAdd.add(it.absolutePath)
                    }
                }
                foldersToScan.addAll(foldersToAdd)
            }

            foldersToScan.forEach {
                try {
                    media.addAll(mediaDB.getMediaFromPath(it))
                } catch (ignored: Exception) {
                }
            }
        }

        if (!shouldShowHidden) {
            media = media.filter { !it.path.contains("/.") } as ArrayList<Medium>
        }

        val filterMedia = config.filterMedia
        media = (when {
            getVideosOnly -> media.filter { it.type == TYPE_VIDEOS }
            getImagesOnly -> media.filter { it.type == TYPE_IMAGES }
            else -> media.filter {
                (filterMedia and TYPE_IMAGES != 0 && it.type == TYPE_IMAGES)
                        || (filterMedia and TYPE_VIDEOS != 0 && it.type == TYPE_VIDEOS)
                        || (filterMedia and TYPE_GIFS != 0 && it.type == TYPE_GIFS)
                        || (filterMedia and TYPE_RAWS != 0 && it.type == TYPE_RAWS)
                        || (filterMedia and TYPE_SVGS != 0 && it.type == TYPE_SVGS)
                        || (filterMedia and TYPE_PORTRAITS != 0 && it.type == TYPE_PORTRAITS)
            }
        }) as ArrayList<Medium>

        val pathToUse = path.ifEmpty { SHOW_ALL }
        mediaFetcher.sortMedia(media, config.getFolderSorting(pathToUse))
        val grouped = mediaFetcher.groupMedia(media, pathToUse)
        callback(grouped.clone() as ArrayList<ThumbnailItem>)

        if (path.isNotEmpty() && media.size <= DB_DELETE_BATCH_SIZE) {
            val OTGPath = config.OTGPath
            try {
                val mediaSnapshot = ArrayList(media)
                GalleryDispatchers.appScope.launch(GalleryDispatchers.ioMediaStore) {
                    val pathsToDelete = ArrayList<String>()
                    val favPathsToDelete = ArrayList<String>()
                    for (medium in mediaSnapshot) {
                        if (!getDoesFilePathExist(medium.path, OTGPath)) {
                            if (medium.path.startsWith(recycleBinPath)) {
                                deleteDBPath(medium.path)
                            } else {
                                pathsToDelete.add(medium.path)
                                if (medium.isFavorite) {
                                    favPathsToDelete.add(medium.path)
                                }
                            }
                        }
                    }

                    if (pathsToDelete.isNotEmpty()) {
                        try {
                            mediaDB.deleteMediaByPathsBatched(pathsToDelete)
                            favPathsToDelete.forEach { favPath ->
                                favoritesDB.deleteFavoritePath(favPath)
                            }
                        } catch (ignored: Exception) {
                        }
                    }
                }
            } catch (ignored: Exception) {
            }
        }
    }
}

fun Context.resolveBlockedParentPaths(includeProtected: Boolean = true): List<String> {
    val distinctParents = try {
        mediaDB.getDistinctActiveParentPaths()
    } catch (_: Exception) {
        return emptyList()
    }
    val excludedPaths = if (config.temporarilyShowExcluded) HashSet() else config.excludedFolders
    val includedPaths = config.includedFolders
    val showHidden = config.shouldShowHidden
    val folderNoMediaStatuses = HashMap<String, Boolean>()
    getNoMediaFoldersSync().forEach { folder ->
        folderNoMediaStatuses["$folder/$NOMEDIA"] = true
    }
    val blocked = ArrayList<String>()
    for (parent in distinctParents) {
        val isProtected = includeProtected && config.isFolderProtected(parent)
        val isVisible = !isProtected && parent.shouldFolderBeVisible(
            excludedPaths = excludedPaths,
            includedPaths = includedPaths,
            showHidden = showHidden,
            folderNoMediaStatuses = folderNoMediaStatuses
        ) { noMediaKey, hasNoMedia ->
            folderNoMediaStatuses[noMediaKey] = hasNoMedia
        }
        if (!isVisible) {
            blocked.add(parent)
        }
    }
    return blocked
}

fun Context.removeInvalidDBDirectories(dirs: ArrayList<Directory>? = null) {
    val dirsToCheck = dirs ?: directoryDB.getAll()
    val OTGPath = config.OTGPath
    dirsToCheck.filter {
        !it.areFavorites()
                && !it.isRecycleBin()
                && !getDoesFilePathExist(it.path, OTGPath)
                && it.path != config.tempFolderPath
    }.forEach {
        try {
            directoryDB.deleteDirPath(it.path)
        } catch (ignored: Exception) {
        }
    }
}

fun Context.updateDBMediaPath(oldPath: String, newPath: String) {
    val newFilename = newPath.getFilenameFromPath()
    val newParentPath = newPath.getParentPath()
    try {
        mediaDB.updateMedium(
            oldPath = oldPath,
            newParentPath = newParentPath,
            newFilename = newFilename,
            newFullPath = newPath
        )
        favoritesDB.updateFavorite(newFilename, newPath, newParentPath, oldPath)
    } catch (ignored: Exception) {
    }
}

fun Context.updateDBDirectory(directory: Directory) {
    try {
        directoryDB.updateDirectory(
            path = directory.path,
            thumbnail = directory.tmb,
            mediaCnt = directory.mediaCnt,
            lastModified = directory.modified,
            dateTaken = directory.taken,
            size = directory.size,
            mediaTypes = directory.types,
            sortValue = directory.sortValue
        )
    } catch (ignored: Exception) {
    }
}

fun Context.getOTGFolderChildren(path: String) = getDocumentFile(path)?.listFiles()

fun Context.getOTGFolderChildrenNames(path: String): MutableList<String?>? {
    return getOTGFolderChildren(path)?.map { it.name }?.toMutableList()
}

fun Context.getFavoritePaths(): ArrayList<String> {
    return try {
        favoritesDB.getValidFavoritePaths() as ArrayList<String>
    } catch (e: Exception) {
        ArrayList()
    }
}

/** Lists the files directly in [folder] that are not filtered out by the settings. */
@WorkerThread
fun Context.getShownMediaFiles(folder: String): List<File> {
    val filter = config.filterMedia
    val showHidden = config.shouldShowHidden
    return File(folder).listFiles().orEmpty().filter {
        it.absolutePath.isMediaFile() &&
            (showHidden || !it.name.startsWith('.')) &&
            it.isTypeShown(filter) &&
            !it.isDirectory
    }
}

private fun File.isTypeShown(filter: Int): Boolean {
    return (filter and TYPE_IMAGES != 0 && isImageFast()) ||
        (filter and TYPE_VIDEOS != 0 && isVideoFast()) ||
        (filter and TYPE_GIFS != 0 && isGif()) ||
        (filter and TYPE_RAWS != 0 && isRawFast()) ||
        (filter and TYPE_SVGS != 0 && isSvg())
}

fun Context.getFavoriteFromPath(path: String): Favorite {
    return Favorite(null, path, path.getFilenameFromPath(), path.getParentPath())
}

fun Context.updateFavorite(path: String, isFavorite: Boolean) {
    try {
        if (isFavorite) {
            favoritesDB.insert(getFavoriteFromPath(path))
        } else {
            favoritesDB.deleteFavoritePath(path)
        }
    } catch (e: Exception) {
        toast(org.fossify.commons.R.string.unknown_error_occurred)
    }
}

// remove the "recycle_bin" from the file path prefix, replace it with real bin path /data/user...
fun Context.getUpdatedDeletedMedia(): ArrayList<Medium> {
    val media = try {
        mediaDB.getDeletedMedia() as ArrayList<Medium>
    } catch (ignored: Exception) {
        ArrayList()
    }

    media.forEach {
        it.path = File(recycleBinPath, it.path.removePrefix(RECYCLE_BIN)).toString()
    }
    return media
}

fun Context.deleteDBPath(path: String) {
    deleteMediumWithPath(path.replaceFirst(recycleBinPath, RECYCLE_BIN))
}

fun Context.deleteMediumWithPath(path: String) {
    try {
        mediaDB.deleteMediumPath(path)
    } catch (ignored: Exception) {
    }
}

fun Context.updateWidgets() {
    val widgetIDs = AppWidgetManager.getInstance(applicationContext)
        ?.getAppWidgetIds(ComponentName(applicationContext, MyWidgetProvider::class.java))
        ?: return

    if (widgetIDs.isNotEmpty()) {
        Intent(applicationContext, MyWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, widgetIDs)
            sendBroadcast(this)
        }
    }
}

// based on https://github.com/sannies/mp4parser/blob/master/examples/src/main/java/com/google/code/mp4parser/example/PrintStructure.java
fun Context.parseFileChannel(
    path: String,
    fc: FileChannel,
    level: Int,
    start: Long,
    end: Long,
    callback: () -> Unit
) {
    val fileChannelContainers = arrayListOf("moov", "trak", "mdia", "minf", "udta", "stbl")
    try {
        var iteration = 0
        var currEnd = end
        fc.position(start)
        if (currEnd <= 0) {
            currEnd = start + fc.size()
        }

        while (currEnd - fc.position() > 8) {
            // just a check to avoid deadloop at some videos
            if (iteration++ > 50) {
                return
            }

            val begin = fc.position()
            val byteBuffer = ByteBuffer.allocate(8)
            fc.read(byteBuffer)
            byteBuffer.rewind()
            val size = IsoTypeReader.readUInt32(byteBuffer)
            val type = IsoTypeReader.read4cc(byteBuffer)
            val newEnd = begin + size

            if (type == "uuid") {
                val fis = FileInputStream(File(path))
                fis.skip(begin)

                val sb = StringBuilder()
                val buffer = ByteArray(1024)
                while (sb.length < size) {
                    val n = fis.read(buffer)
                    if (n != -1) {
                        sb.append(String(buffer, 0, n))
                    } else {
                        break
                    }
                }

                val xmlString = sb.toString().lowercase(Locale.getDefault())
                if (
                    xmlString.contains("gspherical:projectiontype>equirectangular")
                    || xmlString.contains("gspherical:projectiontype=\"equirectangular\"")
                ) {
                    callback.invoke()
                }
                return
            }

            if (fileChannelContainers.contains(type)) {
                parseFileChannel(path, fc, level + 1, begin + 8, newEnd, callback)
            }

            fc.position(newEnd)
        }
    } catch (ignored: Exception) {
    }
}

fun Context.addPathToDBSync(path: String) {
    if (!getDoesFilePathExist(path)) {
        return
    }

    val type = when {
        path.isVideoFast() -> TYPE_VIDEOS
        path.isGif() -> TYPE_GIFS
        path.isRawFast() -> TYPE_RAWS
        path.isSvg() -> TYPE_SVGS
        path.isPortrait() -> TYPE_PORTRAITS
        else -> TYPE_IMAGES
    }

    try {
        val now = System.currentTimeMillis()
        val isFavorite = favoritesDB.isFavorite(path)
        val videoDuration = if (type == TYPE_VIDEOS) getDuration(path) ?: 0 else 0
        val medium = Medium(
            id = null,
            name = path.getFilenameFromPath(),
            path = path,
            parentPath = path.getParentPath(),
            modified = now,
            taken = now,
            size = File(path).length(),
            type = type,
            videoDuration = videoDuration,
            isFavorite = isFavorite,
            deletedTS = 0L,
            mediaStoreId = 0L
        )

        mediaDB.upsertMedia(listOf(medium))
    } catch (ignored: Exception) {
    }
}

fun Context.addPathToDB(path: String) {
    GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
        addPathToDBSync(path)
    }
}

fun Context.createDirectoryFromMedia(
    path: String,
    curMedia: ArrayList<Medium>,
    albumCovers: ArrayList<AlbumCover>,
    hiddenString: String,
    includedFolders: MutableSet<String>,
    getProperFileSize: Boolean,
    noMediaFolders: ArrayList<String>,
): Directory {
    val OTGPath = config.OTGPath
    var thumbnail: String? = null

    for (cover in albumCovers) {
        if (cover.path == path && getDoesFilePathExist(cover.tmb, OTGPath)) {
            thumbnail = cover.tmb
            break
        }
    }

    if (thumbnail == null) {
        thumbnail = curMedia.firstOrNull { getDoesFilePathExist(it.path, OTGPath) }?.path ?: ""
    }

    if (OTGPath.isNotEmpty() && thumbnail.startsWith(OTGPath)) {
        thumbnail = thumbnail.getOTGPublicPath(applicationContext)
    }

    val isSortingAscending = config.directorySorting.isSortingAscending()
    val defaultMedium = Medium(0, "", "", "", 0L, 0L, 0L, 0, 0, false, 0L, 0L)
    val firstItem = curMedia.firstOrNull() ?: defaultMedium
    val lastItem = curMedia.lastOrNull() ?: defaultMedium
    val dirName = checkAppendingHidden(path, hiddenString, includedFolders, noMediaFolders)
    val lastModified = if (isSortingAscending) {
        min(firstItem.modified, lastItem.modified)
    } else {
        max(firstItem.modified, lastItem.modified)
    }

    val dateTaken = if (isSortingAscending) {
        min(firstItem.taken, lastItem.taken)
    } else {
        max(firstItem.taken, lastItem.taken)
    }

    val size = if (getProperFileSize) curMedia.sumByLong { it.size } else 0L
    val mediaTypes = curMedia.getDirMediaTypes()
    val count = curMedia.size
    val sortValue = getDirectorySortingValue(curMedia, path, dirName, size, count)
    return Directory(
        id = null,
        path = path,
        tmb = thumbnail,
        name = dirName,
        mediaCnt = curMedia.size,
        modified = lastModified,
        taken = dateTaken,
        size = size,
        location = getPathLocation(path),
        types = mediaTypes,
        sortValue = sortValue
    )
}

fun Context.getDirectorySortingValue(
    media: ArrayList<Medium>,
    path: String,
    name: String,
    size: Long,
    count: Int
): String {
    val sorting = config.directorySorting
    val isAscending = sorting.isSortingAscending()
    return when {
        sorting and SORT_BY_NAME != 0 -> name
        sorting and SORT_BY_PATH != 0 -> path
        sorting and SORT_BY_SIZE != 0 -> size.toString()
        sorting and SORT_BY_COUNT != 0 -> count.toString()
        sorting and SORT_BY_DATE_MODIFIED != 0 -> {
            if (media.isEmpty()) {
                ""
            } else {
                val value = if (isAscending) media.minOf { it.modified } else media.maxOf { it.modified }
                value.toString()
            }
        }
        sorting and SORT_BY_DATE_TAKEN != 0 -> {
            if (media.isEmpty()) {
                ""
            } else {
                val value = if (isAscending) media.minOf { it.taken } else media.maxOf { it.taken }
                value.toString()
            }
        }
        else -> if (media.isEmpty()) "" else "0"
    }
}

fun Context.updateDirectoryPath(path: String) {
    val mediaFetcher = MediaFetcher(applicationContext)
    val getImagesOnly = false
    val getVideosOnly = false
    val hiddenString = getString(R.string.hidden)
    val albumCovers = config.parseAlbumCovers()
    val includedFolders = config.includedFolders
    val noMediaFolders = getNoMediaFoldersSync()

    val sorting = config.getFolderSorting(path)
    val grouping = config.getFolderGrouping(path)
    val getProperDateTaken = config.directorySorting and SORT_BY_DATE_TAKEN != 0
            || sorting and SORT_BY_DATE_TAKEN != 0
            || grouping and GROUP_BY_DATE_TAKEN_DAILY != 0
            || grouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0

    val getProperLastModified = config.directorySorting and SORT_BY_DATE_MODIFIED != 0
            || sorting and SORT_BY_DATE_MODIFIED != 0
            || grouping and GROUP_BY_LAST_MODIFIED_DAILY != 0
            || grouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0

    val getProperFileSize = config.directorySorting and SORT_BY_SIZE != 0

    val lastModifieds = if (getProperLastModified) {
        mediaFetcher.getFolderLastModifieds(path)
    } else {
        HashMap()
    }

    val dateTakens = mediaFetcher.getFolderDateTakens(path)
    val favoritePaths = getFavoritePaths()
    val curMedia = mediaFetcher.getFilesFrom(
        curPath = path,
        isPickImage = getImagesOnly,
        isPickVideo = getVideosOnly,
        getProperDateTaken = getProperDateTaken,
        getProperLastModified = getProperLastModified,
        getProperFileSize = getProperFileSize,
        favoritePaths = favoritePaths,
        getVideoDurations = false,
        lastModifieds = lastModifieds,
        dateTakens = dateTakens,
        android11Files = null
    )
    val directory = createDirectoryFromMedia(
        path = path,
        curMedia = curMedia,
        albumCovers = albumCovers,
        hiddenString = hiddenString,
        includedFolders = includedFolders,
        getProperFileSize = getProperFileSize,
        noMediaFolders = noMediaFolders
    )
    updateDBDirectory(directory)
}

fun Context.getFileDateTaken(path: String): Long {
    val projection = arrayOf(
        Images.Media.DATE_TAKEN
    )

    val uri = Files.getContentUri("external")
    val selection = "${Images.Media.DATA} = ?"
    val selectionArgs = arrayOf(path)

    try {
        val cursor = contentResolver.query(uri, projection, selection, selectionArgs, null)
        cursor?.use {
            if (cursor.moveToFirst()) {
                return cursor.getLongValue(Images.Media.DATE_TAKEN)
            }
        }
    } catch (ignored: Exception) {
    }

    return 0L
}

fun Context.getCompressionFormatFromUri(uri: Uri): CompressFormat {
    val type = getMimeTypeFromUri(uri)
    return when {
        type.equals("image/png", true) -> CompressFormat.PNG
        type.equals("image/webp", true) -> CompressFormat.WEBP
        else -> CompressFormat.JPEG
    }
}

fun Context.resolveUriScheme(
    uri: Uri,
    onPath: (String) -> Unit,
    onContentUri: (Uri) -> Unit,
    onUnknown: () -> Unit = { toast(R.string.unknown_file_location) }
) {
    when (uri.scheme) {
        "file" -> onPath(uri.path!!)
        "content" -> onContentUri(uri)
        else -> onUnknown()
    }
}
