package org.fossify.gallery.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.fossify.gallery.jobs.MediaSyncWorker

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        MediaSyncWorker.enqueueBootSync(appContext)
        MediaSyncWorker.scheduleContentObserver(appContext)
    }
}
