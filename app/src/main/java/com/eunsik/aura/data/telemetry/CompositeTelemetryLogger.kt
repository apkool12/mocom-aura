package com.eunsik.aura.data.telemetry

class CompositeTelemetryLogger(
    private val loggers: List<TelemetryLogger>
) : TelemetryLogger {
    override fun log(event: String, attributes: Map<String, String>) {
        loggers.forEach { logger ->
            runCatching { logger.log(event, attributes) }
        }
    }
}
