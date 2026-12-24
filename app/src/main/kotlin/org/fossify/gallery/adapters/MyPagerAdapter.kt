package org.fossify.gallery.adapters

import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.viewpager2.adapter.FragmentStateAdapter
import org.fossify.gallery.activities.ViewPagerActivity
import org.fossify.gallery.fragments.PhotoFragment
import org.fossify.gallery.fragments.VideoFragment
import org.fossify.gallery.fragments.ViewPagerFragment
import org.fossify.gallery.helpers.MEDIUM
import org.fossify.gallery.helpers.SHOULD_INIT_FRAGMENT
import org.fossify.gallery.models.Medium
import java.util.Locale

class MyPagerAdapter(
    val activity: ViewPagerActivity,
    initialMedia: List<Medium>
) : FragmentStateAdapter(activity) {
    companion object {
        private const val HASH_SEED = 1125899906842597L
        private const val HASH_PRIME = 31L
        private const val TYPE_SHIFT_BITS = 32

        fun computeItemId(medium: Medium): Long {
            val normalized = medium.path.lowercase(Locale.ROOT)
            var hash = HASH_SEED
            for (i in normalized.indices) {
                hash = HASH_PRIME * hash + normalized[i].code
            }
            return hash xor (medium.type.toLong() shl TYPE_SHIFT_BITS)
        }
    }

    private val media = ArrayList<Medium>(initialMedia)
    private val itemIds = HashSet<Long>(initialMedia.size)

    init {
        rebuildItemIds()
    }

    override fun getItemCount(): Int = media.size

    override fun getItemId(position: Int): Long = computeItemId(media[position])

    override fun containsItem(itemId: Long): Boolean = itemIds.contains(itemId)

    override fun createFragment(position: Int): Fragment {
        val medium = media[position]
        val bundle = Bundle().apply {
            putSerializable(MEDIUM, medium)
            putBoolean(SHOULD_INIT_FRAGMENT, true)
        }
        val fragment = if (medium.isVideo()) {
            VideoFragment()
        } else {
            PhotoFragment()
        }
        fragment.arguments = bundle
        fragment.listener = activity
        return fragment
    }

    fun submitMedia(newMedia: List<Medium>) {
        val diffResult = DiffUtil.calculateDiff(
            PagerMediaDiffCallback(ArrayList(media), newMedia),
            false
        )
        media.clear()
        media.addAll(newMedia)
        rebuildItemIds()
        diffResult.dispatchUpdatesTo(this)
    }

    fun getCurrentFragment(position: Int): ViewPagerFragment? {
        if (position !in media.indices) {
            return null
        }
        val tag = "f${getItemId(position)}"
        return activity.supportFragmentManager.findFragmentByTag(tag) as? ViewPagerFragment
    }

    fun toggleFullscreen(isFullscreen: Boolean) {
        for (fragment in activity.supportFragmentManager.fragments) {
            (fragment as? ViewPagerFragment)?.fullscreenToggled(isFullscreen)
        }
    }

    private fun rebuildItemIds() {
        itemIds.clear()
        for (medium in media) {
            itemIds.add(computeItemId(medium))
        }
    }
}

class PagerMediaDiffCallback(
    private val oldList: List<Medium>,
    private val newList: List<Medium>
) : DiffUtil.Callback() {
    override fun getOldListSize(): Int = oldList.size

    override fun getNewListSize(): Int = newList.size

    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        return MyPagerAdapter.computeItemId(oldList[oldItemPosition]) ==
            MyPagerAdapter.computeItemId(newList[newItemPosition])
    }

    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        val oldItem = oldList[oldItemPosition]
        val newItem = newList[newItemPosition]
        return oldItem.path == newItem.path &&
            oldItem.name == newItem.name &&
            oldItem.modified == newItem.modified &&
            oldItem.size == newItem.size &&
            oldItem.isFavorite == newItem.isFavorite &&
            oldItem.type == newItem.type &&
            oldItem.videoDuration == newItem.videoDuration
    }
}
