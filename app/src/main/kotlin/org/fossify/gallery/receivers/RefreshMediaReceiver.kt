package org.fossify.gallery.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import org.fossify.commons.helpers.REFRESH_PATH
import org.fossify.gallery.extensions.addPathToDBSync
import org.fossify.gallery.helpers.GalleryDispatchers

class RefreshMediaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val path = intent.getStringExtra(REFRESH_PATH) ?: return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        GalleryDispatchers.appScope.launch(GalleryDispatchers.ioMediaStore) {
            try {
                appContext.addPathToDBSync(path)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
