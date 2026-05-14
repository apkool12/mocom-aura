package com.eunsik.aura.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import androidx.camera.core.ImageAnalysis
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.eunsik.aura.camera.CameraPreviewController
import com.eunsik.aura.camera.HandLandmarkAnalyzer
import com.eunsik.aura.data.hand.MediaPipeHandLandmarkSource
import com.eunsik.aura.data.settings.DataStoreSettingsRepository
import com.eunsik.aura.data.touch.AccessibilityTouchInjector
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.domain.config.GestureConfig
import com.eunsik.aura.domain.gesture.GestureDetector
import com.eunsik.aura.domain.gesture.GestureStateMachine
import com.eunsik.aura.domain.gesture.IndexTapGestureDetector
import com.eunsik.aura.domain.gesture.ScrollGestureDetector
import com.eunsik.aura.domain.gesture.ScrollGestureDetector.ScrollDirection
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCase
import com.eunsik.aura.domain.filter.LowPassFilter2D
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import android.util.Size

class AuraOverlayService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle = lifecycleRegistry
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        const val ACTION_STOP = "com.eunsik.aura.ACTION_STOP"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var cursorView: AuraCursorOverlayView
    private lateinit var settingsRepository: DataStoreSettingsRepository
    private lateinit var touchInjector: AccessibilityTouchInjector

    private var cameraController = CameraPreviewController()
    private var handSource: MediaPipeHandLandmarkSource? = null
    private var processUseCase: ProcessHandLandmarksUseCase? = null

    private var currentSettings = AuraSettingsState()

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d("AuraOverlay", "Service onCreate")
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        NotificationHelper.createChannel(this)
        startForeground(NotificationHelper.NOTIFICATION_ID, NotificationHelper.buildForegroundNotification(this))

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        cursorView = AuraCursorOverlayView(this)
        settingsRepository = DataStoreSettingsRepository(applicationContext)
        touchInjector = AccessibilityTouchInjector(applicationContext)

        val params = cursorView.createLayoutParams()
        windowManager.addView(cursorView, params)

        observeSettings()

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
        return START_STICKY
    }

    private fun observeSettings() {
        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                val oldPreset = currentSettings.cursorTuningPreset
                val oldSmoothing = currentSettings.cursorSmoothingAlpha
                val oldClickHold = currentSettings.clickHoldMs
                val oldVisionMode = currentSettings.visionInputMode

                currentSettings = AuraSettingsState(
                    visionInputMode = settings.visionInputMode,
                    cursorTuningPreset = settings.cursorTuningPreset,
                    cursorSmoothingAlpha = settings.cursorSmoothingAlpha,
                    clickHoldMs = settings.clickHoldMs,
                    calibrationOffsetX = settings.calibrationOffsetX,
                    calibrationOffsetY = settings.calibrationOffsetY,
                    calibrationScaleX = settings.calibrationScaleX,
                    calibrationScaleY = settings.calibrationScaleY,
                    invertX = settings.invertX,
                    invertY = settings.invertY
                )

                if (processUseCase == null ||
                    oldPreset != currentSettings.cursorTuningPreset ||
                    oldSmoothing != currentSettings.cursorSmoothingAlpha ||
                    oldClickHold != currentSettings.clickHoldMs) {

                    processUseCase = createUseCase(
                        currentSettings.clickHoldMs,
                        currentSettings.cursorSmoothingAlpha,
                        currentSettings.cursorTuningPreset
                    )
                }

                if (handSource == null || oldVisionMode != currentSettings.visionInputMode) {
                    restartCamera()
                }
            }
        }
    }

    private fun restartCamera() {
        cameraController.unbind(this)

        val visionMode = currentSettings.visionInputMode
        handSource = MediaPipeHandLandmarkSource(
            context = applicationContext,
            visionInputModeProvider = { visionMode }
        )

        val analyzer = HandLandmarkAnalyzer(
            handSource = handSource!!,
            config = AnalysisConfig(),
            loadScaleProvider = { 1f }, // 외부 앱 모드에서는 기본적으로 최대 성능
            onMetrics = { /* 텔레메트리 필요 시 추가 */ },
            onAnalysisFrameSize = { w, h ->
                currentSettings = currentSettings.copy(analysisImageWidth = w, analysisImageHeight = h)
            },
            onLandmarks = { landmarks ->
                landmarks?.let { processLandmarks(it) }
            }
        )

        // 외부 앱 모드에서는 미리보기가 필요 없으므로 PreviewView 없이 bind하는 로직 필요
        // CameraPreviewController.bind를 확장하거나 직접 바인딩
        bindCamera(analyzer)
    }

    private fun bindCamera(analyzer: ImageAnalysis.Analyzer) {
        val providerFuture = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()

            val analysisResolution = androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                .setResolutionStrategy(
                    androidx.camera.core.resolutionselector.ResolutionStrategy(
                        Size(640, 480),
                        androidx.camera.core.resolutionselector.ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                    )
                )
                .build()

            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(analysisResolution)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setImageQueueDepth(1)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            val executor = Executors.newSingleThreadExecutor()
            analysis.setAnalyzer(executor, analyzer)

            provider.unbindAll()
            val selector = androidx.camera.core.CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                provider.bindToLifecycle(this, selector, analysis)
            } catch (e: Exception) {
                // 에러 처리
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    private fun processLandmarks(landmarks: HandLandmarks) {
        val now = System.currentTimeMillis()
        val decision = processUseCase?.execute(landmarks, now) ?: return

        val arCorrected = applyAspectRatioCorrection(
            decision.cursorX, decision.cursorY, landmarks.sourceRotationDegrees
        )

        val scaledX = 0.5f + (arCorrected.x - 0.5f) * currentSettings.calibrationScaleX
        val scaledY = 0.5f + (arCorrected.y - 0.5f) * currentSettings.calibrationScaleY
        val calibratedX = (scaledX + currentSettings.calibrationOffsetX).coerceIn(0f, 1f)
        val calibratedY = (scaledY + currentSettings.calibrationOffsetY).coerceIn(0f, 1f)

        // 모든 랜드마크 포인트에 대해 화면 비율 및 반전 보정 적용
        val correctedPoints = landmarks.points.map { p ->
            applyAspectRatioCorrection(p.x, p.y, landmarks.sourceRotationDegrees)
        }
        val correctedLandmarks = landmarks.copy(points = correctedPoints)

        // 커서 뷰 업데이트 (보정된 랜드마크 전달)
        cursorView.updateCursor(
            x = calibratedX,
            y = calibratedY,
            visible = landmarks.isHandDetected,
            clickFlash = decision.isClickTriggered,
            landmarks = correctedLandmarks
        )

        if (decision.isClickTriggered) {
            touchInjector.tapNormalized(calibratedX, calibratedY)
        }

        if (decision.scrollDirection != ScrollDirection.NONE) {
            val swipeLength = (decision.scrollDistance * 3.0f).coerceIn(0.05f, 0.4f)
            val endY = when (decision.scrollDirection) {
                ScrollDirection.UP -> (calibratedY - swipeLength).coerceAtLeast(0f)
                ScrollDirection.DOWN -> (calibratedY + swipeLength).coerceAtMost(1f)
                else -> calibratedY
            }
            touchInjector.swipeNormalized(calibratedX, calibratedY, calibratedX, endY)
        }
    }

    private fun applyAspectRatioCorrection(nx: Float, ny: Float, rotationDegrees: Int): FingerPoint {
        val sourceX = if (currentSettings.invertX) 1f - nx else nx
        val sourceY = if (currentSettings.invertY) 1f - ny else ny
        return applyAspectRatioCorrectionOnly(sourceX, sourceY, rotationDegrees)
    }

    private fun applyAspectRatioCorrectionOnly(nx: Float, ny: Float, rotationDegrees: Int): FingerPoint {
        val imgW = currentSettings.analysisImageWidth
        val imgH = currentSettings.analysisImageHeight
        if (imgW <= 0 || imgH <= 0) return FingerPoint(nx, ny)

        // MediaPipe 경로에서는 sourceRotationDegrees = 0으로 고정되므로 rotated = false가 된다.
        // 하위 호환성을 위해 90/270도만 명시적으로 처리한다.
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val camW = if (rotated) imgH else imgW
        val camH = if (rotated) imgW else imgH
        val camAspect = camW.toFloat() / camH.toFloat()

        // 시스템 오버레이는 전체 화면 기준 (네비게이션 바 등 포함한 실제 크기)
        val wm = getSystemService(WindowManager::class.java)
        val screenW: Int
        val screenH: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            screenW = bounds.width()
            screenH = bounds.height()
        } else {
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            screenW = metrics.widthPixels
            screenH = metrics.heightPixels
        }
        val screenAspect = screenW.toFloat() / screenH.toFloat()

        val ratioX: Float
        val ratioY: Float
        if (camAspect > screenAspect) {
            // 카메라가 화면보다 가로로 김 -> 가로를 맞추고 세로에 여백(Letterbox)
            ratioX = 1f
            ratioY = screenAspect / camAspect
        } else {
            // 카메라가 화면보다 세로로 김 -> 세로를 맞추고 가로에 여백
            ratioX = camAspect / screenAspect
            ratioY = 1f
        }
        val correctedX = (0.5f + (nx - 0.5f) * ratioX).coerceIn(0f, 1f)
        val correctedY = (0.5f + (ny - 0.5f) * ratioY).coerceIn(0f, 1f)
        return FingerPoint(correctedX, correctedY)
    }

    private fun createUseCase(clickHoldMs: Long, smoothingAlpha: Float, preset: CursorTuningPreset): ProcessHandLandmarksUseCase {
        val detector = GestureDetector(GestureConfig(holdDurationMs = clickHoldMs))
        val filterParam = when (preset) {
            CursorTuningPreset.FAST -> FilterParam(1.8f, 0.55f, 1.2f)
            CursorTuningPreset.BALANCED -> FilterParam(1.2f, 0.35f, 1.0f)
            CursorTuningPreset.STABLE -> FilterParam(0.8f, 0.20f, 0.9f)
        }
        val minCutoff = (filterParam.minCutoff + (0.60f - smoothingAlpha) * 0.9f).coerceIn(0.6f, 2.2f)
        val beta = (filterParam.beta + (smoothingAlpha - 0.42f) * 0.9f).coerceIn(0.10f, 0.75f)
        return ProcessHandLandmarksUseCase(
            detector = detector,
            tapDetector = IndexTapGestureDetector(),
            stateMachine = GestureStateMachine(),
            cursorFilter = LowPassFilter2D(minCutoff = minCutoff, beta = beta, dCutoff = filterParam.dCutoff)
        )
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        serviceScope.cancel()
        windowManager.removeView(cursorView)
        cameraController.unbind(applicationContext)
        super.onDestroy()
    }
}

private data class AuraSettingsState(
    val visionInputMode: VisionInputMode = VisionInputMode.BALANCED,
    val cursorTuningPreset: CursorTuningPreset = CursorTuningPreset.BALANCED,
    val cursorSmoothingAlpha: Float = 0.42f,
    val clickHoldMs: Long = 500L,
    val calibrationOffsetX: Float = 0f,
    val calibrationOffsetY: Float = 0f,
    val calibrationScaleX: Float = 1f,
    val calibrationScaleY: Float = 1f,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val analysisImageWidth: Int = 0,
    val analysisImageHeight: Int = 0
)

private data class FilterParam(val minCutoff: Float, val beta: Float, val dCutoff: Float)
