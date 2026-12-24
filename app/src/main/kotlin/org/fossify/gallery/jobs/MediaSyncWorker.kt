package org.fossify.gallery.jobs

import android.app.job.JobScheduler
import android.content.Context
import android.provider.MediaStore.Images
import android.provider.MediaStore.Video
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.fossify.gallery.helpers.MediaSyncEngine
import java.util.concurrent.TimeUnit

class MediaSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            MediaSyncEngine.syncIncremental(applicationContext)
            if (inputData.getBoolean(KEY_RESCHEDULE_OBSERVER, false)) {
                scheduleContentObserver(applicationContext, replace = true)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME_OBSERVER = "fossify_media_content_observer"
        private const val WORK_NAME_BOOT_SYNC = "fossify_media_boot_sync"
        private const val KEY_RESCHEDULE_OBSERVER = "reschedule_observer"
        private const val LEGACY_JOB_ID = 1
        private const val CONTENT_UPDATE_DELAY_SEC = 2L
        private const val CONTENT_MAX_DELAY_SEC = 10L
        private const val BOOT_SYNC_DELAY_SEC = 5L

        fun cancelLegacyJob(context: Context) {
            try {
                context.getSystemService(JobScheduler::class.java)?.cancel(LEGACY_JOB_ID)
            } catch (_: Exception) {
            }
        }

        fun scheduleContentObserver(context: Context, replace: Boolean = false) {
            cancelLegacyJob(context)
            val constraints = Constraints.Builder()
                .addContentUriTrigger(Images.Media.EXTERNAL_CONTENT_URI, true)
                .addContentUriTrigger(Video.Media.EXTERNAL_CONTENT_URI, true)
                .setTriggerContentUpdateDelay(CONTENT_UPDATE_DELAY_SEC, TimeUnit.SECONDS)
                .setTriggerContentMaxDelay(CONTENT_MAX_DELAY_SEC, TimeUnit.SECONDS)
                .build()

            val request = OneTimeWorkRequestBuilder<MediaSyncWorker>()
                .setConstraints(constraints)
                .setInputData(androidx.work.workDataOf(KEY_RESCHEDULE_OBSERVER to true))
                .build()

            val policy = if (replace) {
                ExistingWorkPolicy.APPEND_OR_REPLACE
            } else {
                ExistingWorkPolicy.KEEP
            }
            try {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(WORK_NAME_OBSERVER, policy, request)
            } catch (_: Exception) {
            }
        }

        fun enqueueBootSync(context: Context) {
            cancelLegacyJob(context)
            val request = OneTimeWorkRequestBuilder<MediaSyncWorker>()
                .setInitialDelay(BOOT_SYNC_DELAY_SEC, TimeUnit.SECONDS)
                .build()
            try {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(WORK_NAME_BOOT_SYNC, ExistingWorkPolicy.KEEP, request)
            } catch (_: Exception) {
            }
        }
    }
}
