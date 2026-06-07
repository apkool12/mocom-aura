package com.eunsik.aura.ui.screen.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.LifecycleOwner
import com.eunsik.aura.camera.CameraPreviewController
import com.eunsik.aura.camera.HandLandmarkAnalyzer
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.data.hand.MediaPipeHandLandmarkSource
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.PerformanceState
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.camera.AnalyzerMetrics

/**
 * 미리보기 없이 카메라 분석만 실행한다.
 */
@Composable
fun CameraPipSection(
    visionInputMode: VisionInputMode,
    analyzerLoadScale: Float,
    performanceState: PerformanceState,
    onLandmarkResult: (HandLandmarks?) -> Unit,
    onMetricsSample: (VisionInputMode, AnalyzerMetrics) -> Unit,
    onMediaPipeModelReady: (Boolean) -> Unit,
    onCameraBindError: (Throwable) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { CameraPreviewController() }
    val currentLoadScale = rememberUpdatedState(analyzerLoadScale)
    val currentPerformanceState = rememberUpdatedState(performanceState)
    val currentVisionInputMode = rememberUpdatedState(visionInputMode)
    val handSource = remember(context) {
        MediaPipeHandLandmarkSource(
            context = context.applicationContext,
            visionInputModeProvider = { currentVisionInputMode.value },
            performanceStateProvider = { currentPerformanceState.value }
        )
    }

    LaunchedEffect(handSource) {
        onMediaPipeModelReady(handSource.isModelLoaded)
    }

    LaunchedEffect(performanceState) {
        handSource.applyPerformanceTuning(performanceState)
    }

    DisposableEffect(context, lifecycleOwner, handSource) {
        val analyzer = HandLandmarkAnalyzer(
            handSource = handSource,
            config = AnalysisConfig(),
            loadScaleProvider = { currentLoadScale.value },
            onMetrics = { m ->
                onMetricsSample(currentVisionInputMode.value, m)
            },
            onLandmarks = onLandmarkResult
        )
        controller.bindAnalysis(
            context = context,
            lifecycleOwner = lifecycleOwner,
            analyzer = analyzer,
            onBindFailure = onCameraBindError
        )
        onDispose {
            controller.unbind(context)
            runCatching { handSource.close() }
        }
    }
}
