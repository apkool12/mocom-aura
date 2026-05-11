package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 검지를 편 채로 위/아래 이동하면 스크롤로 판정한다.
 *
 * 조건:
 * 1. 검지가 펴져 있어야 한다 (curlRatio > extendedThreshold)
 * 2. 연속 N 프레임 이상 같은 방향으로 y 이동량 누적이 threshold 초과
 * 3. 수평 이동보다 수직 이동이 지배적 (|dy| > |dx| * 1.3)
 *
 * 결과: 스크롤 방향(UP/DOWN)과 크기(정규화 거리)를 반환.
 */
class ScrollGestureDetector(
    private val extendedThreshold: Float = 0.72f,
    private val scrollTriggerDistance: Float = 0.06f,
    private val cooldownMs: Long = 350L
) {
    enum class ScrollDirection { NONE, UP, DOWN }

    data class ScrollResult(
        val direction: ScrollDirection,
        val distance: Float = 0f
    )

    private var anchorY: Float? = null
    private var anchorX: Float? = null
    private var accumulatedDy: Float = 0f
    private var lastScrollTimeMs: Long = 0L
    private var tracking: Boolean = false

    fun process(
        points: List<FingerPoint>,
        currentTimeMs: Long
    ): ScrollResult {
        val wrist = points[0]
        val indexMcp = points[5]
        val indexTip = points[8]

        val tipToMcp = hypot(indexTip.x - indexMcp.x, indexTip.y - indexMcp.y)
        val mcpToWrist = hypot(indexMcp.x - wrist.x, indexMcp.y - wrist.y)
            .coerceAtLeast(0.01f)
        val curlRatio = tipToMcp / mcpToWrist

        val isExtended = curlRatio > extendedThreshold

        if (!isExtended) {
            reset()
            return ScrollResult(ScrollDirection.NONE)
        }

        val tipX = indexTip.x
        val tipY = indexTip.y

        if (!tracking) {
            anchorX = tipX
            anchorY = tipY
            accumulatedDy = 0f
            tracking = true
            return ScrollResult(ScrollDirection.NONE)
        }

        val ay = anchorY ?: tipY
        val ax = anchorX ?: tipX
        val dy = tipY - ay
        val dx = tipX - ax

        if (abs(dy) < abs(dx) * 1.3f) {
            anchorY = tipY
            anchorX = tipX
            accumulatedDy = 0f
            return ScrollResult(ScrollDirection.NONE)
        }

        accumulatedDy = dy

        if (abs(accumulatedDy) >= scrollTriggerDistance) {
            if ((currentTimeMs - lastScrollTimeMs) < cooldownMs) {
                anchorY = tipY
                anchorX = tipX
                accumulatedDy = 0f
                return ScrollResult(ScrollDirection.NONE)
            }

            val direction = if (accumulatedDy > 0) ScrollDirection.DOWN else ScrollDirection.UP
            val distance = abs(accumulatedDy)
            lastScrollTimeMs = currentTimeMs

            anchorY = tipY
            anchorX = tipX
            accumulatedDy = 0f

            return ScrollResult(direction, distance)
        }

        return ScrollResult(ScrollDirection.NONE)
    }

    private fun reset() {
        anchorY = null
        anchorX = null
        accumulatedDy = 0f
        tracking = false
    }
}
