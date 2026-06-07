package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.HandRecognitionState

/**
 * 제스처 상태 전이를 명시적으로 관리한다.
 * UI가 단순 bool 조합에 의존하지 않도록 상태머신으로 고정한다.
 */
class GestureStateMachine {
    private var current: HandRecognitionState = HandRecognitionState.NO_HAND

    fun transition(
        handDetected: Boolean,
        gestureActive: Boolean,
        clickTriggered: Boolean,
        scrollActive: Boolean = false
    ): HandRecognitionState {
        current = when {
            !handDetected  -> HandRecognitionState.NO_HAND
            clickTriggered -> HandRecognitionState.CLICKED
            scrollActive   -> HandRecognitionState.SCROLL_ACTIVE
            gestureActive  -> HandRecognitionState.CLICK_READY
            else           -> HandRecognitionState.TRACKING
        }
        return current
    }
}
