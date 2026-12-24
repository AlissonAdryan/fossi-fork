package org.fossify.gallery.activities

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.SimpleItemAnimator
import kotlinx.coroutines.launch
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.formatSize
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.handleDeletePasswordProtection
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.IS_FROM_GALLERY
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.gallery.R
import org.fossify.gallery.adapters.DuplicatesAdapter
import org.fossify.gallery.databinding.ActivityDuplicatesBinding
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.handleMediaManagementPrompt
import org.fossify.gallery.extensions.launchGesturePlayer
import org.fossify.gallery.extensions.openPath
import org.fossify.gallery.helpers.DuplicatesRemover
import org.fossify.gallery.helpers.PATH
import org.fossify.gallery.helpers.SHOW_ALL
import org.fossify.gallery.helpers.TYPE_VIDEOS
import org.fossify.gallery.helpers.VIDEO_PLAYER_SYSTEM
import org.fossify.gallery.models.DuplicateCandidate
import org.fossify.gallery.viewmodels.DuplicatesViewModel

@Suppress("TooManyFunctions")
class DuplicatesActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityDuplicatesBinding::inflate)
    private val viewModel by lazy { ViewModelProvider(this)[DuplicatesViewModel::class.java] }
    private val duplicatesAdapter by lazy { DuplicatesAdapter(this, ::toggleSelection, ::openFile) }
    private val duplicatesRemover by lazy { DuplicatesRemover(this, viewModel) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupOptionsMenu()
        setupEdgeToEdge(
            padBottomSystem = listOf(binding.duplicatesList),
            moveBottomSystem = listOf(binding.duplicatesAction)
        )
        setupViews()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::showState)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.duplicatesAppbar, NavigationIcon.Arrow)
    }

    override fun onRestart() {
        super.onRestart()
        viewModel.removeMissingFiles()
    }

    private fun setupViews() {
        val primaryColor = getProperPrimaryColor()
        val textColor = getProperTextColor()
        binding.apply {
            duplicatesStatus.setTextColor(textColor)
            duplicatesPlaceholder.setTextColor(textColor)
            duplicatesProgress.setIndicatorColor(primaryColor)
            duplicatesAction.backgroundTintList = ColorStateList.valueOf(primaryColor)
            duplicatesAction.setTextColor(primaryColor.getContrastColor())
            duplicatesAction.setOnClickListener { actionClicked() }
            duplicatesList.adapter = duplicatesAdapter
            (duplicatesList.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        }
    }

    private fun setupOptionsMenu() {
        binding.duplicatesToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.select_copies -> viewModel.selectCopies()
                R.id.clear_selection -> viewModel.clearSelection()
                R.id.search_again -> viewModel.startScan()
                else -> return@setOnMenuItemClickListener false
            }
            return@setOnMenuItemClickListener true
        }
    }

    private fun showState(state: DuplicatesViewModel.UiState) {
        val isIdle = !state.isScanning && !state.isDeleting
        val hasRows = state.rows.isNotEmpty()
        duplicatesAdapter.submitList(state.rows)
        binding.duplicatesToolbar.menu.apply {
            findItem(R.id.select_copies).isVisible = isIdle && hasRows
            findItem(R.id.clear_selection).isVisible = isIdle && state.selectedCount > 0
            findItem(R.id.search_again).isVisible = isIdle
        }

        binding.apply {
            showProgress(state)
            duplicatesPlaceholder.beVisibleIf(isIdle && !hasRows)
            duplicatesStatus.beVisibleIf(state.isScanning || hasRows)
            duplicatesStatus.text = if (state.isScanning) {
                getString(R.string.searching_duplicates, state.checkedFiles, state.totalFiles)
            } else {
                resources.getQuantityString(
                    R.plurals.duplicates_summary,
                    state.copiesCount,
                    state.copiesCount,
                    state.reclaimableSize.formatSize()
                )
            }

            duplicatesAction.beVisibleIf(state.isScanning || state.selectedCount > 0)
            duplicatesAction.isEnabled = !state.isDeleting
            duplicatesAction.text = if (state.isScanning) {
                getString(R.string.stop_searching)
            } else {
                getString(R.string.delete_selected_copies, state.selectedCount, state.selectedSize.formatSize())
            }
        }
    }

    private fun showProgress(state: DuplicatesViewModel.UiState) {
        val isIndeterminate = state.isDeleting || state.totalFiles == 0
        binding.duplicatesProgress.apply {
            if (isIndeterminate != this.isIndeterminate) {
                // a visible indicator cannot be switched to being indeterminate
                beVisibleIf(false)
                this.isIndeterminate = isIndeterminate
            }
            if (!isIndeterminate) {
                max = state.totalFiles
                progress = state.checkedFiles
            }
            beVisibleIf(state.isScanning || state.isDeleting)
        }
    }

    private fun toggleSelection(media: DuplicateCandidate) {
        val state = viewModel.uiState.value
        if (!state.isScanning && !state.isDeleting && !viewModel.toggleSelection(media.path)) {
            toast(R.string.one_copy_has_to_be_kept)
        }
    }

    private fun openFile(media: DuplicateCandidate) {
        if (media.type == TYPE_VIDEOS && config.videoPlayerType == VIDEO_PLAYER_SYSTEM) {
            openPath(path = media.path, forceChooser = false)
        } else if (media.type == TYPE_VIDEOS && config.gestureVideoPlayer) {
            launchGesturePlayer(media.path)
        } else {
            Intent(this, ViewPagerActivity::class.java).apply {
                putExtra(PATH, media.path)
                putExtra(SHOW_ALL, true)
                putExtra(IS_FROM_GALLERY, true)
                startActivity(this)
            }
        }
    }

    private fun actionClicked() {
        if (viewModel.uiState.value.isScanning) {
            viewModel.stopScan()
            return
        }

        handleMediaManagementPrompt {
            handleDeletePasswordProtection {
                duplicatesRemover.askConfirmDelete()
            }
        }
    }
}
