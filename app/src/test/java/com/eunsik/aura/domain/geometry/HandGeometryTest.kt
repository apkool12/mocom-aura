package com.eunsik.aura.domain.geometry

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.Landmark3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandGeometryTest {

    /** 2D 폴백: worldPoints 없음 → is3D=false, 기존 px-aspect 수식과 동일. */
    @Test
    fun `falls back to 2D when world points absent`() {
        val pts = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        pts[0] = FingerPoint(0.5f, 0.8f)   // wrist
        pts[5] = FingerPoint(0.5f, 0.6f)   // index MCP → handScale = 0.2*scaleY
        pts[8] = FingerPoint(0.5f, 0.4f)
        val g = HandGeometry.of(
            HandLandmarks(indexFingerTip = pts[8], points = pts, logicalWidth = 100, logicalHeight = 100)
        )
        assertFalse(g.is3D)
        // handScale = hypot(0, 0.2*100) = 20
        assertEquals(20f, g.handScale, 1e-3f)
        // index(8) ~ index MCP(5) 정규화 거리 = hypot(0,0.2*100)/20 = 1.0
        assertEquals(1.0f, g.normDist(8, 5), 1e-3f)
    }

    /** 3D 경로: worldPoints 있으면 is3D=true, 미터 거리 사용. */
    @Test
    fun `uses 3D when world points present`() {
        val pts = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        val wp = MutableList(21) { Landmark3(0f, 0f, 0f) }
        wp[0] = Landmark3(0f, 0f, 0f)      // wrist
        wp[5] = Landmark3(0f, 0.10f, 0f)   // index MCP → handScale = 0.10 m
        wp[8] = Landmark3(0f, 0.20f, 0.05f)
        val g = HandGeometry.of(
            HandLandmarks(indexFingerTip = pts[8], points = pts, worldPoints = wp)
        )
        assertTrue(g.is3D)
        assertEquals(0.10f, g.handScale, 1e-4f)
    }

    /** degenerate world points(전부 0) → 2D 폴백. */
    @Test
    fun `degenerate world points fall back to 2D`() {
        val pts = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        pts[0] = FingerPoint(0.5f, 0.8f)
        pts[5] = FingerPoint(0.5f, 0.6f)
        val wp = MutableList(21) { Landmark3(0f, 0f, 0f) } // 전부 0 → handScale≈0
        val g = HandGeometry.of(
            HandLandmarks(indexFingerTip = pts[8], points = pts, worldPoints = wp, logicalWidth = 100, logicalHeight = 100)
        )
        assertFalse(g.is3D)
    }

    /** straightness: 곧은 손가락 ≈ 1, 굽힌 손가락 < 0.8. */
    @Test
    fun `straightness separates extended and folded`() {
        val pts = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        // 곧은 검지 (5,6,7,8 일직선)
        pts[5] = FingerPoint(0.5f, 0.6f)
        pts[6] = FingerPoint(0.5f, 0.53f)
        pts[7] = FingerPoint(0.5f, 0.46f)
        pts[8] = FingerPoint(0.5f, 0.4f)
        // 굽힌 중지 (9..12 접힘)
        pts[9] = FingerPoint(0.6f, 0.6f)
        pts[10] = FingerPoint(0.6f, 0.5f)
        pts[11] = FingerPoint(0.6f, 0.55f)
        pts[12] = FingerPoint(0.6f, 0.6f)
        val g = HandGeometry.of(HandLandmarks(indexFingerTip = pts[8], points = pts, logicalWidth = 100, logicalHeight = 100))
        assertTrue(g.straightness(5, 6, 7, 8) > 0.9f)
        assertTrue(g.straightness(9, 10, 11, 12) < 0.8f)
    }
}
