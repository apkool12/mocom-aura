package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexTapGestureDetectorTest {

    @Test
    fun `index curl and release triggers one tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 0L)

        detector.process(makeHand(curled = false), 1000L)
        val curled = detector.process(makeHand(curled = true), 1033L)
        val released = detector.process(makeHand(curled = false), 1160L)

        assertTrue(curled.isCurled)
        assertFalse(curled.isTapTriggered)
        assertTrue(released.isTapTriggered)
    }

    @Test
    fun `extended finger alone does not trigger tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 0L)

        val first = detector.process(makeHand(curled = false), 1000L)
        val second = detector.process(makeHand(curled = false), 1033L)

        assertFalse(first.isTapTriggered)
        assertFalse(second.isTapTriggered)
    }

    @Test
    fun `quick curl flick does not trigger tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 0L, minCurlHoldMs = 120L)

        detector.process(makeHand(curled = false), 1000L)
        detector.process(makeHand(curled = true), 1033L)
        val released = detector.process(makeHand(curled = false), 1090L)

        assertFalse(released.isTapTriggered)
    }

    @Test
    fun `moving hand while curled cancels tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 0L, minCurlHoldMs = 80L, maxAnchorMove = 0.025f)

        detector.process(makeHand(curled = false), 1000L)
        detector.process(makeHand(curled = true), 1033L)
        detector.process(makeHand(curled = true, offsetX = 0.04f), 1100L)
        val released = detector.process(makeHand(curled = false, offsetX = 0.04f), 1160L)

        assertFalse(released.isTapTriggered)
    }

    @Test
    fun `supporting finger tremor during curl hold still triggers tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 0L, minCurlHoldMs = 80L)

        detector.process(makeHand(curled = false), 1000L)
        detector.process(makeHand(curled = true, supportingFingersExtended = true), 1033L)
        detector.process(makeHand(curled = true, supportingFingersExtended = false), 1100L)
        val released = detector.process(makeHand(curled = false, supportingFingersExtended = true), 1160L)

        assertTrue(released.isTapTriggered)
    }

    @Test
    fun `debounce blocks immediate second tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 400L, minCurlHoldMs = 80L)

        detector.process(makeHand(curled = false), 1000L)
        detector.process(makeHand(curled = true), 1033L)
        detector.process(makeHand(curled = false), 1160L)
        detector.process(makeHand(curled = false), 1200L)
        detector.process(makeHand(curled = true), 1233L)
        val secondTap = detector.process(makeHand(curled = false), 1300L)

        assertFalse(secondTap.isTapTriggered)
    }

    @Test
    fun `small mcp drift during curl hold still triggers tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 0L, minCurlHoldMs = 80L)

        detector.process(makeHand(curled = false), 1000L)
        detector.process(makeHand(curled = true), 1033L)
        detector.process(makeHand(curled = true, offsetX = 0.036f), 1100L)
        val released = detector.process(makeHand(curled = false, offsetX = 0.036f), 1160L)

        assertTrue(released.isTapTriggered)
    }

    @Test
    fun `curl with supporting fingers folded does not trigger tap`() {
        val detector = IndexTapGestureDetector(debounceMs = 0L, minCurlHoldMs = 80L)

        detector.process(makeHand(curled = false), 1000L)
        detector.process(makeHand(curled = true, supportingFingersExtended = false), 1033L)
        val released = detector.process(makeHand(curled = false, supportingFingersExtended = false), 1160L)

        assertFalse(released.isTapTriggered)
    }

    private fun makeHand(
        curled: Boolean,
        offsetX: Float = 0f,
        supportingFingersExtended: Boolean = true
    ): List<FingerPoint> {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f + offsetX, 0.8f)
        points[5] = FingerPoint(0.5f + offsetX, 0.55f)
        points[8] = if (curled) {
            FingerPoint(0.5f + offsetX, 0.53f)
        } else {
            FingerPoint(0.5f + offsetX, 0.28f)
        }
        points[9] = FingerPoint(0.56f + offsetX, 0.56f)
        points[12] = if (supportingFingersExtended) {
            FingerPoint(0.58f + offsetX, 0.30f)
        } else {
            FingerPoint(0.56f + offsetX, 0.52f)
        }
        points[13] = FingerPoint(0.62f + offsetX, 0.58f)
        points[16] = if (supportingFingersExtended) {
            FingerPoint(0.66f + offsetX, 0.34f)
        } else {
            FingerPoint(0.62f + offsetX, 0.54f)
        }
        return points
    }
}
