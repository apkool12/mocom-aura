package com.eunsik.aura.data.config

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * 로컬 기본값 + 원격 오버라이드를 병합한다.
 */
class MergedRuntimeConfigProvider(
    local: RuntimeConfigProvider,
    remote: RuntimeConfigProvider
) : RuntimeConfigProvider {
    override val configFlow: Flow<RuntimeConfig> = combine(
        local.configFlow,
        remote.configFlow
    ) { l, r ->
        RuntimeConfig(
            defaultVisionInputMode = r.defaultVisionInputMode,
            enableExperimentalVisionPath = l.enableExperimentalVisionPath || r.enableExperimentalVisionPath,
            remoteConfigAvailable = r.remoteConfigAvailable
        )
    }
}
