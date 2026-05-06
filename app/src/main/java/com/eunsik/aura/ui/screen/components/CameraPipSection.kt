package com.eunsik.aura.ui.screen.components

import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import com.eunsik.aura.camera.CameraPreviewController
import com.eunsik.aura.camera.HandLandmarkAnalyzer
import com.eunsik.aura.domain.config.AnalysisConfig
import com.eunsik.aura.data.hand.MediaPipeHandLandmarkSource
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.ui.theme.AuraGlowCyan
import com.eunsik.aura.ui.theme.AuraGlowPink

/**
 * 상단 PiP: 카메라 미리보기 + 엄지–검지 파이프(스트로크)만 오버레이.
 * 좌표는 분석 프레임 비율에 맞춰 FIT_CENTER에 근사 매핑한다.
 */
@Composable
fun CameraPipSection(
    modifier: Modifier = Modifier,
    visionInputMode: VisionInputMode,
    handLandmarks: HandLandmarks?,
    isPinching: Boolean,
    analysisImageWidth: Int,
    analysisImageHeight: Int,
    onLandmarkResult: (HandLandmarks?) -> Unit,
    onMetricsText: (String) -> Unit,
    onMetricsSample: (VisionInputMode, com.eunsik.aura.camera.AnalyzerMetrics) -> Unit,
    onAnalysisFrameSize: (Int, Int) -> Unit,
    onMediaPipeModelReady: (Boolean) -> Unit,
    onCameraBindError: (Throwable) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { CameraPreviewController() }
    val handSource = remember(context, visionInputMode) {
        MediaPipeHandLandmarkSource(
            context = context.applicationContext,
            visionInputModeProvider = { visionInputMode }
        )
    }

    LaunchedEffect(handSource) {
        onMediaPipeModelReady(handSource.isModelLoaded)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.45f))
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FIT_CENTER
                    // GPU 텍스처 경로: 미리보기 지연·끊김이 COMPATIBLE보다 덜한 편(기기별 폴백 가능).
                    implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                }.also { preview ->
                    controller.bind(
                        context = context,
                        lifecycleOwner = lifecycleOwner,
                        previewView = preview,
                        onBindFailure = onCameraBindError,
                        analyzer = HandLandmarkAnalyzer(
                            handSource = handSource,
                            config = AnalysisConfig(),
                            onMetrics = { m ->
                                onMetricsText(
                                    "frame=${m.frameCount} drop=${m.droppedFrames} " +
                                        "ms=${m.lastProcessMs} cad=${m.effectiveIntervalMs} " +
                                        "ema=${"%.1f".format(m.processEmaMs)} " +
                                        "roi=${"%.2f".format(m.roi.left)}-" +
                                        "${"%.2f".format(m.roi.right)}"
                                )
                                onMetricsSample(visionInputMode, m)
                            },
                            onAnalysisFrameSize = onAnalysisFrameSize,
                            onLandmarks = onLandmarkResult
                        )
                    )
                }
            },
            update = {}
        )

        val lm = handLandmarks
        if (lm != null && lm.isHandDetected) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val boxW = size.width
                val boxH = size.height
                val thumb = normToPreviewOffset(
                    lm.thumbTip.x, lm.thumbTip.y,
                    boxW, boxH, analysisImageWidth, analysisImageHeight
                )
                val index = normToPreviewOffset(
                    lm.indexFingerTip.x, lm.indexFingerTip.y,
                    boxW, boxH, analysisImageWidth, analysisImageHeight
                )
                val stroke = (if (isPinching) 16.dp else 11.dp).toPx()
                val joint = stroke * 0.55f
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(AuraGlowCyan, AuraGlowPink),
                        start = thumb,
                        end = index
                    ),
                    start = thumb,
                    end = index,
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawCircle(color = AuraGlowCyan, radius = joint, center = thumb)
                drawCircle(color = AuraGlowPink, radius = joint, center = index)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.unbind(context)
            runCatching { handSource.close() }
        }
    }
}

private fun normToPreviewOffset(
    nx: Float,
    ny: Float,
    boxW: Float,
    boxH: Float,
    imageW: Int,
    imageH: Int
): Offset {
    if (imageW <= 0 || imageH <= 0 || boxW <= 0f || boxH <= 0f) {
        return Offset(nx * boxW, ny * boxH)
    }
    val imageAspect = imageW.toFloat() / imageH.toFloat()
    val boxAspect = boxW / boxH
    val dispW: Float
    val dispH: Float
    val offX: Float
    val offY: Float
    if (imageAspect > boxAspect) {
        dispW = boxW
        dispH = boxW / imageAspect
        offX = 0f
        offY = (boxH - dispH) * 0.5f
    } else {
        dispH = boxH
        dispW = boxH * imageAspect
        offX = (boxW - dispW) * 0.5f
        offY = 0f
    }
    return Offset(offX + nx * dispW, offY + ny * dispH)
}
