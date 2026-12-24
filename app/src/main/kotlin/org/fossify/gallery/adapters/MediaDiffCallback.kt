package org.fossify.gallery.adapters

import androidx.recyclerview.widget.DiffUtil
import org.fossify.gallery.models.Directory
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection

const val PAYLOAD_FAVORITE = "payload_favorite"
const val PAYLOAD_SELECTION = "payload_selection"

class MediaDiffCallback(
    private val oldList: List<ThumbnailItem>,
    private val newList: List<ThumbnailItem>
) : DiffUtil.Callback() {

    override fun getOldListSize(): Int = oldList.size

    override fun getNewListSize(): Int = newList.size

    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        val oldItem = oldList[oldItemPosition]
        val newItem = newList[newItemPosition]
        return when {
            oldItem is Medium && newItem is Medium -> oldItem.path == newItem.path
            oldItem is ThumbnailSection && newItem is ThumbnailSection -> oldItem.title == newItem.title
            else -> false
        }
    }

    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        val oldItem = oldList[oldItemPosition]
        val newItem = newList[newItemPosition]
        return when {
            oldItem is Medium && newItem is Medium -> {
                oldItem.name == newItem.name &&
                    oldItem.modified == newItem.modified &&
                    oldItem.size == newItem.size &&
                    oldItem.isFavorite == newItem.isFavorite &&
                    oldItem.videoDuration == newItem.videoDuration &&
                    oldItem.type == newItem.type &&
                    oldItem.gridPosition == newItem.gridPosition
            }
            oldItem is ThumbnailSection && newItem is ThumbnailSection -> oldItem.title == newItem.title
            else -> false
        }
    }

    override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any? {
        val oldItem = oldList[oldItemPosition]
        val newItem = newList[newItemPosition]
        if (oldItem is Medium && newItem is Medium) {
            val onlyFavoriteChanged = oldItem.name == newItem.name &&
                oldItem.modified == newItem.modified &&
                oldItem.size == newItem.size &&
                oldItem.videoDuration == newItem.videoDuration &&
                oldItem.type == newItem.type &&
                oldItem.gridPosition == newItem.gridPosition &&
                oldItem.isFavorite != newItem.isFavorite
            if (onlyFavoriteChanged) {
                return PAYLOAD_FAVORITE
            }
        }
        return null
    }
}

object ThumbnailItemDiffCallback : DiffUtil.ItemCallback<ThumbnailItem>() {
    override fun areItemsTheSame(oldItem: ThumbnailItem, newItem: ThumbnailItem): Boolean {
        return when {
            oldItem is Medium && newItem is Medium -> oldItem.path == newItem.path
            oldItem is ThumbnailSection && newItem is ThumbnailSection -> oldItem.title == newItem.title
            else -> false
        }
    }

    override fun areContentsTheSame(oldItem: ThumbnailItem, newItem: ThumbnailItem): Boolean {
        return when {
            oldItem is Medium && newItem is Medium -> {
                oldItem.name == newItem.name &&
                    oldItem.modified == newItem.modified &&
                    oldItem.size == newItem.size &&
                    oldItem.isFavorite == newItem.isFavorite &&
                    oldItem.videoDuration == newItem.videoDuration &&
                    oldItem.type == newItem.type
            }
            oldItem is ThumbnailSection && newItem is ThumbnailSection -> oldItem.title == newItem.title
            else -> false
        }
    }

    override fun getChangePayload(oldItem: ThumbnailItem, newItem: ThumbnailItem): Any? {
        if (oldItem is Medium && newItem is Medium) {
            val onlyFavoriteChanged = oldItem.name == newItem.name &&
                oldItem.modified == newItem.modified &&
                oldItem.size == newItem.size &&
                oldItem.videoDuration == newItem.videoDuration &&
                oldItem.type == newItem.type &&
                oldItem.isFavorite != newItem.isFavorite
            if (onlyFavoriteChanged) {
                return PAYLOAD_FAVORITE
            }
        }
        return null
    }
}

class DirectoryDiffCallback(
    private val oldList: List<Directory>,
    private val newList: List<Directory>
) : DiffUtil.Callback() {

    override fun getOldListSize(): Int = oldList.size

    override fun getNewListSize(): Int = newList.size

    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        return oldList[oldItemPosition].path == newList[newItemPosition].path
    }

    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        val oldDir = oldList[oldItemPosition]
        val newDir = newList[newItemPosition]
        return oldDir.tmb == newDir.tmb &&
            oldDir.name == newDir.name &&
            oldDir.mediaCnt == newDir.mediaCnt &&
            oldDir.modified == newDir.modified &&
            oldDir.size == newDir.size &&
            oldDir.location == newDir.location &&
            oldDir.types == newDir.types &&
            oldDir.subfoldersCount == newDir.subfoldersCount &&
            oldDir.subfoldersMediaCount == newDir.subfoldersMediaCount
    }
}
