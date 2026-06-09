package com.eunsik.aura.domain.geometry

import org.junit.Assert.assertEquals
import org.junit.Test

class Vec3Test {
    @Test
    fun `distance is euclidean in 3D`() {
        val a = Vec3(0f, 0f, 0f)
        val b = Vec3(3f, 4f, 12f)
        assertEquals(13f, a.distanceTo(b), 1e-4f)
    }

    @Test
    fun `point to segment distance clamps to endpoints`() {
        val p = Vec3(0f, 5f, 0f)
        val a = Vec3(0f, 0f, 0f)
        val b = Vec3(10f, 0f, 0f)
        // 수선의 발이 세그먼트 위(원점 근처)에 있으므로 수직거리 = 5
        assertEquals(5f, pointToSegmentDistance(p, a, b), 1e-4f)
        // 세그먼트 밖으로 투영되면 가까운 끝점까지 거리
        val p2 = Vec3(-3f, 4f, 0f)
        assertEquals(5f, pointToSegmentDistance(p2, a, b), 1e-4f)
    }
}
