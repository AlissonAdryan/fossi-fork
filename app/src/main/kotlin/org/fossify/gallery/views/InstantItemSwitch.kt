package org.fossify.gallery.views

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs
import org.fossify.gallery.helpers.CLICK_MAX_DISTANCE
import org.fossify.gallery.helpers.CLICK_MAX_DURATION
import org.fossify.gallery.helpers.DRAG_THRESHOLD

// handle only one finger clicks, pass other events to the parent view and ignore it when received again
class InstantItemSwitch(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private var mTouchDownTime = 0L
    private var mTouchDownX = 0f
    private var mTouchDownY = 0f
    private var passTouches = false
    private val dragThreshold = DRAG_THRESHOLD * context.resources.displayMetrics.density

    var parentView: ViewGroup? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (passTouches) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                passTouches = false
            }
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (passTouches) {
            return false
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mTouchDownX = event.rawX
                mTouchDownY = event.rawY
                mTouchDownTime = System.currentTimeMillis()
            }

            MotionEvent.ACTION_UP -> {
                val diffX = mTouchDownX - event.rawX
                val diffY = mTouchDownY - event.rawY
                val isShort = System.currentTimeMillis() - mTouchDownTime < CLICK_MAX_DURATION
                if (abs(diffX) < CLICK_MAX_DISTANCE && abs(diffY) < CLICK_MAX_DISTANCE && isShort) {
                    performClick()
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val diffX = mTouchDownX - event.rawX
                val diffY = mTouchDownY - event.rawY
                if (abs(diffX) > dragThreshold || abs(diffY) > dragThreshold) {
                    event.action = MotionEvent.ACTION_DOWN
                    event.setLocation(event.rawX, event.rawY)
                    parentView?.dispatchTouchEvent(event)
                    passTouches = true
                    parentView?.dispatchTouchEvent(event)
                    return false
                }
            }
        }
        return true
    }
}
