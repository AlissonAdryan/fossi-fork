package org.fossify.gallery.helpers

import org.fossify.gallery.models.DuplicateFile
import org.fossify.gallery.models.DuplicateGroup
import org.fossify.gallery.models.FileStamp

/** Rules making sure that at least one file of every group is always kept. */
object DuplicateSelection {
    private const val CAMERA_FOLDER = "/DCIM/"

    val bestToKeepFirst: Comparator<DuplicateFile> = compareByDescending<DuplicateFile> { it.media.isFavorite }
        .thenByDescending { it.path.contains(CAMERA_FOLDER, ignoreCase = true) }
        .thenBy { it.stamp.modified }
        .thenBy { it.path.length }
        .thenBy { it.path }

    /** Returns null if the file cannot be selected, because it is the last one left in its group. */
    fun toggle(groups: List<DuplicateGroup>, selected: Set<String>, path: String): Set<String>? {
        if (path in selected) {
            return selected - path
        }

        val group = groups.firstOrNull { group -> group.files.any { it.path == path } } ?: return selected
        val canSelect = group.files.any { it.path != path && it.path !in selected }
        return if (canSelect) selected + path else null
    }

    fun selectCopies(groups: List<DuplicateGroup>): Set<String> {
        return groups.flatMapTo(HashSet()) { group -> group.files.drop(1).map { it.path } }
    }

    /**
     * Returns the files at [paths] which are still the same as when they were compared. A whole group is left out if
     * none of its files to be kept is, those are the ones missing from [selected].
     */
    fun filterSafeToDelete(
        groups: List<DuplicateGroup>,
        selected: Set<String>,
        paths: Set<String>,
        getStamp: (path: String) -> FileStamp?
    ): List<DuplicateFile> {
        return groups.flatMap { group ->
            val toDelete = group.files.filter { it.path in paths }
            val toKeep = group.files.filter { it.path !in selected && it.path !in paths }
            if (toDelete.isNotEmpty() && toKeep.any { getStamp(it.path) == it.stamp }) {
                toDelete.filter { getStamp(it.path) == it.stamp }
            } else {
                emptyList()
            }
        }
    }

    /** Groups left with a single file do not contain duplicates anymore. */
    fun removeFiles(groups: List<DuplicateGroup>, paths: Set<String>): List<DuplicateGroup> {
        if (paths.isEmpty()) {
            return groups
        }

        return groups.mapNotNull { group ->
            val remaining = group.files.filter { it.path !in paths }
            when {
                remaining.size == group.files.size -> group
                remaining.size > 1 -> group.copy(files = remaining)
                else -> null
            }
        }
    }

    /** Forgets files which are gone, and the selection of whole groups if only selected files are left there. */
    fun retainValid(groups: List<DuplicateGroup>, selected: Set<String>): Set<String> {
        if (selected.isEmpty()) {
            return selected
        }

        return groups.flatMapTo(HashSet()) { group ->
            val selectedInGroup = group.files.filter { it.path in selected }.map { it.path }
            if (selectedInGroup.size < group.files.size) selectedInGroup else emptyList()
        }
    }
}
