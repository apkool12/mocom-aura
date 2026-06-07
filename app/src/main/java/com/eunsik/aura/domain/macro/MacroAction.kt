package com.eunsik.aura.domain.macro

/**
 * 매크로가 실행하는 동작의 종류.
 *
 * - [TAP_SEQUENCE] : 기록된 화면 좌표 탭들을 순서대로 재생 (기존 동작)
 * - 나머지         : 시스템 동작 1회 실행 (탭 좌표 불필요)
 */
enum class MacroActionType(val label: String, val needsTaps: Boolean = false) {
    TAP_SEQUENCE("탭 시퀀스 재생", needsTaps = true),
    LAUNCH_APP("앱 실행"),
    VOLUME_UP("볼륨 올리기"),
    VOLUME_DOWN("볼륨 내리기"),
    MEDIA_PLAY_PAUSE("재생/일시정지"),
    BACK("뒤로 가기"),
    HOME("홈으로"),
    RECENTS("최근 앱"),
    NOTIFICATIONS("알림창 열기"),
    QUICK_SETTINGS("빠른 설정 열기");

    companion object {
        fun fromName(name: String?): MacroActionType =
            entries.firstOrNull { it.name == name } ?: TAP_SEQUENCE
    }
}
