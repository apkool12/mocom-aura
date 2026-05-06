package com.eunsik.aura.data.telemetry

import android.util.Log

class LogcatTelemetryLogger : TelemetryLogger {
    override fun log(event: String, attributes: Map<String, String>) {
        val payload = if (attributes.isEmpty()) {
            event
        } else {
            "$event | " + attributes.entries.joinToString(", ") { "${it.key}=${it.value}" }
        }
        Log.d("AuraTelemetry", payload)
    }
}
