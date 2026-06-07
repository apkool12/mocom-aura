package com.eunsik.aura.domain.config

data class AnalysisConfig(
    /**
     * 손 추적 중 목표 최소 간격(ms).
     * ~30fps(33ms): UI lerp(60fps)가 부드러움 담당, 추론은 발열·지연 균형.
     */
    val targetActiveIntervalMs: Long = 33L,
    /**
     * 처리가 무거울 때 간격 상한. 50ms ≈ 20fps — 발열 구간에서도 추적 유지.
     */
    val activeCeilIntervalMs: Long = 50L,
    /** 손 미검출 시에도 빠르게 재획득한다. 100ms ≈ 10fps palm scan. */
    val idleIntervalMs: Long = 100L,
    /**
     * true: 최근 프레임 처리 시간(EMA)에 맞춰 간격을 자동 조절.
     */
    val adaptiveLoadBalance: Boolean = true,
    /** 0.22: 간격 EMA 반응 완화 — processEma 스파이크 시 간격 요동↓(매끄러움·드롭 완화) */
    val processTimeEmaAlpha: Float = 0.22f,
    /** EMA×배율 + padding: 추론이 길면 간격을 넓혀 큐 적체·발열 완화 */
    val processingBudgetMultiplier: Float = 1.15f,
    /** adaptive submit 여유(ms) — 8ms로 큐 적체·연속 drop 소폭↓ */
    val schedulePaddingMs: Long = 8L,
    val noHandThresholdFrames: Int = 5
)
