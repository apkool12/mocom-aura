package com.eunsik.aura.domain.usecase

import com.eunsik.aura.domain.filter.LowPassFilter2D
import com.eunsik.aura.domain.gesture.GestureDetector
import com.eunsik.aura.domain.gesture.GestureStateMachine
import com.eunsik.aura.domain.gesture.IndexTapGestureDetector
import com.eunsik.aura.domain.gesture.ScrollGestureDetector
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.HandRecognitionState

data class TrackingDecision(
    val recognitionState: HandRecognitionState,
    val isPinching: Boolean,
    val isClickTriggered: Boolean,
    val cursorX: Float,
    val cursorY: Float,
    val scrollDirection: ScrollGestureDetector.ScrollDirection = ScrollGestureDetector.ScrollDirection.NONE,
    val scrollDistance: Float = 0f
)

class ProcessHandLandmarksUseCase(
    private val detector: GestureDetector,
    private val tapDetector: IndexTapGestureDetector = IndexTapGestureDetector(),
    private val scrollDetector: ScrollGestureDetector = ScrollGestureDetector(),
    private val stateMachine: GestureStateMachine = GestureStateMachine(),
    private val cursorFilter: LowPassFilter2D = LowPassFilter2D()
) {
    fun execute(landmarks: HandLandmarks, nowMs: Long): TrackingDecision {
        val hasFullPoints = landmarks.points.size >= HandLandmarkTopology.LANDMARK_COUNT

        val isPinching: Boolean
        val isClickTriggered: Boolean
        val rawTip: FingerPoint
        var scrollDirection = ScrollGestureDetector.ScrollDirection.NONE
        var scrollDistance = 0f

        if (hasFullPoints) {
            val tapResult = tapDetector.process(landmarks.points, nowMs)
            isPinching = tapResult.isCurled
            isClickTriggered = tapResult.isTapTriggered
            rawTip = tapResult.indexTip

            if (!isPinching && !isClickTriggered) {
                val scrollResult = scrollDetector.process(landmarks.points, nowMs)
                scrollDirection = scrollResult.direction
                scrollDistance = scrollResult.distance
            }
        } else {
            val result = detector.process(
                thumbTip = landmarks.thumbTip,
                indexFingerTip = landmarks.indexFingerTip,
                currentTimeMs = nowMs
            )
            isPinching = result.isPinching
            isClickTriggered = result.isClickTriggered
            rawTip = result.smoothedIndexTip
        }

        val cursorTip = rawPointToDisplayPoint(rawTip, landmarks.sourceRotationDegrees)
        val filtered = cursorFilter.apply(cursorTip)
        val state = stateMachine.transition(
            handDetected = landmarks.isHandDetected,
            isPinching = isPinching,
            clickTriggered = isClickTriggered
        )
        return TrackingDecision(
            recognitionState = state,
            isPinching = isPinching,
            isClickTriggered = isClickTriggered,
            cursorX = filtered.x,
            cursorY = filtered.y,
            scrollDirection = scrollDirection,
            scrollDistance = scrollDistance
        )
    }

    private fun rawPointToDisplayPoint(point: FingerPoint, rotationDegrees: Int): FingerPoint {
        val displayPoint = when ((rotationDegrees % 360 + 360) % 360) {
            90 -> FingerPoint(
                x = 1f - point.y,
                y = point.x
            )
            270 -> FingerPoint(
                x = point.y,
                y = 1f - point.x
            )
            180 -> FingerPoint(
                x = 1f - point.x,
                y = 1f - point.y
            )
            else -> point
        }
        return FingerPoint(
            x = 1f - displayPoint.x,
            y = displayPoint.y
        )
    }
}
