package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbIndexPinchTapDetectorTest {

    @Test
    fun `pinch and release triggers one tap`() {
        val detector = ThumbIndexPinchTapDetector(
            pinchThreshold = 0.36f,
            releaseThreshold = 0.58f,
            minHoldMs = 80L,
            debounceMs = 500L
        )

        val handNormal = makeHand(pinched = false)
        val handPinched = makeHand(pinched = true)

        // 1. Initial normal state
        val res1 = detector.process(handNormal, 1000L)
        assertFalse(res1.isPinched)
        assertFalse(res1.isTapTriggered)

        // 2. Pinch starts
        val res2 = detector.process(handPinched, 1033L)
        assertTrue(res2.isPinched)
        assertFalse(res2.isTapTriggered)

        // 3. Pinch hold
        val res3 = detector.process(handPinched, 1100L)
        assertTrue(res3.isPinched)
        assertFalse(res3.isTapTriggered)

        // 4. Pinch released after 3 stable open frames (>= minHoldMs)
        detector.process(handNormal, 1160L)
        detector.process(handNormal, 1193L)
        val res4 = detector.process(handNormal, 1226L)
        assertFalse(res4.isPinched)
        assertTrue(res4.isTapTriggered)
    }

    @Test
    fun `too short pinch hold does not trigger tap`() {
        val detector = ThumbIndexPinchTapDetector(
            pinchThreshold = 0.36f,
            releaseThreshold = 0.58f,
            minHoldMs = 80L,
            debounceMs = 500L
        )

        val handNormal = makeHand(pinched = false)
        val handPinched = makeHand(pinched = true)

        detector.process(handNormal, 1000L)
        // Pinch starts at 1033L
        detector.process(handPinched, 1033L)
        // Pinch released at 1060L (only 27ms, < minHoldMs)
        detector.process(handNormal, 1060L)
        detector.process(handNormal, 1093L)
        val res = detector.process(handNormal, 1126L)

        assertFalse(res.isTapTriggered)
    }

    @Test
    fun `debounce blocks immediate second tap`() {
        val detector = ThumbIndexPinchTapDetector(
            pinchThreshold = 0.36f,
            releaseThreshold = 0.58f,
            minHoldMs = 80L,
            debounceMs = 500L
        )

        val handNormal = makeHand(pinched = false)
        val handPinched = makeHand(pinched = true)

        // First pinch-tap sequence (ends at 1160L)
        detector.process(handNormal, 1000L)
        detector.process(handPinched, 1033L)
        detector.process(handNormal, 1160L)
        detector.process(handNormal, 1193L)
        val firstTap = detector.process(handNormal, 1226L)
        assertTrue(firstTap.isTapTriggered)

        // Second pinch-tap sequence within 500ms debounce window (ends at 1460L, diff = 300ms)
        detector.process(handNormal, 1200L)
        detector.process(handPinched, 1333L)
        detector.process(handNormal, 1460L)
        detector.process(handNormal, 1493L)
        val secondTap = detector.process(handNormal, 1526L)

        assertFalse(secondTap.isTapTriggered)

        // Third pinch-tap sequence outside debounce window (ends at 1800L, diff = 640ms from firstTap)
        detector.process(handNormal, 1500L)
        detector.process(handPinched, 1680L)
        detector.process(handNormal, 1800L)
        detector.process(handNormal, 1833L)
        val thirdTap = detector.process(handNormal, 1866L)

        assertTrue(thirdTap.isTapTriggered)
    }

    @Test
    fun `pinch preserves continuous cursor movement`() {
        val detector = ThumbIndexPinchTapDetector(
            pinchThreshold = 0.36f,
            releaseThreshold = 0.58f,
            minHoldMs = 80L,
            debounceMs = 500L
        )

        // 1. Start pinch at (0.5f, 0.4f)
        val points1 = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points1[0] = FingerPoint(0.5f, 0.8f)  // wrist
        points1[5] = FingerPoint(0.5f, 0.6f)  // indexMcp -> handSize = 0.2f
        points1[8] = FingerPoint(0.5f, 0.4f)  // indexTip
        points1[4] = FingerPoint(0.5f, 0.44f) // thumbTip (dist = 0.04f, normDist = 0.20 < 0.36)
        points1[9] = FingerPoint(0.52f, 0.6f)  // middleMcp
        points1[12] = FingerPoint(0.52f, 0.4f) // middleTip
        points1[13] = FingerPoint(0.54f, 0.6f)  // ringMcp
        points1[16] = FingerPoint(0.54f, 0.4f) // ringTip

        val res1 = detector.process(points1, 1000L)
        assertTrue(res1.isPinched)
        assertEquals(0.5f, res1.cursorPoint.x, 0.001f)
        assertEquals(0.4f, res1.cursorPoint.y, 0.001f)

        // 2. While pinched, move hand to (0.6f, 0.3f)
        val points2 = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points2[0] = FingerPoint(0.6f, 0.7f)  // wrist
        points2[5] = FingerPoint(0.6f, 0.5f)  // indexMcp -> handSize = 0.2f
        points2[8] = FingerPoint(0.6f, 0.3f)  // indexTip
        points2[4] = FingerPoint(0.6f, 0.34f) // thumbTip (dist = 0.04f, normDist = 0.20 < 0.36)
        points2[9] = FingerPoint(0.62f, 0.5f)  // middleMcp
        points2[12] = FingerPoint(0.62f, 0.3f) // middleTip
        points2[13] = FingerPoint(0.64f, 0.5f)  // ringMcp
        points2[16] = FingerPoint(0.64f, 0.3f) // ringTip

        val res2 = detector.process(points2, 1033L)
        assertTrue(res2.isPinched)

        // Cursor should follow indexTip to (0.6f, 0.3f) and NOT freeze at (0.5f, 0.4f)
        assertEquals(0.6f, res2.cursorPoint.x, 0.001f)
        assertEquals(0.3f, res2.cursorPoint.y, 0.001f)
    }

    @Test
    fun `touching thumb index segments count as pinch even when tips are separated`() {
        val detector = ThumbIndexPinchTapDetector()
        val points = makeHand(pinched = false).toMutableList()

        points[3] = FingerPoint(0.49f, 0.43f)
        points[4] = FingerPoint(0.42f, 0.38f)
        points[7] = FingerPoint(0.50f, 0.43f)
        points[8] = FingerPoint(0.58f, 0.38f)

        val res = detector.process(points, 1000L)

        assertTrue(res.isPinched)
        assertFalse(res.isTapTriggered)
    }

    private fun makeHand(pinched: Boolean): List<FingerPoint> {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f, 0.8f)  // wrist
        points[5] = FingerPoint(0.5f, 0.6f)  // indexMcp -> handSize = 0.2f
        points[6] = FingerPoint(0.5f, 0.53f)
        points[7] = FingerPoint(0.5f, 0.46f)
        points[8] = FingerPoint(0.5f, 0.4f)  // indexTip
        points[3] = if (pinched) {
            FingerPoint(0.5f, 0.46f)
        } else {
            FingerPoint(0.40f, 0.58f)
        }
        points[4] = if (pinched) {
            FingerPoint(0.5f, 0.44f)         // dist = 0.04f (normDist = 0.20 < 0.36)
        } else {
            FingerPoint(0.40f, 0.55f)        // dist > releaseThreshold
        }
        // 주먹 쥠 방지 가드를 통과하기 위해 중지, 약지, 소지 펴짐 설정 (Tip-MCP 거리가 0.2f로, handSize 대비 1.0 > 0.25)
        points[9] = FingerPoint(0.52f, 0.6f)  // middleMcp
        points[12] = FingerPoint(0.52f, 0.4f) // middleTip
        points[13] = FingerPoint(0.54f, 0.6f)  // ringMcp
        points[16] = FingerPoint(0.54f, 0.4f) // ringTip
        points[17] = FingerPoint(0.56f, 0.6f)  // pinkyMcp
        points[20] = FingerPoint(0.56f, 0.4f)  // pinkyTip
        return points
    }

    @Test
    fun `thumb index pinch works even when other fingers are curled`() {
        val detector = ThumbIndexPinchTapDetector()
        
        val curledPoints = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        curledPoints[0] = FingerPoint(0.5f, 0.8f)
        curledPoints[3] = FingerPoint(0.5f, 0.46f)
        curledPoints[4] = FingerPoint(0.5f, 0.44f)
        curledPoints[5] = FingerPoint(0.5f, 0.6f)
        curledPoints[6] = FingerPoint(0.5f, 0.53f)
        curledPoints[7] = FingerPoint(0.5f, 0.46f)
        curledPoints[8] = FingerPoint(0.5f, 0.4f)
        curledPoints[9] = FingerPoint(0.52f, 0.6f)
        curledPoints[12] = FingerPoint(0.52f, 0.62f)
        curledPoints[13] = FingerPoint(0.54f, 0.6f)
        curledPoints[16] = FingerPoint(0.54f, 0.62f)
        curledPoints[17] = FingerPoint(0.56f, 0.6f)
        curledPoints[20] = FingerPoint(0.56f, 0.62f)

        val res = detector.process(curledPoints, 1000L)

        assertTrue(res.isPinched)
        assertFalse(res.isTapTriggered)
    }

    @Test
    fun `closed hand without thumb index contact does not trigger tap`() {
        val detector = ThumbIndexPinchTapDetector()

        val fistPoints = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        fistPoints[0] = FingerPoint(0.5f, 0.8f)
        fistPoints[3] = FingerPoint(0.38f, 0.59f)
        fistPoints[4] = FingerPoint(0.35f, 0.58f)
        fistPoints[5] = FingerPoint(0.5f, 0.6f)
        fistPoints[6] = FingerPoint(0.5f, 0.56f)
        fistPoints[7] = FingerPoint(0.5f, 0.52f)
        fistPoints[8] = FingerPoint(0.5f, 0.50f)
        
        fistPoints[9] = FingerPoint(0.52f, 0.6f)
        fistPoints[12] = FingerPoint(0.52f, 0.62f)
        fistPoints[13] = FingerPoint(0.54f, 0.6f)
        fistPoints[16] = FingerPoint(0.54f, 0.62f)
        fistPoints[17] = FingerPoint(0.56f, 0.6f)
        fistPoints[20] = FingerPoint(0.56f, 0.62f)

        val res = detector.process(fistPoints, 1000L)
        assertFalse(res.isPinched)
        assertFalse(res.isTapTriggered)
    }
}
