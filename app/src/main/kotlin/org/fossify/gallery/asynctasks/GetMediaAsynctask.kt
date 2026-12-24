package org.fossify.gallery.asynctasks

import android.content.Context
import android.os.AsyncTask
import org.fossify.commons.helpers.FAVORITES
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.commons.helpers.SORT_BY_DATE_TAKEN
import org.fossify.commons.helpers.SORT_BY_SIZE
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.getFavoritePaths
import org.fossify.gallery.helpers.*
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem

class GetMediaAsynctask(
    val context: Context, val mPath: String, val isPickImage: Boolean = false, val isPickVideo: Boolean = false,
    val showAll: Boolean, val callback: (media: ArrayList<ThumbnailItem>) -> Unit
) :
    AsyncTask<Void, Void, ArrayList<ThumbnailItem>>() {
    private val mediaFetcher = MediaFetcher(context)

    override fun doInBackground(vararg params: Void): ArrayList<ThumbnailItem> {
        val pathToUse = if (showAll) SHOW_ALL else mPath
        val folderGrouping = context.config.getFolderGrouping(pathToUse)
        val folderSorting = context.config.getFolderSorting(pathToUse)
        val getProperDateTaken = folderSorting and SORT_BY_DATE_TAKEN != 0 ||
            folderGrouping and GROUP_BY_DATE_TAKEN_DAILY != 0 ||
            folderGrouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0
        val getProperLastModified = folderSorting and SORT_BY_DATE_MODIFIED != 0 ||
            folderGrouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 ||
            folderGrouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0

        val getProperFileSize = folderSorting and SORT_BY_SIZE != 0
        val favoritePaths = HashSet(context.getFavoritePaths())
        val getVideoDurations = context.config.showThumbnailVideoDuration
        val (lastModifieds, dateTakens) = resolveTimestampMaps(getProperLastModified, getProperDateTaken)

        val media = if (showAll) {
            fetchAllMedia(
                isPickImage = isPickImage,
                isPickVideo = isPickVideo,
                getProperDateTaken = getProperDateTaken,
                getProperLastModified = getProperLastModified,
                getProperFileSize = getProperFileSize,
                favoritePaths = favoritePaths,
                getVideoDurations = getVideoDurations,
                lastModifieds = lastModifieds,
                dateTakens = dateTakens
            )
        } else {
            mediaFetcher.getFilesFrom(
                curPath = mPath,
                isPickImage = isPickImage,
                isPickVideo = isPickVideo,
                getProperDateTaken = getProperDateTaken,
                getProperLastModified = getProperLastModified,
                getProperFileSize = getProperFileSize,
                favoritePaths = favoritePaths,
                getVideoDurations = getVideoDurations,
                lastModifieds = lastModifieds,
                dateTakens = dateTakens,
                android11Files = null
            )
        }

        return mediaFetcher.groupMedia(media, pathToUse)
    }

    private fun resolveTimestampMaps(
        needLastModified: Boolean,
        needDateTaken: Boolean
    ): Pair<Map<String, Long>, Map<String, Long>> {
        val isSingleRealFolder = !showAll && mPath.isNotEmpty() && mPath != FAVORITES && mPath != RECYCLE_BIN
        val lastModifieds = when {
            !needLastModified -> emptyMap()
            isSingleRealFolder -> mediaFetcher.getFolderLastModifieds(mPath)
            else -> mediaFetcher.getLastModifieds()
        }
        val dateTakens = when {
            !needDateTaken -> emptyMap()
            isSingleRealFolder -> mediaFetcher.getFolderDateTakens(mPath)
            else -> mediaFetcher.getDateTakens()
        }
        return lastModifieds to dateTakens
    }

    private fun fetchAllMedia(
        isPickImage: Boolean,
        isPickVideo: Boolean,
        getProperDateTaken: Boolean,
        getProperLastModified: Boolean,
        getProperFileSize: Boolean,
        favoritePaths: HashSet<String>,
        getVideoDurations: Boolean,
        lastModifieds: Map<String, Long>,
        dateTakens: Map<String, Long>
    ): ArrayList<Medium> {
        val android11Files = mediaFetcher.getAndroid11FolderMedia(
            isPickImage = isPickImage,
            isPickVideo = isPickVideo,
            favoritePaths = favoritePaths,
            getFavoritePathsOnly = false,
            getProperDateTaken = getProperDateTaken,
            dateTakens = dateTakens
        )
        val foldersToScan = mediaFetcher.getFoldersToScan().filter {
            it != RECYCLE_BIN && it != FAVORITES && !context.config.isFolderProtected(it)
        }
        val merged = ArrayList<Medium>()
        for (folder in foldersToScan) {
            if (isCancelled || mediaFetcher.shouldStop) {
                break
            }
            val newMedia = mediaFetcher.getFilesFrom(
                curPath = folder,
                isPickImage = isPickImage,
                isPickVideo = isPickVideo,
                getProperDateTaken = getProperDateTaken,
                getProperLastModified = getProperLastModified,
                getProperFileSize = getProperFileSize,
                favoritePaths = favoritePaths,
                getVideoDurations = getVideoDurations,
                lastModifieds = lastModifieds,
                dateTakens = dateTakens,
                android11Files = android11Files,
                shouldSort = false
            )
            merged.addAll(newMedia)
        }

        if (!isCancelled && !mediaFetcher.shouldStop) {
            mediaFetcher.sortMedia(merged, context.config.getFolderSorting(SHOW_ALL))
        }
        return merged
    }

    override fun onPostExecute(media: ArrayList<ThumbnailItem>) {
        super.onPostExecute(media)
        callback(media)
    }

    fun stopFetching() {
        mediaFetcher.shouldStop = true
        cancel(true)
    }
}
