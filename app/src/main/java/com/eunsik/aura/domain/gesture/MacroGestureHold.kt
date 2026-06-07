package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.macro.MacroTriggerGesture

/**
 * 매크로 트리거 손모양을 [holdMs] 동안 "유지"했는지 판정한다.
 *
 * ## 깜빡임(flicker) 내성 — 매크로가 안 잡히던 핵심 원인 수정
 * 실제 손은 미세하게 흔들려 곧음 값이 임계 근처에서 진동하고, MediaPipe도 프레임마다
 * 순간적으로 손을 놓치거나 다른 값을 낼 수 있다. 기존 로직은 한 프레임이라도 NONE이 끼면
 * 유지 타이머를 즉시 리셋해, 600ms를 채우기 전에 계속 초기화되어 매크로가 거의 발동하지 못했다.
 *
 * 이 클래스는 활성 제스처가 잠깐(<= [graceMs]) NONE/딴 값으로 깜빡여도 유지를 끊지 않고,
 * 그 시간이 [graceMs]를 넘어서야 비로소 리셋한다. 한 번 발동하면 같은 유지 동안 재발동하지 않는다.
 */
class MacroGestureHold(
    private val holdMs: Long = 600L,
    private val graceMs: Long = 250L
) {
    data class State(
        /** 현재 유지 중으로 인정되는 제스처(없으면 NONE) */
        val activeGesture: MacroTriggerGesture,
        /** 유지 진행도 0~1 */
        val progress: Float,
        /** 이 프레임에 holdMs를 충족해 "발동"했는지(원샷) */
        val justFired: Boolean
    )

    private var activeGesture: MacroTriggerGesture = MacroTriggerGesture.NONE
    private var holdStartMs: Long = 0L
    private var lastSeenMs: Long = 0L
    private var fired: Boolean = false

    fun update(detected: MacroTriggerGesture, nowMs: Long): State {
        if (detected != MacroTriggerGesture.NONE) {
            if (detected == activeGesture) {
                lastSeenMs = nowMs
            } else {
                // 새 제스처 시작
                activeGesture = detected
                holdStartMs = nowMs
                lastSeenMs = nowMs
                fired = false
            }
        } else {
            // NONE: 유예 시간 안의 깜빡임이면 유지를 끊지 않는다.
            if (activeGesture != MacroTriggerGesture.NONE && nowMs - lastSeenMs > graceMs) {
                reset()
            }
        }

        if (activeGesture == MacroTriggerGesture.NONE) {
            return State(MacroTriggerGesture.NONE, 0f, false)
        }
        val elapsed = nowMs - holdStartMs
        val progress = (elapsed.toFloat() / holdMs.toFloat()).coerceIn(0f, 1f)
        val justFired = !fired && elapsed >= holdMs
        if (justFired) fired = true
        return State(activeGesture, progress, justFired)
    }

    fun reset() {
        activeGesture = MacroTriggerGesture.NONE
        holdStartMs = 0L
        lastSeenMs = 0L
        fired = false
    }
}
