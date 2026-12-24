package org.fossify.gallery.activities

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.annotation.WorkerThread
import androidx.lifecycle.lifecycleScope
import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.insertSeparators
import androidx.paging.map
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.qtalk.recyclerviewfastscroller.RecyclerViewFastScroller
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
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
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.IS_FROM_GALLERY
import org.fossify.commons.helpers.VIEW_TYPE_GRID
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.models.FileDirItem
import org.fossify.commons.views.MyGridLayoutManager
import org.fossify.gallery.R
import org.fossify.gallery.adapters.MediaAdapter
import org.fossify.gallery.databinding.ActivitySearchBinding
import org.fossify.gallery.extensions.*
import org.fossify.gallery.helpers.GROUP_BY_NONE
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.GlideScrollThrottleListener
import org.fossify.gallery.helpers.GridSpacingItemDecoration
import org.fossify.gallery.helpers.GridThumbnailPreloader
import org.fossify.gallery.helpers.MediaPagingQueryBuilder
import org.fossify.gallery.helpers.MediaQuerySpec
import org.fossify.gallery.helpers.MediaSearchQueryBuilder
import org.fossify.gallery.helpers.MediaSeparatorMapper
import org.fossify.gallery.helpers.MediaSyncEngine
import org.fossify.gallery.helpers.PAGING_MAX_SIZE
import org.fossify.gallery.helpers.PAGING_PAGE_SIZE
import org.fossify.gallery.helpers.PAGING_PREFETCH_DISTANCE
import org.fossify.gallery.helpers.PATH
import org.fossify.gallery.helpers.RECYCLE_BIN
import org.fossify.gallery.helpers.SEARCH_DEBOUNCE_MS
import org.fossify.gallery.helpers.SEARCH_QUERY
import org.fossify.gallery.helpers.SHOW_ALL
import org.fossify.gallery.helpers.SqlQuerySpec
import org.fossify.gallery.helpers.VIDEO_PLAYER_APP
import org.fossify.gallery.helpers.VIDEO_PLAYER_SYSTEM
import org.fossify.gallery.interfaces.MediaOperationsListener
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import java.io.File

class SearchActivity : SimpleActivity(), MediaOperationsListener {
    companion object {
        private const val GRID_ITEM_VIEW_CACHE_SIZE = 12
    }

    override var isSearchBarEnabled = true

    private val searchQueryFlow = MutableStateFlow("")
    private val refreshTrigger = MutableStateFlow(0L)
    private var mScrollThrottleListener: GlideScrollThrottleListener? = null
    private var mThumbnailPreloader: GridThumbnailPreloader? = null

    private val binding by viewBinding(ActivitySearchBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupOptionsMenu()
        setupEdgeToEdge(
            padTopSystem = listOf(binding.searchMenu),
            padBottomImeAndSystem = listOf(binding.searchGrid)
        )
        binding.searchEmptyTextPlaceholder.setTextColor(getProperTextColor())
        configureRecyclerView()
        setupPagingAdapter()
        binding.searchFastscroller.updateColors(getProperPrimaryColor())
        observeSearchQueries()
        triggerIncrementalSync()
    }

    private fun configureRecyclerView() {
        binding.searchGrid.apply {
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
        }
    }

    private fun setupPagingAdapter() {
        val adapter = MediaAdapter(
            activity = this,
            media = ArrayList(),
            listener = this,
            isAGetIntent = false,
            allowMultiplePicks = false,
            path = "",
            recyclerView = binding.searchGrid,
            usePaging = true
        ) {
            if (it is Medium) {
                itemClicked(it.path)
            }
        }
        adapter.addLoadStateListener { loadStates ->
            if (loadStates.refresh is LoadState.NotLoading) {
                val isEmpty = adapter.itemCount == 0
                if (isEmpty) {
                    binding.searchEmptyTextPlaceholder.text = getString(org.fossify.commons.R.string.no_items_found)
                    binding.searchEmptyTextPlaceholder.beVisible()
                } else {
                    binding.searchEmptyTextPlaceholder.beGone()
                }
            }
        }
        binding.searchGrid.adapter = adapter
        attachScrollOptimizations(adapter)
        setupLayoutManager()
        handleGridSpacing(adapter)
        setupScrollDirection()
    }

    override fun onResume() {
        super.onResume()
        updateMenuColors()
    }

    private fun setupOptionsMenu() {
        binding.searchMenu.requireToolbar().inflateMenu(R.menu.menu_search)
        binding.searchMenu.toggleHideOnScroll(true)
        binding.searchMenu.setupMenu()
        binding.searchMenu.toggleForceArrowBackIcon(true)
        binding.searchMenu.focusView()
        binding.searchMenu.updateHintText(getString(org.fossify.commons.R.string.search_files))

        binding.searchMenu.onNavigateBackClickListener = {
            if (binding.searchMenu.getCurrentQuery().isEmpty()) {
                finish()
            } else {
                binding.searchMenu.closeSearch()
            }
        }

        binding.searchMenu.onSearchTextChangedListener = { text ->
            searchQueryFlow.value = text
        }

        binding.searchMenu.requireToolbar().setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.toggle_filename -> toggleFilenameVisibility()
                else -> return@setOnMenuItemClickListener false
            }
            return@setOnMenuItemClickListener true
        }
    }

    private fun updateMenuColors() {
        binding.searchMenu.updateColors()
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun observeSearchQueries() {
        lifecycleScope.launch {
            combine(
                searchQueryFlow.debounce(SEARCH_DEBOUNCE_MS).distinctUntilChanged(),
                refreshTrigger
            ) { query, _ -> query }
                .flatMapLatest { query -> buildSearchPagingFlow(query) }
                .collectLatest { pagingData ->
                    getMediaAdapter()?.submitPagingData(pagingData)
                }
        }
    }

    private data class ResolvedSearchQuery(
        val sqlSpec: SqlQuerySpec,
        val totalCount: Int,
        val effectiveGrouping: Int,
        val sectionCounts: Map<String, Int>
    )

    private fun buildSearchPagingFlow(rawQuery: String): Flow<PagingData<ThumbnailItem>> = flow {
        val resolved = withContext(GalleryDispatchers.ioMediaStore) {
            resolveSearchQuery(rawQuery)
        }
        getMediaAdapter()?.setTotalMediaCount(resolved.totalCount)
        val mapper = MediaSeparatorMapper.fromContext(
            context = applicationContext,
            grouping = resolved.effectiveGrouping,
            sectionCounts = resolved.sectionCounts
        )
        val pagingFlow = Pager(
            config = PagingConfig(
                pageSize = PAGING_PAGE_SIZE,
                prefetchDistance = PAGING_PREFETCH_DISTANCE,
                maxSize = PAGING_MAX_SIZE,
                enablePlaceholders = true
            )
        ) {
            mediaDB.getMediaPagingSource(resolved.sqlSpec.toSupportQuery())
        }.flow.map { pagingData ->
            val mapped = pagingData.map<Medium, ThumbnailItem> { it }
            if (mapper.isGroupingEnabled) {
                mapped.insertSeparators { before, after ->
                    mapper.separatorBetween(before as? Medium, after as? Medium)
                }
            } else {
                mapped
            }
        }
        emitAll(pagingFlow)
    }

    private fun resolveSearchQuery(rawQuery: String): ResolvedSearchQuery {
        val trimmed = rawQuery.trim()
        val filterMedia = config.filterMedia
        val showHidden = config.shouldShowHidden
        val sorting = config.getFolderSorting(SHOW_ALL)
        val rawGrouping = config.getFolderGrouping(SHOW_ALL)
        val effectiveGrouping = MediaPagingQueryBuilder.resolveEffectiveGrouping(
            rawGrouping,
            config.scrollHorizontally
        )
        val blocked = resolveBlockedParentPaths(includeProtected = true)

        if (trimmed.isEmpty()) {
            val mediaSpec = MediaQuerySpec(
                path = "",
                showAll = true,
                allowedTypeMask = filterMedia,
                showHidden = showHidden,
                sorting = sorting,
                grouping = effectiveGrouping,
                scrollHorizontally = config.scrollHorizontally,
                blockedParentPaths = blocked
            )
            val pagedSql = MediaPagingQueryBuilder.buildPagedSql(mediaSpec)
            val total = safeCountMedia(pagedSql)
            val counts = loadSectionCounts(mediaSpec)
            return ResolvedSearchQuery(pagedSql, total, effectiveGrouping, counts)
        }

        val orderArgs = ArrayList<Any>()
        val customOrderBy = if (effectiveGrouping and GROUP_BY_NONE == 0) {
            MediaPagingQueryBuilder.buildOrderByClause(sorting, effectiveGrouping, 0L, orderArgs)
        } else {
            null
        }
        val (sqlSpec, total) = resolveSmartSearchSql(
            query = trimmed,
            filterMedia = filterMedia,
            showHidden = showHidden,
            blocked = blocked,
            customOrderBy = customOrderBy,
            customOrderByArgs = orderArgs
        )
        return ResolvedSearchQuery(sqlSpec, total, effectiveGrouping, emptyMap())
    }

    private fun resolveSmartSearchSql(
        query: String,
        filterMedia: Int,
        showHidden: Boolean,
        blocked: List<String>,
        customOrderBy: String?,
        customOrderByArgs: List<Any>
    ): Pair<SqlQuerySpec, Int> {
        val parsed = MediaSearchQueryBuilder.parseQuery(query)
        val primary = MediaSearchQueryBuilder.buildPrimarySql(
            parsed = parsed,
            parentPath = null,
            allowedTypeMask = filterMedia,
            showHidden = showHidden,
            limit = null,
            blockedParentPaths = blocked,
            customOrderBy = customOrderBy,
            customOrderByArgs = customOrderByArgs
        )
        val primaryCount = safeCountMedia(primary)
        if (primaryCount > 0) {
            return primary to primaryCount
        }
        val fallback = MediaSearchQueryBuilder.buildLikeFallbackSql(
            parsed = parsed,
            parentPath = null,
            allowedTypeMask = filterMedia,
            showHidden = showHidden,
            limit = null,
            blockedParentPaths = blocked,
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

    private fun triggerIncrementalSync() {
        GalleryDispatchers.appScope.launch(GalleryDispatchers.ioMediaStore) {
            if (MediaSyncEngine.syncIncremental(applicationContext).changed) {
                refreshTrigger.value += 1L
            }
        }
    }

    private fun attachScrollOptimizations(adapter: MediaAdapter) {
        mScrollThrottleListener?.let { binding.searchGrid.removeOnScrollListener(it) }
        mThumbnailPreloader?.let { binding.searchGrid.removeOnScrollListener(it) }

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
        binding.searchGrid.addOnScrollListener(throttle)
        binding.searchGrid.addOnScrollListener(preloader)
        binding.searchFastscroller.setHandleStateListener(object : RecyclerViewFastScroller.HandleStateListener {
            override fun onEngaged() {
                throttle.setFastScrolling(true)
            }

            override fun onDragged(offset: Float, postion: Int) = Unit

            override fun onReleased() {
                throttle.setFastScrolling(false)
            }
        })
    }

    private fun handleGridSpacing(adapter: MediaAdapter) {
        val viewType = config.getFolderViewType(SHOW_ALL)
        if (viewType != VIEW_TYPE_GRID) {
            return
        }
        val spanCount = config.mediaColumnCnt
        val spacing = config.thumbnailSpacing
        val scrollHorizontally = config.scrollHorizontally
        val addSideSpacing = config.fileRoundedCorners
        val effectiveGrouping = MediaPagingQueryBuilder.resolveEffectiveGrouping(
            config.getFolderGrouping(SHOW_ALL),
            scrollHorizontally
        )
        val useGridPosition = effectiveGrouping and GROUP_BY_NONE == 0
        val currentDecoration = if (binding.searchGrid.itemDecorationCount > 0) {
            binding.searchGrid.getItemDecorationAt(0) as? GridSpacingItemDecoration
        } else {
            null
        }
        if (currentDecoration != null &&
            currentDecoration.hasSameConfig(spanCount, spacing, scrollHorizontally, addSideSpacing, useGridPosition)
        ) {
            currentDecoration.itemProvider = adapter::peekItem
            return
        }
        if (currentDecoration != null) {
            binding.searchGrid.removeItemDecoration(currentDecoration)
        }
        val decoration = GridSpacingItemDecoration(
            spanCount = spanCount,
            spacing = spacing,
            isScrollingHorizontally = scrollHorizontally,
            addSideSpacing = addSideSpacing,
            useGridPosition = useGridPosition,
            itemProvider = adapter::peekItem
        )
        binding.searchGrid.addItemDecoration(decoration)
    }

    private fun getMediaAdapter() = binding.searchGrid.adapter as? MediaAdapter

    private fun toggleFilenameVisibility() {
        config.displayFileNames = !config.displayFileNames
        getMediaAdapter()?.updateDisplayFilenames(config.displayFileNames)
    }

    private fun itemClicked(path: String) {
        if (!path.isVideoFast()) {
            openInViewPager(path)
            return
        }

        when (config.videoPlayerType) {
            VIDEO_PLAYER_SYSTEM -> openPath(path = path, forceChooser = false)
            VIDEO_PLAYER_APP -> if (config.gestureVideoPlayer) launchGesturePlayer(path) else openInViewPager(path)
            else -> openInViewPager(path) // unreachable by design
        }
    }

    private fun openInViewPager(path: String) {
        Intent(this, ViewPagerActivity::class.java).apply {
            putExtra(PATH, path)
            putExtra(SHOW_ALL, true)
            putExtra(SEARCH_QUERY, binding.searchMenu.getCurrentQuery())
            putExtra(IS_FROM_GALLERY, true)
            startActivity(this)
        }
    }

    private fun setupLayoutManager() {
        val viewType = config.getFolderViewType(SHOW_ALL)
        if (viewType == VIEW_TYPE_GRID) {
            setupGridLayoutManager()
        } else {
            setupListLayoutManager()
        }
    }

    private fun setupGridLayoutManager() {
        val layoutManager = binding.searchGrid.layoutManager as MyGridLayoutManager
        if (config.scrollHorizontally) {
            layoutManager.orientation = RecyclerView.HORIZONTAL
            binding.searchGrid.layoutParams = RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        } else {
            layoutManager.orientation = RecyclerView.VERTICAL
            binding.searchGrid.layoutParams = RelativeLayout.LayoutParams(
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
        val layoutManager = binding.searchGrid.layoutManager as MyGridLayoutManager
        layoutManager.spanCount = 1
        layoutManager.orientation = RecyclerView.VERTICAL
    }

    private fun setupScrollDirection() {
        val viewType = config.getFolderViewType(SHOW_ALL)
        val scrollHorizontally = config.scrollHorizontally && viewType == VIEW_TYPE_GRID
        binding.searchFastscroller.setScrollVertically(!scrollHorizontally)
    }

    override fun refreshItems() {
        triggerIncrementalSync()
        refreshTrigger.value += 1L
    }

    override fun tryDeleteFiles(fileDirItems: ArrayList<FileDirItem>, skipRecycleBin: Boolean) {
        // checking many files can take long on slow storages
        ensureBackgroundThread {
            tryDeleteFilesBg(fileDirItems, skipRecycleBin)
        }
    }

    @WorkerThread
    private fun tryDeleteFilesBg(fileDirItems: ArrayList<FileDirItem>, skipRecycleBin: Boolean) {
        val filtered = fileDirItems.filterTo(ArrayList()) { File(it.path).isFile && it.path.isMediaFile() }
        if (filtered.isEmpty()) {
            return
        }

        if (config.useRecycleBin && !skipRecycleBin && !filtered.first().path.startsWith(recycleBinPath)) {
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

    private fun deleteFilteredFiles(filtered: ArrayList<FileDirItem>, skipRecycleBin: Boolean = false) {
        deleteFiles(filtered) {
            if (!it) {
                toast(org.fossify.commons.R.string.unknown_error_occurred)
                return@deleteFiles
            }

            GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
                val useRecycleBin = config.useRecycleBin
                val binDir = recycleBinPath
                val pathsToDelete = filtered
                    .filter { item -> item.path.startsWith(binDir) || !useRecycleBin || skipRecycleBin }
                    .map { item -> item.path.replaceFirst(binDir, RECYCLE_BIN) }
                if (pathsToDelete.isNotEmpty()) {
                    try {
                        mediaDB.deleteMediaByPathsBatched(pathsToDelete)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    override fun selectedPaths(paths: ArrayList<String>) = Unit

    override fun updateMediaGridDecoration(media: ArrayList<ThumbnailItem>) = Unit
}
