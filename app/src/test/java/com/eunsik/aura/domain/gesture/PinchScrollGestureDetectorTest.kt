package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 플링(fling) 스크롤 모델 검증.
 *
 * 핵심 불변식:
 * - 핀치 상태에서 손을 **빠르고(속도) 크게(변위)** 휙 던질 때만 1회 스크롤(플링)이 발동한다.
 * - 천천히 큰 변위, 빠른 작은 변위는 모두 무시된다.
 * - 한 번 플링하면 앵커(중앙)로 복귀하기 전까지 추가 플링이 금지된다(되돌리는 동작이 역스크롤로 잡히지 않음).
 * - 앵커 근처로 복귀하면 재무장되고 [ScrollResult.justRearmed]가 한 프레임 알려진다.
 */
class PinchScrollGestureDetectorTest {

    @Test
    fun `pinched hand with no movement does not scroll`() {
        val detector = PinchScrollGestureDetector()
        val hand = pinchedHand(midX = 0.5f, midY = 0.5f)

        detector.process(hand)
        val second = detector.process(hand)
        val third = detector.process(hand)

        assertTrue(third.isPinched)
        assertFalse(third.isScrolling)
        assertEquals(0f, third.velocityX, 0f)
        assertEquals(0f, third.velocityY, 0f)
    }

    @Test
    fun `fast large vertical fling scrolls up`() {
        val detector = PinchScrollGestureDetector()
        detector.process(pinchedHand(0.5f, 0.5f)) // anchor

        val fling = detector.process(pinchedHand(0.5f, 0.40f)) // 빠르고 크게 위로
        assertTrue(fling.isPinched)
        assertTrue(fling.isScrolling)
        assertTrue(fling.velocityY < 0f)
        assertEquals(0f, fling.velocityX, 0f)
    }

    @Test
    fun `holding after a fling does not scroll again`() {
        val detector = PinchScrollGestureDetector()
        detector.process(pinchedHand(0.5f, 0.5f))
        val first = detector.process(pinchedHand(0.5f, 0.40f))
        assertTrue(first.isScrolling)

        // 손을 그 자리에 유지 → 추가 플링 없음(되돌리기 전까지 금지)
        val held = detector.process(pinchedHand(0.5f, 0.40f))
        assertFalse(held.isScrolling)
    }

    @Test
    fun `slow large movement does not fling`() {
        val detector = PinchScrollGestureDetector()
        detector.process(pinchedHand(0.5f, 0.5f))
        var y = 0.5f
        // 천천히(프레임당 미세하게) 큰 변위까지 이동 → 속도 부족으로 스크롤되면 안 됨
        repeat(12) {
            y -= 0.004f
            val r = detector.process(pinchedHand(0.5f, y))
            assertFalse(r.isScrolling)
        }
    }

    @Test
    fun `returning to anchor rearms then allows the next fling`() {
        val detector = PinchScrollGestureDetector()
        detector.process(pinchedHand(0.5f, 0.5f))
        detector.process(pinchedHand(0.5f, 0.40f)) // fling up
        detector.process(pinchedHand(0.5f, 0.40f)) // held (blocked)

        // 앵커(중앙) 복귀 → 재무장
        val rearm = detector.process(pinchedHand(0.5f, 0.50f))
        assertTrue(rearm.justRearmed)
        assertFalse(rearm.isScrolling)

        // 다시 빠르게 아래로 → 새 플링
        val flingDown = detector.process(pinchedHand(0.5f, 0.60f))
        assertTrue(flingDown.isScrolling)
        assertTrue(flingDown.velocityY > 0f)
    }

    @Test
    fun `all cardinal fling directions emit matching velocity signs`() {
        fun fling(endX: Float, endY: Float): PinchScrollGestureDetector.ScrollResult {
            val detector = PinchScrollGestureDetector()
            detector.process(pinchedHand(0.5f, 0.5f))
            return detector.process(pinchedHand(endX, endY))
        }

        val right = fling(0.62f, 0.5f)
        assertTrue(right.isScrolling)
        assertTrue(right.velocityX > 0f)

        val left = fling(0.38f, 0.5f)
        assertTrue(left.isScrolling)
        assertTrue(left.velocityX < 0f)

        val down = fling(0.5f, 0.62f)
        assertTrue(down.isScrolling)
        assertTrue(down.velocityY > 0f)

        val up = fling(0.5f, 0.38f)
        assertTrue(up.isScrolling)
        assertTrue(up.velocityY < 0f)
    }

    @Test
    fun `warmup frames suppress fling during initial frames`() {
        val detector = PinchScrollGestureDetector(warmupFrames = 3)
        detector.process(pinchedHand(0.5f, 0.5f))
        assertFalse(detector.process(pinchedHand(0.56f, 0.52f)).isScrolling)
        assertFalse(detector.process(pinchedHand(0.60f, 0.54f)).isScrolling)
        val frame4 = detector.process(pinchedHand(0.66f, 0.56f))
        assertTrue(frame4.isScrolling)
    }

    @Test
    fun `pinch release clears pinched state`() {
        val detector = PinchScrollGestureDetector()
        detector.process(pinchedHand(0.5f, 0.5f))
        repeat(3) {
            val released = detector.process(openHand(0.5f, 0.5f))
            assertTrue(released.isPinched)
        }
        val released = detector.process(openHand(0.5f, 0.5f))
        assertFalse(released.isPinched)
        assertFalse(released.isScrolling)
    }

    @Test
    fun `fist hand does not trigger scroll`() {
        val detector = PinchScrollGestureDetector()
        val fistPoints = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        fistPoints[0] = FingerPoint(0.5f, 0.8f)
        fistPoints[5] = FingerPoint(0.48f, 0.55f)
        fistPoints[6] = FingerPoint(0.48f, 0.56f)
        fistPoints[7] = FingerPoint(0.48f, 0.565f)
        fistPoints[9] = FingerPoint(0.52f, 0.55f)
        fistPoints[10] = FingerPoint(0.52f, 0.56f)
        fistPoints[11] = FingerPoint(0.52f, 0.565f)
        fistPoints[8] = FingerPoint(0.48f, 0.57f)
        fistPoints[12] = FingerPoint(0.52f, 0.57f)

        val res = detector.process(fistPoints)
        assertFalse(res.isPinched)
        assertFalse(res.isScrolling)
    }

    @Test
    fun `offscreen middle finger is excluded and cannot create fake scroll pinch`() {
        val detector = PinchScrollGestureDetector()
        val points = pinchedHand(0.5f, 0.5f).toMutableList()
        points[10] = FingerPoint(0.99f, 0.12f)
        points[11] = FingerPoint(0.99f, 0.08f)
        points[12] = FingerPoint(0.99f, 0.02f)

        val res = detector.process(points)
        assertFalse(res.isPinched)
        assertFalse(res.isScrolling)
    }

    @Test
    fun `thumb index tap shape is not treated as scroll even if middle tip is hallucinated nearby`() {
        val detector = PinchScrollGestureDetector()
        val points = pinchedHand(0.5f, 0.5f).toMutableList()
        points[4] = FingerPoint(0.49f, 0.5f) // close to index tip

        val res = detector.process(points)
        assertFalse(res.isPinched)
        assertFalse(res.isScrolling)
    }

    @Test
    fun `touching index middle segments count as pinch even when tips are separated`() {
        val detector = PinchScrollGestureDetector()
        val points = pinchedHand(0.5f, 0.5f).toMutableList()
        points[7] = FingerPoint(0.49f, 0.50f)
        points[8] = FingerPoint(0.43f, 0.45f)
        points[11] = FingerPoint(0.50f, 0.50f)
        points[12] = FingerPoint(0.57f, 0.45f)

        val res = detector.process(points)
        assertTrue(res.isPinched)
        assertFalse(res.isScrolling)
    }

    private fun pinchedHand(midX: Float, midY: Float): List<FingerPoint> {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f, midY + 0.35f)  // wrist
        points[5] = FingerPoint(midX - 0.02f, midY + 0.18f) // INDEX_MCP
        points[6] = FingerPoint(midX - 0.018f, midY + 0.12f) // INDEX_PIP
        points[7] = FingerPoint(midX - 0.014f, midY + 0.06f) // INDEX_DIP
        points[9] = FingerPoint(midX + 0.02f, midY + 0.18f) // MIDDLE_MCP
        points[10] = FingerPoint(midX + 0.018f, midY + 0.12f) // MIDDLE_PIP
        points[11] = FingerPoint(midX + 0.014f, midY + 0.06f) // MIDDLE_DIP
        points[8] = FingerPoint(midX - 0.01f, midY)  // INDEX_TIP
        points[12] = FingerPoint(midX + 0.01f, midY) // MIDDLE_TIP
        points[3] = FingerPoint(midX - 0.25f, midY + 0.16f) // THUMB_IP
        points[4] = FingerPoint(midX - 0.22f, midY + 0.12f) // THUMB_TIP kept away from index
        return points
    }

    private fun openHand(midX: Float, midY: Float): List<FingerPoint> {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f, midY + 0.35f)
        points[5] = FingerPoint(midX - 0.02f, midY + 0.18f)
        points[6] = FingerPoint(midX - 0.07f, midY + 0.12f)
        points[7] = FingerPoint(midX - 0.13f, midY + 0.06f)
        points[9] = FingerPoint(midX + 0.02f, midY + 0.18f)
        points[10] = FingerPoint(midX + 0.07f, midY + 0.12f)
        points[11] = FingerPoint(midX + 0.13f, midY + 0.06f)
        points[8] = FingerPoint(midX - 0.18f, midY)
        points[12] = FingerPoint(midX + 0.18f, midY)
        points[3] = FingerPoint(midX - 0.25f, midY + 0.16f)
        points[4] = FingerPoint(midX - 0.22f, midY + 0.12f)
        return points
    }
}
