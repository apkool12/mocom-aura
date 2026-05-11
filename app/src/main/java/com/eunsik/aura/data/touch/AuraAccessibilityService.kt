package com.eunsik.aura.data.touch

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class AuraAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        activeService = this
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onDestroy() {
        if (activeService === this) {
            activeService = null
        }
        super.onDestroy()
    }

    fun tap(xPx: Float, yPx: Float): Boolean {
        val path = Path().apply { moveTo(xPx, yPx) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun swipe(
        startXPx: Float, startYPx: Float,
        endXPx: Float, endYPx: Float,
        durationMs: Long = SWIPE_DURATION_MS
    ): Boolean {
        val path = Path().apply {
            moveTo(startXPx, startYPx)
            lineTo(endXPx, endYPx)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        private const val TAP_DURATION_MS = 60L
        private const val SWIPE_DURATION_MS = 300L

        @Volatile
        private var activeService: AuraAccessibilityService? = null

        fun current(): AuraAccessibilityService? = activeService

        fun isRunning(): Boolean = activeService != null
    }
}
