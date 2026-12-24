package org.fossify.gallery.helpers

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.gallery.models.DuplicateCandidate
import org.fossify.gallery.models.DuplicateFile
import org.fossify.gallery.models.DuplicateGroup
import org.fossify.gallery.models.FileHash
import org.fossify.gallery.models.FileStamp
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Finds files with the same content while reading as little as possible: only files of the same size are compared, by
 * their beginning and end first. Just those which still match are read completely.
 */
class DuplicateScanner(
    private val storage: Storage,
    private val hashStore: HashStore,
    private val dispatcher: CoroutineDispatcher,
    private val parallelism: Int
) {
    interface Storage {
        /** Returns null if the file does not exist or is not accessible. */
        fun getStamp(path: String): FileStamp?

        /** Whether a changed file always gets a new [FileStamp.changed], not all file systems store it. */
        fun hasReliableStamps(path: String): Boolean
    }

    interface HashStore {
        fun find(paths: List<String>): List<FileHash>

        suspend fun save(hashes: List<FileHash>)
    }

    class Update(val checkedFiles: Int, val foundGroups: List<DuplicateGroup>)

    private class HashedFile(val file: DuplicateFile, val quickHash: String, val cachedFullHash: String?)

    /** Every item of [sizeGroups] has to consist of files with the same size, they are processed in the given order. */
    fun scan(sizeGroups: List<List<DuplicateCandidate>>): Flow<Update> = channelFlow {
        val nextGroup = AtomicInteger()
        repeat(minOf(parallelism, sizeGroups.size)) {
            launch(dispatcher) {
                val context = currentCoroutineContext()
                val worker = Worker(FileHasher { context.ensureActive() })
                try {
                    while (true) {
                        val candidates = sizeGroups.getOrNull(nextGroup.getAndIncrement()) ?: break
                        ensureActive()
                        send(Update(candidates.size, worker.findDuplicates(candidates)))
                        worker.saveHashes(MIN_SAVED_HASHES)
                    }
                } finally {
                    // the next scan can continue from here if this one got cancelled
                    withContext(NonCancellable) {
                        worker.saveHashes(1)
                    }
                }
            }
        }
    }

    private inner class Worker(private val hasher: FileHasher) {
        private val newHashes = ArrayList<FileHash>()

        suspend fun saveHashes(minCount: Int) {
            if (newHashes.size >= minCount) {
                hashStore.save(ArrayList(newHashes))
                newHashes.clear()
            }
        }

        fun findDuplicates(candidates: List<DuplicateCandidate>): List<DuplicateGroup> {
            val files = candidates
                .mapNotNull { candidate ->
                    // the database can be outdated
                    storage.getStamp(candidate.path)
                        ?.takeIf { it.size == candidate.size }
                        ?.let { DuplicateFile(candidate, it) }
                }
                // the same file can be available at multiple paths, deleting one of them would delete all
                .distinctBy { if (it.stamp.inode != 0L) it.stamp.device to it.stamp.inode else it.path }
            if (files.size < 2) {
                return emptyList()
            }

            val cachedHashes = hashStore.find(files.map { it.path }).associateBy { it.path.lowercase() }
            return files
                .mapNotNull { getQuickHash(it, cachedHashes[it.path.lowercase()]) }
                .groupBy { it.quickHash }
                .values
                .filter { it.size > 1 }
                .flatMap(::groupByContent)
        }

        private fun getQuickHash(file: DuplicateFile, cached: FileHash?): HashedFile? {
            val validCached = cached?.takeIf { it.matches(file.stamp) }
            if (validCached != null && storage.hasReliableStamps(file.path)) {
                return HashedFile(file, validCached.quickHash, validCached.fullHash)
            }

            val quickHash = readUnchanged(file) { hasher.quickHash(file.path, file.stamp.size) } ?: return null
            val fullHash = validCached?.takeIf { it.quickHash == quickHash }?.fullHash
            if (validCached == null || validCached.quickHash != quickHash) {
                rememberHash(file, quickHash, fullHash)
            }
            return HashedFile(file, quickHash, fullHash)
        }

        private fun groupByContent(files: List<HashedFile>): List<DuplicateGroup> {
            return files
                .mapNotNull { hashed -> getFullHash(hashed)?.let { it to hashed.file } }
                .groupBy({ it.first }, { it.second })
                .map { (hash, sameFiles) -> hash to sameFiles.distinctBy { File(it.path).canonicalPathOrSelf() } }
                .filter { (_, sameFiles) -> sameFiles.size > 1 }
                .map { (hash, sameFiles) ->
                    DuplicateGroup(hash, sameFiles.sortedWith(DuplicateSelection.bestToKeepFirst))
                }
        }

        private fun getFullHash(hashed: HashedFile): String? {
            val file = hashed.file
            if (file.stamp.size <= FileHasher.QUICK_HASH_SIZE) {
                return hashed.quickHash
            }

            return hashed.cachedFullHash
                ?: readUnchanged(file) { hasher.fullHash(file.path, file.stamp.size) }
                    ?.also { rememberHash(file, hashed.quickHash, it) }
        }

        private inline fun readUnchanged(file: DuplicateFile, read: () -> String): String? {
            return try {
                // the result would be a mix of two versions if the file got changed while reading it
                read().takeIf { storage.getStamp(file.path) == file.stamp }
            } catch (_: IOException) {
                null
            }
        }

        private fun rememberHash(file: DuplicateFile, quickHash: String, fullHash: String?) {
            newHashes.add(
                FileHash(
                    path = file.path,
                    size = file.stamp.size,
                    modified = file.stamp.modified,
                    changed = file.stamp.changed,
                    quickHash = quickHash,
                    fullHash = fullHash
                )
            )
        }
    }

    private fun FileHash.matches(stamp: FileStamp): Boolean {
        return size == stamp.size && modified == stamp.modified && changed == stamp.changed
    }

    private fun File.canonicalPathOrSelf(): String {
        return try {
            canonicalPath
        } catch (_: IOException) {
            path
        }
    }

    private companion object {
        // writing every hash separately would be slow
        const val MIN_SAVED_HASHES = 50
    }
}
