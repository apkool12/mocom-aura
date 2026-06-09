package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks

/**
 * 엄지(4) + 검지(8) 핀치로 탭을 감지한다.
 *
 * ## 원리
 * - 엄지 끝(4)과 검지 끝(8) 사이 거리를 손 크기(손목↔검지MCP)로 정규화.
 * - normDist < pinchThreshold → "핀치(Pinch)" 상태
 * - 핀치가 minHoldMs 이상 유지된 후 해제되면 → 탭 1회 발생
 * - debounce로 연타 방지
 * - 커서 위치는 검지 끝(8) 기준 (핀치 중 움직임 최소화를 위해 진입 시 좌표를 고정)
 */
class ThumbIndexPinchTapDetector(
    /** 핀치 진입 임계값: normDist < this → 핀치 시작 */
    private val pinchThreshold: Float = 0.42f,
    /**
     * 히스테리시스: normDist > this → 핀치 해제.
     * 0.70은 손가락을 "확실히" 떼어야만 탭이 등록되어 빠른 탭이 자주 누락됐다.
     * 0.58로 낮춰 손가락이 살짝만 벌어져도 탭이 잡히도록 신뢰성을 높인다(진입 0.42과 0.16 여유 유지).
     */
    private val releaseThreshold: Float = 0.58f,
    /** 핀치 유지 최소 시간 (너무 짧은 접촉은 무시) */
    private val minHoldMs: Long = 60L,
    /** 연타 방지 (너무 길면 정상 연타가 씹힘) */
    private val debounceMs: Long = 350L
) {
    private var wasPinched = false
    private var pinchStartMs = 0L
    private var lastTapMs = 0L
    private var releaseFrameCount = 0
    private var releaseStartedMs = 0L
    private var openDistanceEma: Float? = null

    data class PinchTapResult(
        val isPinched: Boolean,
        val isTapTriggered: Boolean,
        val cursorPoint: FingerPoint   // 항상 실시간 검지 끝 좌표를 반환하여 정지 기능 방지
    )

    fun process(
        points: List<FingerPoint>,
        nowMs: Long,
        logicalWidth: Int = 0,
        logicalHeight: Int = 0,
        geometry: HandGeometry? = null
    ): PinchTapResult {
        if (points.size < 21) {
            return PinchTapResult(isPinched = false, isTapTriggered = false, cursorPoint = FingerPoint(0.5f, 0.5f))
        }

        val thumbTip  = points[THUMB_TIP]
        val indexTip  = points[INDEX_TIP]
        if (!isPointUsable(thumbTip) || !isPointUsable(indexTip)) {
            reset()
            return PinchTapResult(isPinched = false, isTapTriggered = false, cursorPoint = indexTip)
        }

        val g = geometry ?: HandGeometry.of(
            HandLandmarks(
                indexFingerTip = indexTip,
                points = points,
                logicalWidth = logicalWidth,
                logicalHeight = logicalHeight
            )
        )
        val tipNormDist = g.normDist(THUMB_TIP, INDEX_TIP)
        val contactNormDist = minOf(
            g.normPointToSegment(THUMB_TIP, INDEX_DIP, INDEX_TIP),
            g.normPointToSegment(INDEX_TIP, THUMB_IP, THUMB_TIP),
            g.normSegmentToSegment(THUMB_IP, THUMB_TIP, INDEX_DIP, INDEX_TIP)
        )

        updateOpenDistanceBaseline(tipNormDist)

        val enterThreshold = adaptivePinchThreshold()
        val exitThreshold = adaptiveReleaseThreshold()

        val isDistancePinched = if (wasPinched) {
            tipNormDist < exitThreshold || contactNormDist < CONTACT_RELEASE_THRESHOLD
        } else {
            tipNormDist < enterThreshold || contactNormDist < CONTACT_ENTER_THRESHOLD
        }

        val targetPinched = isDistancePinched

        val isPinched = if (wasPinched) {
            if (targetPinched) {
                releaseFrameCount = 0
                releaseStartedMs = 0L
                true
            } else {
                if (releaseFrameCount == 0) {
                    releaseStartedMs = nowMs
                }
                releaseFrameCount++
                releaseFrameCount < RELEASE_CONFIRM_FRAMES
            }
        } else {
            releaseFrameCount = 0
            targetPinched
        }

        var tapTriggered = false

        if (!wasPinched && isPinched) {
            // 핀치 진입 - 시작 시각 기록
            pinchStartMs = nowMs
            releaseFrameCount = 0
        }

        if (wasPinched && !isPinched) {
            // 핀치 해제 - 탭 발생 여부 판정
            val actualReleaseMs = if (releaseStartedMs > 0L) releaseStartedMs else nowMs
            val holdOk = (actualReleaseMs - pinchStartMs) >= minHoldMs
            val debounceOk = (nowMs - lastTapMs) >= debounceMs
            if (holdOk && debounceOk) {
                tapTriggered = true
                lastTapMs = nowMs
            }
            releaseStartedMs = 0L
        }

        wasPinched = isPinched

        return PinchTapResult(
            isPinched       = isPinched,
            isTapTriggered  = tapTriggered,
            cursorPoint     = indexTip
        )
    }

    fun reset() {
        wasPinched = false
        pinchStartMs = 0L
        releaseFrameCount = 0
        releaseStartedMs = 0L
    }

    private fun updateOpenDistanceBaseline(normDist: Float) {
        if (wasPinched || normDist <= pinchThreshold) return
        val current = openDistanceEma
        openDistanceEma = if (current == null) {
            normDist
        } else {
            current * 0.92f + normDist * 0.08f
        }.coerceIn(0.45f, 1.35f)
    }

    private fun isPointUsable(point: FingerPoint): Boolean =
        point.x in VISIBLE_MIN..VISIBLE_MAX && point.y in VISIBLE_MIN..VISIBLE_MAX

    private fun adaptivePinchThreshold(): Float {
        val open = openDistanceEma ?: return pinchThreshold
        return maxOf(pinchThreshold, open * 0.58f).coerceIn(0.36f, 0.52f)
    }

    private fun adaptiveReleaseThreshold(): Float {
        val open = openDistanceEma ?: return releaseThreshold
        // 진입 임계(상한 0.52)보다 항상 위에 있도록 하한 0.54 유지 → 히스테리시스 보장.
        return maxOf(releaseThreshold, open * 0.72f).coerceIn(0.54f, 0.74f)
    }

    private companion object {
        const val THUMB_IP = 3
        const val THUMB_TIP = 4
        const val INDEX_DIP = 7
        const val INDEX_TIP = 8
        const val RELEASE_CONFIRM_FRAMES = 3
        const val CONTACT_ENTER_THRESHOLD = 0.24f
        const val CONTACT_RELEASE_THRESHOLD = 0.34f
        const val VISIBLE_MIN = -0.03f
        const val VISIBLE_MAX = 1.03f
    }
}
