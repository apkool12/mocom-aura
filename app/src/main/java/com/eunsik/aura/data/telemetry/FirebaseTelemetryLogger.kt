package com.eunsik.aura.data.telemetry

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * google-services 설정이 없어도 앱이 죽지 않도록 안전 가드를 둔다.
 */
class FirebaseTelemetryLogger(
    private val context: Context
) : TelemetryLogger {
    private val analytics: FirebaseAnalytics? by lazy {
        runCatching {
            val app = FirebaseApp.initializeApp(context) ?: return@runCatching null
            FirebaseAnalytics.getInstance(app.applicationContext)
        }.onFailure {
            Log.w("AuraTelemetry", "Firebase analytics init failed", it)
        }.getOrNull()
    }

    private val crashlytics: FirebaseCrashlytics? by lazy {
        runCatching {
            FirebaseApp.initializeApp(context)
            FirebaseCrashlytics.getInstance()
        }.getOrNull()
    }

    override fun log(event: String, attributes: Map<String, String>) {
        val bundle = Bundle().apply {
            attributes.forEach { (k, v) -> putString(k.take(40), v.take(100)) }
        }
        analytics?.logEvent(event.take(40), bundle)
        crashlytics?.log(
            if (attributes.isEmpty()) event
            else "$event: ${attributes.entries.joinToString(",") { "${it.key}=${it.value}" }}"
        )
    }
}
