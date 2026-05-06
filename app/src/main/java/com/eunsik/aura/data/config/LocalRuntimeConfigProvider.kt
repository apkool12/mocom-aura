package com.eunsik.aura.data.config

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 향후 Firebase Remote Config로 교체 가능한 로컬 구현.
 */
class LocalRuntimeConfigProvider : RuntimeConfigProvider {
    private val state = MutableStateFlow(RuntimeConfig())
    override val configFlow: Flow<RuntimeConfig> = state.asStateFlow()

    fun update(config: RuntimeConfig) {
        state.value = config
    }
}
