package org.fossify.gallery.helpers

import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
object GalleryDispatchers {
    private const val BATCH_FILES_PARALLELISM = 2
    private const val IDLE_THREAD_KEEP_ALIVE_SEC = 10L

    // a real background priority would restrict the threads to a small part of the CPU time
    private const val BELOW_FOREGROUND_PRIORITY =
        Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val ioMediaStore: CoroutineDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(DeviceTierProfile.batchIoParallelism)
    }

    // Serializes SQLite writes to eliminate writer-lock contention on slow eMMC storage
    val dbWrite: CoroutineDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(1)
    }

    // Long running copying and encoding of many files, kept apart so that it cannot block the scanning of the media
    val batchFiles: CoroutineDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(BATCH_FILES_PARALLELISM)
    }

    // Hashing can take minutes, it uses its own threads which let the UI and the thumbnails go first
    val duplicateScan: CoroutineDispatcher by lazy {
        val threadCount = DeviceTierProfile.batchIoParallelism
        ThreadPoolExecutor(
            threadCount,
            threadCount,
            IDLE_THREAD_KEEP_ALIVE_SEC,
            TimeUnit.SECONDS,
            LinkedBlockingQueue()
        ) { task ->
            Thread({
                Process.setThreadPriority(BELOW_FOREGROUND_PRIORITY)
                task.run()
            }, "duplicate-scan")
        }.apply {
            allowCoreThreadTimeOut(true)
        }.asCoroutineDispatcher()
    }

    val cpuCompute: CoroutineDispatcher by lazy {
        Dispatchers.Default.limitedParallelism((DeviceTierProfile.cpuCores - 1).coerceAtLeast(2))
    }
}
