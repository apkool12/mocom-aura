package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.config.GestureConfig
import com.eunsik.aura.domain.model.FingerPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureDetectorTest {

    @Test
    fun `pinch hold triggers click once with debounce`() {
        val detector = GestureDetector(
            GestureConfig(
                pinchEnterThreshold = 0.06f,
                pinchExitThreshold = 0.085f,
                holdDurationMs = 500L,
                debounceMs = 700L
            )
        )

        val thumb = FingerPoint(0.50f, 0.50f)
        val index = FingerPoint(0.53f, 0.52f) // distance 약 0.036

        var clicked = false
        var t = 1000L
        repeat(20) {
            val result = detector.process(thumb, index, t)
            clicked = clicked || result.isClickTriggered
            t += 33L
        }
        assertTrue(clicked)

        val immediate = detector.process(thumb, index, t + 66L)
        assertFalse(immediate.isClickTriggered)
    }

    @Test
    fun `non pinch does not trigger click`() {
        val detector = GestureDetector()
        val thumb = FingerPoint(0.1f, 0.1f)
        val index = FingerPoint(0.8f, 0.8f)

        val result = detector.process(thumb, index, currentTimeMs = 1000L)
        assertFalse(result.isPinching)
        assertFalse(result.isClickTriggered)
    }
}
