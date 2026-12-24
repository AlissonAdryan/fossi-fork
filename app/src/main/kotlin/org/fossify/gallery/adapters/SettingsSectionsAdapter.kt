package org.fossify.gallery.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/**
 * @param inflate creates the views of the section, called only when it gets close to the visible area
 * @param bind updates the views with the current settings
 */
class SettingsSection(
    val inflate: (inflater: LayoutInflater, parent: ViewGroup) -> View,
    val bind: () -> Unit
)

/** Shows different sections below each other, creating them on demand. */
class SettingsSectionsAdapter(private val sections: List<SettingsSection>) :
    RecyclerView.Adapter<SettingsSectionsAdapter.ViewHolder>() {

    private val createdSections = LinkedHashSet<SettingsSection>()

    override fun getItemCount() = sections.size

    override fun getItemViewType(position: Int) = position

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val section = sections[viewType]
        val view = section.inflate(LayoutInflater.from(parent.context), parent)
        createdSections.add(section)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        sections[position].bind()
    }

    /** The settings can be changed at other screens too. Sections that were not shown yet do not need any updating. */
    fun refreshCreatedSections() {
        createdSections.forEach { it.bind() }
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
