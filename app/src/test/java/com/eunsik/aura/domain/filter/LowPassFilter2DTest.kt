package com.eunsik.aura.domain.filter

import com.eunsik.aura.domain.model.FingerPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowPassFilter2DTest {

    @Test
    fun `identical timestamps (dt zero) never produce NaN or Inf`() {
        val t = 1_000_000_000L
        val filter = LowPassFilter2D(clockNanos = { t }) // 항상 같은 시각 → dt=0
        filter.apply(FingerPoint(0.5f, 0.5f))
        repeat(10) {
            val out = filter.apply(FingerPoint(0.9f, 0.1f))
            assertFalse("x NaN/Inf", out.x.isNaN() || out.x.isInfinite())
            assertFalse("y NaN/Inf", out.y.isNaN() || out.y.isInfinite())
        }
    }

    @Test
    fun `small movement remains smoothed`() {
        var nowNs = 0L
        val filter = LowPassFilter2D(
            minCutoff = 1.2f,
            beta = 0.30f,
            dCutoff = 1.0f,
            clockNanos = { nowNs }
        )

        filter.apply(FingerPoint(0.5f, 0.5f))
        nowNs += 16_000_000L
        val output = filter.apply(FingerPoint(0.51f, 0.5f))

        assertTrue(output.x > 0.5f)
        assertTrue(output.x < 0.51f)
    }

    @Test
    fun `large movement follows input faster`() {
        var nowNs = 0L
        val filter = LowPassFilter2D(
            minCutoff = 1.2f,
            beta = 0.60f,
            dCutoff = 1.0f,
            clockNanos = { nowNs }
        )

        filter.apply(FingerPoint(0.1f, 0.1f))
        nowNs += 16_000_000L
        val output = filter.apply(FingerPoint(0.9f, 0.1f))

        assertTrue(output.x > 0.3f)
        assertTrue(output.x < 0.9f)
    }

    @Test
    fun `reset clears previous state`() {
        var nowNs = 0L
        val filter = LowPassFilter2D(clockNanos = { nowNs })
        filter.apply(FingerPoint(0.2f, 0.2f))
        nowNs += 16_000_000L
        filter.apply(FingerPoint(0.8f, 0.8f))
        filter.reset()
        nowNs += 16_000_000L

        val out = filter.apply(FingerPoint(0.4f, 0.4f))
        assertTrue(out.x == 0.4f && out.y == 0.4f)
    }
}
