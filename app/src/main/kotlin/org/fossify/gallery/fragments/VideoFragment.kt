@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.fossify.gallery.fragments

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.alexvasilkov.gestures.GestureController
import com.alexvasilkov.gestures.State
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beGoneIf
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.fadeIn
import org.fossify.commons.extensions.fadeOut
import org.fossify.commons.extensions.getDuration
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.isGone
import org.fossify.commons.extensions.isVisible
import org.fossify.commons.extensions.onGlobalLayout
import org.fossify.commons.extensions.setDrawablesRelativeWithIntrinsicBounds
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.helpers.DEFAULT_ANIMATION_DURATION
import org.fossify.gallery.R
import org.fossify.gallery.activities.BaseViewerActivity
import org.fossify.gallery.databinding.PagerVideoItemBinding
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.getActionBarHeight
import org.fossify.gallery.extensions.getBottomActionsHeight
import org.fossify.gallery.extensions.getFormattedDuration
import org.fossify.gallery.extensions.getFriendlyMessage
import org.fossify.gallery.extensions.launchGesturePlayer
import org.fossify.gallery.helpers.Config
import org.fossify.gallery.helpers.FAST_FORWARD_VIDEO_MS
import org.fossify.gallery.helpers.GalleryDispatchers
import org.fossify.gallery.helpers.MEDIUM
import org.fossify.gallery.helpers.SHOULD_INIT_FRAGMENT
import org.fossify.gallery.helpers.SharedExoPlayerHolder
import org.fossify.gallery.helpers.VideoSeekThrottler
import org.fossify.gallery.interfaces.PlaybackSpeedListener
import org.fossify.gallery.models.Medium
import org.fossify.gallery.views.MediaSideScroll
import java.io.File
import java.text.DecimalFormat
import kotlin.math.abs

@Suppress("TooManyFunctions", "LargeClass")
class VideoFragment : ViewPagerFragment(), SeekBar.OnSeekBarChangeListener, PlaybackSpeedListener {
    companion object {
        private const val PROGRESS = "progress"
        private const val UPDATE_INTERVAL_MS = 250L
        private const val TOUCH_HOLD_DURATION_MS = 500L
        private const val TOUCH_HOLD_SPEED_MULTIPLIER = 2.0f
        private const val TOUCH_SLOP_DIVIDER = 3
        private const val MS_PER_SECOND = 1000L
        private const val INSTANT_SWITCH_DIVISOR = 7
    }

    private var mIsFullscreen = false
    private var mWasFragmentInit = false
    private var mIsPanorama = false
    private var mIsFragmentVisible = false
    private var mIsDragged = false
    private var mWasVideoStarted = false
    private var mWasPlayerInited = false
    private var mWasLastPositionRestored = false
    private var mPlayOnPrepared = false
    private var mIsPlayerPrepared = false
    private var mCurrTime = 0L
    private var mDuration = 0L
    private var mPositionWhenInit = 0L
    private var mPositionAtPause = 0L
    private var mWasPlayingBeforePause = false
    var mIsPlaying = false

    private var mExoPlayer: ExoPlayer? = null
    private var mVideoSize = Point(1, 1)
    private val mTimerHandler = Handler(Looper.getMainLooper())
    private val mSeekThrottler = VideoSeekThrottler()
    private var mDelayedSeekRunnable: Runnable? = null

    private var mStoredShowExtendedDetails = false
    private var mStoredHideExtendedDetails = false
    private var mStoredBottomActions = true
    private var mStoredExtendedDetails = 0
    private var mStoredRememberLastVideoPosition = false
    private var mOriginalPlaybackSpeed = 1f
    private var mIsLongPressActive = false
    private var mHasAudio = true

    private val mProgressUpdateRunnable = object : Runnable {
        override fun run() {
            val player = mExoPlayer ?: return
            if (!mIsPlaying || mIsDragged) {
                return
            }
            mCurrTime = player.currentPosition
            mSeekBar.progress = mCurrTime.toInt()
            mCurrTimeView.text = mCurrTime.getFormattedDuration()
            mTimerHandler.postDelayed(this, UPDATE_INTERVAL_MS)
        }
    }

    private val mTouchHoldRunnable = Runnable {
        mView.parent?.requestDisallowInterceptTouchEvent(true)
        mIsLongPressActive = true
        mOriginalPlaybackSpeed = mExoPlayer?.playbackParameters?.speed ?: mConfig.playbackSpeed
        mView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        updatePlaybackSpeed(TOUCH_HOLD_SPEED_MULTIPLIER)
        mPlaybackSpeedPill.fadeIn()
    }

    private lateinit var mTimeHolder: View
    private lateinit var mBrightnessSideScroll: MediaSideScroll
    private lateinit var mVolumeSideScroll: MediaSideScroll
    private lateinit var binding: PagerVideoItemBinding
    private lateinit var mView: View
    private lateinit var mMedium: Medium
    private lateinit var mConfig: Config
    private lateinit var mCurrTimeView: TextView
    private lateinit var mPlayPauseButton: ImageView
    private lateinit var mSeekBar: SeekBar
    private lateinit var mPlaybackSpeedPill: TextView
    private var mTouchSlop = 0
    private var mInitialX = 0f
    private var mInitialY = 0f

    @Suppress("DEPRECATION")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val activity = requireActivity()
        val arguments = requireArguments()

        mMedium = arguments.getSerializable(MEDIUM) as Medium
        mConfig = context.config
        mDuration = mMedium.videoDuration.coerceAtLeast(0) * MS_PER_SECOND
        mTouchSlop = ViewConfiguration.get(context).scaledTouchSlop / TOUCH_SLOP_DIVIDER

        binding = PagerVideoItemBinding.inflate(inflater, container, false)
        mView = binding.root
        setupControlRefs(activity)
        if (!arguments.getBoolean(SHOULD_INIT_FRAGMENT, true)) {
            return mView
        }

        storeStateVariables()
        Glide.with(context).load(mMedium.path).into(binding.videoPreview)
        mIsFullscreen = listener?.isFullScreen() == true
        initTimeHolder()

        if (savedInstanceState != null) {
            mCurrTime = savedInstanceState.getLong(PROGRESS, 0L)
            mPositionAtPause = mCurrTime
        }
        mWasFragmentInit = true
        setVideoSize()
        setupSideControllers(activity, container)
        setupTimeHolder()
        if (mStoredRememberLastVideoPosition && mPositionAtPause == 0L) {
            restoreLastVideoSavedPosition()
        }
        return mView
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupControlRefs(activity: android.app.Activity) {
        val context = requireContext()
        binding.apply {
            panoramaOutline.setOnClickListener { openPanorama() }
            bottomVideoTimeHolder.videoCurrTime.setOnClickListener { skip(false) }
            bottomVideoTimeHolder.videoDuration.setOnClickListener { skip(true) }
            videoHolder.setOnClickListener { toggleFullscreen() }
            videoPreview.setOnClickListener { toggleFullscreen() }
            bottomVideoTimeHolder.videoPlaybackSpeed.setOnClickListener { showPlaybackSpeedPicker() }
            bottomVideoTimeHolder.videoToggleMute.setOnClickListener {
                mConfig.muteVideos = !mConfig.muteVideos
                updatePlayerMuteState(showToast = true)
            }
            videoSurfaceFrame.controller.settings.swallowDoubleTaps = true
            videoSurfaceFrame.controller.addOnStateChangeListener(
                object : GestureController.OnStateChangeListener {
                    override fun onStateChanged(state: State) {
                        applySurfaceTransform(state)
                    }
                }
            )
            videoPlayOutline.setOnClickListener {
                if (mConfig.gestureVideoPlayer) activity.launchGesturePlayer(mMedium.path) else togglePlayPause()
            }
            mPlayPauseButton = bottomVideoTimeHolder.videoTogglePlayPause
            mPlayPauseButton.setOnClickListener { togglePlayPause() }
            mSeekBar = bottomVideoTimeHolder.videoSeekbar
            mPlaybackSpeedPill = playbackSpeedPill
            mSeekBar.setOnSeekBarChangeListener(this@VideoFragment)
            mSeekBar.setOnClickListener { }
            mTimeHolder = bottomVideoTimeHolder.videoTimeHolder
            mCurrTimeView = bottomVideoTimeHolder.videoCurrTime
            mBrightnessSideScroll = videoBrightnessController
            mVolumeSideScroll = videoVolumeController
            mBrightnessSideScroll.onVerticalScroll = { mTimerHandler.removeCallbacks(mTouchHoldRunnable) }
            mVolumeSideScroll.onVerticalScroll = { mTimerHandler.removeCallbacks(mTouchHoldRunnable) }
            setupTouchHandlers(context)
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.videoHolder) { _, insets ->
            val system = insets.getInsetsIgnoringVisibility(Type.systemBars())
            val pillTopMargin = system.top + resources.getActionBarHeight(context) +
                resources.getDimension(org.fossify.commons.R.dimen.normal_margin).toInt()
            (mPlaybackSpeedPill.layoutParams as? RelativeLayout.LayoutParams)?.setMargins(0, pillTopMargin, 0, 0)
            binding.bottomActionsDummy.updateLayoutParams<ViewGroup.LayoutParams> {
                height = resources.getBottomActionsHeight() + system.bottom
            }
            insets
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchHandlers(context: android.content.Context) {
        val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!mConfig.allowInstantChange) {
                    toggleFullscreen()
                    return true
                }
                val viewWidth = binding.root.width
                val instantWidth = viewWidth / INSTANT_SWITCH_DIVISOR
                when {
                    e.rawX <= instantWidth -> listener?.goToPrevItem()
                    e.rawX >= viewWidth - instantWidth -> listener?.goToNextItem()
                    else -> toggleFullscreen()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                handleDoubleTap(e.rawX)
                return true
            }
        })
        binding.videoPreview.setOnTouchListener { _, event ->
            handleEvent(event)
            false
        }
        binding.videoSurfaceFrame.setOnTouchListener { _, event ->
            if (binding.videoSurfaceFrame.controller.state.zoom == 1f) {
                handleEvent(event)
            }
            handleTouchHoldEvent(event)
            if (mIsLongPressActive) {
                return@setOnTouchListener true
            }
            gestureDetector.onTouchEvent(event)
            false
        }
    }

    private fun setupSideControllers(activity: android.app.Activity, container: ViewGroup?) {
        val swipeContainer = findSwipeContainer(container)
        mBrightnessSideScroll.initialize(
            activity,
            binding.slideInfo,
            true,
            swipeContainer,
            singleTap = { _, _ ->
                if (mConfig.allowInstantChange) listener?.goToPrevItem() else toggleFullscreen()
            },
            doubleTap = { _, _ -> doSkip(false) }
        )
        mVolumeSideScroll.initialize(
            activity,
            binding.slideInfo,
            false,
            swipeContainer,
            singleTap = { _, _ ->
                if (mConfig.allowInstantChange) listener?.goToNextItem() else toggleFullscreen()
            },
            doubleTap = { _, _ -> doSkip(true) }
        )
    }

    private fun applySurfaceTransform(state: State) {
        binding.videoSurface.apply {
            pivotX = -left.toFloat()
            pivotY = -top.toFloat()
            scaleX = state.zoom
            scaleY = state.zoom
            translationX = state.x
            translationY = state.y
        }
    }

    override fun onResume() {
        super.onResume()
        mIsFragmentVisible = true
        mConfig = requireContext().config
        requireActivity().updateTextColors(binding.videoHolder)
        val allowVideoGestures = mConfig.allowVideoGestures
        val hideSurface = mConfig.gestureVideoPlayer || mIsPanorama
        binding.videoSurfaceFrame.beGoneIf(hideSurface)
        binding.videoSurface.beGoneIf(hideSurface || mExoPlayer == null)
        mVolumeSideScroll.beVisibleIf(allowVideoGestures && !mIsPanorama)
        mBrightnessSideScroll.beVisibleIf(allowVideoGestures && !mIsPanorama)

        checkExtendedDetails()
        initTimeHolder()
        storeStateVariables()
        if (mDuration == 0L) {
            loadDurationFallback()
        }
        val autoResume = mConfig.autoplayVideos || mWasPlayingBeforePause || listener?.isSlideShowActive() == true
        val shouldStart = mWasFragmentInit && !hideSurface && autoResume
        mWasPlayingBeforePause = false
        if (shouldStart) {
            playVideo()
        }
    }

    override fun onPause() {
        mIsFragmentVisible = false
        mWasPlayingBeforePause = mIsPlaying
        storeStateVariables()
        if (mExoPlayer != null) {
            mCurrTime = mExoPlayer?.currentPosition ?: mCurrTime
            mPositionAtPause = mCurrTime
        }
        if (mStoredRememberLastVideoPosition && mWasVideoStarted) {
            saveVideoProgress()
        }
        stopProgressTimer()
        cancelScheduledSeek()
        mSeekThrottler.cancel { cancelScheduledSeek() }
        mTimerHandler.removeCallbacks(mTouchHoldRunnable)
        stopHoldSpeedMultiplierGesture()
        releaseExoPlayer()
        if (::binding.isInitialized) {
            binding.videoPreview.beVisible()
            binding.videoSurface.beGone()
        }
        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }

    override fun onDestroyView() {
        stopProgressTimer()
        cancelScheduledSeek()
        mTimerHandler.removeCallbacksAndMessages(null)
        releaseExoPlayer()
        if (::binding.isInitialized && activity?.isDestroyed == false) {
            try {
                context?.let { Glide.with(it).clear(binding.videoPreview) }
            } catch (_: Exception) {
            }
        }
        super.onDestroyView()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setVideoSize()
        binding.videoSurfaceFrame.onGlobalLayout {
            binding.videoSurfaceFrame.controller.resetState()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(PROGRESS, mCurrTime)
    }

    private fun storeStateVariables() {
        mConfig.apply {
            mStoredShowExtendedDetails = showExtendedDetails
            mStoredHideExtendedDetails = hideExtendedDetails
            mStoredExtendedDetails = extendedDetails
            mStoredBottomActions = bottomActions
            mStoredRememberLastVideoPosition = rememberLastVideoPosition
        }
    }

    private fun saveVideoProgress() {
        if (!videoEnded()) {
            val posMs = mExoPlayer?.currentPosition ?: mPositionAtPause
            mConfig.saveLastVideoPosition(mMedium.path, (posMs / MS_PER_SECOND).toInt())
        }
    }

    private fun restoreLastVideoSavedPosition() {
        mWasLastPositionRestored = true
        val seconds = mConfig.getLastVideoPosition(mMedium.path)
        if (seconds > 0) {
            mPositionAtPause = seconds * MS_PER_SECOND
            mCurrTime = mPositionAtPause
            setPosition(mPositionAtPause)
        }
    }

    private fun loadDurationFallback() {
        val appContext = context?.applicationContext ?: return
        val path = mMedium.path
        viewLifecycleOwner.lifecycleScope.launch {
            val durationMs = withContext(GalleryDispatchers.ioMediaStore) {
                appContext.getDuration(path)?.times(MS_PER_SECOND)?.coerceAtLeast(0L) ?: 0L
            }
            if (!isAdded || view == null || durationMs <= 0L) {
                return@launch
            }
            mDuration = durationMs
            setupTimeHolder()
            if (mCurrTime > 0L) {
                setPosition(mCurrTime)
            }
        }
    }

    private fun setupTimeHolder() {
        mSeekBar.max = mDuration.toInt()
        binding.bottomVideoTimeHolder.videoDuration.text = mDuration.getFormattedDuration()
        mSeekBar.progress = mCurrTime.toInt()
        mCurrTimeView.text = mCurrTime.getFormattedDuration()
    }

    private fun startProgressTimer() {
        stopProgressTimer()
        if (mExoPlayer != null && mIsPlaying && !mIsDragged) {
            mTimerHandler.post(mProgressUpdateRunnable)
        }
    }

    private fun stopProgressTimer() {
        mTimerHandler.removeCallbacks(mProgressUpdateRunnable)
    }

    private fun cancelScheduledSeek() {
        mDelayedSeekRunnable?.let { mTimerHandler.removeCallbacks(it) }
        mDelayedSeekRunnable = null
    }

    private fun initExoPlayer() {
        val ctx = context ?: return
        val shouldSkipInit = mConfig.gestureVideoPlayer || mIsPanorama || mExoPlayer != null || !mIsFragmentVisible
        if (shouldSkipInit) {
            return
        }
        val uri = if (mMedium.path.startsWith("content://")) {
            Uri.parse(mMedium.path)
        } else {
            Uri.fromFile(File(mMedium.path))
        }
        mPlayOnPrepared = true
        binding.videoSurface.beVisible()
        val player = SharedExoPlayerHolder.acquire(ctx, this, onEvicted = { handlePlayerEvicted() })
        mExoPlayer = player
        SharedExoPlayerHolder.attachListener(this, buildPlayerListener())
        SharedExoPlayerHolder.attachSurfaceView(this, binding.videoSurface)
        player.repeatMode = if (mConfig.loopVideos && listener?.isSlideShowActive() == false) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
        player.setPlaybackSpeed(mConfig.playbackSpeed)
        player.setMediaSource(SharedExoPlayerHolder.buildMediaSource(ctx, uri))
        player.prepare()
        updatePlayerMuteState()
    }

    private fun handlePlayerEvicted() {
        mExoPlayer = null
        mIsPlaying = false
        mIsPlayerPrepared = false
        stopProgressTimer()
        if (::binding.isInitialized && isAdded) {
            binding.videoPreview.beVisible()
            binding.videoSurface.beGone()
            mPlayPauseButton.setImageResource(org.fossify.commons.R.drawable.ic_play_outline_vector)
        }
    }

    private fun buildPlayerListener() = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            @Player.DiscontinuityReason reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                mSeekBar.progress = 0
                mCurrTimeView.text = 0.getFormattedDuration()
            }
        }

        override fun onPlaybackStateChanged(@Player.State playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> videoPrepared()
                Player.STATE_ENDED -> videoCompleted()
            }
        }

        override fun onRenderedFirstFrame() {
            if (isAdded && view != null) {
                binding.videoPreview.beGone()
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                mVideoSize.x = videoSize.width
                mVideoSize.y = (videoSize.height / videoSize.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
                setVideoSize()
            }
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            val ctx = context ?: return
            binding.errorMessageHolder.errorMessage.apply {
                if (error != null) {
                    binding.videoPreview.beGone()
                    binding.videoPlayOutline.beGone()
                    text = error.getFriendlyMessage(ctx)
                    setTextColor(if (ctx.config.blackBackground) Color.WHITE else ctx.getProperTextColor())
                    fadeIn()
                } else {
                    beGone()
                    if (!mWasVideoStarted && !mIsPlaying) {
                        binding.videoPlayOutline.beVisible()
                    }
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            mHasAudio = tracks.containsType(C.TRACK_TYPE_AUDIO)
            updatePlayerMuteState()
        }
    }

    private fun toggleFullscreen() {
        listener?.fragmentClicked()
    }

    private fun handleDoubleTap(x: Float) {
        val viewWidth = mView.width
        val instantWidth = viewWidth / INSTANT_SWITCH_DIVISOR
        when {
            x <= instantWidth -> doSkip(false)
            x >= viewWidth - instantWidth -> doSkip(true)
            else -> togglePlayPause()
        }
    }

    private fun checkExtendedDetails() {
        if (!mConfig.showExtendedDetails) {
            binding.videoDetails.beGone()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val details = withContext(GalleryDispatchers.ioMediaStore) {
                getMediumExtendedDetails(mMedium)
            }
            if (!isAdded || view == null) {
                return@launch
            }
            binding.videoDetails.apply {
                text = details
                beVisibleIf(text.isNotEmpty())
                alpha = if (!mConfig.hideExtendedDetails || !mIsFullscreen) 1f else 0f
                (activity as? BaseViewerActivity)?.applyProperHorizontalInsets(this)
            }
        }
    }

    private fun initTimeHolder() {
        mTimeHolder.beGoneIf(mIsFullscreen)
        mTimeHolder.alpha = if (mIsFullscreen) 0f else 1f
        (activity as? BaseViewerActivity)?.applyProperHorizontalInsets(mTimeHolder)
    }

    private fun openPanorama() {
        TODO("Panorama is not yet implemented.")
    }

    override fun fullscreenToggled(isFullscreen: Boolean) {
        mIsFullscreen = isFullscreen
        mSeekBar.setOnSeekBarChangeListener(if (mIsFullscreen) null else this)
        arrayOf(
            binding.bottomVideoTimeHolder.videoCurrTime,
            binding.bottomVideoTimeHolder.videoDuration,
            binding.bottomVideoTimeHolder.videoTogglePlayPause,
            binding.bottomVideoTimeHolder.videoPlaybackSpeed,
            binding.bottomVideoTimeHolder.videoToggleMute
        ).forEach { it.isClickable = !mIsFullscreen }

        if (isFullscreen) {
            mTimeHolder.fadeOut(DEFAULT_ANIMATION_DURATION)
            binding.bottomActionsDummy.fadeOut(DEFAULT_ANIMATION_DURATION)
        } else {
            binding.bottomActionsDummy.beVisible()
            mTimeHolder.fadeIn(DEFAULT_ANIMATION_DURATION)
        }
        val shouldToggleDetails = mStoredShowExtendedDetails &&
            mStoredHideExtendedDetails &&
            binding.videoDetails.isVisible()
        if (shouldToggleDetails && context != null) {
            binding.videoDetails.animate().alpha(if (isFullscreen) 0f else 1f).start()
        }
    }

    private fun showPlaybackSpeedPicker() {
        val fragment = PlaybackSpeedFragment()
        childFragmentManager.beginTransaction().add(fragment, fragment::class.java.simpleName).commit()
        fragment.setListener(this)
    }

    override fun updatePlaybackSpeed(speed: Float) {
        val isSlow = speed < 1f
        if (isSlow != binding.bottomVideoTimeHolder.videoPlaybackSpeed.tag as? Boolean) {
            binding.bottomVideoTimeHolder.videoPlaybackSpeed.tag = isSlow
            val drawableId = if (isSlow) {
                R.drawable.ic_playback_speed_slow_vector
            } else {
                R.drawable.ic_playback_speed_vector
            }
            context?.let {
                binding.bottomVideoTimeHolder.videoPlaybackSpeed
                    .setDrawablesRelativeWithIntrinsicBounds(AppCompatResources.getDrawable(it, drawableId))
            }
        }
        @SuppressLint("SetTextI18n")
        binding.bottomVideoTimeHolder.videoPlaybackSpeed.text = "${DecimalFormat("#.##").format(speed)}x"
        mExoPlayer?.setPlaybackSpeed(speed)
    }

    private fun skip(forward: Boolean) {
        if (mIsPanorama) {
            return
        }
        if (mExoPlayer == null) {
            playVideo()
            return
        }
        mPositionAtPause = 0L
        doSkip(forward)
    }

    private fun doSkip(forward: Boolean) {
        val player = mExoPlayer ?: return
        val curr = player.currentPosition
        val target = if (forward) curr + FAST_FORWARD_VIDEO_MS else curr - FAST_FORWARD_VIDEO_MS
        setPosition(target.coerceIn(0L, maxOf(player.duration, 0L)))
    }

    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        if (!fromUser) {
            return
        }
        val newPosition = progress.toLong()
        mCurrTime = newPosition
        mCurrTimeView.text = newPosition.getFormattedDuration()
        val player = mExoPlayer
        when {
            player == null -> {
                mPositionAtPause = newPosition
                if (!mIsDragged) {
                    playVideo()
                }
            }
            !mIsDragged -> {
                if (!mWasPlayerInited) {
                    mPositionWhenInit = newPosition
                }
                setPosition(newPosition)
            }
            else -> {
                if (!mWasPlayerInited) {
                    mPositionWhenInit = newPosition
                }
                mSeekThrottler.onDragSeek(
                    positionMs = newPosition,
                    nowMs = System.currentTimeMillis(),
                    onSeekNow = { target -> player.seekTo(target) },
                    onScheduleDelayed = { delayMs, action ->
                        cancelScheduledSeek()
                        val runnable = Runnable { action() }
                        mDelayedSeekRunnable = runnable
                        mTimerHandler.postDelayed(runnable, delayMs)
                    }
                )
            }
        }
    }

    override fun onStartTrackingTouch(seekBar: SeekBar) {
        mIsDragged = true
        val player = mExoPlayer ?: return
        stopProgressTimer()
        player.playWhenReady = false
        mSeekThrottler.onDragStart {
            player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }
    }

    override fun onStopTrackingTouch(seekBar: SeekBar) {
        if (mIsPanorama) {
            mIsDragged = false
            openPanorama()
            return
        }
        val finalPosition = seekBar.progress.toLong()
        val player = mExoPlayer
        if (player == null) {
            mIsDragged = false
            mPositionAtPause = finalPosition
            mCurrTime = finalPosition
            playVideo()
            return
        }
        mSeekThrottler.onDragEnd(
            finalPositionMs = finalPosition,
            onCancelScheduled = { cancelScheduledSeek() },
            onSetExactSeek = { player.setSeekParameters(SeekParameters.EXACT) },
            onSeekExact = { pos -> setPosition(pos) }
        )
        mIsDragged = false
        if (mIsPlaying) {
            player.playWhenReady = true
            startProgressTimer()
        }
    }

    private fun togglePlayPause() {
        if (activity == null || !isAdded) {
            return
        }
        if (mIsPlaying) pauseVideo() else playVideo()
    }

    private fun updatePlayerMuteState(showToast: Boolean = false) {
        val isMuted = mConfig.muteVideos
        if (mHasAudio) {
            if (isMuted) mExoPlayer?.mute() else mExoPlayer?.unmute()
        } else if (showToast && mWasVideoStarted) {
            activity?.toast(R.string.video_no_sound)
        }
        val drawableId = when {
            !mHasAudio -> R.drawable.ic_vector_no_sound
            isMuted -> R.drawable.ic_vector_speaker_off
            else -> R.drawable.ic_vector_speaker_on
        }
        binding.bottomVideoTimeHolder.videoToggleMute.setImageResource(drawableId)
    }

    fun playVideo() {
        if (mExoPlayer == null) {
            initExoPlayer()
            return
        }
        val wasEnded = videoEnded()
        if (wasEnded) {
            setPosition(0L)
        }
        if (mStoredRememberLastVideoPosition && !mWasLastPositionRestored) {
            mWasLastPositionRestored = true
            restoreLastVideoSavedPosition()
        }
        if (!wasEnded || !mConfig.loopVideos) {
            mPlayPauseButton.setImageResource(org.fossify.commons.R.drawable.ic_pause_outline_vector)
        }
        if (!mWasVideoStarted) {
            binding.videoPlayOutline.beGone()
            mPlayPauseButton.beVisible()
            binding.bottomVideoTimeHolder.videoToggleMute.beVisible()
            binding.bottomVideoTimeHolder.videoPlaybackSpeed.beVisible()
            binding.bottomVideoTimeHolder.videoPlaybackSpeed.text =
                "${DecimalFormat("#.##").format(mConfig.playbackSpeed)}x"
        }
        mWasVideoStarted = true
        if (mIsPlayerPrepared) {
            mIsPlaying = true
            startProgressTimer()
        }
        binding.videoSurface.beVisible()
        mExoPlayer?.playWhenReady = true
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun pauseVideo() {
        val player = mExoPlayer ?: return
        mIsPlaying = false
        stopProgressTimer()
        if (!videoEnded()) {
            player.playWhenReady = false
        }
        mPlayPauseButton.setImageResource(org.fossify.commons.R.drawable.ic_play_outline_vector)
        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        mPositionAtPause = player.currentPosition
    }

    private fun videoEnded(): Boolean {
        val player = mExoPlayer ?: return false
        val currentPos = player.currentPosition
        val duration = player.duration
        return currentPos != 0L && duration > 0L && currentPos >= duration
    }

    private fun setPosition(milliseconds: Long) {
        mExoPlayer?.seekTo(milliseconds)
        mCurrTime = milliseconds
        mSeekBar.progress = milliseconds.toInt()
        mCurrTimeView.text = milliseconds.getFormattedDuration()
        if (!mIsPlaying) {
            mPositionAtPause = milliseconds
        }
    }

    private fun videoPrepared() {
        val player = mExoPlayer ?: return
        if (mDuration == 0L && player.duration > 0L) {
            mDuration = player.duration
            setupTimeHolder()
            setPosition(mCurrTime)
        }
        if (mPositionWhenInit != 0L && !mWasPlayerInited) {
            setPosition(mPositionWhenInit)
            mPositionWhenInit = 0L
        }
        mIsPlayerPrepared = true
        if (mPlayOnPrepared && !mIsPlaying) {
            if (mPositionAtPause != 0L) {
                player.seekTo(mPositionAtPause)
                mPositionAtPause = 0L
            }
            updatePlaybackSpeed(mConfig.playbackSpeed)
            playVideo()
        } else if (mIsPlaying) {
            startProgressTimer()
        }
        mWasPlayerInited = true
        mPlayOnPrepared = false
    }

    private fun videoCompleted() {
        val player = mExoPlayer ?: return
        if (!isAdded) {
            return
        }
        mCurrTime = player.duration
        if (listener?.videoEnded() == false && mConfig.loopVideos) {
            playVideo()
        } else {
            mSeekBar.progress = mSeekBar.max
            mCurrTimeView.text = mDuration.getFormattedDuration()
            pauseVideo()
        }
    }

    private fun releaseExoPlayer() {
        mIsPlayerPrepared = false
        mIsPlaying = false
        SharedExoPlayerHolder.release(this)
        mExoPlayer = null
    }

    @Suppress("DEPRECATION")
    private fun setVideoSize() {
        if (activity == null || mConfig.gestureVideoPlayer || mVideoSize.y <= 0) {
            return
        }
        val videoProportion = mVideoSize.x.toFloat() / mVideoSize.y.toFloat()
        val realMetrics = DisplayMetrics()
        requireActivity().windowManager.defaultDisplay.getRealMetrics(realMetrics)
        val screenWidth = realMetrics.widthPixels
        val screenHeight = realMetrics.heightPixels
        val screenProportion = screenWidth.toFloat() / screenHeight.toFloat()
        val targetW: Int
        val targetH: Int
        if (videoProportion > screenProportion) {
            targetW = screenWidth
            targetH = (screenWidth.toFloat() / videoProportion).toInt()
        } else {
            targetW = (videoProportion * screenHeight.toFloat()).toInt()
            targetH = screenHeight
        }
        binding.videoSurface.layoutParams?.apply {
            width = targetW
            height = targetH
            binding.videoSurface.layoutParams = this
        }
        binding.videoGestureTarget.layoutParams?.apply {
            width = targetW
            height = targetH
            binding.videoGestureTarget.layoutParams = this
        }
    }

    private fun handleTouchHoldEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (mIsPlaying && event.pointerCount == 1) {
                    mInitialX = event.x
                    mInitialY = event.y
                    mTimerHandler.postDelayed(mTouchHoldRunnable, TOUCH_HOLD_DURATION_MS)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaX = abs(event.x - mInitialX)
                val deltaY = abs(event.y - mInitialY)
                if (!mIsLongPressActive && (deltaX > mTouchSlop || deltaY > mTouchSlop)) {
                    mTimerHandler.removeCallbacks(mTouchHoldRunnable)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!mIsLongPressActive) {
                    mTimerHandler.removeCallbacks(mTouchHoldRunnable)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mTimerHandler.removeCallbacks(mTouchHoldRunnable)
                stopHoldSpeedMultiplierGesture()
            }
        }
    }

    private fun stopHoldSpeedMultiplierGesture() {
        if (mIsLongPressActive) {
            updatePlaybackSpeed(mOriginalPlaybackSpeed)
            mIsLongPressActive = false
            mPlaybackSpeedPill.fadeOut()
        }
    }
}
