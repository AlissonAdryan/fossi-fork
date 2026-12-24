package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SignatureNonceStoreTest {

    @Before
    fun setUp() {
        SignatureNonceStore.clear()
    }

    @Test
    fun bumpsRevisionIndependentlyPerPath() {
        val pathA = "/storage/emulated/0/DCIM/Camera/IMG_1.jpg"
        val pathB = "/storage/emulated/0/DCIM/Camera/IMG_2.jpg"

        assertEquals(0, SignatureNonceStore.getRevision(pathA))
        assertEquals(0, SignatureNonceStore.getRevision(pathB))

        assertEquals(1, SignatureNonceStore.bump(pathA))
        assertEquals(2, SignatureNonceStore.bump(pathA))
        assertEquals(2, SignatureNonceStore.getRevision(pathA))
        assertEquals(0, SignatureNonceStore.getRevision(pathB))
    }
}
