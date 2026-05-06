package com.eunsik.aura.data.hand

import androidx.camera.core.ImageProxy
import com.eunsik.aura.domain.model.HandLandmarks

/**
 * CameraX Analyzer가 프레임을 전달하면, 구현체가 손 랜드마크를 계산해 반환한다.
 * - MediaPipeHandsLandmarkSource: 실제 인식 엔진 연결 지점
 * - 향후 ML Kit/타 모델로 대체 가능
 */
fun interface HandLandmarkSource {
    fun detect(image: ImageProxy, roi: AnalysisRoi): HandLandmarks?
}

/**
 * 분석 영역(ROI)을 0~1 정규화 좌표로 표현.
 */
data class AnalysisRoi(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    companion object {
        val Full = AnalysisRoi(0f, 0f, 1f, 1f)
    }
}
