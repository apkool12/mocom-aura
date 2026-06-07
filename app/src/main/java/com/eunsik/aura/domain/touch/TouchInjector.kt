package com.eunsik.aura.domain.touch

data class TouchInjectionResult(
    val accepted: Boolean,
    val reason: String? = null
)

interface TouchInjector {
    fun tapNormalized(x: Float, y: Float): TouchInjectionResult

    /**
     * 화면 중앙 기준으로 [velocityX]/[velocityY](−1..1) 방향으로 스와이프 제스처를 주입한다.
     * 실제 픽셀 이동 거리는 구현체에서 결정한다.
     */
    fun scrollNormalized(velocityX: Float, velocityY: Float): TouchInjectionResult
}
