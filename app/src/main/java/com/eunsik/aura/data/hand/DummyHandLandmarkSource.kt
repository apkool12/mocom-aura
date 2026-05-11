package com.eunsik.aura.data.hand

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks
import kotlin.math.cos
import kotlin.math.sin

/**
 * 발표/시연용으로 손 좌표를 가짜로 생성한다.
 * - 주기적으로 검지를 "구부렸다 펴는" 동작 → 탭 시뮬레이션
 * - 별도 구간에서 검지가 아래→위로 이동 → 스크롤 시뮬레이션
 */
class DummyHandLandmarkSource {
    private var t: Float = 0f

    fun latest(): HandLandmarks {
        t += 0.08f
        val cx = 0.5f + 0.28f * cos(t)
        val cy = 0.45f + 0.20f * sin(t * 1.1f)

        val wrist = FingerPoint(
            (cx - 0.08f).coerceIn(0f, 1f),
            (cy + 0.18f).coerceIn(0f, 1f)
        )

        val cycle = (t % (4f * Math.PI)).toFloat()
        val isScrollPhase = cycle in 4.0f..5.5f
        val tapPhase = ((t % (2f * Math.PI)).toFloat())
        val isCurling = !isScrollPhase && tapPhase in 1.6f..2.2f

        val indexTip = when {
            isCurling -> FingerPoint(cx, (cy + 0.06f).coerceIn(0f, 1f))
            isScrollPhase -> {
                val scrollProgress = (cycle - 4.0f) / 1.5f
                FingerPoint(cx, (cy - 0.12f * scrollProgress).coerceIn(0f, 1f))
            }
            else -> FingerPoint(cx, cy)
        }
        val thumbTip = FingerPoint(
            (cx + 0.10f).coerceIn(0f, 1f),
            (cy + 0.04f).coerceIn(0f, 1f)
        )

        return HandLandmarks(
            indexFingerTip = indexTip,
            thumbTip = thumbTip,
            points = syntheticHandPoints(wrist, indexTip, thumbTip, isCurling),
            isHandDetected = true
        )
    }

    private fun syntheticHandPoints(
        wrist: FingerPoint,
        indexTip: FingerPoint,
        thumbTip: FingerPoint,
        isCurling: Boolean
    ): List<FingerPoint> {
        val points = MutableList(HandLandmarkTopology.LANDMARK_COUNT) { wrist }

        fun lerp(a: FingerPoint, b: FingerPoint, t: Float): FingerPoint =
            FingerPoint(
                (a.x + (b.x - a.x) * t).coerceIn(0f, 1f),
                (a.y + (b.y - a.y) * t).coerceIn(0f, 1f)
            )

        points[0] = wrist
        points[1] = lerp(wrist, thumbTip, 0.35f)
        points[2] = lerp(wrist, thumbTip, 0.55f)
        points[3] = lerp(wrist, thumbTip, 0.75f)
        points[4] = thumbTip

        val indexMcp = lerp(wrist, indexTip, 0.34f)
        points[5] = indexMcp
        if (isCurling) {
            points[6] = lerp(indexMcp, indexTip, 0.25f)
            points[7] = lerp(indexMcp, indexTip, 0.55f)
        } else {
            points[6] = lerp(wrist, indexTip, 0.58f)
            points[7] = lerp(wrist, indexTip, 0.80f)
        }
        points[8] = indexTip

        listOf(9, 13, 17).forEachIndexed { finger, base ->
            val tip = FingerPoint(
                (indexTip.x + 0.045f * (finger + 1)).coerceIn(0f, 1f),
                (indexTip.y + 0.04f + 0.018f * (finger + 1)).coerceIn(0f, 1f)
            )
            points[base] = lerp(wrist, tip, 0.34f)
            points[base + 1] = lerp(wrist, tip, 0.58f)
            points[base + 2] = lerp(wrist, tip, 0.80f)
            points[base + 3] = tip
        }
        return points
    }
}
