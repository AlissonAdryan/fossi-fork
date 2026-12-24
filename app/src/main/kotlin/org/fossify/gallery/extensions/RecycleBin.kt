// storages and their providers can fail in many ways, the files have to be kept in all of them
@file:Suppress("TooGenericExceptionCaught", "TooManyFunctions")

package org.fossify.gallery.extensions

import android.content.Context
import android.os.CancellationSignal
import android.os.FileUtils
import android.util.Log
import androidx.annotation.WorkerThread
import java.io.OutputStream
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getDoesFilePathExist
import org.fossify.commons.extensions.getFileInputStreamSync
import org.fossify.commons.extensions.getFileOutputStreamSync
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getItemSize
import org.fossify.commons.extensions.getMimeType
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.getPicturesDirectoryPath
import org.fossify.commons.extensions.getSomeDocumentFile
import org.fossify.commons.extensions.humanizePath
import org.fossify.commons.extensions.isInDownloadDir
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.commons.extensions.isRestrictedWithSAFSdk30
import org.fossify.commons.extensions.recycleBinPath
import org.fossify.commons.extensions.rescanPaths
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.gallery.R
import org.fossify.gallery.databases.GalleryDatabase
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.RECYCLE_BIN
import org.fossify.gallery.helpers.RecycleBinCleaner
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

private const val TAG = "RecycleBin"
private const val STAGING_FOLDER = "recycle_bin_staging"
private const val STALE_STAGING_AGE_MS = 24 * 60 * 60 * 1000L

private class StagedFile(val source: String, val file: File)

/**
 * Copies the files into the recycle bin, deleting the originals is up to the caller. Either all of the files get there
 * or none of them, so [callback] receiving false always means that the originals have to be kept.
 */
fun BaseSimpleActivity.movePathsInRecycleBin(paths: ArrayList<String>, callback: ((wasSuccess: Boolean) -> Unit)?) {
    ensureBackgroundThread {
        val wasSuccess = try {
            copyIntoRecycleBin(paths.distinct())
            true
        } catch (e: Exception) {
            showErrorToast(e)
            false
        }
        callback?.invoke(wasSuccess)
    }
}

@WorkerThread
private fun BaseSimpleActivity.copyIntoRecycleBin(paths: List<String>) {
    val stagingRoot = File(noBackupFilesDir, STAGING_FOLDER)
    deleteStaleStagingFolders(stagingRoot)

    // the bin is at the internal storage of the app, so files cannot be simply renamed into it. They are copied next to
    // it first, then renaming them into the bin cannot fail because of a full storage or a damaged file anymore.
    val stagingFolder = File(stagingRoot, UUID.randomUUID().toString())
    try {
        val stagedFiles = stageFiles(paths, stagingFolder)
        commitStagedFiles(stagedFiles)
    } finally {
        stagingFolder.deleteRecursively()
    }
}

private fun deleteStaleStagingFolders(stagingRoot: File) {
    // leftovers of a process killed while copying
    val oldestAllowed = System.currentTimeMillis() - STALE_STAGING_AGE_MS
    stagingRoot.listFiles()?.filter { it.lastModified() < oldestAllowed }?.forEach { it.deleteRecursively() }
}

private fun BaseSimpleActivity.stageFiles(paths: List<String>, stagingFolder: File): List<StagedFile> {
    if (!stagingFolder.mkdirs()) {
        throw IOException("Could not create $stagingFolder")
    }

    val stagedFiles = paths.mapIndexed { index, path -> StagedFile(path, File(stagingFolder, index.toString())) }
    val keepLastModified = config.keepLastModified
    val cancellationSignal = CancellationSignal()
    runBlocking {
        stagedFiles.forEach {
            launch(GalleryDispatchers.batchFiles) {
                try {
                    stageFile(it, keepLastModified, cancellationSignal)
                } catch (e: Exception) {
                    // there is no point in finishing the other files
                    cancellationSignal.cancel()
                    throw e
                }
            }
        }
    }
    return stagedFiles
}

private fun BaseSimpleActivity.stageFile(
    staged: StagedFile,
    keepLastModified: Boolean,
    cancellationSignal: CancellationSignal
) {
    val source = staged.source
    val copiedSize = getFileInputStreamSync(source)?.use { input ->
        FileOutputStream(staged.file).use { output ->
            FileUtils.copy(input, output, cancellationSignal, null, null)
        }
    } ?: throw IOException("Could not open $source")

    val sourceFile = File(source)
    val sourceSize = if (isPathOnOTG(source)) {
        getSomeDocumentFile(source)?.getItemSize(true) ?: 0L
    } else {
        sourceFile.length()
    }
    // the size is not available everywhere
    if ((sourceSize > 0L && sourceSize != copiedSize) || staged.file.length() != copiedSize) {
        throw IOException("Copying $source failed")
    }

    val lastModified = sourceFile.lastModified()
    if (keepLastModified && lastModified != 0L) {
        staged.file.setLastModified(lastModified)
    }
}

private fun BaseSimpleActivity.commitStagedFiles(
    stagedFiles: List<StagedFile>
) = synchronized(RecycleBinCleaner.binLock) {
    val movedFiles = ArrayList<File>(stagedFiles.size)
    try {
        stagedFiles.forEach {
            val target = File(recycleBinPath, it.source)
            target.parentFile?.mkdirs()
            if (!it.file.renameTo(target)) {
                throw IOException("Could not create $target")
            }
            movedFiles.add(target)
        }

        val deletedTimestamp = System.currentTimeMillis()
        GalleryDatabase.getInstance(applicationContext).runInTransaction {
            stagedFiles.forEach {
                mediaDB.updateDeleted("$RECYCLE_BIN${it.source}", deletedTimestamp, it.source)
            }
        }
    } catch (e: Exception) {
        movedFiles.forEach { it.delete() }
        throw e
    }
}

/**
 * Forgets the copies made by [movePathsInRecycleBin] because the original files were not deleted. The caller has to
 * make sure that all of the originals still exist and nothing is going to delete them anymore.
 */
@WorkerThread
fun Context.undoMovingIntoRecycleBin(paths: List<String>) = synchronized(RecycleBinCleaner.binLock) {
    GalleryDatabase.getInstance(applicationContext).runInTransaction {
        paths.forEach {
            mediaDB.updateDeleted(it, 0, "$RECYCLE_BIN$it")
        }
    }
    paths.forEach { File(recycleBinPath, it).delete() }
}

fun BaseSimpleActivity.restoreRecycleBinPath(path: String, callback: () -> Unit) {
    restoreRecycleBinPaths(arrayListOf(path), callback)
}

fun BaseSimpleActivity.restoreRecycleBinPaths(paths: ArrayList<String>, callback: () -> Unit) {
    ensureBackgroundThread {
        // the original file in the bin mapped to the restored one
        val restoredPaths = LinkedHashMap<String, String>(paths.size)
        var shownRestoringToPictures = false
        var isWaitingForPermission = false
        for (source in paths) {
            var destination = source.removePrefix(recycleBinPath)

            val destinationParent = destination.getParentPath()
            if (isRestrictedWithSAFSdk30(destinationParent) && !isInDownloadDir(destinationParent)) {
                // if the file is not writeable on SDK30+, change it to Pictures
                val picturesDirectory = getPicturesDirectoryPath(destination)
                destination = File(picturesDirectory, destination.getFilenameFromPath()).path
                if (!shownRestoringToPictures) {
                    toast(getString(R.string.restore_to_path, humanizePath(picturesDirectory)))
                    shownRestoringToPictures = true
                }
            }

            isWaitingForPermission = handleSAFDialog(destination) {} || handleSAFDialogSdk30(destination) {}
            if (isWaitingForPermission) {
                // the already restored files still have to be removed from the bin
                break
            }

            if (getDoesFilePathExist(destination)) {
                destination = getAlternativeFile(File(destination)).path
            }

            if (restoreFile(source, destination)) {
                restoredPaths[source] = destination
            }
        }

        finishRestoring(restoredPaths)
        if (!isWaitingForPermission) {
            runOnUiThread {
                callback()
            }
        }

        if (restoredPaths.isNotEmpty()) {
            val newPaths = ArrayList(restoredPaths.values)
            rescanPaths(newPaths) {
                fixDateTaken(newPaths, false)
            }
        }
    }
}

private fun BaseSimpleActivity.finishRestoring(restoredPaths: Map<String, String>) {
    if (restoredPaths.isEmpty()) {
        return
    }

    synchronized(RecycleBinCleaner.binLock) {
        try {
            GalleryDatabase.getInstance(applicationContext).runInTransaction {
                restoredPaths.forEach { (source, destination) ->
                    mediaDB.updateDeleted(destination, 0, "$RECYCLE_BIN${source.removePrefix(recycleBinPath)}")
                }
            }
        } catch (e: Exception) {
            // keep the files in the bin too, it still lists them
            showErrorToast(e)
            return
        }

        // nothing references these copies anymore, they would only take up space until emptying the whole bin
        restoredPaths.keys.filter { it.startsWith(recycleBinPath) }.forEach { File(it).delete() }
    }
}

private fun BaseSimpleActivity.restoreFile(source: String, destination: String): Boolean {
    val sourceFile = File(source)
    return try {
        val copiedSize = copyFileContents(source, destination)
        if (copiedSize != sourceFile.length()) {
            throw IOException("Restoring $source failed")
        }

        val lastModified = sourceFile.lastModified()
        if (config.keepLastModified && lastModified != 0L) {
            File(destination).setLastModified(lastModified)
        }
        true
    } catch (e: Exception) {
        Log.e(TAG, "Restoring a file failed", e)
        showErrorToast(e)
        // the destination did not exist before, do not leave an incomplete file there
        File(destination).delete()
        false
    }
}

/** Lets the kernel copy the data whenever possible, making sure that it gets stored before returning. */
@WorkerThread
@Throws(IOException::class)
fun BaseSimpleActivity.copyFileContents(
    source: String,
    destination: String,
    openOutput: (path: String) -> OutputStream? = { getFileOutputStreamSync(it, source.getMimeType()) }
): Long {
    val input = getFileInputStreamSync(source) ?: throw IOException("Could not open $source")
    return input.use {
        val output = openOutput(destination) ?: throw IOException("Could not create $destination")
        output.use {
            val size = FileUtils.copy(input, output)
            output.flush()
            (output as? FileOutputStream)?.fd?.sync()
            size
        }
    }
}
