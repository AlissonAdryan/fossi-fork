package org.fossify.gallery.glide

import android.content.ContentResolver
import android.content.ContentUris
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.MediaStore
import android.util.Size
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.signature.ObjectKey
import org.fossify.gallery.helpers.TYPE_IMAGES
import org.fossify.gallery.helpers.TYPE_VIDEOS
import java.io.IOException

data class MediaThumbnailModel(
    val mediaStoreId: Long,
    val path: String,
    val type: Int
)

class MediaStoreThumbnailModelLoader(
    private val contentResolver: ContentResolver
) : ModelLoader<MediaThumbnailModel, Bitmap> {

    override fun handles(model: MediaThumbnailModel): Boolean {
        return model.mediaStoreId > 0L && (model.type == TYPE_IMAGES || model.type == TYPE_VIDEOS)
    }

    override fun buildLoadData(
        model: MediaThumbnailModel,
        width: Int,
        height: Int,
        options: Options
    ): ModelLoader.LoadData<Bitmap> {
        val key = ObjectKey("ms-tmb-${model.mediaStoreId}-${model.type}")
        val fetcher = MediaStoreThumbnailFetcher(contentResolver, model, width, height)
        return ModelLoader.LoadData(key, fetcher)
    }

    class Factory(private val contentResolver: ContentResolver) : ModelLoaderFactory<MediaThumbnailModel, Bitmap> {
        override fun build(multiFactory: MultiModelLoaderFactory): ModelLoader<MediaThumbnailModel, Bitmap> {
            return MediaStoreThumbnailModelLoader(contentResolver)
        }

        override fun teardown() = Unit
    }

    private class MediaStoreThumbnailFetcher(
        private val contentResolver: ContentResolver,
        private val model: MediaThumbnailModel,
        private val width: Int,
        private val height: Int
    ) : DataFetcher<Bitmap> {

        private val cancellationSignal = CancellationSignal()

        override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in Bitmap>) {
            val baseUri = if (model.type == TYPE_VIDEOS) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val uri = ContentUris.withAppendedId(baseUri, model.mediaStoreId)
            val reqW = width.coerceIn(MIN_TMB_SIZE_PX, MAX_TMB_SIZE_PX)
            val reqH = height.coerceIn(MIN_TMB_SIZE_PX, MAX_TMB_SIZE_PX)
            try {
                val bitmap = contentResolver.loadThumbnail(uri, Size(reqW, reqH), cancellationSignal)
                val readyBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
                    val soft = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                    bitmap.recycle()
                    soft ?: throw IOException("Failed to copy hardware thumbnail bitmap")
                } else {
                    bitmap
                }
                callback.onDataReady(readyBitmap)
            } catch (e: IOException) {
                callback.onLoadFailed(e)
            } catch (e: SecurityException) {
                callback.onLoadFailed(e)
            } catch (e: OperationCanceledException) {
                callback.onLoadFailed(e)
            } catch (e: IllegalArgumentException) {
                callback.onLoadFailed(e)
            } catch (e: IllegalStateException) {
                callback.onLoadFailed(e)
            }
        }

        override fun cleanup() = Unit

        override fun cancel() {
            cancellationSignal.cancel()
        }

        override fun getDataClass(): Class<Bitmap> = Bitmap::class.java

        override fun getDataSource(): DataSource = DataSource.LOCAL
    }

    companion object {
        private const val MIN_TMB_SIZE_PX = 128
        private const val MAX_TMB_SIZE_PX = 512
    }
}
