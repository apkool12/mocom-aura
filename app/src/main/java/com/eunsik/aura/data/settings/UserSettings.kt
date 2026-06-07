package com.eunsik.aura.data.settings

import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.VisionInputMode

data class UserSettings(
    val onboardingDone: Boolean = false,
    val trackingMode: TrackingMode = TrackingMode.DUMMY,
    val cursorSmoothingAlpha: Float = 0.42f,
    val cursorTuningPreset: CursorTuningPreset = CursorTuningPreset.BALANCED,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val autoPerformanceProtectEnabled: Boolean = true,
    val calibrationOffsetX: Float = 0f,
    val calibrationOffsetY: Float = 0f,
    val calibrationScaleX: Float = 1f,
    val calibrationScaleY: Float = 1f,
    val visionInputMode: VisionInputMode = VisionInputMode.BALANCED,
    val sessionPerfHistoryRaw: String = "",
    val warningAvgMs: Long = 50L,
    val criticalAvgMs: Long = 80L,
    val warningDrop: Long = 1L,
    val criticalDrop: Long = 5L,
    val externalUseEnabled: Boolean = false,
    /** [AuraMacro] JSON 배열 문자열 */
    val macrosJson: String = "",
    /** true면 [allowedAppPackages]에 등록된 앱에서만 외부 앱 제어가 동작한다. */
    val restrictToAllowedApps: Boolean = false,
    /** 외부 앱 제어를 허용할 앱 패키지명 집합 (자주 쓰는 앱). */
    val allowedAppPackages: Set<String> = emptySet(),
    /** 스크롤(플링) 감도 0~1. 높을수록 더 적은 속도·변위로도 스크롤 발동. (첫 시도 성공률↑ 위해 기본 0.55) */
    val scrollSensitivity: Float = 0.55f,
    /** 클릭(탭) 감도 0~1. 높을수록 손가락을 덜 벌려도 탭 인식. (클릭 누락 줄이려 기본 0.6) */
    val tapSensitivity: Float = 0.6f,
    /** 제스처 디버그 표시(손 모양·스크롤 방향/속도). 상용 기본은 OFF, 튜닝 시 ON. */
    val showGestureDebug: Boolean = false
)
