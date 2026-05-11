package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollGestureDetectorTest {

    /**
     * 손 전체가 함께 움직이는 시나리오를 생성한다.
     * baseY를 기준으로 손목/MCP/tip이 일정 간격을 유지하며 이동.
     */
    private fun makeExtendedHand(baseY: Float): List<FingerPoint> {
        val base = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        base[0] = FingerPoint(0.5f, baseY + 0.30f)  // wrist
        base[5] = FingerPoint(0.5f, baseY + 0.15f)  // indexMcp
        base[8] = FingerPoint(0.5f, baseY)           // indexTip
        return base
    }

    private fun makeCurledHand(): List<FingerPoint> {
        val base = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        base[0] = FingerPoint(0.5f, 0.8f)
        base[5] = FingerPoint(0.5f, 0.55f)
        base[8] = FingerPoint(0.5f, 0.54f)
        return base
    }

    @Test
    fun `vertical movement triggers scroll down`() {
        val detector = ScrollGestureDetector(
            extendedThreshold = 0.72f,
            scrollTriggerDistance = 0.05f,
            cooldownMs = 0L
        )

        detector.process(makeExtendedHand(baseY = 0.30f), 1000L)

        val result = detector.process(makeExtendedHand(baseY = 0.40f), 1033L)
        assertEquals(ScrollGestureDetector.ScrollDirection.DOWN, result.direction)
    }

    @Test
    fun `vertical movement triggers scroll up`() {
        val detector = ScrollGestureDetector(
            extendedThreshold = 0.72f,
            scrollTriggerDistance = 0.05f,
            cooldownMs = 0L
        )

        detector.process(makeExtendedHand(baseY = 0.40f), 1000L)

        val result = detector.process(makeExtendedHand(baseY = 0.28f), 1033L)
        assertEquals(ScrollGestureDetector.ScrollDirection.UP, result.direction)
    }

    @Test
    fun `curled finger does not trigger scroll`() {
        val detector = ScrollGestureDetector(
            extendedThreshold = 0.72f,
            scrollTriggerDistance = 0.05f,
            cooldownMs = 0L
        )

        detector.process(makeCurledHand(), 1000L)
        val result = detector.process(makeCurledHand(), 1033L)
        assertEquals(ScrollGestureDetector.ScrollDirection.NONE, result.direction)
    }

    @Test
    fun `cooldown prevents rapid scrolls`() {
        val detector = ScrollGestureDetector(
            extendedThreshold = 0.72f,
            scrollTriggerDistance = 0.05f,
            cooldownMs = 500L
        )

        detector.process(makeExtendedHand(baseY = 0.30f), 1000L)
        val first = detector.process(makeExtendedHand(baseY = 0.40f), 1033L)
        assertEquals(ScrollGestureDetector.ScrollDirection.DOWN, first.direction)

        detector.process(makeExtendedHand(baseY = 0.30f), 1066L)
        val second = detector.process(makeExtendedHand(baseY = 0.40f), 1100L)
        assertEquals(ScrollGestureDetector.ScrollDirection.NONE, second.direction)
    }
}
