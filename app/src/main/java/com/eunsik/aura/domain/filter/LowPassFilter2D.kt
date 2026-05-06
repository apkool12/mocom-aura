package com.eunsik.aura.domain.filter

import com.eunsik.aura.domain.model.FingerPoint

/**
 * 커서 떨림 완화를 위한 2D 저역통과 필터.
 */
class LowPassFilter2D(
    private val alpha: Float = 0.28f
) {
    private var last: FingerPoint? = null

    fun apply(input: FingerPoint): FingerPoint {
        val prev = last
        if (prev == null) {
            last = input
            return input
        }
        val output = FingerPoint(
            x = prev.x + alpha * (input.x - prev.x),
            y = prev.y + alpha * (input.y - prev.y)
        )
        last = output
        return output
    }
}
