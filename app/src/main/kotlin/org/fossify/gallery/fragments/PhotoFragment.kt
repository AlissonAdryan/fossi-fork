package org.fossify.gallery.fragments

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.ImageDecoder as AndroidImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.core.view.updateLayoutParams
import androidx.exifinterface.media.ExifInterface
import androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180
import androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270
import androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90
import androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSPOSE
import androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSVERSE
import androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.alexvasilkov.gestures.GestureController
import com.alexvasilkov.gestures.GestureFrameLayout
import com.alexvasilkov.gestures.State
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.bitmap.Rotate
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.Target
import com.davemorrissey.labs.subscaleview.DecoderFactory
import com.davemorrissey.labs.subscaleview.ImageDecoder
import com.davemorrissey.labs.subscaleview.ImageRegionDecoder
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.github.penfeizhou.animation.apng.APNGDrawable
import com.github.penfeizhou.animation.avif.AVIFDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.fadeIn
import org.fossify.commons.extensions.fadeOut
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.getRealPathFromURI
import org.fossify.commons.extensions.isExternalStorageManager
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.commons.extensions.isVisible
import org.fossify.commons.extensions.isWebP
import org.fossify.commons.extensions.onGlobalLayout
import org.fossify.commons.extensions.portrait
import org.fossify.commons.extensions.realScreenSize
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.DEFAULT_ANIMATION_DURATION
import org.fossify.commons.helpers.isRPlus
import org.fossify.gallery.R
import org.fossify.gallery.activities.BaseViewerActivity
import org.fossify.gallery.activities.PhotoVideoActivity
import org.fossify.gallery.activities.ViewPagerActivity
import org.fossify.gallery.adapters.PortraitPhotosAdapter
import org.fossify.gallery.databinding.PagerPhotoGifBinding
import org.fossify.gallery.databinding.PagerPhotoItemBinding
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.getBottomActionsHeight
import org.fossify.gallery.extensions.sendFakeClick
import org.fossify.gallery.helpers.ColorModeHelper
import org.fossify.gallery.helpers.DeviceTierProfile
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.HIGH_TILE_DPI
import org.fossify.gallery.helpers.LOW_TILE_DPI
import org.fossify.gallery.helpers.LazyViewStub
import org.fossify.gallery.helpers.MAX_ZOOM_EQUALITY_TOLERANCE
import org.fossify.gallery.helpers.MEDIUM
import org.fossify.gallery.helpers.MyGlideImageDecoder
import org.fossify.gallery.helpers.NORMAL_TILE_DPI
import org.fossify.gallery.helpers.PicassoRegionDecoder
import org.fossify.gallery.helpers.SHOULD_INIT_FRAGMENT
import org.fossify.gallery.helpers.WEIRD_TILE_DPI
import org.fossify.gallery.models.Medium
import pl.droidsonroids.gif.InputSource
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

@Suppress("TooManyFunctions")
class PhotoFragment : ViewPagerFragment() {
    companion object {
        private const val DEFAULT_DOUBLE_TAP_ZOOM = 2f
        private const val ZOOMABLE_VIEW_LOAD_DELAY = 100L
        private const val SAME_ASPECT_RATIO_THRESHOLD = 0.01
        private const val GIF_RESET_DELAY_MS = 50L
        private const val STRIPE_SNAP_DELAY_MS = 100L
        private const val INSTANT_SWITCH_DIVISOR = 7
        private const val HIGH_DPI_THRESHOLD = 400
        private const val NORMAL_DPI_THRESHOLD = 300
        private const val MAX_SUBSAMPLING_SCALE = 10f
        private const val QUARTER_TURN_DEGREES = 90
        private const val HALF_TURN_DEGREES = 180
        private const val THREE_QUARTER_TURN_DEGREES = 270
        private const val FULL_TURN_DEGREES = 360
        private val WEIRD_DEVICES = arrayListOf("motorola xt1685", "google nexus 5x")
    }

    var mCurrentRotationDegrees = 0
    private var mIsFragmentVisible = false
    private var mIsFullscreen = false
    private var mWasInit = false
    private var mIsSubsamplingVisible = false
    private var mShouldResetImage = false
    private var mCurrentPortraitPhotoPath = ""
    private var mOriginalPath = ""
    private var mImageOrientation = -1
    private var mLoadZoomableViewHandler = Handler(Looper.getMainLooper())
    private var mScreenWidth = 0
    private var mScreenHeight = 0
    private var mCurrentGestureViewZoom = 1f
    private var mInitialZoom = 1f
    private var mHasInitialZoom = false
    private var mLastDetectedColorMode = ActivityInfo.COLOR_MODE_DEFAULT
    private var mAnimatedDrawable: AnimatedImageDrawable? = null
    private var mLegacyAnimatable: Animatable? = null
    private var mSwipeContainer: ViewGroup? = null

    private var mStoredShowExtendedDetails = false
    private var mStoredHideExtendedDetails = false
    private var mStoredAllowDeepZoomableImages = false
    private var mStoredShowHighestQuality = false
    private var mStoredExtendedDetails = 0

    private lateinit var mView: ViewGroup
    private lateinit var binding: PagerPhotoItemBinding
    private lateinit var mMedium: Medium

    // only a part of the photos needs these views, creating them for every page would be a waste
    private lateinit var mGif: LazyViewStub<GestureFrameLayout>
    private lateinit var mSubsampling: LazyViewStub<SubsamplingScaleImageView>
    private lateinit var mPortraitStripe: LazyViewStub<RecyclerView>

    @Suppress("DEPRECATION")
    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val arguments = requireArguments()
        binding = PagerPhotoItemBinding.inflate(inflater, container, false)
        mView = binding.root
        mGif = LazyViewStub(binding.gifViewStub, ::setupGifView)
        mSubsampling = LazyViewStub(binding.subsamplingViewStub, ::setupSubsamplingView)
        mPortraitStripe = LazyViewStub(binding.photoPortraitStripeStub)
        if (!arguments.getBoolean(SHOULD_INIT_FRAGMENT, true)) {
            return mView
        }

        mMedium = arguments.getSerializable(MEDIUM) as Medium
        mOriginalPath = mMedium.path
        mSwipeContainer = findSwipeContainer(container)

        setupViews(mSwipeContainer)
        checkScreenDimensions()
        storeStateVariables()

        mIsFullscreen = listener?.isFullScreen() == true
        if (mIsFullscreen) {
            binding.bottomActionsDummy.beGone()
        }
        updateInstantSwitchWidths()
        return mView
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (!::mMedium.isInitialized) {
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val resolvedOk = withContext(GalleryDispatchers.ioMediaStore) {
                resolveContentUriIfNeeded()
            }
            if (!isAdded || this@PhotoFragment.view == null) {
                return@launch
            }
            if (!resolvedOk) {
                activity?.toast(org.fossify.commons.R.string.unknown_error_occurred)
                return@launch
            }
            loadImage()
            initExtendedDetails()
            mWasInit = true
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupViews(swipeContainer: ViewGroup?) {
        val context = requireContext()
        val activity = requireActivity()
        binding.apply {
            gesturesView.setOnClickListener { photoClicked() }
            instantPrevItem.setOnClickListener { listener?.goToPrevItem() }
            instantNextItem.setOnClickListener { listener?.goToNextItem() }
            panoramaOutline.setOnClickListener { openPanorama() }

            instantPrevItem.parentView = swipeContainer
            instantNextItem.parentView = swipeContainer

            photoBrightnessController.initialize(activity, slideInfo, true, swipeContainer, singleTap = { x, y ->
                val zoomableView = mSubsampling.viewOrNull?.takeIf { it.isVisible() }
                (zoomableView ?: gesturesView).sendFakeClick(x, y)
            })

            setupGesturesViewStateListener()
            gesturesView.setOnTouchListener { _, event ->
                val allowDownGesture = context.config.allowDownGesture
                if (allowDownGesture && abs(mCurrentGestureViewZoom - mInitialZoom) < MAX_ZOOM_EQUALITY_TOLERANCE) {
                    handleEvent(event)
                }
                false
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.photoHolder) { _, insets ->
            val system = insets.getInsetsIgnoringVisibility(Type.systemBars())
            binding.bottomActionsDummy.updateLayoutParams<ViewGroup.LayoutParams> {
                height = resources.getBottomActionsHeight() + system.bottom
            }
            insets
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGifView(frame: GestureFrameLayout) {
        PagerPhotoGifBinding.bind(frame).gifView.apply {
            setOnClickListener { photoClicked() }
            setOnTouchListener { _, event ->
                if (context.config.allowDownGesture && frame.controller.state.zoom == 1f) handleEvent(event)
                false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSubsamplingView(subsamplingView: SubsamplingScaleImageView) {
        subsamplingView.setOnClickListener { photoClicked() }
        subsamplingView.setOnTouchListener { view, event ->
            if (subsamplingView.isZoomedOut() && view.context.config.allowDownGesture) handleEvent(event)
            false
        }
    }

    private fun resolveContentUriIfNeeded(): Boolean {
        val ctx = context?.applicationContext ?: return false
        if (!mMedium.path.startsWith("content://") || mMedium.path.startsWith("content://mms/")) {
            return true
        }
        val uri = Uri.parse(mOriginalPath)
        mMedium.path = ctx.getRealPathFromURI(uri) ?: mMedium.path
        if (isRPlus() && !isExternalStorageManager() && mMedium.path.startsWith("/storage/") && mMedium.isHidden()) {
            mMedium.path = mOriginalPath
        }
        if (mMedium.path.isNotEmpty()) {
            return true
        }
        return copyContentUriToCache(ctx, uri)
    }

    private fun copyContentUriToCache(ctx: Context, uri: Uri): Boolean {
        return try {
            val cacheDir = ctx.externalCacheDir ?: ctx.cacheDir
            val name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "temp_${System.currentTimeMillis()}"
            val target = File(cacheDir, name)
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            } ?: return false
            mMedium.path = target.absolutePath
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun onPause() {
        super.onPause()
        mIsFragmentVisible = false
        stopAnimations()
        hideZoomableView()
        mLoadZoomableViewHandler.removeCallbacksAndMessages(null)
        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ColorModeHelper.resetColorMode(activity)
        storeStateVariables()
    }

    override fun onResume() {
        super.onResume()
        mIsFragmentVisible = true
        if (!::mMedium.isInitialized) {
            return
        }
        val config = requireContext().config
        if (mWasInit) {
            handleResumeReload(config)
        }

        startAnimationsIfVisible()
        binding.apply {
            photoBrightnessController.beVisibleIf(config.allowPhotoGestures)
            instantPrevItem.beVisibleIf(config.allowInstantChange)
            instantNextItem.beVisibleIf(config.allowInstantChange)
        }
        if (config.keepScreenOn) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        restoreColorMode()
        storeStateVariables()
    }

    private fun handleResumeReload(config: org.fossify.gallery.helpers.Config) {
        if (config.showExtendedDetails != mStoredShowExtendedDetails || config.extendedDetails != mStoredExtendedDetails) {
            initExtendedDetails()
        }
        val settingsChanged = config.allowZoomingImages != mStoredAllowDeepZoomableImages ||
            config.showHighestQuality != mStoredShowHighestQuality
        if (settingsChanged) {
            mIsSubsamplingVisible = false
            mSubsampling.viewOrNull?.beGone()
            loadImage()
        } else {
            restoreVisibleContentOnResume()
        }
        mShouldResetImage = false
    }

    private fun hasAnimatedDrawable(): Boolean = mAnimatedDrawable != null || mLegacyAnimatable != null

    @Suppress("CyclomaticComplexMethod")
    private fun restoreVisibleContentOnResume() {
        val isAnimatedType = mMedium.isGIF() || mMedium.isApng() || mMedium.isAvif()
        val isAnimated = isAnimatedType || hasAnimatedDrawable()
        val needsGifReload = mMedium.isGIF() && mAnimatedDrawable == null && mGif.viewOrNull?.isVisible() == true
        val needsBitmapReload = binding.gesturesView.drawable == null && !mIsSubsamplingVisible && !isAnimated
        when {
            needsGifReload -> loadGif()
            needsBitmapReload -> loadBitmap()
            mIsSubsamplingVisible && mShouldResetImage -> {
                mSubsampling.view.apply { onGlobalLayout { resetView() } }
            }
            !isAnimated && !mIsSubsamplingVisible -> scheduleZoomableView()
        }
    }

    override fun onDestroyView() {
        stopAnimations()
        mAnimatedDrawable = null
        mLegacyAnimatable = null
        mLoadZoomableViewHandler.removeCallbacksAndMessages(null)
        if (::binding.isInitialized && activity?.isDestroyed == false) {
            mSubsampling.viewOrNull?.recycle()
            try {
                context?.let { Glide.with(it).clear(binding.gesturesView) }
            } catch (_: Exception) {
            }
        }
        super.onDestroyView()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!mWasInit) {
            return
        }
        if (mMedium.isGIF()) {
            mView.onGlobalLayout {
                if (activity != null) {
                    measureScreen()
                    mLoadZoomableViewHandler.postDelayed({
                        if (isAdded && view != null) {
                            mGif.viewOrNull?.controller?.resetState()
                            loadGif()
                        }
                    }, GIF_RESET_DELAY_MS)
                }
            }
        } else {
            hideZoomableView()
            loadImage()
        }
        measureScreen()
        initExtendedDetails()
        updateInstantSwitchWidths()
        mShouldResetImage = true
    }

    private fun storeStateVariables() {
        requireContext().config.apply {
            mStoredShowExtendedDetails = showExtendedDetails
            mStoredHideExtendedDetails = hideExtendedDetails
            mStoredAllowDeepZoomableImages = allowZoomingImages
            mStoredShowHighestQuality = showHighestQuality
            mStoredExtendedDetails = extendedDetails
        }
    }

    private fun checkScreenDimensions() {
        if (mScreenWidth == 0 || mScreenHeight == 0) {
            measureScreen()
        }
    }

    @Suppress("DEPRECATION")
    private fun measureScreen() {
        val metrics = DisplayMetrics()
        activity?.windowManager?.defaultDisplay?.getRealMetrics(metrics)
        mScreenWidth = metrics.widthPixels
        mScreenHeight = metrics.heightPixels
    }

    private fun degreesForRotation(orientation: Int) = when (orientation) {
        ORIENTATION_ROTATE_270, ORIENTATION_TRANSPOSE -> THREE_QUARTER_TURN_DEGREES
        ORIENTATION_ROTATE_180 -> HALF_TURN_DEGREES
        ORIENTATION_ROTATE_90, ORIENTATION_TRANSVERSE -> QUARTER_TURN_DEGREES
        else -> 0
    }

    private fun loadImage() {
        mHasInitialZoom = false
        checkScreenDimensions()
        viewLifecycleOwner.lifecycleScope.launch {
            if (mMedium.isPortrait()) {
                loadPortraitStripeAsync()
                if (!isAdded || view == null) {
                    return@launch
                }
            }
            mImageOrientation = withContext(GalleryDispatchers.ioMediaStore) {
                getImageOrientation()
            }
            if (!isAdded || view == null) {
                return@launch
            }
            when {
                mMedium.isGIF() -> loadGif()
                mMedium.isSVG() -> loadSVG()
                mMedium.isApng() -> loadAPNG()
                mMedium.isAvif() -> loadAVIF()
                else -> loadBitmap()
            }
        }
    }

    private fun loadGif() {
        val pathToLoad = getPathToLoad(mMedium)
        decodeWithImageDecoderAsync(
            path = pathToLoad,
            addZoomableView = false,
            onFailure = { loadGifLegacy(pathToLoad) }
        )
    }

    private fun loadGifLegacy(pathToLoad: String) {
        val appContext = context?.applicationContext ?: return
        binding.gesturesView.beGone()
        val gifFrame = mGif.view
        gifFrame.beVisible()
        val gifView = PagerPhotoGifBinding.bind(gifFrame).gifView
        viewLifecycleOwner.lifecycleScope.launch(GalleryDispatchers.ioMediaStore) {
            try {
                val source = if (pathToLoad.startsWith("content://") || pathToLoad.startsWith("file://")) {
                    InputSource.UriSource(appContext.contentResolver, Uri.parse(pathToLoad))
                } else {
                    InputSource.FileSource(pathToLoad)
                }
                gifView.setInputSource(source)
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    if (isAdded && view != null) {
                        loadWithGlide(pathToLoad, addZoomableView = false)
                    }
                }
            }
        }
    }

    private fun loadSVG() {
        val ctx = context ?: return
        val options = RequestOptions().diskCacheStrategy(DiskCacheStrategy.NONE)
        Glide.with(ctx)
            .asBitmap()
            .load(mMedium.path)
            .apply(options)
            .into(binding.gesturesView)
    }

    private fun loadAPNG() {
        val path = mMedium.path
        viewLifecycleOwner.lifecycleScope.launch {
            val drawable = withContext(GalleryDispatchers.ioMediaStore) {
                try {
                    APNGDrawable.fromFile(path)
                } catch (_: Throwable) {
                    null
                }
            }
            if (!isAdded || view == null) {
                return@launch
            }
            if (drawable == null) {
                loadWithGlide(path, addZoomableView = false)
            } else {
                bindLegacyAnimatedDrawable(drawable)
            }
        }
    }

    private fun loadAVIF() {
        val path = mMedium.path
        viewLifecycleOwner.lifecycleScope.launch {
            val drawable = withContext(GalleryDispatchers.ioMediaStore) {
                try {
                    AVIFDrawable.fromFile(path)?.takeIf { it.intrinsicWidth > 0 && it.intrinsicHeight > 0 }
                } catch (_: Throwable) {
                    null
                }
            }
            if (!isAdded || view == null) {
                return@launch
            }
            if (drawable == null) {
                loadWithGlide(path, addZoomableView = false)
            } else {
                bindLegacyAnimatedDrawable(drawable)
            }
        }
    }

    private fun bindLegacyAnimatedDrawable(drawable: Drawable) {
        stopAnimations()
        mGif.viewOrNull?.beGone()
        binding.gesturesView.rotation = 0f
        binding.gesturesView.beVisible()
        binding.gesturesView.setImageDrawable(drawable)
        val animatable = drawable as? Animatable
        mLegacyAnimatable = animatable
        if (mIsFragmentVisible) {
            animatable?.start()
        } else {
            animatable?.stop()
        }
    }

    private fun loadBitmap(addZoomableView: Boolean = true) {
        mHasInitialZoom = false
        if (context == null) {
            return
        }
        val path = getFilePathToShow()
        if (path.isWebP() && mCurrentRotationDegrees == 0) {
            decodeWithImageDecoderAsync(
                path = path,
                addZoomableView = addZoomableView,
                onFailure = { loadWithGlide(path, addZoomableView) }
            )
        } else {
            loadWithGlide(path, addZoomableView)
        }
    }

    private fun loadWithGlide(path: String, addZoomableView: Boolean) {
        val ctx = context ?: return
        val priority = if (mIsFragmentVisible) Priority.IMMEDIATE else Priority.NORMAL
        val options = RequestOptions()
            .signature(mMedium.getKey())
            .format(DecodeFormat.PREFER_ARGB_8888)
            .priority(priority)
            .diskCacheStrategy(DiskCacheStrategy.NONE)
            .fitCenter()
            .run { if (mCurrentRotationDegrees != 0) transform(Rotate(mCurrentRotationDegrees)) else this }

        mGif.viewOrNull?.beGone()
        binding.gesturesView.rotation = 0f
        binding.gesturesView.beVisible()
        Glide.with(ctx)
            .load(path)
            .apply(options)
            .listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable>,
                    isFirstResource: Boolean
                ): Boolean {
                    resetColorModeIfVisible()
                    if (isAdded && activity?.isDestroyed == false && activity?.isFinishing == false) {
                        decodeWithImageDecoderAsync(path, addZoomableView, onFailure = { showLoadErrorOrFallback() })
                    }
                    return false
                }

                override fun onResourceReady(
                    resource: Drawable,
                    model: Any,
                    target: Target<Drawable>,
                    dataSource: DataSource,
                    isFirstResource: Boolean
                ): Boolean {
                    applyProperColorMode(resource)
                    val allowZoomingImages = context?.config?.allowZoomingImages ?: true
                    binding.gesturesView.controller.settings.isZoomEnabled =
                        mMedium.isRaw() || mCurrentRotationDegrees != 0 || !allowZoomingImages
                    if (mIsFragmentVisible && addZoomableView) {
                        scheduleZoomableView()
                    }
                    return false
                }
            }).into(binding.gesturesView)
    }

    private fun decodeWithImageDecoderAsync(
        path: String,
        addZoomableView: Boolean,
        onFailure: () -> Unit
    ) {
        val appContext = context?.applicationContext ?: return
        val maxSide = DeviceTierProfile.maxTileSizePx
        val targetWidth = mScreenWidth.coerceIn(1, maxSide)
        val targetHeight = mScreenHeight.coerceIn(1, maxSide)
        val rotationDegrees = mCurrentRotationDegrees

        viewLifecycleOwner.lifecycleScope.launch {
            val decoded = withContext(GalleryDispatchers.ioMediaStore) {
                decodeDrawableSafe(appContext, path, targetWidth, targetHeight)
            }
            if (!isAdded || view == null) {
                return@launch
            }
            if (decoded != null) {
                applyImageDecoderDrawable(decoded, rotationDegrees, addZoomableView)
            } else {
                onFailure()
            }
        }
    }

    private fun decodeDrawableSafe(
        appContext: Context,
        path: String,
        targetWidth: Int,
        targetHeight: Int
    ): Drawable? {
        return try {
            val source = if (path.startsWith("content://")) {
                AndroidImageDecoder.createSource(appContext.contentResolver, Uri.parse(path))
            } else {
                AndroidImageDecoder.createSource(File(path))
            }
            AndroidImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val scale = minOf(targetWidth.toFloat() / srcW, targetHeight.toFloat() / srcH, 1f)
                decoder.setTargetSize(
                    (srcW * scale).toInt().coerceAtLeast(1),
                    (srcH * scale).toInt().coerceAtLeast(1)
                )
                decoder.allocator = AndroidImageDecoder.ALLOCATOR_DEFAULT
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyImageDecoderDrawable(
        decoded: Drawable,
        rotationDegrees: Int,
        addZoomableView: Boolean
    ) {
        stopAnimations()
        mGif.viewOrNull?.beGone()
        binding.gesturesView.beVisible()
        binding.gesturesView.setImageDrawable(decoded)
        binding.gesturesView.rotation = rotationDegrees.toFloat()

        if (decoded is AnimatedImageDrawable) {
            decoded.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            mAnimatedDrawable = decoded
            binding.gesturesView.controller.settings.isZoomEnabled = true
            if (mIsFragmentVisible) {
                decoded.start()
            } else {
                decoded.stop()
            }
            return
        }

        applyProperColorMode(decoded)
        val allowZoomingImages = context?.config?.allowZoomingImages ?: true
        binding.gesturesView.controller.settings.isZoomEnabled =
            mMedium.isRaw() || mCurrentRotationDegrees != 0 || !allowZoomingImages
        if (mIsFragmentVisible && addZoomableView) {
            scheduleZoomableView()
        }
    }

    private fun showLoadErrorOrFallback() {
        resetColorModeIfVisible()
        if (mMedium.path != mOriginalPath) {
            mMedium.path = mOriginalPath
            loadImage()
        } else {
            val ctx = context ?: return
            binding.errorMessageHolder.errorMessage.apply {
                setTextColor(if (ctx.config.blackBackground) Color.WHITE else ctx.getProperTextColor())
                fadeIn()
            }
        }
    }

    private fun stopAnimations() {
        mAnimatedDrawable?.stop()
        mLegacyAnimatable?.stop()
    }

    private fun startAnimationsIfVisible() {
        if (mIsFragmentVisible) {
            mAnimatedDrawable?.start()
            mLegacyAnimatable?.start()
        }
    }

    private fun setupGesturesViewStateListener() {
        binding.gesturesView.controller.addOnStateChangeListener(object : GestureController.OnStateChangeListener {
            override fun onStateChanged(state: State) {
                val settings = binding.gesturesView.controller.settings
                if (settings.hasImageSize() && settings.hasViewportSize() && !mHasInitialZoom) {
                    val zoomByWidth = settings.viewportWidth.toFloat() / settings.imageWidth
                    val zoomByHeight = settings.viewportHeight.toFloat() / settings.imageHeight
                    val fitZoom = maxOf(zoomByWidth, zoomByHeight)
                    mInitialZoom = state.zoom
                    val target = if (abs(fitZoom - mInitialZoom) < MAX_ZOOM_EQUALITY_TOLERANCE) {
                        mInitialZoom * DEFAULT_DOUBLE_TAP_ZOOM
                    } else {
                        fitZoom
                    }
                    settings.doubleTapZoom = target.coerceAtMost(settings.maxZoom)
                    mHasInitialZoom = true
                }
                mCurrentGestureViewZoom = state.zoom
            }
        })
    }

    private suspend fun loadPortraitStripeAsync() {
        val ctx = context ?: return
        val parentPath = mMedium.parentPath
        val screenWidth = ctx.realScreenSize.x
        val itemWidth = resources.getDimension(R.dimen.portrait_photos_stripe_height).toInt() +
            resources.getDimension(org.fossify.commons.R.dimen.one_dp).toInt()
        val sideWidth = screenWidth / 2 - itemWidth / 2
        val fakeItemsCnt = ceil(sideWidth / itemWidth.toDouble()).toInt()

        val result = withContext(GalleryDispatchers.ioMediaStore) {
            val files = File(parentPath).listFiles()?.toList().orEmpty()
            if (files.isEmpty()) {
                null
            } else {
                val paths = fillPhotoPaths(files, fakeItemsCnt)
                paths to getCoverImageIndex(paths)
            }
        }
        if (!isAdded || view == null || result == null) {
            return
        }
        bindPortraitStripe(result.first, result.second, screenWidth, itemWidth, fakeItemsCnt)
    }

    private fun bindPortraitStripe(
        paths: ArrayList<String>,
        coverIndex: Int,
        screenWidth: Int,
        itemWidth: Int,
        fakeItemsCnt: Int
    ) {
        var curWidth = itemWidth
        while (curWidth < screenWidth) {
            curWidth += itemWidth
        }
        val sideElementWidth = curWidth - screenWidth
        val stripe = mPortraitStripe.view
        val adapter = PortraitPhotosAdapter(requireContext(), paths, sideElementWidth) { position, x ->
            if (!mIsFullscreen) {
                stripe.smoothScrollBy((x + itemWidth / 2) - screenWidth / 2, 0)
                if (paths[position] != mCurrentPortraitPhotoPath) {
                    mCurrentPortraitPhotoPath = paths[position]
                    hideZoomableView()
                    loadBitmap()
                }
            }
        }
        stripe.adapter = adapter
        if (coverIndex != -1) {
            mCurrentPortraitPhotoPath = paths[coverIndex]
            setupStripeUpListener(stripe, adapter, screenWidth, itemWidth)
            stripe.onGlobalLayout {
                stripe.scrollBy((coverIndex - fakeItemsCnt) * itemWidth, 0)
                adapter.setCurrentPhoto(coverIndex)
                stripe.beVisible()
                if (mIsFullscreen) {
                    stripe.alpha = 0f
                }
            }
        }
    }

    private fun fillPhotoPaths(files: List<File>, fakeItemsCnt: Int): ArrayList<String> {
        val paths = ArrayList<String>(files.size + fakeItemsCnt * 2)
        repeat(fakeItemsCnt) { paths.add("") }
        files.forEach { paths.add(it.absolutePath) }
        repeat(fakeItemsCnt) { paths.add("") }
        return paths
    }

    private fun getCoverImageIndex(paths: ArrayList<String>): Int {
        var coverIndex = -1
        paths.forEachIndexed { index, path ->
            if (path.contains("cover", true)) {
                coverIndex = index
            }
        }
        if (coverIndex == -1) {
            paths.forEachIndexed { index, path ->
                if (path.isNotEmpty()) {
                    coverIndex = index
                }
            }
        }
        return coverIndex
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupStripeUpListener(
        stripe: RecyclerView,
        adapter: PortraitPhotosAdapter,
        screenWidth: Int,
        itemWidth: Int
    ) {
        stripe.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                var closestIndex = -1
                var closestDistance = Int.MAX_VALUE
                val center = screenWidth / 2
                for ((key, value) in adapter.views) {
                    val distance = abs(value.x.toInt() + itemWidth / 2 - center)
                    if (distance < closestDistance) {
                        closestDistance = distance
                        closestIndex = key
                    }
                }
                mLoadZoomableViewHandler.postDelayed({
                    if (isAdded && view != null) {
                        adapter.performClickOn(closestIndex)
                    }
                }, STRIPE_SNAP_DELAY_MS)
            }
            false
        }
    }

    private fun getFilePathToShow() = if (mMedium.isPortrait()) {
        mCurrentPortraitPhotoPath.ifEmpty { getPathToLoad(mMedium) }
    } else {
        getPathToLoad(mMedium)
    }

    private fun openPanorama() {
        TODO("Panorama is not yet implemented.")
    }

    private fun scheduleZoomableView() {
        mLoadZoomableViewHandler.removeCallbacksAndMessages(null)
        mLoadZoomableViewHandler.postDelayed({
            val allowZoom = context?.config?.allowZoomingImages == true
            val isZoomableType = mMedium.isImage() || mMedium.isPortrait()
            val canAdd = mIsFragmentVisible && !mIsSubsamplingVisible && !hasAnimatedDrawable()
            if (canAdd && allowZoom && isZoomableType) {
                addZoomableView()
            }
        }, ZOOMABLE_VIEW_LOAD_DELAY)
    }

    private fun addZoomableView() {
        val ctx = context ?: return
        val rotation = degreesForRotation(mImageOrientation)
        mIsSubsamplingVisible = true
        val config = ctx.config
        val showHighestQuality = config.showHighestQuality
        val minTileDpi = if (showHighestQuality) -1 else getMinTileDpi()
        val newOrientation = normalizeOrientation(rotation + mCurrentRotationDegrees)

        mSubsampling.view.apply {
            setMaxTileSize(DeviceTierProfile.maxTileSizePx)
            setMinimumTileDpi(minTileDpi)
            background = ColorDrawable(Color.TRANSPARENT)
            bitmapDecoderFactory = object : DecoderFactory<ImageDecoder> {
                override fun make() = MyGlideImageDecoder(rotation, mMedium.getKey())
            }
            regionDecoderFactory = object : DecoderFactory<ImageRegionDecoder> {
                override fun make() = PicassoRegionDecoder(showHighestQuality, mScreenWidth, mScreenHeight, minTileDpi)
            }
            maxScale = MAX_SUBSAMPLING_SCALE
            beVisible()
            rotationEnabled = config.allowRotatingWithGestures
            isOneToOneZoomEnabled = config.allowOneToOneZoom
            orientation = newOrientation
            setImage(getFilePathToShow())
            onImageEventListener = buildSubsamplingListener(rotation, config.blackBackground)
        }
    }

    private fun buildSubsamplingListener(rotation: Int, blackBackground: Boolean) =
        object : SubsamplingScaleImageView.OnImageEventListener {
            override fun onReady() {
                val ctx = context ?: return
                mSubsampling.view.apply {
                    background = ColorDrawable(
                        if (blackBackground) Color.BLACK else ctx.getProperBackgroundColor()
                    )
                    val rotated = mImageOrientation == ORIENTATION_ROTATE_90 ||
                        mImageOrientation == ORIENTATION_ROTATE_270
                    val useWidth = if (rotated) sHeight else sWidth
                    val useHeight = if (rotated) sWidth else sHeight
                    doubleTapZoomScale = getDoubleTapZoomScale(useWidth, useHeight)
                }
                clearGesturesPreview()
            }

            override fun onImageLoadError(e: Exception) {
                binding.gesturesView.controller.settings.isZoomEnabled = true
                mSubsampling.view.background = ColorDrawable(Color.TRANSPARENT)
                mIsSubsamplingVisible = false
                mSubsampling.view.beGone()
            }

            override fun onImageRotation(degrees: Int) {
                val fullRotation = normalizeOrientation(rotation + degrees)
                val isQuarterTurn = fullRotation == QUARTER_TURN_DEGREES || fullRotation == THREE_QUARTER_TURN_DEGREES
                val subsamplingView = mSubsampling.view
                val useWidth = if (isQuarterTurn) subsamplingView.sHeight else subsamplingView.sWidth
                val useHeight = if (isQuarterTurn) subsamplingView.sWidth else subsamplingView.sHeight
                subsamplingView.doubleTapZoomScale = getDoubleTapZoomScale(useWidth, useHeight)
                mCurrentRotationDegrees = (mCurrentRotationDegrees + degrees) % FULL_TURN_DEGREES
                loadBitmap(false)
                (activity as? ViewPagerActivity)?.refreshMenuItems()
                (activity as? PhotoVideoActivity)?.refreshMenuItems()
            }

            override fun onUpEvent() {
                mShouldResetImage = false
            }
        }

    private fun clearGesturesPreview() {
        val ctx = context
        if (ctx != null && activity?.isDestroyed == false) {
            Glide.with(ctx).clear(binding.gesturesView)
        }
        binding.gesturesView.setImageDrawable(null)
    }

    private fun normalizeOrientation(raw: Int): Int {
        val mod = raw % FULL_TURN_DEGREES
        return if (mod < 0) mod + FULL_TURN_DEGREES else mod
    }

    private fun getMinTileDpi(): Int {
        val metrics = resources.displayMetrics
        val averageDpi = (metrics.xdpi + metrics.ydpi) / 2
        val device = "${Build.BRAND} ${Build.MODEL}".lowercase(Locale.getDefault())
        return when {
            WEIRD_DEVICES.contains(device) -> WEIRD_TILE_DPI
            averageDpi > HIGH_DPI_THRESHOLD -> HIGH_TILE_DPI
            averageDpi > NORMAL_DPI_THRESHOLD -> NORMAL_TILE_DPI
            else -> LOW_TILE_DPI
        }
    }

    private fun getImageOrientation(): Int {
        val appContext = context?.applicationContext ?: return -1
        val path = getFilePathToShow()
        if (path.isEmpty()) {
            return -1
        }
        return try {
            val isContent = path.startsWith("content:/")
            val isOtg = appContext.isPathOnOTG(path)
            if (isContent || isOtg) {
                readOrientationFromStream(appContext, path, isContent)
            } else {
                ExifInterface(path).getAttributeInt(TAG_ORIENTATION, -1)
            }
        } catch (_: Throwable) {
            try {
                readOrientationFromStream(appContext, path, path.startsWith("content:/"))
            } catch (_: Throwable) {
                -1
            }
        }
    }

    private fun readOrientationFromStream(appContext: Context, path: String, isContent: Boolean): Int {
        val uri = if (isContent) Uri.parse(path) else Uri.fromFile(File(path))
        return appContext.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(TAG_ORIENTATION, -1)
        } ?: -1
    }

    private fun getDoubleTapZoomScale(width: Int, height: Int): Float {
        val ctx = context ?: return DEFAULT_DOUBLE_TAP_ZOOM
        val hasImageSize = width > 0 && height > 0
        val hasScreenSize = mScreenWidth > 0 && mScreenHeight > 0
        if (!hasImageSize || !hasScreenSize) {
            return DEFAULT_DOUBLE_TAP_ZOOM
        }
        val bitmapAspectRatio = height / width.toFloat()
        val screenAspectRatio = mScreenHeight / mScreenWidth.toFloat()
        if (abs(bitmapAspectRatio - screenAspectRatio) < SAME_ASPECT_RATIO_THRESHOLD) {
            return DEFAULT_DOUBLE_TAP_ZOOM
        }
        val fitByHeight = if (ctx.portrait) {
            bitmapAspectRatio <= screenAspectRatio
        } else {
            bitmapAspectRatio < screenAspectRatio
        }
        return if (fitByHeight) mScreenHeight / height.toFloat() else mScreenWidth / width.toFloat()
    }

    fun rotateImageViewBy(degrees: Int) {
        if (mIsSubsamplingVisible) {
            mSubsampling.view.rotateBy(degrees)
        } else {
            mCurrentRotationDegrees = (mCurrentRotationDegrees + degrees) % FULL_TURN_DEGREES
            mLoadZoomableViewHandler.removeCallbacksAndMessages(null)
            mIsSubsamplingVisible = false
            loadBitmap()
        }
    }

    private fun initExtendedDetails() {
        val ctx = context ?: return
        if (!ctx.config.showExtendedDetails) {
            binding.photoDetails.beGone()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val details = withContext(GalleryDispatchers.ioMediaStore) {
                getMediumExtendedDetails(mMedium)
            }
            if (!isAdded || view == null) {
                return@launch
            }
            binding.photoDetails.apply {
                text = details
                beVisibleIf(text.isNotEmpty())
                val hideExtendedDetails = context?.config?.hideExtendedDetails == true
                alpha = if (!hideExtendedDetails || !mIsFullscreen) 1f else 0f
                (activity as? BaseViewerActivity)?.applyProperHorizontalInsets(this)
            }
        }
    }

    private fun hideZoomableView() {
        if (context?.config?.allowZoomingImages == true || mIsSubsamplingVisible) {
            mIsSubsamplingVisible = false
            mSubsampling.viewOrNull?.apply {
                recycle()
                beGone()
            }
            mLoadZoomableViewHandler.removeCallbacksAndMessages(null)
        }
    }

    private fun photoClicked() {
        listener?.fragmentClicked()
    }

    private fun updateInstantSwitchWidths() {
        binding.instantPrevItem.layoutParams.width = mScreenWidth / INSTANT_SWITCH_DIVISOR
        binding.instantNextItem.layoutParams.width = mScreenWidth / INSTANT_SWITCH_DIVISOR
    }

    override fun fullscreenToggled(isFullscreen: Boolean) {
        mIsFullscreen = isFullscreen
        binding.apply {
            val shouldToggleDetails = mStoredShowExtendedDetails &&
                mStoredHideExtendedDetails &&
                photoDetails.isVisible()
            if (shouldToggleDetails && context != null) {
                photoDetails.animate().alpha(if (isFullscreen) 0f else 1f).start()
            }
            if (isFullscreen) {
                bottomActionsDummy.fadeOut(DEFAULT_ANIMATION_DURATION)
            } else {
                bottomActionsDummy.beVisible()
            }
            if (mWasInit && mMedium.isPortrait()) {
                mPortraitStripe.viewOrNull?.animate()?.alpha(if (isFullscreen) 0f else 1f)?.start()
            }
        }
    }

    private fun applyProperColorMode(resource: Drawable?) {
        if (mIsFragmentVisible && activity != null) {
            mLastDetectedColorMode = ColorModeHelper.setColorModeForDrawable(
                activity = requireActivity(),
                drawable = resource,
                ultraHdr = context?.config?.ultraHdrRendering ?: true
            )
        }
    }

    private fun resetColorModeIfVisible() {
        mLastDetectedColorMode = ActivityInfo.COLOR_MODE_DEFAULT
        if (mIsFragmentVisible) {
            ColorModeHelper.resetColorMode(activity)
        }
    }

    private fun restoreColorMode() {
        val act = activity ?: return
        if (mIsFragmentVisible) {
            ColorModeHelper.setColorMode(act, mLastDetectedColorMode)
        }
    }
}
