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
            // 원격 설정이 있을 때만 원격 값을 쓰고, 오프라인/미사용이면 로컬 기본값을 유지한다.
            defaultVisionInputMode = if (r.remoteConfigAvailable) r.defaultVisionInputMode else l.defaultVisionInputMode,
            enableExperimentalVisionPath = l.enableExperimentalVisionPath || r.enableExperimentalVisionPath,
            remoteConfigAvailable = r.remoteConfigAvailable
        )
    }
}
