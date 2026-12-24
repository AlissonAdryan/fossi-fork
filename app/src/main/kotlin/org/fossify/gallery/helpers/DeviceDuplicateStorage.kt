package org.fossify.gallery.helpers

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructTimespec
import kotlinx.coroutines.withContext
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.fileHashesDB
import org.fossify.gallery.extensions.mediaDB
import org.fossify.gallery.extensions.resolveBlockedParentPaths
import org.fossify.gallery.interfaces.FileHashDao
import org.fossify.gallery.models.DuplicateCandidate
import org.fossify.gallery.models.FileHash
import org.fossify.gallery.models.FileStamp

object DeviceDuplicateStorage : DuplicateScanner.Storage {
    // removable storages can use FAT, which does not store when a file got changed
    private const val PRIMARY_STORAGE_PREFIX = "/storage/emulated/"
    private const val NANOS_IN_SECOND = 1_000_000_000L

    override fun getStamp(path: String): FileStamp? {
        return try {
            val stat = Os.stat(path)
            if (!OsConstants.S_ISREG(stat.st_mode)) {
                return null
            }

            FileStamp(
                size = stat.st_size,
                modified = stat.st_mtim.toNanos(),
                changed = stat.st_ctim.toNanos(),
                device = stat.st_dev,
                inode = stat.st_ino
            )
        } catch (_: ErrnoException) {
            null
        }
    }

    override fun hasReliableStamps(path: String) = path.startsWith(PRIMARY_STORAGE_PREFIX)

    private fun StructTimespec.toNanos() = tv_sec * NANOS_IN_SECOND + tv_nsec
}

class DatabaseHashStore(private val fileHashesDB: FileHashDao) : DuplicateScanner.HashStore {
    override fun find(paths: List<String>): List<FileHash> {
        return paths.chunked(DB_DELETE_BATCH_SIZE).flatMap { fileHashesDB.getByPaths(it) }
    }

    override suspend fun save(hashes: List<FileHash>) = withContext(GalleryDispatchers.dbWrite) {
        fileHashesDB.insertAll(hashes)
    }
}

fun Context.createDuplicateScanner() = DuplicateScanner(
    storage = DeviceDuplicateStorage,
    hashStore = DatabaseHashStore(fileHashesDB),
    dispatcher = GalleryDispatchers.duplicateScan,
    parallelism = DeviceTierProfile.batchIoParallelism
)

/** Groups the visible files by their size, the biggest ones come first as they can free up the most space. */
fun Context.loadDuplicateCandidates(): List<List<DuplicateCandidate>> {
    val blockedParents = resolveBlockedParentPaths(includeProtected = true).mapTo(HashSet()) { it.lowercase() }
    val showHidden = config.shouldShowHidden
    return mediaDB.getDuplicateCandidates()
        .filter { file ->
            (showHidden || !file.name.startsWith('.')) &&
                file.parentPath.lowercase() !in blockedParents &&
                !isPathOnOTG(file.path)
        }
        .groupBy { it.size }
        .values
        .filter { it.size > 1 }
}
