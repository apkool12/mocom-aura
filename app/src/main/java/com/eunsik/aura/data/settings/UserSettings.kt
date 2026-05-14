package com.eunsik.aura.data.settings

import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.VisionInputMode

data class UserSettings(
    val onboardingDone: Boolean = false,
    val trackingMode: TrackingMode = TrackingMode.DUMMY,
    val clickHoldMs: Long = 500L,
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
    /** [AuraMacro] JSON 배열 문자열 */
    val macrosJson: String = ""
)
