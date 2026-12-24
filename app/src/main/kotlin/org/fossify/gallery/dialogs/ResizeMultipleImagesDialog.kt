package org.fossify.gallery.dialogs

import android.graphics.Point
import androidx.appcompat.app.AlertDialog
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.*
import org.fossify.gallery.R
import org.fossify.gallery.databinding.DialogResizeMultipleImagesBinding
import org.fossify.gallery.extensions.ensureWriteAccess
import org.fossify.gallery.extensions.rescanPathsAndUpdateLastModified
import org.fossify.gallery.extensions.resizeImage
import java.io.File
import kotlin.math.roundToInt
import org.fossify.gallery.extensions.showResizeError
import org.fossify.gallery.helpers.GalleryDispatchers

private const val DEFAULT_RESIZE_FACTOR = "75"

class ResizeMultipleImagesDialog(
    private val activity: BaseSimpleActivity,
    private val imagePaths: List<String>,
    private val imageSizes: List<Point>,
    private val callback: () -> Unit
) {

    private var dialog: AlertDialog? = null
    private var resizingJob: Job? = null
    private val binding = DialogResizeMultipleImagesBinding.inflate(activity.layoutInflater)
    private val progressView = binding.resizeProgress
    private val resizeFactorEditText = binding.resizeFactorEditText

    init {
        resizeFactorEditText.setText(DEFAULT_RESIZE_FACTOR)
        progressView.apply {
            max = imagePaths.size
            setIndicatorColor(activity.getProperPrimaryColor())
        }

        activity.getAlertDialogBuilder()
            .setPositiveButton(org.fossify.commons.R.string.ok, null)
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .apply {
                activity.setupDialogStuff(binding.root, this, R.string.resize_multiple_images) { alertDialog ->
                    dialog = alertDialog
                    alertDialog.showKeyboard(resizeFactorEditText)

                    val positiveButton = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                        cancelResizing()
                    }
                    alertDialog.setOnCancelListener {
                        resizingJob?.cancel()
                    }

                    positiveButton.setOnClickListener {
                        val resizeFactorText = resizeFactorEditText.text?.toString()
                        if (resizeFactorText.isNullOrEmpty() || resizeFactorText.toInt() !in 10..90) {
                            activity.toast(R.string.resize_factor_error)
                            return@setOnClickListener
                        }

                        val resizeFactor = resizeFactorText.toFloat().div(100)

                        alertDialog.setCanceledOnTouchOutside(false)
                        arrayOf(binding.resizeFactorInputLayout, positiveButton).forEach {
                            it.isEnabled = false
                            it.alpha = 0.6f
                        }
                        resizeImages(resizeFactor)
                    }
                }
            }
    }

    /** Lets the images that are just being resized finish, closing the dialog is up to the job if there is any. */
    private fun cancelResizing() {
        val job = resizingJob
        if (job == null) {
            dialog?.dismiss()
        } else {
            dialog?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = false
            job.cancel()
        }
    }

    private fun resizeImages(factor: Float) {
        progressView.show()
        activity.ensureWriteAccess(imagePaths.first().getParentPath()) {
            // the finished images have to be rescanned even if the activity gets closed
            resizingJob = GalleryDispatchers.appScope.launch {
                val resizedPaths = Collections.synchronizedMap(LinkedHashMap<String, Long>())
                try {
                    resizeAll(factor, resizedPaths)
                    showResult(imagePaths.size - resizedPaths.size)
                } finally {
                    withContext(NonCancellable) {
                        finishResizing(HashMap(resizedPaths))
                    }
                }
            }
        }
    }

    private suspend fun resizeAll(factor: Float, resizedPaths: MutableMap<String, Long>) = coroutineScope {
        val processedCount = AtomicInteger()
        imagePaths.forEachIndexed { index, path ->
            // only a few images are decoded at once, no matter how many got selected
            launch(GalleryDispatchers.batchFiles) {
                val size = imageSizes[index]
                val newSize = Point((size.x * factor).roundToInt(), (size.y * factor).roundToInt())
                val lastModified = File(path).lastModified()
                try {
                    activity.resizeImage(path, path, newSize)
                    resizedPaths[path] = lastModified
                } catch (e: OutOfMemoryError) {
                    activity.toast(org.fossify.commons.R.string.out_of_memory_error)
                } catch (e: Exception) {
                    activity.showResizeError(e)
                }

                val processed = processedCount.incrementAndGet()
                withContext(Dispatchers.Main) {
                    progressView.progress = max(progressView.progress, processed)
                }
            }
        }
    }

    private fun showResult(failureCount: Int) {
        if (failureCount > 0) {
            activity.toast(
                activity.resources.getQuantityString(R.plurals.failed_to_resize_images, failureCount, failureCount)
            )
        } else {
            activity.toast(R.string.images_resized_successfully)
        }
    }

    private fun finishResizing(resizedPaths: Map<String, Long>) {
        activity.rescanPathsAndUpdateLastModified(ArrayList(resizedPaths.keys), resizedPaths) {
            activity.runOnUiThread {
                if (!activity.isDestroyed) {
                    dialog?.dismiss()
                    callback.invoke()
                }
            }
        }
    }
}
