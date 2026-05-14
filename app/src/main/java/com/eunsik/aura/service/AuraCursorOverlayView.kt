package com.eunsik.aura.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.util.DisplayMetrics
import android.view.View
import android.view.WindowManager
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks

/**
 * WindowManager TYPE_APPLICATION_OVERLAY 위에 그려지는 커서 뷰.
 * Compose를 사용할 수 없는 오버레이 서비스에서 View 기반으로 렌더링합니다.
 *
 * 현재 Compose AuraCursorOverlay와 동일한 디자인:
 *  - 흰색 원 (핑거 위치)
 *  - 검정 아웃라인 링
 *  - 클릭 시 플래시 효과
 */
class AuraCursorOverlayView(context: Context) : View(context) {

    // normalized 0..1 좌표
    private var normalizedX: Float = 0.5f
    private var normalizedY: Float = 0.5f
    private var isVisible: Boolean = false
    private var isClickFlash: Boolean = false
    private var currentLandmarks: HandLandmarks? = null

    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xC7FFFFFF.toInt() // white 78% alpha
        style = Paint.Style.FILL
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x66000000 // black 40% alpha
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt() // white 95% alpha
        style = Paint.Style.FILL
    }

    private val skeletonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x8000FFFF.toInt() // cyan 50% alpha
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFFFFF.toInt() // white 80% alpha
        style = Paint.Style.FILL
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

    fun updateCursor(x: Float, y: Float, visible: Boolean, clickFlash: Boolean, landmarks: HandLandmarks? = null) {
        this.normalizedX = x.coerceIn(0f, 1f)
        this.normalizedY = y.coerceIn(0f, 1f)
        this.isVisible = visible
        this.isClickFlash = clickFlash
        this.currentLandmarks = landmarks
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isVisible) return

        drawSkeleton(canvas)

        val px = normalizedX * width
        val py = normalizedY * height
        val radius = if (isClickFlash) 48f else 36f
        val ringRadius = radius + 16f

        val paint = if (isClickFlash) flashPaint else cursorPaint
        canvas.drawCircle(px, py, radius, paint)
        canvas.drawCircle(px, py, ringRadius, ringPaint)
    }

    private fun drawSkeleton(canvas: Canvas) {
        val lm = currentLandmarks ?: return
        if (!lm.isHandDetected || lm.points.size < HandLandmarkTopology.LANDMARK_COUNT) return

        val w = width.toFloat()
        val h = height.toFloat()

        // 랜드마크 포인트 그리기 (단순화된 연결선 포함)
        HandLandmarkTopology.connections.forEach { (from, to) ->
            val p1 = lm.points[from]
            val p2 = lm.points[to]
            canvas.drawLine(p1.x * w, p1.y * h, p2.x * w, p2.y * h, skeletonPaint)
        }

        lm.points.forEach { p ->
            canvas.drawCircle(p.x * w, p.y * h, 6f, pointPaint)
        }
    }
}
