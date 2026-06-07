package com.eunsik.aura.data.settings

import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.VisionInputMode
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settingsFlow: Flow<UserSettings>
    suspend fun setOnboardingDone(done: Boolean)
    suspend fun setTrackingMode(mode: TrackingMode)
    suspend fun setCursorSmoothingAlpha(value: Float)
    suspend fun setCursorTuningPreset(preset: CursorTuningPreset)
    suspend fun setInvertAxes(invertX: Boolean, invertY: Boolean)
    suspend fun setAutoPerformanceProtectEnabled(enabled: Boolean)
    suspend fun setCalibrationOffset(x: Float, y: Float)
    suspend fun setCalibrationScale(x: Float, y: Float)
    suspend fun resetCalibration()
    suspend fun setVisionInputMode(mode: VisionInputMode)
    suspend fun setSessionPerfHistoryRaw(raw: String)
    suspend fun setPerfThresholds(
        warningAvgMs: Long,
        criticalAvgMs: Long,
        warningDrop: Long,
        criticalDrop: Long
    )
    suspend fun setExternalUseEnabled(enabled: Boolean)
    suspend fun setMacrosJson(raw: String)
    suspend fun setRestrictToAllowedApps(enabled: Boolean)
    suspend fun setAllowedAppPackages(packages: Set<String>)
    suspend fun setScrollSensitivity(value: Float)
    suspend fun setTapSensitivity(value: Float)
    suspend fun setShowGestureDebug(enabled: Boolean)
}
