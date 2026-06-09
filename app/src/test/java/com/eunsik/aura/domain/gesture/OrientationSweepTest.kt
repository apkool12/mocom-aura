package com.eunsik.aura.domain.gesture

import com.eunsik.aura.data.hand.rotateWorld
import com.eunsik.aura.data.hand.worldFromFrontal2D
import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 자세 불변성 검증: 정면 손 포즈를 3D world로 변환 후 yaw(좌우 회전)·pitch(앞뒤 기울임)로 회전시켜도
 * 제스처 분류가 보존되어야 한다. 3D 거리는 회전에 대해 등거리(isometry)이므로,
 * 곧음/손끝 간격/핀치 거리 비율이 모두 보존된다 → 어떤 각도에서도 동일 인식.
 */
class OrientationSweepTest {

    private val angles = listOf(-45, -30, -15, 0, 15, 30, 45)

    private fun frontalVPoints(): List<FingerPoint> {
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)
        p[5] = FingerPoint(0.45f, 0.62f); p[6] = FingerPoint(0.43f, 0.5f); p[7] = FingerPoint(0.41f, 0.4f); p[8] = FingerPoint(0.39f, 0.30f)
        p[9] = FingerPoint(0.55f, 0.62f); p[10] = FingerPoint(0.58f, 0.5f); p[11] = FingerPoint(0.60f, 0.4f); p[12] = FingerPoint(0.62f, 0.30f)
        p[13] = FingerPoint(0.6f, 0.62f); p[14] = FingerPoint(0.6f, 0.56f); p[15] = FingerPoint(0.6f, 0.6f); p[16] = FingerPoint(0.6f, 0.63f)
        p[17] = FingerPoint(0.66f, 0.62f); p[18] = FingerPoint(0.66f, 0.57f); p[19] = FingerPoint(0.66f, 0.6f); p[20] = FingerPoint(0.66f, 0.63f)
        return p
    }

    private fun frontalPinchPoints(): List<FingerPoint> {
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)              // wrist
        p[5] = FingerPoint(0.5f, 0.62f)              // index mcp
        p[6] = FingerPoint(0.5f, 0.53f); p[7] = FingerPoint(0.5f, 0.46f); p[8] = FingerPoint(0.5f, 0.40f)
        p[3] = FingerPoint(0.5f, 0.46f); p[4] = FingerPoint(0.5f, 0.42f)  // 엄지 끝이 검지 끝에 근접 → 핀치
        return p
    }

    @Test
    fun `V is recognized across yaw and pitch sweep`() {
        val pts = frontalVPoints()
        val world0 = worldFromFrontal2D(pts)
        for (yaw in angles) for (pitch in angles) {
            val world = rotateWorld(
                world0,
                Math.toRadians(yaw.toDouble()).toFloat(),
                Math.toRadians(pitch.toDouble()).toFloat()
            )
            val d = MacroGestureDetector()
            var last = MacroTriggerGesture.NONE
            repeat(5) { last = d.detect(pts, 100, 100, world) }
            assertEquals("yaw=$yaw pitch=$pitch 에서 V 인식 실패", MacroTriggerGesture.V_SIGN, last)
        }
    }

    @Test
    fun `thumb-index pinch is detected across yaw and pitch sweep`() {
        val pts = frontalPinchPoints()
        val world0 = worldFromFrontal2D(pts)
        for (yaw in angles) for (pitch in angles) {
            val world = rotateWorld(
                world0,
                Math.toRadians(yaw.toDouble()).toFloat(),
                Math.toRadians(pitch.toDouble()).toFloat()
            )
            val geometry = HandGeometry.of(
                HandLandmarks(indexFingerTip = pts[8], points = pts, worldPoints = world, logicalWidth = 100, logicalHeight = 100)
            )
            val tap = ThumbIndexPinchTapDetector()
            val res = tap.process(pts, 1000L, 100, 100, geometry)
            assertTrue("yaw=$yaw pitch=$pitch 에서 핀치 인식 실패", res.isPinched)
        }
    }
}
