package com.eunsik.aura.data.hand

import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology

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
