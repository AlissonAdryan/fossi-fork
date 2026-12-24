package org.fossify.gallery.helpers

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection

class GridSpacingItemDecoration(
    val spanCount: Int,
    val spacing: Int,
    val isScrollingHorizontally: Boolean,
    val addSideSpacing: Boolean,
    var items: ArrayList<ThumbnailItem> = ArrayList(),
    val useGridPosition: Boolean,
    var itemProvider: ((Int) -> ThumbnailItem?)? = null
) : RecyclerView.ItemDecoration() {

    fun hasSameConfig(
        spanCount: Int,
        spacing: Int,
        isScrollingHorizontally: Boolean,
        addSideSpacing: Boolean,
        useGridPosition: Boolean
    ): Boolean {
        return this.spanCount == spanCount &&
            this.spacing == spacing &&
            this.isScrollingHorizontally == isScrollingHorizontally &&
            this.addSideSpacing == addSideSpacing &&
            this.useGridPosition == useGridPosition
    }

    override fun toString() = "spanCount: $spanCount, spacing: $spacing, " +
        "isScrollingHorizontally: $isScrollingHorizontally, addSideSpacing: $addSideSpacing, " +
        "useGridPosition: $useGridPosition"

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        if (spacing <= 1) {
            return
        }

        val position = parent.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION) {
            return
        }
        val item = itemProvider?.invoke(position) ?: items.getOrNull(position)
        if (item is ThumbnailSection || (item == null && itemProvider == null)) {
            return
        }

        val column = resolveColumn(view, position, item)
        val isFirstRow = resolveIsFirstRow(position, column, item)
        applyOffsets(outRect, position, column, isFirstRow)
    }

    private fun resolveColumn(view: View, position: Int, item: ThumbnailItem?): Int {
        val gridParams = view.layoutParams as? GridLayoutManager.LayoutParams
        if (gridParams != null && gridParams.spanIndex != GridLayoutManager.LayoutParams.INVALID_SPAN_ID) {
            return gridParams.spanIndex % spanCount
        }
        val gridPositionToUse = if (useGridPosition && item is Medium) item.gridPosition else position
        return gridPositionToUse % spanCount
    }

    private fun resolveIsFirstRow(position: Int, column: Int, item: ThumbnailItem?): Boolean {
        if (!useGridPosition) {
            return position < spanCount
        }
        val provider = itemProvider
        if (provider != null) {
            val prevRowTail = position - column - 1
            return prevRowTail < 0 || provider(prevRowTail) is ThumbnailSection
        }
        val gridPos = (item as? Medium)?.gridPosition ?: position
        return gridPos < spanCount
    }

    private fun applyOffsets(outRect: Rect, position: Int, column: Int, isFirstRow: Boolean) {
        if (isScrollingHorizontally) {
            if (addSideSpacing) {
                outRect.top = spacing - column * spacing / spanCount
                outRect.bottom = (column + 1) * spacing / spanCount
                outRect.right = spacing
                if (position < spanCount) {
                    outRect.left = spacing
                }
            } else {
                outRect.top = column * spacing / spanCount
                outRect.bottom = spacing - (column + 1) * spacing / spanCount
                if (position >= spanCount) {
                    outRect.left = spacing
                }
            }
        } else if (addSideSpacing) {
            outRect.left = spacing - column * spacing / spanCount
            outRect.right = (column + 1) * spacing / spanCount
            outRect.bottom = spacing
            if (position < spanCount && !useGridPosition) {
                outRect.top = spacing
            }
        } else {
            outRect.left = column * spacing / spanCount
            outRect.right = spacing - (column + 1) * spacing / spanCount
            if (!isFirstRow) {
                outRect.top = spacing
            }
        }
    }
}
