package com.eunsik.aura.data.config

import com.eunsik.aura.domain.model.VisionInputMode
import kotlinx.coroutines.flow.Flow

data class RuntimeConfig(
    val defaultVisionInputMode: VisionInputMode = VisionInputMode.BALANCED,
    val enableExperimentalVisionPath: Boolean = false,
    val remoteConfigAvailable: Boolean = false
)

interface RuntimeConfigProvider {
    val configFlow: Flow<RuntimeConfig>
}
