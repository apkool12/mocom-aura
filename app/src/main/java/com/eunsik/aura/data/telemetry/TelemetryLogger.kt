package com.eunsik.aura.data.telemetry

interface TelemetryLogger {
    fun log(event: String, attributes: Map<String, String> = emptyMap())
}
