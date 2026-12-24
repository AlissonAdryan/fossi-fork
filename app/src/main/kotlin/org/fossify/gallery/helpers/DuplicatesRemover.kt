package org.fossify.gallery.helpers

import androidx.annotation.WorkerThread
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.deleteFiles
import org.fossify.commons.extensions.formatSize
import org.fossify.commons.extensions.isAccessibleWithSAFSdk30
import org.fossify.commons.extensions.needsStupidWritePermissions
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.models.FileDirItem
import org.fossify.gallery.R
import org.fossify.gallery.dialogs.DeleteWithRememberDialog
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.movePathsInRecycleBin
import org.fossify.gallery.models.DuplicateFile
import org.fossify.gallery.viewmodels.DuplicatesViewModel
import java.util.concurrent.atomic.AtomicBoolean

/** Deletes the selected duplicates, checking right before it that an identical file is going to stay. */
class DuplicatesRemover(
    private val activity: BaseSimpleActivity,
    private val viewModel: DuplicatesViewModel
) {
    private class Deletion(val allSelected: Set<String>, val useRecycleBin: Boolean, files: List<DuplicateFile>) {
        // the system limits how many files can be deleted by a single request, it also keeps the needed free space low
        val batches = ArrayDeque(files.chunked(BATCH_SIZE))
        var skippedCount = 0
    }

    fun askConfirmDelete() {
        val files = viewModel.getSelectedFiles()
        if (files.isEmpty()) {
            return
        }

        val canUseRecycleBin = activity.config.useRecycleBin && !activity.config.tempSkipRecycleBin
        val items = activity.resources.getQuantityString(
            org.fossify.commons.R.plurals.delete_items,
            files.size,
            files.size
        )
        val itemsAndSize = "$items (${files.sumOf { it.stamp.size }.formatSize()})"
        val question = if (canUseRecycleBin) {
            org.fossify.commons.R.string.move_to_recycle_bin_confirmation
        } else {
            org.fossify.commons.R.string.deletion_confirmation
        }

        // many files can be selected at once here, so the confirmation is never skipped
        DeleteWithRememberDialog(
            activity = activity,
            message = activity.getString(question, itemsAndSize),
            showSkipRecycleBinOption = canUseRecycleBin,
            showRememberOption = false
        ) { _, skipRecycleBin ->
            val selectedPaths = files.mapTo(HashSet()) { it.path }
            requestWritePermissions(files) {
                viewModel.setDeleting(true)
                ensureBackgroundThread {
                    deleteNextBatch(Deletion(selectedPaths, canUseRecycleBin && !skipRecycleBin, files))
                }
            }
        }
    }

    // everything has to be granted before touching the files, commons does not report denying it later
    private fun requestWritePermissions(files: List<DuplicateFile>, callback: () -> Unit) {
        val paths = files.map { it.path }
        val safPath = paths.firstOrNull { activity.needsStupidWritePermissions(it) } ?: paths.first()
        activity.handleSAFDialog(safPath) { isGranted ->
            if (isGranted) {
                val sdk30Path = paths.firstOrNull { activity.isAccessibleWithSAFSdk30(it) } ?: paths.first()
                activity.checkManageMediaOrHandleSAFDialogSdk30(sdk30Path) { isSdk30Granted ->
                    if (isSdk30Granted) {
                        callback()
                    }
                }
            }
        }
    }

    @WorkerThread
    private fun deleteNextBatch(deletion: Deletion) {
        val batch = deletion.batches.removeFirstOrNull()
        if (batch == null) {
            finish(deletion)
            return
        }

        val files = viewModel.filterSafeToDelete(batch, deletion.allSelected)
        deletion.skippedCount += batch.size - files.size
        when {
            files.isEmpty() -> deleteNextBatch(deletion)
            !deletion.useRecycleBin -> deleteOriginals(deletion, files)
            hasSpaceInRecycleBin(files) -> {
                activity.movePathsInRecycleBin(files.mapTo(ArrayList()) { it.path }) { wasSuccess ->
                    if (wasSuccess) {
                        deleteOriginals(deletion, files)
                    } else {
                        finish(deletion)
                    }
                }
            }

            else -> finish(deletion)
        }
    }

    private fun hasSpaceInRecycleBin(files: List<DuplicateFile>): Boolean {
        val requiredSpace = files.sumOf { it.stamp.size }
        val availableSpace = activity.filesDir.usableSpace
        val hasSpace = requiredSpace < availableSpace
        if (!hasSpace) {
            activity.toast(
                activity.getString(
                    org.fossify.commons.R.string.no_space,
                    requiredSpace.formatSize(),
                    availableSpace.formatSize()
                )
            )
        }
        return hasSpace
    }

    @WorkerThread
    private fun deleteOriginals(deletion: Deletion, files: List<DuplicateFile>) {
        if (activity.isDestroyed) {
            // the system could not ask for the permission anymore
            viewModel.finishDeleting(files, deletion.useRecycleBin, canUndo = true)
            finish(deletion)
            return
        }

        // moving big files into the bin can take long, make sure that nothing has changed since then
        val unchangedFiles = viewModel.filterSafeToDelete(files, deletion.allSelected)
        deletion.skippedCount += files.size - unchangedFiles.size
        val fileDirItems = unchangedFiles.map {
            FileDirItem(it.path, it.media.name, false, 0, it.stamp.size, it.media.modified, it.media.mediaStoreId)
        }

        // commons can report denying the same request repeatedly
        val isReported = AtomicBoolean()
        activity.deleteFiles(fileDirItems) { wasSuccess ->
            if (isReported.compareAndSet(false, true)) {
                ensureBackgroundThread {
                    val canUndo = !wasSuccess || unchangedFiles.isEmpty()
                    val deletedCount = viewModel.finishDeleting(files, deletion.useRecycleBin, canUndo)
                    if (deletedCount < unchangedFiles.size) {
                        // do not ask for the permission again if it was denied
                        activity.toast(org.fossify.commons.R.string.unknown_error_occurred)
                        finish(deletion)
                    } else {
                        deleteNextBatch(deletion)
                    }
                }
            }
        }
    }

    private fun finish(deletion: Deletion) {
        viewModel.setDeleting(false)
        if (deletion.skippedCount > 0) {
            activity.toast(R.string.changed_duplicates_skipped)
        }
    }

    private companion object {
        const val BATCH_SIZE = 1000
    }
}
