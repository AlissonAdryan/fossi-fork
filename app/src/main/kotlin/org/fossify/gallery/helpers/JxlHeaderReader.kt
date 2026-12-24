package org.fossify.gallery.helpers

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

@Suppress("TooManyFunctions", "MagicNumber")
object JxlHeaderReader {
    private const val BARE_CODESTREAM_BYTE_0 = 0xFF
    private const val BARE_CODESTREAM_BYTE_1 = 0x0A
    private const val MIN_BOX_HEADER_SIZE = 8
    private const val LARGE_SIZE_FIELD_BYTES = 8
    private const val JXLP_INDEX_PREFIX_BYTES = 4
    private const val BOX_TYPE_OFFSET = 4
    private const val LARGE_SIZE_INDICATOR = 1L
    private const val SIZE_TO_EOF = 0L
    private const val MAX_SKIP_BUFFER_BYTES = 8192
    private const val BYTE_MASK = 0xFF
    private const val SHIFT_8 = 8
    private const val SHIFT_16 = 16
    private const val SHIFT_24 = 24
    private const val SHIFT_32 = 32
    private const val SHIFT_40 = 40
    private const val SHIFT_48 = 48
    private const val SHIFT_56 = 56
    private const val MAX_BOX_SCAN_COUNT = 64

    private val CONTAINER_SIGNATURE = byteArrayOf(
        0x00, 0x00, 0x00, 0x0C,
        'J'.code.toByte(), 'X'.code.toByte(), 'L'.code.toByte(), ' '.code.toByte(),
        0x0D, 0x0A, 0x87.toByte(), 0x0A
    )

    fun readHeaderBytes(file: File, maxBytes: Int = JXL_HEADER_MAX_BYTES): ByteArray? {
        if (!file.isFile || maxBytes <= 0) {
            return null
        }
        return try {
            file.inputStream().buffered().use { stream ->
                extractCodestreamHeader(stream, maxBytes)
            }
        } catch (_: IOException) {
            null
        }
    }

    fun extractCodestreamHeader(input: InputStream, maxBytes: Int = JXL_HEADER_MAX_BYTES): ByteArray? {
        if (maxBytes <= 0) {
            return null
        }
        val prefix = readAtMost(input, CONTAINER_SIGNATURE.size)
        if (prefix.size < 2) {
            return null
        }
        if (isBareCodestream(prefix)) {
            val out = ByteArrayOutputStream(minOf(maxBytes, prefix.size))
            out.write(prefix, 0, minOf(prefix.size, maxBytes))
            appendUpToLimit(input, out, maxBytes - out.size())
            return out.toByteArray()
        }
        if (!hasContainerSignature(prefix)) {
            return null
        }
        return extractFromContainer(input, maxBytes)
    }

    private fun isBareCodestream(bytes: ByteArray): Boolean {
        return (bytes[0].toInt() and BYTE_MASK) == BARE_CODESTREAM_BYTE_0 &&
            (bytes[1].toInt() and BYTE_MASK) == BARE_CODESTREAM_BYTE_1
    }

    private fun hasContainerSignature(prefix: ByteArray): Boolean {
        if (prefix.size < CONTAINER_SIGNATURE.size) {
            return false
        }
        for (i in CONTAINER_SIGNATURE.indices) {
            if (prefix[i] != CONTAINER_SIGNATURE[i]) {
                return false
            }
        }
        return true
    }

    private fun extractFromContainer(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val header = ByteArray(MIN_BOX_HEADER_SIZE)
        var boxesScanned = 0
        var done = false
        while (!done && boxesScanned < MAX_BOX_SCAN_COUNT && out.size() < maxBytes) {
            if (!readFully(input, header, MIN_BOX_HEADER_SIZE)) {
                done = true
            } else {
                boxesScanned++
                val boxSizeField = readUInt32(header, 0)
                val boxType = String(header, BOX_TYPE_OFFSET, 4, Charsets.US_ASCII)
                val payloadSize = resolvePayloadSize(input, boxSizeField)
                done = processBox(input, out, boxType, payloadSize, maxBytes - out.size())
            }
        }
        return out.toByteArray().takeIf { it.isNotEmpty() }
    }

    private fun processBox(
        input: InputStream,
        out: ByteArrayOutputStream,
        boxType: String,
        payloadSize: Long?,
        remaining: Int
    ): Boolean {
        if (payloadSize == null) {
            return true
        }
        return when (boxType) {
            "jxlc" -> {
                appendPayload(input, out, payloadSize, remaining)
                true
            }
            "jxlp" -> {
                readJxlpPayload(input, out, payloadSize, remaining)
                false
            }
            else -> payloadSize == SIZE_TO_EOF || !skipExact(input, payloadSize)
        }
    }

    private fun resolvePayloadSize(input: InputStream, boxSizeField: Long): Long? {
        return when (boxSizeField) {
            SIZE_TO_EOF -> SIZE_TO_EOF
            LARGE_SIZE_INDICATOR -> {
                val largeBuf = ByteArray(LARGE_SIZE_FIELD_BYTES)
                if (!readFully(input, largeBuf, LARGE_SIZE_FIELD_BYTES)) {
                    return null
                }
                val largeSize = readInt64(largeBuf)
                val payload = largeSize - (MIN_BOX_HEADER_SIZE + LARGE_SIZE_FIELD_BYTES)
                if (payload >= 0L) payload else null
            }
            else -> {
                val payload = boxSizeField - MIN_BOX_HEADER_SIZE
                if (payload >= 0L) payload else null
            }
        }
    }

    private fun readJxlpPayload(
        input: InputStream,
        out: ByteArrayOutputStream,
        payloadSize: Long,
        remaining: Int
    ) {
        if (payloadSize != SIZE_TO_EOF && payloadSize < JXLP_INDEX_PREFIX_BYTES) {
            skipExact(input, payloadSize)
            return
        }
        if (!skipExact(input, JXLP_INDEX_PREFIX_BYTES.toLong())) {
            return
        }
        val dataSize = if (payloadSize == SIZE_TO_EOF) SIZE_TO_EOF else payloadSize - JXLP_INDEX_PREFIX_BYTES
        val readCount = appendPayload(input, out, dataSize, remaining)
        if (dataSize != SIZE_TO_EOF) {
            val leftInBox = dataSize - readCount
            if (leftInBox > 0L) {
                skipExact(input, leftInBox)
            }
        }
    }

    private fun appendPayload(
        input: InputStream,
        out: ByteArrayOutputStream,
        payloadSize: Long,
        remaining: Int
    ): Long {
        val maxRead = if (payloadSize == SIZE_TO_EOF) {
            remaining
        } else {
            minOf(remaining.toLong(), payloadSize).toInt()
        }
        return appendUpToLimit(input, out, maxRead).toLong()
    }

    private fun appendUpToLimit(input: InputStream, out: ByteArrayOutputStream, limit: Int): Int {
        if (limit <= 0) {
            return 0
        }
        val buffer = ByteArray(minOf(limit, MAX_SKIP_BUFFER_BYTES))
        var total = 0
        while (total < limit) {
            val want = minOf(buffer.size, limit - total)
            val read = input.read(buffer, 0, want)
            if (read <= 0) {
                break
            }
            out.write(buffer, 0, read)
            total += read
        }
        return total
    }

    private fun readAtMost(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read <= 0) {
                break
            }
            offset += read
        }
        return if (offset == count) buf else buf.copyOf(offset)
    }

    private fun readFully(input: InputStream, target: ByteArray, count: Int): Boolean {
        var offset = 0
        while (offset < count) {
            val read = input.read(target, offset, count - offset)
            if (read <= 0) {
                return false
            }
            offset += read
        }
        return true
    }

    private fun skipExact(input: InputStream, bytesToSkip: Long): Boolean {
        var remaining = bytesToSkip
        val skipBuf = ByteArray(minOf(MAX_SKIP_BUFFER_BYTES.toLong(), remaining.coerceAtLeast(1L)).toInt())
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(skipBuf, 0, minOf(skipBuf.size.toLong(), remaining).toInt())
                if (read <= 0) {
                    return false
                }
                remaining -= read
            }
        }
        return true
    }

    private fun readUInt32(buf: ByteArray, offset: Int): Long {
        return ((buf[offset].toLong() and BYTE_MASK.toLong()) shl SHIFT_24) or
            ((buf[offset + 1].toLong() and BYTE_MASK.toLong()) shl SHIFT_16) or
            ((buf[offset + 2].toLong() and BYTE_MASK.toLong()) shl SHIFT_8) or
            (buf[offset + 3].toLong() and BYTE_MASK.toLong())
    }

    private fun readInt64(buf: ByteArray): Long {
        var value = 0L
        val shifts = intArrayOf(SHIFT_56, SHIFT_48, SHIFT_40, SHIFT_32, SHIFT_24, SHIFT_16, SHIFT_8, 0)
        for (i in shifts.indices) {
            value = value or ((buf[i].toLong() and BYTE_MASK.toLong()) shl shifts[i])
        }
        return value
    }
}
