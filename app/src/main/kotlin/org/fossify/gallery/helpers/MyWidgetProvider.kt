package org.fossify.gallery.helpers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestOptions
import java.util.concurrent.ExecutionException
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.getFileSignature
import org.fossify.commons.extensions.setText
import org.fossify.commons.extensions.setVisibleIf
import org.fossify.gallery.R
import org.fossify.gallery.activities.MediaActivity
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.directoryDB
import org.fossify.gallery.extensions.getFolderNameFromPath
import org.fossify.gallery.extensions.widgetsDB
import org.fossify.gallery.models.Widget

private const val MAX_WIDGET_IMAGE_SIZE = 512

/** RemoteViews are sent through a binder transaction, the bitmap has to stay small no matter how big the widget is. */
fun getWidgetImageSize(widthDp: Int, heightDp: Int, density: Float): Int {
    val size = (max(widthDp, heightDp) * density).toInt()
    // some launchers do not report the size
    return if (size > 0) size.coerceAtMost(MAX_WIDGET_IMAGE_SIZE) else MAX_WIDGET_IMAGE_SIZE
}

class MyWidgetProvider : AppWidgetProvider() {
    companion object {
        private const val TAG = "MyWidgetProvider"
    }

    private fun setupAppOpenIntent(context: Context, views: RemoteViews, id: Int, widget: Widget) {
        val intent = Intent(context, MediaActivity::class.java).apply {
            putExtra(DIRECTORY, widget.folderPath)
        }

        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, widget.widgetId, intent, flags)
        views.setOnClickPendingIntent(id, pendingIntent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        runAsync(GalleryDispatchers.ioMediaStore) {
            context.widgetsDB.getWidgets().filter { appWidgetIds.contains(it.widgetId) }.forEach {
                updateWidget(context, appWidgetManager, it)
            }
        }
    }

    /** Keeps the process alive until [block] is done, else it could get killed right after leaving the receiver. */
    @Suppress("TooGenericExceptionCaught")
    private fun runAsync(dispatcher: CoroutineDispatcher, block: () -> Unit) {
        // it is null if the function was not called by the system
        val pendingResult: PendingResult? = goAsync()
        GalleryDispatchers.appScope.launch(dispatcher) {
            try {
                block()
            } catch (e: Exception) {
                Log.e(TAG, "Updating the widgets failed", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, widget: Widget) {
        val path = context.directoryDB.getDirectoryThumbnail(widget.folderPath) ?: return
        val config = context.config
        val views = RemoteViews(context.packageName, R.layout.widget).apply {
            applyColorFilter(R.id.widget_background, config.widgetBgColor)
            setVisibleIf(R.id.widget_folder_name, config.showWidgetFolderName)
            setTextColor(R.id.widget_folder_name, config.widgetTextColor)
            setText(R.id.widget_folder_name, context.getFolderNameFromPath(widget.folderPath))
        }
        setupAppOpenIntent(context, views, R.id.widget_holder, widget)

        val size = getImageSize(context, appWidgetManager, widget.widgetId)
        val requestManager = Glide.with(context.applicationContext)
        val target = requestManager
            .asBitmap()
            .load(path)
            .apply(getImageOptions(path, config.cropThumbnails))
            .submit(size, size)
        try {
            try {
                views.setImageViewBitmap(R.id.widget_imageview, target.get())
            } catch (e: ExecutionException) {
                // the widget still can open the folder without an image
                Log.w(TAG, "Loading the image of a widget failed", e)
            }
            appWidgetManager.updateAppWidget(widget.widgetId, views)
        } catch (e: RuntimeException) {
            // the launcher is not available or it rejected the views, the other widgets still can be updated
            Log.w(TAG, "Updating a widget failed", e)
        } finally {
            // the views were already sent to the launcher, let Glide reuse the bitmap
            requestManager.clear(target)
        }
    }

    private fun getImageOptions(path: String, cropThumbnails: Boolean): RequestOptions {
        val options = RequestOptions()
            .signature(path.getFileSignature())
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_RGB_565)
            .disallowHardwareConfig()

        return if (cropThumbnails) options.centerCrop() else options.fitCenter()
    }

    private fun getImageSize(context: Context, appWidgetManager: AppWidgetManager, widgetId: Int): Int {
        val density = context.resources.displayMetrics.density
        val options = appWidgetManager.getAppWidgetOptions(widgetId)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        return getWidgetImageSize(width, height, density)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        runAsync(GalleryDispatchers.dbWrite) {
            appWidgetIds.forEach {
                context.widgetsDB.deleteWidgetId(it)
            }
        }
    }
}
