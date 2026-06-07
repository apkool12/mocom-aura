package com.eunsik.aura.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.eunsik.aura.camera.AnalyzerMetrics
import com.eunsik.aura.camera.CameraPreviewController
import com.eunsik.aura.camera.HandLandmarkAnalyzer
import com.eunsik.aura.data.hand.MediaPipeHandLandmarkSource
import com.eunsik.aura.data.macro.MacroActionExecutor
import com.eunsik.aura.data.settings.DataStoreSettingsRepository
import com.eunsik.aura.data.touch.AccessibilityTouchInjector
import com.eunsik.aura.domain.airtouch.AirTouchEngine
import com.eunsik.aura.domain.airtouch.AirTouchProfile
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.domain.gesture.MacroGestureDetector
import com.eunsik.aura.domain.gesture.PinchScrollDispatchAccumulator
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.macro.AuraMacroJson
import com.eunsik.aura.domain.macro.MacroActionType
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import kotlinx.coroutines.delay
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.VisionInputMode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AuraOverlayService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle = lifecycleRegistry
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        const val ACTION_STOP = "com.eunsik.aura.ACTION_STOP"
        const val ACTION_OVERLAY_STATUS = "com.eunsik.aura.ACTION_OVERLAY_STATUS"
        const val EXTRA_RUNNING = "running"
        const val EXTRA_ERROR = "error"
        const val EXTRA_LAST_PROCESS_MS = "last_process_ms"
        const val EXTRA_PROCESS_EMA_MS = "process_ema_ms"
        const val EXTRA_EFFECTIVE_INTERVAL_MS = "effective_interval_ms"
        const val EXTRA_DROPPED_FRAMES = "dropped_frames"
        const val EXTRA_TOTAL_FRAMES = "total_frames"
        const val EXTRA_VISION_MODE = "vision_mode"
        const val EXTRA_PERFORMANCE_STATE = "performance_state"
        /** 800ms: Diagnostics 브로드캐스트·메인 핸들러 ~7%↓ (사이클 5 700→750 이후) */
        private const val STATUS_BROADCAST_INTERVAL_MS = 800L
        /** 디버그 토스트 최소 간격 */
        private const val DEBUG_TOAST_MIN_INTERVAL_MS = 350L
    }

    private lateinit var windowManager: WindowManager
    private lateinit var cursorView: AuraCursorOverlayView
    private lateinit var settingsRepository: DataStoreSettingsRepository
    private lateinit var touchInjector: AccessibilityTouchInjector

    private val cameraController = CameraPreviewController()
    private var handSource: MediaPipeHandLandmarkSource? = null

    private var currentSettings = AuraSettingsState()
    private val airTouchEngine = AirTouchEngine()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastStatusBroadcastAtMs: Long = 0L

    // 매크로(제스처 트리거) 지원 — 외부 앱 모드에서도 손 모양으로 매크로 실행.
    // processLandmarks는 analyzer 스레드에서 호출되고 currentMacros는 main 코루틴에서 쓰이므로
    // 가시성 보장을 위해 @Volatile로 둔다(없으면 매크로가 빈 것으로 보여 트리거가 영영 안 됨).
    private lateinit var macroActionExecutor: MacroActionExecutor
    private lateinit var haptics: com.eunsik.aura.data.haptics.Haptics
    private val macroGestureDetector = MacroGestureDetector()
    private val macroGestureHold = com.eunsik.aura.domain.gesture.MacroGestureHold()
    @Volatile
    private var currentMacros: List<AuraMacro> = emptyList()
    @Volatile
    private var macroPlaying: Boolean = false

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d("AuraOverlay", "Service onCreate")
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        NotificationHelper.createChannel(this)
        // Android 14+: 백그라운드에서 camera FGS 시작 시 예외가 날 수 있으므로 보호한다.
        val foregroundOk = runCatching {
            startForeground(NotificationHelper.NOTIFICATION_ID, NotificationHelper.buildForegroundNotification(this))
        }.isSuccess
        if (!foregroundOk) {
            android.util.Log.e("AuraOverlay", "startForeground 실패 — 서비스 종료")
            broadcastOverlayStatus(running = false, error = "포그라운드 서비스를 시작하지 못했습니다. 앱을 연 상태에서 외부 앱 모드를 켜 주세요.")
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        cursorView = AuraCursorOverlayView(this)
        settingsRepository = DataStoreSettingsRepository(applicationContext)
        touchInjector = AccessibilityTouchInjector(applicationContext)
        macroActionExecutor = MacroActionExecutor(applicationContext)
        haptics = com.eunsik.aura.data.haptics.Haptics(applicationContext)

        // 오버레이 권한이 시작 직전 철회됐을 수 있으므로 addView를 보호한다.
        val params = cursorView.createLayoutParams()
        val added = runCatching { windowManager.addView(cursorView, params) }.isSuccess
        if (!added) {
            android.util.Log.e("AuraOverlay", "overlay addView 실패 — 권한 확인 필요")
            broadcastOverlayStatus(running = false, error = "다른 앱 위에 그리기 권한이 필요합니다.")
            stopSelf()
            return
        }

        observeSettings()
        broadcastOverlayStatus(running = true)

        android.widget.Toast.makeText(this, "Aura 외부 앱 모드 시작됨", android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onBind(intent: Intent?): android.os.IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d("AuraOverlay", "Service onStartCommand: ${intent?.action}")
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // 사용자가 직접 켜는 권한 기반 서비스이므로 OS의 무음 재시작은 원치 않는다.
        // (재시작 시 앱이 백그라운드면 Android 14에서 camera FGS 시작이 예외가 나고 카메라를 재점유함)
        return START_NOT_STICKY
    }

    private fun observeSettings() {
        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = AuraSettingsState(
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
                    restrictToAllowedApps = settings.restrictToAllowedApps,
                    allowedAppPackages = settings.allowedAppPackages,
                    scrollSensitivity = settings.scrollSensitivity,
                    tapSensitivity = settings.tapSensitivity,
                    showGestureDebug = settings.showGestureDebug
                )
                currentMacros = AuraMacroJson.decode(settings.macrosJson)

                airTouchEngine.updateProfile(currentSettings.toAirTouchProfile())

                if (handSource == null) {
                    restartCamera()
                }
            }
        }
    }

    private fun restartCamera() {
        stopCamera()

        handSource = MediaPipeHandLandmarkSource(
            context = applicationContext,
            visionInputModeProvider = { airTouchEngine.runtimeState.visionInputMode },
            performanceStateProvider = { airTouchEngine.runtimeState.performanceState }
        )

        val analyzer = HandLandmarkAnalyzer(
            handSource = handSource!!,
            config = AnalysisConfig(),
            loadScaleProvider = { airTouchEngine.runtimeState.analyzerLoadScale },
            onMetrics = { metrics -> handleAnalyzerMetrics(metrics) },
            onLandmarks = { landmarks -> processLandmarks(landmarks) }
        )

        cameraController.bindAnalysis(
            context = this,
            lifecycleOwner = this,
            analyzer = analyzer,
            onBindFailure = { e ->
                val message = "외부 앱 모드 카메라를 시작하지 못했습니다: ${e.message ?: e.javaClass.simpleName}"
                android.util.Log.e("AuraOverlay", message, e)
                android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
                broadcastOverlayStatus(running = false, error = message)
                stopSelf()
            }
        )
    }

    private fun stopCamera() {
        cameraController.unbind(this)
        runCatching { handSource?.close() }
        handSource = null
    }

    private val scrollDispatchAccumulator = PinchScrollDispatchAccumulator()

    private fun processLandmarks(landmarks: HandLandmarks?) {
        if (landmarks == null || !landmarks.isHandDetected) {
            scrollDispatchAccumulator.reset()
            macroGestureHold.reset()
            macroGestureDetector.reset()
            cursorView.updateCursor(
                x = 0.5f,
                y = 0.5f,
                visible = false,
                clickFlash = false,
                pinchActive = false,
                scrollActive = false
            )
            cursorView.updateHandDebug(emptyList())
            return
        }

        val now = System.currentTimeMillis()
        val frame = airTouchEngine.process(landmarks, now)
        val decision = frame.decision
        val calibratedX = frame.calibratedCursorPoint.x
        val calibratedY = frame.calibratedCursorPoint.y

        // 자주 쓰는 앱 화이트리스트 게이팅: 등록되지 않은 앱에서는 제어를 비활성화한다.
        val controlAllowed = isControlAllowed()

        cursorView.updateCursor(
            x = calibratedX,
            y = calibratedY,
            visible = landmarks.isHandDetected && controlAllowed,
            clickFlash = decision.isClickTriggered && controlAllowed,
            pinchActive = decision.isPinchActive,
            scrollActive = decision.isScrollActive,
            clickPinchActive = decision.isFingerCurled
        )
        cursorView.updateHandDebug(if (controlAllowed) toDisplayPoints(landmarks) else emptyList())

        if (!controlAllowed) {
            scrollDispatchAccumulator.reset()
            return
        }

        // 매크로 재생 중에는 일반 입력 주입을 멈춘다(탭 시퀀스 충돌 방지).
        if (macroPlaying) return

        // 매크로 트리거 제스처(V/약속/엄지척) 검사 — 외부 앱에서도 손 모양으로 매크로 실행
        if (detectAndRunMacro(landmarks, now)) return

        // 디버그/안내 토스트: 디버그 표시가 켜졌을 때만(상용 기본 OFF).
        if (currentSettings.showGestureDebug) {
            decision.debugEvent?.let { showDebugToast(it) }
        }

        if (decision.isClickTriggered && !decision.isScrollActive) {
            scrollDispatchAccumulator.reset()
            val r = touchInjector.tapNormalized(calibratedX, calibratedY)
            if (r.accepted) haptics.click()
            else showDebugToast(r.reason ?: "탭을 보내지 못했습니다. 접근성 권한을 확인하세요.")
        }
        scrollDispatchAccumulator.tick(decision, now)?.let { (vx, vy) ->
            val r = touchInjector.scrollNormalized(vx, vy)
            if (!r.accepted) showDebugToast(r.reason ?: "스크롤을 보내지 못했습니다. 접근성 권한을 확인하세요.")
        }
    }

    private var lastDebugToastMs: Long = 0L
    private var lastDebugToast: android.widget.Toast? = null

    /** 디버그 이벤트를 토스트로 띄운다(과도한 스팸 방지 위해 최소 간격 적용). */
    private fun showDebugToast(message: String) {
        val now = System.currentTimeMillis()
        if (now - lastDebugToastMs < DEBUG_TOAST_MIN_INTERVAL_MS) return
        lastDebugToastMs = now
        mainHandler.post {
            lastDebugToast?.cancel()
            lastDebugToast = android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT)
            lastDebugToast?.show()
        }
    }

    /**
     * 매크로 트리거 제스처를 검사하고, 일정 시간 유지되면 매칭 매크로를 실행한다.
     * @return 제스처가 형성/유지 중이어서 일반 입력 주입을 억제해야 하면 true
     */
    private fun detectAndRunMacro(landmarks: HandLandmarks, now: Long): Boolean {
        if (currentMacros.isEmpty()) return false
        val rawGesture = macroGestureDetector.detect(
            landmarks.points, landmarks.logicalWidth, landmarks.logicalHeight
        )
        // 바인딩된 매크로가 없는 손 모양은 유지 타이머에 넣지 않는다(우발적 손모양으로 제어 마비 방지).
        val gesture = if (currentMacros.any { it.triggerGesture == rawGesture }) rawGesture
        else MacroTriggerGesture.NONE

        // 깜빡임 내성 유지 타이머: 순간적 NONE/흔들림에도 끊기지 않고 600ms를 채우면 1회 발동.
        val state = macroGestureHold.update(gesture, now)
        if (state.justFired) {
            currentMacros.firstOrNull { it.triggerGesture == state.activeGesture }?.let { runMacro(it) }
        }
        // 제스처가 유지되는 동안은 일반 입력(커서/탭/스크롤)을 억제한다.
        return state.activeGesture != MacroTriggerGesture.NONE
    }

    private fun runMacro(macro: AuraMacro) {
        haptics.macro()
        showDebugToast("매크로 실행: ${macro.name}")
        if (macro.actionType != MacroActionType.TAP_SEQUENCE) {
            val result = macroActionExecutor.execute(macro)
            showDebugToast(result.message)
            return
        }
        if (macro.taps.isEmpty()) return
        macroPlaying = true
        scrollDispatchAccumulator.reset()
        serviceScope.launch {
            try {
                macro.taps.forEachIndexed { index, tap ->
                    if (index > 0) delay(420L)
                    touchInjector.tapNormalized(tap.x, tap.y)
                    delay(120L)
                }
            } finally {
                macroPlaying = false
            }
        }
    }

    /** 현재 전경 앱에서 외부 제어가 허용되는지 판정한다. */
    private fun isControlAllowed(): Boolean {
        if (!currentSettings.restrictToAllowedApps) return true
        val foreground = com.eunsik.aura.data.touch.AuraAccessibilityService.currentForegroundPackage()
            ?: return false
        if (foreground == packageName) return true
        return foreground in currentSettings.allowedAppPackages
    }

    private fun toDisplayPoints(landmarks: HandLandmarks): List<FingerPoint> {
        if (landmarks.points.size < HandLandmarkTopology.LANDMARK_COUNT) return emptyList()
        return landmarks.points.take(HandLandmarkTopology.LANDMARK_COUNT).map {
            rawPointToDisplayPoint(it, landmarks.sourceRotationDegrees)
        }
    }

    private fun rawPointToDisplayPoint(point: FingerPoint, rotationDegrees: Int): FingerPoint {
        val displayPoint = when ((rotationDegrees % 360 + 360) % 360) {
            90 -> FingerPoint(x = 1f - point.y, y = point.x)
            270 -> FingerPoint(x = point.y, y = 1f - point.x)
            180 -> FingerPoint(x = 1f - point.x, y = 1f - point.y)
            else -> point
        }
        return FingerPoint(
            x = 1f - displayPoint.x,
            y = displayPoint.y
        )
    }


    private fun handleAnalyzerMetrics(metrics: AnalyzerMetrics) {
        mainHandler.post {
            val runtime = airTouchEngine.updatePerformance(
                processEmaMs = metrics.processEmaMs,
                frameCount = metrics.frameCount,
                droppedFrames = metrics.droppedFrames,
                nowMs = System.currentTimeMillis()
            ) ?: airTouchEngine.runtimeState
            handSource?.applyPerformanceTuning(runtime.performanceState)
            broadcastOverlayStatus(running = true, metrics = metrics)
        }
    }

    private fun broadcastOverlayStatus(
        running: Boolean,
        error: String? = null,
        metrics: AnalyzerMetrics? = null
    ) {
        val now = System.currentTimeMillis()
        if (metrics != null && now - lastStatusBroadcastAtMs < STATUS_BROADCAST_INTERVAL_MS) return
        lastStatusBroadcastAtMs = now

        val runtime = airTouchEngine.runtimeState
        val intent = Intent(ACTION_OVERLAY_STATUS)
            .setPackage(packageName)
            .putExtra(EXTRA_RUNNING, running)
            .putExtra(EXTRA_VISION_MODE, runtime.visionInputMode.name)
            .putExtra(EXTRA_PERFORMANCE_STATE, runtime.performanceState.name)
        if (!error.isNullOrBlank()) {
            intent.putExtra(EXTRA_ERROR, error)
        }
        if (metrics != null) {
            intent
                .putExtra(EXTRA_LAST_PROCESS_MS, metrics.lastProcessMs)
                .putExtra(EXTRA_PROCESS_EMA_MS, metrics.processEmaMs)
                .putExtra(EXTRA_EFFECTIVE_INTERVAL_MS, metrics.effectiveIntervalMs)
                .putExtra(EXTRA_DROPPED_FRAMES, metrics.droppedFrames)
                .putExtra(EXTRA_TOTAL_FRAMES, metrics.frameCount)
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        serviceScope.cancel()
        stopCamera()
        runCatching { windowManager.removeView(cursorView) }
        broadcastOverlayStatus(running = false)
        super.onDestroy()
    }
}

private data class AuraSettingsState(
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
    val restrictToAllowedApps: Boolean = false,
    val allowedAppPackages: Set<String> = emptySet(),
    val scrollSensitivity: Float = 0.55f,
    val tapSensitivity: Float = 0.6f,
    val showGestureDebug: Boolean = false
)

private fun AuraSettingsState.toAirTouchProfile(): AirTouchProfile {
    return AirTouchProfile(
        visionInputMode = visionInputMode,
        cursorTuningPreset = cursorTuningPreset,
        cursorSmoothingAlpha = cursorSmoothingAlpha,
        autoPerformanceProtectEnabled = autoPerformanceProtectEnabled,
        calibrationOffsetX = calibrationOffsetX,
        calibrationOffsetY = calibrationOffsetY,
        calibrationScaleX = calibrationScaleX,
        calibrationScaleY = calibrationScaleY,
        invertX = invertX,
        invertY = invertY,
        scrollSensitivity = scrollSensitivity,
        tapSensitivity = tapSensitivity
    )
}
