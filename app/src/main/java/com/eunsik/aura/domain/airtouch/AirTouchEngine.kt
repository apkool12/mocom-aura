package com.eunsik.aura.domain.airtouch

import com.eunsik.aura.domain.filter.LowPassFilter2D
import com.eunsik.aura.domain.gesture.GestureStateMachine
import com.eunsik.aura.domain.gesture.PinchScrollGestureDetector
import com.eunsik.aura.domain.gesture.ThumbIndexPinchTapDetector
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.OverlayDetailLevel
import com.eunsik.aura.domain.model.PerformanceState
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCase
import com.eunsik.aura.domain.usecase.TrackingDecision

data class AirTouchProfile(
    val visionInputMode: VisionInputMode = VisionInputMode.BALANCED,
    val cursorTuningPreset: CursorTuningPreset = CursorTuningPreset.BALANCED,
    val cursorSmoothingAlpha: Float = 0.42f,
    val autoPerformanceProtectEnabled: Boolean = true,
    val calibrationOffsetX: Float = 0f,
    val calibrationOffsetY: Float = 0f,
    val calibrationScaleX: Float = 1f,
    val calibrationScaleY: Float = 1f,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    /** 스크롤(플링) 감도 0~1. 기본 0.55(첫 시도 성공률↑). 높을수록 더 쉽게 스크롤. */
    val scrollSensitivity: Float = 0.55f,
    /** 클릭(탭) 감도 0~1. 기본 0.6(클릭 누락↓). 높을수록 더 쉽게 탭. */
    val tapSensitivity: Float = 0.6f
)

data class AirTouchRuntimeState(
    val performanceState: PerformanceState = PerformanceState.NORMAL,
    val performancePolicyAction: String = "none",
    val visionInputMode: VisionInputMode = VisionInputMode.BALANCED,
    val cursorTuningPreset: CursorTuningPreset = CursorTuningPreset.BALANCED,
    val overlayDetailLevel: OverlayDetailLevel = OverlayDetailLevel.FULL,
    val analyzerLoadScale: Float = 1f
)

data class AirTouchFrame(
    val decision: TrackingDecision,
    val rawCursorPoint: FingerPoint,
    val calibratedCursorPoint: FingerPoint
)

class AirTouchEngine(
    initialProfile: AirTouchProfile = AirTouchProfile()
) {
    private var profile = initialProfile
    private var performanceState = PerformanceState.NORMAL
    private var performancePolicyAction = "none"
    private var lastPerfStateTransitionMs: Long = 0L
    private var lastPerfPolicyApplyMs: Long = 0L
    private var lastFrameCount = 0L
    private var lastDroppedFrames = 0L
    private var processUseCase = createUseCase(
        smoothingAlpha = initialProfile.cursorSmoothingAlpha,
        preset = effectiveCursorPreset()
    )

    val runtimeState: AirTouchRuntimeState
        get() = AirTouchRuntimeState(
            performanceState = performanceState,
            performancePolicyAction = performancePolicyAction,
            visionInputMode = effectiveVisionInputMode(),
            cursorTuningPreset = effectiveCursorPreset(),
            overlayDetailLevel = effectiveOverlayDetailLevel(),
            analyzerLoadScale = effectiveAnalyzerLoadScale()
        )

    fun updateProfile(nextProfile: AirTouchProfile): AirTouchRuntimeState {
        val oldPreset = effectiveCursorPreset()
        val oldSmoothing = profile.cursorSmoothingAlpha
        val oldScrollSens = profile.scrollSensitivity
        val oldTapSens = profile.tapSensitivity
        profile = nextProfile

        if (!profile.autoPerformanceProtectEnabled) {
            performanceState = PerformanceState.NORMAL
            performancePolicyAction = "none"
        }

        if (
            oldPreset != effectiveCursorPreset() ||
            oldSmoothing != profile.cursorSmoothingAlpha ||
            oldScrollSens != profile.scrollSensitivity ||
            oldTapSens != profile.tapSensitivity
        ) {
            rebuildUseCase()
        }
        return runtimeState
    }

    fun process(
        landmarks: HandLandmarks,
        nowMs: Long,
        armedTriggers: Set<com.eunsik.aura.domain.macro.MacroTriggerGesture> = emptySet()
    ): AirTouchFrame {
        val decision = processUseCase.execute(landmarks, nowMs, armedTriggers)
        val corrected = applyCursorCorrection(decision.cursorX, decision.cursorY)
        val scaledX = 0.5f + (corrected.x - 0.5f) * profile.calibrationScaleX
        val scaledY = 0.5f + (corrected.y - 0.5f) * profile.calibrationScaleY
        val calibrated = FingerPoint(
            x = (scaledX + profile.calibrationOffsetX).coerceIn(0f, 1f),
            y = (scaledY + profile.calibrationOffsetY).coerceIn(0f, 1f)
        )
        return AirTouchFrame(
            decision = decision,
            rawCursorPoint = FingerPoint(decision.cursorX, decision.cursorY),
            calibratedCursorPoint = calibrated
        )
    }

    /** 손을 놓쳤을 때 제스처(매크로 손모양) 상태를 초기화한다. */
    fun resetGestureState() {
        processUseCase.resetGestureState()
    }

    fun updatePerformance(
        processEmaMs: Float,
        frameCount: Long,
        droppedFrames: Long,
        nowMs: Long
    ): AirTouchRuntimeState? {
        if (!profile.autoPerformanceProtectEnabled) return null

        val current = performanceState
        
        // 누적 드롭율 대신 최근 샘플링 윈도우(3초) 내의 델타 드롭율 계산으로 고착 버그 차단
        val deltaFrames = frameCount - lastFrameCount
        val deltaDropped = droppedFrames - lastDroppedFrames
        
        // 음수 스파이크 방지 (리셋 직후 등)
        val validDeltaFrames = if (deltaFrames < 0L) frameCount else deltaFrames
        val validDeltaDropped = if (deltaDropped < 0L) droppedFrames else deltaDropped
        
        lastFrameCount = frameCount
        lastDroppedFrames = droppedFrames

        val dropRate = if (validDeltaFrames <= 0L) 0f else validDeltaDropped.toFloat() / validDeltaFrames.toFloat()
        
        val next = when (current) {
            PerformanceState.NORMAL -> when {
                processEmaMs >= 100f || dropRate >= 0.75f -> PerformanceState.CRITICAL
                processEmaMs >= 80f || dropRate >= 0.60f -> PerformanceState.HOT
                processEmaMs >= 60f || dropRate >= 0.45f -> PerformanceState.WARM
                else -> PerformanceState.NORMAL
            }
            PerformanceState.WARM -> when {
                processEmaMs >= 90f || dropRate >= 0.65f -> PerformanceState.HOT
                processEmaMs <= 45f && dropRate <= 0.25f && nowMs - lastPerfStateTransitionMs > 20_000L -> PerformanceState.NORMAL
                else -> PerformanceState.WARM
            }
            PerformanceState.HOT -> when {
                processEmaMs >= 110f || dropRate >= 0.80f -> PerformanceState.CRITICAL
                processEmaMs <= 60f && dropRate <= 0.35f && nowMs - lastPerfStateTransitionMs > 25_000L -> PerformanceState.WARM
                else -> PerformanceState.HOT
            }
            PerformanceState.CRITICAL -> when {
                processEmaMs <= 80f && dropRate <= 0.45f && nowMs - lastPerfStateTransitionMs > 30_000L -> PerformanceState.HOT
                else -> PerformanceState.CRITICAL
            }
        }
        return applyPerformanceState(next, nowMs, force = false)
    }

    fun resetPerformance(nowMs: Long = System.currentTimeMillis()): AirTouchRuntimeState {
        return applyPerformanceState(PerformanceState.NORMAL, nowMs, force = true) ?: runtimeState
    }

    private fun applyPerformanceState(
        state: PerformanceState,
        nowMs: Long,
        force: Boolean
    ): AirTouchRuntimeState? {
        val previousState = performanceState
        if (!force && previousState == state) return null
        if (!force && nowMs - lastPerfPolicyApplyMs < 1500L) return null

        val previousPreset = effectiveCursorPreset()
        performanceState = state
        performancePolicyAction = when (state) {
            PerformanceState.NORMAL -> "restore_user_profile"
            PerformanceState.WARM -> "stable_filter_and_interval_up"
            PerformanceState.HOT -> "fast_mode_and_light_overlay"
            PerformanceState.CRITICAL -> "minimal_overlay_and_max_interval"
        }

        if (previousPreset != effectiveCursorPreset()) {
            rebuildUseCase()
        }

        lastPerfStateTransitionMs = nowMs
        lastPerfPolicyApplyMs = nowMs
        return runtimeState
    }

    private fun rebuildUseCase() {
        processUseCase = createUseCase(
            smoothingAlpha = profile.cursorSmoothingAlpha,
            preset = effectiveCursorPreset()
        )
    }

    private fun applyCursorCorrection(nx: Float, ny: Float): FingerPoint {
        val sourceX = if (profile.invertX) 1f - nx else nx
        val sourceY = if (profile.invertY) 1f - ny else ny
        return FingerPoint(sourceX, sourceY)
    }

    private fun effectiveVisionInputMode(): VisionInputMode {
        return when (performanceState) {
            PerformanceState.NORMAL,
            PerformanceState.WARM -> profile.visionInputMode
            PerformanceState.HOT,
            PerformanceState.CRITICAL -> VisionInputMode.FAST
        }
    }

    private fun effectiveCursorPreset(): CursorTuningPreset {
        return profile.cursorTuningPreset
    }

    private fun effectiveOverlayDetailLevel(): OverlayDetailLevel {
        return when (performanceState) {
            PerformanceState.NORMAL -> OverlayDetailLevel.FULL
            PerformanceState.WARM,
            PerformanceState.HOT -> OverlayDetailLevel.LIGHT
            PerformanceState.CRITICAL -> OverlayDetailLevel.MINIMAL
        }
    }

    private fun effectiveAnalyzerLoadScale(): Float {
        return when (performanceState) {
            PerformanceState.NORMAL -> 1f
            PerformanceState.WARM -> 1.15f      // 1.4f -> 1.15f (분석 간격 완화)
            PerformanceState.HOT -> 1.30f       // 1.85f -> 1.30f
            PerformanceState.CRITICAL -> 1.50f  // 2.4f -> 1.50f
        }
    }

    private fun createUseCase(
        smoothingAlpha: Float,
        preset: CursorTuningPreset
    ): ProcessHandLandmarksUseCase {
        val filterParam = when (preset) {
            // minCutoff ↑ → 저속 노이즈 억제 감소 (즉각 반응)
            // beta ↑ → 고속 이동 시 cutoff 증폭 폭 확대 (손 속도 추종)
            // dCutoff ↑ → 속도 추정치 자체를 빠르게 갱신
            // normalized coordinate (0~1) 기준이므로 beta를 키웠으나, 너무 크면(15~25) 
            // 30fps 카메라 프레임의 간격이 그대로 노출되어 커서가 '점프'하는 느낌(stutter)을 줌.
            // 사용자가 '따라오는 느낌(부드러운 추종)'을 원하므로, 고속 이동 시에도 적당한 평활화(lag)가 유지되도록 beta를 하향 조정함.
            CursorTuningPreset.FAST    -> FilterParam(minCutoff = 1.2f, beta = 2.0f, dCutoff = 1.2f)
            CursorTuningPreset.BALANCED -> FilterParam(minCutoff = 0.7f, beta = 0.8f, dCutoff = 1.0f)
            CursorTuningPreset.STABLE  -> FilterParam(minCutoff = 0.45f, beta = 0.25f, dCutoff = 0.8f)
        }
        // smoothingAlpha가 높을수록(예: 0.8) 과거 프레임보다 현재 프레임 비중이 커지므로 "덜 부드럽게(빠르게)"를 의미함.
        // 따라서 alpha가 높을수록 minCutoff와 beta를 올려 딜레이를 줄여야 함.
        val minCutoff = (filterParam.minCutoff + (smoothingAlpha - 0.42f) * 1.2f).coerceIn(0.2f, 3.0f)
        val beta = (filterParam.beta + (smoothingAlpha - 0.42f) * 3.0f).coerceIn(0.05f, 8.0f)

        // 감도(0~1, 0.5=기본)를 detector 임계값으로 변환. 0.5에서 기존 기본값과 일치하도록 lerp.
        val s = profile.scrollSensitivity.coerceIn(0f, 1f)
        // 감도↑ → 더 쉽게(낮은 속도·작은 변위) 스크롤
        val flingSpeed = lerp(0.085f, 0.018f, s)
        val activation = lerp(0.30f, 0.08f, s)
        val t = profile.tapSensitivity.coerceIn(0f, 1f)
        // 감도↑ → 더 쉽게(덜 벌려도) 탭 해제 인식
        val tapRelease = lerp(0.72f, 0.44f, t)

        return ProcessHandLandmarksUseCase(
            tapDetector = ThumbIndexPinchTapDetector(releaseThreshold = tapRelease),
            scrollDetector = PinchScrollGestureDetector(
                warmupFrames = 3,
                activationThreshold = activation,
                flingSpeed = flingSpeed
            ),
            stateMachine = GestureStateMachine(),
            cursorFilter = LowPassFilter2D(
                minCutoff = minCutoff,
                beta = beta,
                dCutoff = filterParam.dCutoff
            )
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    private data class FilterParam(
        val minCutoff: Float,
        val beta: Float,
        val dCutoff: Float
    )
}
