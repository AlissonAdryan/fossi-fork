package org.fossify.gallery.helpers

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob

@OptIn(ExperimentalCoroutinesApi::class)
object GalleryDispatchers {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val ioMediaStore: CoroutineDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(DeviceTierProfile.batchIoParallelism)
    }

    // Serializes SQLite writes to eliminate writer-lock contention on slow eMMC storage
    val dbWrite: CoroutineDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(1)
    }

    val cpuCompute: CoroutineDispatcher by lazy {
        Dispatchers.Default.limitedParallelism((DeviceTierProfile.cpuCores - 1).coerceAtLeast(2))
    }
}
