package com.eunsik.aura.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.view.Choreographer
import android.view.View
import android.view.WindowManager
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology

/**
 * WindowManager TYPE_APPLICATION_OVERLAY 위에 그려지는 커서 뷰.
 *
 * Choreographer 기반 60fps lerp 루프로 MediaPipe ~30fps 이산 업데이트를 보간한다.
 *
 * ## 비주얼 상태
 * - **normal**   : 흰 원 + 검정 링
 * - **pinch**    : 흰 원 + 얇은 cyan 링 (핀치만, 아직 이동 없음)
 * - **scroll**   : 큰 흰 원 + 두꺼운 cyan 링 (실제 스크롤 중)
 * - **click**    : 더 큰 흰 원 + 흰 링 (탭 플래시)
 */
class AuraCursorOverlayView(context: Context) : View(context) {

    private var targetX: Float = 0.5f
    private var targetY: Float = 0.5f
    private var dispX: Float = 0.5f
    private var dispY: Float = 0.5f

    private var isVisible: Boolean = false
    private var isClickFlash: Boolean = false
    private var isPinchActive: Boolean = false
    private var isScrollActive: Boolean = false
    private var isClickPinchActive: Boolean = false
    private var lerpRunning: Boolean = false
    private var debugHandPoints: List<FingerPoint> = emptyList()

    private val choreographer: Choreographer = Choreographer.getInstance()

    private inner class LerpFrameCallback : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dx = targetX - dispX
            val dy = targetY - dispY
            if (kotlin.math.hypot(dx, dy) > SETTLE_THRESHOLD) {
                val alpha = if (isPinchActive) LERP_ALPHA_PINCH else LERP_ALPHA
                dispX += dx * alpha
                dispY += dy * alpha
                invalidate()
                choreographer.postFrameCallback(this)
            } else {
                dispX = targetX
                dispY = targetY
                lerpRunning = false
                invalidate()
            }
        }
    }

    private val lerpCallback = LerpFrameCallback()

    // ── Paint 오브젝트 ─────────────────────────────────────────────────────

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xC7FFFFFF.toInt()
    }

    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xF2FFFFFF.toInt()
    }

    /** normal 링: 검정 반투명 */
    private val normalRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = 0x66000000
    }

    /** pinch 링: 얇은 cyan — "스크롤 준비" 표시 */
    private val pinchRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = 0xCC00BCD4.toInt()
    }

    /** scroll 링: 두꺼운 cyan — "스크롤 중" 표시 */
    private val scrollRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 9f
        color = 0xFF00BCD4.toInt()
    }

    private val handLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = 0x9900BCD4.toInt()
    }

    private val handPointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xCCFFFFFF.toInt()
    }

    private val handTipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFD54F.toInt()
    }

    private val handClickPinchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFF44336.toInt()
    }

    private val handScrollPinchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF4CAF50.toInt()
    }

    fun createLayoutParams(): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
    }

    /**
     * MediaPipe 결과 수신 — 목표 좌표/상태 업데이트.
     * Choreographer lerp 루프가 60fps로 실제 화면 반영을 담당한다.
     *
     * **주의**: 이 메서드는 MediaPipe 인퍼런스 스레드에서 호출되므로
     * View 드로잉에는 반드시 postInvalidate() 를 사용한다.
     */
    fun updateCursor(
        x: Float,
        y: Float,
        visible: Boolean,
        clickFlash: Boolean,
        pinchActive: Boolean = false,
        scrollActive: Boolean = false,
        clickPinchActive: Boolean = false
    ) {
        val nextX = x.coerceIn(0f, 1f)
        val nextY = y.coerceIn(0f, 1f)
        val stateChanged = visible != isVisible
            || clickFlash != isClickFlash
            || pinchActive != isPinchActive
            || scrollActive != isScrollActive
            || clickPinchActive != isClickPinchActive
        val targetUnchanged =
            kotlin.math.hypot(nextX - targetX, nextY - targetY) <= SETTLE_THRESHOLD
        val settled =
            kotlin.math.hypot(targetX - dispX, targetY - dispY) <= SETTLE_THRESHOLD && !lerpRunning
        if (visible && !stateChanged && targetUnchanged && settled) return

        targetX       = nextX
        targetY       = nextY
        isVisible     = visible
        isClickFlash  = clickFlash
        isPinchActive = pinchActive
        isScrollActive = scrollActive
        isClickPinchActive = clickPinchActive
        if (!visible) debugHandPoints = emptyList()

        if (!visible) {
            if (lerpRunning) {
                choreographer.removeFrameCallback(lerpCallback)
                lerpRunning = false
            }
            if (stateChanged) postInvalidate()
            return
        }
        if (!lerpRunning && kotlin.math.hypot(targetX - dispX, targetY - dispY) > SETTLE_THRESHOLD) {
            lerpRunning = true
            choreographer.postFrameCallback(lerpCallback)
        }
        if (stateChanged) postInvalidate()
    }

    fun updateHandDebug(points: List<FingerPoint>) {
        debugHandPoints = if (points.size >= HandLandmarkTopology.LANDMARK_COUNT) {
            points.take(HandLandmarkTopology.LANDMARK_COUNT)
        } else {
            emptyList()
        }
        if (isVisible) postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isVisible) return

        val px = dispX * width
        val py = dispY * height
        drawHandDebug(canvas)

        when {
            isClickFlash -> {
                canvas.drawCircle(px, py, FLASH_RADIUS, flashPaint)
                canvas.drawCircle(px, py, FLASH_RADIUS + 18f, normalRingPaint)
            }
            isScrollActive -> {
                // 두꺼운 cyan 링 + 약간 큰 원
                canvas.drawCircle(px, py, SCROLL_RADIUS, fillPaint)
                canvas.drawCircle(px, py, SCROLL_RADIUS + 20f, scrollRingPaint)
            }
            isPinchActive -> {
                // 얇은 cyan 링: "스크롤 준비" 시각 힌트
                canvas.drawCircle(px, py, NORMAL_RADIUS, fillPaint)
                canvas.drawCircle(px, py, NORMAL_RADIUS + 16f, pinchRingPaint)
            }
            else -> {
                canvas.drawCircle(px, py, NORMAL_RADIUS, fillPaint)
                canvas.drawCircle(px, py, NORMAL_RADIUS + 16f, normalRingPaint)
            }
        }
    }

    private fun drawHandDebug(canvas: Canvas) {
        val points = debugHandPoints
        if (points.size < HandLandmarkTopology.LANDMARK_COUNT) return

        for ((from, to) in HandLandmarkTopology.CONNECTIONS) {
            val a = points[from]
            val b = points[to]
            canvas.drawLine(a.x * width, a.y * height, b.x * width, b.y * height, handLinePaint)
        }

        val isScrollPinch = isPinchActive || isScrollActive
        val isClickPinch = isClickPinchActive || isClickFlash

        for (i in points.indices) {
            val point = points[i]
            val isTip = i == 4 || i == 8 || i == 12
            if (isTip) {
                val paint = when {
                    isScrollPinch && (i == 8 || i == 12) -> handScrollPinchPaint
                    isClickPinch && (i == 4 || i == 8) -> handClickPinchPaint
                    else -> handTipPaint
                }
                canvas.drawCircle(point.x * width, point.y * height, 7f, paint)
            } else {
                canvas.drawCircle(point.x * width, point.y * height, 5f, handPointPaint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        choreographer.removeFrameCallback(lerpCallback)
        lerpRunning = false
    }

    private companion object {
        const val LERP_ALPHA       = 0.6f
        /** 핀치 중 목표 고정 시 Compose [CURSOR_LERP_ALPHA_PINCH]와 동일 — step↓ */
        const val LERP_ALPHA_PINCH = 0.35f
        const val SETTLE_THRESHOLD = 0.0004f
        const val NORMAL_RADIUS    = 36f
        const val SCROLL_RADIUS    = 44f
        const val FLASH_RADIUS     = 50f
    }
}
