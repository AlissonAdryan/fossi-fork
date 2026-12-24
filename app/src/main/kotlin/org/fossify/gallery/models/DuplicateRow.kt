package org.fossify.gallery.models

sealed class DuplicateRow {
    data class Header(val group: DuplicateGroup) : DuplicateRow()

    data class Item(val file: DuplicateFile, val isSelected: Boolean) : DuplicateRow()
}
