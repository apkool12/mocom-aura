package com.eunsik.aura.domain.macro

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 에어 클릭으로 기록한 화면 정규화 좌표(0~1) 시퀀스.
 * 재생 시 커서를 해당 위치로 옮기고 클릭 플래시를 트리거한다.
 */
data class AuraMacro(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val taps: List<MacroTap>
)

data class MacroTap(val x: Float, val y: Float)

object AuraMacroJson {
    private const val MAX_MACROS = 12
    private const val MAX_TAPS = 32

    fun encode(macros: List<AuraMacro>): String {
        val arr = JSONArray()
        macros.take(MAX_MACROS).forEach { m ->
            val taps = JSONArray()
            m.taps.take(MAX_TAPS).forEach { t ->
                taps.put(
                    JSONObject().apply {
                        put("x", t.x.toDouble())
                        put("y", t.y.toDouble())
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name.take(40))
                    put("createdAtMs", m.createdAtMs)
                    put("taps", taps)
                }
            )
        }
        return arr.toString()
    }

    fun decode(raw: String): List<AuraMacro> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tapsJson = o.optJSONArray("taps") ?: continue
                    val taps = buildList {
                        for (j in 0 until tapsJson.length()) {
                            val t = tapsJson.optJSONObject(j) ?: continue
                            add(
                                MacroTap(
                                    x = t.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
                                    y = t.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f)
                                )
                            )
                        }
                    }
                    if (taps.isEmpty()) continue
                    add(
                        AuraMacro(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", "매크로").ifBlank { "매크로" },
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                            taps = taps
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun newId(): String = UUID.randomUUID().toString()
}
