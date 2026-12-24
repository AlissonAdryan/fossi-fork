package org.fossify.gallery.adapters

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.signature.ObjectKey
import org.fossify.gallery.R
import org.fossify.gallery.databinding.PortraitPhotoItemBinding
import org.fossify.gallery.helpers.SignatureNonceStore

class PortraitPhotosAdapter(
    val context: Context,
    val photos: ArrayList<String>,
    val sideElementWidth: Int,
    val itemClick: (Int, Int) -> Unit
) : RecyclerView.Adapter<PortraitPhotosAdapter.ViewHolder>() {

    var currentSelectionIndex = -1
    private val requestManager = Glide.with(context)
    val views = HashMap<Int, View>()
    private val strokeBackground = ContextCompat.getDrawable(context, R.drawable.stroke_background)
    private val itemWidth = context.resources.getDimension(R.dimen.portrait_photos_stripe_height).toInt()
    private val baseOptions = RequestOptions()
        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
        .centerCrop()
        .dontAnimate()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = PortraitPhotoItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bindView(photos[position], position)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            holder.updateSelection(photos[position], position)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        requestManager.clear(holder.binding.portraitPhotoItemThumbnail)
        val pos = holder.bindingAdapterPosition
        if (pos != RecyclerView.NO_POSITION) {
            views.remove(pos)
        }
    }

    override fun getItemCount() = photos.size

    fun setCurrentPhoto(position: Int) {
        if (currentSelectionIndex != position) {
            val previous = currentSelectionIndex
            currentSelectionIndex = position
            if (previous in photos.indices) {
                notifyItemChanged(previous, PAYLOAD_SELECTION)
            }
            if (position in photos.indices) {
                notifyItemChanged(position, PAYLOAD_SELECTION)
            }
        }
    }

    fun performClickOn(position: Int) {
        views[position]?.performClick()
    }

    inner class ViewHolder(val binding: PortraitPhotoItemBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bindView(photo: String, position: Int) {
            binding.apply {
                val targetWidth = if (position == 0 || position == photos.lastIndex) sideElementWidth else itemWidth
                if (portraitPhotoItemThumbnail.layoutParams.width != targetWidth) {
                    portraitPhotoItemThumbnail.layoutParams.width = targetWidth
                }

                updateSelection(photo, position)

                val signature = ObjectKey("$photo-${SignatureNonceStore.getRevision(photo)}")
                requestManager
                    .asBitmap()
                    .load(photo)
                    .apply(baseOptions.signature(signature))
                    .into(portraitPhotoItemThumbnail)

                if (photo.isNotEmpty()) {
                    root.isClickable = true
                    views[position] = root
                    root.setOnClickListener {
                        val adapterPos = bindingAdapterPosition
                        if (adapterPos != RecyclerView.NO_POSITION) {
                            itemClick(adapterPos, root.x.toInt())
                            setCurrentPhoto(adapterPos)
                        }
                    }
                } else {
                    root.isClickable = false
                    root.setOnClickListener(null)
                }
            }
        }

        fun updateSelection(photo: String, position: Int) {
            binding.portraitPhotoItemThumbnail.background = if (photo.isEmpty() || position != currentSelectionIndex) {
                null
            } else {
                strokeBackground
            }
        }
    }
}
