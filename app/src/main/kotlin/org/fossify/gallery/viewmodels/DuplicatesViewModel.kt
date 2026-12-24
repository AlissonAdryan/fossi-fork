package org.fossify.gallery.viewmodels

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.gallery.extensions.fileHashesDB
import org.fossify.gallery.extensions.mediaDB
import org.fossify.gallery.extensions.undoMovingIntoRecycleBin
import org.fossify.gallery.helpers.DeviceDuplicateStorage
import org.fossify.gallery.helpers.DuplicateSelection
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.MediaSyncEngine
import org.fossify.gallery.helpers.createDuplicateScanner
import org.fossify.gallery.helpers.loadDuplicateCandidates
import org.fossify.gallery.models.DuplicateFile
import org.fossify.gallery.models.DuplicateGroup
import org.fossify.gallery.models.DuplicateRow

@Suppress("TooManyFunctions")
class DuplicatesViewModel(application: Application) : AndroidViewModel(application) {
    private data class Content(
        val isScanning: Boolean = false,
        val checkedFiles: Int = 0,
        val totalFiles: Int = 0,
        val isDeleting: Boolean = false,
        val groups: List<DuplicateGroup> = emptyList(),
        val selected: Set<String> = emptySet()
    )

    data class UiState(
        val isScanning: Boolean = false,
        val checkedFiles: Int = 0,
        val totalFiles: Int = 0,
        val isDeleting: Boolean = false,
        val rows: List<DuplicateRow> = emptyList(),
        val copiesCount: Int = 0,
        val reclaimableSize: Long = 0L,
        val selectedCount: Int = 0,
        val selectedSize: Long = 0L
    )

    private val content = MutableStateFlow(Content(isScanning = true))
    private var scanJob: Job? = null

    val uiState: StateFlow<UiState> = content
        .map(::createUiState)
        .flowOn(GalleryDispatchers.cpuCompute)
        .stateIn(viewModelScope, SharingStarted.Eagerly, UiState(isScanning = true))

    init {
        startScan()
    }

    fun startScan() {
        if (scanJob?.isActive == true || content.value.isDeleting) {
            return
        }

        content.value = Content(isScanning = true)
        scanJob = viewModelScope.launch {
            try {
                scan()
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // whatever has been found until now is still valid
                Log.e(TAG, "Looking for duplicates failed", e)
            } finally {
                content.update { it.copy(isScanning = false) }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
    }

    private suspend fun scan() = withContext(GalleryDispatchers.cpuCompute) {
        val context = getApplication<Application>()
        MediaSyncEngine.syncIncremental(context)
        val candidates = withContext(GalleryDispatchers.duplicateScan) { context.loadDuplicateCandidates() }
        content.update { it.copy(totalFiles = candidates.sumOf { group -> group.size }) }

        var checkedFiles = 0
        var pendingGroups = ArrayList<DuplicateGroup>()
        var lastPublished = 0L

        fun publish() {
            content.update { current ->
                val groups = if (pendingGroups.isEmpty()) {
                    current.groups
                } else {
                    (current.groups + pendingGroups).sortedByDescending { it.reclaimableSize }
                }
                current.copy(checkedFiles = checkedFiles, groups = groups)
            }
            pendingGroups = ArrayList()
            lastPublished = SystemClock.elapsedRealtime()
        }

        try {
            context.createDuplicateScanner().scan(candidates).collect { update ->
                checkedFiles += update.checkedFiles
                pendingGroups.addAll(update.foundGroups)
                if (SystemClock.elapsedRealtime() - lastPublished >= PUBLISH_INTERVAL_MS) {
                    publish()
                }
            }
        } finally {
            publish()
        }

        withContext(GalleryDispatchers.dbWrite) {
            context.fileHashesDB.deleteOrphans()
        }
    }

    /** Returns false if the file has to be kept, because the other ones of its group are selected already. */
    fun toggleSelection(path: String): Boolean {
        val current = content.value
        val selected = DuplicateSelection.toggle(current.groups, current.selected, path) ?: return false
        content.update { it.copy(selected = selected) }
        return true
    }

    fun selectCopies() {
        content.update { it.copy(selected = DuplicateSelection.selectCopies(it.groups)) }
    }

    fun clearSelection() {
        content.update { it.copy(selected = emptySet()) }
    }

    fun getSelectedFiles(): List<DuplicateFile> {
        val current = content.value
        return current.groups.flatMap { group -> group.files.filter { it.path in current.selected } }
    }

    /** The files could be changed or deleted in the viewer or by another app. */
    fun removeMissingFiles() {
        val current = content.value
        if (current.isScanning || current.isDeleting || current.groups.isEmpty()) {
            return
        }

        viewModelScope.launch(GalleryDispatchers.duplicateScan) {
            val changedPaths = current.groups
                .flatMap { it.files }
                .filter { DeviceDuplicateStorage.getStamp(it.path) != it.stamp }
                .mapTo(HashSet()) { it.path }
            removeFiles(changedPaths)
        }
    }

    fun setDeleting(isDeleting: Boolean) {
        content.update { it.copy(isDeleting = isDeleting) }
    }

    /** Has to be used right before deleting, a file can only go if an identical one stays. */
    @WorkerThread
    fun filterSafeToDelete(files: List<DuplicateFile>, allSelected: Set<String>): List<DuplicateFile> {
        val paths = files.mapTo(HashSet()) { it.path }
        return DuplicateSelection
            .filterSafeToDelete(content.value.groups, allSelected, paths, DeviceDuplicateStorage::getStamp)
    }

    /**
     * Makes the database match what really happened to the [files], as the user can deny deleting them. Returns how
     * many of them are gone. [canUndo] tells that nothing is going to delete the remaining files anymore, their copies
     * in the bin are kept otherwise. An unneeded copy expires on its own, but losing the last one could not be fixed.
     */
    @WorkerThread
    fun finishDeleting(files: List<DuplicateFile>, wereMovedInBin: Boolean, canUndo: Boolean): Int {
        val context = getApplication<Application>()
        val (keptFiles, deletedFiles) = files.partition { DeviceDuplicateStorage.getStamp(it.path) != null }
        val deletedPaths = deletedFiles.map { it.path }
        try {
            if (!wereMovedInBin) {
                context.mediaDB.deleteMediaByPathsBatched(deletedPaths)
            } else if (keptFiles.isNotEmpty() && canUndo) {
                context.undoMovingIntoRecycleBin(keptFiles.map { it.path })
            } else if (keptFiles.isNotEmpty()) {
                // their rows belong to the copies in the bin now
                GalleryDispatchers.appScope.launch {
                    MediaSyncEngine.syncIncremental(context, forceFull = true)
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Log.e(TAG, "Updating the deleted files failed", e)
        }
        removeFiles(deletedPaths.toHashSet())
        return deletedFiles.size
    }

    private fun removeFiles(paths: Set<String>) {
        if (paths.isEmpty()) {
            return
        }

        content.update { current ->
            val groups = DuplicateSelection.removeFiles(current.groups, paths)
            current.copy(groups = groups, selected = DuplicateSelection.retainValid(groups, current.selected))
        }
    }

    private fun createUiState(content: Content): UiState {
        val rows = ArrayList<DuplicateRow>(content.groups.sumOf { it.files.size + 1 })
        var selectedCount = 0
        var selectedSize = 0L
        content.groups.forEach { group ->
            rows.add(DuplicateRow.Header(group))
            group.files.forEach { file ->
                val isSelected = file.path in content.selected
                rows.add(DuplicateRow.Item(file, isSelected))
                if (isSelected) {
                    selectedCount++
                    selectedSize += file.stamp.size
                }
            }
        }
        return UiState(
            isScanning = content.isScanning,
            checkedFiles = content.checkedFiles,
            totalFiles = content.totalFiles,
            isDeleting = content.isDeleting,
            rows = rows,
            copiesCount = content.groups.sumOf { it.files.size - 1 },
            reclaimableSize = content.groups.sumOf { it.reclaimableSize },
            selectedCount = selectedCount,
            selectedSize = selectedSize
        )
    }

    private companion object {
        const val TAG = "DuplicatesViewModel"
        const val PUBLISH_INTERVAL_MS = 250L
    }
}
