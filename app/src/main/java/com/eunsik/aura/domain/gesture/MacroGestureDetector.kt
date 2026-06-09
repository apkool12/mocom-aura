package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.Landmark3
import com.eunsik.aura.domain.macro.MacroTriggerGesture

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
        logicalHeight: Int = 0,
        worldPoints: List<Landmark3> = emptyList()
    ): MacroTriggerGesture {
        if (points.size < 21) {
            debug = "손 인식 대기"
            return MacroTriggerGesture.NONE
        }

        // 손모양 곧음·손끝 간격은 자세 불변(3D) HandGeometry로. worldPoints 없으면 2D 폴백.
        val g = HandGeometry.of(
            HandLandmarks(
                indexFingerTip = points[8],
                points = points,
                worldPoints = worldPoints,
                logicalWidth = logicalWidth,
                logicalHeight = logicalHeight
            )
        )

        val thumb  = g.straightness(1, 2, 3, 4)
        val index  = g.straightness(5, 6, 7, 8)
        val middle = g.straightness(9, 10, 11, 12)
        val ring   = g.straightness(13, 14, 15, 16)
        val pinky  = g.straightness(17, 18, 19, 20)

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
        //         & 검지·중지 손끝이 충분히 벌어짐 → 손끝이 붙은 스크롤 핀치 자세를 배제.
        val indexMiddleTipGap = g.normDist(8, 12)
        val isVSign = indexExtended && middleExtended &&
            (minOf(indexSmooth, middleSmooth) - maxOf(ringSmooth, pinkySmooth)) > GAP &&
            indexMiddleTipGap > V_MIN_TIP_GAP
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
        /** V 성립 최소 검지·중지 손끝 간격(handScale 정규화). 스크롤 핀치(<~0.28)와 분리하는 밴드 상단. */
        const val V_MIN_TIP_GAP = 0.45f
    }
}
