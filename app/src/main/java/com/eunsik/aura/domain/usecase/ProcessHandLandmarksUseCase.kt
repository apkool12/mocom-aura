package com.eunsik.aura.domain.usecase

import com.eunsik.aura.domain.filter.LowPassFilter2D
import com.eunsik.aura.domain.gesture.GestureDetector
import com.eunsik.aura.domain.gesture.GestureStateMachine
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.HandRecognitionState

data class TrackingDecision(
    val recognitionState: HandRecognitionState,
    val isPinching: Boolean,
    val isClickTriggered: Boolean,
    val cursorX: Float,
    val cursorY: Float
)

class ProcessHandLandmarksUseCase(
    private val detector: GestureDetector,
    private val stateMachine: GestureStateMachine = GestureStateMachine(),
    private val cursorFilter: LowPassFilter2D = LowPassFilter2D()
) {
    fun execute(landmarks: HandLandmarks, nowMs: Long): TrackingDecision {
        val result = detector.process(
            thumbTip = landmarks.thumbTip,
            indexFingerTip = landmarks.indexFingerTip,
            currentTimeMs = nowMs
        )
        val filtered = cursorFilter.apply(
            FingerPoint(result.smoothedIndexTip.x, result.smoothedIndexTip.y)
        )
        val state = stateMachine.transition(
            handDetected = landmarks.isHandDetected,
            isPinching = result.isPinching,
            clickTriggered = result.isClickTriggered
        )
        return TrackingDecision(
            recognitionState = state,
            isPinching = result.isPinching,
            isClickTriggered = result.isClickTriggered,
            cursorX = filtered.x,
            cursorY = filtered.y
        )
    }
}
