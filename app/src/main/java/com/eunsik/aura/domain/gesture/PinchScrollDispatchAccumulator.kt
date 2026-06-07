package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.usecase.TrackingDecision
import kotlin.math.abs

/**
 * 핀치 스크롤을 **스트로크당 1회(원샷)**로 발사한다.
 *
 * ## 원샷 + 중앙 복귀 재무장
 * 레이트 컨트롤 detector는 손을 민 채로 두면 계속 스크롤 신호를 흘리지만,
 * 사용자 요청에 따라 "한 번 밀면 한 번만 스크롤"되도록 디스패치 단계에서 래치를 건다.
 * - 데드존을 벗어나 스크롤이 활성화되는 순간 1회만 발사하고 래치한다.
 * - 손을 민 채로 유지해도 추가 발사를 차단한다(줄줄이 연속 스크롤 방지).
 * - 손을 앵커(데드존, 중앙)로 되돌리면(`isScrollActive=false`) 래치가 풀려 다음 1회를 받을 수 있다.
 * - 추가로, 직전 발사로부터 최소 [MIN_INTERVAL_MS]가 지나야 다음 발사를 허용한다(연속 넘김 방지).
 * - 발사 방향은 detector가 축 잠금한 우세 축의 부호를 따르고, 분량은 고정 [STEP]이다(휠 한 칸 느낌).
 */
class PinchScrollDispatchAccumulator {
    /** 이번 스트로크에서 이미 1회 스크롤을 발사했는지 (중앙 복귀 전까지 추가 발사 차단). */
    private var firedThisStroke = false

    /** 직전 발사 시각. 첫 발사가 즉시 가능하도록 충분히 과거로 초기화. */
    private var lastFireMs = Long.MIN_VALUE / 2

    /** 래치를 풀어(중앙 복귀 등) 다음 스트로크가 발사 가능하게 한다. 쿨다운 타이머는 유지한다. */
    fun reset() {
        firedThisStroke = false
    }

    /**
     * @return 이번 프레임에 inject할 정규화 스크롤 (vx, vy), 없으면 null
     */
    fun tick(decision: TrackingDecision, nowMs: Long): Pair<Float, Float>? {
        if (!decision.isPinchActive) {
            firedThisStroke = false
            return null
        }
        if (!decision.isScrollActive) {
            // 데드존(중앙) 안 → 래치 해제(재무장). 발사 없음.
            firedThisStroke = false
            return null
        }
        // 스크롤 활성: 이미 이 스트로크에서 1회 발사했다면 차단.
        if (firedThisStroke) return null
        // 직전 발사로부터 최소 간격이 지나지 않았으면 차단(중앙 복귀 + 1초 경과 둘 다 필요).
        if (nowMs - lastFireMs < MIN_INTERVAL_MS) return null

        val ax = decision.scrollVelocityX
        val ay = decision.scrollVelocityY
        val vx: Float
        val vy: Float
        if (abs(ax) >= abs(ay)) {
            if (abs(ax) < ACC_EPS) return null
            vx = if (ax >= 0f) STEP else -STEP
            vy = 0f
        } else {
            if (abs(ay) < ACC_EPS) return null
            vx = 0f
            vy = if (ay >= 0f) STEP else -STEP
        }
        firedThisStroke = true
        lastFireMs = nowMs
        return vx to vy
    }

    companion object {
        /** 우세 축 부호를 판정하기 위한 최소 속도 임계값. */
        const val ACC_EPS = 0.004f
        /** 1회 스크롤 분량 (정규화). injector가 화면 픽셀 스와이프로 변환. */
        const val STEP = 0.7f
        /** 발사 간 최소 간격 (다음 스크롤 최소 1초). */
        const val MIN_INTERVAL_MS = 1000L
    }
}
