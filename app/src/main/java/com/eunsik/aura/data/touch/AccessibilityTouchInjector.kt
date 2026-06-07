package com.eunsik.aura.data.touch

import android.content.Context
import android.os.Build
import android.util.Size
import android.view.WindowManager
import com.eunsik.aura.domain.touch.TouchInjectionResult
import com.eunsik.aura.domain.touch.TouchInjector
import kotlin.math.abs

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

    override fun scrollNormalized(velocityX: Float, velocityY: Float): TouchInjectionResult {
        val service = AuraAccessibilityService.current()
            ?: return TouchInjectionResult(accepted = false, reason = "접근성 서비스가 꺼져 있습니다.")

        val screen = screenSize()
        if (screen.width <= 0 || screen.height <= 0) {
            return TouchInjectionResult(accepted = false, reason = "화면 크기를 확인하지 못했습니다.")
        }

        // 두 축 중 더 강한 방향만 사용 (대각선 스크롤 방지)
        val vx = if (abs(velocityX) >= abs(velocityY)) velocityX else 0f
        val vy = if (abs(velocityY) >  abs(velocityX)) velocityY else 0f

        // 원샷 1회 = 화면의 큰 비율을 빠르게 쓸어내는 플링.
        // 쇼츠/릴스 같은 pager는 충분한 거리·속도의 플링 1회에 다음 1개로 snap된다.
        // 시작점을 화면 중앙 기준으로 거리의 절반씩 양쪽에 두어 큰 스와이프도 화면 밖으로 나가지 않게 한다.
        if (vy != 0f) {
            val dist = screen.height * fraction(abs(vy), MIN_FRAC_Y, MAX_FRAC_Y)
            val dyPx = if (vy > 0f) dist else -dist
            val centerY = screen.height / 2f
            // 시작·끝점을 화면 안으로 클램프하여 음수/화면 밖 좌표로 제스처가 거부되는 일을 막는다.
            val startY = (centerY - dyPx / 2f).coerceIn(0f, screen.height.toFloat())
            val endY = (centerY + dyPx / 2f).coerceIn(0f, screen.height.toFloat())
            val fromX = screen.width / 2f
            val accepted = service.scroll(fromX, startY, 0f, endY - startY)
            return TouchInjectionResult(
                accepted = accepted,
                reason = if (accepted) null else "스크롤 제스처 요청이 거부되었습니다."
            )
        }
        if (vx != 0f) {
            val dist = screen.width * fraction(abs(vx), MIN_FRAC_X, MAX_FRAC_X)
            val dxPx = if (vx > 0f) dist else -dist
            val centerX = screen.width / 2f
            val startX = (centerX - dxPx / 2f).coerceIn(0f, screen.width.toFloat())
            val endX = (centerX + dxPx / 2f).coerceIn(0f, screen.width.toFloat())
            val fromY = screen.height / 2f
            val accepted = service.scroll(startX, fromY, endX - startX, 0f)
            return TouchInjectionResult(
                accepted = accepted,
                reason = if (accepted) null else "스크롤 제스처 요청이 거부되었습니다."
            )
        }
        return TouchInjectionResult(accepted = false, reason = "스크롤 방향이 없습니다.")
    }

    /** 정규화 입력(0~1)을 [minFrac]~[maxFrac] 화면 비율로 매핑. */
    private fun fraction(input: Float, minFrac: Float, maxFrac: Float): Float =
        minFrac + input.coerceIn(0f, 1f) * (maxFrac - minFrac)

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

    private companion object {
        // 한 번의 원샷 스와이프가 차지하는 화면 비율 범위.
        // 수직은 쇼츠/릴스 pager가 다음 1개로 확실히 snap되도록 넉넉히 잡는다.
        const val MIN_FRAC_Y = 0.40f
        const val MAX_FRAC_Y = 0.62f
        const val MIN_FRAC_X = 0.30f
        const val MAX_FRAC_X = 0.52f
    }
}
