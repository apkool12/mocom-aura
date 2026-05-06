package com.eunsik.aura.domain.model

data class FingerPoint(
    val x: Float,
    val y: Float
)

data class HandLandmarks(
    val indexFingerTip: FingerPoint,
    val thumbTip: FingerPoint,
    val isHandDetected: Boolean = true
)

enum class HandRecognitionState {
    NO_HAND,
    TRACKING,
    CLICK_READY,
    CLICKED
}
