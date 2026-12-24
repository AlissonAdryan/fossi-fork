package org.fossify.gallery.helpers

import android.app.ActivityManager
import android.content.Context

object DeviceTierProfile {
    enum class Tier {
        LOW_RAM_4GB,
        STANDARD,
        HIGH
    }

    private const val LOW_RAM_THRESHOLD_BYTES = 4_600_000_000L
    private const val STANDARD_RAM_THRESHOLD_BYTES = 6_600_000_000L
    private const val DEFAULT_CPU_CORES = 4
    private const val LOW_TIER_GLIDE_THREADS = 2
    private const val MAX_STANDARD_GLIDE_THREADS = 3
    private const val LOW_TIER_MAX_TILE_SIZE_PX = 2048
    private const val HIGH_TIER_MAX_TILE_SIZE_PX = 4096
    private const val LOW_TIER_BATCH_IO_PARALLELISM = 2
    private const val STANDARD_BATCH_IO_PARALLELISM = 3
    private const val LOW_TIER_MEMORY_CACHE_SCREENS = 1.2f
    private const val STANDARD_MEMORY_CACHE_SCREENS = 1.8f
    private const val LOW_TIER_BITMAP_POOL_SCREENS = 1.5f
    private const val STANDARD_BITMAP_POOL_SCREENS = 2.5f
    private const val BYTES_PER_MIB = 1024 * 1024
    private const val LOW_TIER_ARRAY_POOL_MIB = 2
    private const val STANDARD_ARRAY_POOL_MIB = 4

    @Volatile
    var tier: Tier = Tier.LOW_RAM_4GB
        private set

    @Volatile
    var totalRamBytes: Long = 0L
        private set

    @Volatile
    var cpuCores: Int = DEFAULT_CPU_CORES
        private set

    val isLowTier: Boolean
        get() = tier == Tier.LOW_RAM_4GB

    val glideSourceThreads: Int
        get() = if (isLowTier) {
            LOW_TIER_GLIDE_THREADS
        } else {
            minOf(MAX_STANDARD_GLIDE_THREADS, maxOf(LOW_TIER_GLIDE_THREADS, cpuCores / 2))
        }

    val maxTileSizePx: Int
        get() = if (isLowTier) LOW_TIER_MAX_TILE_SIZE_PX else HIGH_TIER_MAX_TILE_SIZE_PX

    val batchIoParallelism: Int
        get() = if (isLowTier) LOW_TIER_BATCH_IO_PARALLELISM else STANDARD_BATCH_IO_PARALLELISM

    val memoryCacheScreens: Float
        get() = if (isLowTier) LOW_TIER_MEMORY_CACHE_SCREENS else STANDARD_MEMORY_CACHE_SCREENS

    val bitmapPoolScreens: Float
        get() = if (isLowTier) LOW_TIER_BITMAP_POOL_SCREENS else STANDARD_BITMAP_POOL_SCREENS

    val arrayPoolSizeBytes: Int
        get() = (if (isLowTier) LOW_TIER_ARRAY_POOL_MIB else STANDARD_ARRAY_POOL_MIB) * BYTES_PER_MIB

    fun init(context: Context) {
        if (totalRamBytes != 0L) {
            return
        }
        synchronized(this) {
            if (totalRamBytes != 0L) {
                return
            }
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalMem = memInfo.totalMem
            val isLowRamDevice = am?.isLowRamDevice == true
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
            tier = when {
                isLowRamDevice || totalMem <= LOW_RAM_THRESHOLD_BYTES -> Tier.LOW_RAM_4GB
                totalMem <= STANDARD_RAM_THRESHOLD_BYTES -> Tier.STANDARD
                else -> Tier.HIGH
            }
            totalRamBytes = if (totalMem > 0L) totalMem else LOW_RAM_THRESHOLD_BYTES
        }
    }
}
