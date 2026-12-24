package org.fossify.gallery.glide

import org.fossify.gallery.helpers.TYPE_GIFS
import org.fossify.gallery.helpers.TYPE_IMAGES
import org.fossify.gallery.helpers.TYPE_RAWS
import org.fossify.gallery.helpers.TYPE_SVGS
import org.fossify.gallery.helpers.TYPE_VIDEOS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("MagicNumber")
class ThumbnailBucketTest {

    @Test
    fun computeBucketSizeSnapsToExpectedBuckets() {
        assertEquals(ThumbnailRequestFactory.BUCKET_SMALL, ThumbnailRequestFactory.computeBucketSize(720, 4))
        assertEquals(ThumbnailRequestFactory.BUCKET_SMALL, ThumbnailRequestFactory.computeBucketSize(192, 1))
        assertEquals(ThumbnailRequestFactory.BUCKET_MEDIUM, ThumbnailRequestFactory.computeBucketSize(1024, 4))
        assertEquals(ThumbnailRequestFactory.BUCKET_MEDIUM, ThumbnailRequestFactory.computeBucketSize(256, 1))
        assertEquals(ThumbnailRequestFactory.BUCKET_LARGE, ThumbnailRequestFactory.computeBucketSize(1080, 3))
        assertEquals(ThumbnailRequestFactory.BUCKET_LARGE, ThumbnailRequestFactory.computeBucketSize(384, 1))
        assertEquals(ThumbnailRequestFactory.BUCKET_XLARGE, ThumbnailRequestFactory.computeBucketSize(1440, 2))
        assertEquals(ThumbnailRequestFactory.BUCKET_XLARGE, ThumbnailRequestFactory.computeBucketSize(1080, 0))
    }

    @Test
    fun needsAlphaFormatMatchesTransparentAndAnimatedFormats() {
        assertTrue(ThumbnailRequestFactory.needsAlphaFormat("/storage/a.png"))
        assertTrue(ThumbnailRequestFactory.needsAlphaFormat("/storage/a.PNG"))
        assertTrue(ThumbnailRequestFactory.needsAlphaFormat("/storage/a.webp"))
        assertTrue(ThumbnailRequestFactory.needsAlphaFormat("/storage/a.svg"))
        assertTrue(ThumbnailRequestFactory.needsAlphaFormat("/storage/a.gif"))
        assertFalse(ThumbnailRequestFactory.needsAlphaFormat("/storage/a.jpg"))
        assertFalse(ThumbnailRequestFactory.needsAlphaFormat("/storage/a.mp4"))
    }

    @Test
    fun shouldUseMediaStoreThumbnailValidatesIdTypeAndScheme() {
        assertTrue(ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(12L, TYPE_IMAGES, "/storage/a.jpg"))
        assertTrue(ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(99L, TYPE_VIDEOS, "/storage/v.mp4"))
        assertFalse(ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(0L, TYPE_IMAGES, "/storage/a.jpg"))
        assertFalse(ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(12L, TYPE_GIFS, "/storage/a.gif"))
        assertFalse(ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(12L, TYPE_SVGS, "/storage/a.svg"))
        assertFalse(ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(12L, TYPE_RAWS, "/storage/a.dng"))
        assertFalse(
            ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(12L, TYPE_IMAGES, "content://media/external/12")
        )
    }
}
