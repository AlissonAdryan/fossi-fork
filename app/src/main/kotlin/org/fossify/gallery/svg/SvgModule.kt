package org.fossify.gallery.svg

import android.content.Context
import android.graphics.Bitmap
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.Registry
import com.bumptech.glide.annotation.GlideModule
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.cache.MemorySizeCalculator
import com.bumptech.glide.load.engine.executor.GlideExecutor
import com.bumptech.glide.module.AppGlideModule
import com.bumptech.glide.request.RequestOptions
import org.fossify.gallery.glide.MediaStoreThumbnailModelLoader
import org.fossify.gallery.glide.MediaThumbnailModel
import org.fossify.gallery.helpers.DeviceTierProfile
import java.io.InputStream

@GlideModule
class SvgModule : AppGlideModule() {
    override fun applyOptions(context: Context, builder: GlideBuilder) {
        DeviceTierProfile.init(context)
        val calculator = MemorySizeCalculator.Builder(context)
            .setMemoryCacheScreens(DeviceTierProfile.memoryCacheScreens)
            .setBitmapPoolScreens(DeviceTierProfile.bitmapPoolScreens)
            .setArrayPoolSize(DeviceTierProfile.arrayPoolSizeBytes)
            .build()

        val sourceExecutor = GlideExecutor.newSourceBuilder()
            .setThreadCount(DeviceTierProfile.glideSourceThreads)
            .setName("glide-source")
            .build()

        val defaultFormat = if (DeviceTierProfile.isLowTier) {
            DecodeFormat.PREFER_RGB_565
        } else {
            DecodeFormat.PREFER_ARGB_8888
        }

        builder
            .setMemorySizeCalculator(calculator)
            .setSourceExecutor(sourceExecutor)
            .setDefaultRequestOptions(RequestOptions().format(defaultFormat))
    }

    override fun registerComponents(context: Context, glide: Glide, registry: Registry) {
        registry.prepend(
            MediaThumbnailModel::class.java,
            Bitmap::class.java,
            MediaStoreThumbnailModelLoader.Factory(context.applicationContext.contentResolver)
        )
        registry.append(
            InputStream::class.java,
            Bitmap::class.java,
            SvgBitmapDecoder(glide.bitmapPool)
        )
    }

    override fun isManifestParsingEnabled() = false
}
