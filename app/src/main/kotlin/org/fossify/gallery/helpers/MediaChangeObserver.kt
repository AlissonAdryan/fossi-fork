package org.fossify.gallery.helpers

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.provider.MediaStore.Images
import android.provider.MediaStore.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(FlowPreview::class)
class MediaChangeObserver(
    context: Context,
    private val onChanged: () -> Unit
) {
    private val appContext = context.applicationContext
    private val changeEvents = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private var collectorJob: Job? = null
    private var isRegistered = false

    private val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            changeEvents.tryEmit(Unit)
        }
    }

    fun register() {
        if (isRegistered) {
            return
        }
        isRegistered = true
        collectorJob = GalleryDispatchers.appScope.launch(GalleryDispatchers.ioMediaStore) {
            changeEvents
                .debounce(MEDIA_OBSERVER_DEBOUNCE_MS)
                .collect {
                    val result = MediaSyncEngine.syncIncremental(appContext)
                    if (result.changed) {
                        withContext(Dispatchers.Main) {
                            onChanged()
                        }
                    }
                }
        }
        try {
            val resolver = appContext.contentResolver
            resolver.registerContentObserver(Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            resolver.registerContentObserver(Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        } catch (_: Exception) {
        }
    }

    fun unregister() {
        if (!isRegistered) {
            return
        }
        isRegistered = false
        try {
            appContext.contentResolver.unregisterContentObserver(observer)
        } catch (_: Exception) {
        }
        collectorJob?.cancel()
        collectorJob = null
    }
}
