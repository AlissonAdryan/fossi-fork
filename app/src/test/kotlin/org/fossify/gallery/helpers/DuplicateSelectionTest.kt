package org.fossify.gallery.helpers

import org.fossify.gallery.models.DuplicateCandidate
import org.fossify.gallery.models.DuplicateFile
import org.fossify.gallery.models.DuplicateGroup
import org.fossify.gallery.models.FileStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DuplicateSelectionTest {
    private fun file(path: String, modified: Long = 0L, isFavorite: Boolean = false) = DuplicateFile(
        media = DuplicateCandidate(path, "", path, modified, 10L, TYPE_IMAGES, isFavorite, 0L),
        stamp = FileStamp(10L, modified, 0L, 0L, path.hashCode().toLong())
    )

    private fun group(vararg paths: String) = DuplicateGroup(paths.first(), paths.map { file(it) })

    private val groups = listOf(group("a", "b", "c"), group("d", "e"))

    private fun stampsWithout(vararg changed: String): (String) -> FileStamp? = { path ->
        if (path in changed) null else file(path).stamp
    }

    @Test
    fun bestFileToKeepComesFirst() {
        val favorite = file("/storage/Download/favorite.jpg", modified = 9L, isFavorite = true)
        val camera = file("/storage/DCIM/Camera/camera.jpg", modified = 8L)
        val oldest = file("/storage/Download/oldest.jpg", modified = 1L)
        val shorter = file("/storage/a.jpg", modified = 5L)
        val longer = file("/storage/a (1).jpg", modified = 5L)
        val expected = listOf(favorite, camera, oldest, shorter, longer)
        assertEquals(expected, expected.reversed().sortedWith(DuplicateSelection.bestToKeepFirst))
    }

    @Test
    fun lastFileOfAGroupCannotBeSelected() {
        val selected = DuplicateSelection.toggle(groups, setOf("d"), "a")!!
        assertEquals(setOf("a", "d"), selected)
        assertNull(DuplicateSelection.toggle(groups, selected, "e"))
        assertEquals(setOf("a"), DuplicateSelection.toggle(groups, selected, "d"))
        assertEquals(selected, DuplicateSelection.toggle(groups, selected, "unknown"))
    }

    @Test
    fun selectingCopiesKeepsTheFirstFiles() {
        assertEquals(setOf("b", "c", "e"), DuplicateSelection.selectCopies(groups))
    }

    @Test
    fun changedCopiesAreNotDeleted() {
        val selected = setOf("b", "c", "e")
        val safe = DuplicateSelection.filterSafeToDelete(groups, selected, selected, stampsWithout("b"))
        assertEquals(listOf("c", "e"), safe.map { it.path })
    }

    @Test
    fun nothingIsDeletedWithoutAnUnchangedFileToKeep() {
        val selected = setOf("b", "c", "e")
        val safe = DuplicateSelection.filterSafeToDelete(groups, selected, selected, stampsWithout("a"))
        assertEquals(listOf("e"), safe.map { it.path })

        val everything = setOf("a", "b", "c", "d", "e")
        val none = DuplicateSelection.filterSafeToDelete(groups, everything, everything, stampsWithout())
        assertEquals(emptyList<DuplicateFile>(), none)
    }

    @Test
    fun filesOfALaterBatchDoNotCountAsKept() {
        val selected = setOf("a", "b", "c")
        val safe = DuplicateSelection.filterSafeToDelete(groups, selected, setOf("a"), stampsWithout())
        assertEquals(emptyList<DuplicateFile>(), safe)
    }

    @Test
    fun groupsWithASingleFileDisappear() {
        val remaining = DuplicateSelection.removeFiles(groups, setOf("a", "d"))
        assertEquals(listOf(listOf("b", "c")), remaining.map { group -> group.files.map { it.path } })
        assertEquals(groups, DuplicateSelection.removeFiles(groups, emptySet()))
    }

    @Test
    fun completelySelectedGroupsGetDeselected() {
        // the only file which was not selected got deleted outside of the app
        val remaining = DuplicateSelection.removeFiles(groups, setOf("a"))
        assertEquals(setOf("e"), DuplicateSelection.retainValid(remaining, setOf("b", "c", "e")))
        assertEquals(setOf("b"), DuplicateSelection.retainValid(remaining, setOf("a", "b")))
    }
}
