package org.fossify.gallery.views

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.fossify.gallery.R
import org.fossify.gallery.extensions.audioManager
import org.fossify.gallery.helpers.DRAG_THRESHOLD
import kotlin.math.abs
import kotlin.math.max

// allow horizontal swipes through the view, else it can cause glitches at zoomed in images
@Suppress("TooManyFunctions")
class MediaSideScroll(context: Context, attrs: AttributeSet) : View(context, attrs) {
    companion object {
        private const val SLIDE_INFO_FADE_DELAY = 1000L
        private const val MAX_PERCENT = 100
        private const val SCROLL_SPEED = 3
        private const val MAX_BRIGHTNESS = 255
        private const val DEFAULT_BRIGHTNESS = 70
    }

    private var mTouchDownX = 0f
    private var mTouchDownY = 0f
    private var mTouchDownValue = 0
    private var mCurrentValue = 0
    private var mShownPercent = -1
    private var mLastTouchY = 0f
    private var mIsBrightnessScroll = false
    private var mPassTouches = false
    private val dragThreshold = DRAG_THRESHOLD * context.resources.displayMetrics.density

    private var mSlideInfoText = ""
    internal var onVerticalScroll: (() -> Unit)? = null
    private var mParentView: ViewGroup? = null
    private var activity: Activity? = null
    private var doubleTap: ((Float, Float) -> Unit)? = null
    private var slideInfoView: TextView? = null
    private var singleTap: ((Float, Float) -> Unit)? = null

    private val maxVolume by lazy {
        max(context.audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 1)
    }

    private val fadeOutSlideInfo = Runnable {
        slideInfoView?.animate()?.alpha(0f)
    }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            singleTap?.invoke(e.rawX, e.rawY)
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            doubleTap?.invoke(e.rawX, e.rawY)
            return true
        }
    })

    fun initialize(
        activity: Activity,
        slideInfoView: TextView,
        isBrightness: Boolean,
        parentView: ViewGroup?,
        singleTap: (x: Float, y: Float) -> Unit,
        doubleTap: ((x: Float, y: Float) -> Unit)? = null
    ) {
        this.activity = activity
        this.slideInfoView = slideInfoView
        this.singleTap = singleTap
        this.doubleTap = doubleTap
        mParentView = parentView
        mIsBrightnessScroll = isBrightness
        mSlideInfoText = activity.getString(if (isBrightness) R.string.brightness else R.string.volume)
    }

    override fun onDetachedFromWindow() {
        if (removeCallbacks(fadeOutSlideInfo)) {
            slideInfoView?.animate()?.cancel()
            slideInfoView?.alpha = 0f
        }
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (mPassTouches) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                mPassTouches = false
            }
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (mPassTouches || activity == null) {
            return false
        }

        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mTouchDownX = event.rawX
                mTouchDownY = event.rawY
                mLastTouchY = event.rawY
                mCurrentValue = if (mIsBrightnessScroll) getCurrentBrightness() else getCurrentVolume()
                mTouchDownValue = mCurrentValue
                // the info view is shared by the volume and the brightness, its text might have changed
                mShownPercent = -1
            }

            MotionEvent.ACTION_MOVE -> return handleMove(event)
        }
        return true
    }

    private fun handleMove(event: MotionEvent): Boolean {
        val diffX = mTouchDownX - event.rawX
        val diffY = mTouchDownY - event.rawY

        if (abs(diffY) > dragThreshold && abs(diffY) > abs(diffX)) {
            onVerticalScroll?.invoke()
            val scrolledPercent = (diffY / max(height, 1) * MAX_PERCENT).toInt() * SCROLL_SPEED
            val percent = scrolledPercent.coerceIn(-MAX_PERCENT, MAX_PERCENT)
            val isReturning = (percent == MAX_PERCENT && event.rawY > mLastTouchY) ||
                (percent == -MAX_PERCENT && event.rawY < mLastTouchY)
            if (isReturning) {
                mTouchDownY = event.rawY
                mTouchDownValue = mCurrentValue
            }

            if (mIsBrightnessScroll) {
                brightnessPercentChanged(percent)
            } else {
                volumePercentChanged(percent)
            }
        } else if (abs(diffX) > dragThreshold || abs(diffY) > dragThreshold) {
            passTouchToParent(event)
            return false
        }

        mLastTouchY = event.rawY
        return true
    }

    private fun passTouchToParent(event: MotionEvent) {
        event.action = MotionEvent.ACTION_DOWN
        event.setLocation(event.rawX, event.rawY)
        mParentView?.dispatchTouchEvent(event)
        mPassTouches = true
        mParentView?.dispatchTouchEvent(event)
    }

    private fun getCurrentVolume() = context.audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun getCurrentBrightness(): Int {
        // the brightness might have been already changed at some other image or video
        val windowBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
        if (windowBrightness >= 0f) {
            return (windowBrightness * MAX_BRIGHTNESS).toInt()
        }

        return Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, DEFAULT_BRIGHTNESS)
    }

    private fun volumePercentChanged(percent: Int) {
        val addPoints = ((percent / MAX_PERCENT.toFloat()) * maxVolume).toInt()
        val newVolume = (mTouchDownValue + addPoints).coerceIn(0, maxVolume)
        // there are just a few volume steps, but moving the finger triggers this at every frame
        if (newVolume != mCurrentValue) {
            mCurrentValue = newVolume
            context.audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVolume, 0)
        }

        showValue(newVolume * MAX_PERCENT / maxVolume)
    }

    private fun brightnessPercentChanged(percent: Int) {
        val addPoints = MAX_BRIGHTNESS * percent / MAX_PERCENT
        val newBrightness = (mTouchDownValue + addPoints).coerceIn(0, MAX_BRIGHTNESS)
        val absolutePercent = newBrightness * MAX_PERCENT / MAX_BRIGHTNESS
        mCurrentValue = newBrightness

        val window = activity?.window ?: return
        val attributes = window.attributes
        val screenBrightness = absolutePercent / MAX_PERCENT.toFloat()
        if (attributes.screenBrightness != screenBrightness) {
            attributes.screenBrightness = screenBrightness
            window.attributes = attributes
        }

        showValue(absolutePercent)
    }

    private fun showValue(percent: Int) {
        val infoView = slideInfoView ?: return
        if (percent != mShownPercent) {
            mShownPercent = percent
            infoView.text = "$mSlideInfoText:\n$percent%"
        }

        infoView.animate().cancel()
        infoView.alpha = 1f
        removeCallbacks(fadeOutSlideInfo)
        postDelayed(fadeOutSlideInfo, SLIDE_INFO_FADE_DELAY)
    }
}
