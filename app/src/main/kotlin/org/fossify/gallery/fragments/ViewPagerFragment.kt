package org.fossify.gallery.fragments

import android.content.Context
import android.graphics.Point
import android.provider.MediaStore
import android.provider.MediaStore.Files
import android.provider.MediaStore.Images
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.exifinterface.media.ExifInterface
import androidx.fragment.app.Fragment
import androidx.viewpager2.widget.ViewPager2
import com.awxkee.jxlcoder.JxlCoder
import org.fossify.commons.extensions.formatAsResolution
import org.fossify.commons.extensions.formatDate
import org.fossify.commons.extensions.formatSize
import org.fossify.commons.extensions.getDoesFilePathExist
import org.fossify.commons.extensions.getExifCameraModel
import org.fossify.commons.extensions.getExifDateTaken
import org.fossify.commons.extensions.getExifProperties
import org.fossify.commons.extensions.getLongValue
import org.fossify.commons.extensions.getOTGPublicPath
import org.fossify.commons.extensions.getResolution
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.gallery.extensions.config
import org.fossify.gallery.helpers.EXT_CAMERA_MODEL
import org.fossify.gallery.helpers.EXT_DATE_TAKEN
import org.fossify.gallery.helpers.EXT_EXIF_PROPERTIES
import org.fossify.gallery.helpers.EXT_GPS
import org.fossify.gallery.helpers.EXT_LAST_MODIFIED
import org.fossify.gallery.helpers.EXT_NAME
import org.fossify.gallery.helpers.EXT_PATH
import org.fossify.gallery.helpers.EXT_RESOLUTION
import org.fossify.gallery.helpers.EXT_SIZE
import org.fossify.gallery.helpers.JxlHeaderReader
import org.fossify.gallery.helpers.MAX_CLOSE_DOWN_GESTURE_DURATION
import org.fossify.gallery.models.Medium
import java.io.File
import kotlin.math.abs

@Suppress("TooManyFunctions")
abstract class ViewPagerFragment : Fragment() {
    companion object {
        private const val CLOSE_DOWN_THRESHOLD = 100f
        private const val MS_PER_SECOND = 1000L
    }

    var listener: FragmentListener? = null

    private var mTouchDownTime = 0L
    private var mTouchDownX = 0f
    private var mTouchDownY = 0f
    private var mCloseDownThreshold = CLOSE_DOWN_THRESHOLD
    private var mIgnoreCloseDown = false

    abstract fun fullscreenToggled(isFullscreen: Boolean)

    override fun onAttach(context: Context) {
        super.onAttach(context)
        if (listener == null && context is FragmentListener) {
            listener = context
        }
    }

    protected fun findSwipeContainer(container: ViewGroup?): ViewGroup? {
        var current = container?.parent
        while (current != null) {
            if (current is ViewPager2) {
                return current
            }
            current = current.parent
        }
        return container
    }

    interface FragmentListener {
        fun fragmentClicked()

        fun videoEnded(): Boolean

        fun goToPrevItem()

        fun goToNextItem()

        fun launchViewVideoIntent(path: String)

        fun isSlideShowActive(): Boolean

        fun isFullScreen(): Boolean
    }

    fun getMediumExtendedDetails(medium: Medium): String {
        val context = context ?: return ""
        val file = File(medium.path)
        if (!context.getDoesFilePathExist(file.absolutePath)) {
            return ""
        }
        val exif = try {
            ExifInterface(medium.path)
        } catch (_: Exception) {
            return ""
        }
        val details = StringBuilder()
        val flags = context.config.extendedDetails
        appendBasicDetails(details, flags, medium, file)
        appendExifDetails(details, flags, context, exif)
        return details.toString().trim()
    }

    private fun appendBasicDetails(
        details: StringBuilder,
        flags: Int,
        medium: Medium,
        file: File
    ) {
        if (flags and EXT_NAME != 0 && medium.name.isNotEmpty()) {
            details.appendLine(medium.name)
        }
        val path = "${file.parent.orEmpty().trimEnd('/')}/"
        if (flags and EXT_PATH != 0 && path.isNotEmpty()) {
            details.appendLine(path)
        }
        if (flags and EXT_SIZE != 0) {
            file.length().formatSize().takeIf { it.isNotEmpty() }?.let { details.appendLine(it) }
        }
        if (flags and EXT_RESOLUTION != 0) {
            getResolution(medium, file)?.takeIf { it.isNotEmpty() }?.let { details.appendLine(it) }
        }
        if (flags and EXT_LAST_MODIFIED != 0) {
            getFileLastModified(file).takeIf { it.isNotEmpty() }?.let { details.appendLine(it) }
        }
    }

    private fun appendExifDetails(
        details: StringBuilder,
        flags: Int,
        context: Context,
        exif: ExifInterface
    ) {
        if (flags and EXT_DATE_TAKEN != 0) {
            exif.getExifDateTaken(context).takeIf { it.isNotEmpty() }?.let { details.appendLine(it) }
        }
        if (flags and EXT_CAMERA_MODEL != 0) {
            exif.getExifCameraModel().takeIf { it.isNotEmpty() }?.let { details.appendLine(it) }
        }
        if (flags and EXT_EXIF_PROPERTIES != 0) {
            exif.getExifProperties().takeIf { it.isNotEmpty() }?.let { details.appendLine(it) }
        }
        if (flags and EXT_GPS != 0) {
            getLatLonAltitude(exif).takeIf { it.isNotEmpty() }?.let { details.appendLine(it) }
        }
    }

    fun getPathToLoad(medium: Medium): String {
        val context = context ?: return medium.path
        return if (context.isPathOnOTG(medium.path)) {
            medium.path.getOTGPublicPath(context)
        } else {
            medium.path
        }
    }

    private fun getResolution(medium: Medium, file: File): String? {
        if (medium.name.endsWith(".jxl", ignoreCase = true)) {
            val resolution = try {
                JxlHeaderReader.readHeaderBytes(file)?.let { JxlCoder.getSize(it) }
            } catch (_: Throwable) {
                null
            }
            return resolution?.let { Point(it.width, it.height).formatAsResolution() }
        }
        return context?.getResolution(file.absolutePath)?.formatAsResolution()
    }

    private fun getFileLastModified(file: File): String {
        val context = context ?: return ""
        val projection = arrayOf(Images.Media.DATE_MODIFIED)
        val uri = Files.getContentUri("external")
        val selection = "${MediaStore.MediaColumns.DATA} = ?"
        val selectionArgs = arrayOf(file.absolutePath)
        val cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
        cursor?.use {
            return if (cursor.moveToFirst()) {
                val dateModified = cursor.getLongValue(Images.Media.DATE_MODIFIED) * MS_PER_SECOND
                dateModified.formatDate(context)
            } else {
                file.lastModified().formatDate(context)
            }
        }
        return ""
    }

    @Suppress("DEPRECATION")
    private fun getLatLonAltitude(exif: ExifInterface): String {
        var result = ""
        val latLon = FloatArray(2)
        if (exif.getLatLong(latLon)) {
            result = "${latLon[0]},  ${latLon[1]}"
        }
        val altitude = exif.getAltitude(0.0)
        if (altitude != 0.0) {
            result += ",  ${altitude}m"
        }
        return result.trimStart(',').trim()
    }

    @Suppress("DEPRECATION")
    protected fun handleEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mTouchDownTime = System.currentTimeMillis()
                mTouchDownX = event.rawX
                mTouchDownY = event.rawY
            }

            MotionEvent.ACTION_POINTER_DOWN -> mIgnoreCloseDown = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val diffX = mTouchDownX - event.rawX
                val diffY = mTouchDownY - event.rawY
                val downGestureDuration = System.currentTimeMillis() - mTouchDownTime
                val isCloseDown = !mIgnoreCloseDown &&
                    abs(diffY) > abs(diffX) &&
                    diffY < -mCloseDownThreshold &&
                    downGestureDuration < MAX_CLOSE_DOWN_GESTURE_DURATION
                if (isCloseDown && context?.config?.allowDownGesture == true) {
                    activity?.finish()
                    activity?.overridePendingTransition(0, org.fossify.commons.R.anim.slide_down)
                }
                mIgnoreCloseDown = false
            }
        }
    }
}
