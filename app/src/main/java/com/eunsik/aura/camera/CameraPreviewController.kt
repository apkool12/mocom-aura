package com.eunsik.aura.camera

import android.content.Context
import android.hardware.camera2.CaptureRequest
import android.util.Range
import android.util.Size
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Compose에서 미리보기 없이 CameraX ImageAnalysis만 재사용하기 위한 컨트롤러.
 */
class CameraPreviewController {
    private var cameraExecutor: ExecutorService? = null
    private var bound = false

    fun bindAnalysis(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        analyzer: ImageAnalysis.Analyzer,
        onBindFailure: ((Throwable) -> Unit)? = null
    ) {
        if (bound) return
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            if (bound) return@addListener
            runCatching {
                val provider = providerFuture.get()
                val analysisResolution = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
                // queueDepth=1 + KEEP_ONLY_LATEST: 분석 지연 시 최신 프레임만 유지(발열·블로킹 완화)
                val analysisBuilder = ImageAnalysis.Builder()
                    .setResolutionSelector(analysisResolution)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setImageQueueDepth(1)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                applyFpsHint(analysisBuilder)
                val analysis = analysisBuilder.build()

                if (cameraExecutor == null || cameraExecutor?.isShutdown == true) {
                    cameraExecutor = Executors.newSingleThreadExecutor()
                }
                analysis.setAnalyzer(cameraExecutor!!, analyzer)

                provider.unbindAll()
                val selectors = listOf(
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    CameraSelector.DEFAULT_BACK_CAMERA
                )
                var boundOk = false
                var bindError: Throwable? = null
                for (selector in selectors) {
                    runCatching {
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, selector, analysis)
                        boundOk = true
                    }.onFailure { e ->
                        bindError = e
                    }
                    if (boundOk) break
                }
                if (!boundOk) error(bindError ?: IllegalStateException("No camera available"))
                bound = true
            }.onFailure { t ->
                bound = false
                onBindFailure?.invoke(t)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // 실험 API를 이 함수 내부에서만 소비(androidx OptIn)하고 호출자에게 요구를 전파하지 않는다.
    @androidx.annotation.OptIn(markerClass = [androidx.camera.camera2.interop.ExperimentalCamera2Interop::class])
    private fun applyFpsHint(builder: ImageAnalysis.Builder) {
        runCatching {
            Camera2Interop.Extender(builder)
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                    Range(24, 30)
                )
        }
    }

    fun unbind(context: Context) {
        runCatching {
            ProcessCameraProvider.getInstance(context).get().unbindAll()
        }
        cameraExecutor?.shutdownNow()
        cameraExecutor = null
        bound = false
    }
}
