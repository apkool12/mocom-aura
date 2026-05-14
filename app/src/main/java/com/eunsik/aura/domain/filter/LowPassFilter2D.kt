package com.eunsik.aura.domain.filter

import com.eunsik.aura.domain.model.FingerPoint

/**
 * One Euro Filter 기반 2D 커서 필터.
 * - 저속 이동: 노이즈 억제(더 부드럽게)
 * - 고속 이동: 지연 감소(더 빠르게 추적)
 */
class LowPassFilter2D(
    private val minCutoff: Float = 1.2f,
    private val beta: Float = 0.30f,
    private val dCutoff: Float = 1.0f,
    private val clockNanos: () -> Long = { System.nanoTime() }
) {
    private var prevPoint: FingerPoint? = null
    private var prevDeriv: FingerPoint = FingerPoint(0f, 0f)
    private var prevTimeNs: Long? = null

    fun apply(input: FingerPoint): FingerPoint {
        val nowNs = clockNanos()
        val prev = prevPoint
        if (prev == null) {
            prevPoint = input
            prevTimeNs = nowNs
            prevDeriv = FingerPoint(0f, 0f)
            return input
        }

        val prevNs = prevTimeNs ?: nowNs
        val dt = ((nowNs - prevNs).coerceAtLeast(1_000_000L)).toFloat() / 1_000_000_000f
        val dx = (input.x - prev.x) / dt
        val dy = (input.y - prev.y) / dt

        val dAlpha = alphaForCutoff(dCutoff, dt)
        val deriv = FingerPoint(
            x = lowPass(prevDeriv.x, dx, dAlpha),
            y = lowPass(prevDeriv.y, dy, dAlpha)
        )
        val speed = kotlin.math.hypot(deriv.x, deriv.y)
        val cutoff = (minCutoff + beta * speed).coerceAtLeast(0.1f)
        val alpha = alphaForCutoff(cutoff, dt)

        val filtered = FingerPoint(
            x = lowPass(prev.x, input.x, alpha),
            y = lowPass(prev.y, input.y, alpha)
        )
        prevDeriv = deriv
        prevPoint = filtered
        prevTimeNs = nowNs
        return filtered
    }

    private fun alphaForCutoff(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * Math.PI.toFloat() * cutoff.coerceAtLeast(0.001f))
        return 1f / (1f + tau / dt.coerceAtLeast(0.0005f))
    }

    private fun lowPass(prev: Float, current: Float, alpha: Float): Float {
        val a = alpha.coerceIn(0.01f, 0.99f)
        return prev + a * (current - prev)
    }

    fun reset() {
        prevPoint = null
        prevDeriv = FingerPoint(0f, 0f)
        prevTimeNs = null
    }
}
