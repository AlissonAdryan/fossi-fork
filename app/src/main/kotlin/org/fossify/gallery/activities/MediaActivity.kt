package org.fossify.gallery.activities

import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.annotation.WorkerThread
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.insertSeparators
import androidx.paging.map
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.SimpleTarget
import com.bumptech.glide.request.transition.Transition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.dialogs.CreateNewFolderDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.appLockManager
import org.fossify.commons.extensions.areSystemAnimationsEnabled
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.deleteFiles
import org.fossify.commons.extensions.getDoesFilePathExist
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getIsPathDirectory
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.getTimeFormat
import org.fossify.commons.extensions.handleHiddenFolderPasswordProtection
import org.fossify.commons.extensions.handleLockedFolderOpening
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.isExternalStorageManager
import org.fossify.commons.extensions.isGone
import org.fossify.commons.extensions.isMediaFile
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.commons.extensions.isVideoFast
import org.fossify.commons.extensions.isVisible
import org.fossify.commons.extensions.recycleBinPath
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.FAVORITES
import org.fossify.commons.helpers.IS_FROM_GALLERY
import org.fossify.commons.helpers.REQUEST_EDIT_IMAGE
import org.fossify.commons.helpers.SORT_BY_RANDOM
import org.fossify.commons.helpers.VIEW_TYPE_GRID
import org.fossify.commons.helpers.VIEW_TYPE_LIST
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isRPlus
import org.fossify.commons.models.FileDirItem
import org.fossify.commons.models.RadioItem
import org.fossify.commons.views.MyGridLayoutManager
import org.fossify.commons.views.MyRecyclerView
import org.fossify.gallery.R
import org.fossify.gallery.adapters.MediaAdapter
import org.fossify.gallery.asynctasks.GetMediaAsynctask
import org.fossify.gallery.databinding.ActivityMediaBinding
import org.fossify.gallery.dialogs.ChangeGroupingDialog
import org.fossify.gallery.dialogs.ChangeSortingDialog
import org.fossify.gallery.dialogs.ChangeViewTypeDialog
import org.fossify.gallery.dialogs.FilterMediaDialog
import org.fossify.gallery.dialogs.GrantAllFilesDialog
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.directoryDB
import org.fossify.gallery.extensions.emptyAndDisableTheRecycleBin
import org.fossify.gallery.extensions.emptyTheRecycleBin
import org.fossify.gallery.extensions.favoritesDB
import org.fossify.gallery.extensions.getCachedMedia
import org.fossify.gallery.extensions.getHumanizedFilename
import org.fossify.gallery.extensions.isDownloadsFolder
import org.fossify.gallery.extensions.launchAbout
import org.fossify.gallery.extensions.launchCamera
import org.fossify.gallery.extensions.launchSettings
import org.fossify.gallery.extensions.launchGesturePlayer
import org.fossify.gallery.extensions.mediaDB
import org.fossify.gallery.extensions.movePathsInRecycleBin
import org.fossify.gallery.extensions.openPath
import org.fossify.gallery.extensions.openRecycleBin
import org.fossify.gallery.extensions.rescanFolderMediaSync
import org.fossify.gallery.extensions.resolveBlockedParentPaths
import org.fossify.gallery.extensions.restoreRecycleBinPaths
import org.fossify.gallery.extensions.showRecycleBinEmptyingDialog
import org.fossify.gallery.extensions.showRestoreConfirmationDialog
import org.fossify.gallery.extensions.tryDeleteFileDirItem
import org.fossify.gallery.extensions.updateWidgets
import com.qtalk.recyclerviewfastscroller.RecyclerViewFastScroller
import org.fossify.gallery.helpers.DB_DELETE_BATCH_SIZE
import org.fossify.gallery.helpers.DIRECTORY
import org.fossify.gallery.helpers.DeviceTierProfile
import org.fossify.gallery.helpers.FastAlphanumericComparator
import org.fossify.gallery.helpers.GROUP_BY_EXTENSION
import org.fossify.gallery.helpers.GROUP_BY_NONE
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.GET_ANY_INTENT
import org.fossify.gallery.helpers.GET_IMAGE_INTENT
import org.fossify.gallery.helpers.GET_VIDEO_INTENT
import org.fossify.gallery.helpers.GlideScrollThrottleListener
import org.fossify.gallery.helpers.GridSpacingItemDecoration
import org.fossify.gallery.helpers.GridThumbnailPreloader
import org.fossify.gallery.helpers.IS_IN_RECYCLE_BIN
import org.fossify.gallery.helpers.MAX_COLUMN_COUNT
import org.fossify.gallery.helpers.MediaFetcher
import org.fossify.gallery.helpers.MediaPagingQueryBuilder
import org.fossify.gallery.helpers.MediaQuerySpec
import org.fossify.gallery.helpers.MediaSearchQueryBuilder
import org.fossify.gallery.helpers.MediaSeparatorMapper
import org.fossify.gallery.helpers.MediaSyncEngine
import org.fossify.gallery.helpers.PAGING_MAX_SIZE
import org.fossify.gallery.helpers.PAGING_PAGE_SIZE
import org.fossify.gallery.helpers.PAGING_PREFETCH_DISTANCE
import org.fossify.gallery.helpers.PATH
import org.fossify.gallery.helpers.PICKED_PATHS
import org.fossify.gallery.helpers.RANDOM_SEED
import org.fossify.gallery.helpers.RECYCLE_BIN
import org.fossify.gallery.helpers.SEARCH_DEBOUNCE_MS
import org.fossify.gallery.helpers.SEARCH_QUERY
import org.fossify.gallery.helpers.SET_WALLPAPER_INTENT
import org.fossify.gallery.helpers.SHOW_ALL
import org.fossify.gallery.helpers.SHOW_FAVORITES
import org.fossify.gallery.helpers.SHOW_RECYCLE_BIN
import org.fossify.gallery.helpers.SHOW_TEMP_HIDDEN_DURATION
import org.fossify.gallery.helpers.SKIP_AUTHENTICATION
import org.fossify.gallery.helpers.SLIDESHOW_START_ON_ENTER
import org.fossify.gallery.helpers.SqlQuerySpec
import org.fossify.gallery.helpers.VIDEO_PLAYER_APP
import org.fossify.gallery.helpers.VIDEO_PLAYER_SYSTEM
import org.fossify.gallery.interfaces.MediaOperationsListener
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection
import java.io.File
import java.io.IOException

class MediaActivity : SimpleActivity(), MediaOperationsListener {
    override var isSearchBarEnabled = true

    private var mPath = ""
    private var mIsGetImageIntent = false
    private var mIsGetVideoIntent = false
    private var mIsGetAnyIntent = false
    private var mIsGettingMedia = false
    private var mAllowPickingMultiple = false
    private var mShowAll = false
    private var mLoadedInitialPhotos = false
    private var mShowLoadingIndicator = true
    private var mWasFullscreenViewOpen = false
    private var mLastSearchedText = ""
    private var mUsingPaging = true
    private var mHasLoadedOnce = false
    private var mInitialSyncDone = false
    private var mRandomSeed = System.nanoTime()
    private val searchQueryFlow = MutableStateFlow("")
    private val queryRevisionFlow = MutableStateFlow(0L)
    private var mPagingJob: Job? = null
    private var mLegacyMedia = ArrayList<ThumbnailItem>()
    private var mTempShowHiddenHandler = Handler()
    private var mCurrAsyncTask: GetMediaAsynctask? = null
    private var mZoomListener: MyRecyclerView.MyZoomListener? = null
    private var mScrollThrottleListener: GlideScrollThrottleListener? = null
    private var mThumbnailPreloader: GridThumbnailPreloader? = null

    private var mStoredAnimateGifs = true
    private var mStoredCropThumbnails = true
    private var mStoredScrollHorizontally = true
    private var mStoredShowFileTypes = true
    private var mStoredRoundedCorners = false
    private var mStoredMarkFavoriteItems = true
    private var mStoredTextColor = 0
    private var mStoredPrimaryColor = 0
    private var mStoredThumbnailSpacing = 0

    private val binding by viewBinding(ActivityMediaBinding::inflate)

    companion object {
        private const val GRID_ITEM_VIEW_CACHE_SIZE = 12
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        intent.apply {
            mIsGetImageIntent = getBooleanExtra(GET_IMAGE_INTENT, false)
            mIsGetVideoIntent = getBooleanExtra(GET_VIDEO_INTENT, false)
            mIsGetAnyIntent = getBooleanExtra(GET_ANY_INTENT, false)
            mAllowPickingMultiple = getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        }

        binding.mediaRefreshLayout.setOnRefreshListener {
            mRandomSeed = System.nanoTime()
            getMedia(forceRescan = true)
        }
        try {
            mPath = intent.getStringExtra(DIRECTORY) ?: ""
        } catch (e: Exception) {
            showErrorToast(e)
            finish()
            return
        }

        setupOptionsMenu()
        refreshMenuItems()
        storeStateVariables()
        configureRecyclerView()
        setupEdgeToEdge(
            padTopSystem = listOf(binding.mediaMenu),
            padBottomImeAndSystem = listOf(binding.mediaGrid)
        )

        registerFileUpdateListener()
        observeSearchQueries()

        binding.mediaEmptyTextPlaceholder2.setOnClickListener {
            showFilterMediaDialog()
        }

        updateWidgets()
    }

    private fun configureRecyclerView() {
        binding.mediaGrid.apply {
            setHasFixedSize(true)
            setItemViewCacheSize(GRID_ITEM_VIEW_CACHE_SIZE)
            recycledViewPool.setMaxRecycledViews(
                MediaAdapter.ITEM_MEDIUM_PHOTO,
                MediaAdapter.MAX_RECYCLED_PHOTO_VIEWS
            )
            recycledViewPool.setMaxRecycledViews(
                MediaAdapter.ITEM_MEDIUM_VIDEO_PORTRAIT,
                MediaAdapter.MAX_RECYCLED_VIDEO_VIEWS
            )
            if (DeviceTierProfile.isLowTier) {
                layoutAnimation = null
            }
        }
    }

    private fun attachScrollOptimizations(adapter: MediaAdapter) {
        mScrollThrottleListener?.let { binding.mediaGrid.removeOnScrollListener(it) }
        mThumbnailPreloader?.let { binding.mediaGrid.removeOnScrollListener(it) }

        val throttle = GlideScrollThrottleListener(adapter.glideRequestManager)
        val preloader = GridThumbnailPreloader(
            requestManager = adapter.glideRequestManager,
            throttleListener = throttle,
            itemCountProvider = { adapter.itemCount },
            modelProvider = adapter::getPreloadModel,
            optionsProvider = adapter::getPreloadOptions,
            bucketSizeProvider = { adapter.bucketSizePx },
            signatureProvider = adapter::getPreloadSignature
        )
        mScrollThrottleListener = throttle
        mThumbnailPreloader = preloader
        binding.mediaGrid.addOnScrollListener(throttle)
        binding.mediaGrid.addOnScrollListener(preloader)
        binding.mediaFastscroller.setHandleStateListener(object : RecyclerViewFastScroller.HandleStateListener {
            override fun onEngaged() {
                throttle.setFastScrolling(true)
            }

            override fun onDragged(offset: Float, postion: Int) = Unit

            override fun onReleased() {
                throttle.setFastScrolling(false)
            }
        })
    }

    override fun onStart() {
        super.onStart()
        mTempShowHiddenHandler.removeCallbacksAndMessages(null)
    }

    override fun onResume() {
        super.onResume()
        updateMenuColors()
        if (mStoredAnimateGifs != config.animateGifs) {
            getMediaAdapter()?.updateAnimateGifs(config.animateGifs)
        }

        if (mStoredCropThumbnails != config.cropThumbnails) {
            getMediaAdapter()?.updateCropThumbnails(config.cropThumbnails)
        }

        if (mStoredScrollHorizontally != config.scrollHorizontally) {
            mLoadedInitialPhotos = false
            resetPagingAndAdapter()
            getMedia()
        }

        if (mStoredShowFileTypes != config.showThumbnailFileTypes) {
            getMediaAdapter()?.updateShowFileTypes(config.showThumbnailFileTypes)
        }

        if (mStoredTextColor != getProperTextColor()) {
            getMediaAdapter()?.updateTextColor(getProperTextColor())
        }

        val primaryColor = getProperPrimaryColor()
        if (mStoredPrimaryColor != primaryColor) {
            getMediaAdapter()?.updatePrimaryColor()
        }

        if (
            mStoredThumbnailSpacing != config.thumbnailSpacing
            || mStoredRoundedCorners != config.fileRoundedCorners
            || mStoredMarkFavoriteItems != config.markFavoriteItems
        ) {
            resetPagingAndAdapter()
            if (mUsingPaging) {
                getMedia()
            } else {
                setupAdapter()
            }
        }

        refreshMenuItems()

        binding.mediaFastscroller.updateColors(primaryColor)
        binding.mediaRefreshLayout.isEnabled = config.enablePullToRefresh
        getMediaAdapter()?.apply {
            dateFormat = config.dateFormat
            timeFormat = getTimeFormat()
        }

        binding.loadingIndicator.setIndicatorColor(getProperPrimaryColor())
        binding.mediaEmptyTextPlaceholder.setTextColor(getProperTextColor())
        binding.mediaEmptyTextPlaceholder2.setTextColor(getProperPrimaryColor())
        binding.mediaEmptyTextPlaceholder2.bringToFront()

        // do not refresh Random sorted files after opening a fullscreen image and going Back
        val pathToUse = if (mShowAll) SHOW_ALL else mPath
        val isRandomSorting = config.getFolderSorting(pathToUse) and SORT_BY_RANDOM != 0
        if (!mHasLoadedOnce || !isRandomSorting || !mWasFullscreenViewOpen) {
            if (shouldSkipAuthentication()) {
                tryLoadGallery()
            } else {
                handleLockedFolderOpening(mPath) { success ->
                    if (success) {
                        tryLoadGallery()
                    } else {
                        finish()
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        mIsGettingMedia = false
        binding.mediaRefreshLayout.isRefreshing = false
        storeStateVariables()

        if (!mUsingPaging && mLegacyMedia.isNotEmpty()) {
            mCurrAsyncTask?.stopFetching()
        }
    }

    override fun onStop() {
        super.onStop()

        if (config.temporarilyShowHidden || config.tempSkipDeleteConfirmation) {
            mTempShowHiddenHandler.postDelayed({
                config.temporarilyShowHidden = false
                config.tempSkipDeleteConfirmation = false
                config.tempSkipRecycleBin = false
            }, SHOW_TEMP_HIDDEN_DURATION)
        } else {
            mTempShowHiddenHandler.removeCallbacksAndMessages(null)
        }
    }

    override fun onDestroy() {
        unregisterFileUpdateListener()
        mPagingJob?.cancel()
        mPagingJob = null
        if (config.showAll && !isChangingConfigurations) {
            config.temporarilyShowHidden = false
            config.tempSkipDeleteConfirmation = false
            config.tempSkipRecycleBin = false
        }

        mTempShowHiddenHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onMediaStoreChanged() {
        val pathToUse = if (mShowAll) SHOW_ALL else mPath
        if (!isDestroyed && config.getFolderSorting(pathToUse) and SORT_BY_RANDOM == 0) {
            getMedia()
        }
    }

    override fun onBackPressedCompat(): Boolean {
        return if (binding.mediaMenu.isSearchOpen) {
            binding.mediaMenu.closeSearch()
            true
        } else {
            if (config.showAll) {
                appLockManager.lock()
            }

            false
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, resultData: Intent?) {
        if (requestCode == REQUEST_EDIT_IMAGE) {
            if (resultCode == RESULT_OK && resultData != null) {
                if (!mUsingPaging) {
                    mLegacyMedia.clear()
                }
                refreshItems()
            }
        }
        super.onActivityResult(requestCode, resultCode, resultData)
    }

    private fun refreshMenuItems() {
        val isDefaultFolder = !config.defaultFolder.isEmpty()
                && File(config.defaultFolder).compareTo(File(mPath)) == 0

        binding.mediaMenu.requireToolbar().menu.apply {
            findItem(R.id.group).isVisible = !config.scrollHorizontally

            findItem(R.id.empty_recycle_bin).isVisible = mPath == RECYCLE_BIN
            findItem(R.id.empty_disable_recycle_bin).isVisible = mPath == RECYCLE_BIN
            findItem(R.id.restore_all_files).isVisible = mPath == RECYCLE_BIN

            findItem(R.id.folder_view).isVisible = mShowAll
            findItem(R.id.open_camera).isVisible = mShowAll
            findItem(R.id.about).isVisible = mShowAll
            findItem(R.id.create_new_folder).isVisible =
                !mShowAll && mPath != RECYCLE_BIN && mPath != FAVORITES
            findItem(R.id.open_recycle_bin).isVisible = config.useRecycleBin && mPath != RECYCLE_BIN

            findItem(R.id.temporarily_show_hidden).isVisible = !config.shouldShowHidden
            findItem(R.id.stop_showing_hidden).isVisible =
                (!isRPlus() || isExternalStorageManager()) && config.temporarilyShowHidden

            findItem(R.id.set_as_default_folder).isVisible = !isDefaultFolder
            findItem(R.id.unset_as_default_folder).isVisible = isDefaultFolder

            val viewType = config.getFolderViewType(if (mShowAll) SHOW_ALL else mPath)
            findItem(R.id.column_count).isVisible = viewType == VIEW_TYPE_GRID
            findItem(R.id.toggle_filename).isVisible = viewType == VIEW_TYPE_GRID
        }
    }

    private fun setupOptionsMenu() {
        binding.mediaMenu.requireToolbar().inflateMenu(R.menu.menu_media)
        binding.mediaMenu.toggleHideOnScroll(!config.scrollHorizontally)
        binding.mediaMenu.setupMenu()

        binding.mediaMenu.onSearchTextChangedListener = { text ->
            mLastSearchedText = text
            searchQueryChanged(text)
            binding.mediaRefreshLayout.isEnabled = text.isEmpty() && config.enablePullToRefresh
        }

        binding.mediaMenu.requireToolbar().setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.sort -> showSortingDialog()
                R.id.filter -> showFilterMediaDialog()
                R.id.empty_recycle_bin -> emptyRecycleBin()
                R.id.empty_disable_recycle_bin -> emptyAndDisableRecycleBin()
                R.id.restore_all_files -> restoreAllFiles()
                R.id.toggle_filename -> toggleFilenameVisibility()
                R.id.open_camera -> launchCamera()
                R.id.folder_view -> switchToFolderView()
                R.id.change_view_type -> changeViewType()
                R.id.group -> showGroupByDialog()
                R.id.create_new_folder -> createNewFolder()
                R.id.open_recycle_bin -> openRecycleBin()
                R.id.temporarily_show_hidden -> tryToggleTemporarilyShowHidden()
                R.id.stop_showing_hidden -> tryToggleTemporarilyShowHidden()
                R.id.column_count -> changeColumnCount()
                R.id.set_as_default_folder -> setAsDefaultFolder()
                R.id.unset_as_default_folder -> unsetAsDefaultFolder()
                R.id.slideshow -> startSlideshow()
                R.id.settings -> launchSettings()
                R.id.about -> launchAbout()
                else -> return@setOnMenuItemClickListener false
            }
            return@setOnMenuItemClickListener true
        }
    }

    private fun startSlideshow() {
        val firstPath = getMediaAdapter()?.firstLoadedMedium()?.path
            ?: (mLegacyMedia.firstOrNull { it is Medium } as? Medium)?.path
            ?: return
        hideKeyboard()
        Intent(this, ViewPagerActivity::class.java).apply {
            putExtra(SKIP_AUTHENTICATION, shouldSkipAuthentication())
            putExtra(PATH, firstPath)
            putExtra(DIRECTORY, mPath)
            putExtra(SEARCH_QUERY, mLastSearchedText)
            putExtra(RANDOM_SEED, mRandomSeed)
            putExtra(SHOW_ALL, mShowAll)
            putExtra(SHOW_FAVORITES, mPath == FAVORITES)
            putExtra(SHOW_RECYCLE_BIN, mPath == RECYCLE_BIN)
            putExtra(IS_FROM_GALLERY, true)
            putExtra(SLIDESHOW_START_ON_ENTER, true)
            startActivity(this)
        }
    }

    private fun updateMenuColors() {
        binding.mediaMenu.updateColors()
    }

    private fun storeStateVariables() {
        mStoredTextColor = getProperTextColor()
        mStoredPrimaryColor = getProperPrimaryColor()
        config.apply {
            mStoredAnimateGifs = animateGifs
            mStoredCropThumbnails = cropThumbnails
            mStoredScrollHorizontally = scrollHorizontally
            mStoredShowFileTypes = showThumbnailFileTypes
            mStoredMarkFavoriteItems = markFavoriteItems
            mStoredThumbnailSpacing = thumbnailSpacing
            mStoredRoundedCorners = fileRoundedCorners
            mShowAll = showAll && mPath != RECYCLE_BIN
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeSearchQueries() {
        lifecycleScope.launch {
            searchQueryFlow
                .debounce(SEARCH_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collectLatest { text ->
                    if (mUsingPaging) {
                        return@collectLatest
                    }
                    val grouped = withContext(GalleryDispatchers.cpuCompute) {
                        filterAndGroupMedia(text)
                    }
                    if (grouped.isEmpty()) {
                        binding.mediaEmptyTextPlaceholder.text =
                            getString(org.fossify.commons.R.string.no_items_found)
                        binding.mediaEmptyTextPlaceholder.beVisible()
                        binding.mediaFastscroller.beGone()
                    } else {
                        binding.mediaEmptyTextPlaceholder.beGone()
                        binding.mediaFastscroller.beVisible()
                    }

                    handleGridSpacing(grouped)
                    getMediaAdapter()?.updateMedia(grouped)
                }
        }
    }

    private fun filterAndGroupMedia(rawText: String): ArrayList<ThumbnailItem> {
        return try {
            val normalizedQuery = FastAlphanumericComparator.normalizeForSort(rawText.trim())
            val mediaSnapshot = ArrayList(mLegacyMedia)
            if (normalizedQuery.isEmpty()) {
                return mediaSnapshot
            }
            val matched = ArrayList<Pair<Medium, Boolean>>()
            for (item in mediaSnapshot.filterIsInstance<Medium>()) {
                val normalizedName = FastAlphanumericComparator.normalizeForSort(item.name)
                if (normalizedName.contains(normalizedQuery)) {
                    matched.add(item to !normalizedName.startsWith(normalizedQuery))
                }
            }
            matched.sortBy { it.second }
            val filtered = matched.mapTo(ArrayList(matched.size)) { it.first }
            MediaFetcher(applicationContext).groupMedia(media = filtered, path = mPath)
        } catch (_: Exception) {
            ArrayList()
        }
    }

    private fun searchQueryChanged(text: String) {
        searchQueryFlow.value = text
    }

    private fun tryLoadGallery() {
        requestMediaPermissions {
            val dirName = when (mPath) {
                FAVORITES -> getString(org.fossify.commons.R.string.favorites)
                RECYCLE_BIN -> getString(org.fossify.commons.R.string.recycle_bin)
                config.OTGPath -> getString(org.fossify.commons.R.string.usb)
                else -> getHumanizedFilename(mPath)
            }

            val searchHint = if (mShowAll) {
                getString(org.fossify.commons.R.string.search_files)
            } else {
                getString(org.fossify.commons.R.string.search_in_placeholder, dirName)
            }

            binding.mediaMenu.updateHintText(searchHint)
            if (!mShowAll) {
                binding.mediaMenu.toggleForceArrowBackIcon(true)
                binding.mediaMenu.onNavigateBackClickListener = {
                    performDefaultBack()
                }
            }

            if (mShowLoadingIndicator) {
                binding.loadingIndicator.show()
                mShowLoadingIndicator = false
            }

            getMedia()
            setupLayoutManager()
        }
    }

    private fun getMediaAdapter() = binding.mediaGrid.adapter as? MediaAdapter

    private fun setupAdapter() {
        if (mUsingPaging) {
            ensurePagingAdapter()
            return
        }
        if (!mShowAll && isDirEmpty()) {
            return
        }

        val currAdapter = binding.mediaGrid.adapter
        if (currAdapter == null) {
            attachLegacyAdapter()
        } else if (mLastSearchedText.isEmpty()) {
            (currAdapter as MediaAdapter).updateMedia(mLegacyMedia)
            handleGridSpacing()
        } else {
            searchQueryChanged(mLastSearchedText)
        }

        setupScrollDirection()
    }

    private fun attachLegacyAdapter() {
        initZoomListener()
        MediaAdapter(
            activity = this,
            media = mLegacyMedia.clone() as ArrayList<ThumbnailItem>,
            listener = this,
            isAGetIntent = mIsGetImageIntent || mIsGetVideoIntent || mIsGetAnyIntent,
            allowMultiplePicks = mAllowPickingMultiple,
            path = mPath,
            recyclerView = binding.mediaGrid,
            usePaging = false
        ) {
            if (it is Medium && !isFinishing) {
                itemClicked(it.path)
            }
        }.apply {
            setupZoomListener(mZoomListener)
            binding.mediaGrid.adapter = this
            attachScrollOptimizations(this)
        }
        maybeScheduleListAnimation()
        setupLayoutManager()
        handleGridSpacing()
    }

    private fun maybeScheduleListAnimation() {
        val viewType = config.getFolderViewType(if (mShowAll) SHOW_ALL else mPath)
        if (viewType == VIEW_TYPE_LIST && areSystemAnimationsEnabled && !DeviceTierProfile.isLowTier) {
            binding.mediaGrid.scheduleLayoutAnimation()
        }
    }

    private fun shouldUsePaging(): Boolean {
        if (mPath.isNotEmpty() && isPathOnOTG(mPath)) {
            return false
        }
        val pathToUse = if (mShowAll) SHOW_ALL else mPath
        val grouping = config.getFolderGrouping(pathToUse)
        return config.scrollHorizontally || grouping and GROUP_BY_EXTENSION == 0
    }

    private fun resetPagingAndAdapter() {
        mPagingJob?.cancel()
        mPagingJob = null
        binding.mediaGrid.adapter = null
    }

    private fun ensurePagingAdapter(): MediaAdapter {
        val existing = getMediaAdapter()
        if (existing != null && existing.usePaging) {
            return existing
        }
        initZoomListener()
        val adapter = MediaAdapter(
            activity = this,
            media = ArrayList(),
            listener = this,
            isAGetIntent = mIsGetImageIntent || mIsGetVideoIntent || mIsGetAnyIntent,
            allowMultiplePicks = mAllowPickingMultiple,
            path = mPath,
            recyclerView = binding.mediaGrid,
            usePaging = true
        ) {
            if (it is Medium && !isFinishing) {
                itemClicked(it.path)
            }
        }
        adapter.addLoadStateListener { loadStates ->
            if (loadStates.refresh is LoadState.NotLoading) {
                onPagingLoadFinished(adapter)
            }
        }
        adapter.setupZoomListener(mZoomListener)
        binding.mediaGrid.adapter = adapter
        attachScrollOptimizations(adapter)
        maybeScheduleListAnimation()
        setupLayoutManager()
        handleGridSpacing()
        setupScrollDirection()
        return adapter
    }

    private fun onPagingLoadFinished(adapter: MediaAdapter) {
        val isEmpty = adapter.itemCount == 0
        if (!isEmpty || mInitialSyncDone || mLastSearchedText.isNotEmpty()) {
            binding.loadingIndicator.hide()
            binding.mediaRefreshLayout.isRefreshing = false
        }
        val showEmpty = isEmpty && (mInitialSyncDone || mLastSearchedText.isNotEmpty())
        binding.mediaEmptyTextPlaceholder.beVisibleIf(showEmpty)
        binding.mediaEmptyTextPlaceholder2.beVisibleIf(showEmpty && mLastSearchedText.isEmpty())
        if (showEmpty) {
            binding.mediaEmptyTextPlaceholder.text = if (mLastSearchedText.isNotEmpty()) {
                getString(org.fossify.commons.R.string.no_items_found)
            } else {
                getString(R.string.no_media_with_filters)
            }
        }
        binding.mediaFastscroller.beVisibleIf(!showEmpty)
        val shouldHandleEmpty = isEmpty && mInitialSyncDone && mLastSearchedText.isEmpty()
        if (shouldHandleEmpty && !mShowAll) {
            handleEmptyPagedDirectory()
        }
    }

    private fun handleEmptyPagedDirectory() {
        if (config.filterMedia <= 0) {
            return
        }
        if (mPath != FAVORITES && mPath != RECYCLE_BIN) {
            deleteDirectoryIfEmpty()
            deleteDBDirectory()
        }
        if (mPath == FAVORITES) {
            GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
                try {
                    directoryDB.deleteDirPath(FAVORITES)
                } catch (_: Exception) {
                }
            }
        }
        if (mPath == RECYCLE_BIN) {
            binding.mediaEmptyTextPlaceholder.setText(org.fossify.commons.R.string.no_items_found)
            binding.mediaEmptyTextPlaceholder.beVisible()
            binding.mediaEmptyTextPlaceholder2.beGone()
        } else {
            finish()
        }
    }

    private fun setupScrollDirection() {
        val viewType = config.getFolderViewType(if (mShowAll) SHOW_ALL else mPath)
        val scrollHorizontally = config.scrollHorizontally && viewType == VIEW_TYPE_GRID
        binding.mediaFastscroller.setScrollVertically(!scrollHorizontally)
    }

    private fun showSortingDialog() {
        ChangeSortingDialog(this, false, true, mPath) {
            mLoadedInitialPhotos = false
            mRandomSeed = System.nanoTime()
            resetPagingAndAdapter()
            getMedia()
        }
    }

    private fun showFilterMediaDialog() {
        FilterMediaDialog(this) {
            mLoadedInitialPhotos = false
            binding.mediaRefreshLayout.isRefreshing = true
            resetPagingAndAdapter()
            getMedia()
        }
    }

    private fun emptyRecycleBin() {
        showRecycleBinEmptyingDialog {
            emptyTheRecycleBin {
                finish()
            }
        }
    }

    private fun emptyAndDisableRecycleBin() {
        showRecycleBinEmptyingDialog {
            emptyAndDisableTheRecycleBin {
                finish()
            }
        }
    }

    private fun restoreAllFiles() {
        lifecycleScope.launch(GalleryDispatchers.ioMediaStore) {
            val paths = try {
                mediaDB.getDeletedMediaPaths().mapTo(ArrayList()) {
                    File(recycleBinPath, it.removePrefix(RECYCLE_BIN)).toString()
                }
            } catch (_: Exception) {
                ArrayList()
            }
            if (paths.isEmpty() || isDestroyed) {
                return@launch
            }
            withContext(Dispatchers.Main) {
                showRestoreConfirmationDialog(paths.size) {
                    restoreRecycleBinPaths(paths) {
                        GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
                            try {
                                directoryDB.deleteDirPath(RECYCLE_BIN)
                            } catch (_: Exception) {
                            }
                        }
                        finish()
                    }
                }
            }
        }
    }

    private fun toggleFilenameVisibility() {
        config.displayFileNames = !config.displayFileNames
        getMediaAdapter()?.updateDisplayFilenames(config.displayFileNames)
    }

    private fun switchToFolderView() {
        hideKeyboard()
        config.showAll = false
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun changeViewType() {
        ChangeViewTypeDialog(this, false, mPath) {
            refreshMenuItems()
            setupLayoutManager()
            resetPagingAndAdapter()
            if (mUsingPaging) {
                getMedia()
            } else {
                setupAdapter()
            }
        }
    }

    private fun showGroupByDialog() {
        ChangeGroupingDialog(this, mPath) {
            mLoadedInitialPhotos = false
            resetPagingAndAdapter()
            getMedia()
        }
    }

    private fun deleteDirectoryIfEmpty() {
        if (config.deleteEmptyFolders) {
            val fileDirItem = FileDirItem(mPath, mPath.getFilenameFromPath(), true)
            if (!fileDirItem.isDownloadsFolder() && fileDirItem.isDirectory) {
                ensureBackgroundThread {
                    if (fileDirItem.getProperFileCount(this, true) == 0) {
                        tryDeleteFileDirItem(fileDirItem, true, true)
                    }
                }
            }
        }
    }

    private fun getMedia(forceRescan: Boolean = false) {
        mHasLoadedOnce = true
        mUsingPaging = shouldUsePaging()
        if (mUsingPaging) {
            mCurrAsyncTask?.stopFetching()
            ensurePagingAdapter()
            if (mPagingJob?.isActive != true) {
                startPagingPipeline()
            } else if (forceRescan) {
                queryRevisionFlow.value += 1L
            }
            triggerBackgroundSync(forceRescan)
            mLoadedInitialPhotos = true
            return
        }

        mPagingJob?.cancel()
        mPagingJob = null
        if (mIsGettingMedia) {
            return
        }

        mIsGettingMedia = true
        if (mLoadedInitialPhotos) {
            startAsyncTask()
        } else {
            getCachedMedia(
                mPath,
                mIsGetVideoIntent && !mIsGetImageIntent,
                mIsGetImageIntent && !mIsGetVideoIntent
            ) {
                if (it.isEmpty()) {
                    runOnUiThread {
                        binding.mediaRefreshLayout.isRefreshing = true
                    }
                } else {
                    gotMedia(it, true)
                }
                startAsyncTask()
            }
        }

        mLoadedInitialPhotos = true
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun startPagingPipeline() {
        mPagingJob?.cancel()
        mPagingJob = lifecycleScope.launch {
            combine(
                searchQueryFlow.debounce(SEARCH_DEBOUNCE_MS).distinctUntilChanged(),
                queryRevisionFlow
            ) { query, _ -> query }
                .flatMapLatest { query -> buildMediaPagingFlow(query) }
                .collectLatest { pagingData ->
                    getMediaAdapter()?.submitPagingData(pagingData)
                }
        }
    }

    private data class ResolvedMediaQuery(
        val sqlSpec: SqlQuerySpec,
        val totalCount: Int,
        val effectiveGrouping: Int,
        val sectionCounts: Map<String, Int>
    )

    private fun buildMediaPagingFlow(rawQuery: String): Flow<PagingData<ThumbnailItem>> = flow {
        val resolved = withContext(GalleryDispatchers.ioMediaStore) {
            resolveMediaQuery(rawQuery)
        }
        getMediaAdapter()?.setTotalMediaCount(resolved.totalCount)
        val mapper = MediaSeparatorMapper.fromContext(
            context = applicationContext,
            grouping = resolved.effectiveGrouping,
            sectionCounts = resolved.sectionCounts
        )
        val isRecycleBin = mPath == RECYCLE_BIN
        val binDir = recycleBinPath
        val pagerFlow = Pager(
            config = PagingConfig(
                pageSize = PAGING_PAGE_SIZE,
                prefetchDistance = PAGING_PREFETCH_DISTANCE,
                maxSize = PAGING_MAX_SIZE,
                enablePlaceholders = true
            )
        ) {
            mediaDB.getMediaPagingSource(resolved.sqlSpec.toSupportQuery())
        }.flow.map { pagingData ->
            val mapped = pagingData.map<Medium, ThumbnailItem> { medium ->
                if (isRecycleBin) {
                    medium.copy(path = File(binDir, medium.path.removePrefix(RECYCLE_BIN)).toString())
                } else {
                    medium
                }
            }
            if (mapper.isGroupingEnabled) {
                mapped.insertSeparators { before, after ->
                    mapper.separatorBetween(before as? Medium, after as? Medium)
                }
            } else {
                mapped
            }
        }
        emitAll(pagerFlow)
    }

    private fun resolveMediaQuery(rawQuery: String): ResolvedMediaQuery {
        val pathToUse = if (mShowAll) SHOW_ALL else mPath
        val sorting = config.getFolderSorting(pathToUse)
        val rawGrouping = config.getFolderGrouping(pathToUse)
        val effectiveGrouping = MediaPagingQueryBuilder.resolveEffectiveGrouping(
            rawGrouping,
            config.scrollHorizontally
        )
        val includeBlocked = mShowAll || (mPath == FAVORITES && !config.shouldShowHidden)
        val blocked = if (includeBlocked) resolveBlockedParentPaths(includeProtected = mShowAll) else emptyList()
        val mediaSpec = buildCurrentMediaQuerySpec(blocked, effectiveGrouping, sorting)
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            val pagedSql = MediaPagingQueryBuilder.buildPagedSql(mediaSpec)
            val total = safeCountMedia(pagedSql)
            val sectionCounts = loadSectionCounts(mediaSpec)
            return ResolvedMediaQuery(pagedSql, total, effectiveGrouping, sectionCounts)
        }

        val orderArgs = ArrayList<Any>()
        val customOrderBy = if (effectiveGrouping and GROUP_BY_NONE == 0) {
            MediaPagingQueryBuilder.buildOrderByClause(sorting, effectiveGrouping, mRandomSeed, orderArgs)
        } else {
            null
        }
        val (sqlSpec, total) = resolveMediaSearchSql(trimmed, mediaSpec, customOrderBy, orderArgs)
        return ResolvedMediaQuery(sqlSpec, total, effectiveGrouping, emptyMap())
    }

    private fun buildCurrentMediaQuerySpec(
        blocked: List<String>,
        effectiveGrouping: Int = MediaPagingQueryBuilder.resolveEffectiveGrouping(
            config.getFolderGrouping(if (mShowAll) SHOW_ALL else mPath),
            config.scrollHorizontally
        ),
        sorting: Int = config.getFolderSorting(if (mShowAll) SHOW_ALL else mPath)
    ): MediaQuerySpec {
        val allowedMask = resolveAllowedTypeMask()
        return MediaQuerySpec(
            path = mPath,
            showAll = mShowAll,
            allowedTypeMask = allowedMask,
            showHidden = config.shouldShowHidden,
            sorting = sorting,
            grouping = effectiveGrouping,
            scrollHorizontally = config.scrollHorizontally,
            blockedParentPaths = blocked,
            randomSeed = mRandomSeed
        )
    }

    private fun resolveAllowedTypeMask(): Int {
        val videosOnly = mIsGetVideoIntent && !mIsGetImageIntent
        val imagesOnly = mIsGetImageIntent && !mIsGetVideoIntent
        return when {
            videosOnly -> org.fossify.gallery.helpers.TYPE_VIDEOS
            imagesOnly -> org.fossify.gallery.helpers.TYPE_IMAGES
            else -> config.filterMedia
        }
    }

    private fun resolveMediaSearchSql(
        query: String,
        spec: MediaQuerySpec,
        customOrderBy: String?,
        customOrderByArgs: List<Any>
    ): Pair<SqlQuerySpec, Int> {
        val parsed = MediaSearchQueryBuilder.parseQuery(query)
        val scopedParent = if (!spec.showAll && spec.path != FAVORITES && spec.path != RECYCLE_BIN) {
            spec.path
        } else {
            null
        }
        val primary = MediaSearchQueryBuilder.buildPrimarySql(
            parsed = parsed,
            parentPath = scopedParent,
            allowedTypeMask = spec.allowedTypeMask,
            showHidden = spec.showHidden,
            limit = null,
            blockedParentPaths = spec.blockedParentPaths,
            favoritesOnlyScope = spec.path == FAVORITES,
            recycleBinOnly = spec.path == RECYCLE_BIN,
            customOrderBy = customOrderBy,
            customOrderByArgs = customOrderByArgs
        )
        val primaryCount = safeCountMedia(primary)
        if (primaryCount > 0) {
            return primary to primaryCount
        }
        val fallback = MediaSearchQueryBuilder.buildLikeFallbackSql(
            parsed = parsed,
            parentPath = scopedParent,
            allowedTypeMask = spec.allowedTypeMask,
            showHidden = spec.showHidden,
            limit = null,
            blockedParentPaths = spec.blockedParentPaths,
            favoritesOnlyScope = spec.path == FAVORITES,
            recycleBinOnly = spec.path == RECYCLE_BIN,
            customOrderBy = customOrderBy,
            customOrderByArgs = customOrderByArgs
        ) ?: return primary to 0
        return fallback to safeCountMedia(fallback)
    }

    private fun safeCountMedia(spec: SqlQuerySpec): Int {
        return try {
            mediaDB.countMediaRaw(MediaPagingQueryBuilder.buildCountSql(spec).toSupportQuery())
        } catch (_: Exception) {
            0
        }
    }

    private fun loadSectionCounts(spec: MediaQuerySpec): Map<String, Int> {
        val countSql = MediaPagingQueryBuilder.buildSectionCountsSql(spec) ?: return emptyMap()
        return try {
            mediaDB.getSectionCountsRaw(countSql.toSupportQuery())
                .associate { it.sectionKey to it.itemCount }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun triggerBackgroundSync(forceRescan: Boolean) {
        lifecycleScope.launch(GalleryDispatchers.ioMediaStore) {
            if (mPath != RECYCLE_BIN) {
                syncMediaForCurrentPath(forceRescan)
            }
            mInitialSyncDone = true
            withContext(Dispatchers.Main) {
                if (!isDestroyed && mUsingPaging) {
                    binding.mediaRefreshLayout.isRefreshing = false
                    getMediaAdapter()?.takeIf { it.itemCount == 0 && mLastSearchedText.isEmpty() }?.let { adapter ->
                        onPagingLoadFinished(adapter)
                    }
                }
            }
        }
    }

    private suspend fun syncMediaForCurrentPath(forceRescan: Boolean) {
        val isSingleRealFolder = !mShowAll && mPath.isNotEmpty() && mPath != FAVORITES
        if (!isSingleRealFolder) {
            MediaSyncEngine.syncIncremental(applicationContext, forceFull = forceRescan)
            return
        }
        val emptyInDb = safeCountMedia(
            MediaPagingQueryBuilder.buildPagedSql(buildCurrentMediaQuerySpec(emptyList()))
        ) == 0
        if (shouldRescanSingleFolder(forceRescan, emptyInDb)) {
            rescanFolderMediaSync(mPath)
        } else {
            MediaSyncEngine.syncIncremental(applicationContext, forceFull = false)
        }
    }

    private fun shouldRescanSingleFolder(forceRescan: Boolean, emptyInDb: Boolean): Boolean {
        val needsFullFolderScan = forceRescan || emptyInDb
        return needsFullFolderScan || config.shouldShowHidden || config.includedFolders.isNotEmpty()
    }

    private fun startAsyncTask() {
        mCurrAsyncTask?.stopFetching()
        mCurrAsyncTask = GetMediaAsynctask(
            context = applicationContext,
            mPath = mPath,
            isPickImage = mIsGetImageIntent && !mIsGetVideoIntent,
            isPickVideo = mIsGetVideoIntent && !mIsGetImageIntent,
            showAll = mShowAll
        ) {
            ensureBackgroundThread {
                val oldMedia = mLegacyMedia.clone() as ArrayList<ThumbnailItem>
                val newMedia = it
                try {
                    gotMedia(newMedia, false)

                    // remove cached files that are no longer valid for whatever reason
                    val newPaths = HashSet<String>(newMedia.size)
                    for (item in newMedia) {
                        if (item is Medium) {
                            newPaths.add(item.path)
                        }
                    }
                    val pathsToDelete = ArrayList<String>()
                    for (item in oldMedia) {
                        val medium = item as? Medium ?: continue
                        if (!newPaths.contains(medium.path)) {
                            if (mPath == FAVORITES && getDoesFilePathExist(medium.path)) {
                                favoritesDB.deleteFavoritePath(medium.path)
                                mediaDB.updateFavorite(medium.path, false)
                            } else {
                                pathsToDelete.add(medium.path)
                            }
                        }
                    }
                    pathsToDelete.chunked(DB_DELETE_BATCH_SIZE).forEach { chunk ->
                        mediaDB.deleteMediaByPaths(chunk)
                    }
                } catch (_: Exception) {
                }
            }
        }

        mCurrAsyncTask!!.execute()
    }

    private fun isDirEmpty(): Boolean {
        return if (mLegacyMedia.isEmpty() && config.filterMedia > 0) {
            if (mPath != FAVORITES && mPath != RECYCLE_BIN) {
                deleteDirectoryIfEmpty()
                deleteDBDirectory()
            }

            if (mPath == FAVORITES) {
                ensureBackgroundThread {
                    directoryDB.deleteDirPath(FAVORITES)
                }
            }

            if (mPath == RECYCLE_BIN) {
                binding.mediaEmptyTextPlaceholder.setText(org.fossify.commons.R.string.no_items_found)
                binding.mediaEmptyTextPlaceholder.beVisible()
                binding.mediaEmptyTextPlaceholder2.beGone()
            } else {
                finish()
            }

            true
        } else {
            false
        }
    }

    private fun deleteDBDirectory() {
        ensureBackgroundThread {
            try {
                directoryDB.deleteDirPath(mPath)
            } catch (_: Exception) {
            }
        }
    }

    private fun createNewFolder() {
        CreateNewFolderDialog(this, mPath) {
            config.tempFolderPath = it
        }
    }

    private fun tryToggleTemporarilyShowHidden() {
        if (config.temporarilyShowHidden) {
            toggleTemporarilyShowHidden(false)
        } else {
            if (isRPlus() && !isExternalStorageManager()) {
                GrantAllFilesDialog(this)
            } else {
                handleHiddenFolderPasswordProtection {
                    toggleTemporarilyShowHidden(true)
                }
            }
        }
    }

    private fun toggleTemporarilyShowHidden(show: Boolean) {
        mLoadedInitialPhotos = false
        config.temporarilyShowHidden = show
        resetPagingAndAdapter()
        getMedia()
        refreshMenuItems()
    }

    private fun setupLayoutManager() {
        val viewType = config.getFolderViewType(if (mShowAll) SHOW_ALL else mPath)
        if (viewType == VIEW_TYPE_GRID) {
            setupGridLayoutManager()
        } else {
            setupListLayoutManager()
        }
    }

    private fun setupGridLayoutManager() {
        val layoutManager = binding.mediaGrid.layoutManager as MyGridLayoutManager
        if (config.scrollHorizontally) {
            layoutManager.orientation = RecyclerView.HORIZONTAL
            binding.mediaRefreshLayout.layoutParams = RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        } else {
            layoutManager.orientation = RecyclerView.VERTICAL
            binding.mediaRefreshLayout.layoutParams = RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        layoutManager.spanCount = config.mediaColumnCnt
        val adapter = getMediaAdapter()
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return if (adapter?.isASectionTitle(position) == true) {
                    layoutManager.spanCount
                } else {
                    1
                }
            }
        }
    }

    private fun setupListLayoutManager() {
        val layoutManager = binding.mediaGrid.layoutManager as MyGridLayoutManager
        layoutManager.spanCount = 1
        layoutManager.orientation = RecyclerView.VERTICAL
        binding.mediaRefreshLayout.layoutParams = RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        mZoomListener = null
    }

    private fun handleGridSpacing(media: ArrayList<ThumbnailItem> = mLegacyMedia) {
        val viewType = config.getFolderViewType(if (mShowAll) SHOW_ALL else mPath)
        if (viewType != VIEW_TYPE_GRID) {
            return
        }
        val spanCount = config.mediaColumnCnt
        val spacing = config.thumbnailSpacing
        val scrollHorizontally = config.scrollHorizontally
        val addSideSpacing = config.fileRoundedCorners
        val pagingAdapter = getMediaAdapter()?.takeIf { it.usePaging }
        val useGridPosition = if (pagingAdapter != null) {
            val effectiveGrouping = MediaPagingQueryBuilder.resolveEffectiveGrouping(
                config.getFolderGrouping(if (mShowAll) SHOW_ALL else mPath),
                scrollHorizontally
            )
            effectiveGrouping and GROUP_BY_NONE == 0
        } else {
            media.firstOrNull() is ThumbnailSection
        }

        val currentGridDecoration = if (binding.mediaGrid.itemDecorationCount > 0) {
            binding.mediaGrid.getItemDecorationAt(0) as? GridSpacingItemDecoration
        } else {
            null
        }
        if (currentGridDecoration != null &&
            currentGridDecoration.hasSameConfig(
                spanCount,
                spacing,
                scrollHorizontally,
                addSideSpacing,
                useGridPosition
            )
        ) {
            currentGridDecoration.items = media
            currentGridDecoration.itemProvider = pagingAdapter?.let { it::peekItem }
            return
        }

        if (currentGridDecoration != null) {
            binding.mediaGrid.removeItemDecoration(currentGridDecoration)
        }
        val newGridDecoration = GridSpacingItemDecoration(
            spanCount = spanCount,
            spacing = spacing,
            isScrollingHorizontally = scrollHorizontally,
            addSideSpacing = addSideSpacing,
            items = media,
            useGridPosition = useGridPosition,
            itemProvider = pagingAdapter?.let { it::peekItem }
        )
        binding.mediaGrid.addItemDecoration(newGridDecoration)
    }

    private fun initZoomListener() {
        val viewType = config.getFolderViewType(if (mShowAll) SHOW_ALL else mPath)
        if (viewType == VIEW_TYPE_GRID) {
            val layoutManager = binding.mediaGrid.layoutManager as MyGridLayoutManager
            mZoomListener = object : MyRecyclerView.MyZoomListener {
                override fun zoomIn() {
                    if (layoutManager.spanCount > 1) {
                        reduceColumnCount()
                        getMediaAdapter()?.finishActMode()
                    }
                }

                override fun zoomOut() {
                    if (layoutManager.spanCount < MAX_COLUMN_COUNT) {
                        increaseColumnCount()
                        getMediaAdapter()?.finishActMode()
                    }
                }
            }
        } else {
            mZoomListener = null
        }
    }

    private fun changeColumnCount() {
        val items = ArrayList<RadioItem>()
        for (i in 1..MAX_COLUMN_COUNT) {
            items.add(
                RadioItem(
                    id = i,
                    title = resources.getQuantityString(
                        org.fossify.commons.R.plurals.column_counts, i, i
                    )
                )
            )
        }

        val currentColumnCount = (binding.mediaGrid.layoutManager as MyGridLayoutManager).spanCount
        RadioGroupDialog(this, items, currentColumnCount) {
            val newColumnCount = it as Int
            if (currentColumnCount != newColumnCount) {
                config.mediaColumnCnt = newColumnCount
                columnCountChanged()
            }
        }
    }

    private fun increaseColumnCount() {
        config.mediaColumnCnt += 1
        columnCountChanged()
    }

    private fun reduceColumnCount() {
        config.mediaColumnCnt -= 1
        columnCountChanged()
    }

    private fun columnCountChanged() {
        (binding.mediaGrid.layoutManager as MyGridLayoutManager).spanCount = config.mediaColumnCnt
        handleGridSpacing()
        refreshMenuItems()
        getMediaAdapter()?.apply {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    private fun isSetWallpaperIntent() = intent.getBooleanExtra(SET_WALLPAPER_INTENT, false)

    private fun itemClicked(path: String) {
        hideKeyboard()
        if (isSetWallpaperIntent()) {
            toast(R.string.setting_wallpaper)

            val wantedWidth = wallpaperDesiredMinimumWidth
            val wantedHeight = wallpaperDesiredMinimumHeight
            val ratio = wantedWidth.toFloat() / wantedHeight

            val options = RequestOptions()
                .override((wantedWidth * ratio).toInt(), wantedHeight)
                .fitCenter()

            Glide.with(this)
                .asBitmap()
                .load(File(path))
                .apply(options)
                .into(object : SimpleTarget<Bitmap>() {
                    override fun onResourceReady(
                        resource: Bitmap,
                        transition: Transition<in Bitmap>?
                    ) {
                        try {
                            WallpaperManager.getInstance(applicationContext).setBitmap(resource)
                            setResult(RESULT_OK)
                        } catch (_: IOException) {
                        }

                        finish()
                    }
                })
        } else if (mIsGetImageIntent || mIsGetVideoIntent || mIsGetAnyIntent) {
            Intent().apply {
                data = path.toUri()
                setResult(RESULT_OK, this)
            }
            finish()
        } else {
            mWasFullscreenViewOpen = true
            if (!path.isVideoFast()) {
                openInViewPager(path)
                return
            }

            when (config.videoPlayerType) {
                VIDEO_PLAYER_SYSTEM -> openSystemDefaultPlayer(path)
                VIDEO_PLAYER_APP -> if (config.gestureVideoPlayer) launchGesturePlayer(path) else openInViewPager(path)
                else -> openInViewPager(path) // unreachable by design
            }
        }
    }

    private fun openInViewPager(path: String) {
        Intent(this, ViewPagerActivity::class.java).apply {
            putExtra(SKIP_AUTHENTICATION, shouldSkipAuthentication())
            putExtra(PATH, path)
            putExtra(DIRECTORY, mPath)
            putExtra(SEARCH_QUERY, mLastSearchedText)
            putExtra(RANDOM_SEED, mRandomSeed)
            putExtra(SHOW_ALL, mShowAll)
            putExtra(SHOW_FAVORITES, mPath == FAVORITES)
            putExtra(SHOW_RECYCLE_BIN, mPath == RECYCLE_BIN)
            putExtra(IS_FROM_GALLERY, true)
            startActivity(this)
        }
    }

    private fun openSystemDefaultPlayer(path: String) {
        openPath(
            path = path,
            forceChooser = false,
            extras = hashMapOf(SHOW_FAVORITES to (mPath == FAVORITES)).apply {
                if (path.startsWith(recycleBinPath)) put(IS_IN_RECYCLE_BIN, true)
                if (shouldSkipAuthentication()) put(SKIP_AUTHENTICATION, true)
            }
        )
    }

    private fun gotMedia(media: ArrayList<ThumbnailItem>, isFromCache: Boolean) {
        mIsGettingMedia = false
        mLegacyMedia = media

        runOnUiThread {
            binding.loadingIndicator.hide()
            binding.mediaRefreshLayout.isRefreshing = false
            binding.mediaEmptyTextPlaceholder.beVisibleIf(media.isEmpty() && !isFromCache)
            binding.mediaEmptyTextPlaceholder2.beVisibleIf(media.isEmpty() && !isFromCache)

            if (binding.mediaEmptyTextPlaceholder.isVisible()) {
                binding.mediaEmptyTextPlaceholder.text = getString(R.string.no_media_with_filters)
            }
            binding.mediaFastscroller.beVisibleIf(binding.mediaEmptyTextPlaceholder.isGone())
            setupAdapter()
        }

        if (!isFromCache) {
            val mediaToInsert = mLegacyMedia
                .filterIsInstance<Medium>()
                .filter { it.deletedTS == 0L }
            if (mediaToInsert.isNotEmpty()) {
                GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
                    try {
                        mediaDB.upsertMedia(mediaToInsert)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    override fun tryDeleteFiles(fileDirItems: ArrayList<FileDirItem>, skipRecycleBin: Boolean) {
        // checking many files can take long on slow storages
        ensureBackgroundThread {
            tryDeleteFilesBg(fileDirItems, skipRecycleBin)
        }
    }

    @WorkerThread
    private fun tryDeleteFilesBg(fileDirItems: ArrayList<FileDirItem>, skipRecycleBin: Boolean) {
        val filtered = fileDirItems
            .filterTo(ArrayList()) { !getIsPathDirectory(it.path) && it.path.isMediaFile() }
        if (filtered.isEmpty()) {
            return
        }

        if (
            config.useRecycleBin
            && !skipRecycleBin
            && !filtered.first().path.startsWith(recycleBinPath)
        ) {
            val movingItems = resources.getQuantityString(
                org.fossify.commons.R.plurals.moving_items_into_bin,
                filtered.size,
                filtered.size
            )
            toast(movingItems)

            movePathsInRecycleBin(filtered.mapTo(ArrayList()) { it.path }) {
                if (it) {
                    deleteFilteredFiles(filtered)
                } else {
                    toast(org.fossify.commons.R.string.unknown_error_occurred)
                }
            }
        } else {
            val deletingItems = resources.getQuantityString(
                org.fossify.commons.R.plurals.deleting_items,
                filtered.size,
                filtered.size
            )
            toast(deletingItems)
            deleteFilteredFiles(filtered, skipRecycleBin)
        }
    }

    private fun shouldSkipAuthentication(): Boolean {
        return intent.getBooleanExtra(SKIP_AUTHENTICATION, false)
    }

    private fun deleteFilteredFiles(filtered: ArrayList<FileDirItem>, skipRecycleBin: Boolean = false) {
        deleteFiles(filtered) {
            if (!it) {
                toast(org.fossify.commons.R.string.unknown_error_occurred)
                return@deleteFiles
            }

            if (mUsingPaging) {
                deletePagedMediaFromDb(filtered, skipRecycleBin)
                return@deleteFiles
            }

            val deletedPaths = filtered.mapTo(HashSet(filtered.size)) { it.path }
            mLegacyMedia.removeAll { deletedPaths.contains((it as? Medium)?.path) }

            ensureBackgroundThread {
                mediaDB.deleteMediaByPathsBatched(getPathsToForget(filtered, skipRecycleBin))
            }

            if (mLegacyMedia.isEmpty()) {
                deleteDirectoryIfEmpty()
                deleteDBDirectory()
                finish()
            }
        }
    }

    /** Database paths of the files that got deleted permanently. */
    private fun getPathsToForget(deleted: List<FileDirItem>, skipRecycleBin: Boolean): List<String> {
        val binPath = recycleBinPath
        val wereAllDeleted = !config.useRecycleBin || skipRecycleBin
        return deleted
            .filter { wereAllDeleted || it.path.startsWith(binPath) }
            .map { it.path.replaceFirst(binPath, RECYCLE_BIN) }
    }

    private fun deletePagedMediaFromDb(filtered: ArrayList<FileDirItem>, skipRecycleBin: Boolean) {
        GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
            val pathsToDelete = getPathsToForget(filtered, skipRecycleBin)
            if (pathsToDelete.isNotEmpty()) {
                try {
                    mediaDB.deleteMediaByPathsBatched(pathsToDelete)
                } catch (_: Exception) {
                }
            }
            if (!mShowAll && mPath != FAVORITES && mPath != RECYCLE_BIN) {
                val remaining = safeCountMedia(
                    MediaPagingQueryBuilder.buildPagedSql(buildCurrentMediaQuerySpec(emptyList()))
                )
                if (remaining == 0) {
                    withContext(Dispatchers.Main) {
                        deleteDirectoryIfEmpty()
                        deleteDBDirectory()
                        finish()
                    }
                }
            }
        }
    }

    override fun refreshItems() {
        getMedia()
    }

    override fun selectedPaths(paths: ArrayList<String>) {
        Intent().apply {
            putExtra(PICKED_PATHS, paths)
            setResult(RESULT_OK, this)
        }
        finish()
    }

    override fun updateMediaGridDecoration(media: ArrayList<ThumbnailItem>) {
        var currentGridPosition = 0
        media.forEach {
            if (it is Medium) {
                it.gridPosition = currentGridPosition++
            } else if (it is ThumbnailSection) {
                currentGridPosition = 0
            }
        }

        if (binding.mediaGrid.itemDecorationCount > 0) {
            val currentGridDecoration =
                binding.mediaGrid.getItemDecorationAt(0) as GridSpacingItemDecoration
            currentGridDecoration.items = media
        }
    }

    private fun setAsDefaultFolder() {
        config.defaultFolder = mPath
        refreshMenuItems()
    }

    private fun unsetAsDefaultFolder() {
        config.defaultFolder = ""
        refreshMenuItems()
    }
}
