package com.eunsik.aura.data.hand

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks
import kotlin.math.cos
import kotlin.math.sin

/**
 * 발표/시연용으로 손 좌표를 가짜로 생성한다.
 * index finger는 원형 궤도로 이동하고, pinch는 주기적으로 발생한다.
 */
class DummyHandLandmarkSource {
    private var t: Float = 0f

    fun latest(): HandLandmarks {
        t += 0.08f
        val cx = 0.5f + 0.28f * cos(t)
        val cy = 0.45f + 0.20f * sin(t * 1.1f)

        val pinchPhase = ((t % (2f * Math.PI)).toFloat())
        val pinchScale = if (pinchPhase in 1.6f..2.4f) 0.015f else 0.08f

        val indexTip = FingerPoint(cx, cy)
        val thumbTip = FingerPoint(cx + pinchScale, cy + pinchScale * 0.5f)
        return HandLandmarks(
            indexFingerTip = indexTip,
            thumbTip = thumbTip,
            points = syntheticHandPoints(indexTip, thumbTip),
            isHandDetected = true
        )
    }

    private fun syntheticHandPoints(indexTip: FingerPoint, thumbTip: FingerPoint): List<FingerPoint> {
        val wrist = FingerPoint(
            (indexTip.x - 0.08f).coerceIn(0f, 1f),
            (indexTip.y + 0.18f).coerceIn(0f, 1f)
        )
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
        points[5] = lerp(wrist, indexTip, 0.34f)
        points[6] = lerp(wrist, indexTip, 0.58f)
        points[7] = lerp(wrist, indexTip, 0.80f)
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
