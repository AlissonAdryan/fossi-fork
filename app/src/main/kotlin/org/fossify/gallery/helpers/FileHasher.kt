package org.fossify.gallery.helpers

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Reads files through a single reused buffer, so the needed memory does not depend on their size. Not thread safe.
 * [onRead] is called before every read, throwing from there interrupts even the hashing of a huge video.
 */
class FileHasher(private val onRead: () -> Unit = {}) {
    private val buffer = ByteArray(BUFFER_SIZE)
    private val digest = MessageDigest.getInstance("SHA-256")

    /** Hashes the beginning and the end only. Files up to [QUICK_HASH_SIZE] are covered completely. */
    @Throws(IOException::class)
    fun quickHash(path: String, size: Long): String = hash(path) { file ->
        if (size <= QUICK_HASH_SIZE) {
            update(file, size)
        } else {
            update(file, SAMPLE_SIZE)
            file.seek(size - SAMPLE_SIZE)
            update(file, SAMPLE_SIZE)
        }
    }

    @Throws(IOException::class)
    fun fullHash(path: String, size: Long): String = hash(path) { file ->
        update(file, size)
    }

    private inline fun hash(path: String, read: (RandomAccessFile) -> Unit): String {
        digest.reset()
        RandomAccessFile(File(path), "r").use(read)
        return digest.digest().toHexString()
    }

    private fun update(file: RandomAccessFile, length: Long) {
        var remaining = length
        while (remaining > 0L) {
            onRead()
            val count = file.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (count < 0) {
                throw EOFException("The file got shorter")
            }
            digest.update(buffer, 0, count)
            remaining -= count
        }
    }

    companion object {
        private const val BUFFER_SIZE = 128 * 1024
        private const val SAMPLE_SIZE = 16 * 1024L
        const val QUICK_HASH_SIZE = 2 * SAMPLE_SIZE
    }
}
