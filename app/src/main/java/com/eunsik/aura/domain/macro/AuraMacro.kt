package com.eunsik.aura.domain.macro

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 사용자가 등록한 매크로 1개.
 *
 * - [actionType]이 [MacroActionType.TAP_SEQUENCE]이면 [taps]에 기록된 화면 정규화 좌표(0~1)를
 *   순서대로 재생한다.
 * - 그 외 시스템 동작(볼륨/앱 실행/뒤로가기 등)이면 [taps]는 비어 있고 [actionType]만으로 실행한다.
 * - [LAUNCH_APP]의 경우 실행할 앱의 패키지명을 [targetPackage]에 담는다.
 * - [triggerGesture]가 지정되면 해당 손 모양을 일정 시간 유지할 때 자동 실행된다.
 */
data class AuraMacro(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val taps: List<MacroTap>,
    val triggerGesture: MacroTriggerGesture = MacroTriggerGesture.NONE,
    val actionType: MacroActionType = MacroActionType.TAP_SEQUENCE,
    val targetPackage: String? = null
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
                    put("triggerGesture", m.triggerGesture.name)
                    put("actionType", m.actionType.name)
                    m.targetPackage?.let { put("targetPackage", it) }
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
                    val actionType = MacroActionType.fromName(
                        o.optString("actionType", MacroActionType.TAP_SEQUENCE.name)
                    )
                    val tapsJson = o.optJSONArray("taps") ?: JSONArray()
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
                    // 탭 시퀀스 매크로는 좌표가 반드시 있어야 의미가 있지만,
                    // 시스템 동작 매크로는 좌표 없이도 유효하다.
                    if (actionType.needsTaps && taps.isEmpty()) continue
                    val gestureName = o.optString("triggerGesture", MacroTriggerGesture.NONE.name)
                    val triggerGesture = runCatching {
                        MacroTriggerGesture.valueOf(gestureName)
                    }.getOrDefault(MacroTriggerGesture.NONE)
                    val targetPackage = o.optString("targetPackage", "").ifBlank { null }
                    add(
                        AuraMacro(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", "매크로").ifBlank { "매크로" },
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                            taps = taps,
                            triggerGesture = triggerGesture,
                            actionType = actionType,
                            targetPackage = targetPackage
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun newId(): String = UUID.randomUUID().toString()
}
