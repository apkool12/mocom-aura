package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.HandRecognitionState
import com.eunsik.aura.domain.usecase.TrackingDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PinchScrollDispatchAccumulatorTest {

    @Test
    fun `pinch idle does not dispatch`() {
        val acc = PinchScrollDispatchAccumulator()
        val pinchIdle = decision(isPinchActive = true, isScrollActive = false)
        assertNull(acc.tick(pinchIdle, 0L))
        assertNull(acc.tick(pinchIdle, 100L))
    }

    @Test
    fun `scroll active fires once then latches until deadzone return`() {
        val acc = PinchScrollDispatchAccumulator()
        val scrolling = decision(isPinchActive = true, isScrollActive = true, scrollVelocityY = 0.3f)

        // 첫 스크롤 프레임 → 즉시 1회 발사 (고정 STEP, 아래쪽 양수)
        val first = acc.tick(scrolling, 0L)
        assertNotNull(first)
        assertEquals(PinchScrollDispatchAccumulator.STEP, first!!.second, 0f)
        assertEquals(0f, first.first, 0f)

        // 손을 민 채로 유지 → 추가 발사 차단(래치)
        assertNull(acc.tick(scrolling, 33L))
        assertNull(acc.tick(scrolling, 66L))

        // 중앙(데드존) 복귀 → 래치 해제(재무장)
        val deadzone = decision(isPinchActive = true, isScrollActive = false)
        assertNull(acc.tick(deadzone, 99L))

        // 1초가 지나기 전에는 중앙 복귀 후 다시 밀어도 발사되지 않음(최소 간격)
        assertNull(acc.tick(scrolling, 132L))

        // 1초가 지난 뒤 다시 밀면 또 1회 발사
        val second = acc.tick(scrolling, 1100L)
        assertNotNull(second)
        assertEquals(PinchScrollDispatchAccumulator.STEP, second!!.second, 0f)
    }

    @Test
    fun `horizontal scroll fires on x axis with sign`() {
        val acc = PinchScrollDispatchAccumulator()
        val left = decision(isPinchActive = true, isScrollActive = true, scrollVelocityX = -0.5f)
        val fired = acc.tick(left, 0L)
        assertNotNull(fired)
        assertEquals(-PinchScrollDispatchAccumulator.STEP, fired!!.first, 0f)
        assertEquals(0f, fired.second, 0f)
    }

    @Test
    fun `pinch release re-arms but still respects min interval`() {
        val acc = PinchScrollDispatchAccumulator()
        val scrolling = decision(isPinchActive = true, isScrollActive = true, scrollVelocityX = 0.2f)
        assertNotNull(acc.tick(scrolling, 0L))
        // 핀치 해제 → 래치 해제
        assertNull(acc.tick(decision(isPinchActive = false), 50L))
        // 1초 이전 재핀치+스크롤은 최소 간격에 막힘
        assertNull(acc.tick(scrolling, 100L))
        // 1초 경과 후에는 다시 1회 발사
        assertNotNull(acc.tick(scrolling, 1100L))
    }

    @Test
    fun `min interval blocks immediate second fire after deadzone return`() {
        val acc = PinchScrollDispatchAccumulator()
        val scrolling = decision(isPinchActive = true, isScrollActive = true, scrollVelocityY = 0.4f)
        val deadzone = decision(isPinchActive = true, isScrollActive = false)

        assertNotNull(acc.tick(scrolling, 0L))      // 1회 발사
        assertNull(acc.tick(deadzone, 200L))         // 중앙 복귀(재무장)
        assertNull(acc.tick(scrolling, 400L))        // 0.4초 → 최소 간격 미달, 차단
        assertNotNull(acc.tick(scrolling, 1000L))    // 1초 경과 → 발사
    }

    private fun decision(
        isPinchActive: Boolean,
        isScrollActive: Boolean = false,
        scrollVelocityX: Float = 0f,
        scrollVelocityY: Float = 0f
    ) = TrackingDecision(
        recognitionState = HandRecognitionState.NO_HAND,
        isFingerCurled = false,
        isClickTriggered = false,
        cursorX = 0.5f,
        cursorY = 0.5f,
        isScrollActive = isScrollActive,
        isPinchActive = isPinchActive,
        scrollVelocityX = scrollVelocityX,
        scrollVelocityY = scrollVelocityY
    )
}
