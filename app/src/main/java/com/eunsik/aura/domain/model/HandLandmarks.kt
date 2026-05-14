package com.eunsik.aura.domain.model

import androidx.camera.view.transform.OutputTransform

data class FingerPoint(
    val x: Float,
    val y: Float
)

@androidx.camera.view.TransformExperimental
data class HandLandmarks(
    val indexFingerTip: FingerPoint,
    val thumbTip: FingerPoint,
    /** MediaPipe 21-point hand landmark order. Empty when a fallback source cannot provide joints. */
    val points: List<FingerPoint> = emptyList(),
    val sourceRotationDegrees: Int = 0,
    val isHandDetected: Boolean = true,
    /**
     * MediaPipe가 좌표를 반환한 기준이 되는 논리 해상도.
     * 원시 카메라 프레임이 rotationDegrees=90/270으로 회전된 후의
     * 표시 기준 폭 × 높이 (= 원시의 height × width 교환 적용 후 값).
     * normToPreviewOffset의 FIT_CENTER 계산에 이 값을 사용해야 스켈레톤이
     * PiP 미리보기 영역과 일치한다.
     * 0 이면 미확정(폴백 경로)으로 미사용 중.
     */
    val logicalWidth: Int = 0,
    val logicalHeight: Int = 0,
    val sourceOutputTransform: OutputTransform? = null
)

object HandLandmarkTopology {
    const val LANDMARK_COUNT = 21

    val connections: List<Pair<Int, Int>> = listOf(
        0 to 1, 1 to 2, 2 to 3, 3 to 4,
        0 to 5, 5 to 6, 6 to 7, 7 to 8,
        5 to 9, 9 to 10, 10 to 11, 11 to 12,
        9 to 13, 13 to 14, 14 to 15, 15 to 16,
        13 to 17, 17 to 18, 18 to 19, 19 to 20,
        0 to 17
    )
}

enum class HandRecognitionState {
    NO_HAND,
    TRACKING,
    CLICK_READY,
    CLICKED
}
