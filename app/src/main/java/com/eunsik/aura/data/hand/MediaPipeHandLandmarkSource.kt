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
import com.eunsik.aura.domain.model.Landmark3
import com.eunsik.aura.domain.model.PerformanceState
import com.eunsik.aura.domain.model.VisionInputMode
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.cos
import kotlin.math.sin

/**
 * 실제 MediaPipe Hands 연동 지점 (LIVE_STREAM 모드).
 *
 * 인식률 우선 정책:
 * - 풀 프레임 + rotationDegrees만 모델에 전달한다.
 * - 미러링은 디스플레이 매핑 단계에서만 적용한다.
 * - 입력 비트맵은 maxInputDim 이하로 다운스케일하여 GC/할당 비용을 통제한다.
 * - rowStride 패딩이 있는 프레임도 스크래치 배열로 zero-alloc 처리한다.
 *
 * 모델 파일(hand_landmarker.task)이 없으면 fallback 신호로 동작한다.
 */
class MediaPipeHandLandmarkSource(
    context: Context,
    private val visionInputModeProvider: () -> VisionInputMode = { VisionInputMode.BALANCED },
    private val performanceStateProvider: () -> PerformanceState = { PerformanceState.NORMAL },
    /** 전면 카메라 미러링은 디스플레이 매핑 단계에서 처리하므로 원본 좌표를 유지한다. */
    private val mirrorHorizontal: Boolean = false,
    /** QUALITY 모드 기준 모델 입력 최대 변 길이(px). */
    private val maxInputDim: Int = 512
) : HandLandmarkSource, AutoCloseable {

    val isModelLoaded: Boolean get() = handLandmarker != null

    // ── 비트맵 재사용 스크래치 ────────────────────────────────────────────
    private var rawScratch: Bitmap? = null
    private var scaledScratch: Bitmap? = null
    private var rowStripeScratch: ByteArray? = null   // rowStride 패딩 제거용
    private var rowStripeBuffer: ByteBuffer? = null
    private val drawSrcRect = Rect()
    private val drawDstRect = Rect()
    private var frameBrightnessEma: Float = 128f

    // ── ImageProcessingOptions 캐시 ───────────────────────────────────────
    private var cachedRotationDegrees: Int? = null
    private var cachedImageOptions: ImageProcessingOptions? = null

    // ── LIVE_STREAM 인플라이트 상태 ───────────────────────────────────────
    private val liveStreamInFlight = AtomicBoolean(false)
    @Volatile private var pendingStartedAtMs: Long = 0L
    @Volatile private var pendingRotationDegrees: Int = 0
    @Volatile private var pendingLogicalWidth: Int = 0
    @Volatile private var pendingLogicalHeight: Int = 0
    @Volatile private var pendingResult: ((HandLandmarks?, Long) -> Unit)? = null
    @Volatile private var pendingAsyncBitmap: Bitmap? = null
    // MediaPipe VIDEO/LIVE_STREAM은 "객체 수명 전체에 걸쳐 단조 증가"하는 타임스탬프를 요구한다.
    // analyzer 스레드와 MediaPipe 콜백/close()가 교차할 수 있어 @Volatile + 동기화 증가로 보호하고,
    // close()에서 0으로 리셋하지 않는다(리셋하면 이후 제출이 비단조가 되어 그래프가 멈춤).
    @Volatile
    private var lastVideoTimestampMs = 0L

    // ── fallback 전용 상태 ────────────────────────────────────────────────
    private var fallbackPhase = 0f

    private val appContext = context.applicationContext
    private var handLandmarker: HandLandmarker? = createHandLandmarker(
        appContext,
        trackingConfidenceFor(performanceStateProvider())
    )
    // ── 초기화 ────────────────────────────────────────────────────────────

    /**
     * WARM+ 에서 tracking confidence 상향 → 재검출·풀프레임 palm pass 빈도 감소(발열↓).
     * 옵션은 Landmarker 생성 시 고정이므로 tier 변경 시에만 재생성한다.
     */
    fun applyPerformanceTuning(@Suppress("UNUSED_PARAMETER") state: PerformanceState) {
        // NO-OP: 런타임 도중 무거운 MediaPipe HandLandmarker 인스턴스를 close/재생성하는 것은
        // 순간적인 프레임 드랍(렉) 및 GPU→CPU 델리게이트 폴백으로 인한 성능 영구 저하를 유발하므로 수행하지 않음.
        // trackingConfidence는 최초 초기화 시 0.50f 고정값을 사용함.
    }

    private fun createHandLandmarker(
        appContext: Context,
        minTrackingConfidence: Float
    ): HandLandmarker? {
        for (delegate in listOf(Delegate.GPU, Delegate.CPU)) {
            val result = runCatching {
                HandLandmarker.createFromOptions(appContext, buildOptions(delegate, minTrackingConfidence))
            }
            if (result.isSuccess) return result.getOrNull()
        }
        return null
    }

    private fun buildOptions(
        delegate: Delegate,
        minTrackingConfidence: Float
    ): HandLandmarker.HandLandmarkerOptions =
        HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath("hand_landmarker.task")
                    .setDelegate(delegate)
                    .build()
            )
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.32f)
            .setMinHandPresenceConfidence(0.32f)
            .setMinTrackingConfidence(minTrackingConfidence)
            .setResultListener { result, _ -> handleLiveStreamResult(result) }
            .setErrorListener { handleLiveStreamError() }
            .build()

    private companion object {
        const val LOW_LIGHT_BRIGHTNESS = 72f
        const val BRIGHTNESS_SAMPLE_STEP_PX = 32

        /**
         * minTrackingConfidence tradeoff (Hands Tasks API):
         * - 상향(WARM+): 재검출·palm pass↓ → MACs·발열↓, 손 가림/빠른 이동 시 추적 끊김 위험↑
         * - 하향: 추적 유지↑, 재검출 빈번 → processEmaMs·발열↑
         * WARM 0.53: 사이클 8 A/B — 0.55 대비 추적 유지↑(정확도), 0.50 대비 재검출↓(발열).
         *   HOT+ ROI는 유지(0.33×0.30); 실기기 Go/No-Go: drop ≤12%, p95 ≤45ms, 탭 ±1회.
         * Go/No-Go: WARM+ 2분 사용 시 drop/frame ≤12%, processEmaMs p95 ≤45ms 유지.
         */
        fun trackingConfidenceFor(@Suppress("UNUSED_PARAMETER") state: PerformanceState): Float = 0.50f
    }

    // ── HandLandmarkSource ────────────────────────────────────────────────

    override fun submit(
        image: ImageProxy,
        @Suppress("UNUSED_PARAMETER") roi: AnalysisRoi,
        onResult: (landmarks: HandLandmarks?, processMs: Long) -> Unit
    ): Boolean {
        val landmarker = handLandmarker
        return if (landmarker != null) {
            submitLiveStream(landmarker, image, roi, onResult)
        } else {
            val t0 = System.currentTimeMillis()
            onResult(detectWithFallback(image, roi), System.currentTimeMillis() - t0)
            true
        }
    }

    // ── LIVE_STREAM 경로 ──────────────────────────────────────────────────

    private fun submitLiveStream(
        landmarker: HandLandmarker,
        image: ImageProxy,
        @Suppress("UNUSED_PARAMETER") roi: AnalysisRoi,
        onResult: (landmarks: HandLandmarks?, processMs: Long) -> Unit
    ): Boolean {
        if (!liveStreamInFlight.compareAndSet(false, true)) return false
        val startedAt = System.currentTimeMillis()
        val rotationDegrees = image.imageInfo.rotationDegrees
        val raw: Bitmap = try {
            image.toReusableBitmap()
        } catch (t: Throwable) {
            liveStreamInFlight.set(false)
            return false
        }
        val input = downscaleIfNeeded(raw, effectiveMaxInputDim())
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        return try {
            val mpImage = BitmapImageBuilder(input).build()
            pendingStartedAtMs = startedAt
            pendingRotationDegrees = rotationDegrees
            pendingLogicalWidth = if (rotated) raw.height else raw.width
            pendingLogicalHeight = if (rotated) raw.width else raw.height
            pendingResult = onResult
            pendingAsyncBitmap = input.takeIf {
                it !== rawScratch && it !== scaledScratch
            }
            landmarker.detectAsync(mpImage, imageOptions(rotationDegrees), nextVideoTimestampMs(image))
            true
        } catch (t: Throwable) {
            pendingResult = null
            recycleTempBitmap(input)
            liveStreamInFlight.set(false)
            false
        }
    }

    private fun handleLiveStreamResult(result: HandLandmarkerResult) {
        val callback = pendingResult
        val elapsed = System.currentTimeMillis() - pendingStartedAtMs
        val rotation = pendingRotationDegrees
        recyclePendingAsyncBitmap()
        pendingResult = null
        liveStreamInFlight.set(false)
        callback?.invoke(parseResult(result, rotation), elapsed)
    }

    private fun handleLiveStreamError() {
        val callback = pendingResult
        val elapsed = System.currentTimeMillis() - pendingStartedAtMs
        recyclePendingAsyncBitmap()
        pendingResult = null
        liveStreamInFlight.set(false)
        callback?.invoke(null, elapsed)
    }

    private fun parseResult(result: HandLandmarkerResult, rotationDegrees: Int): HandLandmarks? {
        val firstHand = result.landmarks().firstOrNull() ?: return null
        if (firstHand.size < HandLandmarkTopology.LANDMARK_COUNT) return null
        val points = ArrayList<FingerPoint>(HandLandmarkTopology.LANDMARK_COUNT)
        for (i in 0 until HandLandmarkTopology.LANDMARK_COUNT) {
            val p = firstHand[i]
            val x = if (mirrorHorizontal) 1f - p.x() else p.x()
            points.add(FingerPoint(x.coerceIn(0f, 1f), p.y().coerceIn(0f, 1f)))
        }
        // world landmarks(미터, hand-center 원점)는 자세 불변 기하용. 미러/회전 보정 불필요(거리는 미러 불변).
        val world = result.worldLandmarks().firstOrNull()
        val worldPoints = if (world != null && world.size >= HandLandmarkTopology.LANDMARK_COUNT) {
            ArrayList<Landmark3>(HandLandmarkTopology.LANDMARK_COUNT).apply {
                for (i in 0 until HandLandmarkTopology.LANDMARK_COUNT) {
                    val p = world[i]
                    add(Landmark3(p.x(), p.y(), p.z()))
                }
            }
        } else {
            emptyList()
        }
        return HandLandmarks(
            indexFingerTip = points[8],
            points = points,
            worldPoints = worldPoints,
            sourceRotationDegrees = rotationDegrees,
            isHandDetected = true,
            logicalWidth = pendingLogicalWidth,
            logicalHeight = pendingLogicalHeight
        )
    }

    // ── 타임스탬프 ────────────────────────────────────────────────────────

    @Synchronized
    private fun nextVideoTimestampMs(image: ImageProxy): Long {
        val fromCamera = image.imageInfo.timestamp / 1_000_000L
        val candidate = if (fromCamera > 0L) fromCamera else lastVideoTimestampMs + 16L
        val t = maxOf(lastVideoTimestampMs + 1L, candidate)
        lastVideoTimestampMs = t
        return t
    }

    // ── 비트맵 유틸 ──────────────────────────────────────────────────────

    /**
     * RGBA_8888 ImageProxy를 스크래치 비트맵으로 zero-copy 변환한다.
     *
     * - rowStride == width * 4 (패딩 없음): ByteBuffer를 전체 bulk copy.
     * - rowStride > width * 4 (패딩 있음): 행마다 패딩을 제거하며 scratch 배열로 strip.
     *   두 경우 모두 할당을 최소화하기 위해 rawScratch 와 rowStripeScratch를 재사용한다.
     */
    private fun ImageProxy.toReusableBitmap(): Bitmap {
        val plane = planes.firstOrNull() ?: return toBitmap()
        if (plane.pixelStride != 4) return toBitmap()

        val rowStride = plane.rowStride
        val rowBytes  = width * 4

        updateBrightnessEstimate(plane.buffer, width, height, rowStride)

        val cached = rawScratch
        val bitmap = if (cached != null && !cached.isRecycled &&
            cached.width == width && cached.height == height) {
            cached
        } else {
            cached?.recycle()
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { rawScratch = it }
        }

        val src = plane.buffer.duplicate()
        if (rowStride == rowBytes) {
            src.position(0)
            bitmap.copyPixelsFromBuffer(src)
        } else {
            // 패딩 제거: 행마다 rowBytes 만큼만 scratch 배열에 복사
            val total = rowBytes * height
            val scratch = rowStripeScratch?.takeIf { it.size == total }
                ?: ByteArray(total).also {
                    rowStripeScratch = it
                    rowStripeBuffer = ByteBuffer.wrap(it)
                }
            for (row in 0 until height) {
                src.position(row * rowStride)
                src.get(scratch, row * rowBytes, rowBytes)
            }
            val packed = rowStripeBuffer ?: ByteBuffer.wrap(scratch).also { rowStripeBuffer = it }
            packed.position(0)
            bitmap.copyPixelsFromBuffer(packed)
        }
        return bitmap
    }

    private fun imageOptions(rotationDegrees: Int): ImageProcessingOptions {
        val cached = cachedImageOptions
        if (cached != null && cachedRotationDegrees == rotationDegrees) return cached
        return ImageProcessingOptions.builder()
            .setRotationDegrees(rotationDegrees)
            .build()
            .also {
                cachedRotationDegrees = rotationDegrees
                cachedImageOptions = it
            }
    }

    private fun effectiveMaxInputDim(): Int = when (visionInputModeProvider()) {
        VisionInputMode.FAST     -> if (isLowLightFrame()) 288 else 256
        VisionInputMode.BALANCED -> when (performanceStateProvider()) {
            PerformanceState.NORMAL -> if (isLowLightFrame()) 384 else 352
            PerformanceState.WARM -> if (isLowLightFrame()) 352 else 320
            PerformanceState.HOT,
            PerformanceState.CRITICAL -> 288
        }
        VisionInputMode.QUALITY  -> maxInputDim
    }

    private fun isLowLightFrame(): Boolean = frameBrightnessEma < LOW_LIGHT_BRIGHTNESS

    private fun updateBrightnessEstimate(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int
    ) {
        val src = buffer.duplicate()
        var sum = 0L
        var count = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val pos = y * rowStride + x * 4
                if (pos + 2 < src.limit()) {
                    val r = src.get(pos).toInt() and 0xFF
                    val g = src.get(pos + 1).toInt() and 0xFF
                    val b = src.get(pos + 2).toInt() and 0xFF
                    sum += (r * 30 + g * 59 + b * 11) / 100
                    count++
                }
                x += BRIGHTNESS_SAMPLE_STEP_PX
            }
            y += BRIGHTNESS_SAMPLE_STEP_PX
        }
        if (count > 0) {
            val brightness = sum.toFloat() / count.toFloat()
            frameBrightnessEma = frameBrightnessEma * 0.85f + brightness * 0.15f
        }
    }

    private fun downscaleIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxDim) return src
        val scale   = maxDim.toFloat() / largest
        val targetW = (src.width  * scale).toInt().coerceAtLeast(1)
        val targetH = (src.height * scale).toInt().coerceAtLeast(1)
        val cached  = scaledScratch
        val out = if (cached != null && !cached.isRecycled &&
            cached.width == targetW && cached.height == targetH) {
            cached
        } else {
            cached?.recycle()
            Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { scaledScratch = it }
        }
        drawSrcRect.set(0, 0, src.width, src.height)
        drawDstRect.set(0, 0, targetW, targetH)
        Canvas(out).drawBitmap(src, drawSrcRect, drawDstRect, null)
        return out
    }

    private fun recycleTempBitmap(bitmap: Bitmap) {
        if (bitmap !== rawScratch && bitmap !== scaledScratch && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    private fun recyclePendingAsyncBitmap() {
        pendingAsyncBitmap?.let { recycleTempBitmap(it) }
        pendingAsyncBitmap = null
    }

    // ── Fallback (모델 없을 때 가짜 좌표) ────────────────────────────────

    private fun detectWithFallback(image: ImageProxy, roi: AnalysisRoi): HandLandmarks? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        if (!buffer.hasRemaining()) return null

        // 프레임 밝기 샘플링: 완전히 어두운 프레임은 null 반환
        var sum = 0L
        val step = 20
        val limit = buffer.limit()
        var i = 0
        while (i < limit) { sum += buffer.get(i).toInt() and 0xFF; i += step }
        if (sum / ((limit / step).coerceAtLeast(1)) < 10) return null

        fallbackPhase += 0.03f
        val cx = (roi.left + roi.right) * 0.5f
        val cy = (roi.top  + roi.bottom) * 0.5f
        val rx = ((roi.right - roi.left) * 0.33f).coerceAtLeast(0.1f)
        val ry = ((roi.bottom - roi.top) * 0.28f).coerceAtLeast(0.1f)

        val indexTip = FingerPoint(
            x = (cx + cos(fallbackPhase) * rx).coerceIn(0f, 1f),
            y = (cy + sin(fallbackPhase * 1.2f) * ry).coerceIn(0f, 1f)
        )
        val thumbTip = FingerPoint(
            x = (indexTip.x + 0.07f).coerceIn(0f, 1f),
            y = (indexTip.y + 0.032f).coerceIn(0f, 1f)
        )
        val wrist = FingerPoint(
            x = (indexTip.x - 0.08f).coerceIn(0f, 1f),
            y = (indexTip.y + 0.18f).coerceIn(0f, 1f)
        )
        val rotated = image.imageInfo.rotationDegrees == 90 || image.imageInfo.rotationDegrees == 270
        val logW = if (rotated) image.height else image.width
        val logH = if (rotated) image.width else image.height
        return HandLandmarks(
            indexFingerTip = indexTip,
            points = buildSyntheticPoints(wrist, indexTip, thumbTip),
            sourceRotationDegrees = image.imageInfo.rotationDegrees,
            isHandDetected = true,
            logicalWidth = logW,
            logicalHeight = logH
        )
    }

    // ── 리소스 해제 ──────────────────────────────────────────────────────

    override fun close() {
        runCatching { handLandmarker?.close() }
        rawScratch?.recycle();    rawScratch = null
        scaledScratch?.recycle(); scaledScratch = null
        rowStripeScratch = null
        rowStripeBuffer = null
        cachedImageOptions = null
        cachedRotationDegrees = null
        recyclePendingAsyncBitmap()
        pendingResult = null
        liveStreamInFlight.set(false)
        // lastVideoTimestampMs는 의도적으로 리셋하지 않는다(단조 증가 보장).
    }
}
