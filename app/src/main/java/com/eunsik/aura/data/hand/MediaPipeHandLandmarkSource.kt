package com.eunsik.aura.data.hand

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.VisionInputMode
import kotlin.math.abs

/**
 * 실제 MediaPipe Hands 연동 지점.
 *
 * hand_landmarker.task 파일이 assets에 있으면 실제 추론을 수행한다.
 * 모델이 없거나 초기화 실패 시 fallback 신호 로직으로 동작한다.
 *
 * 인식률 우선 정책:
 * - 풀 프레임 + rotationDegrees 만 모델에 전달한다(센서 ROI 크롭 + rotationDegrees 조합은 좌표 매핑이 어긋나 검출률을 떨어뜨림).
 * - 미러링은 디스플레이 매핑 단계에서만 적용한다.
 * - 입력 비트맵은 maxInputDim 이하로 다운스케일하여 모델 입력에 충분한 디테일을 주되, GC/할당 비용은 통제한다.
 */
class MediaPipeHandLandmarkSource(
    context: Context,
    private val visionInputModeProvider: () -> VisionInputMode = { VisionInputMode.BALANCED },
    /** 전면 카메라 미리보기와 동일한 좌우 반전 UX */
    private val mirrorHorizontal: Boolean = true,
    /** QUALITY 모드 기준 모델 입력 최대 변 길이(px). 모드별로 더 낮춰 지연을 줄인다. */
    private val maxInputDim: Int = 512
) : HandLandmarkSource, AutoCloseable {

    val isModelLoaded: Boolean
        get() = handLandmarker != null

    private var phase = 0f
    private var lastVideoTimestampMs = 0L
    private var scaledScratch: Bitmap? = null

    private val handLandmarker: HandLandmarker? = createHandLandmarker(context.applicationContext)

    private fun createHandLandmarker(appContext: Context): HandLandmarker? {
        for (delegate in listOf(Delegate.GPU, Delegate.CPU)) {
            val created = runCatching {
                HandLandmarker.createFromOptions(appContext, buildHandLandmarkerOptions(delegate))
            }
            if (created.isSuccess) return created.getOrNull()
        }
        return null
    }

    private fun buildHandLandmarkerOptions(delegate: Delegate): HandLandmarker.HandLandmarkerOptions =
        HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath("hand_landmarker.task")
                    .setDelegate(delegate)
                    .build()
            )
            .setRunningMode(RunningMode.VIDEO)
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.20f)
            .setMinHandPresenceConfidence(0.20f)
            .setMinTrackingConfidence(0.20f)
            .build()

    private fun nextVideoTimestampMs(image: ImageProxy): Long {
        val fromCameraMs = image.imageInfo.timestamp / 1_000_000L
        val candidate = if (fromCameraMs > 0L) fromCameraMs else lastVideoTimestampMs + 16L
        val t = maxOf(lastVideoTimestampMs + 1L, candidate)
        lastVideoTimestampMs = t
        return t
    }

    override fun detect(image: ImageProxy, roi: AnalysisRoi): HandLandmarks? {
        return if (handLandmarker != null) {
            detectWithMediaPipe(image)
        } else {
            detectWithFallback(image, roi)
        }
    }

    private fun detectWithMediaPipe(image: ImageProxy): HandLandmarks? {
        val landmarker = handLandmarker ?: return null
        val full: Bitmap = try {
            image.toBitmap()
        } catch (t: Throwable) {
            return null
        }
        val input = downscaleIfNeeded(full, effectiveMaxInputDim())
        if (input !== full) {
            full.recycle()
        }
        val rotationDegrees = image.imageInfo.rotationDegrees
        val result: HandLandmarkerResult = try {
            val mpImage = BitmapImageBuilder(input).build()
            val options = ImageProcessingOptions.builder()
                .setRotationDegrees(rotationDegrees)
                .build()
            landmarker.detectForVideo(mpImage, options, nextVideoTimestampMs(image))
        } catch (t: Throwable) {
            return null
        }
        val firstHand = result.landmarks().firstOrNull()
        if (firstHand == null || firstHand.size < HandLandmarkTopology.LANDMARK_COUNT) return null

        val points = firstHand
            .take(HandLandmarkTopology.LANDMARK_COUNT)
            .map { point ->
                val x = if (mirrorHorizontal) 1f - point.x() else point.x()
                FingerPoint(x.coerceIn(0f, 1f), point.y().coerceIn(0f, 1f))
            }
        return HandLandmarks(
            indexFingerTip = points[8],
            thumbTip = points[4],
            points = points,
            sourceRotationDegrees = rotationDegrees,
            isHandDetected = true
        )
    }

    private fun effectiveMaxInputDim(): Int =
        when (visionInputModeProvider()) {
            VisionInputMode.FAST -> 320
            VisionInputMode.BALANCED -> 384
            VisionInputMode.QUALITY -> maxInputDim
        }

    private fun downscaleIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        val largest = maxOf(w, h)
        if (largest <= maxDim) return src
        val scale = maxDim.toFloat() / largest.toFloat()
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        val cached = scaledScratch
        val out = if (cached != null && cached.width == targetW && cached.height == targetH && !cached.isRecycled) {
            cached
        } else {
            cached?.recycle()
            Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { scaledScratch = it }
        }
        Canvas(out).drawBitmap(src, Rect(0, 0, w, h), Rect(0, 0, targetW, targetH), null)
        return out
    }

    private fun detectWithFallback(image: ImageProxy, roi: AnalysisRoi): HandLandmarks? {
        val yPlane = image.planes.firstOrNull() ?: return null
        val buffer = yPlane.buffer
        if (!buffer.hasRemaining()) return null

        var sum = 0L
        val sampleStep = 20
        val limit = buffer.limit()
        var i = 0
        while (i < limit) {
            sum += buffer.get(i).toInt() and 0xFF
            i += sampleStep
        }
        val sampleCount = (limit / sampleStep).coerceAtLeast(1)
        val avg = (sum / sampleCount).toFloat()
        if (avg < 10f) return null

        phase += 0.03f
        val roiCenterX = (roi.left + roi.right) * 0.5f
        val roiCenterY = (roi.top + roi.bottom) * 0.5f
        val radiusX = ((roi.right - roi.left) * 0.33f).coerceAtLeast(0.1f)
        val radiusY = ((roi.bottom - roi.top) * 0.28f).coerceAtLeast(0.1f)

        val indexX = (roiCenterX + kotlin.math.cos(phase) * radiusX).coerceIn(0f, 1f)
        val indexY = (roiCenterY + kotlin.math.sin(phase * 1.2f) * radiusY).coerceIn(0f, 1f)

        val pinchScale = if (abs(kotlin.math.sin(phase * 2.2f)) > 0.88f) 0.018f else 0.07f
        val thumbX = (indexX + pinchScale).coerceIn(0f, 1f)
        val thumbY = (indexY + pinchScale * 0.45f).coerceIn(0f, 1f)

        @Suppress("UNUSED_VARIABLE")
        val unusedVisionMode = visionInputModeProvider()

        val indexTip = FingerPoint(indexX, indexY)
        val thumbTip = FingerPoint(thumbX, thumbY)

        return HandLandmarks(
            indexFingerTip = indexTip,
            thumbTip = thumbTip,
            points = syntheticHandPoints(indexTip, thumbTip),
            sourceRotationDegrees = image.imageInfo.rotationDegrees,
            isHandDetected = true
        )
    }

    private fun syntheticHandPoints(indexTip: FingerPoint, thumbTip: FingerPoint): List<FingerPoint> {
        val wrist = FingerPoint(
            (indexTip.x - 0.08f).coerceIn(0f, 1f),
            (indexTip.y + 0.18f).coerceIn(0f, 1f)
        )
        val points = MutableList(HandLandmarkTopology.LANDMARK_COUNT) { wrist }

        fun lerp(a: FingerPoint, b: FingerPoint, t: Float): FingerPoint =
            FingerPoint(
                (a.x + (b.x - a.x) * t).coerceIn(0f, 1f),
                (a.y + (b.y - a.y) * t).coerceIn(0f, 1f)
            )

        points[0] = wrist
        points[1] = lerp(wrist, thumbTip, 0.35f)
        points[2] = lerp(wrist, thumbTip, 0.55f)
        points[3] = lerp(wrist, thumbTip, 0.75f)
        points[4] = thumbTip
        points[5] = lerp(wrist, indexTip, 0.34f)
        points[6] = lerp(wrist, indexTip, 0.58f)
        points[7] = lerp(wrist, indexTip, 0.80f)
        points[8] = indexTip
        listOf(9, 13, 17).forEachIndexed { finger, base ->
            val tip = FingerPoint(
                (indexTip.x + 0.045f * (finger + 1)).coerceIn(0f, 1f),
                (indexTip.y + 0.04f + 0.018f * (finger + 1)).coerceIn(0f, 1f)
            )
            points[base] = lerp(wrist, tip, 0.34f)
            points[base + 1] = lerp(wrist, tip, 0.58f)
            points[base + 2] = lerp(wrist, tip, 0.80f)
            points[base + 3] = tip
        }
        return points
    }

    override fun close() {
        runCatching { handLandmarker?.close() }
        scaledScratch?.recycle()
        scaledScratch = null
        lastVideoTimestampMs = 0L
    }
}
