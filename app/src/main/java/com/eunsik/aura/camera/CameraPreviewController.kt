package com.eunsik.aura.camera

import android.content.Context
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Compose에서 CameraX 초기화를 재사용하기 위한 컨트롤러.
 */
class CameraPreviewController {
    private var cameraExecutor: ExecutorService? = null
    private var bound = false

    fun bind(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        analyzer: ImageAnalysis.Analyzer,
        onBindFailure: ((Throwable) -> Unit)? = null
    ) {
        if (bound) return
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val analysisResolution = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            // 손이 화면에 있는데도 미검출이 잦으면 입력 디테일 부족일 수 있어 한 단계 올림.
                            Size(960, 540),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    // JPEG(YUV) 대신 RGBA 직접 수신 → 인코딩/디코딩 제거로 지연·끊김 완화.
                    .setResolutionSelector(analysisResolution)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    // 큐가 깊을수록 오래된 프레임이 쌓여 체감 지연이 커짐. KEEP_ONLY_LATEST와 함께 얕게 유지.
                    .setImageQueueDepth(2)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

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
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            analysis
                        )
                        boundOk = true
                    }.onFailure { e ->
                        bindError = e
                    }
                    if (boundOk) break
                }
                if (!boundOk) {
                    error(bindError ?: IllegalStateException("No camera available"))
                }
                bound = true
            }.onFailure { t ->
                bound = false
                onBindFailure?.invoke(t)
            }
        }, ContextCompat.getMainExecutor(context))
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
