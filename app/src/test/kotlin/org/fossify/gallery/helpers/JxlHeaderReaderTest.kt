package org.fossify.gallery.helpers

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

@Suppress("MagicNumber")
class JxlHeaderReaderTest {
    private val containerSignature = byteArrayOf(
        0x00, 0x00, 0x00, 0x0C,
        'J'.code.toByte(), 'X'.code.toByte(), 'L'.code.toByte(), ' '.code.toByte(),
        0x0D, 0x0A, 0x87.toByte(), 0x0A
    )

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ByteBuffer.allocate(4).putInt(8 + payload.size).array())
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(payload)
        return out.toByteArray()
    }

    @Test
    fun `extractCodestreamHeader caps bare JXL codestream at maxBytes`() {
        val payload = ByteArray(100) { idx -> idx.toByte() }
        payload[0] = 0xFF.toByte()
        payload[1] = 0x0A.toByte()

        val result = JxlHeaderReader.extractCodestreamHeader(ByteArrayInputStream(payload), maxBytes = 24)
        assertEquals(24, result?.size)
        assertArrayEquals(payload.copyOf(24), result)
    }

    @Test
    fun `extractCodestreamHeader skips large Exif box and extracts jxlc payload`() {
        val stream = ByteArrayOutputStream()
        stream.write(containerSignature)
        stream.write(box("ftyp", "jxl ".toByteArray(Charsets.US_ASCII)))
        stream.write(box("Exif", ByteArray(2048) { 0x55 }))
        val codestream = byteArrayOf(0xFF.toByte(), 0x0A, 0x01, 0x02, 0x03, 0x04)
        stream.write(box("jxlc", codestream))

        val result = JxlHeaderReader.extractCodestreamHeader(ByteArrayInputStream(stream.toByteArray()), maxBytes = 64)
        assertArrayEquals(codestream, result)
    }

    @Test
    fun `extractCodestreamHeader strips 4-byte index prefix from jxlp boxes`() {
        val stream = ByteArrayOutputStream()
        stream.write(containerSignature)
        val part1 = ByteBuffer.allocate(8).putInt(0).put(byteArrayOf(0xFF.toByte(), 0x0A, 0x10, 0x20)).array()
        val part2 = ByteBuffer.allocate(7).putInt(1).put(byteArrayOf(0x30, 0x40, 0x50)).array()
        stream.write(box("jxlp", part1))
        stream.write(box("jxlp", part2))

        val result = JxlHeaderReader.extractCodestreamHeader(ByteArrayInputStream(stream.toByteArray()), maxBytes = 64)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0x0A, 0x10, 0x20, 0x30, 0x40, 0x50), result)
    }

    @Test
    fun `extractCodestreamHeader returns null for invalid or empty input`() {
        assertNull(JxlHeaderReader.extractCodestreamHeader(ByteArrayInputStream(ByteArray(0))))
        assertNull(
            JxlHeaderReader.extractCodestreamHeader(
                ByteArrayInputStream(byteArrayOf(0x89.toByte(), 0x50, 0x4E))
            )
        )
        assertNull(JxlHeaderReader.extractCodestreamHeader(ByteArrayInputStream(containerSignature)))
    }
}
