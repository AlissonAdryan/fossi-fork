package org.fossify.gallery.jobs

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import org.fossify.gallery.helpers.RecycleBinCleaner
import java.util.concurrent.TimeUnit

class RecycleBinCleanupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        return try {
            if (RecycleBinCleaner.isEnabled(applicationContext)) {
                RecycleBinCleaner.purgeExpired(applicationContext)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "fossify_recycle_bin_cleanup"

        /** Makes the scheduled work match the settings, should not be called from the main thread. */
        fun updateSchedule(context: Context) {
            try {
                val workManager = WorkManager.getInstance(context.applicationContext)
                if (!RecycleBinCleaner.isEnabled(context)) {
                    workManager.cancelUniqueWork(WORK_NAME)
                    return
                }

                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<RecycleBinCleanupWorker>(1, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .build()
                workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            } catch (_: Exception) {
            }
        }
    }
}
