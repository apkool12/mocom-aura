package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import kotlin.math.hypot

/**
 * 손 모양(V / 약속 / 엄지척)을 인식해 매크로 트리거를 판정한다.
 *
 * ## 인식 신뢰성 설계: 손가락 "곧음(straightness)" 기반
 * 펴짐 여부를 `tip-mcp 거리 / 손 크기` 같은 **추정 임계값**으로 판정하면 손 크기·자세·사람마다
 * 들쭉날쭉해 인식이 잘 안 됐다. 이를 **곧음 = 현(mcp↔tip 직선거리) / 호(관절 경로 길이)**로 바꿨다.
 * - 곧음은 두 길이의 비율이라 **손 크기·화면 방향·사람에 완전히 불변**이다(매직 넘버 튜닝 불필요).
 * - 펴진 손가락은 거의 직선이라 곧음 ≈ 0.9+, 구부린 손가락은 접혀서 ≈ 0.4~0.7.
 * - 단일 임계(0.78)로 깔끔히 분리되고, EMA로 떨림만 흡수한다.
 * [lastDebug]로 각 손가락 상태와 판정을 노출해 "왜 인식이 안 되는지" 확인할 수 있다.
 */
class MacroGestureDetector {

    private var thumbSmooth = 0f
    private var indexSmooth = 0f
    private var middleSmooth = 0f
    private var ringSmooth = 0f
    private var pinkySmooth = 0f
    private var hasInit = false
    private var debug: String = "손 인식 대기"

    /** 각 손가락 펴짐 상태와 판정 결과 (디버그/안내용). */
    fun lastDebug(): String = debug

    fun detect(
        points: List<FingerPoint>,
        logicalWidth: Int = 0,
        logicalHeight: Int = 0
    ): MacroTriggerGesture {
        if (points.size < 21) {
            debug = "손 인식 대기"
            return MacroTriggerGesture.NONE
        }

        val scaleX = if (logicalWidth > 0) logicalWidth.toFloat() else 1f
        val scaleY = if (logicalHeight > 0) logicalHeight.toFloat() else 1f

        fun d(a: FingerPoint, b: FingerPoint): Float =
            hypot((a.x - b.x) * scaleX, (a.y - b.y) * scaleY)

        // 곧음 = 현(mcp↔tip) / 호(mcp-pip-dip-tip 경로). 비율이라 스케일·방향 불변.
        fun straightness(i0: Int, i1: Int, i2: Int, i3: Int): Float {
            val p0 = points[i0]; val p1 = points[i1]; val p2 = points[i2]; val p3 = points[i3]
            val chord = d(p0, p3)
            val arc = d(p0, p1) + d(p1, p2) + d(p2, p3)
            return if (arc > 1e-6f) (chord / arc).coerceIn(0f, 1f) else 0f
        }

        val thumb  = straightness(1, 2, 3, 4)
        val index  = straightness(5, 6, 7, 8)
        val middle = straightness(9, 10, 11, 12)
        val ring   = straightness(13, 14, 15, 16)
        val pinky  = straightness(17, 18, 19, 20)

        if (!hasInit) {
            thumbSmooth = thumb; indexSmooth = index; middleSmooth = middle
            ringSmooth = ring; pinkySmooth = pinky
            hasInit = true
        } else {
            val a = 0.5f
            thumbSmooth = thumbSmooth * (1f - a) + thumb * a
            indexSmooth = indexSmooth * (1f - a) + index * a
            middleSmooth = middleSmooth * (1f - a) + middle * a
            ringSmooth = ringSmooth * (1f - a) + ring * a
            pinkySmooth = pinkySmooth * (1f - a) + pinky * a
        }

        val thumbExtended  = thumbSmooth  > THUMB_STRAIGHT
        val indexExtended  = indexSmooth  > FINGER_STRAIGHT
        val middleExtended = middleSmooth > FINGER_STRAIGHT
        val ringExtended   = ringSmooth   > FINGER_STRAIGHT
        val pinkyExtended  = pinkySmooth  > FINGER_STRAIGHT

        // 절대 임계만 쓰면 약지·소지가 어중간하게 펴진 사람에게 V가 안 잡힌다.
        // "편 손가락이 굽힌 손가락보다 확실히(GAP 이상) 더 곧은가"라는 상대 비교를 함께 써서 관대하게 인식한다.
        // V_SIGN: 검지+중지 펴짐 & 약지·소지보다 확실히 곧음 (엄지 무관)
        val isVSign = indexExtended && middleExtended &&
            (minOf(indexSmooth, middleSmooth) - maxOf(ringSmooth, pinkySmooth)) > GAP
        // PINKY_SIGN: 소지 펴짐 & 검지·중지·약지보다 확실히 곧음
        val isPinkySign = pinkyExtended &&
            (pinkySmooth - maxOf(indexSmooth, middleSmooth, ringSmooth)) > GAP
        // THUMB_UP: 엄지 펴짐 & 네 손가락보다 확실히 곧음
        val isThumbUp = thumbExtended &&
            (thumbSmooth - maxOf(indexSmooth, middleSmooth, ringSmooth, pinkySmooth)) > GAP

        val gesture = when {
            isVSign -> MacroTriggerGesture.V_SIGN
            isPinkySign -> MacroTriggerGesture.PINKY_SIGN
            isThumbUp -> MacroTriggerGesture.THUMB_UP
            else -> MacroTriggerGesture.NONE
        }

        fun mark(b: Boolean) = if (b) "◯" else "✕"
        debug = "엄지${mark(thumbExtended)} 검지${mark(indexExtended)} 중지${mark(middleExtended)} " +
            "약지${mark(ringExtended)} 소지${mark(pinkyExtended)} → " +
            when (gesture) {
                MacroTriggerGesture.NONE -> "인식 안 됨"
                else -> gesture.label
            }

        return gesture
    }

    fun reset() {
        hasInit = false
        debug = "손 인식 대기"
    }

    private companion object {
        /** 검지/중지/약지/소지 펴짐 곧음 임계 (현/호). 펴짐 ≈ 0.9+, 굽힘 ≈ 0.4~0.7. */
        const val FINGER_STRAIGHT = 0.78f
        /** 엄지 펴짐 곧음 임계 (엄지는 IP에서 자연스럽게 약간 휘어 살짝 낮게). */
        const val THUMB_STRAIGHT = 0.80f
        /** 편 손가락이 굽힌 손가락보다 "확실히" 더 곧다고 볼 최소 격차. */
        const val GAP = 0.14f
    }
}
