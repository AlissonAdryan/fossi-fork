package org.fossify.gallery.adapters

import org.fossify.gallery.helpers.TYPE_IMAGES
import org.fossify.gallery.helpers.TYPE_VIDEOS
import org.fossify.gallery.models.Medium
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("MagicNumber")
class MyPagerAdapterTest {
    private fun medium(
        id: Long? = 1L,
        name: String = "photo.jpg",
        path: String = "/storage/emulated/0/DCIM/Camera/photo.jpg",
        type: Int = TYPE_IMAGES,
        modified: Long = 1000L,
        size: Long = 2048L,
        isFavorite: Boolean = false
    ) = Medium(
        id = id,
        name = name,
        path = path,
        parentPath = "/storage/emulated/0/DCIM/Camera",
        modified = modified,
        taken = modified,
        size = size,
        type = type,
        videoDuration = 0,
        isFavorite = isFavorite,
        deletedTS = 0L,
        mediaStoreId = 10L
    )

    @Test
    fun `computeItemId matches placeholder and Room row case-insensitively and separates types`() {
        val placeholder = medium(id = null, path = "/Storage/DCIM/IMG_1.JPG", type = TYPE_IMAGES)
        val roomRow = medium(id = 42L, path = "/storage/dcim/img_1.jpg", type = TYPE_IMAGES)
        val videoRow = medium(id = 42L, path = "/storage/dcim/img_1.jpg", type = TYPE_VIDEOS)
        val otherPath = medium(id = 42L, path = "/storage/dcim/img_2.jpg", type = TYPE_IMAGES)

        assertEquals(MyPagerAdapter.computeItemId(placeholder), MyPagerAdapter.computeItemId(roomRow))
        assertNotEquals(MyPagerAdapter.computeItemId(roomRow), MyPagerAdapter.computeItemId(videoRow))
        assertNotEquals(MyPagerAdapter.computeItemId(roomRow), MyPagerAdapter.computeItemId(otherPath))
    }

    @Test
    fun `PagerMediaDiffCallback detects single removal and content changes cleanly`() {
        val a = medium(id = 1L, path = "/storage/a.jpg")
        val b = medium(id = 2L, path = "/storage/b.jpg")
        val c = medium(id = 3L, path = "/storage/c.jpg")
        val aFav = medium(id = 1L, path = "/storage/a.jpg", isFavorite = true)

        val callback = PagerMediaDiffCallback(listOf(a, b, c), listOf(aFav, c))
        assertEquals(3, callback.oldListSize)
        assertEquals(2, callback.newListSize)
        assertTrue(callback.areItemsTheSame(0, 0))
        assertFalse(callback.areContentsTheSame(0, 0))
        assertTrue(callback.areItemsTheSame(2, 1))
        assertTrue(callback.areContentsTheSame(2, 1))
        assertFalse(callback.areItemsTheSame(1, 1))
    }
}
