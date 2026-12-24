package org.fossify.gallery.activities

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import org.fossify.commons.dialogs.*
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.commons.models.RadioItem
import org.fossify.gallery.R
import org.fossify.gallery.adapters.SettingsSection
import org.fossify.gallery.adapters.SettingsSectionsAdapter
import org.fossify.gallery.databinding.ActivitySettingsBinding
import org.fossify.gallery.databinding.SettingsSectionBottomActionsBinding
import org.fossify.gallery.databinding.SettingsSectionColorsBinding
import org.fossify.gallery.databinding.SettingsSectionDeepZoomBinding
import org.fossify.gallery.databinding.SettingsSectionExtendedDetailsBinding
import org.fossify.gallery.databinding.SettingsSectionFileOperationsBinding
import org.fossify.gallery.databinding.SettingsSectionFullscreenBinding
import org.fossify.gallery.databinding.SettingsSectionGeneralBinding
import org.fossify.gallery.databinding.SettingsSectionMigratingBinding
import org.fossify.gallery.databinding.SettingsSectionRecycleBinBinding
import org.fossify.gallery.databinding.SettingsSectionScrollingBinding
import org.fossify.gallery.databinding.SettingsSectionSecurityBinding
import org.fossify.gallery.databinding.SettingsSectionThumbnailsBinding
import org.fossify.gallery.databinding.SettingsSectionVideosBinding
import org.fossify.gallery.dialogs.*
import org.fossify.gallery.extensions.*
import org.fossify.gallery.helpers.*
import org.fossify.gallery.jobs.RecycleBinCleanupWorker
import org.fossify.gallery.models.AlbumCover
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import kotlin.system.exitProcess

class SettingsActivity : SimpleActivity() {
    companion object {
        private const val PICK_IMPORT_SOURCE_INTENT = 1
        private const val SELECT_EXPORT_FAVORITES_FILE_INTENT = 2
        private const val SELECT_IMPORT_FAVORITES_FILE_INTENT = 3
    }

    // every section gets inflated only when it is about to be scrolled into view
    private lateinit var sectionsAdapter: SettingsSectionsAdapter
    private lateinit var colorsSection: SettingsSectionColorsBinding
    private lateinit var generalSection: SettingsSectionGeneralBinding
    private lateinit var videosSection: SettingsSectionVideosBinding
    private lateinit var thumbnailsSection: SettingsSectionThumbnailsBinding
    private lateinit var scrollingSection: SettingsSectionScrollingBinding
    private lateinit var fullscreenSection: SettingsSectionFullscreenBinding
    private lateinit var deepZoomSection: SettingsSectionDeepZoomBinding
    private lateinit var extendedDetailsSection: SettingsSectionExtendedDetailsBinding
    private lateinit var securitySection: SettingsSectionSecurityBinding
    private lateinit var fileOperationsSection: SettingsSectionFileOperationsBinding
    private lateinit var bottomActionsSection: SettingsSectionBottomActionsBinding
    private lateinit var recycleBinSection: SettingsSectionRecycleBinBinding
    private lateinit var migratingSection: SettingsSectionMigratingBinding
    private var mRecycleBinContentSize = 0L
    private val binding by viewBinding(ActivitySettingsBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(
            padTopSystem = listOf(binding.settingsAppbar),
            padBottomSystem = listOf(binding.settingsList)
        )
        setupMaterialScrollListener(binding.settingsList, binding.settingsAppbar)
        setupSections()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.settingsAppbar, NavigationIcon.Arrow)
        sectionsAdapter.refreshCreatedSections()
    }

    private fun setupSections() {
        sectionsAdapter = SettingsSectionsAdapter(
            listOf(
                SettingsSection(
                    inflate = { inflater, parent ->
                        colorsSection = SettingsSectionColorsBinding.inflate(inflater, parent, false)
                        colorsSection.root
                    },
                    bind = ::setupColorsSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        generalSection = SettingsSectionGeneralBinding.inflate(inflater, parent, false)
                        generalSection.root
                    },
                    bind = ::setupGeneralSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        videosSection = SettingsSectionVideosBinding.inflate(inflater, parent, false)
                        videosSection.root
                    },
                    bind = ::setupVideosSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        thumbnailsSection = SettingsSectionThumbnailsBinding.inflate(inflater, parent, false)
                        thumbnailsSection.root
                    },
                    bind = ::setupThumbnailsSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        scrollingSection = SettingsSectionScrollingBinding.inflate(inflater, parent, false)
                        scrollingSection.root
                    },
                    bind = ::setupScrollingSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        fullscreenSection = SettingsSectionFullscreenBinding.inflate(inflater, parent, false)
                        fullscreenSection.root
                    },
                    bind = ::setupFullscreenSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        deepZoomSection = SettingsSectionDeepZoomBinding.inflate(inflater, parent, false)
                        deepZoomSection.root
                    },
                    bind = ::setupDeepZoomSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        extendedDetailsSection = SettingsSectionExtendedDetailsBinding.inflate(inflater, parent, false)
                        extendedDetailsSection.root
                    },
                    bind = ::setupExtendedDetailsSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        securitySection = SettingsSectionSecurityBinding.inflate(inflater, parent, false)
                        securitySection.root
                    },
                    bind = ::setupSecuritySection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        fileOperationsSection = SettingsSectionFileOperationsBinding.inflate(inflater, parent, false)
                        fileOperationsSection.root
                    },
                    bind = ::setupFileOperationsSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        bottomActionsSection = SettingsSectionBottomActionsBinding.inflate(inflater, parent, false)
                        bottomActionsSection.root
                    },
                    bind = ::setupBottomActionsSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        recycleBinSection = SettingsSectionRecycleBinBinding.inflate(inflater, parent, false)
                        recycleBinSection.root
                    },
                    bind = ::setupRecycleBinSection
                ),
                SettingsSection(
                    inflate = { inflater, parent ->
                        migratingSection = SettingsSectionMigratingBinding.inflate(inflater, parent, false)
                        migratingSection.root
                    },
                    bind = ::setupMigratingSection
                )
            )
        )

        binding.settingsList.apply {
            // keep the sections once they got created, they are all different
            setItemViewCacheSize(sectionsAdapter.itemCount)
            adapter = sectionsAdapter
        }
    }

    private fun updateSectionColors(section: ViewGroup, label: TextView) {
        updateTextColors(section)
        label.setTextColor(getProperPrimaryColor())
    }

    private fun setupColorsSection() {
        setupCustomizeColors()
        updateSectionColors(colorsSection.root, colorsSection.settingsColorCustomizationSectionLabel)
    }

    private fun setupGeneralSection() {
        setupUseEnglish()
        setupLanguage()
        setupChangeDateTimeFormat()
        setupFileLoadingPriority()
        setupManageIncludedFolders()
        setupManageExcludedFolders()
        setupManageHiddenFolders()
        setupSearchAllFiles()
        setupShowHiddenItems()
        updateSectionColors(generalSection.root, generalSection.settingsGeneralSettingsLabel)
    }

    private fun setupVideosSection() {
        setupAutoplayVideos()
        setupRememberLastVideo()
        setupLoopVideos()
        setupOpenVideosOnSeparateScreen()
        setupOnVideoTap()
        setupAllowVideoGestures()
        updateSectionColors(videosSection.root, videosSection.settingsVideosLabel)
    }

    private fun setupThumbnailsSection() {
        setupCropThumbnails()
        setupAnimateGifs()
        setupFileThumbnailStyle()
        setupFolderThumbnailStyle()
        updateSectionColors(thumbnailsSection.root, thumbnailsSection.settingsThumbnailsLabel)
    }

    private fun setupScrollingSection() {
        setupScrollHorizontally()
        setupEnablePullToRefresh()
        updateSectionColors(scrollingSection.root, scrollingSection.settingsScrollingLabel)
    }

    private fun setupFullscreenSection() {
        setupMaxBrightness()
        setupUltraHdrRendering()
        setupDarkBackground()
        setupScreenRotation()
        setupHideSystemUI()
        setupKeepScreenOn()
        setupAllowPhotoGestures()
        setupAllowDownGesture()
        setupShowNotch()
        setupAllowInstantChange()
        updateSectionColors(fullscreenSection.root, fullscreenSection.settingsFullscreenMediaLabel)
    }

    private fun setupDeepZoomSection() {
        setupAllowRotatingWithGestures()
        setupAllowZoomingImages()
        setupShowHighestQuality()
        setupAllowOneToOneZoom()
        updateSectionColors(deepZoomSection.root, deepZoomSection.settingsDeepZoomableImagesLabel)
    }

    private fun setupExtendedDetailsSection() {
        setupShowExtendedDetails()
        setupHideExtendedDetails()
        setupManageExtendedDetails()
        updateSectionColors(extendedDetailsSection.root, extendedDetailsSection.settingsExtendedDetailsLabel)
    }

    private fun setupSecuritySection() {
        setupHiddenItemPasswordProtection()
        setupExcludedItemPasswordProtection()
        setupAppPasswordProtection()
        setupFileDeletionPasswordProtection()
        updateSectionColors(securitySection.root, securitySection.settingsSecurityLabel)
    }

    private fun setupFileOperationsSection() {
        setupDeleteEmptyFolders()
        setupKeepLastModified()
        setupSkipDeleteConfirmation()
        updateSectionColors(fileOperationsSection.root, fileOperationsSection.settingsFileOperationsLabel)
    }

    private fun setupBottomActionsSection() {
        setupBottomActions()
        setupManageBottomActions()
        updateSectionColors(bottomActionsSection.root, bottomActionsSection.settingsBottomActionsLabel)
    }

    private fun setupRecycleBinSection() {
        setupUseRecycleBin()
        setupAutoCleanRecycleBin()
        setupShowRecycleBin()
        setupShowRecycleBinLast()
        setupEmptyRecycleBin()
        updateSectionColors(recycleBinSection.root, recycleBinSection.settingsRecycleBinLabel)
    }

    private fun setupMigratingSection() {
        setupClearCache()
        setupExportFavorites()
        setupImportFavorites()
        setupExportSettings()
        setupImportSettings()
        updateSectionColors(migratingSection.root, migratingSection.settingsMigratingLabel)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, resultData: Intent?) {
        super.onActivityResult(requestCode, resultCode, resultData)
        if (requestCode == PICK_IMPORT_SOURCE_INTENT && resultCode == Activity.RESULT_OK && resultData != null && resultData.data != null) {
            val uri = resultData.data!!
            ensureBackgroundThread {
                parseFile(contentResolver.openInputStream(uri))
            }
        } else if (requestCode == SELECT_EXPORT_FAVORITES_FILE_INTENT && resultCode == Activity.RESULT_OK && resultData != null && resultData.data != null) {
            val outputStream = contentResolver.openOutputStream(resultData.data!!)
            exportFavoritesTo(outputStream)
        } else if (requestCode == SELECT_IMPORT_FAVORITES_FILE_INTENT && resultCode == Activity.RESULT_OK && resultData != null && resultData.data != null) {
            val inputStream = contentResolver.openInputStream(resultData.data!!)
            importFavorites(inputStream)
        }
    }

    private fun setupCustomizeColors() {
        colorsSection.settingsColorCustomizationHolder.setOnClickListener {
            startCustomizationActivity()
        }
    }

    private fun setupUseEnglish() {
        generalSection.settingsUseEnglishHolder.beVisibleIf(
            (config.wasUseEnglishToggled || Locale.getDefault().language != "en") && !isTiramisuPlus()
        )
        generalSection.settingsUseEnglish.isChecked = config.useEnglish
        generalSection.settingsUseEnglishHolder.setOnClickListener {
            generalSection.settingsUseEnglish.toggle()
            config.useEnglish = generalSection.settingsUseEnglish.isChecked
            exitProcess(0)
        }
    }

    private fun setupLanguage() {
        generalSection.settingsLanguage.text = Locale.getDefault().displayLanguage
        generalSection.settingsLanguageHolder.beVisibleIf(isTiramisuPlus())
        generalSection.settingsLanguageHolder.setOnClickListener {
            launchChangeAppLanguageIntent()
        }
    }

    private fun setupChangeDateTimeFormat() {
        generalSection.settingsChangeDateTimeFormatHolder.setOnClickListener {
            ChangeDateTimeFormatDialog(this) {}
        }
    }

    private fun setupFileLoadingPriority() {
        generalSection.settingsFileLoadingPriorityHolder.beGoneIf(isRPlus() && !isExternalStorageManager())
        generalSection.settingsFileLoadingPriority.text = getFileLoadingPriorityText()
        generalSection.settingsFileLoadingPriorityHolder.setOnClickListener {
            val items = arrayListOf(
                RadioItem(PRIORITY_SPEED, getString(R.string.speed)),
                RadioItem(PRIORITY_COMPROMISE, getString(R.string.compromise)),
                RadioItem(PRIORITY_VALIDITY, getString(R.string.avoid_showing_invalid_files))
            )

            RadioGroupDialog(this@SettingsActivity, items, config.fileLoadingPriority) {
                config.fileLoadingPriority = it as Int
                generalSection.settingsFileLoadingPriority.text = getFileLoadingPriorityText()
            }
        }
    }

    private fun getFileLoadingPriorityText() = getString(
        when (config.fileLoadingPriority) {
            PRIORITY_SPEED -> R.string.speed
            PRIORITY_COMPROMISE -> R.string.compromise
            else -> R.string.avoid_showing_invalid_files
        }
    )

    private fun setupManageIncludedFolders() {
        if (isRPlus() && !isExternalStorageManager()) {
            generalSection.settingsManageIncludedFolders.text =
                "${getString(R.string.manage_included_folders)} (${getString(org.fossify.commons.R.string.no_permission)})"
        } else {
            generalSection.settingsManageIncludedFolders.setText(R.string.manage_included_folders)
        }

        generalSection.settingsManageIncludedFoldersHolder.setOnClickListener {
            if (isRPlus() && !isExternalStorageManager()) {
                GrantAllFilesDialog(this)
            } else {
                startActivity(Intent(this, IncludedFoldersActivity::class.java))
            }
        }
    }

    private fun setupManageExcludedFolders() {
        generalSection.settingsManageExcludedFoldersHolder.setOnClickListener {
            handleExcludedFolderPasswordProtection {
                startActivity(Intent(this, ExcludedFoldersActivity::class.java))
            }
        }
    }

    private fun setupManageHiddenFolders() {
        generalSection.settingsManageHiddenFoldersHolder.beGoneIf(isQPlus())
        generalSection.settingsManageHiddenFoldersHolder.setOnClickListener {
            handleHiddenFolderPasswordProtection {
                startActivity(Intent(this, HiddenFoldersActivity::class.java))
            }
        }
    }

    private fun setupShowHiddenItems() {
        if (isRPlus() && !isExternalStorageManager()) {
            generalSection.settingsShowHiddenItems.text =
                "${getString(org.fossify.commons.R.string.show_hidden_items)} (${getString(org.fossify.commons.R.string.no_permission)})"
        } else {
            generalSection.settingsShowHiddenItems.setText(org.fossify.commons.R.string.show_hidden_items)
        }

        generalSection.settingsShowHiddenItems.isChecked = config.showHiddenMedia
        generalSection.settingsShowHiddenItemsHolder.setOnClickListener {
            if (isRPlus() && !isExternalStorageManager()) {
                GrantAllFilesDialog(this)
            } else if (config.showHiddenMedia) {
                toggleHiddenItems()
            } else {
                handleHiddenFolderPasswordProtection {
                    toggleHiddenItems()
                }
            }
        }
    }

    private fun toggleHiddenItems() {
        generalSection.settingsShowHiddenItems.toggle()
        config.showHiddenMedia = generalSection.settingsShowHiddenItems.isChecked
    }

    private fun setupSearchAllFiles() {
        generalSection.settingsSearchAllFiles.isChecked = config.searchAllFilesByDefault
        generalSection.settingsSearchAllFilesHolder.setOnClickListener {
            generalSection.settingsSearchAllFiles.toggle()
            config.searchAllFilesByDefault = generalSection.settingsSearchAllFiles.isChecked
        }
    }

    private fun setupAutoplayVideos() {
        videosSection.settingsAutoplayVideos.isChecked = config.autoplayVideos
        videosSection.settingsAutoplayVideosHolder.setOnClickListener {
            videosSection.settingsAutoplayVideos.toggle()
            config.autoplayVideos = videosSection.settingsAutoplayVideos.isChecked
        }
    }

    private fun setupRememberLastVideo() {
        videosSection.settingsRememberLastVideoPosition.isChecked = config.rememberLastVideoPosition
        videosSection.settingsRememberLastVideoPositionHolder.setOnClickListener {
            videosSection.settingsRememberLastVideoPosition.toggle()
            config.rememberLastVideoPosition = videosSection.settingsRememberLastVideoPosition.isChecked
        }
    }

    private fun setupLoopVideos() {
        videosSection.settingsLoopVideos.isChecked = config.loopVideos
        videosSection.settingsLoopVideosHolder.setOnClickListener {
            videosSection.settingsLoopVideos.toggle()
            config.loopVideos = videosSection.settingsLoopVideos.isChecked
        }
    }

    private fun setupOpenVideosOnSeparateScreen() {
        videosSection.settingsOpenVideosOnSeparateScreen.isChecked = config.gestureVideoPlayer
        videosSection.settingsOpenVideosOnSeparateScreenHolder.setOnClickListener {
            videosSection.settingsOpenVideosOnSeparateScreen.toggle()
            config.gestureVideoPlayer = videosSection.settingsOpenVideosOnSeparateScreen.isChecked
        }
    }

    private fun setupOnVideoTap() {
        videosSection.settingsOnVideoTap.text = getVideoPlayerTypeText()
        videosSection.settingsOnVideoTapHolder.setOnClickListener {
            val items = arrayListOf(
                RadioItem(VIDEO_PLAYER_APP, getString(R.string.open_in_app_player)),
                RadioItem(VIDEO_PLAYER_SYSTEM, getString(R.string.open_system_default_player))
            )

            RadioGroupDialog(
                activity = this@SettingsActivity,
                items = items,
                checkedItemId = config.videoPlayerType
            ) {
                config.videoPlayerType = it as Int
                videosSection.settingsOnVideoTap.text = getVideoPlayerTypeText()
            }
        }
    }

    private fun getVideoPlayerTypeText() = getString(
        when (config.videoPlayerType) {
            VIDEO_PLAYER_APP -> R.string.open_in_app_player
            else -> R.string.open_system_default_player
        }
    )

    private fun setupMaxBrightness() {
        fullscreenSection.settingsMaxBrightness.isChecked = config.maxBrightness
        fullscreenSection.settingsMaxBrightnessHolder.setOnClickListener {
            fullscreenSection.settingsMaxBrightness.toggle()
            config.maxBrightness = fullscreenSection.settingsMaxBrightness.isChecked
        }
    }

    private fun setupUltraHdrRendering() {
        fullscreenSection.settingsUltraHdrRenderingHolder.beVisibleIf(ColorModeHelper.isGainmapSupported())
        fullscreenSection.settingsUltraHdrRendering.isChecked = config.ultraHdrRendering
        fullscreenSection.settingsUltraHdrRenderingHolder.setOnClickListener {
            fullscreenSection.settingsUltraHdrRendering.toggle()
            config.ultraHdrRendering = fullscreenSection.settingsUltraHdrRendering.isChecked
        }
    }

    private fun setupCropThumbnails() {
        thumbnailsSection.settingsCropThumbnails.isChecked = config.cropThumbnails
        thumbnailsSection.settingsCropThumbnailsHolder.setOnClickListener {
            thumbnailsSection.settingsCropThumbnails.toggle()
            config.cropThumbnails = thumbnailsSection.settingsCropThumbnails.isChecked
        }
    }

    private fun setupAnimateGifs() {
        thumbnailsSection.settingsAnimateGifs.isChecked = config.animateGifs
        thumbnailsSection.settingsAnimateGifsHolder.setOnClickListener {
            thumbnailsSection.settingsAnimateGifs.toggle()
            config.animateGifs = thumbnailsSection.settingsAnimateGifs.isChecked
        }
    }

    private fun setupDarkBackground() {
        fullscreenSection.settingsBlackBackground.isChecked = config.blackBackground
        fullscreenSection.settingsBlackBackgroundHolder.setOnClickListener {
            fullscreenSection.settingsBlackBackground.toggle()
            config.blackBackground = fullscreenSection.settingsBlackBackground.isChecked
        }
    }

    private fun setupScrollHorizontally() {
        scrollingSection.settingsScrollHorizontally.isChecked = config.scrollHorizontally
        scrollingSection.settingsScrollHorizontallyHolder.setOnClickListener {
            scrollingSection.settingsScrollHorizontally.toggle()
            config.scrollHorizontally = scrollingSection.settingsScrollHorizontally.isChecked

            if (config.scrollHorizontally) {
                config.enablePullToRefresh = false
                scrollingSection.settingsEnablePullToRefresh.isChecked = false
            }
        }
    }

    private fun setupHideSystemUI() {
        fullscreenSection.settingsHideSystemUi.isChecked = config.hideSystemUI
        fullscreenSection.settingsHideSystemUiHolder.setOnClickListener {
            fullscreenSection.settingsHideSystemUi.toggle()
            config.hideSystemUI = fullscreenSection.settingsHideSystemUi.isChecked
        }
    }

    private fun setupHiddenItemPasswordProtection() {
        securitySection.settingsHiddenItemPasswordProtectionHolder.beGoneIf(isRPlus() && !isExternalStorageManager())
        securitySection.settingsHiddenItemPasswordProtection.isChecked = config.isHiddenPasswordProtectionOn
        securitySection.settingsHiddenItemPasswordProtectionHolder.setOnClickListener {
            val tabToShow = if (config.isHiddenPasswordProtectionOn) config.hiddenProtectionType else SHOW_ALL_TABS
            SecurityDialog(this, config.hiddenPasswordHash, tabToShow) { hash, type, success ->
                if (success) {
                    val hasPasswordProtection = config.isHiddenPasswordProtectionOn
                    securitySection.settingsHiddenItemPasswordProtection.isChecked = !hasPasswordProtection
                    config.isHiddenPasswordProtectionOn = !hasPasswordProtection
                    config.hiddenPasswordHash = if (hasPasswordProtection) "" else hash
                    config.hiddenProtectionType = type

                    if (config.isHiddenPasswordProtectionOn) {
                        val confirmationTextId = if (config.hiddenProtectionType == PROTECTION_FINGERPRINT)
                            org.fossify.commons.R.string.fingerprint_setup_successfully else org.fossify.commons.R.string.protection_setup_successfully
                        ConfirmationDialog(this, "", confirmationTextId, org.fossify.commons.R.string.ok, 0) { }
                    }
                }
            }
        }
    }

    private fun setupExcludedItemPasswordProtection() {
        securitySection.settingsExcludedItemPasswordProtectionHolder.beGoneIf(
            securitySection.settingsHiddenItemPasswordProtectionHolder.isVisible()
        )
        securitySection.settingsExcludedItemPasswordProtection.isChecked = config.isExcludedPasswordProtectionOn
        securitySection.settingsExcludedItemPasswordProtectionHolder.setOnClickListener {
            val tabToShow = if (config.isExcludedPasswordProtectionOn) config.excludedProtectionType else SHOW_ALL_TABS
            SecurityDialog(this, config.excludedPasswordHash, tabToShow) { hash, type, success ->
                if (success) {
                    val hasPasswordProtection = config.isExcludedPasswordProtectionOn
                    securitySection.settingsExcludedItemPasswordProtection.isChecked = !hasPasswordProtection
                    config.isExcludedPasswordProtectionOn = !hasPasswordProtection
                    config.excludedPasswordHash = if (hasPasswordProtection) "" else hash
                    config.excludedProtectionType = type

                    if (config.isExcludedPasswordProtectionOn) {
                        val confirmationTextId = if (config.excludedProtectionType == PROTECTION_FINGERPRINT)
                            org.fossify.commons.R.string.fingerprint_setup_successfully else org.fossify.commons.R.string.protection_setup_successfully
                        ConfirmationDialog(this, "", confirmationTextId, org.fossify.commons.R.string.ok, 0) { }
                    }
                }
            }
        }
    }

    private fun setupAppPasswordProtection() {
        securitySection.settingsAppPasswordProtection.isChecked = config.isAppPasswordProtectionOn
        securitySection.settingsAppPasswordProtectionHolder.setOnClickListener {
            val tabToShow = if (config.isAppPasswordProtectionOn) config.appProtectionType else SHOW_ALL_TABS
            SecurityDialog(this, config.appPasswordHash, tabToShow) { hash, type, success ->
                if (success) {
                    val hasPasswordProtection = config.isAppPasswordProtectionOn
                    securitySection.settingsAppPasswordProtection.isChecked = !hasPasswordProtection
                    config.isAppPasswordProtectionOn = !hasPasswordProtection
                    config.appPasswordHash = if (hasPasswordProtection) "" else hash
                    config.appProtectionType = type

                    if (config.isAppPasswordProtectionOn) {
                        val confirmationTextId = if (config.appProtectionType == PROTECTION_FINGERPRINT)
                            org.fossify.commons.R.string.fingerprint_setup_successfully else org.fossify.commons.R.string.protection_setup_successfully
                        ConfirmationDialog(this, "", confirmationTextId, org.fossify.commons.R.string.ok, 0) { }
                    }
                }
            }
        }
    }

    private fun setupFileDeletionPasswordProtection() {
        securitySection.settingsFileDeletionPasswordProtection.isChecked = config.isDeletePasswordProtectionOn
        securitySection.settingsFileDeletionPasswordProtectionHolder.setOnClickListener {
            val tabToShow = if (config.isDeletePasswordProtectionOn) config.deleteProtectionType else SHOW_ALL_TABS
            SecurityDialog(this, config.deletePasswordHash, tabToShow) { hash, type, success ->
                if (success) {
                    val hasPasswordProtection = config.isDeletePasswordProtectionOn
                    securitySection.settingsFileDeletionPasswordProtection.isChecked = !hasPasswordProtection
                    config.isDeletePasswordProtectionOn = !hasPasswordProtection
                    config.deletePasswordHash = if (hasPasswordProtection) "" else hash
                    config.deleteProtectionType = type

                    if (config.isDeletePasswordProtectionOn) {
                        val confirmationTextId = if (config.deleteProtectionType == PROTECTION_FINGERPRINT)
                            org.fossify.commons.R.string.fingerprint_setup_successfully else org.fossify.commons.R.string.protection_setup_successfully
                        ConfirmationDialog(this, "", confirmationTextId, org.fossify.commons.R.string.ok, 0) { }
                    }
                }
            }
        }
    }

    private fun setupDeleteEmptyFolders() {
        fileOperationsSection.settingsDeleteEmptyFolders.isChecked = config.deleteEmptyFolders
        fileOperationsSection.settingsDeleteEmptyFoldersHolder.setOnClickListener {
            fileOperationsSection.settingsDeleteEmptyFolders.toggle()
            config.deleteEmptyFolders = fileOperationsSection.settingsDeleteEmptyFolders.isChecked
        }
    }

    private fun setupKeepScreenOn() {
        fullscreenSection.settingsKeepScreenOnFullscreenPhotos.isChecked = config.keepScreenOn
        fullscreenSection.settingsKeepScreenOnFullscreenPhotosHolder.setOnClickListener {
            fullscreenSection.settingsKeepScreenOnFullscreenPhotos.toggle()
            config.keepScreenOn = fullscreenSection.settingsKeepScreenOnFullscreenPhotos.isChecked
        }
    }

    private fun setupAllowPhotoGestures() {
        fullscreenSection.settingsAllowPhotoGestures.isChecked = config.allowPhotoGestures
        fullscreenSection.settingsAllowPhotoGesturesHolder.setOnClickListener {
            fullscreenSection.settingsAllowPhotoGestures.toggle()
            config.allowPhotoGestures = fullscreenSection.settingsAllowPhotoGestures.isChecked
        }
    }

    private fun setupAllowVideoGestures() {
        videosSection.settingsAllowVideoGestures.isChecked = config.allowVideoGestures
        videosSection.settingsAllowVideoGesturesHolder.setOnClickListener {
            videosSection.settingsAllowVideoGestures.toggle()
            config.allowVideoGestures = videosSection.settingsAllowVideoGestures.isChecked
        }
    }

    private fun setupAllowDownGesture() {
        fullscreenSection.settingsAllowDownGesture.isChecked = config.allowDownGesture
        fullscreenSection.settingsAllowDownGestureHolder.setOnClickListener {
            fullscreenSection.settingsAllowDownGesture.toggle()
            config.allowDownGesture = fullscreenSection.settingsAllowDownGesture.isChecked
        }
    }

    private fun setupAllowRotatingWithGestures() {
        deepZoomSection.settingsAllowRotatingWithGestures.isChecked = config.allowRotatingWithGestures
        deepZoomSection.settingsAllowRotatingWithGesturesHolder.setOnClickListener {
            deepZoomSection.settingsAllowRotatingWithGestures.toggle()
            config.allowRotatingWithGestures = deepZoomSection.settingsAllowRotatingWithGestures.isChecked
        }
    }

    private fun setupShowNotch() {
        fullscreenSection.settingsShowNotchHolder.beVisibleIf(isPiePlus())
        fullscreenSection.settingsShowNotch.isChecked = config.showNotch
        fullscreenSection.settingsShowNotchHolder.setOnClickListener {
            fullscreenSection.settingsShowNotch.toggle()
            config.showNotch = fullscreenSection.settingsShowNotch.isChecked
        }
    }

    private fun setupFileThumbnailStyle() {
        thumbnailsSection.settingsFileThumbnailStyleHolder.setOnClickListener {
            ChangeFileThumbnailStyleDialog(this)
        }
    }

    private fun setupFolderThumbnailStyle() {
        thumbnailsSection.settingsFolderThumbnailStyle.text = getFolderStyleText()
        thumbnailsSection.settingsFolderThumbnailStyleHolder.setOnClickListener {
            ChangeFolderThumbnailStyleDialog(this) {
                thumbnailsSection.settingsFolderThumbnailStyle.text = getFolderStyleText()
            }
        }
    }

    private fun getFolderStyleText() = getString(
        when (config.folderStyle) {
            FOLDER_STYLE_SQUARE -> R.string.square
            else -> R.string.rounded_corners
        }
    )

    private fun setupKeepLastModified() {
        fileOperationsSection.settingsKeepLastModified.isChecked = config.keepLastModified
        fileOperationsSection.settingsKeepLastModifiedHolder.setOnClickListener {
            handleMediaManagementPrompt {
                fileOperationsSection.settingsKeepLastModified.toggle()
                config.keepLastModified = fileOperationsSection.settingsKeepLastModified.isChecked
            }
        }
    }

    private fun setupEnablePullToRefresh() {
        scrollingSection.settingsEnablePullToRefresh.isChecked = config.enablePullToRefresh
        scrollingSection.settingsEnablePullToRefreshHolder.setOnClickListener {
            scrollingSection.settingsEnablePullToRefresh.toggle()
            config.enablePullToRefresh = scrollingSection.settingsEnablePullToRefresh.isChecked
        }
    }

    private fun setupAllowZoomingImages() {
        deepZoomSection.settingsAllowZoomingImages.isChecked = config.allowZoomingImages
        updateDeepZoomToggleButtons()
        deepZoomSection.settingsAllowZoomingImagesHolder.setOnClickListener {
            deepZoomSection.settingsAllowZoomingImages.toggle()
            config.allowZoomingImages = deepZoomSection.settingsAllowZoomingImages.isChecked
            updateDeepZoomToggleButtons()
        }
    }

    private fun updateDeepZoomToggleButtons() {
        deepZoomSection.settingsAllowRotatingWithGesturesHolder.beVisibleIf(config.allowZoomingImages)
        deepZoomSection.settingsShowHighestQualityHolder.beVisibleIf(config.allowZoomingImages)
        deepZoomSection.settingsAllowOneToOneZoomHolder.beVisibleIf(config.allowZoomingImages)
    }

    private fun setupShowHighestQuality() {
        deepZoomSection.settingsShowHighestQuality.isChecked = config.showHighestQuality
        deepZoomSection.settingsShowHighestQualityHolder.setOnClickListener {
            deepZoomSection.settingsShowHighestQuality.toggle()
            config.showHighestQuality = deepZoomSection.settingsShowHighestQuality.isChecked
        }
    }

    private fun setupAllowOneToOneZoom() {
        deepZoomSection.settingsAllowOneToOneZoom.isChecked = config.allowOneToOneZoom
        deepZoomSection.settingsAllowOneToOneZoomHolder.setOnClickListener {
            deepZoomSection.settingsAllowOneToOneZoom.toggle()
            config.allowOneToOneZoom = deepZoomSection.settingsAllowOneToOneZoom.isChecked
        }
    }

    private fun setupAllowInstantChange() {
        fullscreenSection.settingsAllowInstantChange.isChecked = config.allowInstantChange
        fullscreenSection.settingsAllowInstantChangeHolder.setOnClickListener {
            fullscreenSection.settingsAllowInstantChange.toggle()
            config.allowInstantChange = fullscreenSection.settingsAllowInstantChange.isChecked
        }
    }

    private fun setupShowExtendedDetails() {
        extendedDetailsSection.settingsShowExtendedDetails.isChecked = config.showExtendedDetails
        updateExtendedDetailsButtons()
        extendedDetailsSection.settingsShowExtendedDetailsHolder.setOnClickListener {
            extendedDetailsSection.settingsShowExtendedDetails.toggle()
            config.showExtendedDetails = extendedDetailsSection.settingsShowExtendedDetails.isChecked
            updateExtendedDetailsButtons()
        }
    }

    private fun setupHideExtendedDetails() {
        extendedDetailsSection.settingsHideExtendedDetails.isChecked = config.hideExtendedDetails
        extendedDetailsSection.settingsHideExtendedDetailsHolder.setOnClickListener {
            extendedDetailsSection.settingsHideExtendedDetails.toggle()
            config.hideExtendedDetails = extendedDetailsSection.settingsHideExtendedDetails.isChecked
        }
    }

    private fun setupManageExtendedDetails() {
        extendedDetailsSection.settingsManageExtendedDetailsHolder.setOnClickListener {
            ManageExtendedDetailsDialog(this) {
                if (config.extendedDetails == 0) {
                    extendedDetailsSection.settingsShowExtendedDetailsHolder.callOnClick()
                }
            }
        }
    }

    private fun updateExtendedDetailsButtons() {
        extendedDetailsSection.settingsManageExtendedDetailsHolder.beVisibleIf(config.showExtendedDetails)
        extendedDetailsSection.settingsHideExtendedDetailsHolder.beVisibleIf(config.showExtendedDetails)
    }

    private fun setupSkipDeleteConfirmation() {
        fileOperationsSection.settingsSkipDeleteConfirmation.isChecked = config.skipDeleteConfirmation
        fileOperationsSection.settingsSkipDeleteConfirmationHolder.setOnClickListener {
            fileOperationsSection.settingsSkipDeleteConfirmation.toggle()
            config.skipDeleteConfirmation = fileOperationsSection.settingsSkipDeleteConfirmation.isChecked
        }
    }

    private fun setupScreenRotation() {
        fullscreenSection.settingsScreenRotation.text = getScreenRotationText()
        fullscreenSection.settingsScreenRotationHolder.setOnClickListener {
            val items = arrayListOf(
                RadioItem(ROTATE_BY_SYSTEM_SETTING, getString(R.string.screen_rotation_system_setting)),
                RadioItem(ROTATE_BY_DEVICE_ROTATION, getString(R.string.screen_rotation_device_rotation)),
                RadioItem(ROTATE_BY_ASPECT_RATIO, getString(R.string.screen_rotation_aspect_ratio))
            )

            RadioGroupDialog(this@SettingsActivity, items, config.screenRotation) {
                config.screenRotation = it as Int
                fullscreenSection.settingsScreenRotation.text = getScreenRotationText()
            }
        }
    }

    private fun getScreenRotationText() = getString(
        when (config.screenRotation) {
            ROTATE_BY_SYSTEM_SETTING -> R.string.screen_rotation_system_setting
            ROTATE_BY_DEVICE_ROTATION -> R.string.screen_rotation_device_rotation
            else -> R.string.screen_rotation_aspect_ratio
        }
    )

    private fun setupBottomActions() {
        bottomActionsSection.settingsBottomActionsCheckbox.isChecked = config.bottomActions
        bottomActionsSection.settingsManageBottomActionsHolder.beVisibleIf(config.bottomActions)
        bottomActionsSection.settingsBottomActionsCheckboxHolder.setOnClickListener {
            bottomActionsSection.settingsBottomActionsCheckbox.toggle()
            config.bottomActions = bottomActionsSection.settingsBottomActionsCheckbox.isChecked
            bottomActionsSection.settingsManageBottomActionsHolder.beVisibleIf(config.bottomActions)
        }
    }

    private fun setupManageBottomActions() {
        bottomActionsSection.settingsManageBottomActionsHolder.setOnClickListener {
            ManageBottomActionsDialog(this) {
                if (config.visibleBottomActions == 0) {
                    bottomActionsSection.settingsBottomActionsCheckboxHolder.callOnClick()
                    config.bottomActions = false
                    config.visibleBottomActions = DEFAULT_BOTTOM_ACTIONS
                }
            }
        }
    }

    private fun setupUseRecycleBin() {
        updateRecycleBinButtons()
        recycleBinSection.settingsUseRecycleBin.isChecked = config.useRecycleBin
        recycleBinSection.settingsUseRecycleBinHolder.setOnClickListener {
            recycleBinSection.settingsUseRecycleBin.toggle()
            config.useRecycleBin = recycleBinSection.settingsUseRecycleBin.isChecked
            updateRecycleBinButtons()
            updateRecycleBinCleanup()
        }
    }

    private fun setupAutoCleanRecycleBin() {
        recycleBinSection.settingsAutoCleanRecycleBin.isChecked = config.autoCleanRecycleBin
        recycleBinSection.settingsAutoCleanRecycleBinHolder.setOnClickListener {
            recycleBinSection.settingsAutoCleanRecycleBin.toggle()
            config.autoCleanRecycleBin = recycleBinSection.settingsAutoCleanRecycleBin.isChecked
            updateRecycleBinCleanup()
        }
    }

    private fun updateRecycleBinCleanup() {
        val context = applicationContext
        GalleryDispatchers.appScope.launch(GalleryDispatchers.batchFiles) {
            RecycleBinCleanupWorker.updateSchedule(context)
        }
    }

    private fun setupShowRecycleBin() {
        recycleBinSection.settingsShowRecycleBin.isChecked = config.showRecycleBinAtFolders
        recycleBinSection.settingsShowRecycleBinHolder.setOnClickListener {
            recycleBinSection.settingsShowRecycleBin.toggle()
            config.showRecycleBinAtFolders = recycleBinSection.settingsShowRecycleBin.isChecked
            updateRecycleBinButtons()
        }
    }

    private fun setupShowRecycleBinLast() {
        recycleBinSection.settingsShowRecycleBinLast.isChecked = config.showRecycleBinLast
        recycleBinSection.settingsShowRecycleBinLastHolder.setOnClickListener {
            recycleBinSection.settingsShowRecycleBinLast.toggle()
            config.showRecycleBinLast = recycleBinSection.settingsShowRecycleBinLast.isChecked
            if (config.showRecycleBinLast) {
                config.removePinnedFolders(setOf(RECYCLE_BIN))
            }
        }
    }

    private fun updateRecycleBinButtons() {
        recycleBinSection.settingsShowRecycleBinLastHolder.beVisibleIf(
            config.useRecycleBin && config.showRecycleBinAtFolders
        )
        recycleBinSection.settingsEmptyRecycleBinHolder.beVisibleIf(config.useRecycleBin)
        recycleBinSection.settingsShowRecycleBinHolder.beVisibleIf(config.useRecycleBin)
        recycleBinSection.settingsAutoCleanRecycleBinHolder.beVisibleIf(config.useRecycleBin)
    }

    private fun setupEmptyRecycleBin() {
        ensureBackgroundThread {
            try {
                mRecycleBinContentSize = mediaDB.getDeletedMedia().sumByLong { medium ->
                    val size = medium.size
                    if (size == 0L) {
                        val path = medium.path.removePrefix(RECYCLE_BIN).prependIndent(recycleBinPath)
                        File(path).length()
                    } else {
                        size
                    }
                }
            } catch (ignored: Exception) {
            }

            runOnUiThread {
                recycleBinSection.settingsEmptyRecycleBinSize.text = mRecycleBinContentSize.formatSize()
            }
        }

        recycleBinSection.settingsEmptyRecycleBinHolder.setOnClickListener {
            if (mRecycleBinContentSize == 0L) {
                toast(org.fossify.commons.R.string.recycle_bin_empty)
            } else {
                showRecycleBinEmptyingDialog {
                    emptyTheRecycleBin()
                    mRecycleBinContentSize = 0L
                    recycleBinSection.settingsEmptyRecycleBinSize.text = 0L.formatSize()
                }
            }
        }
    }

    private fun setupClearCache() {
        ensureBackgroundThread {
            val size = cacheDir.getProperSize(true).formatSize()
            runOnUiThread {
                migratingSection.settingsClearCacheSize.text = size
            }
        }

        migratingSection.settingsClearCacheHolder.setOnClickListener {
            ensureBackgroundThread {
                cacheDir.deleteRecursively()
                val size = cacheDir.getProperSize(true).formatSize()
                runOnUiThread {
                    migratingSection.settingsClearCacheSize.text = size
                }
            }
        }
    }

    private fun setupExportFavorites() {
        migratingSection.settingsExportFavoritesHolder.setOnClickListener {
            if (isQPlus()) {
                ExportFavoritesDialog(this, getExportFavoritesFilename(), true) { path, filename ->
                    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TITLE, filename)
                        addCategory(Intent.CATEGORY_OPENABLE)

                        try {
                            startActivityForResult(this, SELECT_EXPORT_FAVORITES_FILE_INTENT)
                        } catch (e: ActivityNotFoundException) {
                            toast(org.fossify.commons.R.string.system_service_disabled, Toast.LENGTH_LONG)
                        } catch (e: Exception) {
                            showErrorToast(e)
                        }
                    }
                }
            } else {
                handlePermission(PERMISSION_WRITE_STORAGE) {
                    if (it) {
                        ExportFavoritesDialog(this, getExportFavoritesFilename(), false) { path, filename ->
                            val file = File(path)
                            getFileOutputStream(file.toFileDirItem(this), true) {
                                exportFavoritesTo(it)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun exportFavoritesTo(outputStream: OutputStream?) {
        if (outputStream == null) {
            toast(org.fossify.commons.R.string.unknown_error_occurred)
            return
        }

        ensureBackgroundThread {
            val favoritePaths = favoritesDB.getValidFavoritePaths()
            if (favoritePaths.isNotEmpty()) {
                outputStream.bufferedWriter().use { out ->
                    favoritePaths.forEach { path ->
                        out.writeLn(path)
                    }
                }

                toast(org.fossify.commons.R.string.exporting_successful)
            } else {
                toast(org.fossify.commons.R.string.no_items_found)
            }
        }
    }

    private fun getExportFavoritesFilename(): String {
        val appName = baseConfig.appId.removeSuffix(".debug").removePrefix("org.fossify.")
        return "$appName-favorites_${getCurrentFormattedDateTime()}"
    }

    private fun setupImportFavorites() {
        migratingSection.settingsImportFavoritesHolder.setOnClickListener {
            if (isQPlus()) {
                Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                    startActivityForResult(this, SELECT_IMPORT_FAVORITES_FILE_INTENT)
                }
            } else {
                handlePermission(PERMISSION_READ_STORAGE) {
                    if (it) {
                        FilePickerDialog(this) {
                            ensureBackgroundThread {
                                importFavorites(File(it).inputStream())
                            }
                        }
                    }
                }
            }
        }
    }

    private fun importFavorites(inputStream: InputStream?) {
        if (inputStream == null) {
            toast(org.fossify.commons.R.string.unknown_error_occurred)
            return
        }

        ensureBackgroundThread {
            var importedItems = 0
            inputStream.bufferedReader().use {
                while (true) {
                    try {
                        val line = it.readLine() ?: break
                        if (getDoesFilePathExist(line)) {
                            val favorite = getFavoriteFromPath(line)
                            favoritesDB.insert(favorite)
                            importedItems++
                        }
                    } catch (e: Exception) {
                        showErrorToast(e)
                    }
                }
            }

            toast(if (importedItems > 0) org.fossify.commons.R.string.importing_successful else org.fossify.commons.R.string.no_entries_for_importing)
        }
    }

    private fun setupExportSettings() {
        migratingSection.settingsExportHolder.setOnClickListener {
            val configItems = LinkedHashMap<String, Any>().apply {
                put(TEXT_COLOR, config.textColor)
                put(BACKGROUND_COLOR, config.backgroundColor)
                put(PRIMARY_COLOR, config.primaryColor)
                put(ACCENT_COLOR, config.accentColor)
                put(APP_ICON_COLOR, config.appIconColor)
                put(USE_ENGLISH, config.useEnglish)
                put(WAS_USE_ENGLISH_TOGGLED, config.wasUseEnglishToggled)
                put(WIDGET_BG_COLOR, config.widgetBgColor)
                put(WIDGET_TEXT_COLOR, config.widgetTextColor)
                put(DATE_FORMAT, config.dateFormat)
                put(USE_24_HOUR_FORMAT, config.use24HourFormat)
                put(INCLUDED_FOLDERS, TextUtils.join(",", config.includedFolders))
                put(EXCLUDED_FOLDERS, TextUtils.join(",", config.excludedFolders))
                put(SHOW_HIDDEN_MEDIA, config.showHiddenMedia)
                put(FILE_LOADING_PRIORITY, config.fileLoadingPriority)
                put(AUTOPLAY_VIDEOS, config.autoplayVideos)
                put(REMEMBER_LAST_VIDEO_POSITION, config.rememberLastVideoPosition)
                put(LOOP_VIDEOS, config.loopVideos)
                put(GESTURE_VIDEO_PLAYER, config.gestureVideoPlayer)
                put(VIDEO_PLAYER_TYPE, config.videoPlayerType)
                put(ALLOW_VIDEO_GESTURES, config.allowVideoGestures)
                put(ANIMATE_GIFS, config.animateGifs)
                put(CROP_THUMBNAILS, config.cropThumbnails)
                put(SHOW_THUMBNAIL_VIDEO_DURATION, config.showThumbnailVideoDuration)
                put(SHOW_THUMBNAIL_FILE_TYPES, config.showThumbnailFileTypes)
                put(MARK_FAVORITE_ITEMS, config.markFavoriteItems)
                put(SCROLL_HORIZONTALLY, config.scrollHorizontally)
                put(ENABLE_PULL_TO_REFRESH, config.enablePullToRefresh)
                put(MAX_BRIGHTNESS, config.maxBrightness)
                put(ULTRA_HDR_RENDERING, config.ultraHdrRendering)
                put(BLACK_BACKGROUND, config.blackBackground)
                put(HIDE_SYSTEM_UI, config.hideSystemUI)
                put(ALLOW_INSTANT_CHANGE, config.allowInstantChange)
                put(KEEP_SCREEN_ON, config.keepScreenOn)
                put(ALLOW_PHOTO_GESTURES, config.allowPhotoGestures)
                put(ALLOW_DOWN_GESTURE, config.allowDownGesture)
                put(ALLOW_ROTATING_WITH_GESTURES, config.allowRotatingWithGestures)
                put(SHOW_NOTCH, config.showNotch)
                put(SCREEN_ROTATION, config.screenRotation)
                put(ALLOW_ZOOMING_IMAGES, config.allowZoomingImages)
                put(SHOW_HIGHEST_QUALITY, config.showHighestQuality)
                put(ALLOW_ONE_TO_ONE_ZOOM, config.allowOneToOneZoom)
                put(SHOW_EXTENDED_DETAILS, config.showExtendedDetails)
                put(HIDE_EXTENDED_DETAILS, config.hideExtendedDetails)
                put(EXTENDED_DETAILS, config.extendedDetails)
                put(DELETE_EMPTY_FOLDERS, config.deleteEmptyFolders)
                put(KEEP_LAST_MODIFIED, config.keepLastModified)
                put(SKIP_DELETE_CONFIRMATION, config.skipDeleteConfirmation)
                put(BOTTOM_ACTIONS, config.bottomActions)
                put(VISIBLE_BOTTOM_ACTIONS, config.visibleBottomActions)
                put(USE_RECYCLE_BIN, config.useRecycleBin)
                put(AUTO_CLEAN_RECYCLE_BIN, config.autoCleanRecycleBin)
                put(SHOW_RECYCLE_BIN_AT_FOLDERS, config.showRecycleBinAtFolders)
                put(SHOW_RECYCLE_BIN_LAST, config.showRecycleBinLast)
                put(SORT_ORDER, config.sorting)
                put(DIRECTORY_SORT_ORDER, config.directorySorting)
                put(GROUP_BY, config.groupBy)
                put(GROUP_DIRECT_SUBFOLDERS, config.groupDirectSubfolders)
                put(PINNED_FOLDERS, TextUtils.join(",", config.pinnedFolders))
                put(DISPLAY_FILE_NAMES, config.displayFileNames)
                put(FILTER_MEDIA, config.filterMedia)
                put(DIR_COLUMN_CNT, config.dirColumnCnt)
                put(MEDIA_COLUMN_CNT, config.mediaColumnCnt)
                put(SHOW_ALL, config.showAll)
                put(SHOW_WIDGET_FOLDER_NAME, config.showWidgetFolderName)
                put(VIEW_TYPE_FILES, config.viewTypeFiles)
                put(VIEW_TYPE_FOLDERS, config.viewTypeFolders)
                put(SLIDESHOW_INTERVAL, config.slideshowInterval)
                put(SLIDESHOW_INCLUDE_VIDEOS, config.slideshowIncludeVideos)
                put(SLIDESHOW_INCLUDE_GIFS, config.slideshowIncludeGIFs)
                put(SLIDESHOW_RANDOM_ORDER, config.slideshowRandomOrder)
                put(SLIDESHOW_MOVE_BACKWARDS, config.slideshowMoveBackwards)
                put(SLIDESHOW_LOOP, config.loopSlideshow)
                put(LAST_EDITOR_CROP_ASPECT_RATIO, config.lastEditorCropAspectRatio)
                put(LAST_EDITOR_CROP_OTHER_ASPECT_RATIO_X, config.lastEditorCropOtherAspectRatioX)
                put(LAST_EDITOR_CROP_OTHER_ASPECT_RATIO_Y, config.lastEditorCropOtherAspectRatioY)
                put(LAST_CONFLICT_RESOLUTION, config.lastConflictResolution)
                put(LAST_CONFLICT_APPLY_TO_ALL, config.lastConflictApplyToAll)
                put(EDITOR_BRUSH_COLOR, config.editorBrushColor)
                put(EDITOR_BRUSH_HARDNESS, config.editorBrushHardness)
                put(EDITOR_BRUSH_SIZE, config.editorBrushSize)
                put(ALBUM_COVERS, config.albumCovers)
                put(FOLDER_THUMBNAIL_STYLE, config.folderStyle)
                put(FOLDER_MEDIA_COUNT, config.showFolderMediaCount)
                put(LIMIT_FOLDER_TITLE, config.limitFolderTitle)
                put(THUMBNAIL_SPACING, config.thumbnailSpacing)
                put(FILE_ROUNDED_CORNERS, config.fileRoundedCorners)
                put(SEARCH_ALL_FILES_BY_DEFAULT, config.searchAllFilesByDefault)
            }

            exportSettings(configItems)
        }
    }

    private fun setupImportSettings() {
        migratingSection.settingsImportHolder.setOnClickListener {
            if (isQPlus()) {
                Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                    startActivityForResult(this, PICK_IMPORT_SOURCE_INTENT)
                }
            } else {
                handlePermission(PERMISSION_READ_STORAGE) {
                    if (it) {
                        FilePickerDialog(this) {
                            ensureBackgroundThread {
                                parseFile(File(it).inputStream())
                            }
                        }
                    }
                }
            }
        }
    }

    private fun parseFile(inputStream: InputStream?) {
        if (inputStream == null) {
            toast(org.fossify.commons.R.string.unknown_error_occurred)
            return
        }

        var importedItems = 0
        val configValues = LinkedHashMap<String, Any>()
        inputStream.bufferedReader().use {
            while (true) {
                try {
                    val line = it.readLine() ?: break
                    val split = line.split("=".toRegex(), 2)
                    if (split.size == 2) {
                        configValues[split[0]] = split[1]
                    }
                    importedItems++
                } catch (e: Exception) {
                    showErrorToast(e)
                }
            }
        }

        for ((key, value) in configValues) {
            when (key) {
                TEXT_COLOR -> config.textColor = value.toInt()
                BACKGROUND_COLOR -> config.backgroundColor = value.toInt()
                PRIMARY_COLOR -> config.primaryColor = value.toInt()
                ACCENT_COLOR -> config.accentColor = value.toInt()
                APP_ICON_COLOR -> {
                    if (getAppIconColors().contains(value.toInt())) {
                        config.appIconColor = value.toInt()
                        checkAppIconColor()
                    }
                }

                USE_ENGLISH -> config.useEnglish = value.toBoolean()
                WAS_USE_ENGLISH_TOGGLED -> config.wasUseEnglishToggled = value.toBoolean()
                WIDGET_BG_COLOR -> config.widgetBgColor = value.toInt()
                WIDGET_TEXT_COLOR -> config.widgetTextColor = value.toInt()
                DATE_FORMAT -> config.dateFormat = value.toString()
                USE_24_HOUR_FORMAT -> config.use24HourFormat = value.toBoolean()
                INCLUDED_FOLDERS -> config.addIncludedFolders(value.toStringSet())
                EXCLUDED_FOLDERS -> config.addExcludedFolders(value.toStringSet())
                SHOW_HIDDEN_MEDIA -> config.showHiddenMedia = value.toBoolean()
                FILE_LOADING_PRIORITY -> config.fileLoadingPriority = value.toInt()
                AUTOPLAY_VIDEOS -> config.autoplayVideos = value.toBoolean()
                REMEMBER_LAST_VIDEO_POSITION -> config.rememberLastVideoPosition = value.toBoolean()
                LOOP_VIDEOS -> config.loopVideos = value.toBoolean()
                GESTURE_VIDEO_PLAYER -> config.gestureVideoPlayer = value.toBoolean()
                VIDEO_PLAYER_TYPE -> config.videoPlayerType = value.toInt()
                ALLOW_VIDEO_GESTURES -> config.allowVideoGestures = value.toBoolean()
                ANIMATE_GIFS -> config.animateGifs = value.toBoolean()
                CROP_THUMBNAILS -> config.cropThumbnails = value.toBoolean()
                SHOW_THUMBNAIL_VIDEO_DURATION -> config.showThumbnailVideoDuration = value.toBoolean()
                SHOW_THUMBNAIL_FILE_TYPES -> config.showThumbnailFileTypes = value.toBoolean()
                MARK_FAVORITE_ITEMS -> config.markFavoriteItems = value.toBoolean()
                SCROLL_HORIZONTALLY -> config.scrollHorizontally = value.toBoolean()
                ENABLE_PULL_TO_REFRESH -> config.enablePullToRefresh = value.toBoolean()
                MAX_BRIGHTNESS -> config.maxBrightness = value.toBoolean()
                ULTRA_HDR_RENDERING -> config.ultraHdrRendering = value.toBoolean()
                BLACK_BACKGROUND -> config.blackBackground = value.toBoolean()
                HIDE_SYSTEM_UI -> config.hideSystemUI = value.toBoolean()
                ALLOW_INSTANT_CHANGE -> config.allowInstantChange = value.toBoolean()
                KEEP_SCREEN_ON -> config.keepScreenOn = value.toBoolean()
                ALLOW_PHOTO_GESTURES -> config.allowPhotoGestures = value.toBoolean()
                ALLOW_DOWN_GESTURE -> config.allowDownGesture = value.toBoolean()
                ALLOW_ROTATING_WITH_GESTURES -> config.allowRotatingWithGestures = value.toBoolean()
                SHOW_NOTCH -> config.showNotch = value.toBoolean()
                SCREEN_ROTATION -> config.screenRotation = value.toInt()
                ALLOW_ZOOMING_IMAGES -> config.allowZoomingImages = value.toBoolean()
                SHOW_HIGHEST_QUALITY -> config.showHighestQuality = value.toBoolean()
                ALLOW_ONE_TO_ONE_ZOOM -> config.allowOneToOneZoom = value.toBoolean()
                SHOW_EXTENDED_DETAILS -> config.showExtendedDetails = value.toBoolean()
                HIDE_EXTENDED_DETAILS -> config.hideExtendedDetails = value.toBoolean()
                EXTENDED_DETAILS -> config.extendedDetails = value.toInt()
                DELETE_EMPTY_FOLDERS -> config.deleteEmptyFolders = value.toBoolean()
                KEEP_LAST_MODIFIED -> config.keepLastModified = value.toBoolean()
                SKIP_DELETE_CONFIRMATION -> config.skipDeleteConfirmation = value.toBoolean()
                BOTTOM_ACTIONS -> config.bottomActions = value.toBoolean()
                VISIBLE_BOTTOM_ACTIONS -> config.visibleBottomActions = value.toInt()
                USE_RECYCLE_BIN -> config.useRecycleBin = value.toBoolean()
                AUTO_CLEAN_RECYCLE_BIN -> config.autoCleanRecycleBin = value.toBoolean()
                SHOW_RECYCLE_BIN_AT_FOLDERS -> config.showRecycleBinAtFolders = value.toBoolean()
                SHOW_RECYCLE_BIN_LAST -> config.showRecycleBinLast = value.toBoolean()
                SORT_ORDER -> config.sorting = value.toInt()
                DIRECTORY_SORT_ORDER -> config.directorySorting = value.toInt()
                GROUP_BY -> config.groupBy = value.toInt()
                GROUP_DIRECT_SUBFOLDERS -> config.groupDirectSubfolders = value.toBoolean()
                PINNED_FOLDERS -> config.addPinnedFolders(value.toStringSet())
                DISPLAY_FILE_NAMES -> config.displayFileNames = value.toBoolean()
                FILTER_MEDIA -> config.filterMedia = value.toInt()
                DIR_COLUMN_CNT -> config.dirColumnCnt = value.toInt()
                MEDIA_COLUMN_CNT -> config.mediaColumnCnt = value.toInt()
                SHOW_ALL -> config.showAll = value.toBoolean()
                SHOW_WIDGET_FOLDER_NAME -> config.showWidgetFolderName = value.toBoolean()
                VIEW_TYPE_FILES -> config.viewTypeFiles = value.toInt()
                VIEW_TYPE_FOLDERS -> config.viewTypeFolders = value.toInt()
                SLIDESHOW_INTERVAL -> config.slideshowInterval = value.toInt()
                SLIDESHOW_INCLUDE_VIDEOS -> config.slideshowIncludeVideos = value.toBoolean()
                SLIDESHOW_INCLUDE_GIFS -> config.slideshowIncludeGIFs = value.toBoolean()
                SLIDESHOW_RANDOM_ORDER -> config.slideshowRandomOrder = value.toBoolean()
                SLIDESHOW_MOVE_BACKWARDS -> config.slideshowMoveBackwards = value.toBoolean()
                SLIDESHOW_LOOP -> config.loopSlideshow = value.toBoolean()
                LAST_EDITOR_CROP_ASPECT_RATIO -> config.lastEditorCropAspectRatio = value.toInt()
                LAST_EDITOR_CROP_OTHER_ASPECT_RATIO_X -> config.lastEditorCropOtherAspectRatioX = value.toString().toFloat()
                LAST_EDITOR_CROP_OTHER_ASPECT_RATIO_Y -> config.lastEditorCropOtherAspectRatioY = value.toString().toFloat()
                LAST_CONFLICT_RESOLUTION -> config.lastConflictResolution = value.toInt()
                LAST_CONFLICT_APPLY_TO_ALL -> config.lastConflictApplyToAll = value.toBoolean()
                EDITOR_BRUSH_COLOR -> config.editorBrushColor = value.toInt()
                EDITOR_BRUSH_HARDNESS -> config.editorBrushHardness = value.toString().toFloat()
                EDITOR_BRUSH_SIZE -> config.editorBrushSize = value.toString().toFloat()
                FOLDER_THUMBNAIL_STYLE -> config.folderStyle = value.toInt()
                FOLDER_MEDIA_COUNT -> config.showFolderMediaCount = value.toInt()
                LIMIT_FOLDER_TITLE -> config.limitFolderTitle = value.toBoolean()
                THUMBNAIL_SPACING -> config.thumbnailSpacing = value.toInt()
                FILE_ROUNDED_CORNERS -> config.fileRoundedCorners = value.toBoolean()
                SEARCH_ALL_FILES_BY_DEFAULT -> config.searchAllFilesByDefault = value.toBoolean()
                ALBUM_COVERS -> {
                    val existingCovers = config.parseAlbumCovers()
                    val existingCoverPaths = existingCovers.map { it.path }.toMutableList() as ArrayList<String>

                    val listType = object : TypeToken<List<AlbumCover>>() {}.type
                    val covers = Gson().fromJson<ArrayList<AlbumCover>>(value.toString(), listType) ?: ArrayList(1)
                    covers.filter { !existingCoverPaths.contains(it.path) && getDoesFilePathExist(it.tmb) }.forEach {
                        existingCovers.add(it)
                    }

                    config.albumCovers = Gson().toJson(existingCovers)
                }
            }
        }

        updateRecycleBinCleanup()
        toast(if (configValues.size > 0) org.fossify.commons.R.string.settings_imported_successfully else org.fossify.commons.R.string.no_entries_for_importing)
        runOnUiThread {
            sectionsAdapter.refreshCreatedSections()
        }
    }
}
