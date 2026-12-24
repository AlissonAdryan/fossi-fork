package org.fossify.gallery.extensions

import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.bumptech.glide.request.transition.DrawableCrossFadeFactory
import com.bumptech.glide.request.transition.TransitionFactory
import java.util.concurrent.ConcurrentHashMap

private val crossFadeCache = ConcurrentHashMap<Int, DrawableTransitionOptions>()

/**
 * Cached cross fade transition option that disables fading when loading from disk/memory cache.
 */
fun getOptionalCrossFadeTransition(duration: Int): DrawableTransitionOptions {
    return crossFadeCache.getOrPut(duration) {
        val factory = DrawableCrossFadeFactory.Builder(duration).build()
        DrawableTransitionOptions.with(
            TransitionFactory { dataSource, isFirstResource ->
                if (dataSource == DataSource.RESOURCE_DISK_CACHE || dataSource == DataSource.MEMORY_CACHE) {
                    null
                } else {
                    factory.build(dataSource, isFirstResource)
                }
            }
        )
    }
}
