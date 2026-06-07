package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import kotlin.math.hypot

/**
 * 검지 손가락 "톡 탭" 제스처 감지기.
 *
 * 검지 한 손가락의 구부림(curl) 동작을 감지한다.
 * - 검지 끝(landmark 8)과 검지 MCP(landmark 5) 사이 정규화 거리를 추적
 * - 손 크기에 무관하게 판정하기 위해 MCP(5)↔손목(0) 거리로 나눈 비율을 사용
 * - 비율이 curlThreshold 아래로 내려가면 "구부림(curl)" 상태
 * - curl 상태가 충분히 유지되고 손 이동이 작을 때만 release 시 탭 한 번 발생
 * - debounce로 연타 방지
 */
class IndexTapGestureDetector(
    private val curlThreshold: Float = 0.50f,
    private val extendThreshold: Float = 0.78f,
    private val debounceMs: Long = 550L,
    /** 110ms: 짧은 curl도 탭 인정↑ — 미탭↓(정확도), flick(120ms 테스트)는 여전히 차단 */
    private val minCurlHoldMs: Long = 110L,
    /** 0.039: curl 유지 중 자연스러운 MCP tremor 허용↑ — 미탭↓(정확도) */
    private val maxAnchorMove: Float = 0.039f,
    private val supportingFingerExtendThreshold: Float = 0.62f
) {
    private var wasCurled: Boolean = false
    private var lastTapTimeMs: Long = 0L
    private var lastExtendedIndexTip: FingerPoint? = null
    private var activeTapAnchor: FingerPoint? = null
    private var activeMcpAnchor: FingerPoint? = null
    private var curlStartedAtMs: Long = 0L
    private var tapInvalidated: Boolean = false

    data class TapResult(
        val isCurled: Boolean,
        val isTapTriggered: Boolean,
        val indexTip: FingerPoint,
        val cursorTip: FingerPoint
    )

    fun process(
        points: List<FingerPoint>,
        currentTimeMs: Long
    ): TapResult {
        val wrist = points[0]
        val indexMcp = points[5]
        val indexTip = points[8]

        val tipToMcp = hypot(indexTip.x - indexMcp.x, indexTip.y - indexMcp.y)
        val mcpToWrist = hypot(indexMcp.x - wrist.x, indexMcp.y - wrist.y)
            .coerceAtLeast(0.01f)
        val curlRatio = tipToMcp / mcpToWrist
        val supportingFingersExtended = areSupportingFingersExtended(points, mcpToWrist)

        val isCurled = when {
            wasCurled -> curlRatio <= extendThreshold
            else -> curlRatio <= curlThreshold
        }

        if (!wasCurled && isCurled) {
            activeTapAnchor = lastExtendedIndexTip ?: indexTip
            activeMcpAnchor = indexMcp
            curlStartedAtMs = currentTimeMs
            tapInvalidated = !supportingFingersExtended
        }

        if (wasCurled && isCurled) {
            val anchorMove = activeMcpAnchor?.let { distance(indexMcp, it) } ?: 0f
            if (anchorMove > maxAnchorMove) {
                tapInvalidated = true
            }
        }

        var tapTriggered = false
        if (wasCurled && !isCurled) {
            val holdPassed = (currentTimeMs - curlStartedAtMs) >= minCurlHoldMs
            val debouncePassed = (currentTimeMs - lastTapTimeMs) >= debounceMs
            if (holdPassed && debouncePassed && !tapInvalidated && supportingFingersExtended) {
                tapTriggered = true
                lastTapTimeMs = currentTimeMs
            }
        }
        val cursorTip = if (isCurled || tapTriggered) {
            activeTapAnchor ?: indexTip
        } else {
            indexTip
        }

        if (!isCurled) {
            lastExtendedIndexTip = indexTip
            activeTapAnchor = null
            activeMcpAnchor = null
            curlStartedAtMs = 0L
            tapInvalidated = false
        }
        wasCurled = isCurled

        return TapResult(
            isCurled = isCurled,
            isTapTriggered = tapTriggered,
            indexTip = indexTip,
            cursorTip = cursorTip
        )
    }

    private fun areSupportingFingersExtended(points: List<FingerPoint>, palmScale: Float): Boolean {
        return fingerExtensionRatio(points, mcpIndex = 9, tipIndex = 12, palmScale) >= supportingFingerExtendThreshold &&
            fingerExtensionRatio(points, mcpIndex = 13, tipIndex = 16, palmScale) >= supportingFingerExtendThreshold
    }

    private fun fingerExtensionRatio(
        points: List<FingerPoint>,
        mcpIndex: Int,
        tipIndex: Int,
        palmScale: Float
    ): Float {
        return distance(points[mcpIndex], points[tipIndex]) / palmScale
    }

    private fun distance(a: FingerPoint, b: FingerPoint): Float {
        return hypot(a.x - b.x, a.y - b.y)
    }
}
