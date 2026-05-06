package com.eunsik.aura.domain.model

/**
 * 카메라 프레임 -> MediaPipe 입력 변환 전략.
 * FAST: 빠른 속도(해상도 축소), BALANCED: 중간, QUALITY: 정확도 우선
 */
enum class VisionInputMode {
    FAST,
    BALANCED,
    QUALITY
}
