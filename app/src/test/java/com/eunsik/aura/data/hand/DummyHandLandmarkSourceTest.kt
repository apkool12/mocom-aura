package com.eunsik.aura.data.hand

import com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCase
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 엔드투엔드 파이프라인 증명: 현실적인 합성 손 입력(DummyHandLandmarkSource)을
 * 실제 제스처 파이프라인(ProcessHandLandmarksUseCase)에 흘려보냈을 때
 * 주기적 엄지+검지 핀치가 "클릭"으로 인식되어야 한다.
 *
 * 하드웨어 없이도 인식→동작 체인이 동작함을 CI에서 보장한다.
 */
class DummyHandLandmarkSourceTest {

    @Test
    fun `dummy pinch cycle drives the pipeline to produce at least one click`() {
        val dummy = DummyHandLandmarkSource()
        val useCase = ProcessHandLandmarksUseCase()

        var clicks = 0
        var nowMs = 1000L
        // 약 2주기(프레임당 t+=0.08, 주기≈78프레임) 동안 구동
        repeat(200) {
            val decision = useCase.execute(dummy.latest(), nowMs)
            if (decision.isClickTriggered) clicks++
            nowMs += 33L
        }

        assertTrue("더미 핀치 사이클이 클릭을 한 번도 만들지 못했다", clicks >= 1)
    }

    @Test
    fun `dummy always reports a detected 21-point hand`() {
        val dummy = DummyHandLandmarkSource()
        repeat(50) {
            val hand = dummy.latest()
            assertTrue(hand.isHandDetected)
            assertTrue(hand.points.size >= 21)
        }
    }
}
