package com.eunsik.aura.domain.geometry

import kotlin.math.sqrt

/** 등방(isotropic) metric 공간의 3D 점. 3D는 미터, 2D 폴백은 (x·scaleX, y·scaleY, 0). */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun distanceTo(o: Vec3): Float {
        val dx = x - o.x
        val dy = y - o.y
        val dz = z - o.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

/** 점 p에서 세그먼트 a-b까지의 최단 거리(세그먼트 밖이면 끝점까지). */
fun pointToSegmentDistance(p: Vec3, a: Vec3, b: Vec3): Float {
    val vx = b.x - a.x
    val vy = b.y - a.y
    val vz = b.z - a.z
    val lenSq = vx * vx + vy * vy + vz * vz
    if (lenSq <= 1e-12f) return p.distanceTo(a)
    val t = (((p.x - a.x) * vx + (p.y - a.y) * vy + (p.z - a.z) * vz) / lenSq).coerceIn(0f, 1f)
    val cx = a.x + vx * t
    val cy = a.y + vy * t
    val cz = a.z + vz * t
    return p.distanceTo(Vec3(cx, cy, cz))
}

/** 두 세그먼트 a1-a2, b1-b2 사이 최단 근사 거리(끝점/투영 4쌍 min). */
fun segmentToSegmentDistance(a1: Vec3, a2: Vec3, b1: Vec3, b2: Vec3): Float = minOf(
    pointToSegmentDistance(a1, b1, b2),
    pointToSegmentDistance(a2, b1, b2),
    pointToSegmentDistance(b1, a1, a2),
    pointToSegmentDistance(b2, a1, a2)
)
