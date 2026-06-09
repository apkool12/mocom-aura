package com.eunsik.aura.domain.geometry

import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.Landmark3

/**
 * 한 프레임의 손 "모양" 기하를 등방 metric 공간에서 1회 계산한다.
 *
 * - worldPoints(3D, 미터)가 있으면 3D → 손 회전·앞뒤 기울임에 불변.
 * - 없으면 2D 폴백: (x·scaleX, y·scaleY, 0). 기존 디텍터 수식과 수치적으로 동일.
 *
 * 주의: 손의 "화면 이동"(스크롤 플링)·커서 위치는 여기서 다루지 않는다(2D 별도).
 */
class HandGeometry private constructor(
    private val pts: List<Vec3>,
    val is3D: Boolean,
    val handScale: Float
) {
    /** 랜드마크 i,j 사이의 handScale 정규화 거리. */
    fun normDist(i: Int, j: Int): Float = pts[i].distanceTo(pts[j]) / handScale

    /** 점 i에서 세그먼트 a-b까지의 handScale 정규화 최단 거리. */
    fun normPointToSegment(i: Int, a: Int, b: Int): Float =
        pointToSegmentDistance(pts[i], pts[a], pts[b]) / handScale

    /** 세그먼트 a1a2-b1b2 사이 handScale 정규화 최단 거리. */
    fun normSegmentToSegment(a1: Int, a2: Int, b1: Int, b2: Int): Float =
        segmentToSegmentDistance(pts[a1], pts[a2], pts[b1], pts[b2]) / handScale

    /** 손가락 곧음 = 현(mcp↔tip) / 호(mcp-pip-dip-tip 경로). 스케일·자세 불변(0..1). */
    fun straightness(mcp: Int, pip: Int, dip: Int, tip: Int): Float {
        val chord = pts[mcp].distanceTo(pts[tip])
        val arc = pts[mcp].distanceTo(pts[pip]) +
            pts[pip].distanceTo(pts[dip]) +
            pts[dip].distanceTo(pts[tip])
        return if (arc > 1e-6f) (chord / arc).coerceIn(0f, 1f) else 0f
    }

    /** mcp↔tip 직선 길이 / handScale (손가락 펴짐 정도). */
    fun extension(mcp: Int, tip: Int): Float = pts[mcp].distanceTo(pts[tip]) / handScale

    companion object {
        private const val WRIST = 0
        private const val INDEX_MCP = 5

        fun of(landmarks: HandLandmarks): HandGeometry {
            val world = landmarks.worldPoints
            if (world.size >= HandLandmarkTopology.LANDMARK_COUNT && worldUsable(world)) {
                val v = ArrayList<Vec3>(world.size)
                for (p in world) v.add(Vec3(p.x, p.y, p.z))
                val scale = v[WRIST].distanceTo(v[INDEX_MCP])
                if (scale > 1e-5f) return HandGeometry(v, is3D = true, handScale = scale)
            }
            // 2D 폴백: 기존 px-aspect 거리와 동일하도록 (x·scaleX, y·scaleY, 0).
            val sx = if (landmarks.logicalWidth > 0) landmarks.logicalWidth.toFloat() else 1f
            val sy = if (landmarks.logicalHeight > 0) landmarks.logicalHeight.toFloat() else 1f
            val minHand = if (landmarks.logicalWidth > 0 && landmarks.logicalHeight > 0) 10f else 0.05f
            val v = ArrayList<Vec3>(landmarks.points.size)
            for (p in landmarks.points) v.add(Vec3(p.x * sx, p.y * sy, 0f))
            val scale = if (v.size > INDEX_MCP) {
                v[WRIST].distanceTo(v[INDEX_MCP]).coerceAtLeast(minHand)
            } else {
                minHand
            }
            return HandGeometry(v, is3D = false, handScale = scale)
        }

        private fun worldUsable(world: List<Landmark3>): Boolean {
            // NaN/전부 0(=degenerate) 방어.
            var nonZero = false
            for (p in world) {
                if (p.x.isNaN() || p.y.isNaN() || p.z.isNaN()) return false
                if (p.x != 0f || p.y != 0f || p.z != 0f) nonZero = true
            }
            return nonZero
        }
    }
}
