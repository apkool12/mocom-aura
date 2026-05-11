package com.eunsik.aura.domain.touch

data class TouchInjectionResult(
    val accepted: Boolean,
    val reason: String? = null
)

interface TouchInjector {
    fun tapNormalized(x: Float, y: Float): TouchInjectionResult
}
