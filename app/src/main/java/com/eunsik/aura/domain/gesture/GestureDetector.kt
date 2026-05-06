package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.config.GestureConfig
import com.eunsik.aura.domain.model.FingerPoint
import kotlin.math.hypot

/**
 * 핀치 기반 클릭 판단 클래스.
 * - 히스테리시스(진입/이탈 임계값 분리)
 * - 좌표 안정성 확인 후 클릭 허용
 * - 0.5초 유지 시 click 발생
 * - debounce로 연속 클릭 방지
 */
class GestureDetector(
    private val config: GestureConfig = GestureConfig()
) {
    private var pinchStartTimeMs: Long? = null
    private var lastClickTimeMs: Long = 0L
    private var wasPinching: Boolean = false
    private var lastIndexTip: FingerPoint? = null
    private var moveEma: Float = 0f

    data class GestureResult(
        val isPinching: Boolean,
        val isClickTriggered: Boolean,
        val smoothedIndexTip: FingerPoint
    )

    fun process(
        thumbTip: FingerPoint,
        indexFingerTip: FingerPoint,
        currentTimeMs: Long
    ): GestureResult {
        val distance = hypot(
            thumbTip.x - indexFingerTip.x,
            thumbTip.y - indexFingerTip.y
        )

        val isPinching = when {
            wasPinching -> distance <= config.pinchExitThreshold
            else -> distance <= config.pinchEnterThreshold
        }

        val smoothed = smoothPoint(indexFingerTip)
        val movement = lastIndexTip?.let { prev ->
            hypot(smoothed.x - prev.x, smoothed.y - prev.y)
        } ?: 0f
        moveEma = moveEma * 0.75f + movement * 0.25f
        lastIndexTip = smoothed
        wasPinching = isPinching

        if (!isPinching) {
            pinchStartTimeMs = null
            return GestureResult(
                isPinching = false,
                isClickTriggered = false,
                smoothedIndexTip = smoothed
            )
        }

        val start = pinchStartTimeMs ?: currentTimeMs.also { pinchStartTimeMs = it }
        val holdReached = (currentTimeMs - start) >= config.holdDurationMs
        val debouncePassed = (currentTimeMs - lastClickTimeMs) >= config.debounceMs
        val stableEnough = moveEma <= config.stableMoveThreshold

        val click = holdReached && debouncePassed && stableEnough
        if (click) {
            lastClickTimeMs = currentTimeMs
            // 클릭이 발생하면 바로 재클릭되지 않도록 다시 홀드 시작점을 초기화한다.
            pinchStartTimeMs = currentTimeMs
        }

        return GestureResult(
            isPinching = true,
            isClickTriggered = click,
            smoothedIndexTip = smoothed
        )
    }

    private fun smoothPoint(input: FingerPoint): FingerPoint {
        val prev = lastIndexTip ?: return input
        val alpha = 0.35f
        return FingerPoint(
            x = prev.x + alpha * (input.x - prev.x),
            y = prev.y + alpha * (input.y - prev.y)
        )
    }
}
