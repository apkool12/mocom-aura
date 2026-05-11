package com.eunsik.aura.data.touch

import android.content.Context
import android.os.Build
import android.util.Size
import android.view.WindowManager
import com.eunsik.aura.domain.touch.TouchInjectionResult
import com.eunsik.aura.domain.touch.TouchInjector

class AccessibilityTouchInjector(
    context: Context
) : TouchInjector {
    private val appContext = context.applicationContext

    override fun tapNormalized(x: Float, y: Float): TouchInjectionResult {
        val service = AuraAccessibilityService.current()
            ?: return TouchInjectionResult(
                accepted = false,
                reason = "접근성 서비스가 꺼져 있어 실제 터치를 보낼 수 없습니다."
            )

        val screen = screenSize()
        if (screen.width <= 0 || screen.height <= 0) {
            return TouchInjectionResult(
                accepted = false,
                reason = "화면 크기를 확인하지 못해 터치를 보낼 수 없습니다."
            )
        }

        val xPx = x.coerceIn(0f, 1f) * screen.width
        val yPx = y.coerceIn(0f, 1f) * screen.height
        val accepted = service.tap(xPx, yPx)
        return TouchInjectionResult(
            accepted = accepted,
            reason = if (accepted) null else "Android가 터치 제스처 요청을 거부했습니다."
        )
    }

    override fun swipeNormalized(
        startX: Float, startY: Float,
        endX: Float, endY: Float
    ): TouchInjectionResult {
        val service = AuraAccessibilityService.current()
            ?: return TouchInjectionResult(
                accepted = false,
                reason = "접근성 서비스가 꺼져 있어 스크롤을 보낼 수 없습니다."
            )

        val screen = screenSize()
        if (screen.width <= 0 || screen.height <= 0) {
            return TouchInjectionResult(accepted = false, reason = "화면 크기 확인 실패")
        }

        val sx = startX.coerceIn(0f, 1f) * screen.width
        val sy = startY.coerceIn(0f, 1f) * screen.height
        val ex = endX.coerceIn(0f, 1f) * screen.width
        val ey = endY.coerceIn(0f, 1f) * screen.height
        val accepted = service.swipe(sx, sy, ex, ey)
        return TouchInjectionResult(
            accepted = accepted,
            reason = if (accepted) null else "Android가 스와이프 제스처를 거부했습니다."
        )
    }

    private fun screenSize(): Size {
        val wm = appContext.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Size(bounds.width(), bounds.height())
        } else {
            @Suppress("DEPRECATION")
            val display = wm.defaultDisplay
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            Size(metrics.widthPixels, metrics.heightPixels)
        }
    }
}
