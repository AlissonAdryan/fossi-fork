package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ExecutionException

class ImageSizingTest {
    @Test
    fun `resizes to exactly the requested size`() {
        val source = ImageSize(4000, 3000)
        assertEquals(ImageSize(3000, 2250), resolveResizeTarget(source, source, ImageSize(3000, 2250)))
        // 4000x3001 scaled to 1000 is 750.25 pixels high
        val odd = ImageSize(4000, 3001)
        assertEquals(ImageSize(1000, 750), resolveResizeTarget(odd, odd, ImageSize(1000, 750)))
    }

    @Test
    fun `swaps the size of images rotated by exif`() {
        val target = resolveResizeTarget(
            decoded = ImageSize(3000, 4000),
            stored = ImageSize(4000, 3000),
            requested = ImageSize(2000, 1500)
        )
        assertEquals(ImageSize(1500, 2000), target)
    }

    @Test
    fun `never distorts the image`() {
        val source = ImageSize(4000, 2000)
        assertEquals(ImageSize(2000, 1000), resolveResizeTarget(source, null, ImageSize(1000, 1000)))
        assertEquals(ImageSize(1, 1), resolveResizeTarget(ImageSize(5000, 3), null, ImageSize(1, 0)))
    }

    @Test
    fun `crops with less pixels only if it can be sampled`() {
        val area = ImageSize(4000, 3000)
        assertEquals(ImageSize(1000, 750), getCropSamplingSize(area, ImageSize(1000, 750)))
        assertNull(getCropSamplingSize(area, ImageSize(2001, 1501)))
        assertNull(getCropSamplingSize(area, area))
        assertNull(getCropSamplingSize(ImageSize(0, 3000), ImageSize(100, 100)))
    }

    @Test
    fun `sampled crops cover the wanted size`() {
        val sampled = getCropSamplingSize(ImageSize(4000, 3000), ImageSize(1000, 1000))!!
        assertTrue(sampled.width >= 1000 && sampled.height >= 1000)
        assertEquals(ImageSize(1334, 1000), sampled)
    }

    @Test
    fun `wallpapers fill the height of the screen`() {
        assertEquals(ImageSize(1080, 2400), getWallpaperSize(ImageSize(1350, 3000), 2400))
        assertNull(getWallpaperSize(ImageSize(1350, 3000), 0))
        assertNull(getWallpaperSize(ImageSize(1350, 0), 2400))
    }

    @Test
    fun `widget images are limited`() {
        assertEquals(330, getWidgetImageSize(110, 40, 3f))
        assertEquals(512, getWidgetImageSize(110, 400, 3f))
        assertEquals(512, getWidgetImageSize(0, 0, 3f))
    }

    @Test
    fun `finds wrapped out of memory errors`() {
        assertTrue(OutOfMemoryError().isOutOfMemory())
        assertTrue(ExecutionException(RuntimeException(OutOfMemoryError())).isOutOfMemory())
        assertFalse(ExecutionException(RuntimeException()).isOutOfMemory())
    }
}
