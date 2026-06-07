package com.eunsik.aura.ui.viewmodel

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eunsik.aura.camera.AnalyzerMetrics
import com.eunsik.aura.data.config.FirebaseRemoteConfigProvider
import com.eunsik.aura.data.config.LocalRuntimeConfigProvider
import com.eunsik.aura.data.config.MergedRuntimeConfigProvider
import com.eunsik.aura.data.config.RuntimeConfig
import com.eunsik.aura.data.app.AppInfo
import com.eunsik.aura.data.app.InstalledAppsProvider
import com.eunsik.aura.data.hand.DummyHandLandmarkSource
import com.eunsik.aura.data.macro.MacroActionExecutor
import com.eunsik.aura.data.settings.DataStoreSettingsRepository
import com.eunsik.aura.data.telemetry.CompositeTelemetryLogger
import com.eunsik.aura.data.telemetry.FirebaseTelemetryLogger
import com.eunsik.aura.data.telemetry.LogcatTelemetryLogger
import com.eunsik.aura.data.touch.AccessibilityTouchInjector
import com.eunsik.aura.data.touch.AuraAccessibilityService
import com.eunsik.aura.domain.airtouch.AirTouchEngine
import com.eunsik.aura.domain.airtouch.AirTouchProfile
import com.eunsik.aura.domain.airtouch.AirTouchRuntimeState
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.domain.gesture.PinchScrollDispatchAccumulator
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.macro.AuraMacroJson
import com.eunsik.aura.domain.macro.MacroActionType
import com.eunsik.aura.domain.macro.MacroTap
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.HandRecognitionState
import com.eunsik.aura.domain.model.OverlayDetailLevel
import com.eunsik.aura.domain.model.PerformanceState
import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.domain.usecase.TrackingDecision
import com.eunsik.aura.service.AuraOverlayService
import org.json.JSONArray
import org.json.JSONObject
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
    val isFingerCurled: Boolean = false,
    val clickFlash: Boolean = false,
    val isPinchActive: Boolean = false,
    val debugStats: String = "idle",
    val errorMessage: String? = null,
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
    val gestureTriggerProgress: Float = 0f,
    val activeTriggerGesture: com.eunsik.aura.domain.macro.MacroTriggerGesture = com.eunsik.aura.domain.macro.MacroTriggerGesture.NONE,
    /** null: 아직 보고 전, 카메라 미사용 시에도 null일 수 있음 */
    val mediaPipeModelLoaded: Boolean? = null,
    val accessibilityTouchEnabled: Boolean = false,
    val lastProcessMs: Long = 0L,
    val processEmaMs: Float = 0f,
    val effectiveIntervalMs: Long = 0L,
    val droppedFrames: Long = 0L,
    val totalFrames: Long = 0L,
    val performanceState: PerformanceState = PerformanceState.NORMAL,
    val performancePolicyAction: String = "none",
    val analyzerLoadScale: Float = 1f,
    val overlayDetailLevel: OverlayDetailLevel = OverlayDetailLevel.FULL,
    val overlayPermissionGranted: Boolean = false,
    val externalUseEnabled: Boolean = false,
    val isOverlayServiceRunning: Boolean = false,
    /** 자주 쓰는 앱 화이트리스트 — true면 등록 앱에서만 외부 제어 동작 */
    val restrictToAllowedApps: Boolean = false,
    val allowedAppPackages: Set<String> = emptySet(),
    /** 앱 선택 UI용 설치 앱 목록 (지연 로드) */
    val installedApps: List<AppInfo> = emptyList(),
    /** 스크롤 감도 0~1 (기본 0.55) */
    val scrollSensitivity: Float = 0.55f,
    /** 클릭(탭) 감도 0~1 (기본 0.6) */
    val tapSensitivity: Float = 0.6f,
    /** 제스처 디버그 표시 여부 (상용 기본 OFF) */
    val showGestureDebug: Boolean = false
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
    private val macroActionExecutor = MacroActionExecutor(application.applicationContext)
    private val installedAppsProvider = InstalledAppsProvider(application.applicationContext)
    private val haptics = com.eunsik.aura.data.haptics.Haptics(application.applicationContext)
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
    private val airTouchEngine = AirTouchEngine()

    private val _uiState = MutableStateFlow(AuraUiState())
    val uiState: StateFlow<AuraUiState> = _uiState.asStateFlow()

    private var simulationJob: Job? = null
    private var noHandFrames: Int = 0
    private var calibrationHandLostFrames: Int = 0
    private var saveSmoothingJob: Job? = null
    private var saveScaleJob: Job? = null
    private var savePerfThresholdJob: Job? = null
    private var perfPresetCooldownJob: Job? = null
    private var macroPlaybackJob: Job? = null
    private val macroGestureDetector = com.eunsik.aura.domain.gesture.MacroGestureDetector()
    // 깜빡임 내성 유지 타이머 (600ms 유지 + 250ms 유예)
    private val macroGestureHold = com.eunsik.aura.domain.gesture.MacroGestureHold()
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
    private var userPreferredVisionMode: VisionInputMode = VisionInputMode.BALANCED
    private var userPreferredCursorPreset: CursorTuningPreset = CursorTuningPreset.BALANCED
    private val overlayStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AuraOverlayService.ACTION_OVERLAY_STATUS) {
                handleOverlayStatus(intent)
            }
        }
    }

    init {
        registerOverlayStatusReceiver()
        checkOverlayServiceRunning()
        refreshOverlayPermissionState()
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                _uiState.update {
                    it.copy(
                        isOnboardingDone = settings.onboardingDone,
                        trackingMode = settings.trackingMode,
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
                        externalUseEnabled = settings.externalUseEnabled,
                        perfThresholdPreset = resolvePreset(
                            settings.warningAvgMs,
                            settings.criticalAvgMs,
                            settings.warningDrop,
                            settings.criticalDrop
                        ),
                        macros = AuraMacroJson.decode(settings.macrosJson),
                        restrictToAllowedApps = settings.restrictToAllowedApps,
                        allowedAppPackages = settings.allowedAppPackages,
                        scrollSensitivity = settings.scrollSensitivity,
                        tapSensitivity = settings.tapSensitivity,
                        showGestureDebug = settings.showGestureDebug
                    )
                }
                applyAirTouchRuntimeState(
                    airTouchEngine.updateProfile(
                        AirTouchProfile(
                            visionInputMode = settings.visionInputMode,
                            cursorTuningPreset = settings.cursorTuningPreset,
                            cursorSmoothingAlpha = settings.cursorSmoothingAlpha,
                            autoPerformanceProtectEnabled = settings.autoPerformanceProtectEnabled,
                            calibrationOffsetX = settings.calibrationOffsetX,
                            calibrationOffsetY = settings.calibrationOffsetY,
                            calibrationScaleX = settings.calibrationScaleX,
                            calibrationScaleY = settings.calibrationScaleY,
                            invertX = settings.invertX,
                            invertY = settings.invertY,
                            scrollSensitivity = settings.scrollSensitivity,
                            tapSensitivity = settings.tapSensitivity
                        )
                    ),
                    logChange = false
                )
                userPreferredVisionMode = settings.visionInputMode
                userPreferredCursorPreset = settings.cursorTuningPreset
            }
        }
        viewModelScope.launch {
            runtimeConfigProvider.configFlow.collect { runtime ->
                val shouldApplyDefaultMode = _uiState.value.visionInputMode == VisionInputMode.BALANCED
                val appliedVisionMode = if (shouldApplyDefaultMode) {
                    runtime.defaultVisionInputMode
                } else {
                    _uiState.value.visionInputMode
                }
                if (shouldApplyDefaultMode) {
                    userPreferredVisionMode = appliedVisionMode
                    applyAirTouchRuntimeState(
                        airTouchEngine.updateProfile(currentAirTouchProfile().copy(visionInputMode = appliedVisionMode)),
                        logChange = false
                    )
                }
                _uiState.update { it.copy(
                    visionInputMode = appliedVisionMode,
                    experimentalVisionPathEnabled = runtime.enableExperimentalVisionPath,
                    remoteConfigAvailable = runtime.remoteConfigAvailable
                ) }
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
        refreshAccessibilityTouchState()
        refreshOverlayPermissionState()
        _uiState.update { it.copy(currentScreen = AuraScreen.SETTINGS) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(currentScreen = AuraScreen.MAIN) }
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
            it.copy(errorMessage = "접근성 설정에서 Aura Air Touch를 켜면 엄지와 검지를 붙였다 떼서 실제 화면 탭을 실행합니다.")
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

    fun toggleExternalUseEnabled() {
        val context = getApplication<Application>()
        val nextEnabled = !_uiState.value.externalUseEnabled
        refreshAccessibilityTouchState()
        refreshOverlayPermissionState()

        if (nextEnabled && !AuraAccessibilityService.isRunning()) {
            _uiState.update {
                it.copy(errorMessage = "외부 앱에서 탭하려면 먼저 실제 터치 권한이 필요합니다.")
            }
            openAccessibilitySettings()
            return
        }

        if (nextEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            _uiState.update { it.copy(errorMessage = "외부 앱 위에 커서를 표시하려면 다른 앱 위에 그리기 권한이 필요합니다.") }
            openOverlaySettings()
            return
        }

        _uiState.update {
            it.copy(
                externalUseEnabled = nextEnabled,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            settingsRepository.setExternalUseEnabled(nextEnabled)
        }
        telemetry.log("external_use_changed", mapOf("enabled" to nextEnabled.toString()))
    }

    private fun startOverlayServiceIfAllowed() {
        val context = getApplication<Application>()
        if (!_uiState.value.externalUseEnabled || _uiState.value.isOverlayServiceRunning) return
        if (!AuraAccessibilityService.isRunning()) {
            _uiState.update { it.copy(errorMessage = "외부 앱에서 탭하려면 먼저 실제 터치 권한을 켜 주세요.") }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            _uiState.update { it.copy(errorMessage = "외부 앱 사용을 위해 다른 앱 위에 그리기 권한이 필요합니다.") }
            return
        }
        val intent = Intent(context, com.eunsik.aura.service.AuraOverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
        _uiState.update { it.copy(isOverlayServiceRunning = true) }
        telemetry.log("overlay_service_started")
    }

    private fun stopOverlayService(context: Context = getApplication<Application>()) {
        val intent = Intent(context, com.eunsik.aura.service.AuraOverlayService::class.java)
        context.stopService(intent)
        _uiState.update { it.copy(isOverlayServiceRunning = false) }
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

    private fun registerOverlayStatusReceiver() {
        val filter = IntentFilter(AuraOverlayService.ACTION_OVERLAY_STATUS)
        // ContextCompat가 API 버전별 EXPORTED 플래그를 안전하게 처리(Android 14 크래시 방지).
        androidx.core.content.ContextCompat.registerReceiver(
            getApplication<Application>(),
            overlayStatusReceiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun handleOverlayStatus(intent: Intent) {
        val running = intent.getBooleanExtra(AuraOverlayService.EXTRA_RUNNING, false)
        val error = intent.getStringExtra(AuraOverlayService.EXTRA_ERROR)
        val lastProcessMs = intent.getLongExtra(AuraOverlayService.EXTRA_LAST_PROCESS_MS, _uiState.value.lastProcessMs)
        val processEmaMs = intent.getFloatExtra(AuraOverlayService.EXTRA_PROCESS_EMA_MS, _uiState.value.processEmaMs)
        val effectiveIntervalMs = intent.getLongExtra(
            AuraOverlayService.EXTRA_EFFECTIVE_INTERVAL_MS,
            _uiState.value.effectiveIntervalMs
        )
        val droppedFrames = intent.getLongExtra(AuraOverlayService.EXTRA_DROPPED_FRAMES, _uiState.value.droppedFrames)
        val totalFrames = intent.getLongExtra(AuraOverlayService.EXTRA_TOTAL_FRAMES, _uiState.value.totalFrames)
        val performanceState = runCatching {
            PerformanceState.valueOf(
                intent.getStringExtra(AuraOverlayService.EXTRA_PERFORMANCE_STATE)
                    ?: _uiState.value.performanceState.name
            )
        }.getOrDefault(_uiState.value.performanceState)
        val visionMode = runCatching {
            VisionInputMode.valueOf(
                intent.getStringExtra(AuraOverlayService.EXTRA_VISION_MODE)
                    ?: _uiState.value.visionInputMode.name
            )
        }.getOrDefault(_uiState.value.visionInputMode)
        _uiState.update {
            it.copy(
                isOverlayServiceRunning = running,
                // 새 에러가 있으면 표시하고, 없으면 직전 오버레이 에러를 정리한다(영구 잔류 방지).
                errorMessage = error,
                lastProcessMs = lastProcessMs,
                processEmaMs = processEmaMs,
                effectiveIntervalMs = effectiveIntervalMs,
                droppedFrames = droppedFrames,
                totalFrames = totalFrames,
                performanceState = performanceState,
                visionInputMode = visionMode
            )
        }
        if (!error.isNullOrBlank()) {
            telemetry.log("overlay_service_error", mapOf("message" to error.take(120)))
        }
    }

    private fun refreshOverlayPermissionState() {
        val context = getApplication<Application>()
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        _uiState.update { it.copy(overlayPermissionGranted = granted) }
    }

    fun startMacroRecording() {
        macroRecordingBuffer.clear()
        // 탭 위치는 에어 클릭으로 추가하므로 에어 터치가 켜져 있어야 한다.
        // 꺼져 있으면 클릭이 잡히지 않아 조용히 빈 기록이 되므로 명확히 안내한다.
        val message = if (_uiState.value.isAirTouchEnabled) {
            "매크로 기록: 에어 클릭(엄지+검지)으로 탭 위치를 추가하세요."
        } else {
            "먼저 가운데 버튼으로 에어 터치를 켜야 에어 클릭으로 위치를 기록할 수 있어요. (앱 실행·볼륨 등 시스템 동작 매크로는 탭 없이 바로 저장 가능)"
        }
        _uiState.update {
            it.copy(
                isMacroRecording = true,
                macroRecordingTapCount = 0,
                errorMessage = message
            )
        }
        telemetry.log("macro_record_start", mapOf("airTouchOn" to _uiState.value.isAirTouchEnabled.toString()))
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

    fun saveMacroRecording(
        name: String,
        triggerGesture: com.eunsik.aura.domain.macro.MacroTriggerGesture,
        actionType: MacroActionType = MacroActionType.TAP_SEQUENCE,
        targetPackage: String? = null
    ) {
        val taps = if (actionType.needsTaps) macroRecordingBuffer.toList() else emptyList()
        if (actionType.needsTaps && taps.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "저장할 탭이 없습니다. 에어 클릭으로 위치를 추가하세요.")
            }
            return
        }
        if (actionType == MacroActionType.LAUNCH_APP && targetPackage.isNullOrBlank()) {
            _uiState.update { it.copy(errorMessage = "실행할 앱을 먼저 선택하세요.") }
            return
        }
        val macro = AuraMacro(
            id = AuraMacroJson.newId(),
            name = name.trim().ifBlank { defaultMacroName(actionType, targetPackage) },
            createdAtMs = System.currentTimeMillis(),
            taps = taps,
            triggerGesture = triggerGesture,
            actionType = actionType,
            targetPackage = targetPackage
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
        telemetry.log(
            "macro_saved",
            mapOf("taps" to taps.size.toString(), "action" to actionType.name)
        )
    }

    private fun defaultMacroName(actionType: MacroActionType, targetPackage: String?): String {
        return when (actionType) {
            MacroActionType.TAP_SEQUENCE -> "나의 매크로"
            MacroActionType.LAUNCH_APP -> targetPackage?.let { installedAppsProvider.labelFor(it) } ?: "앱 실행"
            else -> actionType.label
        }
    }

    fun deleteMacro(id: String) {
        val next = _uiState.value.macros.filter { it.id != id }
        _uiState.update { it.copy(macros = next) }
        viewModelScope.launch { settingsRepository.setMacrosJson(AuraMacroJson.encode(next)) }
        telemetry.log("macro_deleted", mapOf("id" to id))
    }

    // ── 자주 쓰는 앱 화이트리스트 ──────────────────────────────────────────────
    /** 설치된 런처 앱 목록을 로드해 앱 선택 UI에 채운다(최초 1회면 충분). */
    fun loadInstalledApps() {
        if (_uiState.value.installedApps.isNotEmpty()) return
        viewModelScope.launch {
            val apps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                installedAppsProvider.loadLaunchableApps()
            }
            _uiState.update { it.copy(installedApps = apps) }
        }
    }

    fun setRestrictToAllowedApps(enabled: Boolean) {
        _uiState.update { it.copy(restrictToAllowedApps = enabled) }
        viewModelScope.launch { settingsRepository.setRestrictToAllowedApps(enabled) }
        telemetry.log("restrict_to_allowed_apps_changed", mapOf("enabled" to enabled.toString()))
    }

    fun toggleAllowedApp(packageName: String) {
        val current = _uiState.value.allowedAppPackages
        val next = if (packageName in current) current - packageName else current + packageName
        _uiState.update { it.copy(allowedAppPackages = next) }
        viewModelScope.launch { settingsRepository.setAllowedAppPackages(next) }
        telemetry.log(
            "allowed_app_toggled",
            mapOf("pkg" to packageName, "count" to next.size.toString())
        )
    }

    fun playMacro(id: String) {
        val macro = _uiState.value.macros.find { it.id == id } ?: return
        macroGestureHold.reset()
        macroGestureDetector.reset()
        _uiState.update {
            it.copy(
                activeTriggerGesture = com.eunsik.aura.domain.macro.MacroTriggerGesture.NONE,
                gestureTriggerProgress = 0f
            )
        }
        // 시스템 동작 매크로(볼륨/앱 실행/뒤로가기 등)는 좌표 재생이 필요 없고 에어 터치도 요구하지 않는다.
        if (macro.actionType != MacroActionType.TAP_SEQUENCE) {
            val result = macroActionExecutor.execute(macro)
            if (result.success) haptics.macro()
            _uiState.update { it.copy(errorMessage = result.message) }
            telemetry.log(
                "macro_action_executed",
                mapOf("id" to id, "action" to macro.actionType.name, "ok" to result.success.toString())
            )
            return
        }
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
        _uiState.update { it.copy(
            experimentalVisionPathEnabled = enabled,
            experimentalVisionOverridden = enabled != _uiState.value.remoteExperimentalVisionPathEnabled
        ) }
        telemetry.log("experimental_vision_toggled", mapOf("enabled" to enabled.toString()))
    }

    fun setDefaultVisionInputMode(mode: VisionInputMode) {
        localRuntimeConfig = localRuntimeConfig.copy(defaultVisionInputMode = mode)
        localRuntimeConfigProvider.update(localRuntimeConfig)
        _uiState.update { it.copy(
            defaultVisionModeOverridden = mode != _uiState.value.remoteDefaultVisionInputMode
        ) }
        telemetry.log("local_default_vision_mode_set", mapOf("mode" to mode.name))
    }

    fun openGuideOverlay() {
        _uiState.update { it.copy(showGuideOverlay = true) }
    }

    fun closeGuideOverlay() {
        _uiState.update { it.copy(showGuideOverlay = false) }
    }

    fun clearSessionPerfHistory() {
        _uiState.update { it.copy(
            sessionPerfHistory = emptyList(),
            sessionPerfSummary = SessionPerfSummary()
        ) }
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
        _uiState.update { it.copy(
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
        ) }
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
            _uiState.update { it.copy(
                perfPresetFeedbackMessage = "약 ${remainingMs}ms 후 다시 시도해주세요.",
                perfPresetDiffMessage = "프리셋 연속 적용은 0.5초 간격으로 제한됩니다."
            ) }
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
        _uiState.update { it.copy(
            perfPresetFeedbackMessage = "임계치 프리셋 적용: $presetKo",
            perfPresetDiffMessage = diff
        ) }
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

    private fun currentAirTouchProfile(state: AuraUiState = _uiState.value): AirTouchProfile {
        return AirTouchProfile(
            visionInputMode = userPreferredVisionMode,
            cursorTuningPreset = userPreferredCursorPreset,
            cursorSmoothingAlpha = state.cursorSmoothingAlpha,
            autoPerformanceProtectEnabled = state.autoPerformanceProtectEnabled,
            calibrationOffsetX = state.calibrationOffsetX,
            calibrationOffsetY = state.calibrationOffsetY,
            calibrationScaleX = state.calibrationScaleX,
            calibrationScaleY = state.calibrationScaleY,
            invertX = state.invertX,
            invertY = state.invertY,
            scrollSensitivity = state.scrollSensitivity,
            tapSensitivity = state.tapSensitivity
        )
    }

    private fun applyAirTouchRuntimeState(
        runtime: AirTouchRuntimeState,
        logChange: Boolean = true
    ) {
        val previous = _uiState.value.performanceState
        _uiState.update {
            it.copy(
                performanceState = runtime.performanceState,
                performancePolicyAction = runtime.performancePolicyAction,
                visionInputMode = runtime.visionInputMode,
                cursorTuningPreset = runtime.cursorTuningPreset,
                overlayDetailLevel = runtime.overlayDetailLevel,
                analyzerLoadScale = runtime.analyzerLoadScale
            )
        }
        if (logChange && previous != runtime.performanceState) {
            telemetry.log(
                "performance_state_changed",
                mapOf(
                    "from" to previous.name,
                    "to" to runtime.performanceState.name,
                    "visionMode" to runtime.visionInputMode.name,
                    "cursorPreset" to runtime.cursorTuningPreset.name,
                    "overlay" to runtime.overlayDetailLevel.name,
                    "loadScale" to runtime.analyzerLoadScale.toString()
                )
            )
        }
    }

    fun completeOnboarding() {
        _uiState.update { it.copy(isOnboardingDone = true, showGuideOverlay = false) }
        viewModelScope.launch { settingsRepository.setOnboardingDone(true) }
        telemetry.log("onboarding_complete")
    }

    fun toggleAirTouch() {
        val nextEnabled = !_uiState.value.isAirTouchEnabled
        _uiState.update { it.copy(
            isAirTouchEnabled = nextEnabled,
            errorMessage = null
        ) }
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
            startOverlayServiceIfAllowed()
            if (_uiState.value.trackingMode == TrackingMode.DUMMY) startSimulation()
        } else {
            logSessionSummary()
            stopSimulation()
            // 진행 중이던 캘리브레이션은 에어터치 종료와 함께 깔끔히 취소(반쪽 상태 잔류 방지).
            if (_uiState.value.isCalibrating) {
                centerCalibrationSamples.clear()
                edgeCalibrationSamples.clear()
                calibrationHandLostFrames = 0
                _uiState.update {
                    it.copy(isCalibrating = false, calibrationStage = CalibrationStage.IDLE, calibrationProgress = 0f)
                }
            }
            if (_uiState.value.isOverlayServiceRunning) {
                stopOverlayService()
                telemetry.log("overlay_service_stopped", mapOf("reason" to "air_touch_disabled"))
            }
        }
    }

    fun toggleTrackingMode() {
        val next = if (_uiState.value.trackingMode == TrackingMode.DUMMY) {
            TrackingMode.CAMERA
        } else {
            TrackingMode.DUMMY
        }
        _uiState.update { it.copy(
            trackingMode = next,
            debugStats = "mode=${next.name.lowercase()}",
            errorMessage = null
        ) }
        telemetry.log("tracking_mode_changed", mapOf("mode" to next.name))
        viewModelScope.launch { settingsRepository.setTrackingMode(next) }
        if (_uiState.value.isAirTouchEnabled) {
            if (next == TrackingMode.DUMMY) startSimulation() else stopSimulation()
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

        if (stat.sampleCount % METRICS_TELEMETRY_INTERVAL == 0L) {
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
        }

        _uiState.update { s ->
            s.copy(
                debugStats = "frame=${metrics.frameCount} drop=${metrics.droppedFrames} ms=${metrics.lastProcessMs}",
                lastProcessMs = metrics.lastProcessMs,
                processEmaMs = metrics.processEmaMs,
                effectiveIntervalMs = metrics.effectiveIntervalMs,
                droppedFrames = metrics.droppedFrames,
                totalFrames = metrics.frameCount
            )
        }
        airTouchEngine.updatePerformance(
            processEmaMs = metrics.processEmaMs,
            frameCount = metrics.frameCount,
            droppedFrames = metrics.droppedFrames,
            nowMs = System.currentTimeMillis()
        )?.let { applyAirTouchRuntimeState(it) }
    }

    fun onCameraPermissionDenied() {
        _uiState.update { it.copy(
            errorMessage = "카메라 권한이 필요합니다. 설정에서 권한을 허용해주세요."
        ) }
        telemetry.log("camera_permission_denied")
    }

    fun onCameraBindingFailed(cause: Throwable) {
        val detail = cause.message?.take(120)?.let { " ($it)" }.orEmpty()
        _uiState.update { it.copy(
            errorMessage =
                "카메라를 시작하지 못했습니다. 에뮬레이터는 Extended controls → Camera 에서 웹캠을 연결하거나 실기기에서 실행해 주세요.$detail"
        ) }
        telemetry.log("camera_bind_failed", mapOf("type" to cause.javaClass.simpleName))
    }

    fun onAppPause() {
        if (_uiState.value.trackingMode == TrackingMode.DUMMY) {
            simulationJob?.cancel()
        }
    }

    fun onAppResume() {
        refreshAccessibilityTouchState()
        refreshOverlayPermissionState()
        checkOverlayServiceRunning()
        if (!_uiState.value.isAirTouchEnabled && _uiState.value.isOverlayServiceRunning) {
            stopOverlayService()
            telemetry.log("overlay_service_stopped", mapOf("reason" to "air_touch_inactive_on_resume"))
        }
        if (_uiState.value.isAirTouchEnabled && _uiState.value.trackingMode == TrackingMode.DUMMY) {
            startSimulation()
        }
    }

    private fun refreshAccessibilityTouchState() {
        _uiState.update {
            it.copy(accessibilityTouchEnabled = AuraAccessibilityService.isRunning())
        }
    }

    fun updateCursorSmoothingAlpha(value: Float) {
        _uiState.update { it.copy(cursorSmoothingAlpha = value) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        saveSmoothingJob?.cancel()
        saveSmoothingJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setCursorSmoothingAlpha(value)
        }
    }

    private var saveScrollSensJob: Job? = null
    private var saveTapSensJob: Job? = null

    fun setShowGestureDebug(enabled: Boolean) {
        _uiState.update { it.copy(showGestureDebug = enabled, errorMessage = null) }
        viewModelScope.launch { settingsRepository.setShowGestureDebug(enabled) }
        telemetry.log("gesture_debug_toggled", mapOf("enabled" to enabled.toString()))
    }

    fun updateScrollSensitivity(value: Float) {
        val v = value.coerceIn(0f, 1f)
        _uiState.update { it.copy(scrollSensitivity = v) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        saveScrollSensJob?.cancel()
        saveScrollSensJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setScrollSensitivity(v)
        }
        telemetry.log("scroll_sensitivity_changed", mapOf("value" to "%.2f".format(v)))
    }

    fun updateTapSensitivity(value: Float) {
        val v = value.coerceIn(0f, 1f)
        _uiState.update { it.copy(tapSensitivity = v) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        saveTapSensJob?.cancel()
        saveTapSensJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setTapSensitivity(v)
        }
        telemetry.log("tap_sensitivity_changed", mapOf("value" to "%.2f".format(v)))
    }

    fun setCursorTuningPreset(preset: CursorTuningPreset) {
        _uiState.update { it.copy(cursorTuningPreset = preset) }
        userPreferredCursorPreset = preset
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        viewModelScope.launch { settingsRepository.setCursorTuningPreset(preset) }
        telemetry.log("cursor_preset_changed", mapOf("preset" to preset.name))
    }

    fun setInvertAxes(invertX: Boolean, invertY: Boolean) {
        _uiState.update { it.copy(invertX = invertX, invertY = invertY) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        viewModelScope.launch { settingsRepository.setInvertAxes(invertX, invertY) }
        telemetry.log(
            "cursor_axis_invert_changed",
            mapOf("invertX" to invertX.toString(), "invertY" to invertY.toString())
        )
    }

    fun setAutoPerformanceProtectEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoPerformanceProtectEnabled = enabled) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        viewModelScope.launch { settingsRepository.setAutoPerformanceProtectEnabled(enabled) }
        if (!enabled) {
            applyAirTouchRuntimeState(airTouchEngine.resetPerformance())
        }
    }

    fun startCalibration() {
        centerCalibrationSamples.clear()
        edgeCalibrationSamples.clear()
        pendingOffsetX = 0f
        pendingOffsetY = 0f
        _uiState.update { it.copy(
            isCalibrating = true,
            calibrationProgress = 0f,
            errorMessage = "1/2 단계: 손가락을 화면 중앙에 고정해주세요.",
            calibrationStage = CalibrationStage.CENTER_HOLD
        ) }
        telemetry.log("calibration_started")
    }

    fun updateCalibrationScale(x: Float, y: Float) {
        _uiState.update { it.copy(calibrationScaleX = x, calibrationScaleY = y) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        saveScaleJob?.cancel()
        saveScaleJob = viewModelScope.launch {
            delay(200L)
            settingsRepository.setCalibrationScale(x, y)
        }
    }

    fun setVisionInputMode(mode: VisionInputMode) {
        userPreferredVisionMode = mode
        _uiState.update { it.copy(
            visionInputMode = mode,
            debugStats = "vision_mode=${mode.name.lowercase()}"
        ) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        viewModelScope.launch { settingsRepository.setVisionInputMode(mode) }
        telemetry.log("vision_input_mode_changed", mapOf("mode" to mode.name))
    }

    fun resetCalibration() {
        _uiState.update { it.copy(
            calibrationOffsetX = 0f,
            calibrationOffsetY = 0f,
            calibrationScaleX = 1f,
            calibrationScaleY = 1f,
            errorMessage = "캘리브레이션 값이 초기화되었습니다.",
            calibrationStage = CalibrationStage.IDLE
        ) }
        applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
        viewModelScope.launch { settingsRepository.resetCalibration() }
        telemetry.log("calibration_reset")
    }

    fun onCameraLandmarks(landmarks: HandLandmarks?) {
        if (macroPlaybackJob?.isActive == true) return
        if (_uiState.value.isOverlayServiceRunning) return
        if (_uiState.value.trackingMode != TrackingMode.CAMERA) return
        if (!_uiState.value.isAirTouchEnabled) return
        updateWithLandmarks(landmarks)
    }

    private fun startSimulation() {
        simulationJob?.cancel()
        simulationJob = viewModelScope.launch {
            while (true) {
                // 오버레이(외부 앱) 모드가 실제 주입을 담당하는 동안에는 시뮬레이션 주입을 멈춰 이중 주입을 막는다.
                if (!_uiState.value.isOverlayServiceRunning) {
                    updateWithLandmarks(dummySource.latest())
                }
                delay(32L)
            }
        }
    }

    private fun stopSimulation() {
        simulationJob?.cancel()
        _uiState.update { it.copy(
            recognitionState = HandRecognitionState.NO_HAND,
            isFingerCurled = false,
            clickFlash = false
        ) }
    }

    private fun updateWithLandmarks(landmarks: HandLandmarks?) {
        if (macroPlaybackJob?.isActive == true) return
        if (landmarks == null || !landmarks.isHandDetected) {
            macroGestureHold.reset()
            macroGestureDetector.reset()
            _uiState.update {
                it.copy(
                    activeTriggerGesture = com.eunsik.aura.domain.macro.MacroTriggerGesture.NONE,
                    gestureTriggerProgress = 0f,
                    isFingerCurled = false,
                    isPinchActive = false,
                    clickFlash = false
                )
            }
            noHandFrames++
            if (noHandFrames >= analysisConfig.noHandThresholdFrames) {
                _uiState.update { it.copy(
                    recognitionState = HandRecognitionState.NO_HAND,
                    isFingerCurled = false,
                    isPinchActive = false,
                    clickFlash = false,
                    errorMessage = "손이 보이지 않아요. 밝은 환경에서 손을 화면 중앙으로 이동해주세요."
                ) }
                sessionHandLostCount++
                telemetry.log("hand_lost", mapOf("frames" to noHandFrames.toString()))
            }
            // 캘리브레이션 도중 손을 오래 놓치면 영구 멈춤을 막기 위해 자동 취소한다.
            if (_uiState.value.isCalibrating) {
                calibrationHandLostFrames++
                if (calibrationHandLostFrames >= CALIBRATION_HANDLOST_LIMIT) {
                    centerCalibrationSamples.clear()
                    edgeCalibrationSamples.clear()
                    calibrationHandLostFrames = 0
                    _uiState.update { it.copy(
                        isCalibrating = false,
                        calibrationStage = CalibrationStage.IDLE,
                        calibrationProgress = 0f,
                        errorMessage = "손을 놓쳐 캘리브레이션을 취소했습니다. 다시 시도해주세요."
                    ) }
                    telemetry.log("calibration_cancelled_handlost")
                }
            }
            return
        }
        noHandFrames = 0
        calibrationHandLostFrames = 0
        sessionTrackedFrames++

        val now = System.currentTimeMillis()
        val frame = airTouchEngine.process(landmarks, now)
        val decision = frame.decision

        // ── 매크로 제스처 트리거 검사 ──
        var macroGestureDebug: String? = null
        if (!_uiState.value.isCalibrating && !_uiState.value.isMacroRecording) {
            val gesture = macroGestureDetector.detect(
                points = landmarks.points,
                logicalWidth = landmarks.logicalWidth,
                logicalHeight = landmarks.logicalHeight
            )
            // 손가락 펴짐 상태 + 판정 결과를 디버그로 노출(디버그 표시가 켜졌을 때만).
            if (_uiState.value.showGestureDebug) {
                macroGestureDebug = "손 모양: ${macroGestureDetector.lastDebug()}"
            }
            // 깜빡임 내성 유지 타이머: 순간적 NONE/흔들림에도 유지가 끊기지 않고 600ms를 채우면 1회 발동.
            val holdState = macroGestureHold.update(gesture, now)
            _uiState.update {
                it.copy(
                    activeTriggerGesture = holdState.activeGesture,
                    gestureTriggerProgress = holdState.progress
                )
            }
            if (holdState.justFired) {
                val matchedMacro = _uiState.value.macros.find { it.triggerGesture == holdState.activeGesture }
                if (matchedMacro != null) playMacro(matchedMacro.id)
            }
        }
        if (_uiState.value.isCalibrating && _uiState.value.calibrationStage == CalibrationStage.CENTER_HOLD) {
            centerCalibrationSamples.add(FingerPoint(decision.cursorX, decision.cursorY))
            val progress = centerCalibrationSamples.size.toFloat() / centerSampleTarget.toFloat()
            _uiState.update { it.copy(calibrationProgress = (progress * 0.5f).coerceIn(0f, 0.5f)) }
            if (centerCalibrationSamples.size >= centerSampleTarget) {
                val avgX = centerCalibrationSamples.map { it.x }.average().toFloat()
                val avgY = centerCalibrationSamples.map { it.y }.average().toFloat()
                pendingOffsetX = (0.5f - avgX).coerceIn(-0.35f, 0.35f)
                pendingOffsetY = (0.5f - avgY).coerceIn(-0.35f, 0.35f)
                _uiState.update { it.copy(
                    calibrationOffsetX = pendingOffsetX,
                    calibrationOffsetY = pendingOffsetY,
                    calibrationStage = CalibrationStage.EDGE_TRACE,
                    errorMessage = "2/2 단계: 화면 가장자리로 손을 천천히 이동해주세요."
                ) }
                centerCalibrationSamples.clear()
            }
        } else if (_uiState.value.isCalibrating && _uiState.value.calibrationStage == CalibrationStage.EDGE_TRACE) {
            edgeCalibrationSamples.add(FingerPoint(decision.cursorX, decision.cursorY))
            val edgeProgress = edgeCalibrationSamples.size.toFloat() / edgeSampleTarget.toFloat()
            _uiState.update { it.copy(
                calibrationProgress = (0.5f + edgeProgress * 0.5f).coerceIn(0.5f, 1f)
            ) }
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

                _uiState.update { it.copy(
                    calibrationOffsetX = pendingOffsetX,
                    calibrationOffsetY = pendingOffsetY,
                    calibrationScaleX = scaleX,
                    calibrationScaleY = scaleY,
                    isCalibrating = false,
                    calibrationProgress = 1f,
                    calibrationStage = CalibrationStage.IDLE,
                    errorMessage = "캘리브레이션(2단계)이 완료되었습니다."
                ) }
                applyAirTouchRuntimeState(airTouchEngine.updateProfile(currentAirTouchProfile()), logChange = false)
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

        val calibratedX = frame.calibratedCursorPoint.x
        val calibratedY = frame.calibratedCursorPoint.y
        dispatchAccumulatedScroll(decision)

        val currentState = _uiState.value
        val cursorMovedEnough =
            kotlin.math.abs(currentState.cursorPoint.x - calibratedX) > MIN_CURSOR_UI_DELTA ||
                kotlin.math.abs(currentState.cursorPoint.y - calibratedY) > MIN_CURSOR_UI_DELTA
        val interactionChanged =
            currentState.recognitionState != decision.recognitionState ||
                currentState.isFingerCurled != decision.isFingerCurled ||
                currentState.isPinchActive != decision.isPinchActive ||
                decision.isClickTriggered ||
                decision.isScrollActive ||
                decision.scrollRearmed ||
                decision.debugEvent != null ||
                macroGestureDebug != null ||
                currentState.errorMessage != null

        if (!currentState.isCalibrating && !cursorMovedEnough && !interactionChanged) {
            return
        }

        _uiState.update { it.copy(
            cursorPoint      = frame.calibratedCursorPoint,
            recognitionState = decision.recognitionState,
            isFingerCurled   = decision.isFingerCurled,
            clickFlash       = decision.isClickTriggered,
            isPinchActive    = decision.isPinchActive,
            // 디버그 표시가 켜졌을 때만 스크롤/클릭/손모양 디버그를 노출(상용 기본 OFF → 깨끗한 화면)
            errorMessage     = if (_uiState.value.showGestureDebug) (decision.debugEvent ?: macroGestureDebug) else null
        ) }

        if (decision.isClickTriggered && !decision.isScrollActive) {
            sessionClickCount++
            if (_uiState.value.isMacroRecording) {
                // 저장 시점(JSON)과 동일한 상한을 녹화 시점에도 적용해 재시작 전후 동작이 일치하게 한다.
                if (macroRecordingBuffer.size < MAX_MACRO_TAPS) {
                    macroRecordingBuffer.add(MacroTap(calibratedX, calibratedY))
                    _uiState.update { it.copy(
                        macroRecordingTapCount = macroRecordingBuffer.size
                    ) }
                } else {
                    _uiState.update { it.copy(
                        errorMessage = "매크로 탭은 최대 ${MAX_MACRO_TAPS}개까지 기록됩니다."
                    ) }
                }
            } else {
                injectTap(calibratedX, calibratedY, source = "curl")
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
                _uiState.update { it.copy(clickFlash = false) }
            }
        }
    }

    private val scrollDispatchAccumulator = PinchScrollDispatchAccumulator()

    /** UI 스로틀(early-return)과 무관하게 스크롤 누적·디스패치 */
    private fun dispatchAccumulatedScroll(decision: TrackingDecision) {
        // 캘리브레이션/매크로 녹화 중에는 실제 스크롤 주입을 막는다(가장자리 추적 중 오스크롤 방지).
        if (_uiState.value.isCalibrating || _uiState.value.isMacroRecording) {
            scrollDispatchAccumulator.reset()
            return
        }
        if (decision.isClickTriggered && !decision.isScrollActive) {
            scrollDispatchAccumulator.reset()
            return
        }
        val dispatch = scrollDispatchAccumulator.tick(decision, System.currentTimeMillis())
        if (dispatch != null) {
            injectScroll(dispatch.first, dispatch.second)
        }
    }

    private fun injectScroll(velocityX: Float, velocityY: Float) {
        refreshAccessibilityTouchState()
        val result = touchInjector.scrollNormalized(velocityX, velocityY)
        if (!result.accepted) {
            _uiState.update {
                it.copy(errorMessage = result.reason ?: "스크롤을 보내지 못했습니다. 접근성 권한을 확인해주세요.")
            }
            telemetry.log("scroll_injection_failed", mapOf("reason" to (result.reason ?: "unknown")))
        }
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
        haptics.click()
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
        saveSmoothingJob?.cancel()
        saveScaleJob?.cancel()
        savePerfThresholdJob?.cancel()
        saveScrollSensJob?.cancel()
        saveTapSensJob?.cancel()
        perfPresetCooldownJob?.cancel()
        macroPlaybackJob?.cancel()
        runCatching { getApplication<Application>().unregisterReceiver(overlayStatusReceiver) }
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
        _uiState.update { it.copy(
            sessionPerfSummary = currentSummary,
            sessionPerfHistory = newHistory
        ) }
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

    private data class ModePerfStat(
        var sampleCount: Long = 0L,
        var totalProcessMs: Long = 0L,
        var totalDropped: Long = 0L
    )

    private companion object {
        const val MIN_CURSOR_UI_DELTA = 0.002f
        /** METRICS_SAMPLE(90) × 6 ≈ 18s@30fps마다 1회 텔레메트리 */
        private const val METRICS_TELEMETRY_INTERVAL = 6L
        /** 캘리브레이션 중 손을 이 프레임 수만큼 놓치면 자동 취소(약 1.5초@30fps). */
        private const val CALIBRATION_HANDLOST_LIMIT = 45
        /** 매크로 1개당 최대 탭 수 (AuraMacroJson과 동일). */
        private const val MAX_MACRO_TAPS = 32
    }
}
