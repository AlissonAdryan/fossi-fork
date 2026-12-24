package org.fossify.gallery.helpers

import org.fossify.gallery.activities.ViewPagerActivity
import org.fossify.gallery.models.Medium
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("MagicNumber")
class ViewerDecoderHelpersTest {
    private fun medium(name: String, path: String) = Medium(
        id = 1L,
        name = name,
        path = path,
        parentPath = "/storage/DCIM/Camera",
        modified = 1000L,
        taken = 1000L,
        size = 100L,
        type = TYPE_IMAGES,
        videoDuration = 0,
        isFavorite = false,
        deletedTS = 0L,
        mediaStoreId = 1L
    )

    @Test
    fun `normalizeRotationDegrees wraps positive, negative, and zero degrees into 0-359`() {
        assertEquals(0, MyGlideImageDecoder.normalizeRotationDegrees(0))
        assertEquals(270, MyGlideImageDecoder.normalizeRotationDegrees(90))
        assertEquals(90, MyGlideImageDecoder.normalizeRotationDegrees(-90))
        assertEquals(180, MyGlideImageDecoder.normalizeRotationDegrees(180))
        assertEquals(0, MyGlideImageDecoder.normalizeRotationDegrees(360))
        assertEquals(90, MyGlideImageDecoder.normalizeRotationDegrees(270))
    }

    @Test
    fun `isOpaqueJpegUri detects extensions and jpeg mime types accurately`() {
        assertTrue(PicassoRegionDecoder.isOpaqueJpegUri("file:///storage/photo.JPG", null))
        assertTrue(PicassoRegionDecoder.isOpaqueJpegUri("file:///storage/photo.jpeg?v=1#top", null))
        assertTrue(PicassoRegionDecoder.isOpaqueJpegUri("content://media/external/images/123", "image/jpeg"))
        assertFalse(PicassoRegionDecoder.isOpaqueJpegUri("file:///storage/photo.png", "image/png"))
        assertFalse(PicassoRegionDecoder.isOpaqueJpegUri("file:///storage/photo.webp", "image/webp"))
    }

    @Test
    fun `findMediaPosition matches exact, case-insensitive, portrait set, and falls back to 0`() {
        val items = listOf(
            medium("a.jpg", "/storage/DCIM/a.jpg"),
            medium("COVER.jpg", "/storage/DCIM/COVER.jpg"),
            medium("b.jpg", "/storage/DCIM/b.jpg")
        )
        assertEquals(2, ViewPagerActivity.findMediaPosition(items, "/storage/dcim/B.JPG", emptySet()))
        assertEquals(1, ViewPagerActivity.findMediaPosition(items, "/storage/missing.jpg", setOf("COVER.jpg")))
        assertEquals(0, ViewPagerActivity.findMediaPosition(items, "/storage/missing.jpg", emptySet()))
    }
}
