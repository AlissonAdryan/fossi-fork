package org.fossify.gallery.extensions

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareableFilenameTest {
    @Test
    fun `keeps names of formats that can be written`() {
        listOf("a.jpg", "a.JPEG", "a.b.png", "a.webp").forEach {
            assertEquals(it, getShareableFilename(it))
        }
    }

    @Test
    fun `marks everything else as jpg`() {
        assertEquals("IMG_1.heic.jpg", getShareableFilename("IMG_1.heic"))
        assertEquals("raw.dng.jpg", getShareableFilename("raw.dng"))
        assertEquals("image.jpg", getShareableFilename("image"))
    }
}
