package org.fossify.gallery.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.bumptech.glide.Glide
import com.bumptech.glide.signature.ObjectKey
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.formatDate
import org.fossify.commons.extensions.formatSize
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.getTimeFormat
import org.fossify.commons.extensions.humanizePath
import org.fossify.gallery.R
import org.fossify.gallery.databinding.ItemDuplicateFileBinding
import org.fossify.gallery.databinding.ItemDuplicateHeaderBinding
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.loadImage
import org.fossify.gallery.glide.ThumbnailRequestFactory
import org.fossify.gallery.helpers.ROUNDED_CORNERS_SMALL
import org.fossify.gallery.helpers.SignatureNonceStore
import org.fossify.gallery.helpers.TYPE_VIDEOS
import org.fossify.gallery.helpers.applyGpuRoundedCorners
import org.fossify.gallery.models.DuplicateCandidate
import org.fossify.gallery.models.DuplicateGroup
import org.fossify.gallery.models.DuplicateRow

class DuplicatesAdapter(
    private val activity: BaseSimpleActivity,
    private val onToggle: (DuplicateCandidate) -> Unit,
    private val onOpen: (DuplicateCandidate) -> Unit
) : ListAdapter<DuplicateRow, DuplicatesAdapter.ViewHolder>(DuplicateRowDiffCallback) {

    class ViewHolder(val binding: ViewBinding) : RecyclerView.ViewHolder(binding.root)

    private val inflater = LayoutInflater.from(activity)
    private val requestManager = Glide.with(activity)
    private val textColor = activity.getProperTextColor()
    private val primaryColor = activity.getProperPrimaryColor()
    private val backgroundColor = activity.getProperBackgroundColor()
    private val dateFormat = activity.config.dateFormat
    private val timeFormat = activity.getTimeFormat()
    private val cornerRadius = activity.resources.getDimension(
        org.fossify.commons.R.dimen.rounded_corner_radius_small
    )
    private val thumbnailSize = ThumbnailRequestFactory.computeBucketSize(
        activity.resources.getDimensionPixelSize(R.dimen.list_view_folder_thumbnail_size),
        1
    )

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is DuplicateRow.Header -> VIEW_TYPE_HEADER
        is DuplicateRow.Item -> VIEW_TYPE_ITEM
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return if (viewType == VIEW_TYPE_HEADER) {
            val binding = ItemDuplicateHeaderBinding.inflate(inflater, parent, false)
            binding.duplicateHeader.setTextColor(primaryColor)
            ViewHolder(binding)
        } else {
            createItemViewHolder(ItemDuplicateFileBinding.inflate(inflater, parent, false))
        }
    }

    private fun createItemViewHolder(binding: ItemDuplicateFileBinding): ViewHolder {
        val holder = ViewHolder(binding)
        binding.apply {
            duplicateName.setTextColor(textColor)
            duplicateFolder.setTextColor(textColor)
            duplicateDate.setTextColor(textColor)
            duplicateCheckbox.setColors(textColor, primaryColor, backgroundColor)
            duplicateThumbnail.applyGpuRoundedCorners(cornerRadius)
            root.setOnClickListener { getFile(holder)?.let(onToggle) }
            duplicateThumbnail.setOnClickListener { getFile(holder)?.let(onOpen) }
        }
        return holder
    }

    private fun getFile(holder: ViewHolder): DuplicateCandidate? {
        val position = holder.bindingAdapterPosition
        val row = if (position == RecyclerView.NO_POSITION) null else getItem(position)
        return (row as? DuplicateRow.Item)?.file?.media
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is DuplicateRow.Header -> bindHeader(holder.binding as ItemDuplicateHeaderBinding, row.group)
            is DuplicateRow.Item -> bindFile(holder.binding as ItemDuplicateFileBinding, row)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        val row = getItem(position)
        if (payloads.isNotEmpty() && row is DuplicateRow.Item) {
            // keep the thumbnail, only the selection has changed
            (holder.binding as ItemDuplicateFileBinding).duplicateCheckbox.isChecked = row.isSelected
        } else {
            onBindViewHolder(holder, position)
        }
    }

    private fun bindHeader(binding: ItemDuplicateHeaderBinding, group: DuplicateGroup) {
        val filesCount = group.files.size
        binding.duplicateHeader.text = activity.getString(
            R.string.duplicate_group_info,
            activity.resources.getQuantityString(org.fossify.commons.R.plurals.items, filesCount, filesCount),
            group.fileSize.formatSize(),
            group.reclaimableSize.formatSize()
        )
    }

    private fun bindFile(binding: ItemDuplicateFileBinding, row: DuplicateRow.Item) {
        val media = row.file.media
        binding.apply {
            duplicateName.text = media.name
            duplicateFolder.text = activity.humanizePath(media.parentPath)
            duplicateDate.text = media.modified.formatDate(activity, dateFormat, timeFormat)
            duplicateCheckbox.isChecked = row.isSelected
            duplicateFavorite.beVisibleIf(media.isFavorite)
            duplicatePlay.beVisibleIf(media.type == TYPE_VIDEOS)
            duplicateThumbnail.contentDescription = media.name
            activity.loadImage(
                type = media.type,
                path = media.path,
                target = duplicateThumbnail,
                horizontalScroll = false,
                animateGifs = false,
                cropThumbnails = true,
                roundCorners = ROUNDED_CORNERS_SMALL,
                signature = getSignature(media),
                requestManager = requestManager,
                mediaStoreId = media.mediaStoreId,
                thumbnailSizePx = thumbnailSize
            )
        }
    }

    // has to be the same as Medium.getSignature() to reuse the already cached thumbnails
    private fun getSignature(media: DuplicateCandidate): ObjectKey {
        return ObjectKey("${media.path}-${media.modified}-${media.size}-${SignatureNonceStore.getRevision(media.path)}")
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        val binding = holder.binding
        if (binding is ItemDuplicateFileBinding && !activity.isDestroyed) {
            requestManager.clear(binding.duplicateThumbnail)
        }
    }

    private object DuplicateRowDiffCallback : DiffUtil.ItemCallback<DuplicateRow>() {
        override fun areItemsTheSame(oldItem: DuplicateRow, newItem: DuplicateRow) = when (oldItem) {
            is DuplicateRow.Header -> newItem is DuplicateRow.Header && oldItem.group.hash == newItem.group.hash
            is DuplicateRow.Item -> newItem is DuplicateRow.Item && oldItem.file.path == newItem.file.path
        }

        override fun areContentsTheSame(oldItem: DuplicateRow, newItem: DuplicateRow) = oldItem == newItem

        override fun getChangePayload(oldItem: DuplicateRow, newItem: DuplicateRow): Any? {
            val oldFile = (oldItem as? DuplicateRow.Item)?.file
            val newFile = (newItem as? DuplicateRow.Item)?.file
            return if (oldFile != null && oldFile == newFile) SELECTION_PAYLOAD else null
        }
    }

    private companion object {
        const val VIEW_TYPE_HEADER = 0
        const val VIEW_TYPE_ITEM = 1
        const val SELECTION_PAYLOAD = "selection"
    }
}
