package com.eunsik.aura.camera

import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.eunsik.aura.data.hand.AnalysisRoi
import com.eunsik.aura.data.hand.HandLandmarkSource
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.domain.model.HandLandmarks
import kotlin.system.measureTimeMillis

/**
 * CameraX ImageAnalysis 진입점.
 * - 프레임 주기 제한(적응형: 처리 EMA 기반으로 간격 가변 → 큐 적체·버벅임 완화)
 * - ROI 기반 분석 영역 전달
 * - 기본 성능 로그 수집
 */
class HandLandmarkAnalyzer(
    private val handSource: HandLandmarkSource,
    private val config: AnalysisConfig = AnalysisConfig(),
    private val loadScaleProvider: () -> Float = { 1f },
    private val onMetrics: (AnalyzerMetrics) -> Unit = {},
    private val onAnalysisFrameSize: ((Int, Int) -> Unit)? = null,
    private val onLandmarks: (HandLandmarks?) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedMs: Long = 0L
    private val defaultRoi: AnalysisRoi = AnalysisRoi(0.12f, 0.10f, 0.88f, 0.86f)
    private val fullRoi: AnalysisRoi = AnalysisRoi(0f, 0f, 1f, 1f)
    private var roi: AnalysisRoi = defaultRoi
    private var frameCount: Long = 0L
    private var droppedCount: Long = 0L
    private var detectedRecently = false
    private var noDetectStreak: Int = 0
    /** 최근 detect 소요 시간 지수평균(ms) — 스케줄 간격 산출에 사용 */
    private var processEmaMs: Float = 14f

    private fun intervalMs(): Long {
        val base = if (detectedRecently) {
            activeIntervalDynamic()
        } else {
            config.idleIntervalMs
        }
        val scale = loadScaleProvider().coerceIn(1f, 3f)
        return (base.toFloat() * scale).toLong().coerceAtLeast(base)
    }

    private fun activeIntervalDynamic(): Long {
        if (!config.adaptiveLoadBalance) {
            return config.targetActiveIntervalMs
        }
        val budget = (processEmaMs * config.processingBudgetMultiplier).toLong() +
            config.schedulePaddingMs
        return kotlin.math.max(config.targetActiveIntervalMs, budget)
            .coerceAtMost(config.activeCeilIntervalMs)
    }

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastAnalyzedMs < intervalMs()) {
            droppedCount++
            image.close()
            return
        }
        lastAnalyzedMs = now
        onAnalysisFrameSize?.invoke(image.width, image.height)

        var detected: HandLandmarks? = null
        var retried = false
        val elapsed = measureTimeMillis {
            detected = runCatching { handSource.detect(image, fullRoi) }
                .onFailure { Log.e("AuraAnalyzer", "landmark detection failed", it) }
                .getOrNull()
        }
        val a = config.processTimeEmaAlpha.coerceIn(0.05f, 0.5f)
        processEmaMs = processEmaMs * (1f - a) + elapsed.toFloat() * a
        processEmaMs = processEmaMs.coerceIn(4f, 120f)

        try {
            detectedRecently = detected != null
            if (detected != null) {
                noDetectStreak = 0
                // 이전 손 위치를 기준으로 ROI를 살짝 따라가게 해서 분석량을 줄인다.
                val x = detected!!.indexFingerTip.x
                val y = detected!!.indexFingerTip.y
                // ROI가 과도하게 작아지면 손이 조금만 튀어도 곧바로 미검출로 떨어짐 → 최소 폭/높이를 보장.
                val halfW = 0.33f
                val halfH = 0.30f
                roi = AnalysisRoi(
                    left = (x - halfW).coerceIn(0f, 1f),
                    top = (y - halfH).coerceIn(0f, 1f),
                    right = (x + halfW).coerceIn(0f, 1f),
                    bottom = (y + halfH).coerceIn(0f, 1f)
                )
            } else {
                noDetectStreak++
                // 연속 미검출이 발생하면 ROI를 빠르게 넓혀서 재획득 확률을 올린다.
                roi = when {
                    noDetectStreak >= 5 -> fullRoi
                    noDetectStreak >= 2 -> defaultRoi
                    else -> roi
                }
            }

            frameCount++
            val scheduledInterval = intervalMs()
            val metrics = AnalyzerMetrics(
                frameCount = frameCount,
                droppedFrames = droppedCount,
                lastProcessMs = elapsed,
                roi = roi,
                effectiveIntervalMs = scheduledInterval,
                processEmaMs = processEmaMs,
                retriedInFrame = retried
            )
            onMetrics(metrics)
            if (frameCount % 45L == 0L) {
                Log.d("AuraAnalyzer", metrics.toString())
            }

            onLandmarks(detected)
        } finally {
            image.close()
        }
    }
}

data class AnalyzerMetrics(
    val frameCount: Long,
    val droppedFrames: Long,
    val lastProcessMs: Long,
    val roi: AnalysisRoi,
    val effectiveIntervalMs: Long = 0L,
    val processEmaMs: Float = 0f,
    val retriedInFrame: Boolean = false
)
