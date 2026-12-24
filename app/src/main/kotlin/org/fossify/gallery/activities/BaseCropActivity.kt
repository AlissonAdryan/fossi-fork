package org.fossify.gallery.activities

import android.graphics.Bitmap
import android.view.View
import androidx.core.graphics.scale
import androidx.core.view.isInvisible
import androidx.lifecycle.lifecycleScope
import com.canhub.cropper.CropImageView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.ImageSize
import org.fossify.gallery.helpers.getCropSamplingSize

abstract class BaseCropActivity : SimpleActivity() {
    private var bitmapCroppingJob: Job? = null

    abstract val cropImageView: CropImageView

    abstract fun onImageCropped(bitmap: Bitmap?, error: Exception?)

    private fun setCropProgressBarVisibility(visible: Boolean) {
        cropImageView
            .findViewById<View>(com.canhub.cropper.R.id.CropProgressBar)
            ?.isInvisible = visible.not()
    }

    /** Size of the selected area in the original image, as displayed. */
    protected fun getCropAreaSize(): ImageSize? {
        val rect = cropImageView.cropRect ?: return null
        return if (cropImageView.rotatedDegrees % HALF_TURN_DEGREES == 0) {
            ImageSize(rect.width(), rect.height())
        } else {
            ImageSize(rect.height(), rect.width())
        }
    }

    /**
     * @param outputSize computes the final size of the image from the size of the selected area. The file is decoded in
     * a lower resolution when possible, then the result is scaled to exactly this size. Null keeps the original one.
     */
    @Suppress("TooGenericExceptionCaught")
    protected fun cropImage(outputSize: (area: ImageSize) -> ImageSize? = { null }) {
        val area = getCropAreaSize()
        val wantedSize = area?.let(outputSize)
        val samplingSize = if (area != null && wantedSize != null) getCropSamplingSize(area, wantedSize) else null

        setCropProgressBarVisibility(true)
        bitmapCroppingJob?.cancel()
        bitmapCroppingJob = lifecycleScope.launch {
            var bitmap: Bitmap? = null
            var error: Exception? = null
            try {
                bitmap = withContext(GalleryDispatchers.cpuCompute) {
                    getCroppedBitmap(samplingSize, wantedSize)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e
            } catch (e: OutOfMemoryError) {
                error = Exception(e)
            } finally {
                // a newer job is already showing its own progress otherwise
                if (bitmapCroppingJob === coroutineContext[Job]) {
                    setCropProgressBarVisibility(false)
                }
            }
            onImageCropped(bitmap, error)
        }
    }

    private fun getCroppedBitmap(samplingSize: ImageSize?, wantedSize: ImageSize?): Bitmap? {
        val cropped = if (samplingSize == null) {
            cropImageView.getCroppedImage()
        } else {
            // the resizing options of the library do not filter the pixels, only let it decode less of them
            cropImageView.getCroppedImage(
                reqWidth = samplingSize.width,
                reqHeight = samplingSize.height,
                options = CropImageView.RequestSizeOptions.SAMPLING
            )
        }

        if (cropped == null || wantedSize == null) {
            return cropped
        }

        val scaled = cropped.scale(wantedSize.width, wantedSize.height)
        if (scaled !== cropped) {
            cropped.recycle()
        }
        return scaled
    }

    companion object {
        private const val HALF_TURN_DEGREES = 180
    }
}
