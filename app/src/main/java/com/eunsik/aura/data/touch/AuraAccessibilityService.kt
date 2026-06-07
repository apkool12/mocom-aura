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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 전경 앱 패키지 추적 (자주 쓰는 앱 화이트리스트 게이팅에 사용).
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank()) {
                foregroundPackage = pkg
            }
        }
    }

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

    /**
     * 화면 상에서 ([fromXPx],[fromYPx]) → ([fromXPx]+[dxPx], [fromYPx]+[dyPx]) 스와이프를 주입한다.
     * RecyclerView/ScrollView 는 손가락 방향과 같은 방향으로 스크롤된다(content follows finger).
     */
    fun scroll(fromXPx: Float, fromYPx: Float, dxPx: Float, dyPx: Float): Boolean {
        val path = Path().apply {
            moveTo(fromXPx, fromYPx)
            lineTo(fromXPx + dxPx, fromYPx + dyPx)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, SCROLL_DURATION_MS))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /** 시스템 전역 동작(뒤로가기/홈/최근앱/알림/빠른설정 등)을 수행한다. */
    fun performGlobal(action: Int): Boolean = runCatching { performGlobalAction(action) }.getOrDefault(false)

    companion object {
        private const val TAP_DURATION_MS    = 60L
        private const val SCROLL_DURATION_MS = 80L

        @Volatile
        private var activeService: AuraAccessibilityService? = null

        @Volatile
        private var foregroundPackage: String? = null

        fun current(): AuraAccessibilityService? = activeService

        fun isRunning(): Boolean = activeService != null

        /** 현재 전경 앱 패키지명 (없으면 null). */
        fun currentForegroundPackage(): String? = foregroundPackage
    }
}
