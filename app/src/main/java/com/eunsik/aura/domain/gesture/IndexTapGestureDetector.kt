package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import kotlin.math.hypot

/**
 * 검지 손가락 "톡 탭" 제스처 감지기.
 *
 * 핀치(엄지+검지 거리)가 아니라 검지 한 손가락의 구부림(curl) 동작을 감지한다.
 * - 검지 끝(landmark 8)과 검지 MCP(landmark 5) 사이 정규화 거리를 추적
 * - 손 크기에 무관하게 판정하기 위해 MCP(5)↔손목(0) 거리로 나눈 비율을 사용
 * - 비율이 curlThreshold 아래로 내려가면 "구부림(curl)" 상태
 * - curl 상태에서 다시 extendThreshold 위로 올라오면 탭 한 번 발생
 * - debounce로 연타 방지
 */
class IndexTapGestureDetector(
    private val curlThreshold: Float = 0.55f,
    private val extendThreshold: Float = 0.72f,
    private val debounceMs: Long = 400L
) {
    private var wasCurled: Boolean = false
    private var lastTapTimeMs: Long = 0L
    private var lastIndexTip: FingerPoint? = null

    data class TapResult(
        val isCurled: Boolean,
        val isTapTriggered: Boolean,
        val smoothedIndexTip: FingerPoint
    )

    fun process(
        points: List<FingerPoint>,
        currentTimeMs: Long
    ): TapResult {
        val wrist = points[0]
        val indexMcp = points[5]
        val indexTip = points[8]

        val smoothed = smoothPoint(indexTip)

        val tipToMcp = hypot(indexTip.x - indexMcp.x, indexTip.y - indexMcp.y)
        val mcpToWrist = hypot(indexMcp.x - wrist.x, indexMcp.y - wrist.y)
            .coerceAtLeast(0.01f)
        val curlRatio = tipToMcp / mcpToWrist

        val isCurled = when {
            wasCurled -> curlRatio <= extendThreshold
            else -> curlRatio <= curlThreshold
        }

        var tapTriggered = false
        if (wasCurled && !isCurled) {
            val debouncePassed = (currentTimeMs - lastTapTimeMs) >= debounceMs
            if (debouncePassed) {
                tapTriggered = true
                lastTapTimeMs = currentTimeMs
            }
        }
        wasCurled = isCurled

        return TapResult(
            isCurled = isCurled,
            isTapTriggered = tapTriggered,
            smoothedIndexTip = smoothed
        )
    }

    private fun smoothPoint(input: FingerPoint): FingerPoint {
        val prev = lastIndexTip ?: return input.also { lastIndexTip = it }
        val alpha = 0.35f
        val output = FingerPoint(
            x = prev.x + alpha * (input.x - prev.x),
            y = prev.y + alpha * (input.y - prev.y)
        )
        lastIndexTip = output
        return output
    }
}
