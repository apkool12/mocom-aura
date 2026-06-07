package com.eunsik.aura.data.macro

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import com.eunsik.aura.data.touch.AuraAccessibilityService
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.macro.MacroActionType

/**
 * 매크로의 시스템 동작([MacroActionType])을 실제로 실행한다.
 *
 * - 전역 동작(뒤로/홈/최근앱/알림/빠른설정)은 접근성 서비스의 `performGlobalAction`을 사용한다.
 * - 볼륨/미디어는 [AudioManager]를 사용한다(접근성 권한 불필요).
 * - 앱 실행은 런처 인텐트를 사용한다.
 *
 * [MacroActionType.TAP_SEQUENCE]는 좌표 재생이 필요하므로 여기서 처리하지 않고
 * ViewModel/Service의 탭 주입 경로가 담당한다.
 */
class MacroActionExecutor(context: Context) {
    private val appContext = context.applicationContext

    data class Result(val success: Boolean, val message: String)

    /** 좌표 재생이 아닌 시스템 동작 매크로를 실행한다. */
    fun execute(macro: AuraMacro): Result = when (macro.actionType) {
        MacroActionType.TAP_SEQUENCE ->
            Result(false, "탭 시퀀스는 별도 경로에서 재생됩니다.")

        MacroActionType.LAUNCH_APP -> launchApp(macro.targetPackage)

        MacroActionType.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
        MacroActionType.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
        MacroActionType.MEDIA_PLAY_PAUSE -> mediaPlayPause()

        MacroActionType.BACK ->
            global(AccessibilityService.GLOBAL_ACTION_BACK, "뒤로 가기")
        MacroActionType.HOME ->
            global(AccessibilityService.GLOBAL_ACTION_HOME, "홈으로")
        MacroActionType.RECENTS ->
            global(AccessibilityService.GLOBAL_ACTION_RECENTS, "최근 앱")
        MacroActionType.NOTIFICATIONS ->
            global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "알림창")
        MacroActionType.QUICK_SETTINGS ->
            global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "빠른 설정")
    }

    private fun global(action: Int, label: String): Result {
        val service = AuraAccessibilityService.current()
            ?: return Result(false, "접근성 서비스가 꺼져 있어 「$label」을 실행할 수 없습니다.")
        val ok = service.performGlobal(action)
        return Result(ok, if (ok) "「$label」 실행" else "「$label」 실행이 거부되었습니다.")
    }

    private fun adjustVolume(direction: Int): Result {
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result(false, "오디오 제어를 사용할 수 없습니다.")
        return runCatching {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            Result(true, if (direction == AudioManager.ADJUST_RAISE) "볼륨 올림" else "볼륨 내림")
        }.getOrElse { Result(false, "볼륨 조절 실패: ${it.message ?: "알 수 없음"}") }
    }

    private fun mediaPlayPause(): Result {
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result(false, "오디오 제어를 사용할 수 없습니다.")
        return runCatching {
            val now = android.os.SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0))
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0))
            Result(true, "재생/일시정지")
        }.getOrElse { Result(false, "미디어 제어 실패: ${it.message ?: "알 수 없음"}") }
    }

    private fun launchApp(packageName: String?): Result {
        if (packageName.isNullOrBlank()) {
            return Result(false, "실행할 앱이 지정되지 않았습니다.")
        }
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: return Result(false, "앱을 찾을 수 없습니다: $packageName")
        return runCatching {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(launchIntent)
            Result(true, "앱 실행: $packageName")
        }.getOrElse { Result(false, "앱 실행 실패: ${it.message ?: "알 수 없음"}") }
    }
}
