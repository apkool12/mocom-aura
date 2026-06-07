package com.eunsik.aura.data.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 클릭·매크로 인식 시 짧은 촉각 피드백을 제공한다.
 *
 * 에어터치는 화면 접촉이 없어 "방금 동작이 인식됐는지"를 시각 외엔 알기 어렵다.
 * 짧은 진동으로 인식 확신을 주어 "작동 안 하는 것 같다"는 불확실성을 줄인다.
 */
class Haptics(context: Context) {
    private val appContext = context.applicationContext

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    /** 클릭(탭) 성공 시 가벼운 틱. */
    fun click() = vibrate(CLICK_MS)

    /** 매크로 실행 시 약간 더 또렷한 더블 느낌. */
    fun macro() = vibrate(MACRO_MS)

    private fun vibrate(ms: Long) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    private companion object {
        const val CLICK_MS = 18L
        const val MACRO_MS = 45L
    }
}
