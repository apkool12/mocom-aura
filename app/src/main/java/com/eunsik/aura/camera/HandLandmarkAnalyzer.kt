package com.eunsik.aura.camera

import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.eunsik.aura.data.hand.AnalysisRoi
import com.eunsik.aura.data.hand.HandLandmarkSource
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.domain.model.HandLandmarks

/**
 * CameraX ImageAnalysis 진입점.
 * - 프레임 주기 제한(적응형: 처리 EMA 기반으로 간격 가변 → 큐 적체·버벅임 완화)
 * - MediaPipe에는 풀프레임을 전달해 재획득률을 우선한다.
 * - 기본 성능 로그 수집
 */
class HandLandmarkAnalyzer(
    private val handSource: HandLandmarkSource,
    private val config: AnalysisConfig = AnalysisConfig(),
    private val loadScaleProvider: () -> Float = { 1f },
    private val onMetrics: (AnalyzerMetrics) -> Unit = {},
    private val onLandmarks: (HandLandmarks?) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedMs: Long = 0L
    private val fullRoi: AnalysisRoi = AnalysisRoi(0f, 0f, 1f, 1f)
    private var roi: AnalysisRoi = fullRoi
    private var frameCount: Long = 0L
    private var droppedCount: Long = 0L
    private var skippedCount: Long = 0L
    private var detectedRecently = false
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
            skippedCount++
            image.close()
            return
        }
        val submitted = runCatching {
            handSource.submit(image, fullRoi) { detected, elapsed ->
                handleResult(detected, elapsed)
            }
        }.onFailure { Log.e("AuraAnalyzer", "landmark detection submit failed", it) }
            .getOrDefault(false)
        if (submitted) {
            lastAnalyzedMs = now
        } else {
            droppedCount++
            lastAnalyzedMs = now
        }
        image.close()
    }

    @Synchronized
    private fun handleResult(detected: HandLandmarks?, elapsed: Long) {
        val a = config.processTimeEmaAlpha.coerceIn(0.05f, 0.5f)
        processEmaMs = processEmaMs * (1f - a) + elapsed.toFloat() * a
        processEmaMs = processEmaMs.coerceIn(4f, 120f)

        detectedRecently = detected != null
        if (detected != null) {
            roi = fullRoi
        } else {
            roi = fullRoi
        }

        frameCount++
        val metrics = AnalyzerMetrics(
            frameCount = frameCount,
            droppedFrames = droppedCount,
            skippedFrames = skippedCount,
            lastProcessMs = elapsed,
            roi = roi,
            effectiveIntervalMs = intervalMs(),
            processEmaMs = processEmaMs,
            retriedInFrame = false
        )
        if (frameCount % METRICS_SAMPLE_INTERVAL == 0L) {
            onMetrics(metrics)
        }
        onLandmarks(detected)
    }

    private companion object {
        /** ~2.8s@30fps — onMetrics/성능 전이 호출 빈도↓(발열·메인 핸들러 부하 완화) */
        const val METRICS_SAMPLE_INTERVAL = 90L
    }
}

data class AnalyzerMetrics(
    val frameCount: Long,
    val droppedFrames: Long,
    val skippedFrames: Long = 0L,
    val lastProcessMs: Long,
    val roi: AnalysisRoi,
    val effectiveIntervalMs: Long = 0L,
    val processEmaMs: Float = 0f,
    val retriedInFrame: Boolean = false
)
