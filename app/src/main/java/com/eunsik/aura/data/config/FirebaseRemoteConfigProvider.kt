package com.eunsik.aura.data.config

import android.content.Context
import android.util.Log
import com.eunsik.aura.domain.model.VisionInputMode
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.ktx.remoteConfigSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Firebase Remote Config가 설정되지 않은 환경에서도 안전하게 동작한다.
 */
class FirebaseRemoteConfigProvider(
    context: Context
) : RuntimeConfigProvider {
    private val state = MutableStateFlow(RuntimeConfig())
    override val configFlow: Flow<RuntimeConfig> = state.asStateFlow()

    init {
        runCatching {
            FirebaseApp.initializeApp(context) ?: run {
                state.value = RuntimeConfig(remoteConfigAvailable = false)
                return@runCatching
            }
            val remoteConfig = FirebaseRemoteConfig.getInstance()
            val settings = remoteConfigSettings {
                minimumFetchIntervalInSeconds = 3600L
            }
            remoteConfig.setConfigSettingsAsync(settings)
            remoteConfig.setDefaultsAsync(
                mapOf(
                    "default_vision_input_mode" to "BALANCED",
                    "enable_experimental_vision_path" to false
                )
            )
            remoteConfig.fetchAndActivate().addOnCompleteListener { task ->
                val mode = runCatching {
                    VisionInputMode.valueOf(
                        remoteConfig.getString("default_vision_input_mode").uppercase()
                    )
                }.getOrDefault(VisionInputMode.BALANCED)
                val experimental = remoteConfig.getBoolean("enable_experimental_vision_path")
                state.value = RuntimeConfig(
                    defaultVisionInputMode = mode,
                    enableExperimentalVisionPath = experimental,
                    remoteConfigAvailable = task.isSuccessful
                )
            }
        }.onFailure {
            Log.w("AuraRuntimeConfig", "Firebase Remote Config init skipped", it)
            state.value = RuntimeConfig(remoteConfigAvailable = false)
        }
    }
}
