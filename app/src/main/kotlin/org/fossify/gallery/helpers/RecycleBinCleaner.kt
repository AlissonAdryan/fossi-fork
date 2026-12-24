package org.fossify.gallery.helpers

import android.content.Context
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.mediaDB
import org.fossify.gallery.extensions.recycleBin
import java.io.File
import java.io.IOException

/** Permanently deletes the items which have been in the recycle bin for longer than [RETENTION_MS]. */
object RecycleBinCleaner {
    const val RETENTION_DAYS = 30

    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private const val RETENTION_MS = RETENTION_DAYS * DAY_MS

    // the bin is locked while deleting a batch, keep it short
    private const val BATCH_SIZE = 100

    /**
     * Has to be held while changing both the files in the bin and their database rows. Otherwise a file deleted again
     * under the same path could be replaced in the bin just before the expired one gets removed from there.
     */
    val binLock = Any()

    fun isEnabled(context: Context) = context.config.run { useRecycleBin && autoCleanRecycleBin }

    /** The clock can be moved backwards too, do not wait until it catches up with the last check. */
    fun isCheckDue(lastCheck: Long, now: Long) = now - lastCheck !in 0 until DAY_MS

    fun getExpirationCutoff(now: Long) = now - RETENTION_MS

    fun getDaysLeft(deletedTimestamp: Long, now: Long): Int {
        val timeLeft = deletedTimestamp + RETENTION_MS - now
        // a started day counts as a whole one
        return ((timeLeft + DAY_MS - 1) / DAY_MS).coerceIn(0L, RETENTION_DAYS.toLong()).toInt()
    }

    suspend fun purgeExpired(context: Context) = withContext(GalleryDispatchers.batchFiles) {
        val now = System.currentTimeMillis()
        val cutoff = getExpirationCutoff(now)
        val binFolder = context.recycleBin
        val mediaDB = context.mediaDB
        mediaDB.getExpiredRecycleBinPaths(cutoff).chunked(BATCH_SIZE).forEach { batch ->
            ensureActive()
            synchronized(binLock) {
                // the items could have been restored or deleted again in the meantime
                val expiredPaths = mediaDB.filterExpiredRecycleBinPaths(batch, cutoff)
                mediaDB.deleteMediaByPaths(deleteBinFiles(binFolder, expiredPaths))
            }
        }
        context.config.lastBinCheck = now
    }

    /** Returns the paths whose files do not exist anymore, including those which were already missing. */
    fun deleteBinFiles(binFolder: File, paths: List<String>): List<String> {
        val canonicalBin = binFolder.canonicalFile
        return paths.filter { path ->
            val file = resolveBinFile(canonicalBin, path) ?: return@filter false
            val isGone = file.delete() || !file.exists()
            if (isGone) {
                deleteEmptyParents(canonicalBin, file)
            }
            isGone
        }
    }

    // only files located in the bin can be deleted, no matter what the database contains
    private fun resolveBinFile(canonicalBin: File, path: String): File? {
        if (!path.startsWith("$RECYCLE_BIN/")) {
            return null
        }

        return try {
            File(canonicalBin, path.removePrefix(RECYCLE_BIN)).canonicalFile
                .takeIf { it != canonicalBin && it.startsWith(canonicalBin) && !it.isDirectory }
        } catch (_: IOException) {
            null
        }
    }

    private fun deleteEmptyParents(canonicalBin: File, file: File) {
        // deleting a folder fails if it is not empty
        generateSequence(file.parentFile) { it.parentFile }
            .takeWhile { it != canonicalBin && it.startsWith(canonicalBin) }
            .all { it.delete() }
    }
}
