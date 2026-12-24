package org.fossify.gallery.adapters

import org.fossify.gallery.helpers.TYPE_IMAGES
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("MagicNumber")
class MediaDiffCallbackTest {

    private fun medium(
        name: String = "photo.jpg",
        path: String = "/storage/DCIM/photo.jpg",
        modified: Long = 1000L,
        size: Long = 2048L,
        isFavorite: Boolean = false
    ) = Medium(
        id = 1L,
        name = name,
        path = path,
        parentPath = "/storage/DCIM",
        modified = modified,
        taken = modified,
        size = size,
        type = TYPE_IMAGES,
        videoDuration = 0,
        isFavorite = isFavorite,
        deletedTS = 0L,
        mediaStoreId = 10L
    )

    @Test
    fun areItemsTheSameChecksPathAndSectionTitle() {
        val oldList = listOf<ThumbnailItem>(
            ThumbnailSection("Today"),
            medium(path = "/storage/a.jpg"),
            medium(path = "/storage/b.jpg")
        )
        val newList = listOf<ThumbnailItem>(
            ThumbnailSection("Today"),
            ThumbnailSection("Yesterday"),
            medium(path = "/storage/a.jpg", name = "renamed.jpg")
        )
        val callback = MediaDiffCallback(oldList, newList)
        assertTrue(callback.areItemsTheSame(0, 0))
        assertFalse(callback.areItemsTheSame(0, 1))
        assertFalse(callback.areItemsTheSame(0, 2))
        assertTrue(callback.areItemsTheSame(1, 2))
        assertFalse(callback.areItemsTheSame(2, 2))
    }

    @Test
    fun areContentsTheSameDetectsFieldChanges() {
        val base = medium()
        val same = medium()
        val favFlipped = medium(isFavorite = true)
        val renamed = medium(name = "other.jpg")

        val callback = MediaDiffCallback(
            listOf(base, base, base),
            listOf(same, favFlipped, renamed)
        )
        assertTrue(callback.areContentsTheSame(0, 0))
        assertFalse(callback.areContentsTheSame(1, 1))
        assertFalse(callback.areContentsTheSame(2, 2))
    }

    @Test
    fun getChangePayloadReturnsFavoriteOnlyWhenOnlyFavoriteChanges() {
        val base = medium(isFavorite = false)
        val favOnly = medium(isFavorite = true)
        val favAndName = medium(name = "other.jpg", isFavorite = true)
        val modifiedOnly = medium(modified = 2000L)

        val callback = MediaDiffCallback(
            listOf(base, base, base),
            listOf(favOnly, favAndName, modifiedOnly)
        )
        assertEquals(PAYLOAD_FAVORITE, callback.getChangePayload(0, 0))
        assertNull(callback.getChangePayload(1, 1))
        assertNull(callback.getChangePayload(2, 2))
    }

    @Test
    fun thumbnailItemDiffCallbackIgnoresGridPositionAndReturnsFavoritePayload() {
        val base = medium(path = "/storage/a.jpg", isFavorite = false).apply { gridPosition = 0 }
        val movedPos = medium(path = "/storage/a.jpg", isFavorite = false).apply { gridPosition = 3 }
        val favOnly = medium(path = "/storage/a.jpg", isFavorite = true).apply { gridPosition = 1 }
        val renamed = medium(path = "/storage/a.jpg", name = "new.jpg")
        val secA = ThumbnailSection("Today")
        val secASame = ThumbnailSection("Today")
        val secB = ThumbnailSection("Yesterday")

        assertTrue(ThumbnailItemDiffCallback.areItemsTheSame(base, movedPos))
        assertTrue(ThumbnailItemDiffCallback.areContentsTheSame(base, movedPos))
        assertFalse(ThumbnailItemDiffCallback.areContentsTheSame(base, favOnly))
        assertEquals(PAYLOAD_FAVORITE, ThumbnailItemDiffCallback.getChangePayload(base, favOnly))
        assertNull(ThumbnailItemDiffCallback.getChangePayload(base, renamed))

        assertTrue(ThumbnailItemDiffCallback.areItemsTheSame(secA, secASame))
        assertTrue(ThumbnailItemDiffCallback.areContentsTheSame(secA, secASame))
        assertFalse(ThumbnailItemDiffCallback.areItemsTheSame(secA, secB))
        assertFalse(ThumbnailItemDiffCallback.areItemsTheSame(secA, base))
    }
}
