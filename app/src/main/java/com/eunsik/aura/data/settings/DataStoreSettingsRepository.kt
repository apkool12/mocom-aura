package com.eunsik.aura.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.VisionInputMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "aura_settings")

class DataStoreSettingsRepository(
    private val context: Context
) : SettingsRepository {

    override val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            onboardingDone = prefs[Keys.OnboardingDone] ?: false,
            trackingMode = runCatching {
                TrackingMode.valueOf(prefs[Keys.TrackingMode] ?: TrackingMode.DUMMY.name)
            }.getOrDefault(TrackingMode.DUMMY),
            cursorSmoothingAlpha = prefs[Keys.CursorSmoothingAlpha] ?: 0.42f,
            cursorTuningPreset = runCatching {
                CursorTuningPreset.valueOf(prefs[Keys.CursorTuningPreset] ?: CursorTuningPreset.BALANCED.name)
            }.getOrDefault(CursorTuningPreset.BALANCED),
            invertX = prefs[Keys.InvertX] ?: false,
            invertY = prefs[Keys.InvertY] ?: false,
            autoPerformanceProtectEnabled = prefs[Keys.AutoPerformanceProtectEnabled] ?: true,
            calibrationOffsetX = prefs[Keys.CalibrationOffsetX] ?: 0f,
            calibrationOffsetY = prefs[Keys.CalibrationOffsetY] ?: 0f,
            calibrationScaleX = prefs[Keys.CalibrationScaleX] ?: 1f,
            calibrationScaleY = prefs[Keys.CalibrationScaleY] ?: 1f,
            visionInputMode = runCatching {
                VisionInputMode.valueOf(prefs[Keys.VisionInputMode] ?: VisionInputMode.BALANCED.name)
            }.getOrDefault(VisionInputMode.BALANCED),
            sessionPerfHistoryRaw = prefs[Keys.SessionPerfHistoryRaw] ?: "",
            warningAvgMs = prefs[Keys.WarningAvgMs] ?: 50L,
            criticalAvgMs = prefs[Keys.CriticalAvgMs] ?: 80L,
            warningDrop = prefs[Keys.WarningDrop] ?: 1L,
            criticalDrop = prefs[Keys.CriticalDrop] ?: 5L,
            externalUseEnabled = prefs[Keys.ExternalUseEnabled] ?: false,
            macrosJson = prefs[Keys.MacrosJson] ?: "",
            restrictToAllowedApps = prefs[Keys.RestrictToAllowedApps] ?: false,
            allowedAppPackages = prefs[Keys.AllowedAppPackages] ?: emptySet(),
            scrollSensitivity = prefs[Keys.ScrollSensitivity] ?: 0.5f,
            tapSensitivity = prefs[Keys.TapSensitivity] ?: 0.5f,
            showGestureDebug = prefs[Keys.ShowGestureDebug] ?: false
        )
    }

    override suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { it[Keys.OnboardingDone] = done }
    }

    override suspend fun setTrackingMode(mode: TrackingMode) {
        context.dataStore.edit { it[Keys.TrackingMode] = mode.name }
    }

    override suspend fun setCursorSmoothingAlpha(value: Float) {
        context.dataStore.edit { it[Keys.CursorSmoothingAlpha] = value.coerceIn(0.10f, 0.60f) }
    }

    override suspend fun setCursorTuningPreset(preset: CursorTuningPreset) {
        context.dataStore.edit { it[Keys.CursorTuningPreset] = preset.name }
    }

    override suspend fun setInvertAxes(invertX: Boolean, invertY: Boolean) {
        context.dataStore.edit {
            it[Keys.InvertX] = invertX
            it[Keys.InvertY] = invertY
        }
    }

    override suspend fun setAutoPerformanceProtectEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AutoPerformanceProtectEnabled] = enabled }
    }

    override suspend fun setCalibrationOffset(x: Float, y: Float) {
        context.dataStore.edit {
            it[Keys.CalibrationOffsetX] = x.coerceIn(-0.35f, 0.35f)
            it[Keys.CalibrationOffsetY] = y.coerceIn(-0.35f, 0.35f)
        }
    }

    override suspend fun setCalibrationScale(x: Float, y: Float) {
        context.dataStore.edit {
            it[Keys.CalibrationScaleX] = x.coerceIn(0.6f, 1.6f)
            it[Keys.CalibrationScaleY] = y.coerceIn(0.6f, 1.6f)
        }
    }

    override suspend fun resetCalibration() {
        context.dataStore.edit {
            it[Keys.CalibrationOffsetX] = 0f
            it[Keys.CalibrationOffsetY] = 0f
            it[Keys.CalibrationScaleX] = 1f
            it[Keys.CalibrationScaleY] = 1f
        }
    }

    override suspend fun setVisionInputMode(mode: VisionInputMode) {
        context.dataStore.edit { it[Keys.VisionInputMode] = mode.name }
    }

    override suspend fun setSessionPerfHistoryRaw(raw: String) {
        context.dataStore.edit { it[Keys.SessionPerfHistoryRaw] = raw }
    }

    override suspend fun setPerfThresholds(
        warningAvgMs: Long,
        criticalAvgMs: Long,
        warningDrop: Long,
        criticalDrop: Long
    ) {
        context.dataStore.edit {
            it[Keys.WarningAvgMs] = warningAvgMs.coerceIn(20L, 200L)
            it[Keys.CriticalAvgMs] = criticalAvgMs.coerceIn(warningAvgMs.coerceIn(20L, 200L), 250L)
            it[Keys.WarningDrop] = warningDrop.coerceIn(0L, 20L)
            it[Keys.CriticalDrop] = criticalDrop.coerceIn(warningDrop.coerceIn(0L, 20L), 40L)
        }
    }

    override suspend fun setExternalUseEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ExternalUseEnabled] = enabled }
    }

    override suspend fun setMacrosJson(raw: String) {
        val capped = raw.take(120_000)
        context.dataStore.edit { it[Keys.MacrosJson] = capped }
    }

    override suspend fun setRestrictToAllowedApps(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RestrictToAllowedApps] = enabled }
    }

    override suspend fun setScrollSensitivity(value: Float) {
        context.dataStore.edit { it[Keys.ScrollSensitivity] = value.coerceIn(0f, 1f) }
    }

    override suspend fun setTapSensitivity(value: Float) {
        context.dataStore.edit { it[Keys.TapSensitivity] = value.coerceIn(0f, 1f) }
    }

    override suspend fun setShowGestureDebug(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ShowGestureDebug] = enabled }
    }

    override suspend fun setAllowedAppPackages(packages: Set<String>) {
        // 패키지명 개수·길이 상한으로 저장 폭주 방지
        val capped = packages.filter { it.isNotBlank() }.take(64).map { it.take(160) }.toSet()
        context.dataStore.edit { it[Keys.AllowedAppPackages] = capped }
    }

    private object Keys {
        val OnboardingDone: Preferences.Key<Boolean> = booleanPreferencesKey("onboarding_done")
        val TrackingMode: Preferences.Key<String> = stringPreferencesKey("tracking_mode")
        val CursorSmoothingAlpha: Preferences.Key<Float> = androidx.datastore.preferences.core.floatPreferencesKey("cursor_smoothing_alpha")
        val CursorTuningPreset: Preferences.Key<String> = stringPreferencesKey("cursor_tuning_preset")
        val InvertX: Preferences.Key<Boolean> = booleanPreferencesKey("invert_x")
        val InvertY: Preferences.Key<Boolean> = booleanPreferencesKey("invert_y")
        val AutoPerformanceProtectEnabled: Preferences.Key<Boolean> = booleanPreferencesKey("auto_performance_protect_enabled")
        val CalibrationOffsetX: Preferences.Key<Float> = androidx.datastore.preferences.core.floatPreferencesKey("calibration_offset_x")
        val CalibrationOffsetY: Preferences.Key<Float> = androidx.datastore.preferences.core.floatPreferencesKey("calibration_offset_y")
        val CalibrationScaleX: Preferences.Key<Float> = androidx.datastore.preferences.core.floatPreferencesKey("calibration_scale_x")
        val CalibrationScaleY: Preferences.Key<Float> = androidx.datastore.preferences.core.floatPreferencesKey("calibration_scale_y")
        val VisionInputMode: Preferences.Key<String> = stringPreferencesKey("vision_input_mode")
        val SessionPerfHistoryRaw: Preferences.Key<String> = stringPreferencesKey("session_perf_history_raw")
        val WarningAvgMs: Preferences.Key<Long> = androidx.datastore.preferences.core.longPreferencesKey("warning_avg_ms")
        val CriticalAvgMs: Preferences.Key<Long> = androidx.datastore.preferences.core.longPreferencesKey("critical_avg_ms")
        val WarningDrop: Preferences.Key<Long> = androidx.datastore.preferences.core.longPreferencesKey("warning_drop")
        val CriticalDrop: Preferences.Key<Long> = androidx.datastore.preferences.core.longPreferencesKey("critical_drop")
        val ExternalUseEnabled: Preferences.Key<Boolean> = booleanPreferencesKey("external_use_enabled")
        val MacrosJson: Preferences.Key<String> = stringPreferencesKey("macros_json")
        val RestrictToAllowedApps: Preferences.Key<Boolean> = booleanPreferencesKey("restrict_to_allowed_apps")
        val AllowedAppPackages: Preferences.Key<Set<String>> =
            androidx.datastore.preferences.core.stringSetPreferencesKey("allowed_app_packages")
        val ScrollSensitivity: Preferences.Key<Float> =
            androidx.datastore.preferences.core.floatPreferencesKey("scroll_sensitivity")
        val TapSensitivity: Preferences.Key<Float> =
            androidx.datastore.preferences.core.floatPreferencesKey("tap_sensitivity")
        val ShowGestureDebug: Preferences.Key<Boolean> = booleanPreferencesKey("show_gesture_debug")
    }
}
