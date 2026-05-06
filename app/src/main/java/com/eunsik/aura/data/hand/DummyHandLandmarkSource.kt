package com.eunsik.aura.data.hand

import com.eunsik.aura.domain.model.FingerPoint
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

        return HandLandmarks(
            indexFingerTip = FingerPoint(cx, cy),
            thumbTip = FingerPoint(cx + pinchScale, cy + pinchScale * 0.5f),
            isHandDetected = true
        )
    }
}
