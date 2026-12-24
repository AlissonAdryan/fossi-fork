package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaSyncEngineTest {
    @Test
    fun `parseTypeBitmask combines distinct comma-separated types safely`() {
        assertEquals(0, MediaSyncEngine.parseTypeBitmask(null))
        assertEquals(0, MediaSyncEngine.parseTypeBitmask("  "))
        assertEquals(TYPE_IMAGES, MediaSyncEngine.parseTypeBitmask("$TYPE_IMAGES"))
        assertEquals(
            TYPE_IMAGES or TYPE_VIDEOS or TYPE_GIFS,
            MediaSyncEngine.parseTypeBitmask("$TYPE_IMAGES, $TYPE_VIDEOS,invalid,$TYPE_GIFS")
        )
    }

    @Test
    fun `computeBucketId ignores trailing slashes and casing`() {
        val a = MediaSyncEngine.computeBucketId("/storage/emulated/0/DCIM/Camera")
        val b = MediaSyncEngine.computeBucketId("/storage/emulated/0/dcim/camera/")
        assertEquals(a, b)
    }

    @Test
    fun `resolveMediaType prioritizes svg, video, gif, raw, then image`() {
        assertEquals(
            TYPE_SVGS,
            MediaSyncEngine.resolveMediaType("/DCIM/icon.bin", MediaSyncEngine.MEDIA_TYPE_IMAGE_VAL, "image/svg+xml")
        )
        assertEquals(
            TYPE_SVGS,
            MediaSyncEngine.resolveMediaType("/DCIM/vector.svg", 0, null)
        )
        assertEquals(
            TYPE_VIDEOS,
            MediaSyncEngine.resolveMediaType("/DCIM/clip.bin", MediaSyncEngine.MEDIA_TYPE_VIDEO_VAL, "video/mp4")
        )
        assertEquals(
            TYPE_GIFS,
            MediaSyncEngine.resolveMediaType("/DCIM/anim.bin", MediaSyncEngine.MEDIA_TYPE_IMAGE_VAL, "image/gif")
        )
        assertEquals(
            TYPE_RAWS,
            MediaSyncEngine.resolveMediaType(
                "/DCIM/photo.dng",
                MediaSyncEngine.MEDIA_TYPE_IMAGE_VAL,
                "image/x-adobe-dng"
            )
        )
        assertEquals(
            TYPE_IMAGES,
            MediaSyncEngine.resolveMediaType("/DCIM/photo.jpg", MediaSyncEngine.MEDIA_TYPE_IMAGE_VAL, "image/jpeg")
        )
    }
}
