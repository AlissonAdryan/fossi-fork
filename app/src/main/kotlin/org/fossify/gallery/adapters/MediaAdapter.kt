package org.fossify.gallery.adapters

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Icon
import android.util.SparseIntArray
import android.view.Menu
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.paging.AsyncPagingDataDiffer
import androidx.paging.CombinedLoadStates
import androidx.paging.PagingData
import androidx.recyclerview.widget.AdapterListUpdateCallback
import androidx.recyclerview.widget.DiffUtil
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestManager
import com.qtalk.recyclerviewfastscroller.RecyclerViewFastScroller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.adapters.MyRecyclerViewAdapter
import org.fossify.commons.dialogs.PropertiesDialog
import org.fossify.commons.dialogs.RenameDialog
import org.fossify.commons.dialogs.RenameItemDialog
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.convertToBitmap
import org.fossify.commons.extensions.formatSize
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getOTGPublicPath
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.getTimeFormat
import org.fossify.commons.extensions.handleDeletePasswordProtection
import org.fossify.commons.extensions.hasOTGConnected
import org.fossify.commons.extensions.internalStoragePath
import org.fossify.commons.extensions.isAStorageRootFolder
import org.fossify.commons.extensions.isAccessibleWithSAFSdk30
import org.fossify.commons.extensions.isExternalStorageManager
import org.fossify.commons.extensions.isImageFast
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.commons.extensions.isRestrictedWithSAFSdk30
import org.fossify.commons.extensions.needsStupidWritePermissions
import org.fossify.commons.extensions.recycleBinPath
import org.fossify.commons.extensions.rescanPaths
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.FAVORITES
import org.fossify.commons.helpers.VIEW_TYPE_LIST
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isRPlus
import org.fossify.commons.helpers.sumByLong
import org.fossify.commons.models.FileDirItem
import org.fossify.commons.views.MyRecyclerView
import org.fossify.gallery.R
import org.fossify.gallery.activities.ViewPagerActivity
import org.fossify.gallery.databinding.PhotoItemGridBinding
import org.fossify.gallery.databinding.PhotoItemListBinding
import org.fossify.gallery.databinding.ThumbnailSectionBinding
import org.fossify.gallery.databinding.VideoItemGridBinding
import org.fossify.gallery.databinding.VideoItemListBinding
import org.fossify.gallery.dialogs.DeleteWithRememberDialog
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.fixDateTaken
import org.fossify.gallery.extensions.getShortcutImage
import org.fossify.gallery.extensions.handleMediaManagementPrompt
import org.fossify.gallery.extensions.launchResizeImageDialog
import org.fossify.gallery.extensions.launchResizeMultipleImagesDialog
import org.fossify.gallery.extensions.loadImage
import org.fossify.gallery.extensions.openEditor
import org.fossify.gallery.extensions.openPath
import org.fossify.gallery.extensions.rescanFolderMedia
import org.fossify.gallery.extensions.restoreRecycleBinPaths
import org.fossify.gallery.extensions.saveRotatedImageToFile
import org.fossify.gallery.extensions.setAs
import org.fossify.gallery.extensions.shareMediaPaths
import org.fossify.gallery.extensions.shareMediumPath
import org.fossify.gallery.extensions.showRestoreConfirmationDialog
import org.fossify.gallery.extensions.toggleFileVisibility
import org.fossify.gallery.extensions.tryCopyMoveFilesTo
import org.fossify.gallery.extensions.updateDBMediaPath
import org.fossify.gallery.extensions.updateFavorite
import org.fossify.gallery.extensions.updateFavoritePaths
import org.fossify.gallery.glide.MediaThumbnailModel
import org.fossify.gallery.glide.ThumbnailRequestFactory
import org.fossify.gallery.helpers.DurationFormatCache
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.PATH
import org.fossify.gallery.helpers.RECYCLE_BIN
import org.fossify.gallery.helpers.ROUNDED_CORNERS_BIG
import org.fossify.gallery.helpers.ROUNDED_CORNERS_NONE
import org.fossify.gallery.helpers.ROUNDED_CORNERS_SMALL
import org.fossify.gallery.helpers.RecycleBinCleaner
import org.fossify.gallery.helpers.SHOW_ALL
import org.fossify.gallery.helpers.SHOW_FAVORITES
import org.fossify.gallery.helpers.SHOW_RECYCLE_BIN
import org.fossify.gallery.helpers.TYPE_GIFS
import org.fossify.gallery.helpers.TYPE_RAWS
import org.fossify.gallery.helpers.applyGpuRoundedCorners
import org.fossify.gallery.interfaces.MediaOperationsListener
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection
import java.util.concurrent.atomic.AtomicLong

@Suppress("LongParameterList")
class MediaAdapter(
    activity: BaseSimpleActivity,
    var media: ArrayList<ThumbnailItem>,
    val listener: MediaOperationsListener?,
    val isAGetIntent: Boolean,
    val allowMultiplePicks: Boolean,
    val path: String,
    recyclerView: MyRecyclerView,
    val usePaging: Boolean = false,
    itemClick: (Any) -> Unit
) : MyRecyclerViewAdapter(activity, recyclerView, itemClick),
    RecyclerViewFastScroller.OnPopupTextUpdate {

    private val config = activity.config
    private val viewType = config.getFolderViewType(if (config.showAll) SHOW_ALL else path)
    private val isListViewType = viewType == VIEW_TYPE_LIST
    private val rotatedImagePaths = HashSet<String>()
    private val hasOTGConnected = activity.hasOTGConnected()
    private val keyToPosition = SparseIntArray()
    private val diffGeneration = AtomicLong(0L)
    private val selectedMediaByKey = HashMap<Int, Medium>()
    private var selectableItemCount = 0
    private var totalPagedMediaCount = 0
    private val pagingDiffer: AsyncPagingDataDiffer<ThumbnailItem>? = if (usePaging) {
        AsyncPagingDataDiffer(
            diffCallback = ThumbnailItemDiffCallback,
            updateCallback = AdapterListUpdateCallback(this),
            workerDispatcher = GalleryDispatchers.cpuCompute
        )
    } else {
        null
    }

    val glideRequestManager: RequestManager = Glide.with(activity)
    private val placeholderDrawable = ColorDrawable(
        ContextCompat.getColor(activity, org.fossify.commons.R.color.md_grey_black)
    )
    private val warningDrawable by lazy {
        AppCompatResources.getDrawable(activity, R.drawable.ic_vector_warning_colored)
    }

    private var scrollHorizontally = config.scrollHorizontally
    private var animateGifs = config.animateGifs
    private var cropThumbnails = config.cropThumbnails
    private var displayFilenames = config.displayFileNames
    private var showFileTypes = config.showThumbnailFileTypes
    private var markFavoriteItems = config.markFavoriteItems
    private var showVideoDurationConfig = config.showThumbnailVideoDuration
    private var fileRoundedCorners = config.fileRoundedCorners
    private var itemPaddingPx = if (config.thumbnailSpacing <= 1) config.thumbnailSpacing else 0
    private val showBinDaysLeft = path == RECYCLE_BIN && RecycleBinCleaner.isEnabled(activity)
    private val binDaysLeftLabels = arrayOfNulls<String>(RecycleBinCleaner.RETENTION_DAYS + 1)
    private var roundedCornersMode = computeRoundedCornersMode()
    private var roundedCornerRadiusPx = computeCornerRadiusPx(roundedCornersMode)
    val bucketSizePx: Int = computeBucketSizePx()

    var sorting = config.getFolderSorting(if (config.showAll) SHOW_ALL else path)
    var dateFormat = config.dateFormat
    var timeFormat = activity.getTimeFormat()

    init {
        if (!usePaging) {
            rebuildKeyIndex()
        }
        setupDragListener(true)
    }

    private fun getItemForBind(position: Int): ThumbnailItem? {
        return if (usePaging) pagingDiffer?.getItem(position) else media.getOrNull(position)
    }

    fun peekItem(position: Int): ThumbnailItem? {
        return if (usePaging) pagingDiffer?.peek(position) else media.getOrNull(position)
    }

    fun firstLoadedMedium(): Medium? {
        val items = if (usePaging) pagingDiffer?.snapshot()?.items.orEmpty() else media
        return items.firstOrNull { it is Medium } as? Medium
    }

    suspend fun submitPagingData(pagingData: PagingData<ThumbnailItem>) {
        pagingDiffer?.submitData(pagingData)
    }

    fun addLoadStateListener(listener: (CombinedLoadStates) -> Unit) {
        pagingDiffer?.addLoadStateListener(listener)
    }

    fun setTotalMediaCount(count: Int) {
        totalPagedMediaCount = count.coerceAtLeast(0)
    }

    private fun computeRoundedCornersMode(): Int = when {
        isListViewType -> ROUNDED_CORNERS_SMALL
        fileRoundedCorners -> ROUNDED_CORNERS_BIG
        else -> ROUNDED_CORNERS_NONE
    }

    private fun computeCornerRadiusPx(mode: Int): Float = when (mode) {
        ROUNDED_CORNERS_SMALL -> resources.getDimension(org.fossify.commons.R.dimen.rounded_corner_radius_small)
        ROUNDED_CORNERS_BIG -> resources.getDimension(org.fossify.commons.R.dimen.rounded_corner_radius_big)
        else -> 0f
    }

    private fun computeBucketSizePx(): Int {
        val spanCount = if (isListViewType) 1 else config.mediaColumnCnt
        return ThumbnailRequestFactory.computeBucketSize(resources.displayMetrics.widthPixels, spanCount)
    }

    private fun rebuildKeyIndex() {
        keyToPosition.clear()
        var count = 0
        for (i in 0 until media.size) {
            val medium = media[i] as? Medium ?: continue
            keyToPosition.put(medium.path.hashCode(), i)
            count++
        }
        selectableItemCount = count
    }

    fun getPreloadModel(position: Int): Any? {
        val medium = peekItem(position) as? Medium ?: return null
        val pathToLoad = if (hasOTGConnected && activity.isPathOnOTG(medium.path)) {
            medium.path.getOTGPublicPath(activity)
        } else {
            medium.path
        }
        return if (ThumbnailRequestFactory.shouldUseMediaStoreThumbnail(medium.mediaStoreId, medium.type, pathToLoad)) {
            MediaThumbnailModel(medium.mediaStoreId, pathToLoad, medium.type)
        } else {
            pathToLoad
        }
    }

    fun getPreloadSignature(position: Int) =
        (peekItem(position) as? Medium)?.let { com.bumptech.glide.signature.ObjectKey(it.getKey()) }

    fun getPreloadOptions() = ThumbnailRequestFactory.buildOptions(
        cropThumbnails = cropThumbnails,
        needsAlpha = false,
        bucketSizePx = bucketSizePx,
        placeholder = placeholderDrawable
    )

    companion object {
        const val ITEM_SECTION = 0
        const val ITEM_MEDIUM_VIDEO_PORTRAIT = 1
        const val ITEM_MEDIUM_PHOTO = 2
        const val MAX_RECYCLED_PHOTO_VIEWS = 40
        const val MAX_RECYCLED_VIDEO_VIEWS = 20
    }

    override fun getActionMenuId() = R.menu.cab_media

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = if (viewType == ITEM_SECTION) {
            ThumbnailSectionBinding.inflate(layoutInflater, parent, false)
        } else {
            if (isListViewType) {
                if (viewType == ITEM_MEDIUM_PHOTO) {
                    PhotoItemListBinding.inflate(layoutInflater, parent, false)
                } else {
                    VideoItemListBinding.inflate(layoutInflater, parent, false)
                }
            } else {
                if (viewType == ITEM_MEDIUM_PHOTO) {
                    PhotoItemGridBinding.inflate(layoutInflater, parent, false)
                } else {
                    VideoItemGridBinding.inflate(layoutInflater, parent, false)
                }
            }
        }

        val root = binding.root
        if (binding is ThumbnailSectionBinding) {
            binding.thumbnailSection.setTextColor(textColor)
            root.setTag(R.id.tag_section_binding, binding)
        } else {
            val itemBinding = when (binding) {
                is PhotoItemListBinding -> binding.toMediaItemBinding()
                is VideoItemListBinding -> binding.toMediaItemBinding()
                is PhotoItemGridBinding -> binding.toMediaItemBinding()
                is VideoItemGridBinding -> binding.toMediaItemBinding()
                else -> error("Unexpected binding: $binding")
            }
            applyInvariantItemSetup(itemBinding)
            root.setTag(R.id.tag_item_binding, itemBinding)
        }

        return createViewHolder(root)
    }

    private fun applyInvariantItemSetup(itemBinding: MediaItemBinding) {
        itemBinding.apply {
            if (!isListViewType) {
                applyGridLayoutParams(this)
            }
            mediaItemHolder.setPadding(itemPaddingPx, itemPaddingPx, itemPaddingPx, itemPaddingPx)
            mediumThumbnail.isHorizontalScrolling = scrollHorizontally
            mediumThumbnail.applyGpuRoundedCorners(roundedCornerRadiusPx)
            applyThemeColors(this)
        }
    }

    private fun applyGridLayoutParams(itemBinding: MediaItemBinding) {
        val targetW = if (scrollHorizontally) {
            ViewGroup.LayoutParams.WRAP_CONTENT
        } else {
            ViewGroup.LayoutParams.MATCH_PARENT
        }
        val targetH = if (scrollHorizontally) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        val existing = itemBinding.root.layoutParams
        itemBinding.root.layoutParams = if (existing != null) {
            existing.width = targetW
            existing.height = targetH
            existing
        } else {
            ViewGroup.LayoutParams(targetW, targetH)
        }
    }

    private fun applyThemeColors(itemBinding: MediaItemBinding) {
        itemBinding.apply {
            mediumCheck.background?.mutate()?.applyColorFilter(properPrimaryColor)
            mediumCheck.applyColorFilter(contrastColor)
            if (isListViewType) {
                mediumName.setTextColor(textColor)
                videoDuration?.setTextColor(textColor)
                playPortraitOutline?.applyColorFilter(textColor)
            }
            appliedTextColor = textColor
            appliedPrimaryColor = properPrimaryColor
        }
    }

    override fun onBindViewHolder(holder: MyRecyclerViewAdapter.ViewHolder, position: Int) {
        val tmbItem = getItemForBind(position)
        if (tmbItem == null) {
            if (usePaging) {
                val itemBinding = holder.itemView.getTag(R.id.tag_item_binding) as? MediaItemBinding ?: return
                bindPlaceholder(itemBinding)
            }
            return
        }
        val allowLongPress = (!isAGetIntent || allowMultiplePicks) && tmbItem is Medium
        holder.bindView(tmbItem, tmbItem is Medium, allowLongPress) { itemView, _ ->
            if (tmbItem is Medium) {
                val itemBinding = itemView.getTag(R.id.tag_item_binding) as? MediaItemBinding ?: return@bindView
                setupThumbnail(itemBinding, tmbItem)
            } else {
                val sectionBinding = itemView.getTag(R.id.tag_section_binding) as? ThumbnailSectionBinding
                    ?: return@bindView
                setupSection(sectionBinding, tmbItem as ThumbnailSection)
            }
        }
        bindViewHolder(holder)
    }

    private fun bindPlaceholder(itemBinding: MediaItemBinding) {
        itemBinding.apply {
            if (!activity.isDestroyed) {
                glideRequestManager.clear(mediumThumbnail)
            }
            mediumThumbnail.setImageDrawable(placeholderDrawable)
            favorite.beGone()
            playPortraitOutline?.beGone()
            fileType?.beGone()
            videoDuration?.beGone()
            mediumName.beGone()
            mediumCheck.beGone()
            root.setOnClickListener(null)
            root.setOnLongClickListener(null)
            if (isListViewType) {
                mediaItemHolder.isSelected = false
            }
        }
    }

    override fun onBindViewHolder(
        holder: MyRecyclerViewAdapter.ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }
        val medium = peekItem(position) as? Medium ?: return
        val itemBinding = holder.itemView.getTag(R.id.tag_item_binding) as? MediaItemBinding ?: return
        var handled = false
        if (payloads.contains(PAYLOAD_FAVORITE)) {
            itemBinding.favorite.beVisibleIf(medium.isFavorite && markFavoriteItems)
            handled = true
        }
        if (payloads.contains(PAYLOAD_SELECTION)) {
            val isSelected = selectedKeys.contains(medium.path.hashCode())
            itemBinding.mediumCheck.beVisibleIf(isSelected)
            if (isListViewType) {
                itemBinding.mediaItemHolder.isSelected = isSelected
            }
            handled = true
        }
        if (!handled) {
            onBindViewHolder(holder, position)
        }
    }

    override fun getItemCount() = if (usePaging) pagingDiffer?.itemCount ?: 0 else media.size

    override fun getItemViewType(position: Int): Int {
        val tmbItem = peekItem(position)
        return when {
            tmbItem is ThumbnailSection -> ITEM_SECTION
            tmbItem is Medium && (tmbItem.isVideo() || tmbItem.isPortrait()) -> ITEM_MEDIUM_VIDEO_PORTRAIT
            else -> ITEM_MEDIUM_PHOTO
        }
    }

    override fun prepareActionMode(menu: Menu) {
        if (usePaging) {
            selectedMediaByKey.keys.retainAll(selectedKeys)
        }
        val selectedItems = getSelectedItems()
        if (selectedItems.isEmpty()) {
            return
        }

        val isOneItemSelected = isOneItemSelected()
        val selectedPaths = selectedItems.map { it.path } as ArrayList<String>
        val isInRecycleBin = selectedItems.firstOrNull()?.getIsInRecycleBin() == true
        menu.apply {
            findItem(R.id.cab_rename).isVisible = !isInRecycleBin
            findItem(R.id.cab_add_to_favorites).isVisible = !isInRecycleBin
            findItem(R.id.cab_fix_date_taken).isVisible = !isInRecycleBin
            findItem(R.id.cab_move_to).isVisible = !isInRecycleBin
            findItem(R.id.cab_open_with).isVisible = isOneItemSelected
            findItem(R.id.cab_edit).isVisible = isOneItemSelected
            findItem(R.id.cab_set_as).isVisible = isOneItemSelected
            findItem(R.id.cab_resize).isVisible = canResize(selectedItems)
            findItem(R.id.cab_confirm_selection).isVisible = isAGetIntent && allowMultiplePicks && selectedKeys.isNotEmpty()
            findItem(R.id.cab_restore_recycle_bin_files).isVisible = selectedPaths.all { it.startsWith(activity.recycleBinPath) }
            findItem(R.id.cab_create_shortcut).isVisible = isOneItemSelected

            checkHideBtnVisibility(this, selectedItems)
            checkFavoriteBtnVisibility(this, selectedItems)
        }
    }

    override fun actionItemPressed(id: Int) {
        if (selectedKeys.isEmpty()) {
            return
        }

        when (id) {
            R.id.cab_confirm_selection -> confirmSelection()
            R.id.cab_properties -> showProperties()
            R.id.cab_rename -> checkMediaManagementAndRename()
            R.id.cab_edit -> editFile()
            R.id.cab_hide -> toggleFileVisibility(true)
            R.id.cab_unhide -> toggleFileVisibility(false)
            R.id.cab_add_to_favorites -> toggleFavorites(true)
            R.id.cab_remove_from_favorites -> toggleFavorites(false)
            R.id.cab_restore_recycle_bin_files -> restoreFiles()
            R.id.cab_share -> shareMedia()
            R.id.cab_rotate_right -> rotateSelection(90)
            R.id.cab_rotate_left -> rotateSelection(270)
            R.id.cab_rotate_one_eighty -> rotateSelection(180)
            R.id.cab_copy_to -> checkMediaManagementAndCopy(true)
            R.id.cab_move_to -> moveFilesTo()
            R.id.cab_create_shortcut -> createShortcut()
            R.id.cab_select_all -> if (usePaging) selectLoadedPagingItems() else selectAll()
            R.id.cab_open_with -> openPath()
            R.id.cab_fix_date_taken -> fixDateTaken()
            R.id.cab_set_as -> setAs()
            R.id.cab_resize -> resize()
            R.id.cab_delete -> checkDeleteConfirmation()
        }
    }

    private fun selectLoadedPagingItems() {
        val snap = pagingDiffer?.snapshot() ?: return
        val start = snap.placeholdersBefore
        val end = minOf(snap.size, start + snap.items.size)
        var lastSelectable = -1
        for (i in start until end) {
            if (getIsItemSelectable(i)) {
                lastSelectable = i
            }
        }
        if (lastSelectable == -1) {
            return
        }
        for (i in start until end) {
            if (getIsItemSelectable(i)) {
                toggleItemSelection(true, i, i == lastSelectable)
            }
        }
    }

    override fun getSelectableItemCount(): Int {
        return if (usePaging) {
            if (totalPagedMediaCount > 0) totalPagedMediaCount else pagingDiffer?.itemCount ?: 0
        } else {
            selectableItemCount
        }
    }

    override fun getIsItemSelectable(position: Int) = peekItem(position) is Medium

    override fun getItemSelectionKey(position: Int): Int? {
        val medium = peekItem(position) as? Medium ?: return null
        val key = medium.path.hashCode()
        if (usePaging) {
            selectedMediaByKey[key] = medium
        }
        return key
    }

    override fun getItemKeyPosition(key: Int): Int {
        if (!usePaging) {
            return keyToPosition.get(key, -1)
        }
        val snap = pagingDiffer?.snapshot() ?: return -1
        val start = snap.placeholdersBefore
        val end = minOf(snap.size, start + snap.items.size)
        for (i in start until end) {
            val medium = snap[i] as? Medium ?: continue
            if (medium.path.hashCode() == key) {
                return i
            }
        }
        return -1
    }

    override fun onActionModeCreated() = Unit

    override fun onActionModeDestroyed() {
        selectedMediaByKey.clear()
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        if (!activity.isDestroyed) {
            val itemBinding = holder.itemView.getTag(R.id.tag_item_binding) as? MediaItemBinding ?: return
            glideRequestManager.clear(itemBinding.mediumThumbnail)
        }
    }

    fun isASectionTitle(position: Int) = peekItem(position) is ThumbnailSection

    private fun checkHideBtnVisibility(menu: Menu, selectedItems: ArrayList<Medium>) {
        val isInRecycleBin = selectedItems.firstOrNull()?.getIsInRecycleBin() == true
        menu.findItem(R.id.cab_hide).isVisible = (!isRPlus() || isExternalStorageManager()) && !isInRecycleBin && selectedItems.any { !it.isHidden() }
        menu.findItem(R.id.cab_unhide).isVisible = (!isRPlus() || isExternalStorageManager()) && !isInRecycleBin && selectedItems.any { it.isHidden() }
    }

    private fun checkFavoriteBtnVisibility(menu: Menu, selectedItems: ArrayList<Medium>) {
        menu.findItem(R.id.cab_add_to_favorites).isVisible = selectedItems.none { it.getIsInRecycleBin() } && selectedItems.any { !it.isFavorite }
        menu.findItem(R.id.cab_remove_from_favorites).isVisible = selectedItems.none { it.getIsInRecycleBin() } && selectedItems.any { it.isFavorite }
    }

    private fun confirmSelection() {
        listener?.selectedPaths(getSelectedPaths())
    }

    private fun showProperties() {
        if (selectedKeys.size <= 1) {
            val path = getFirstSelectedItemPath() ?: return
            PropertiesDialog(activity, path, config.shouldShowHidden)
        } else {
            val paths = getSelectedPaths()
            PropertiesDialog(activity, paths, config.shouldShowHidden)
        }
    }

    private fun checkMediaManagementAndRename() {
        activity.handleMediaManagementPrompt {
            renameFile()
        }
    }

    private fun renameFile() {
        val firstPath = getFirstSelectedItemPath() ?: return

        val isSDOrOtgRootFolder = activity.isAStorageRootFolder(firstPath.getParentPath()) && !firstPath.startsWith(activity.internalStoragePath)
        if (isRPlus() && isSDOrOtgRootFolder && !isExternalStorageManager()) {
            activity.toast(org.fossify.commons.R.string.rename_in_sd_card_system_restriction, Toast.LENGTH_LONG)
            finishActMode()
            return
        }

        if (selectedKeys.size == 1) {
            RenameItemDialog(activity, firstPath) {
                ensureBackgroundThread {
                    activity.updateDBMediaPath(firstPath, it)

                    activity.runOnUiThread {
                        listener?.refreshItems()
                        finishActMode()
                    }
                }
            }
        } else {
            RenameDialog(activity, getSelectedPaths(), true) {
                listener?.refreshItems()
                finishActMode()
            }
        }
    }

    private fun editFile() {
        val path = getFirstSelectedItemPath() ?: return
        activity.openEditor(path)
    }

    private fun openPath() {
        val path = getFirstSelectedItemPath() ?: return
        activity.openPath(path, true)
    }

    private fun setAs() {
        val path = getFirstSelectedItemPath() ?: return
        activity.setAs(path)
    }

    private fun resize() {
        val paths = getSelectedItems().filter { it.isImage() }.map { it.path }
        if (isOneItemSelected()) {
            val path = paths.first()
            activity.launchResizeImageDialog(path) {
                finishActMode()
                listener?.refreshItems()
            }
        } else {
            activity.launchResizeMultipleImagesDialog(paths) {
                finishActMode()
                listener?.refreshItems()
            }
        }
    }

    private fun canResize(selectedItems: ArrayList<Medium>): Boolean {
        val selectionContainsImages = selectedItems.any { it.isImage() }
        if (!selectionContainsImages) {
            return false
        }

        val parentPath = selectedItems.first { it.isImage() }.parentPath
        val isCommonParent = selectedItems.all { parentPath == it.parentPath }
        val isRestrictedDir = activity.isRestrictedWithSAFSdk30(parentPath)
        return isExternalStorageManager() || (isCommonParent && !isRestrictedDir)
    }

    private fun toggleFileVisibility(hide: Boolean) {
        ensureBackgroundThread {
            getSelectedItems().forEach {
                activity.toggleFileVisibility(it.path, hide)
            }
            activity.runOnUiThread {
                listener?.refreshItems()
                finishActMode()
            }
        }
    }

    private fun toggleFavorites(add: Boolean) {
        ensureBackgroundThread {
            getSelectedItems().forEach {
                it.isFavorite = add
                activity.updateFavorite(it.path, add)
            }
            activity.runOnUiThread {
                listener?.refreshItems()
                finishActMode()
            }
        }
    }

    private fun restoreFiles() {
        val paths = getSelectedPaths()
        if (paths.size > 1) {
            activity.showRestoreConfirmationDialog(paths.size) {
                doRestoreFiles(paths)
            }
        } else {
            doRestoreFiles(paths)
        }
    }

    private fun doRestoreFiles(paths: ArrayList<String>) {
        activity.restoreRecycleBinPaths(paths) {
            listener?.refreshItems()
            finishActMode()
        }
    }

    private fun shareMedia() {
        if (selectedKeys.size == 1 && selectedKeys.first() != -1) {
            activity.shareMediumPath(getSelectedItems().first().path)
        } else if (selectedKeys.size > 1) {
            activity.shareMediaPaths(getSelectedPaths())
        }
    }

    private fun handleRotate(paths: List<String>, degrees: Int) {
        var fileCnt = paths.size
        rotatedImagePaths.clear()
        activity.toast(org.fossify.commons.R.string.saving)
        ensureBackgroundThread {
            paths.forEach {
                rotatedImagePaths.add(it)
                activity.saveRotatedImageToFile(it, it, degrees, true) {
                    fileCnt--
                    if (fileCnt == 0) {
                        activity.runOnUiThread {
                            listener?.refreshItems()
                            finishActMode()
                        }
                    }
                }
            }
        }
    }

    private fun rotateSelection(degrees: Int) {
        val paths = getSelectedPaths().filter { it.isImageFast() }

        if (paths.any { activity.needsStupidWritePermissions(it) }) {
            activity.handleSAFDialog(paths.first { activity.needsStupidWritePermissions(it) }) {
                if (it) {
                    handleRotate(paths, degrees)
                }
            }
        } else {
            handleRotate(paths, degrees)
        }
    }

    private fun moveFilesTo() {
        activity.handleDeletePasswordProtection {
            checkMediaManagementAndCopy(false)
        }
    }

    private fun checkMediaManagementAndCopy(isCopyOperation: Boolean) {
        activity.handleMediaManagementPrompt {
            copyMoveTo(isCopyOperation)
        }
    }

    private fun copyMoveTo(isCopyOperation: Boolean) {
        val paths = getSelectedPaths()

        val recycleBinPath = activity.recycleBinPath
        val fileDirItems = paths.asSequence().filter { isCopyOperation || !it.startsWith(recycleBinPath) }.map {
            FileDirItem(it, it.getFilenameFromPath())
        }.toMutableList() as ArrayList

        if (!isCopyOperation && paths.any { it.startsWith(recycleBinPath) }) {
            activity.toast(org.fossify.commons.R.string.moving_recycle_bin_items_disabled, Toast.LENGTH_LONG)
        }

        if (fileDirItems.isEmpty()) {
            return
        }

        activity.tryCopyMoveFilesTo(fileDirItems, isCopyOperation) {
            val destinationPath = it
            config.tempFolderPath = ""
            activity.applicationContext.rescanFolderMedia(destinationPath)
            activity.applicationContext.rescanFolderMedia(fileDirItems.first().getParentPath())

            val newPaths = fileDirItems.map { "$destinationPath/${it.name}" }.toMutableList() as ArrayList<String>
            activity.rescanPaths(newPaths) {
                activity.fixDateTaken(newPaths, false)
            }

            if (!isCopyOperation) {
                listener?.refreshItems()
                activity.updateFavoritePaths(fileDirItems, destinationPath)
            }
        }
    }

    private fun createShortcut() {
        val manager = activity.getSystemService(ShortcutManager::class.java)
        if (manager.isRequestPinShortcutSupported) {
            val path = getSelectedPaths().first()
            val drawable = resources.getDrawable(R.drawable.shortcut_image).mutate()
            activity.getShortcutImage(path, drawable) {
                val intent = Intent(activity, ViewPagerActivity::class.java).apply {
                    putExtra(PATH, path)
                    putExtra(SHOW_ALL, config.showAll)
                    putExtra(SHOW_FAVORITES, path == FAVORITES)
                    putExtra(SHOW_RECYCLE_BIN, path == RECYCLE_BIN)
                    action = Intent.ACTION_VIEW
                    flags = flags or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }

                val shortcut = ShortcutInfo.Builder(activity, path)
                    .setShortLabel(path.getFilenameFromPath())
                    .setIcon(Icon.createWithBitmap(drawable.convertToBitmap()))
                    .setIntent(intent)
                    .build()

                manager.requestPinShortcut(shortcut, null)
            }
        }
    }

    private fun fixDateTaken() {
        ensureBackgroundThread {
            activity.fixDateTaken(getSelectedPaths(), true) {
                listener?.refreshItems()
                finishActMode()
            }
        }
    }

    private fun checkDeleteConfirmation() {
        activity.handleMediaManagementPrompt {
            if (config.isDeletePasswordProtectionOn) {
                activity.handleDeletePasswordProtection {
                    deleteFiles(config.tempSkipRecycleBin)
                }
            } else if (config.tempSkipDeleteConfirmation || config.skipDeleteConfirmation) {
                deleteFiles(config.tempSkipRecycleBin)
            } else {
                askConfirmDelete()
            }
        }
    }

    private fun askConfirmDelete() {
        val selectedMedia = getSelectedItems()
        if (selectedMedia.isEmpty()) {
            return
        }

        ensureBackgroundThread {
            // the size is unknown if the media was not sorted by it, checking the files is slow then
            val size = selectedMedia.sumByLong { medium ->
                medium.size.takeIf { it > 0L } ?: medium.toFileDirItem().getProperSize(activity, countHidden = true)
            }

            activity.runOnUiThread {
                if (!activity.isDestroyed) {
                    showDeleteDialog(selectedMedia, size)
                }
            }
        }
    }

    private fun showDeleteDialog(selectedMedia: List<Medium>, size: Long) {
        val itemsCnt = selectedMedia.size
        val firstPath = selectedMedia.first().path
        val itemsAndSize = if (itemsCnt == 1) {
            "\"${firstPath.getFilenameFromPath()}\" (${size.formatSize()})"
        } else {
            val deleteItemsString = resources.getQuantityString(org.fossify.commons.R.plurals.delete_items, itemsCnt, itemsCnt)
            "$deleteItemsString (${size.formatSize()})"
        }

        val isRecycleBin = firstPath.startsWith(activity.recycleBinPath)
        val baseString =
            if (config.useRecycleBin && !config.tempSkipRecycleBin && !isRecycleBin) org.fossify.commons.R.string.move_to_recycle_bin_confirmation else org.fossify.commons.R.string.deletion_confirmation
        val question = String.format(resources.getString(baseString), itemsAndSize)
        val showSkipRecycleBinOption = config.useRecycleBin && !isRecycleBin

        DeleteWithRememberDialog(activity, question, showSkipRecycleBinOption) { remember, skipRecycleBin ->
            config.tempSkipDeleteConfirmation = remember

            if (remember) {
                config.tempSkipRecycleBin = skipRecycleBin
            }

            deleteFiles(skipRecycleBin)
        }
    }

    private fun deleteFiles(skipRecycleBin: Boolean) {
        if (selectedKeys.isEmpty()) {
            return
        }

        val selectedItems = getSelectedItems()
        val selectedPaths = selectedItems.map { it.path } as ArrayList<String>
        val SAFPath = selectedPaths.firstOrNull { activity.needsStupidWritePermissions(it) } ?: getFirstSelectedItemPath() ?: return
        activity.handleSAFDialog(SAFPath) {
            if (!it) {
                return@handleSAFDialog
            }

            val sdk30SAFPath = selectedPaths.firstOrNull { activity.isAccessibleWithSAFSdk30(it) } ?: getFirstSelectedItemPath() ?: return@handleSAFDialog
            activity.checkManageMediaOrHandleSAFDialogSdk30(sdk30SAFPath) {
                if (!it) {
                    return@checkManageMediaOrHandleSAFDialogSdk30
                }

                val fileDirItems = ArrayList<FileDirItem>(selectedKeys.size)
                selectedItems.forEach { medium ->
                    fileDirItems.add(medium.toFileDirItem())
                }

                if (usePaging) {
                    listener?.tryDeleteFiles(fileDirItems, skipRecycleBin)
                    finishActMode()
                } else {
                    val removeMedia = ArrayList<Medium>(selectedItems)
                    val positions = getSelectedItemPositions()
                    media.removeAll(removeMedia)
                    diffGeneration.incrementAndGet()
                    rebuildKeyIndex()
                    listener?.tryDeleteFiles(fileDirItems, skipRecycleBin)
                    listener?.updateMediaGridDecoration(media)
                    removeSelectedItems(positions)
                }
            }
        }
    }

    private fun getSelectedItems() = selectedKeys.mapNotNull { getItemWithKey(it) } as ArrayList<Medium>

    private fun getSelectedPaths() = getSelectedItems().map { it.path } as ArrayList<String>

    private fun getFirstSelectedItemPath() = getItemWithKey(selectedKeys.first())?.path

    private fun getItemWithKey(key: Int): Medium? {
        if (usePaging) {
            selectedMediaByKey[key]?.let { return it }
            val pos = getItemKeyPosition(key)
            return if (pos >= 0) peekItem(pos) as? Medium else null
        }
        val pos = keyToPosition.get(key, -1)
        return if (pos in media.indices) media[pos] as? Medium else null
    }

    fun updateMedia(newMedia: ArrayList<ThumbnailItem>) {
        if (usePaging) {
            return
        }
        val newSnapshot = ArrayList(newMedia)
        val oldSnapshot = ArrayList(media)
        val gen = diffGeneration.incrementAndGet()
        GalleryDispatchers.appScope.launch(GalleryDispatchers.cpuCompute) {
            val diffResult = DiffUtil.calculateDiff(MediaDiffCallback(oldSnapshot, newSnapshot), false)
            withContext(Dispatchers.Main) {
                if (diffGeneration.get() != gen || activity.isDestroyed) {
                    return@withContext
                }
                media = newSnapshot
                rebuildKeyIndex()
                diffResult.dispatchUpdatesTo(this@MediaAdapter)
                if (selectedKeys.isNotEmpty()) {
                    val hasInvalidKey = selectedKeys.any { keyToPosition.get(it, -1) == -1 }
                    if (hasInvalidKey) {
                        finishActMode()
                    }
                }
            }
        }
    }

    fun updateDisplayFilenames(displayFilenames: Boolean) {
        this.displayFilenames = displayFilenames
        notifyDataSetChanged()
    }

    fun updateAnimateGifs(animateGifs: Boolean) {
        this.animateGifs = animateGifs
        notifyDataSetChanged()
    }

    fun updateCropThumbnails(cropThumbnails: Boolean) {
        this.cropThumbnails = cropThumbnails
        notifyDataSetChanged()
    }

    fun updateShowFileTypes(showFileTypes: Boolean) {
        this.showFileTypes = showFileTypes
        notifyDataSetChanged()
    }

    private fun setupThumbnail(itemBinding: MediaItemBinding, medium: Medium) {
        if (itemBinding.appliedTextColor != textColor || itemBinding.appliedPrimaryColor != properPrimaryColor) {
            applyThemeColors(itemBinding)
        }
        val isSelected = selectedKeys.contains(medium.path.hashCode())
        itemBinding.apply {
            if (mediumThumbnail.scaleType != ImageView.ScaleType.FIT_CENTER) {
                mediumThumbnail.scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val isVideo = medium.isVideo()
            bindMediaIndicators(this, medium, isVideo, isSelected)
            bindMediaLabels(this, medium, isVideo)
            bindMediaThumbnail(this, medium)
        }
    }

    private fun bindMediaIndicators(
        itemBinding: MediaItemBinding,
        medium: Medium,
        isVideo: Boolean,
        isSelected: Boolean
    ) {
        itemBinding.apply {
            favorite.beVisibleIf(medium.isFavorite && markFavoriteItems)
            val isPortrait = !isVideo && medium.isPortrait()
            playPortraitOutline?.beVisibleIf(isVideo || (isPortrait && showFileTypes))
            if (isVideo) {
                playPortraitOutline?.setImageResource(
                    if (isListViewType) {
                        org.fossify.commons.R.drawable.ic_play_outline_vector
                    } else {
                        org.fossify.commons.R.drawable.ic_play_vector
                    }
                )
            } else if (isPortrait && showFileTypes) {
                playPortraitOutline?.setImageResource(R.drawable.ic_portrait_photo_vector)
            }
            mediumCheck.beVisibleIf(isSelected)
            if (isListViewType) {
                mediaItemHolder.isSelected = isSelected
            }
        }
    }

    private fun bindMediaLabels(itemBinding: MediaItemBinding, medium: Medium, isVideo: Boolean) {
        itemBinding.apply {
            val binDaysLeftLabel = if (showBinDaysLeft) getBinDaysLeftLabel(medium) else null
            fileType?.let { bindFileType(it, medium, binDaysLeftLabel) }

            val showName = displayFilenames || isListViewType
            mediumName.beVisibleIf(showName)
            if (showName) {
                mediumName.text = medium.name
                mediumName.tag = medium.path
            }

            val showVideoLabel = isVideo && (showVideoDurationConfig || binDaysLeftLabel != null)
            if (showVideoLabel) {
                videoDuration?.text = binDaysLeftLabel ?: DurationFormatCache.format(medium.videoDuration)
            }
            videoDuration?.beVisibleIf(showVideoLabel)
        }
    }

    private fun bindFileType(fileType: TextView, medium: Medium, binDaysLeftLabel: String?) {
        if (binDaysLeftLabel != null) {
            fileType.text = binDaysLeftLabel
            fileType.beVisible()
        } else if (showFileTypes && (medium.isGIF() || medium.isRaw() || medium.isSVG())) {
            fileType.setText(
                when (medium.type) {
                    TYPE_GIFS -> R.string.gif
                    TYPE_RAWS -> R.string.raw
                    else -> R.string.svg
                }
            )
            fileType.beVisible()
        } else {
            fileType.beGone()
        }
    }

    private fun getBinDaysLeftLabel(medium: Medium): String {
        val daysLeft = RecycleBinCleaner.getDaysLeft(medium.deletedTS, System.currentTimeMillis())
        return binDaysLeftLabels[daysLeft]
            ?: resources.getQuantityString(org.fossify.commons.R.plurals.days, daysLeft, daysLeft)
                .also { binDaysLeftLabels[daysLeft] = it }
    }

    private fun bindMediaThumbnail(itemBinding: MediaItemBinding, medium: Medium) {
        itemBinding.apply {
            var pathToLoad = medium.path
            if (hasOTGConnected && root.context.isPathOnOTG(pathToLoad)) {
                pathToLoad = pathToLoad.getOTGPublicPath(root.context)
            }
            activity.loadImage(
                type = medium.type,
                path = pathToLoad,
                target = mediumThumbnail,
                horizontalScroll = scrollHorizontally,
                animateGifs = animateGifs,
                cropThumbnails = cropThumbnails,
                roundCorners = roundedCornersMode,
                signature = medium.getKey(),
                skipMemoryCacheAtPaths = rotatedImagePaths,
                requestManager = glideRequestManager,
                mediaStoreId = medium.mediaStoreId,
                thumbnailSizePx = bucketSizePx,
                placeholder = placeholderDrawable,
                onError = {
                    mediumThumbnail.scaleType = ImageView.ScaleType.CENTER
                    mediumThumbnail.setImageDrawable(warningDrawable)
                }
            )
        }
    }

    private fun setupSection(sectionBinding: ThumbnailSectionBinding, section: ThumbnailSection) {
        if (sectionBinding.thumbnailSection.currentTextColor != textColor) {
            sectionBinding.thumbnailSection.setTextColor(textColor)
        }
        sectionBinding.thumbnailSection.text = section.title
    }

    override fun onChange(position: Int): String {
        var realIndex = position
        if (isASectionTitle(position)) {
            realIndex++
        }

        return (peekItem(realIndex) as? Medium)?.getBubbleText(sorting, activity, dateFormat, timeFormat) ?: ""
    }
}
