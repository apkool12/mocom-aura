package com.eunsik.aura.data.hand

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 발표/시연·하드웨어 없는 테스트용으로 손 좌표를 가짜로 생성한다.
 * 커서가 리사주 곡선을 그리며 움직이고, 주기적으로 엄지+검지를 모았다 떼는
 * 핀치 동작으로 탭(클릭)을 시뮬레이션한다.
 */
class DummyHandLandmarkSource {
    private var t: Float = 0f

    fun latest(): HandLandmarks {
        t += 0.08f
        val cx = 0.5f + 0.28f * cos(t)
        val cy = 0.45f + 0.20f * sin(t * 1.1f)

        val wrist = FingerPoint(
            x = (cx - 0.08f).coerceIn(0f, 1f),
            y = (cy + 0.18f).coerceIn(0f, 1f)
        )
        val isPinching = (t % (2f * PI.toFloat())) in 1.6f..2.2f
        val indexTip = FingerPoint(cx, cy)
        val thumbTip = if (isPinching) {
            FingerPoint(
                x = (cx + 0.03f).coerceIn(0f, 1f),
                y = (cy + 0.01f).coerceIn(0f, 1f)
            )
        } else {
            FingerPoint(
                x = (cx + 0.10f).coerceIn(0f, 1f),
                y = (cy + 0.04f).coerceIn(0f, 1f)
            )
        }

        return HandLandmarks(
            indexFingerTip = indexTip,
            points = buildSyntheticPoints(wrist, indexTip, thumbTip, isPinching),
            isHandDetected = true
        )
    }
}
