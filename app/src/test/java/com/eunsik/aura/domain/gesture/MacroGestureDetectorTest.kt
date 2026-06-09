package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 곧음(straightness) 기반 제스처 인식 검증.
 * fixture는 실제 손처럼 손가락별 4관절(mcp-pip-dip-tip)을 모두 채운다.
 * 펴진 손가락은 직선(곧음≈1.0), 굽힌 손가락은 접혀(곧음 낮음)서 분리된다.
 *
 * V_SIGN은 검지·중지가 곧을 뿐 아니라 손끝이 충분히 "벌어져야" 인식된다
 * (검지+중지가 붙은 스크롤 핀치 자세와 분리하기 위함).
 */
class MacroGestureDetectorTest {

    @Test
    fun `detects V_SIGN gesture correctly`() {
        val detector = MacroGestureDetector()
        val points = makeHandSign(
            thumbExtended = false, indexExtended = true, middleExtended = true,
            ringExtended = false, pinkyExtended = false
        )
        assertEquals(MacroTriggerGesture.V_SIGN, detector.detect(points))
    }

    @Test
    fun `detects PINKY_SIGN gesture correctly`() {
        val detector = MacroGestureDetector()
        val points = makeHandSign(
            thumbExtended = false, indexExtended = false, middleExtended = false,
            ringExtended = false, pinkyExtended = true
        )
        assertEquals(MacroTriggerGesture.PINKY_SIGN, detector.detect(points))
    }

    @Test
    fun `detects THUMB_UP gesture correctly`() {
        val detector = MacroGestureDetector()
        val points = makeHandSign(
            thumbExtended = true, indexExtended = false, middleExtended = false,
            ringExtended = false, pinkyExtended = false
        )
        assertEquals(MacroTriggerGesture.THUMB_UP, detector.detect(points))
    }

    @Test
    fun `detects NONE for open palm`() {
        val detector = MacroGestureDetector()
        val points = makeHandSign(
            thumbExtended = true, indexExtended = true, middleExtended = true,
            ringExtended = true, pinkyExtended = true
        )
        assertEquals(MacroTriggerGesture.NONE, detector.detect(points))
    }

    @Test
    fun `detects NONE for fist`() {
        val detector = MacroGestureDetector()
        val points = makeHandSign(
            thumbExtended = false, indexExtended = false, middleExtended = false,
            ringExtended = false, pinkyExtended = false
        )
        assertEquals(MacroTriggerGesture.NONE, detector.detect(points))
    }

    @Test
    fun `recognizes V even when ring and pinky are slightly extended (relative gap)`() {
        val detector = MacroGestureDetector()
        // 검지·중지는 곧게 펴고(벌어짐), 약지·소지는 살짝 펴진(곧음 ~0.8) 상태.
        // 절대 임계(0.78)만 쓰면 약지가 "펴짐"으로 잡혀 V가 깨지지만,
        // 상대 격차 로직은 검지·중지가 약지·소지보다 확실히 곧으므로 V로 인식해야 한다.
        val points = makeHandSign(
            thumbExtended = false, indexExtended = true, middleExtended = true,
            ringExtended = false, pinkyExtended = false
        ).toMutableList()
        // 약지(13-16): 곧음 ≈ 0.80 (바깥으로 살짝 휜 직선에 가까움)
        points[13] = FingerPoint(0.58f, 0.62f)
        points[14] = FingerPoint(0.629f, 0.57f)
        points[15] = FingerPoint(0.629f, 0.51f)
        points[16] = FingerPoint(0.58f, 0.46f)
        // 소지(17-20): 동일하게 살짝 휜 상태
        points[17] = FingerPoint(0.62f, 0.62f)
        points[18] = FingerPoint(0.669f, 0.57f)
        points[19] = FingerPoint(0.669f, 0.51f)
        points[20] = FingerPoint(0.62f, 0.46f)

        assertEquals(MacroTriggerGesture.V_SIGN, detector.detect(points))
    }

    @Test
    fun `near-together index-middle (scroll pose) is NOT a V`() {
        val detector = MacroGestureDetector()
        // 검지·중지 곧지만 손끝이 거의 붙은 스크롤 핀치 자세 → V 로 잡히면 안 됨.
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)
        p[5] = FingerPoint(0.48f, 0.62f); p[6] = FingerPoint(0.49f, 0.5f); p[7] = FingerPoint(0.495f, 0.4f); p[8] = FingerPoint(0.5f, 0.30f)
        p[9] = FingerPoint(0.52f, 0.62f); p[10] = FingerPoint(0.515f, 0.5f); p[11] = FingerPoint(0.508f, 0.4f); p[12] = FingerPoint(0.505f, 0.305f)
        // 약지/소지 접힘
        p[13] = FingerPoint(0.58f, 0.62f); p[14] = FingerPoint(0.58f, 0.6f); p[15] = FingerPoint(0.58f, 0.63f); p[16] = FingerPoint(0.58f, 0.66f)
        p[17] = FingerPoint(0.62f, 0.62f); p[18] = FingerPoint(0.62f, 0.6f); p[19] = FingerPoint(0.62f, 0.63f); p[20] = FingerPoint(0.62f, 0.66f)
        repeat(4) { detector.detect(p, 100, 100) }
        assertEquals(MacroTriggerGesture.NONE, detector.detect(p, 100, 100))
    }

    /**
     * 손가락 4관절을 직선(펴짐) 또는 접힘(굽힘)으로 채운다.
     * extended일 때 [tipDriftX]만큼 끝이 옆으로 기운 직선(곧음 유지)을 만들어 V의 벌어짐을 표현한다.
     */
    private fun fillFinger(
        points: MutableList<FingerPoint>,
        mcp: Int, pip: Int, dip: Int, tip: Int,
        x: Float, baseY: Float, extended: Boolean,
        tipDriftX: Float = 0f
    ) {
        points[mcp] = FingerPoint(x, baseY)
        if (extended) {
            points[pip] = FingerPoint(x + tipDriftX * 0.33f, baseY - 0.06f)
            points[dip] = FingerPoint(x + tipDriftX * 0.66f, baseY - 0.12f)
            points[tip] = FingerPoint(x + tipDriftX, baseY - 0.18f)
        } else {
            // 접힘: 끝이 mcp 쪽으로 되돌아와 곧음이 낮아짐
            points[pip] = FingerPoint(x, baseY - 0.05f)
            points[dip] = FingerPoint(x, baseY - 0.02f)
            points[tip] = FingerPoint(x, baseY + 0.02f)
        }
    }

    private fun makeHandSign(
        thumbExtended: Boolean,
        indexExtended: Boolean,
        middleExtended: Boolean,
        ringExtended: Boolean,
        pinkyExtended: Boolean
    ): List<FingerPoint> {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f, 0.85f) // wrist

        // Thumb (cmc1, mcp2, ip3, tip4) — 옆으로 뻗는 방향
        points[1] = FingerPoint(0.42f, 0.78f)
        if (thumbExtended) {
            points[2] = FingerPoint(0.40f, 0.72f)
            points[3] = FingerPoint(0.38f, 0.66f)
            points[4] = FingerPoint(0.36f, 0.60f)
        } else {
            points[2] = FingerPoint(0.45f, 0.74f)
            points[3] = FingerPoint(0.47f, 0.76f)
            points[4] = FingerPoint(0.46f, 0.78f)
        }

        // 검지·중지는 V로 벌어지게(끝이 좌/우로 기운 직선). 손끝 간격이 충분히 커야 V로 인식된다.
        fillFinger(points, 5, 6, 7, 8, 0.50f, 0.62f, indexExtended, tipDriftX = -0.07f)
        fillFinger(points, 9, 10, 11, 12, 0.54f, 0.62f, middleExtended, tipDriftX = 0.07f)
        fillFinger(points, 13, 14, 15, 16, 0.58f, 0.62f, ringExtended)
        fillFinger(points, 17, 18, 19, 20, 0.62f, 0.62f, pinkyExtended)

        return points
    }
}
