package com.eunsik.aura.data.hand

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.Landmark3
import kotlin.math.cos
import kotlin.math.sin

/** 두 점 사이를 t(0‥1) 비율로 선형 보간한다. 결과는 [0,1] 범위로 클램프된다. */
internal fun lerp(a: FingerPoint, b: FingerPoint, t: Float): FingerPoint =
    FingerPoint(
        x = (a.x + (b.x - a.x) * t).coerceIn(0f, 1f),
        y = (a.y + (b.y - a.y) * t).coerceIn(0f, 1f)
    )

/**
 * 21개 손 랜드마크 포인트를 손목·검지끝·엄지끝 3개 앵커로부터 합성한다.
 *
 * @param isCurling 검지를 구부린 상태(탭 제스처 시뮬레이션)일 때 true.
 *                  true 이면 중간 관절(6,7)이 안쪽으로 굽어든다.
 */
internal fun buildSyntheticPoints(
    wrist: FingerPoint,
    indexTip: FingerPoint,
    thumbTip: FingerPoint,
    isCurling: Boolean = false
): List<FingerPoint> {
    val points = MutableList(HandLandmarkTopology.LANDMARK_COUNT) { wrist }

    points[0] = wrist
    points[1] = lerp(wrist, thumbTip, 0.35f)
    points[2] = lerp(wrist, thumbTip, 0.55f)
    points[3] = lerp(wrist, thumbTip, 0.75f)
    points[4] = thumbTip

    val indexMcp = lerp(wrist, indexTip, 0.34f)
    points[5] = indexMcp
    if (isCurling) {
        points[6] = lerp(indexMcp, indexTip, 0.25f)
        points[7] = lerp(indexMcp, indexTip, 0.55f)
    } else {
        points[6] = lerp(wrist, indexTip, 0.58f)
        points[7] = lerp(wrist, indexTip, 0.80f)
    }
    points[8] = indexTip

    listOf(9, 13, 17).forEachIndexed { finger, base ->
        val tip = FingerPoint(
            x = (indexTip.x + 0.045f * (finger + 1)).coerceIn(0f, 1f),
            y = (indexTip.y + 0.04f + 0.018f * (finger + 1)).coerceIn(0f, 1f)
        )
        points[base]     = lerp(wrist, tip, 0.34f)
        points[base + 1] = lerp(wrist, tip, 0.58f)
        points[base + 2] = lerp(wrist, tip, 0.80f)
        points[base + 3] = tip
    }
    return points
}

/**
 * 2D 합성 포인트(정면 가정)를 등방 3D world 포인트로 변환한다.
 * 정면 손은 z≈0 평면에 가깝다고 보고, 화면 중앙(0.5,0.5)을 원점으로 평행이동하며 y 부호를 맞춘다.
 * (테스트 전용: 미터 스케일은 무의미하므로 정규화된 단위를 쓴다.)
 */
internal fun worldFromFrontal2D(points2D: List<FingerPoint>): List<Landmark3> =
    points2D.map { Landmark3(x = it.x - 0.5f, y = 0.5f - it.y, z = 0f) }

/**
 * world 포인트 구름을 hand-center(평균) 기준으로 yaw(Y축)·pitch(X축) 회전한다.
 * 3D 거리는 회전 불변이므로 회전 후에도 손가락 펴짐/핀치 비율이 보존되어야 한다.
 */
internal fun rotateWorld(points: List<Landmark3>, yawRad: Float, pitchRad: Float): List<Landmark3> {
    val cx = points.map { it.x }.average().toFloat()
    val cy = points.map { it.y }.average().toFloat()
    val cz = points.map { it.z }.average().toFloat()
    val cyaw = cos(yawRad); val syaw = sin(yawRad)
    val cpit = cos(pitchRad); val spit = sin(pitchRad)
    return points.map { p ->
        var x = p.x - cx
        var y = p.y - cy
        var z = p.z - cz
        // yaw around Y
        val x1 = cyaw * x + syaw * z
        val z1 = -syaw * x + cyaw * z
        x = x1; z = z1
        // pitch around X
        val y1 = cpit * y - spit * z
        val z2 = spit * y + cpit * z
        y = y1; z = z2
        Landmark3(x + cx, y + cy, z + cz)
    }
}
