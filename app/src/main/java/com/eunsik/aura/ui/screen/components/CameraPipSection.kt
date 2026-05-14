package com.eunsik.aura.ui.screen.components

import android.util.Log
import androidx.camera.view.TransformExperimental
import androidx.camera.view.PreviewView
import androidx.camera.view.transform.CoordinateTransform
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.OverlayDetailLevel
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.ui.theme.AuraGlowCyan
import com.eunsik.aura.ui.theme.AuraGlowPink
import com.eunsik.aura.camera.AnalyzerMetrics

/**
 * 상단 PiP: 카메라 미리보기 + MediaPipe 손 관절 스켈레톤 오버레이.
 *
 * 스켈레톤 좌표 변환 전략:
 * MediaPipe가 반환한 표시 기준 정규화 좌표(0~1)를 CameraX CoordinateTransform으로
 * ImageAnalysis 출력 좌표에서 PreviewView 좌표로 변환한다.
 */
@TransformExperimental
@Composable
fun CameraPipSection(
    modifier: Modifier = Modifier,
    visionInputMode: VisionInputMode,
    handLandmarks: HandLandmarks?,
    isPinching: Boolean,
    analysisImageWidth: Int,
    analysisImageHeight: Int,
    analyzerLoadScale: Float,
    overlayDetailLevel: OverlayDetailLevel,
    onLandmarkResult: (HandLandmarks?) -> Unit,
    onMetricsText: (String) -> Unit,
    onMetricsSample: (VisionInputMode, AnalyzerMetrics) -> Unit,
    onAnalysisFrameSize: (Int, Int) -> Unit,
    onMediaPipeModelReady: (Boolean) -> Unit,
    onCameraBindError: (Throwable) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { CameraPreviewController() }
    val currentLoadScale = rememberUpdatedState(analyzerLoadScale)
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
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
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }.also { preview ->
                    previewViewRef = preview
                    controller.bind(
                        context = context,
                        lifecycleOwner = lifecycleOwner,
                        previewView = preview,
                        onBindFailure = onCameraBindError,
                        analyzer = HandLandmarkAnalyzer(
                            handSource = handSource,
                            config = AnalysisConfig(),
                            loadScaleProvider = { currentLoadScale.value },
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
                val imgW = if (lm.logicalWidth > 0) lm.logicalWidth else analysisImageWidth
                val imgH = if (lm.logicalHeight > 0) lm.logicalHeight else analysisImageHeight
                val coordinateTransform = previewViewRef
                    ?.outputTransform
                    ?.let { target ->
                        lm.sourceOutputTransform?.let { source ->
                            runCatching { CoordinateTransform(source, target) }.getOrNull()
                        }
                    }

                // 디버그 로그 (2초 throttle)
                val nowMs = System.currentTimeMillis()
                if (nowMs - _normLogThrottle > 2000L) {
                    _normLogThrottle = nowMs
                    Log.d(
                        "AuraSkeleton",
                        "Canvas | boxW=%.1f boxH=%.1f | imgW=%d imgH=%d | rot=%d | cxf=%s"
                            .format(boxW, boxH, imgW, imgH, lm.sourceRotationDegrees,
                                if (coordinateTransform != null) "OK" else "NULL")
                    )
                }

                val points = lm.points.takeIf { it.size >= HandLandmarkTopology.LANDMARK_COUNT }
                val lineStroke = (if (isPinching) 4.5.dp else 3.dp).toPx()
                val jointRadius = (if (isPinching) 4.8.dp else 3.4.dp).toPx()
                val lineColor = if (isPinching) AuraGlowPink else AuraGlowCyan

                // MediaPipe 표시 기준 정규화 좌표(0~1) → Canvas px 변환.
                fun mapPoint(nx: Float, ny: Float): Offset {
                    if (coordinateTransform != null && imgW > 0 && imgH > 0) {
                        val pts = floatArrayOf(nx * imgW, ny * imgH)
                        coordinateTransform.mapPoints(pts)
                        return Offset(pts[0], pts[1])
                    }
                    return normToPreviewOffset(nx, ny, boxW, boxH, imgW, imgH, lm.sourceRotationDegrees)
                }

                if (points != null) {
                    val offsets = points.map { mapPoint(it.x, it.y) }
                    HandLandmarkTopology.connections.forEach { (from, to) ->
                        drawLine(
                            color = lineColor.copy(alpha = 0.86f),
                            start = offsets[from],
                            end = offsets[to],
                            strokeWidth = lineStroke,
                            cap = StrokeCap.Round
                        )
                    }
                    offsets.forEachIndexed { index, offset ->
                        val color = when (index) {
                            4 -> AuraGlowCyan
                            8 -> AuraGlowPink
                            else -> Color.White.copy(alpha = 0.78f)
                        }
                        val radius = if (index == 4 || index == 8) jointRadius * 1.35f else jointRadius
                        drawCircle(color = color, radius = radius, center = offset)
                    }
                } else {
                    val thumb = mapPoint(lm.thumbTip.x, lm.thumbTip.y)
                    val index = mapPoint(lm.indexFingerTip.x, lm.indexFingerTip.y)
                    drawLine(
                        color = lineColor.copy(alpha = 0.9f),
                        start = thumb,
                        end = index,
                        strokeWidth = (if (isPinching) 8.dp else 6.dp).toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = AuraGlowCyan, radius = jointRadius * 1.6f, center = thumb)
                    drawCircle(color = AuraGlowPink, radius = jointRadius * 1.6f, center = index)
                }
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

private var _normLogThrottle = 0L

/**
 * Fallback: MediaPipe 정규화 좌표(0~1) → PiP Canvas px 변환.
 * PreviewView.outputTransform 이 null 인 과도기에만 사용된다.
 * imageW/imageH 는 logicalWidth/Height (MediaPipe 좌표 기준 논리 해상도) 여야 한다.
 */
private fun normToPreviewOffset(
    nx: Float,
    ny: Float,
    boxW: Float,
    boxH: Float,
    imageW: Int,
    imageH: Int,
    rotationDegrees: Int
): Offset {
    if (imageW <= 0 || imageH <= 0 || boxW <= 0f || boxH <= 0f) {
        return Offset(nx * boxW, ny * boxH)
    }
    val rotated = rotationDegrees == 90 || rotationDegrees == 270
    val displayImageW = if (rotated) imageH else imageW
    val displayImageH = if (rotated) imageW else imageH
    val imageAspect = displayImageW.toFloat() / displayImageH.toFloat()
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
