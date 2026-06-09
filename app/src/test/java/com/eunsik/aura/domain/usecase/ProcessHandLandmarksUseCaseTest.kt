package com.eunsik.aura.domain.usecase

import com.eunsik.aura.domain.filter.LowPassFilter2D
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessHandLandmarksUseCaseTest {

    private val useCase = ProcessHandLandmarksUseCase()

    @Test
    fun `normal tap pinch triggers click`() {
        val now = 1000L
        val handNormal = makeHand(scrollPinched = false, tapPinched = false)
        val handTapPinched = makeHand(scrollPinched = false, tapPinched = true)

        // 1. start normal
        useCase.execute(handNormal, now)

        // 2. tap pinch starts
        val res2 = useCase.execute(handTapPinched, now + 33L)
        assertTrue(res2.isFingerCurled) // tap detector pinch active
        assertFalse(res2.isPinchActive) // scroll pinch visual must stay off
        assertFalse(res2.isClickTriggered)

        // 3. tap pinch holds
        val res3 = useCase.execute(handTapPinched, now + 100L)
        assertTrue(res3.isFingerCurled)
        assertFalse(res3.isClickTriggered)

        // 4. release after 3 stable open frames
        useCase.execute(handNormal, now + 160L)
        useCase.execute(handNormal, now + 193L)
        val res4 = useCase.execute(handNormal, now + 226L)
        assertFalse(res4.isFingerCurled)
        assertTrue(res4.isClickTriggered)
    }

    @Test
    fun `click is suppressed during scroll pinch`() {
        val now = 1000L
        val handScrollPinched = makeHand(scrollPinched = true, tapPinched = false)
        val handBothPinched = makeHand(scrollPinched = true, tapPinched = true)

        // 1. scroll pinch active
        val res1 = useCase.execute(handScrollPinched, now)
        assertTrue(res1.isPinchActive)

        // 2. tap pinch starts while scrolling (both pinched)
        val res2 = useCase.execute(handBothPinched, now + 33L)
        assertFalse(res2.isFingerCurled) // tap must be suppressed
        assertFalse(res2.isClickTriggered)

        // 3. hold both
        useCase.execute(handBothPinched, now + 100L)

        // 4. release tap pinch first
        val res4 = useCase.execute(handScrollPinched, now + 160L)
        assertFalse(res4.isClickTriggered) // click must be suppressed
    }

    @Test
    fun `click is suppressed during post-scroll cooldown`() {
        val now = 1000L
        val handNormal = makeHand(scrollPinched = false, tapPinched = false)
        val handScrollPinched = makeHand(scrollPinched = true, tapPinched = false)
        val handTapPinched = makeHand(scrollPinched = false, tapPinched = true)

        // 1. scroll pinch active
        useCase.execute(handScrollPinched, now)

        // 2. scroll pinch released: requires 4 frames of handNormal to complete release debounce
        useCase.execute(handNormal, now + 33L)
        useCase.execute(handNormal, now + 66L)
        useCase.execute(handNormal, now + 100L)
        val res2 = useCase.execute(handNormal, now + 133L) // scroll released here
        assertFalse(res2.isPinchActive)

        // 3. tap pinch starts at now + 233L (100ms since scroll release, within cooldown)
        val res3 = useCase.execute(handTapPinched, now + 233L)
        assertFalse(res3.isFingerCurled) // suppressed

        // 4. tap pinch released at now + 350L
        val res4 = useCase.execute(handNormal, now + 350L)
        assertFalse(res4.isClickTriggered) // suppressed
    }

    @Test
    fun `click is enabled after post-scroll cooldown`() {
        val now = 1000L
        val handNormal = makeHand(scrollPinched = false, tapPinched = false)
        val handScrollPinched = makeHand(scrollPinched = true, tapPinched = false)
        val handTapPinched = makeHand(scrollPinched = false, tapPinched = true)

        // 1. scroll pinch active
        useCase.execute(handScrollPinched, now)

        // 2. scroll pinch released: requires 4 frames of handNormal to complete release debounce
        useCase.execute(handNormal, now + 33L)
        useCase.execute(handNormal, now + 66L)
        useCase.execute(handNormal, now + 100L)
        val res2 = useCase.execute(handNormal, now + 133L) // scroll released here
        assertFalse(res2.isPinchActive)

        // 3. tap pinch starts after the 1.2s post-scroll cooldown (last intent≈now+100 → >now+1300)
        val res3 = useCase.execute(handTapPinched, now + 1400L)
        assertTrue(res3.isFingerCurled) // not suppressed

        // 4. tap pinch released after 3 stable open frames
        useCase.execute(handNormal, now + 1500L)
        useCase.execute(handNormal, now + 1533L)
        val res4 = useCase.execute(handNormal, now + 1566L)
        assertTrue(res4.isClickTriggered) // triggered successfully!
    }

    @Test
    fun `small fingertip jitter does not move cursor while stationary`() {
        var nowNs = 1_000_000_000L
        val localUseCase = ProcessHandLandmarksUseCase(
            cursorFilter = LowPassFilter2D(clockNanos = { nowNs })
        )
        val first = localUseCase.execute(makeJitterHand(indexTipX = 0.500f), 1000L)
        nowNs += 33_000_000L
        val jitter = localUseCase.execute(makeJitterHand(indexTipX = 0.512f), 1033L)

        assertEquals(first.cursorX, jitter.cursorX, 0.0001f)
        assertEquals(first.cursorY, jitter.cursorY, 0.0001f)
    }

    @Test
    fun `larger intentional movement releases stationary lock`() {
        var nowNs = 1_000_000_000L
        val localUseCase = ProcessHandLandmarksUseCase(
            cursorFilter = LowPassFilter2D(clockNanos = { nowNs })
        )
        val first = localUseCase.execute(makeJitterHand(indexTipX = 0.500f), 1000L)
        nowNs += 33_000_000L
        val moved = localUseCase.execute(makeJitterHand(indexTipX = 0.620f), 1033L)

        assertTrue(kotlin.math.abs(moved.cursorX - first.cursorX) > 0.01f)
    }

    @Test
    fun `tap click fires even when middle finger is held next to index`() {
        val now = 1000L
        val handNormal = makeHand(scrollPinched = false, tapPinched = false)
        val handPinchMiddleClose = makeTapHandWithMiddleNextToIndex()

        useCase.execute(handNormal, now)
        // 엄지+검지 핀치(클릭 자세)인데 중지가 검지 바로 옆에 붙어 있음
        val res2 = useCase.execute(handPinchMiddleClose, now + 33L)
        assertTrue("중지가 검지 옆이어도 클릭 핀치는 인식되어야 한다", res2.isFingerCurled)
        useCase.execute(handPinchMiddleClose, now + 100L)
        // 해제 → 클릭 발동(검지+중지 veto가 클릭을 막으면 안 됨)
        useCase.execute(handNormal, now + 160L)
        useCase.execute(handNormal, now + 193L)
        val res = useCase.execute(handNormal, now + 226L)
        assertTrue("중지가 검지 옆에 있어도 클릭이 발동해야 한다", res.isClickTriggered)
    }

    @Test
    fun `scroll pinch does not advance macro hold`() {
        val now = 1000L
        val uc = ProcessHandLandmarksUseCase()
        val armed = setOf(com.eunsik.aura.domain.macro.MacroTriggerGesture.V_SIGN)
        val scrollPinch = makeHand(scrollPinched = true, tapPinched = false)
        // 스크롤 핀치를 길게 유지해도 V 매크로는 발동하면 안 됨
        var fired = false
        var t = now
        repeat(40) {
            val r = uc.execute(scrollPinch, t, armed)
            if (r.triggerJustFired) fired = true
            t += 33L
        }
        assertFalse("스크롤 핀치 중 매크로가 발동하면 안 된다", fired)
    }

    @Test
    fun `macro hold suppresses tap and scroll output`() {
        val now = 1000L
        val uc = ProcessHandLandmarksUseCase()
        val armed = setOf(com.eunsik.aura.domain.macro.MacroTriggerGesture.V_SIGN)
        val vHand = makeVHand()
        var t = now
        var sawSuppressed = false
        repeat(30) {
            val r = uc.execute(vHand, t, armed)
            if (r.activeTriggerGesture != com.eunsik.aura.domain.macro.MacroTriggerGesture.NONE) {
                assertFalse(r.isScrollActive)
                assertFalse(r.isClickTriggered)
                sawSuppressed = true
            }
            t += 33L
        }
        assertTrue("V 홀드 동안 출력 억제가 관측되어야 한다", sawSuppressed)
    }

    /** 검지+중지를 곧게 펴고 손끝을 충분히 벌린 V 손(스크롤로 안 잡힘). */
    private fun makeVHand(): HandLandmarks {
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)
        p[5] = FingerPoint(0.45f, 0.62f); p[6] = FingerPoint(0.43f, 0.5f); p[7] = FingerPoint(0.41f, 0.4f); p[8] = FingerPoint(0.39f, 0.30f)
        p[9] = FingerPoint(0.55f, 0.62f); p[10] = FingerPoint(0.58f, 0.5f); p[11] = FingerPoint(0.60f, 0.4f); p[12] = FingerPoint(0.62f, 0.30f)
        p[13] = FingerPoint(0.6f, 0.62f); p[14] = FingerPoint(0.6f, 0.56f); p[15] = FingerPoint(0.6f, 0.6f); p[16] = FingerPoint(0.6f, 0.63f)
        p[17] = FingerPoint(0.66f, 0.62f); p[18] = FingerPoint(0.66f, 0.57f); p[19] = FingerPoint(0.66f, 0.6f); p[20] = FingerPoint(0.66f, 0.63f)
        return HandLandmarks(indexFingerTip = p[8], points = p, isHandDetected = true, logicalWidth = 100, logicalHeight = 100)
    }

    /** 엄지+검지 핀치(클릭) + 중지를 검지 바로 옆에 붙인 손. */
    private fun makeTapHandWithMiddleNextToIndex(): HandLandmarks {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f, 0.8f)   // wrist
        points[5] = FingerPoint(0.5f, 0.6f)   // indexMcp -> handSize 0.2
        points[6] = FingerPoint(0.5f, 0.53f)
        points[7] = FingerPoint(0.5f, 0.46f)
        points[8] = FingerPoint(0.5f, 0.4f)   // indexTip
        points[3] = FingerPoint(0.5f, 0.46f)
        points[4] = FingerPoint(0.5f, 0.44f)  // thumbTip near index (pinch, normDist 0.20)
        // 중지를 검지 바로 옆에 (tip 거리 ~0.11 < veto 0.35)
        points[9] = FingerPoint(0.52f, 0.6f)
        points[10] = FingerPoint(0.515f, 0.53f)
        points[11] = FingerPoint(0.508f, 0.46f)
        points[12] = FingerPoint(0.52f, 0.41f)
        points[13] = FingerPoint(0.75f, 0.6f) // ring extended
        points[16] = FingerPoint(0.75f, 0.4f)
        return HandLandmarks(
            indexFingerTip = points[8],
            points = points,
            sourceRotationDegrees = 0,
            isHandDetected = true
        )
    }

    private fun makeHand(scrollPinched: Boolean, tapPinched: Boolean): HandLandmarks {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f, 0.8f)  // wrist
        points[5] = FingerPoint(0.5f, 0.6f)  // indexMcp -> handSize = 0.2f
        points[6] = FingerPoint(0.5f, 0.53f)
        points[7] = FingerPoint(0.5f, 0.46f)
        points[8] = FingerPoint(0.5f, 0.4f)  // indexTip

        // Tap Pinch: Thumb(4) & IndexTip(8)
        points[3] = if (tapPinched) {
            FingerPoint(0.5f, 0.46f)
        } else {
            FingerPoint(0.5f, 0.60f)
        }
        points[4] = if (tapPinched) {
            FingerPoint(0.5f, 0.44f) // dist = 0.04 (normDist = 0.20 < 0.36)
        } else {
            FingerPoint(0.5f, 0.55f) // dist = 0.15 (normDist = 0.75 > 0.58)
        }

        // Scroll Pinch: IndexTip(8) & MiddleTip(12)
        if (scrollPinched) {
            points[9] = FingerPoint(0.52f, 0.6f)  // middleMcp
            points[10] = FingerPoint(0.515f, 0.53f)
            points[11] = FingerPoint(0.508f, 0.46f)
            points[12] = FingerPoint(0.5f, 0.42f) // dist = 0.02 (normDist = 0.10 < 0.28)
        } else {
            points[9] = FingerPoint(0.65f, 0.6f)  // middleMcp
            points[10] = FingerPoint(0.65f, 0.53f)
            points[11] = FingerPoint(0.65f, 0.46f)
            points[12] = FingerPoint(0.65f, 0.40f) // dist = 0.15 (normDist = 0.75 > 0.58)
        }
        
        points[13] = FingerPoint(0.75f, 0.6f)  // ringMcp
        points[16] = FingerPoint(0.75f, 0.40f) // ringTip (always extended)

        return HandLandmarks(
            indexFingerTip = points[8],
            points = points,
            sourceRotationDegrees = 0,
            isHandDetected = true
        )
    }

    private fun makeJitterHand(indexTipX: Float): HandLandmarks {
        val points = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        points[0] = FingerPoint(0.5f, 0.8f)
        points[5] = FingerPoint(0.5f, 0.6f)
        points[6] = FingerPoint(0.5f, 0.52f)
        points[7] = FingerPoint(0.5f, 0.46f)
        points[8] = FingerPoint(indexTipX, 0.4f)
        points[3] = FingerPoint(0.42f, 0.60f)
        points[4] = FingerPoint(0.5f, 0.56f)
        points[9] = FingerPoint(0.65f, 0.6f)
        points[12] = FingerPoint(0.65f, 0.40f)
        points[13] = FingerPoint(0.75f, 0.6f)
        points[16] = FingerPoint(0.75f, 0.40f)
        return HandLandmarks(
            indexFingerTip = points[8],
            points = points,
            sourceRotationDegrees = 0,
            isHandDetected = true
        )
    }
}
