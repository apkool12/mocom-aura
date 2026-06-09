package com.eunsik.aura.domain.model

data class FingerPoint(
    val x: Float,
    val y: Float
)

/** MediaPipe world landmark: hand-center 원점, 미터 단위 3D 좌표. 자세 불변 기하 계산용. */
data class Landmark3(
    val x: Float,
    val y: Float,
    val z: Float
)

data class HandLandmarks(
    val indexFingerTip: FingerPoint,
    /** MediaPipe 21-point hand landmark order. Empty when a fallback source cannot provide joints. */
    val points: List<FingerPoint> = emptyList(),
    /** MediaPipe world landmarks (3D, 미터). 비어 있으면 2D 폴백. */
    val worldPoints: List<Landmark3> = emptyList(),
    val sourceRotationDegrees: Int = 0,
    val isHandDetected: Boolean = true,
    val logicalWidth: Int = 0,
    val logicalHeight: Int = 0
)

object HandLandmarkTopology {
    const val LANDMARK_COUNT = 21
    val CONNECTIONS: List<Pair<Int, Int>> = listOf(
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
    CLICKED,
    /** 검지+중지 핀치 스크롤 제스처 활성 상태 */
    SCROLL_ACTIVE
}
