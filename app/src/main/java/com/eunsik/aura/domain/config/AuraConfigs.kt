package com.eunsik.aura.domain.config

data class GestureConfig(
    val pinchEnterThreshold: Float = 0.06f,
    val pinchExitThreshold: Float = 0.085f,
    val holdDurationMs: Long = 500L,
    val debounceMs: Long = 700L,
    val stableMoveThreshold: Float = 0.018f
)

data class AnalysisConfig(
    /**
     * 손 추적 중 목표 최소 간격(ms). 기기가 따라오면 이에 가깝게 스케줄(약 58fps 상한).
     */
    val targetActiveIntervalMs: Long = 17L,
    /**
     * 처리가 무거울 때 간격을 늘릴 수 있는 상한. 넘치면 큐 적체·불규칙 끊김이 커짐.
     */
    val activeCeilIntervalMs: Long = 40L,
    /** 손 미검출 시 CPU·발열 절감 */
    val idleIntervalMs: Long = 80L,
    /**
     * true: 최근 프레임 처리 시간(EMA)에 맞춰 간격을 자동 조절. 버벅임(처리 < 간격) 완화.
     */
    val adaptiveLoadBalance: Boolean = true,
    val processTimeEmaAlpha: Float = 0.22f,
    val processingBudgetMultiplier: Float = 1.2f,
    val schedulePaddingMs: Long = 3L,
    val noHandThresholdFrames: Int = 8
)
