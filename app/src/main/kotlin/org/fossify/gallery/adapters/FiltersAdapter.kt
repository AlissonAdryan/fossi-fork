package org.fossify.gallery.adapters

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import org.fossify.gallery.R
import org.fossify.gallery.databinding.EditorFilterItemBinding
import org.fossify.gallery.models.FilterItem

class FiltersAdapter(
    context: Context,
    private val filterItems: List<FilterItem>,
    private val itemClick: (Int) -> Unit
) : RecyclerView.Adapter<FiltersAdapter.ViewHolder>() {

    private var currentPosition = 0
    private val strokeBackground = ContextCompat.getDrawable(context, R.drawable.stroke_background)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = EditorFilterItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bindView(filterItems[position])
        holder.updateSelection(position == currentPosition)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
        } else {
            holder.updateSelection(position == currentPosition)
        }
    }

    override fun getItemCount() = filterItems.size

    fun getCurrentFilter() = filterItems[currentPosition]

    private fun setCurrentFilter(position: Int) {
        if (position == currentPosition || position !in filterItems.indices) {
            return
        }

        val previousPosition = currentPosition
        currentPosition = position
        notifyItemChanged(previousPosition, SELECTION_PAYLOAD)
        notifyItemChanged(position, SELECTION_PAYLOAD)
        itemClick(position)
    }

    inner class ViewHolder(private val binding: EditorFilterItemBinding) : RecyclerView.ViewHolder(binding.root) {
        init {
            binding.root.setOnClickListener {
                setCurrentFilter(bindingAdapterPosition)
            }
        }

        fun bindView(filterItem: FilterItem) {
            binding.editorFilterItemLabel.text = filterItem.filter.name
            binding.editorFilterItemThumbnail.setImageDrawable(filterItem.thumbnail)
        }

        fun updateSelection(isSelected: Boolean) {
            binding.editorFilterItemThumbnail.background = if (isSelected) strokeBackground else null
        }
    }

    companion object {
        private const val SELECTION_PAYLOAD = "selection"
    }
}
