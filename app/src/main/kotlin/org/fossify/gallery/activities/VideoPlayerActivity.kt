@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.fossify.gallery.activities

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.RelativeLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.alexvasilkov.gestures.GestureController
import com.alexvasilkov.gestures.State
import com.google.android.material.appbar.AppBarLayout
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.fadeIn
import org.fossify.commons.extensions.fadeOut
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.getFilenameFromUri
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.onGlobalLayout
import org.fossify.commons.extensions.setDrawablesRelativeWithIntrinsicBounds
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateBrightness
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.gallery.R
import org.fossify.gallery.databinding.ActivityVideoPlayerBinding
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.getActionBarHeight
import org.fossify.gallery.extensions.getFormattedDuration
import org.fossify.gallery.extensions.getFriendlyMessage
import org.fossify.gallery.extensions.hideSystemUI
import org.fossify.gallery.extensions.openPath
import org.fossify.gallery.extensions.shareMediumPath
import org.fossify.gallery.extensions.showSystemUI
import org.fossify.gallery.fragments.PlaybackSpeedFragment
import org.fossify.gallery.helpers.DRAG_THRESHOLD
import org.fossify.gallery.helpers.FAST_FORWARD_VIDEO_MS
import org.fossify.gallery.helpers.GO_TO_NEXT_ITEM
import org.fossify.gallery.helpers.GO_TO_PREV_ITEM
import org.fossify.gallery.helpers.HIDE_SYSTEM_UI_DELAY
import org.fossify.gallery.helpers.MAX_CLOSE_DOWN_GESTURE_DURATION
import org.fossify.gallery.helpers.ROTATE_BY_ASPECT_RATIO
import org.fossify.gallery.helpers.ROTATE_BY_DEVICE_ROTATION
import org.fossify.gallery.helpers.ROTATE_BY_SYSTEM_SETTING
import org.fossify.gallery.helpers.SHOW_NEXT_ITEM
import org.fossify.gallery.helpers.SHOW_PREV_ITEM
import org.fossify.gallery.helpers.SharedExoPlayerHolder
import org.fossify.gallery.helpers.VideoGestureCallbacks
import org.fossify.gallery.helpers.VideoGestureHelper
import org.fossify.gallery.helpers.VideoSeekThrottler
import org.fossify.gallery.interfaces.PlaybackSpeedListener
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Suppress("TooManyFunctions", "LargeClass")
open class VideoPlayerActivity : BaseViewerActivity(), SeekBar.OnSeekBarChangeListener, PlaybackSpeedListener {
    companion object {
        private const val PLAY_WHEN_READY_DRAG_DELAY = 100L
        private const val UPDATE_INTERVAL_MS = 250L
        private const val TOUCH_SLOP_DIVIDER = 3
        private const val MS_PER_SECOND = 1000L
        private const val INSTANT_SWITCH_DIVISOR = 7
        private const val CLOSE_DOWN_THRESHOLD = 100f
        private const val PERCENT_MAX = 100
        private const val LANDSCAPE_WIDTH_RATIO = 0.5
        private const val PORTRAIT_WIDTH_RATIO = 0.8
    }

    private var mIsFullscreen = false
    private var mIsPlaying = false
    private var mWasPlayingBeforePause = false
    private var mWasVideoStarted = false
    private var mHasPreparedOnce = false
    private var mIsDragged = false
    private var mIsOrientationLocked = false
    private var mHasAudio = true
    private var mScreenWidth = 0
    private var mCurrTime = 0L
    private var mDuration = 0L
    private var mDragThreshold = 0f
    private var mTouchDownX = 0f
    private var mTouchDownY = 0f
    private var mTouchDownTime = 0L
    private var mProgressAtDown = 0L
    private var mCloseDownThreshold = CLOSE_DOWN_THRESHOLD

    private var mUri: Uri? = null
    private var mExoPlayer: ExoPlayer? = null
    private var mVideoSize = Point(0, 0)
    private val mTimerHandler = Handler(Looper.getMainLooper())
    private val mPlayWhenReadyHandler = Handler(Looper.getMainLooper())
    private val mSeekThrottler = VideoSeekThrottler()
    private var mDelayedSeekRunnable: Runnable? = null

    private var mIgnoreCloseDown = false
    private var mTouchSlop = 0
    private var mOriginalBrightness: Float? = null
    private lateinit var mPlaybackSpeedPill: TextView
    private lateinit var videoGestureHelper: VideoGestureHelper

    private val binding by viewBinding(ActivityVideoPlayerBinding::inflate)

    private val mProgressUpdateRunnable = object : Runnable {
        override fun run() {
            val player = mExoPlayer ?: return
            if (!mIsPlaying || mIsDragged) {
                return
            }
            mCurrTime = player.currentPosition
            binding.bottomVideoTimeHolder.videoSeekbar.progress = mCurrTime.toInt()
            binding.bottomVideoTimeHolder.videoCurrTime.text = mCurrTime.getFormattedDuration()
            mTimerHandler.postDelayed(this, UPDATE_INTERVAL_MS)
        }
    }

    override val contentHolder: View
        get() = binding.videoPlayerHolder

    override val appBarLayout: AppBarLayout
        get() = binding.videoAppbar

    public override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        mPlaybackSpeedPill = binding.playbackSpeedPill
        mTouchSlop = ViewConfiguration.get(this).scaledTouchSlop / TOUCH_SLOP_DIVIDER
        videoGestureHelper = VideoGestureHelper(
            touchSlop = mTouchSlop,
            callbacks = VideoGestureCallbacks(
                isPlaying = { mIsPlaying },
                getCurrentSpeed = { config.playbackSpeed },
                setPlaybackSpeed = { speed ->
                    mExoPlayer?.setPlaybackSpeed(speed)
                    updatePlaybackSpeed(speed)
                },
                showPill = { mPlaybackSpeedPill.fadeIn() },
                hidePill = { mPlaybackSpeedPill.fadeOut() },
                performHaptic = { contentHolder.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) },
                disallowParentIntercept = { contentHolder.parent?.requestDisallowInterceptTouchEvent(true) }
            )
        )
        setupEdgeToEdge(padBottomSystem = listOf(binding.bottomVideoTimeHolder.root))
        setupOptionsMenu()
        setupOrientation()
        initPlayerUi()
    }

    override fun onResume() {
        super.onResume()
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (config.blackBackground) {
            binding.videoPlayerHolder.background = ColorDrawable(Color.BLACK)
        }
        mOriginalBrightness = window.updateBrightness(config.maxBrightness, mOriginalBrightness)
        updateTextColors(binding.videoPlayerHolder)
        acquireAndPreparePlayer()
    }

    override fun onPause() {
        mWasPlayingBeforePause = mIsPlaying
        mExoPlayer?.let { mCurrTime = it.currentPosition }
        if (config.rememberLastVideoPosition && mWasVideoStarted) {
            saveVideoProgress()
        }
        pauseVideo()
        stopProgressTimer()
        cancelScheduledSeek()
        mSeekThrottler.cancel { cancelScheduledSeek() }
        mPlayWhenReadyHandler.removeCallbacksAndMessages(null)
        releaseExoPlayer()
        super.onPause()
    }

    override fun onDestroy() {
        mTimerHandler.removeCallbacksAndMessages(null)
        mPlayWhenReadyHandler.removeCallbacksAndMessages(null)
        releaseExoPlayer()
        super.onDestroy()
    }

    private fun setupOptionsMenu() {
        binding.videoToolbar.apply {
            setTitleTextColor(Color.WHITE)
            overflowIcon = resources.getColoredDrawableWithColor(
                org.fossify.commons.R.drawable.ic_three_dots_vector,
                Color.WHITE
            )
            navigationIcon = resources.getColoredDrawableWithColor(
                org.fossify.commons.R.drawable.ic_arrow_left_vector,
                Color.WHITE
            )
        }
        updateMenuItemColors(binding.videoToolbar.menu, forceWhiteIcons = true)
        binding.videoToolbar.setOnMenuItemClickListener { menuItem ->
            val uriStr = mUri?.toString() ?: return@setOnMenuItemClickListener true
            when (menuItem.itemId) {
                R.id.menu_force_portrait -> toggleOrientation(SCREEN_ORIENTATION_PORTRAIT)
                R.id.menu_force_landscape -> toggleOrientation(SCREEN_ORIENTATION_LANDSCAPE)
                R.id.menu_force_landscape_reverse -> toggleOrientation(SCREEN_ORIENTATION_REVERSE_LANDSCAPE)
                R.id.menu_default_orientation -> toggleOrientation(SCREEN_ORIENTATION_UNSPECIFIED)
                R.id.menu_open_with -> openPath(uriStr, true)
                R.id.menu_share -> shareMediumPath(uriStr)
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        binding.videoToolbar.setNavigationOnClickListener { finish() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setVideoSize()
        initTimeHolder()
        binding.videoSurfaceFrame.onGlobalLayout {
            binding.videoSurfaceFrame.controller.resetState()
        }
    }

    private fun setupOrientation() {
        if (!mIsOrientationLocked) {
            if (config.screenRotation == ROTATE_BY_DEVICE_ROTATION) {
                requestedOrientation = SCREEN_ORIENTATION_SENSOR
            } else if (config.screenRotation == ROTATE_BY_SYSTEM_SETTING) {
                requestedOrientation = SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("ClickableViewAccessibility")
    private fun initPlayerUi() {
        val uri = intent.data ?: return
        mUri = uri
        binding.videoToolbar.title = getFilenameFromUri(uri)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val pillTopMargin = systemBars.top + resources.getActionBarHeight(this) +
                resources.getDimension(org.fossify.commons.R.dimen.normal_margin).toInt()
            (mPlaybackSpeedPill.layoutParams as? RelativeLayout.LayoutParams)?.setMargins(0, pillTopMargin, 0, 0)
            insets
        }
        initTimeHolder()
        showSystemUI()
        window.decorView.setOnSystemUiVisibilityChangeListener { visibility ->
            val isFullscreen = visibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0
            fullscreenToggled(isFullscreen)
        }
        bindPlayerButtons()
        setupGestureSurface()
        setupSideControllers()
        if (config.hideSystemUI) {
            mTimerHandler.postDelayed({ fullscreenToggled(true) }, HIDE_SYSTEM_UI_DELAY)
        }
        mDragThreshold = DRAG_THRESHOLD * resources.displayMetrics.density
    }

    private fun bindPlayerButtons() {
        binding.bottomVideoTimeHolder.apply {
            videoCurrTime.setOnClickListener { doSkip(false) }
            videoDuration.setOnClickListener { doSkip(true) }
            videoTogglePlayPause.setOnClickListener { togglePlayPause() }
            videoPlaybackSpeed.setOnClickListener { showPlaybackSpeedPicker() }
            videoToggleMute.setOnClickListener {
                config.muteVideos = !config.muteVideos
                updatePlayerMuteState(showToast = true)
            }
            videoNextFile.beVisibleIf(intent.getBooleanExtra(SHOW_NEXT_ITEM, false))
            videoNextFile.setOnClickListener { handleNextFile() }
            videoPrevFile.beVisibleIf(intent.getBooleanExtra(SHOW_PREV_ITEM, false))
            videoPrevFile.setOnClickListener { handlePrevFile() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestureSurface() {
        binding.videoSurfaceFrame.setOnClickListener { toggleFullscreen() }
        binding.videoSurfaceFrame.controller.settings.swallowDoubleTaps = true
        binding.videoSurfaceFrame.controller.addOnStateChangeListener(
            object : GestureController.OnStateChangeListener {
                override fun onStateChanged(state: State) {
                    applySurfaceTransform(state)
                }
            }
        )
        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                handleDoubleTap(e.rawX)
                return true
            }
        })
        binding.videoSurfaceFrame.setOnTouchListener { _, event ->
            videoGestureHelper.onTouchEvent(event)
            if (videoGestureHelper.isLongPressActive) {
                return@setOnTouchListener true
            }
            handleEvent(event)
            gestureDetector.onTouchEvent(event)
            false
        }
    }

    private fun setupSideControllers() {
        if (!config.allowVideoGestures) {
            binding.videoBrightnessController.beGone()
            binding.videoVolumeController.beGone()
            return
        }
        binding.videoBrightnessController.initialize(
            this,
            binding.slideInfo,
            true,
            binding.videoPlayerHolder,
            singleTap = { _, _ -> toggleFullscreen() },
            doubleTap = { _, _ -> doSkip(false) }
        )
        binding.videoVolumeController.initialize(
            this,
            binding.slideInfo,
            false,
            binding.videoPlayerHolder,
            singleTap = { _, _ -> toggleFullscreen() },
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

    private fun acquireAndPreparePlayer() {
        val uri = mUri ?: return
        val player = SharedExoPlayerHolder.acquire(applicationContext, this, onEvicted = { handlePlayerEvicted() })
        mExoPlayer = player
        SharedExoPlayerHolder.attachListener(this, buildPlayerListener())
        SharedExoPlayerHolder.attachSurfaceView(this, binding.videoSurface)
        player.setPlaybackSpeed(config.playbackSpeed)
        player.repeatMode = if (config.loopVideos) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player.setMediaSource(SharedExoPlayerHolder.buildMediaSource(applicationContext, uri))
        player.prepare()
        if (mCurrTime > 0L) {
            player.seekTo(mCurrTime)
        }
        updatePlayerMuteState()
    }

    private fun handlePlayerEvicted() {
        mExoPlayer = null
        mIsPlaying = false
        stopProgressTimer()
        binding.bottomVideoTimeHolder.videoTogglePlayPause.setImageResource(
            org.fossify.commons.R.drawable.ic_play_outline_vector
        )
    }

    private fun buildPlayerListener() = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            @Player.DiscontinuityReason reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                binding.bottomVideoTimeHolder.videoSeekbar.progress = 0
                binding.bottomVideoTimeHolder.videoCurrTime.text = 0.getFormattedDuration()
            }
        }

        override fun onPlaybackStateChanged(@Player.State playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> videoPrepared()
                Player.STATE_ENDED -> videoCompleted()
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
            binding.errorMessageHolder.errorMessage.apply {
                if (error != null) {
                    text = error.getFriendlyMessage(context)
                    setTextColor(if (context.config.blackBackground) Color.WHITE else context.getProperTextColor())
                    fadeIn()
                } else {
                    beGone()
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            mHasAudio = tracks.containsType(C.TRACK_TYPE_AUDIO)
            updatePlayerMuteState()
        }
    }

    private fun videoPrepared() {
        val player = mExoPlayer ?: return
        binding.bottomVideoTimeHolder.videoTogglePlayPause.beVisible()
        binding.bottomVideoTimeHolder.videoPlaybackSpeed.beVisible()
        binding.bottomVideoTimeHolder.videoToggleMute.beVisible()
        binding.bottomVideoTimeHolder.videoPlaybackSpeed.text =
            "${DecimalFormat("#.##").format(config.playbackSpeed)}x"
        if (player.duration > 0L) {
            mDuration = player.duration
            binding.bottomVideoTimeHolder.videoSeekbar.max = mDuration.toInt()
            binding.bottomVideoTimeHolder.videoDuration.text = mDuration.getFormattedDuration()
        }
        if (!mHasPreparedOnce) {
            mHasPreparedOnce = true
            setPosition(mCurrTime)
            updatePlaybackSpeed(config.playbackSpeed)
            if (config.rememberLastVideoPosition && mCurrTime == 0L) {
                setLastVideoSavedPosition()
            }
            if (config.autoplayVideos) {
                resumeVideo()
            } else {
                binding.bottomVideoTimeHolder.videoTogglePlayPause.setImageResource(
                    org.fossify.commons.R.drawable.ic_play_outline_vector
                )
            }
        } else if (mWasPlayingBeforePause) {
            mWasPlayingBeforePause = false
            resumeVideo()
        }
    }

    private fun handleDoubleTap(x: Float) {
        val instantWidth = mScreenWidth / INSTANT_SWITCH_DIVISOR
        when {
            x <= instantWidth -> doSkip(false)
            x >= mScreenWidth - instantWidth -> doSkip(true)
            else -> togglePlayPause()
        }
    }

    private fun resumeVideo() {
        binding.bottomVideoTimeHolder.videoTogglePlayPause.setImageResource(
            org.fossify.commons.R.drawable.ic_pause_outline_vector
        )
        val player = mExoPlayer ?: return
        if (didVideoEnd()) {
            setPosition(0L)
        }
        mWasVideoStarted = true
        mIsPlaying = true
        player.playWhenReady = true
        startProgressTimer()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun pauseVideo() {
        binding.bottomVideoTimeHolder.videoTogglePlayPause.setImageResource(
            org.fossify.commons.R.drawable.ic_play_outline_vector
        )
        mIsPlaying = false
        stopProgressTimer()
        val player = mExoPlayer ?: return
        if (!didVideoEnd()) {
            player.playWhenReady = false
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun togglePlayPause() {
        if (mIsPlaying) pauseVideo() else resumeVideo()
    }

    private fun updatePlayerMuteState(showToast: Boolean = false) {
        val isMuted = config.muteVideos
        if (mHasAudio) {
            if (isMuted) mExoPlayer?.mute() else mExoPlayer?.unmute()
        } else if (showToast && mWasVideoStarted) {
            toast(R.string.video_no_sound)
        }
        val drawableId = when {
            !mHasAudio -> R.drawable.ic_vector_no_sound
            isMuted -> R.drawable.ic_vector_speaker_off
            else -> R.drawable.ic_vector_speaker_on
        }
        binding.bottomVideoTimeHolder.videoToggleMute.setImageResource(drawableId)
    }

    private fun setPosition(milliseconds: Long) {
        mExoPlayer?.seekTo(milliseconds)
        mCurrTime = milliseconds
        binding.bottomVideoTimeHolder.videoSeekbar.progress = milliseconds.toInt()
        binding.bottomVideoTimeHolder.videoCurrTime.text = milliseconds.getFormattedDuration()
    }

    private fun setLastVideoSavedPosition() {
        val seconds = config.getLastVideoPosition(mUri.toString())
        if (seconds > 0) {
            setPosition(seconds * MS_PER_SECOND)
        }
    }

    private fun videoCompleted() {
        val player = mExoPlayer ?: return
        clearLastVideoSavedProgress()
        mCurrTime = player.duration
        binding.bottomVideoTimeHolder.videoSeekbar.progress = binding.bottomVideoTimeHolder.videoSeekbar.max
        binding.bottomVideoTimeHolder.videoCurrTime.text = mDuration.getFormattedDuration()
        pauseVideo()
    }

    private fun didVideoEnd(): Boolean {
        val player = mExoPlayer ?: return false
        val currentPos = player.currentPosition
        val duration = player.duration
        return currentPos != 0L && duration > 0L && currentPos >= duration
    }

    private fun saveVideoProgress() {
        if (!didVideoEnd()) {
            val posMs = mExoPlayer?.currentPosition ?: mCurrTime
            config.saveLastVideoPosition(mUri.toString(), (posMs / MS_PER_SECOND).toInt())
        }
    }

    private fun clearLastVideoSavedProgress() {
        config.removeLastVideoPosition(mUri.toString())
    }

    @Suppress("DEPRECATION")
    private fun setVideoSize() {
        if (mVideoSize.y <= 0) {
            return
        }
        val videoProportion = mVideoSize.x.toFloat() / mVideoSize.y.toFloat()
        val realMetrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(realMetrics)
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
        val multiplier = if (screenWidth > screenHeight) LANDSCAPE_WIDTH_RATIO else PORTRAIT_WIDTH_RATIO
        mScreenWidth = (screenWidth * multiplier).toInt()
        if (config.screenRotation == ROTATE_BY_ASPECT_RATIO) {
            if (mVideoSize.x > mVideoSize.y) {
                requestedOrientation = SCREEN_ORIENTATION_LANDSCAPE
            } else if (mVideoSize.x < mVideoSize.y) {
                requestedOrientation = SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    private fun toggleOrientation(orientation: Int) {
        mIsOrientationLocked = orientation != SCREEN_ORIENTATION_UNSPECIFIED
        requestedOrientation = orientation
    }

    private fun toggleFullscreen() {
        if (!videoGestureHelper.wasLongPressHandled()) {
            fullscreenToggled(!mIsFullscreen)
        } else {
            videoGestureHelper.updateLongPressHandled()
        }
    }

    private fun fullscreenToggled(isFullScreen: Boolean) {
        mIsFullscreen = isFullScreen
        if (isFullScreen) hideSystemUI() else showSystemUI()
        val newAlpha = if (isFullScreen) 0f else 1f
        animateChromeAlpha(newAlpha)
        binding.bottomVideoTimeHolder.videoSeekbar.setOnSeekBarChangeListener(if (mIsFullscreen) null else this)
        arrayOf(
            binding.bottomVideoTimeHolder.videoPrevFile,
            binding.bottomVideoTimeHolder.videoNextFile,
            binding.bottomVideoTimeHolder.videoPlaybackSpeed,
            binding.bottomVideoTimeHolder.videoToggleMute,
            binding.bottomVideoTimeHolder.videoCurrTime,
            binding.bottomVideoTimeHolder.videoDuration
        ).forEach { it.isClickable = !mIsFullscreen }
        binding.videoAppbar.animate().alpha(newAlpha).withStartAction {
            binding.videoAppbar.beVisible()
        }.withEndAction {
            binding.videoAppbar.beVisibleIf(newAlpha == 1f)
        }.start()
    }

    private fun animateChromeAlpha(alpha: Float) {
        arrayOf(
            binding.bottomVideoTimeHolder.videoPrevFile,
            binding.bottomVideoTimeHolder.videoTogglePlayPause,
            binding.bottomVideoTimeHolder.videoNextFile,
            binding.bottomVideoTimeHolder.videoPlaybackSpeed,
            binding.bottomVideoTimeHolder.videoToggleMute,
            binding.bottomVideoTimeHolder.videoCurrTime,
            binding.bottomVideoTimeHolder.videoSeekbar,
            binding.bottomVideoTimeHolder.videoDuration,
            binding.topShadow,
            binding.videoBottomGradient
        ).forEach { it.animate().alpha(alpha).start() }
    }

    private fun showPlaybackSpeedPicker() {
        val fragment = PlaybackSpeedFragment()
        fragment.show(supportFragmentManager, PlaybackSpeedFragment::class.java.simpleName)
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
            binding.bottomVideoTimeHolder.videoPlaybackSpeed
                .setDrawablesRelativeWithIntrinsicBounds(AppCompatResources.getDrawable(this, drawableId))
        }
        @SuppressLint("SetTextI18n")
        binding.bottomVideoTimeHolder.videoPlaybackSpeed.text = "${DecimalFormat("#.##").format(speed)}x"
        mExoPlayer?.setPlaybackSpeed(speed)
    }

    private fun initTimeHolder() {
        binding.bottomVideoTimeHolder.videoSeekbar.setOnSeekBarChangeListener(this)
        binding.bottomVideoTimeHolder.videoSeekbar.max = mDuration.toInt()
        binding.bottomVideoTimeHolder.videoDuration.text = mDuration.getFormattedDuration()
        binding.bottomVideoTimeHolder.videoCurrTime.text = mCurrTime.getFormattedDuration()
        applyProperHorizontalInsets(binding.bottomVideoTimeHolder.videoTimeHolder)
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

    private fun doSkip(forward: Boolean) {
        val player = mExoPlayer ?: return
        val curr = player.currentPosition
        val target = if (forward) curr + FAST_FORWARD_VIDEO_MS else curr - FAST_FORWARD_VIDEO_MS
        setPosition(target.coerceIn(0L, maxOf(player.duration, 0L)))
    }

    private fun handleEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mTouchDownX = event.rawX
                mTouchDownY = event.rawY
                mTouchDownTime = System.currentTimeMillis()
                mProgressAtDown = mExoPlayer?.currentPosition ?: mCurrTime
            }
            MotionEvent.ACTION_POINTER_DOWN -> mIgnoreCloseDown = true
            MotionEvent.ACTION_MOVE -> handleSwipeMove(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handleSwipeEnd(event)
        }
    }

    private fun handleSwipeMove(event: MotionEvent) {
        val player = mExoPlayer ?: return
        if (mScreenWidth <= 0) {
            return
        }
        val diffX = event.rawX - mTouchDownX
        val diffY = event.rawY - mTouchDownY
        val isHorizontalDrag = abs(diffX) > mDragThreshold && abs(diffX) > abs(diffY)
        val canStartDrag = isHorizontalDrag && binding.videoSurfaceFrame.controller.state.zoom == 1f
        if (!mIsDragged && !canStartDrag) {
            return
        }
        if (!mIsDragged) {
            mIgnoreCloseDown = true
            mIsDragged = true
            stopProgressTimer()
            mSeekThrottler.onDragStart { player.setSeekParameters(SeekParameters.CLOSEST_SYNC) }
            animateSeekControlsAlpha(1f)
        }
        val percent = min(PERCENT_MAX, max(-PERCENT_MAX, ((diffX / mScreenWidth) * PERCENT_MAX).toInt()))
        val skipLength = mDuration * (percent.toDouble() / PERCENT_MAX)
        val newProgress = (mProgressAtDown + skipLength).coerceIn(0.0, player.duration.coerceAtLeast(0L).toDouble())
        throttledDragSeek(newProgress.toLong())
        resetPlayWhenReady()
    }

    private fun handleSwipeEnd(event: MotionEvent) {
        val diffX = mTouchDownX - event.rawX
        val diffY = mTouchDownY - event.rawY
        val duration = System.currentTimeMillis() - mTouchDownTime
        val isCloseDown = config.allowDownGesture &&
            !mIgnoreCloseDown &&
            abs(diffY) > abs(diffX) &&
            diffY < -mCloseDownThreshold &&
            duration < MAX_CLOSE_DOWN_GESTURE_DURATION &&
            binding.videoSurfaceFrame.controller.state.zoom == 1f
        if (isCloseDown) {
            supportFinishAfterTransition()
        }
        mIgnoreCloseDown = false
        if (mIsDragged) {
            if (mIsFullscreen) {
                animateSeekControlsAlpha(0f)
            }
            finishDragSeek(binding.bottomVideoTimeHolder.videoSeekbar.progress.toLong())
        }
    }

    private fun animateSeekControlsAlpha(alpha: Float) {
        arrayOf(
            binding.bottomVideoTimeHolder.videoCurrTime,
            binding.bottomVideoTimeHolder.videoSeekbar,
            binding.bottomVideoTimeHolder.videoDuration
        ).forEach { it.animate().alpha(alpha).start() }
    }

    private fun throttledDragSeek(positionMs: Long) {
        mCurrTime = positionMs
        binding.bottomVideoTimeHolder.videoSeekbar.progress = positionMs.toInt()
        binding.bottomVideoTimeHolder.videoCurrTime.text = positionMs.getFormattedDuration()
        mSeekThrottler.onDragSeek(
            positionMs = positionMs,
            nowMs = System.currentTimeMillis(),
            onSeekNow = { target -> mExoPlayer?.seekTo(target) },
            onScheduleDelayed = { delayMs, action ->
                cancelScheduledSeek()
                val runnable = Runnable { action() }
                mDelayedSeekRunnable = runnable
                mTimerHandler.postDelayed(runnable, delayMs)
            }
        )
    }

    private fun finishDragSeek(finalPositionMs: Long) {
        val player = mExoPlayer
        mSeekThrottler.onDragEnd(
            finalPositionMs = finalPositionMs,
            onCancelScheduled = { cancelScheduledSeek() },
            onSetExactSeek = { player?.setSeekParameters(SeekParameters.EXACT) },
            onSeekExact = { pos -> setPosition(pos) }
        )
        mIsDragged = false
        if (mIsPlaying) {
            player?.playWhenReady = true
            startProgressTimer()
        } else {
            mPlayWhenReadyHandler.removeCallbacksAndMessages(null)
        }
    }

    private fun handleNextFile() {
        Intent().apply {
            putExtra(GO_TO_NEXT_ITEM, true)
            setResult(RESULT_OK, this)
        }
        finish()
    }

    private fun handlePrevFile() {
        Intent().apply {
            putExtra(GO_TO_PREV_ITEM, true)
            setResult(RESULT_OK, this)
        }
        finish()
    }

    private fun resetPlayWhenReady() {
        mExoPlayer?.playWhenReady = false
        mPlayWhenReadyHandler.removeCallbacksAndMessages(null)
        mPlayWhenReadyHandler.postDelayed({
            if (mIsPlaying && !mIsDragged) {
                mExoPlayer?.playWhenReady = true
            }
        }, PLAY_WHEN_READY_DRAG_DELAY)
    }

    private fun releaseExoPlayer() {
        SharedExoPlayerHolder.release(this)
        mExoPlayer = null
    }

    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
        if (mExoPlayer != null && fromUser) {
            throttledDragSeek(progress.toLong())
            resetPlayWhenReady()
        }
    }

    override fun onStartTrackingTouch(seekBar: SeekBar?) {
        val player = mExoPlayer ?: return
        mIsDragged = true
        stopProgressTimer()
        mSeekThrottler.onDragStart { player.setSeekParameters(SeekParameters.CLOSEST_SYNC) }
    }

    override fun onStopTrackingTouch(seekBar: SeekBar?) {
        if (mExoPlayer == null) {
            mIsDragged = false
            return
        }
        finishDragSeek((seekBar?.progress ?: mCurrTime.toInt()).toLong())
    }
}
