package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.macro.MacroTriggerGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroGestureHoldTest {

    @Test
    fun `fires once after holding for holdMs`() {
        val hold = MacroGestureHold(holdMs = 600L, graceMs = 250L)
        var fired = 0
        var t = 0L
        // V를 700ms 연속 유지 (33ms 간격)
        while (t <= 700L) {
            if (hold.update(MacroTriggerGesture.V_SIGN, t).justFired) fired++
            t += 33L
        }
        assertEquals("정확히 1회 발동해야 한다", 1, fired)
    }

    @Test
    fun `brief NONE flicker during hold does not reset the timer`() {
        val hold = MacroGestureHold(holdMs = 600L, graceMs = 250L)
        var fired = 0
        var t = 0L
        while (t <= 700L) {
            // 300ms 부근에서 한 프레임 NONE 깜빡임(노이즈) 주입
            val g = if (t in 297L..303L) MacroTriggerGesture.NONE else MacroTriggerGesture.V_SIGN
            if (hold.update(g, t).justFired) fired++
            t += 33L
        }
        // 깜빡임을 흡수하고 여전히 600ms를 채워 1회 발동해야 한다.
        assertEquals(1, fired)
    }

    @Test
    fun `long NONE gap beyond grace resets the hold`() {
        val hold = MacroGestureHold(holdMs = 600L, graceMs = 250L)
        // 400ms 유지하다가
        hold.update(MacroTriggerGesture.V_SIGN, 0L)
        hold.update(MacroTriggerGesture.V_SIGN, 400L)
        // grace(250ms)를 넘는 공백
        hold.update(MacroTriggerGesture.NONE, 700L)
        // 다시 V를 잡아도 타이머가 리셋되어 즉시 발동하지 않아야 한다
        val s1 = hold.update(MacroTriggerGesture.V_SIGN, 740L)
        assertFalse(s1.justFired)
        assertTrue(s1.progress < 0.5f)
        // 새로 600ms를 채워야 발동
        val s2 = hold.update(MacroTriggerGesture.V_SIGN, 740L + 620L)
        assertTrue(s2.justFired)
    }

    @Test
    fun `does not fire twice while gesture held continuously`() {
        val hold = MacroGestureHold(holdMs = 600L, graceMs = 250L)
        var fired = 0
        var t = 0L
        while (t <= 2000L) {
            if (hold.update(MacroTriggerGesture.THUMB_UP, t).justFired) fired++
            t += 33L
        }
        assertEquals("길게 유지해도 1회만 발동", 1, fired)
    }

    @Test
    fun `switching gesture restarts the hold`() {
        val hold = MacroGestureHold(holdMs = 600L, graceMs = 250L)
        hold.update(MacroTriggerGesture.V_SIGN, 0L)
        hold.update(MacroTriggerGesture.V_SIGN, 400L)
        // 다른 제스처로 전환 → 타이머 재시작
        val s = hold.update(MacroTriggerGesture.THUMB_UP, 420L)
        assertFalse(s.justFired)
        assertEquals(MacroTriggerGesture.THUMB_UP, s.activeGesture)
        assertTrue(s.progress < 0.2f)
    }
}
