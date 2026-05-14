package com.eunsik.aura.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Size
import android.view.WindowManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eunsik.aura.camera.AnalyzerMetrics
import com.eunsik.aura.data.config.FirebaseRemoteConfigProvider
import com.eunsik.aura.data.config.LocalRuntimeConfigProvider
import com.eunsik.aura.data.config.MergedRuntimeConfigProvider
import com.eunsik.aura.data.config.RuntimeConfig
import com.eunsik.aura.data.hand.DummyHandLandmarkSource
import com.eunsik.aura.data.settings.DataStoreSettingsRepository
import com.eunsik.aura.data.telemetry.CompositeTelemetryLogger
import com.eunsik.aura.data.telemetry.FirebaseTelemetryLogger
import com.eunsik.aura.data.telemetry.LogcatTelemetryLogger
import com.eunsik.aura.data.touch.AccessibilityTouchInjector
import com.eunsik.aura.data.touch.AuraAccessibilityService
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.domain.config.GestureConfig
import com.eunsik.aura.domain.filter.LowPassFilter2D
import com.eunsik.aura.domain.gesture.GestureDetector
import com.eunsik.aura.domain.gesture.GestureStateMachine
import com.eunsik.aura.domain.gesture.IndexTapGestureDetector
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.macro.AuraMacroJson
import com.eunsik.aura.domain.macro.MacroTap
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.HandRecognitionState
import com.eunsik.aura.domain.model.OverlayDetailLevel
import com.eunsik.aura.domain.model.PerformanceState
import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.VisionInputMode
import org.json.JSONArray
import org.json.JSONObject
import com.eunsik.aura.domain.gesture.ScrollGestureDetector
import com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuraUiState(
    val isOnboardingDone: Boolean = false,
    val isAirTouchEnabled: Boolean = false,
    val trackingMode: TrackingMode = TrackingMode.DUMMY,
    val cursorPoint: FingerPoint = FingerPoint(0.5f, 0.5f),
    val recognitionState: HandRecognitionState = HandRecognitionState.NO_HAND,
    val isPinching: Boolean = false,
    val clickFlash: Boolean = false,
    val debugStats: String = "idle",
    val errorMessage: String? = null,
    val clickHoldMs: Long = 500L,
    val cursorSmoothingAlpha: Float = 0.42f,
    val cursorTuningPreset: CursorTuningPreset = CursorTuningPreset.BALANCED,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val autoPerformanceProtectEnabled: Boolean = true,
    val calibrationOffsetX: Float = 0f,
    val calibrationOffsetY: Float = 0f,
    val calibrationScaleX: Float = 1f,
    val calibrationScaleY: Float = 1f,
    val isCalibrating: Boolean = false,
    val calibrationProgress: Float = 0f,
    val visionInputMode: VisionInputMode = VisionInputMode.BALANCED,
    val calibrationStage: CalibrationStage = CalibrationStage.IDLE,
    val currentScreen: AuraScreen = AuraScreen.MAIN,
    val experimentalVisionPathEnabled: Boolean = false,
    val remoteDefaultVisionInputMode: VisionInputMode = VisionInputMode.BALANCED,
    val remoteExperimentalVisionPathEnabled: Boolean = false,
    val defaultVisionModeOverridden: Boolean = false,
    val experimentalVisionOverridden: Boolean = false,
    val remoteConfigAvailable: Boolean = false,
    val showGuideOverlay: Boolean = false,
    val sessionPerfSummary: SessionPerfSummary = SessionPerfSummary(),
    val sessionPerfHistory: List<SessionPerfSummary> = emptyList(),
    val warningAvgMs: Long = 50L,
    val criticalAvgMs: Long = 80L,
    val warningDrop: Long = 1L,
    val criticalDrop: Long = 5L,
    val perfThresholdPreset: String = "BALANCED",
    val perfPresetFeedbackMessage: String? = null,
    val perfPresetDiffMessage: String? = null,
    /** 보수/균형/민감 프리셋 칩 — 성공 적용 직후 500ms 동안 비활성화 */
    val perfPresetButtonsEnabled: Boolean = true,
    val macros: List<AuraMacro> = emptyList(),
    val isMacroRecording: Boolean = false,
    val macroRecordingTapCount: Int = 0,
    /** null: 아직 보고 전, 카메라 미사용 시에도 null일 수 있음 */
    val mediaPipeModelLoaded: Boolean? = null,
    /** PiP 오버레이용: 카메라 정규화 좌표(0~1) 엄지/검지 — 캘리브레이션 적용 전 */
    val previewHandLandmarks: HandLandmarks? = null,
    val accessibilityTouchEnabled: Boolean = false,
    val analysisImageWidth: Int = 0,
    val analysisImageHeight: Int = 0,
    val lastProcessMs: Long = 0L,
    val processEmaMs: Float = 0f,
    val effectiveIntervalMs: Long = 0L,
    val droppedFrames: Long = 0L,
    val totalFrames: Long = 0L,
    val liveStreamRecommended: Boolean = false,
    val performanceState: PerformanceState = PerformanceState.NORMAL,
    val performancePolicyAction: String = "none",
    val analyzerLoadScale: Float = 1f,
    val overlayDetailLevel: OverlayDetailLevel = OverlayDetailLevel.FULL,
    val isOverlayServiceRunning: Boolean = false
)

data class SessionPerfSummary(
    val endedAtMs: Long = 0L,
    val trackingMode: TrackingMode = TrackingMode.DUMMY,
    val durationSec: Long = 0L,
    val clickCount: Int = 0,
    val handLostCount: Int = 0,
    val trackedFrames: Int = 0,
    val perfByMode: String = "no-samples"
)

enum class CalibrationStage {
    IDLE,
    CENTER_HOLD,
    EDGE_TRACE
}

enum class AuraScreen {
    MAIN,
    SETTINGS
}

class AuraViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val dummySource = DummyHandLandmarkSource()
    private val touchInjector: com.eunsik.aura.domain.touch.TouchInjector =
        AccessibilityTouchInjector(application.applicationContext)
    private val settingsRepository = DataStoreSettingsRepository(application.applicationContext)
    private val localRuntimeConfigProvider = LocalRuntimeConfigProvider()
    private var localRuntimeConfig = RuntimeConfig()
    private val remoteRuntimeConfigProvider = FirebaseRemoteConfigProvider(application.applicationContext)
    private val runtimeConfigProvider = MergedRuntimeConfigProvider(
        local = localRuntimeConfigProvider,
        remote = remoteRuntimeConfigProvider
    )
    private val telemetry = CompositeTelemetryLogger(
        listOf(
            LogcatTelemetryLogger(),
            FirebaseTelemetryLogger(application.applicationContext)
        )
    )
    private val analysisConfig = AnalysisConfig()
    private var processHandLandmarksUseCase = createUseCase(
        clickHoldMs = 500L,
        smoothingAlpha = 0.42f,
        preset = CursorTuningPreset.BALANCED
    )

    private val _uiState = MutableStateFlow(AuraUiState())
    val uiState: StateFlow<AuraUiState> = _uiState.asStateFlow()

    private var simulationJob: Job? = null
    private var noHandFrames: Int = 0
    private var saveClickHoldJob: Job? = null
    private var saveSmoothingJob: Job? = null
    private var saveScaleJob: Job? = null
    private var savePerfThresholdJob: Job? = null
    private var perfPresetCooldownJob: Job? = null
    private var macroPlaybackJob: Job? = null
    private val macroRecordingBuffer = mutableListOf<MacroTap>()
    private val centerCalibrationSamples = mutableListOf<FingerPoint>()
    private val edgeCalibrationSamples = mutableListOf<FingerPoint>()
    private val centerSampleTarget = 20
    private val edgeSampleTarget = 40
    private var pendingOffsetX: Float = 0f
    private var pendingOffsetY: Float = 0f
    private var sessionStartMs: Long = 0L
    private var sessionClickCount: Int = 0
    private var sessionHandLostCount: Int = 0
    private var sessionTrackedFrames: Int = 0
    private val modePerfStats = mutableMapOf<VisionInputMode, ModePerfStat>()
    private val modeLastDropped = mutableMapOf<VisionInputMode, Long>()
    private var lastPerfParseErrorRaw: String? = null
    private var lastPresetAppliedAtMs: Long = 0L
    private var lastPerfStateTransitionMs: Long = 0L
    private var lastPerfPolicyApplyMs: Long = 0L
    private var userPreferredVisionMode: VisionInputMode = VisionInputMode.BALANCED
    private var userPreferredCursorPreset: CursorTuningPreset = CursorTuningPreset.BALANCED

    init {
        checkOverlayServiceRunning()
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                _uiState.update {
                    it.copy(
                        isOnboardingDone = settings.onboardingDone,
                        trackingMode = settings.trackingMode,
                        clickHoldMs = settings.clickHoldMs,
                        cursorSmoothingAlpha = settings.cursorSmoothingAlpha,
                        cursorTuningPreset = settings.cursorTuningPreset,
                        invertX = settings.invertX,
                        invertY = settings.invertY,
                        autoPerformanceProtectEnabled = settings.autoPerformanceProtectEnabled,
                        calibrationOffsetX = settings.calibrationOffsetX,
                        calibrationOffsetY = settings.calibrationOffsetY,
                        calibrationScaleX = settings.calibrationScaleX,
                        calibrationScaleY = settings.calibrationScaleY,
                        visionInputMode = settings.visionInputMode,
                        sessionPerfHistory = decodeSessionHistory(settings.sessionPerfHistoryRaw),
                        warningAvgMs = settings.warningAvgMs,
                        criticalAvgMs = settings.criticalAvgMs,
                        warningDrop = settings.warningDrop,
                        criticalDrop = settings.criticalDrop,
                        perfThresholdPreset = resolvePreset(
                            settings.warningAvgMs,
                            settings.criticalAvgMs,
                            settings.warningDrop,
                            settings.criticalDrop
                        ),
                        macros = AuraMacroJson.decode(settings.macrosJson)
                    )
                }
                processHandLandmarksUseCase = createUseCase(
                    clickHoldMs = settings.clickHoldMs,
                    smoothingAlpha = settings.cursorSmoothingAlpha,
                    preset = settings.cursorTuningPreset
                )
                userPreferredVisionMode = settings.visionInputMode
                userPreferredCursorPreset = settings.cursorTuningPreset
            }
        }
        viewModelScope.launch {
            runtimeConfigProvider.configFlow.collect { runtime ->
                val shouldApplyDefaultMode = _uiState.value.visionInputMode == VisionInputMode.BALANCED
                _uiState.value = _uiState.value.copy(
                    visionInputMode = if (shouldApplyDefaultMode) {
                        runtime.defaultVisionInputMode
                    } else {
                        _uiState.value.visionInputMode
                    },
                    experimentalVisionPathEnabled = runtime.enableExperimentalVisionPath,
                    remoteConfigAvailable = runtime.remoteConfigAvailable
                )
                telemetry.log(
                    "runtime_config_applied",
                    mapOf(
                        "default_mode" to runtime.defaultVisionInputMode.name,
                        "experimental" to runtime.enableExperimentalVisionPath.toString()
                    )
                )
            }
        }
        viewModelScope.launch {
            remoteRuntimeConfigProvider.configFlow.collect { remote ->
                _uiState.update {
                    it.copy(
                        remoteDefaultVisionInputMode = remote.defaultVisionInputMode,
                        remoteExperimentalVisionPathEnabled = remote.enableExperimentalVisionPath,
                        defaultVisionModeOverridden = localRuntimeConfig.defaultVisionInputMode !=
                            remote.defaultVisionInputMode,
                        experimentalVisionOverridden = localRuntimeConfig.enableExperimentalVisionPath !=
                            remote.enableExperimentalVisionPath
                    )
                }
            }
        }
    }

    fun openSettings() {
        _uiState.value = _uiState.value.copy(currentScreen = AuraScreen.SETTINGS)
    }

    fun closeSettings() {
        _uiState.value = _uiState.value.copy(currentScreen = AuraScreen.MAIN)
    }

    fun setMediaPipeModelLoaded(loaded: Boolean) {
        _uiState.update { it.copy(mediaPipeModelLoaded = loaded) }
        telemetry.log(
            if (loaded) "mediapipe_model_ready" else "mediapipe_model_missing",
            emptyMap()
        )
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        getApplication<Application>().startActivity(intent)
        _uiState.update {
            it.copy(errorMessage = "접근성 설정에서 Aura Air Touch를 켜면 핀치로 실제 화면 탭을 실행합니다.")
        }
        telemetry.log("accessibility_settings_opened")
    }

    fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${getApplication<Application>().packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
            telemetry.log("overlay_settings_opened")
        }
    }

    fun toggleOverlayService() {
        val context = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            _uiState.update { it.copy(errorMessage = "다른 앱 위에 그리기 권한이 필요합니다.") }
            openOverlaySettings()
            return
        }

        if (_uiState.value.isOverlayServiceRunning) {
            val intent = Intent(context, com.eunsik.aura.service.AuraOverlayService::class.java)
            context.stopService(intent)
            _uiState.update { it.copy(isOverlayServiceRunning = false) }
            telemetry.log("overlay_service_stopped")
        } else {
            val intent = Intent(context, com.eunsik.aura.service.AuraOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            _uiState.update { it.copy(isOverlayServiceRunning = true) }
            telemetry.log("overlay_service_started")
        }
    }

    private fun checkOverlayServiceRunning() {
        val manager = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        @Suppress("DEPRECATION")
        val services = manager.getRunningServices(Int.MAX_VALUE)
        for (service in services) {
            if (com.eunsik.aura.service.AuraOverlayService::class.java.name == service.service.className) {
                _uiState.update { it.copy(isOverlayServiceRunning = true) }
                return
            }
        }
        _uiState.update { it.copy(isOverlayServiceRunning = false) }
    }

    fun startMacroRecording() {
        macroRecordingBuffer.clear()
        _uiState.update {
            it.copy(
                isMacroRecording = true,
                macroRecordingTapCount = 0,
                errorMessage = "매크로 기록: 에어 클릭으로 탭 위치를 추가하세요."
            )
        }
        telemetry.log("macro_record_start")
    }

    fun discardMacroRecording() {
        macroRecordingBuffer.clear()
        _uiState.update {
            it.copy(
                isMacroRecording = false,
                macroRecordingTapCount = 0,
                errorMessage = "매크로 기록을 취소했습니다."
            )
        }
        telemetry.log("macro_record_cancel")
    }

    fun saveMacroRecording(name: String) {
        val taps = macroRecordingBuffer.toList()
        if (taps.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "저장할 탭이 없습니다. 에어 클릭으로 위치를 추가하세요.")
            }
            return
        }
        val macro = AuraMacro(
            id = AuraMacroJson.newId(),
            name = name.trim().ifBlank { "나의 매크로" },
            createdAtMs = System.currentTimeMillis(),
            taps = taps
        )
        val next = listOf(macro) + _uiState.value.macros.take(11)
        macroRecordingBuffer.clear()
        _uiState.update {
            it.copy(
                macros = next,
                isMacroRecording = false,
                macroRecordingTapCount = 0,
                errorMessage = "「${macro.name}」 매크로를 저장했습니다."
            )
        }
        viewModelScope.launch { settingsRepository.setMacrosJson(AuraMacroJson.encode(next)) }
        telemetry.log("macro_saved", mapOf("taps" to taps.size.toString()))
    }

    fun deleteMacro(id: String) {
        val next = _uiState.value.macros.filter { it.id != id }
        _uiState.update { it.copy(macros = next) }
        viewModelScope.launch { settingsRepository.setMacrosJson(AuraMacroJson.encode(next)) }
        telemetry.log("macro_deleted", mapOf("id" to id))
    }

    fun playMacro(id: String) {
        val macro = _uiState.value.macros.find { it.id == id } ?: return
        if (!_uiState.value.isAirTouchEnabled) {
            _uiState.update { it.copy(errorMessage = "먼저 에어 터치를 켜 주세요.") }
            return
        }
        macroPlaybackJob?.cancel()
        macroPlaybackJob = viewModelScope.launch {
            telemetry.log("macro_playback_start", mapOf("id" to id, "taps" to macro.taps.size.toString()))
            macro.taps.forEachIndexed { index, tap ->
                if (index > 0) delay(420L)
                _uiState.update {
                    it.copy(
                        cursorPoint = FingerPoint(tap.x, tap.y),
                        clickFlash = true,
                        recognitionState = HandRecognitionState.CLICKED
                    )
                }
                injectTap(tap.x, tap.y, source = "macro")
                delay(150L)
                _uiState.update { it.copy(clickFlash = false) }
            }
            delay(80L)
            _uiState.update { it.copy(recognitionState = HandRecognitionState.TRACKING) }
            telemetry.log("macro_playback_done", mapOf("id" to id))
        }
    }

    fun setExperimentalVisionPathEnabled(enabled: Boolean) {
        localRuntimeConfig = localRuntimeConfig.copy(enableExperimentalVisionPath = enabled)
        localRuntimeConfigProvider.update(localRuntimeConfig)
        _uiState.value = _uiState.value.copy(
            experimentalVisionPathEnabled = enabled,
            experimentalVisionOverridden = enabled != _uiState.value.remoteExperimentalVisionPathEnabled
        )
        telemetry.log("experimental_vision_toggled", mapOf("enabled" to enabled.toString()))
    }

    fun setDefaultVisionInputMode(mode: VisionInputMode) {
        localRuntimeConfig = localRuntimeConfig.copy(defaultVisionInputMode = mode)
        localRuntimeConfigProvider.update(localRuntimeConfig)
        _uiState.value = _uiState.value.copy(
            defaultVisionModeOverridden = mode != _uiState.value.remoteDefaultVisionInputMode
        )
        telemetry.log("local_default_vision_mode_set", mapOf("mode" to mode.name))
    }

    fun openGuideOverlay() {
        _uiState.value = _uiState.value.copy(showGuideOverlay = true)
    }

    fun closeGuideOverlay() {
        _uiState.value = _uiState.value.copy(showGuideOverlay = false)
    }

    fun clearSessionPerfHistory() {
        _uiState.value = _uiState.value.copy(
            sessionPerfHistory = emptyList(),
            sessionPerfSummary = SessionPerfSummary()
        )
        viewModelScope.launch { settingsRepository.setSessionPerfHistoryRaw("") }
        telemetry.log("session_history_cleared")
    }

    fun onPerfByModeParseError(raw: String, filter: String, sort: String) {
        val dedupKey = "$raw|$filter|$sort"
        if (dedupKey == lastPerfParseErrorRaw) return
        lastPerfParseErrorRaw = dedupKey
        telemetry.log(
            "perf_parse_error",
            mapOf(
                "raw" to raw.take(120),
                "screen" to "settings",
                "filter" to filter,
                "sort" to sort
            )
        )
    }

    fun updatePerfThresholds(
        warningAvgMs: Long,
        criticalAvgMs: Long,
        warningDrop: Long,
        criticalDrop: Long
    ) {
        val safeWarningAvg = warningAvgMs.coerceIn(20L, 200L)
        val safeCriticalAvg = criticalAvgMs.coerceIn(safeWarningAvg, 250L)
        val safeWarningDrop = warningDrop.coerceIn(0L, 20L)
        val safeCriticalDrop = criticalDrop.coerceIn(safeWarningDrop, 40L)
        _uiState.value = _uiState.value.copy(
            warningAvgMs = safeWarningAvg,
            criticalAvgMs = safeCriticalAvg,
            warningDrop = safeWarningDrop,
            criticalDrop = safeCriticalDrop,
            perfThresholdPreset = resolvePreset(
                safeWarningAvg,
                safeCriticalAvg,
                safeWarningDrop,
                safeCriticalDrop
            )
        )
        savePerfThresholdJob?.cancel()
        savePerfThresholdJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setPerfThresholds(
                warningAvgMs = safeWarningAvg,
                criticalAvgMs = safeCriticalAvg,
                warningDrop = safeWarningDrop,
                criticalDrop = safeCriticalDrop
            )
        }
    }

    fun applyPerfThresholdPreset(preset: String) {
        val now = System.currentTimeMillis()
        if (now - lastPresetAppliedAtMs < 500L) {
            val remainingMs = (lastPresetAppliedAtMs + 500L - now).coerceAtLeast(0L)
            _uiState.value = _uiState.value.copy(
                perfPresetFeedbackMessage = "약 ${remainingMs}ms 후 다시 시도해주세요.",
                perfPresetDiffMessage = "프리셋 연속 적용은 0.5초 간격으로 제한됩니다."
            )
            telemetry.log(
                "perf_preset_rate_limited",
                mapOf(
                    "preset" to preset,
                    "cooldown_ms" to "500",
                    "remaining_ms" to remainingMs.toString()
                )
            )
            viewModelScope.launch {
                delay(800L)
                _uiState.update { it.copy(perfPresetFeedbackMessage = null, perfPresetDiffMessage = null) }
            }
            return
        }
        lastPresetAppliedAtMs = now
        perfPresetCooldownJob?.cancel()
        _uiState.update { it.copy(perfPresetButtonsEnabled = false) }
        perfPresetCooldownJob = viewModelScope.launch {
            delay(500L)
            _uiState.update { it.copy(perfPresetButtonsEnabled = true) }
        }
        val values = when (preset) {
            "CONSERVATIVE" -> longArrayOf(40L, 60L, 1L, 3L)
            "BALANCED" -> longArrayOf(50L, 80L, 1L, 5L)
            "SENSITIVE" -> longArrayOf(70L, 110L, 2L, 8L)
            else -> longArrayOf(50L, 80L, 1L, 5L)
        }
        val presetKo = when (preset) {
            "CONSERVATIVE" -> "보수"
            "BALANCED" -> "균형"
            "SENSITIVE" -> "민감"
            else -> "균형"
        }
        val before = _uiState.value
        val changed = before.warningAvgMs != values[0] ||
            before.criticalAvgMs != values[1] ||
            before.warningDrop != values[2] ||
            before.criticalDrop != values[3]
        val diff = if (changed) {
            "avg: ${before.warningAvgMs}/${before.criticalAvgMs} -> ${values[0]}/${values[1]}\n" +
                "drop: ${before.warningDrop}/${before.criticalDrop} -> ${values[2]}/${values[3]}"
        } else {
            "변경 없음"
        }
        val feedbackDurationMs = if (changed) 1400L else 900L
        updatePerfThresholds(
            warningAvgMs = values[0],
            criticalAvgMs = values[1],
            warningDrop = values[2],
            criticalDrop = values[3]
        )
        _uiState.value = _uiState.value.copy(
            perfPresetFeedbackMessage = "임계치 프리셋 적용: $presetKo",
            perfPresetDiffMessage = diff
        )
        viewModelScope.launch {
            delay(feedbackDurationMs)
            _uiState.update { it.copy(perfPresetFeedbackMessage = null, perfPresetDiffMessage = null) }
        }
        telemetry.log(
            "perf_threshold_preset_applied",
            mapOf(
                "preset" to preset,
                "changed" to changed.toString(),
                "warning_avg_ms" to values[0].toString(),
                "critical_avg_ms" to values[1].toString(),
                "warning_drop" to values[2].toString(),
                "critical_drop" to values[3].toString()
            )
        )
    }

    private fun resolvePreset(
        warningAvgMs: Long,
        criticalAvgMs: Long,
        warningDrop: Long,
        criticalDrop: Long
    ): String {
        return when {
            warningAvgMs == 40L && criticalAvgMs == 60L && warningDrop == 1L && criticalDrop == 3L -> "CONSERVATIVE"
            warningAvgMs == 50L && criticalAvgMs == 80L && warningDrop == 1L && criticalDrop == 5L -> "BALANCED"
            warningAvgMs == 70L && criticalAvgMs == 110L && warningDrop == 2L && criticalDrop == 8L -> "SENSITIVE"
            else -> "CUSTOM"
        }
    }

    fun completeOnboarding() {
        _uiState.value = _uiState.value.copy(isOnboardingDone = true, showGuideOverlay = false)
        viewModelScope.launch { settingsRepository.setOnboardingDone(true) }
        telemetry.log("onboarding_complete")
    }

    fun toggleAirTouch() {
        val nextEnabled = !_uiState.value.isAirTouchEnabled
        _uiState.value = _uiState.value.copy(
            isAirTouchEnabled = nextEnabled,
            errorMessage = null
        )
        telemetry.log(
            "air_touch_toggle",
            mapOf("enabled" to nextEnabled.toString(), "mode" to _uiState.value.trackingMode.name)
        )
        if (nextEnabled) {
            sessionStartMs = System.currentTimeMillis()
            sessionClickCount = 0
            sessionHandLostCount = 0
            sessionTrackedFrames = 0
            modePerfStats.clear()
            modeLastDropped.clear()
            if (_uiState.value.trackingMode == TrackingMode.DUMMY) startSimulation()
        } else {
            logSessionSummary()
            stopSimulation()
            _uiState.update {
                it.copy(
                    previewHandLandmarks = null,
                    analysisImageWidth = 0,
                    analysisImageHeight = 0
                )
            }
        }
    }

    fun toggleTrackingMode() {
        val next = if (_uiState.value.trackingMode == TrackingMode.DUMMY) {
            TrackingMode.CAMERA
        } else {
            TrackingMode.DUMMY
        }
        _uiState.value = _uiState.value.copy(
            trackingMode = next,
            debugStats = "mode=${next.name.lowercase()}",
            errorMessage = null
        )
        telemetry.log("tracking_mode_changed", mapOf("mode" to next.name))
        viewModelScope.launch { settingsRepository.setTrackingMode(next) }
        if (_uiState.value.isAirTouchEnabled) {
            if (next == TrackingMode.DUMMY) startSimulation() else stopSimulation()
        }
    }

    fun onAnalyzerMetricsText(stats: String) {
        _uiState.value = _uiState.value.copy(debugStats = stats)
    }

    fun onAnalysisFrameSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        _uiState.update { s ->
            if (s.analysisImageWidth == width && s.analysisImageHeight == height) s
            else s.copy(analysisImageWidth = width, analysisImageHeight = height)
        }
    }

    fun onAnalyzerMetricsSample(mode: VisionInputMode, metrics: AnalyzerMetrics) {
        val stat = modePerfStats.getOrPut(mode) { ModePerfStat() }
        stat.sampleCount++
        stat.totalProcessMs += metrics.lastProcessMs
        val prevDropped = modeLastDropped[mode] ?: 0L
        val deltaDropped = (metrics.droppedFrames - prevDropped).coerceAtLeast(0L)
        stat.totalDropped += deltaDropped
        modeLastDropped[mode] = metrics.droppedFrames

        val avgMs = (stat.totalProcessMs / stat.sampleCount).toString()
        telemetry.log(
            "analyzer_metrics_sample",
            mapOf(
                "mode" to mode.name,
                "avg_ms" to avgMs,
                "sample_count" to stat.sampleCount.toString(),
                "drop_delta" to deltaDropped.toString()
            )
        )

        _uiState.update { s ->
            s.copy(
                lastProcessMs = metrics.lastProcessMs,
                processEmaMs = metrics.processEmaMs,
                effectiveIntervalMs = metrics.effectiveIntervalMs,
                droppedFrames = metrics.droppedFrames,
                totalFrames = metrics.frameCount,
                liveStreamRecommended = shouldRecommendLiveStream(metrics)
            )
        }
        evaluateAndApplyPerformancePolicy(metrics)
    }

    fun onCameraPermissionDenied() {
        _uiState.value = _uiState.value.copy(
            errorMessage = "카메라 권한이 필요합니다. 설정에서 권한을 허용해주세요."
        )
        telemetry.log("camera_permission_denied")
    }

    fun onCameraBindingFailed(cause: Throwable) {
        val detail = cause.message?.take(120)?.let { " ($it)" }.orEmpty()
        _uiState.value = _uiState.value.copy(
            errorMessage =
                "카메라를 시작하지 못했습니다. 에뮬레이터는 Extended controls → Camera 에서 웹캠을 연결하거나 실기기에서 실행해 주세요.$detail"
        )
        telemetry.log("camera_bind_failed", mapOf("type" to cause.javaClass.simpleName))
    }

    fun onAppPause() {
        if (_uiState.value.trackingMode == TrackingMode.DUMMY) {
            simulationJob?.cancel()
        }
    }

    fun onAppResume() {
        refreshAccessibilityTouchState()
        if (_uiState.value.isAirTouchEnabled && _uiState.value.trackingMode == TrackingMode.DUMMY) {
            startSimulation()
        }
    }

    private fun refreshAccessibilityTouchState() {
        _uiState.update {
            it.copy(accessibilityTouchEnabled = AuraAccessibilityService.isRunning())
        }
    }

    fun updateClickHoldMs(value: Long) {
        _uiState.value = _uiState.value.copy(clickHoldMs = value)
        processHandLandmarksUseCase = createUseCase(
            clickHoldMs = value,
            smoothingAlpha = _uiState.value.cursorSmoothingAlpha,
            preset = _uiState.value.cursorTuningPreset
        )
        saveClickHoldJob?.cancel()
        saveClickHoldJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setClickHoldMs(value)
        }
    }

    fun updateCursorSmoothingAlpha(value: Float) {
        _uiState.value = _uiState.value.copy(cursorSmoothingAlpha = value)
        processHandLandmarksUseCase = createUseCase(
            clickHoldMs = _uiState.value.clickHoldMs,
            smoothingAlpha = value,
            preset = _uiState.value.cursorTuningPreset
        )
        saveSmoothingJob?.cancel()
        saveSmoothingJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setCursorSmoothingAlpha(value)
        }
    }

    fun setCursorTuningPreset(preset: CursorTuningPreset) {
        _uiState.update { it.copy(cursorTuningPreset = preset) }
        userPreferredCursorPreset = preset
        processHandLandmarksUseCase = createUseCase(
            clickHoldMs = _uiState.value.clickHoldMs,
            smoothingAlpha = _uiState.value.cursorSmoothingAlpha,
            preset = preset
        )
        viewModelScope.launch { settingsRepository.setCursorTuningPreset(preset) }
        telemetry.log("cursor_preset_changed", mapOf("preset" to preset.name))
    }

    fun setInvertAxes(invertX: Boolean, invertY: Boolean) {
        _uiState.update { it.copy(invertX = invertX, invertY = invertY) }
        viewModelScope.launch { settingsRepository.setInvertAxes(invertX, invertY) }
        telemetry.log(
            "cursor_axis_invert_changed",
            mapOf("invertX" to invertX.toString(), "invertY" to invertY.toString())
        )
    }

    fun setAutoPerformanceProtectEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoPerformanceProtectEnabled = enabled) }
        viewModelScope.launch { settingsRepository.setAutoPerformanceProtectEnabled(enabled) }
        if (!enabled) {
            applyPerformanceState(PerformanceState.NORMAL, force = true)
        } else {
            lastPerfStateTransitionMs = System.currentTimeMillis()
        }
    }

    fun startCalibration() {
        centerCalibrationSamples.clear()
        edgeCalibrationSamples.clear()
        pendingOffsetX = 0f
        pendingOffsetY = 0f
        _uiState.value = _uiState.value.copy(
            isCalibrating = true,
            calibrationProgress = 0f,
            errorMessage = "1/2 단계: 손가락을 화면 중앙에 고정해주세요.",
            calibrationStage = CalibrationStage.CENTER_HOLD
        )
        telemetry.log("calibration_started")
    }

    fun updateCalibrationScale(x: Float, y: Float) {
        _uiState.value = _uiState.value.copy(calibrationScaleX = x, calibrationScaleY = y)
        saveScaleJob?.cancel()
        saveScaleJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setCalibrationScale(x, y)
        }
    }

    fun setVisionInputMode(mode: VisionInputMode) {
        userPreferredVisionMode = mode
        _uiState.value = _uiState.value.copy(
            visionInputMode = mode,
            debugStats = "vision_mode=${mode.name.lowercase()}"
        )
        viewModelScope.launch { settingsRepository.setVisionInputMode(mode) }
        telemetry.log("vision_input_mode_changed", mapOf("mode" to mode.name))
    }

    fun resetCalibration() {
        _uiState.value = _uiState.value.copy(
            calibrationOffsetX = 0f,
            calibrationOffsetY = 0f,
            calibrationScaleX = 1f,
            calibrationScaleY = 1f,
            errorMessage = "캘리브레이션 값이 초기화되었습니다.",
            calibrationStage = CalibrationStage.IDLE
        )
        viewModelScope.launch { settingsRepository.resetCalibration() }
        telemetry.log("calibration_reset")
    }

    fun onCameraLandmarks(landmarks: HandLandmarks?) {
        if (macroPlaybackJob?.isActive == true) return
        if (_uiState.value.trackingMode != TrackingMode.CAMERA) return
        if (!_uiState.value.isAirTouchEnabled) return
        updateWithLandmarks(landmarks)
    }

    private fun startSimulation() {
        simulationJob?.cancel()
        simulationJob = viewModelScope.launch {
            while (true) {
                updateWithLandmarks(dummySource.latest())
                delay(32L)
            }
        }
    }

    private fun stopSimulation() {
        simulationJob?.cancel()
        _uiState.value = _uiState.value.copy(
            recognitionState = HandRecognitionState.NO_HAND,
            isPinching = false,
            clickFlash = false,
            previewHandLandmarks = null
        )
    }

    private fun updateWithLandmarks(landmarks: HandLandmarks?) {
        if (macroPlaybackJob?.isActive == true) return
        if (landmarks == null || !landmarks.isHandDetected) {
            _uiState.update { it.copy(previewHandLandmarks = null) }
            noHandFrames++
            if (noHandFrames >= analysisConfig.noHandThresholdFrames) {
                _uiState.value = _uiState.value.copy(
                    recognitionState = HandRecognitionState.NO_HAND,
                    errorMessage = "손이 보이지 않아요. 밝은 환경에서 손을 화면 중앙으로 이동해주세요."
                )
                sessionHandLostCount++
                telemetry.log("hand_lost", mapOf("frames" to noHandFrames.toString()))
            }
            return
        }
        noHandFrames = 0
        sessionTrackedFrames++

        val now = System.currentTimeMillis()
        val decision = processHandLandmarksUseCase.execute(landmarks, now)
        if (_uiState.value.isCalibrating && _uiState.value.calibrationStage == CalibrationStage.CENTER_HOLD) {
            centerCalibrationSamples.add(FingerPoint(decision.cursorX, decision.cursorY))
            val progress = centerCalibrationSamples.size.toFloat() / centerSampleTarget.toFloat()
            _uiState.value = _uiState.value.copy(calibrationProgress = (progress * 0.5f).coerceIn(0f, 0.5f))
            if (centerCalibrationSamples.size >= centerSampleTarget) {
                val avgX = centerCalibrationSamples.map { it.x }.average().toFloat()
                val avgY = centerCalibrationSamples.map { it.y }.average().toFloat()
                pendingOffsetX = (0.5f - avgX).coerceIn(-0.35f, 0.35f)
                pendingOffsetY = (0.5f - avgY).coerceIn(-0.35f, 0.35f)
                _uiState.value = _uiState.value.copy(
                    calibrationOffsetX = pendingOffsetX,
                    calibrationOffsetY = pendingOffsetY,
                    calibrationStage = CalibrationStage.EDGE_TRACE,
                    errorMessage = "2/2 단계: 화면 가장자리로 손을 천천히 이동해주세요."
                )
                centerCalibrationSamples.clear()
            }
        } else if (_uiState.value.isCalibrating && _uiState.value.calibrationStage == CalibrationStage.EDGE_TRACE) {
            edgeCalibrationSamples.add(FingerPoint(decision.cursorX, decision.cursorY))
            val edgeProgress = edgeCalibrationSamples.size.toFloat() / edgeSampleTarget.toFloat()
            _uiState.value = _uiState.value.copy(
                calibrationProgress = (0.5f + edgeProgress * 0.5f).coerceIn(0.5f, 1f)
            )
            if (edgeCalibrationSamples.size >= edgeSampleTarget) {
                val minX = edgeCalibrationSamples.minOf { it.x }
                val maxX = edgeCalibrationSamples.maxOf { it.x }
                val minY = edgeCalibrationSamples.minOf { it.y }
                val maxY = edgeCalibrationSamples.maxOf { it.y }
                val observedSpanX = (maxX - minX).coerceAtLeast(0.2f)
                val observedSpanY = (maxY - minY).coerceAtLeast(0.2f)
                val targetSpan = 0.7f
                val scaleX = (targetSpan / observedSpanX).coerceIn(0.6f, 1.6f)
                val scaleY = (targetSpan / observedSpanY).coerceIn(0.6f, 1.6f)

                _uiState.value = _uiState.value.copy(
                    calibrationOffsetX = pendingOffsetX,
                    calibrationOffsetY = pendingOffsetY,
                    calibrationScaleX = scaleX,
                    calibrationScaleY = scaleY,
                    isCalibrating = false,
                    calibrationProgress = 1f,
                    calibrationStage = CalibrationStage.IDLE,
                    errorMessage = "캘리브레이션(2단계)이 완료되었습니다."
                )
                edgeCalibrationSamples.clear()
                viewModelScope.launch {
                    settingsRepository.setCalibrationOffset(pendingOffsetX, pendingOffsetY)
                    settingsRepository.setCalibrationScale(scaleX, scaleY)
                }
                telemetry.log(
                    "calibration_completed",
                    mapOf(
                        "offsetX" to "%.3f".format(pendingOffsetX),
                        "offsetY" to "%.3f".format(pendingOffsetY),
                        "scaleX" to "%.3f".format(scaleX),
                        "scaleY" to "%.3f".format(scaleY)
                    )
                )
            }
        }

        val arCorrected = applyAspectRatioCorrection(
            decision.cursorX, decision.cursorY, landmarks.sourceRotationDegrees
        )
        val scaledX = 0.5f + (arCorrected.x - 0.5f) * _uiState.value.calibrationScaleX
        val scaledY = 0.5f + (arCorrected.y - 0.5f) * _uiState.value.calibrationScaleY
        val calibratedX = (scaledX + _uiState.value.calibrationOffsetX).coerceIn(0f, 1f)
        val calibratedY = (scaledY + _uiState.value.calibrationOffsetY).coerceIn(0f, 1f)

        _uiState.value = _uiState.value.copy(
            cursorPoint = FingerPoint(calibratedX, calibratedY),
            recognitionState = decision.recognitionState,
            isPinching = decision.isPinching,
            clickFlash = decision.isClickTriggered,
            errorMessage = null,
            previewHandLandmarks = landmarks
        )

        if (decision.isClickTriggered) {
            sessionClickCount++
            if (_uiState.value.isMacroRecording) {
                macroRecordingBuffer.add(MacroTap(calibratedX, calibratedY))
                _uiState.value = _uiState.value.copy(
                    macroRecordingTapCount = macroRecordingBuffer.size
                )
            } else {
                injectTap(calibratedX, calibratedY, source = "pinch")
            }
            telemetry.log(
                "click_triggered",
                mapOf(
                    "x" to "%.3f".format(decision.cursorX),
                    "y" to "%.3f".format(decision.cursorY)
                )
            )
            viewModelScope.launch {
                delay(140L)
                _uiState.value = _uiState.value.copy(clickFlash = false)
            }
        }

        if (decision.scrollDirection != ScrollGestureDetector.ScrollDirection.NONE) {
            injectScroll(calibratedX, calibratedY, decision.scrollDirection, decision.scrollDistance)
        }
    }

    private fun injectScroll(
        cursorX: Float,
        cursorY: Float,
        direction: ScrollGestureDetector.ScrollDirection,
        distance: Float
    ) {
        refreshAccessibilityTouchState()
        val swipeLength = (distance * 3.0f).coerceIn(0.05f, 0.4f)
        val startX = cursorX
        val startY = cursorY
        val endX = cursorX
        val endY = when (direction) {
            ScrollGestureDetector.ScrollDirection.UP -> (cursorY - swipeLength).coerceAtLeast(0f)
            ScrollGestureDetector.ScrollDirection.DOWN -> (cursorY + swipeLength).coerceAtMost(1f)
            else -> cursorY
        }
        val result = touchInjector.swipeNormalized(startX, startY, endX, endY)
        if (!result.accepted) {
            _uiState.update {
                it.copy(errorMessage = result.reason ?: "스크롤을 보내지 못했습니다.")
            }
        }
        telemetry.log(
            "scroll_injected",
            mapOf(
                "direction" to direction.name,
                "distance" to "%.3f".format(distance),
                "swipeLength" to "%.3f".format(swipeLength),
                "accepted" to result.accepted.toString()
            )
        )
    }

    private fun injectTap(x: Float, y: Float, source: String) {
        refreshAccessibilityTouchState()
        val result = touchInjector.tapNormalized(x, y)
        if (!result.accepted) {
            _uiState.update {
                it.copy(
                    errorMessage = result.reason ?: "실제 터치를 보내지 못했습니다. 접근성 권한을 확인해주세요."
                )
            }
            telemetry.log(
                "touch_injection_failed",
                mapOf(
                    "source" to source,
                    "reason" to (result.reason ?: "unknown")
                )
            )
            return
        }
        _uiState.update { it.copy(accessibilityTouchEnabled = true) }
        telemetry.log(
            "touch_injected",
            mapOf(
                "source" to source,
                "x" to "%.3f".format(x),
                "y" to "%.3f".format(y)
            )
        )
    }

    override fun onCleared() {
        simulationJob?.cancel()
        saveClickHoldJob?.cancel()
        saveSmoothingJob?.cancel()
        saveScaleJob?.cancel()
        savePerfThresholdJob?.cancel()
        perfPresetCooldownJob?.cancel()
        macroPlaybackJob?.cancel()
        super.onCleared()
    }

    private fun logSessionSummary() {
        if (sessionStartMs <= 0L) return
        val elapsedSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).coerceAtLeast(1L)
        val perfSummary = modePerfStats.entries.joinToString(";") { (mode, stat) ->
            val avg = if (stat.sampleCount == 0L) 0 else stat.totalProcessMs / stat.sampleCount
            "${mode.name}:avg=${avg}ms,drop=${stat.totalDropped}"
        }
        val currentSummary = SessionPerfSummary(
            endedAtMs = System.currentTimeMillis(),
            trackingMode = _uiState.value.trackingMode,
            durationSec = elapsedSec,
            clickCount = sessionClickCount,
            handLostCount = sessionHandLostCount,
            trackedFrames = sessionTrackedFrames,
            perfByMode = perfSummary.ifBlank { "no-samples" }.take(120)
        )
        val newHistory = listOf(currentSummary) + _uiState.value.sessionPerfHistory.take(4)
        _uiState.value = _uiState.value.copy(
            sessionPerfSummary = currentSummary,
            sessionPerfHistory = newHistory
        )
        viewModelScope.launch {
            settingsRepository.setSessionPerfHistoryRaw(encodeSessionHistory(newHistory))
        }
        telemetry.log(
            "session_summary",
            mapOf(
                "duration_sec" to elapsedSec.toString(),
                "click_count" to sessionClickCount.toString(),
                "hand_lost_count" to sessionHandLostCount.toString(),
                "tracked_frames" to sessionTrackedFrames.toString(),
                "mode" to _uiState.value.trackingMode.name,
                "perf_summary" to perfSummary.take(100)
            )
        )
    }

    private fun encodeSessionHistory(history: List<SessionPerfSummary>): String {
        val array = JSONArray()
        history.forEach {
            array.put(
                JSONObject().apply {
                    put("endedAtMs", it.endedAtMs)
                    put("trackingMode", it.trackingMode.name)
                    put("durationSec", it.durationSec)
                    put("clickCount", it.clickCount)
                    put("handLostCount", it.handLostCount)
                    put("trackedFrames", it.trackedFrames)
                    put("perfByMode", it.perfByMode)
                }
            )
        }
        return array.toString()
    }

    private fun decodeSessionHistory(raw: String): List<SessionPerfSummary> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val mode = runCatching {
                        TrackingMode.valueOf(obj.optString("trackingMode", TrackingMode.DUMMY.name))
                    }.getOrDefault(TrackingMode.DUMMY)
                    add(
                        SessionPerfSummary(
                            endedAtMs = obj.optLong("endedAtMs", 0L),
                            trackingMode = mode,
                            durationSec = obj.optLong("durationSec", 0L),
                            clickCount = obj.optInt("clickCount", 0),
                            handLostCount = obj.optInt("handLostCount", 0),
                            trackedFrames = obj.optInt("trackedFrames", 0),
                            perfByMode = obj.optString("perfByMode", "no-samples")
                        )
                    )
                }
            }.take(5)
        }.getOrDefault(emptyList())
    }

    private fun createUseCase(
        clickHoldMs: Long,
        smoothingAlpha: Float,
        preset: CursorTuningPreset
    ): ProcessHandLandmarksUseCase {
        val detector = GestureDetector(
            GestureConfig(
                holdDurationMs = clickHoldMs
            )
        )
        val filterParam = when (preset) {
            CursorTuningPreset.FAST -> FilterParam(minCutoff = 1.8f, beta = 0.55f, dCutoff = 1.2f)
            CursorTuningPreset.BALANCED -> FilterParam(minCutoff = 1.2f, beta = 0.35f, dCutoff = 1.0f)
            CursorTuningPreset.STABLE -> FilterParam(minCutoff = 0.8f, beta = 0.20f, dCutoff = 0.9f)
        }
        val minCutoff = (filterParam.minCutoff + (0.60f - smoothingAlpha) * 0.9f).coerceIn(0.6f, 2.2f)
        val beta = (filterParam.beta + (smoothingAlpha - 0.42f) * 0.9f).coerceIn(0.10f, 0.75f)
        return ProcessHandLandmarksUseCase(
            detector = detector,
            tapDetector = IndexTapGestureDetector(),
            stateMachine = GestureStateMachine(),
            cursorFilter = LowPassFilter2D(
                minCutoff = minCutoff,
                beta = beta,
                dCutoff = filterParam.dCutoff
            )
        )
    }

    private fun applyAspectRatioCorrection(
        nx: Float, ny: Float, rotationDegrees: Int
    ): FingerPoint {
        val s = _uiState.value
        val sourceX = if (s.invertX) 1f - nx else nx
        val sourceY = if (s.invertY) 1f - ny else ny
        val imgW = s.analysisImageWidth
        val imgH = s.analysisImageHeight
        if (imgW <= 0 || imgH <= 0) return FingerPoint(sourceX, sourceY)

        // MediaPipe 경로: sourceRotationDegrees = 0으로 고정되므로 rotated = false.
        // 다만 커서 좌표계는 논리 해상도(= HandLandmarks.logicalWidth/Height) 기준.
        // 현재 analysisImageWidth/Height는 원시 프레임 크기(e.g. 640×480)이므로,
        // 세로 화면에서는 논리 해상도가 480×640으로 교환된다.
        // rotationDegrees는 호출 시 항상 0이지만, fallback 경로를 위해 90/270 체크는 유지.
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val camW = if (rotated) imgH else imgW
        val camH = if (rotated) imgW else imgH
        val camAspect = camW.toFloat() / camH.toFloat()

        val screen = screenSize()
        if (screen.width <= 0 || screen.height <= 0) return FingerPoint(sourceX, sourceY)
        val screenAspect = screen.width.toFloat() / screen.height.toFloat()

        val ratioX: Float
        val ratioY: Float
        if (camAspect > screenAspect) {
            ratioX = screenAspect / camAspect
            ratioY = 1f
        } else {
            ratioX = 1f
            ratioY = camAspect / screenAspect
        }
        val correctedX = (0.5f + (sourceX - 0.5f) * ratioX).coerceIn(0f, 1f)
        val correctedY = (0.5f + (sourceY - 0.5f) * ratioY).coerceIn(0f, 1f)
        return FingerPoint(correctedX, correctedY)
    }

    private fun shouldRecommendLiveStream(metrics: AnalyzerMetrics): Boolean {
        val highEma = metrics.processEmaMs > 40f
        val highInterval = metrics.effectiveIntervalMs > 33L
        val dropRate = if (metrics.frameCount <= 0L) 0f else metrics.droppedFrames.toFloat() / metrics.frameCount.toFloat()
        return highEma || (highInterval && dropRate > 0.15f)
    }

    private fun evaluateAndApplyPerformancePolicy(metrics: AnalyzerMetrics) {
        if (!_uiState.value.autoPerformanceProtectEnabled) return
        val now = System.currentTimeMillis()
        val current = _uiState.value.performanceState
        val dropRate = if (metrics.frameCount <= 0L) 0f else metrics.droppedFrames.toFloat() / metrics.frameCount.toFloat()
        val next = when (current) {
            PerformanceState.NORMAL -> when {
                metrics.processEmaMs >= 70f || dropRate >= 0.32f -> PerformanceState.CRITICAL
                metrics.processEmaMs >= 52f || dropRate >= 0.22f -> PerformanceState.HOT
                metrics.processEmaMs >= 38f || dropRate >= 0.12f -> PerformanceState.WARM
                else -> PerformanceState.NORMAL
            }
            PerformanceState.WARM -> when {
                metrics.processEmaMs >= 65f || dropRate >= 0.28f -> PerformanceState.HOT
                metrics.processEmaMs <= 30f && dropRate <= 0.08f && now - lastPerfStateTransitionMs > 20_000L -> PerformanceState.NORMAL
                else -> PerformanceState.WARM
            }
            PerformanceState.HOT -> when {
                metrics.processEmaMs >= 80f || dropRate >= 0.36f -> PerformanceState.CRITICAL
                metrics.processEmaMs <= 42f && dropRate <= 0.14f && now - lastPerfStateTransitionMs > 25_000L -> PerformanceState.WARM
                else -> PerformanceState.HOT
            }
            PerformanceState.CRITICAL -> when {
                metrics.processEmaMs <= 55f && dropRate <= 0.22f && now - lastPerfStateTransitionMs > 30_000L -> PerformanceState.HOT
                else -> PerformanceState.CRITICAL
            }
        }
        applyPerformanceState(next, force = false)
    }

    private fun applyPerformanceState(state: PerformanceState, force: Boolean) {
        val now = System.currentTimeMillis()
        val prev = _uiState.value.performanceState
        if (!force && prev == state) return
        if (!force && now - lastPerfPolicyApplyMs < 1500L) return

        val targetVisionMode = when (state) {
            PerformanceState.NORMAL -> userPreferredVisionMode
            PerformanceState.WARM -> userPreferredVisionMode
            PerformanceState.HOT -> VisionInputMode.FAST
            PerformanceState.CRITICAL -> VisionInputMode.FAST
        }
        val targetPreset = when (state) {
            PerformanceState.NORMAL -> userPreferredCursorPreset
            PerformanceState.WARM -> CursorTuningPreset.STABLE
            PerformanceState.HOT -> CursorTuningPreset.STABLE
            PerformanceState.CRITICAL -> CursorTuningPreset.STABLE
        }
        val targetOverlay = when (state) {
            PerformanceState.NORMAL -> OverlayDetailLevel.FULL
            PerformanceState.WARM -> OverlayDetailLevel.LIGHT
            PerformanceState.HOT -> OverlayDetailLevel.LIGHT
            PerformanceState.CRITICAL -> OverlayDetailLevel.MINIMAL
        }
        val targetLoadScale = when (state) {
            PerformanceState.NORMAL -> 1f
            PerformanceState.WARM -> 1.25f
            PerformanceState.HOT -> 1.6f
            PerformanceState.CRITICAL -> 2.0f
        }
        val action = when (state) {
            PerformanceState.NORMAL -> "restore_user_profile"
            PerformanceState.WARM -> "stable_filter_and_interval_up"
            PerformanceState.HOT -> "fast_mode_and_light_overlay"
            PerformanceState.CRITICAL -> "minimal_overlay_and_max_interval"
        }

        _uiState.update {
            it.copy(
                performanceState = state,
                performancePolicyAction = action,
                visionInputMode = targetVisionMode,
                cursorTuningPreset = targetPreset,
                overlayDetailLevel = targetOverlay,
                analyzerLoadScale = targetLoadScale
            )
        }
        processHandLandmarksUseCase = createUseCase(
            clickHoldMs = _uiState.value.clickHoldMs,
            smoothingAlpha = _uiState.value.cursorSmoothingAlpha,
            preset = targetPreset
        )
        lastPerfStateTransitionMs = now
        lastPerfPolicyApplyMs = now
        telemetry.log(
            "performance_state_changed",
            mapOf(
                "from" to prev.name,
                "to" to state.name,
                "visionMode" to targetVisionMode.name,
                "cursorPreset" to targetPreset.name,
                "overlay" to targetOverlay.name,
                "loadScale" to targetLoadScale.toString()
            )
        )
    }

    private fun screenSize(): Size {
        val wm = getApplication<Application>().getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Size(bounds.width(), bounds.height())
        } else {
            @Suppress("DEPRECATION")
            val display = wm.defaultDisplay
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            Size(metrics.widthPixels, metrics.heightPixels)
        }
    }

    private data class ModePerfStat(
        var sampleCount: Long = 0L,
        var totalProcessMs: Long = 0L,
        var totalDropped: Long = 0L
    )

    private data class FilterParam(
        val minCutoff: Float,
        val beta: Float,
        val dCutoff: Float
    )
}
