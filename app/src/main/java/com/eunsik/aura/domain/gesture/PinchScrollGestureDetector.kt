package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.model.FingerPoint
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 검지(8)·중지(12) 끝이 가까워진 "핀치" 상태에서 손을 **빠르고(속도) 크게(변위)** 휙 던지면
 * 그 방향으로 1회 스크롤하는 **플링(fling) 제스처**를 감지한다.
 *
 * ## 설계: 변위(많이) + 속도(빨리) 둘 다 충족해야 1회 플링
 * - 핀치 시작점을 앵커(중앙)로 고정한다.
 * - 앵커로부터 변위가 [activationThreshold] 이상(많이) **그리고** 순간 속도가 [flingSpeed] 이상(빨리)일 때만
 *   플링이 발동한다. 천천히 큰 변위, 빠른 작은 변위는 모두 무시되어 오작동이 줄어든다.
 * - 한 번 플링하면 앵커(중앙)로 복귀하기 전까지 추가 플링을 금지한다(되돌리는 동작이 역스크롤로 잡히지 않음).
 * - 손을 앵커 근처(데드존 안)로 되돌리면 재무장(초기화)되어 다음 플링을 받을 수 있고, 그 순간 [ScrollResult.justRearmed]를 알린다.
 */
class PinchScrollGestureDetector(
    /** 핀치 감지 임계값: normDist < this → 핀치 시작 (낮을수록 확실한 핀치만 감지) */
    private val pinchThreshold: Float = 0.28f,
    /** 히스테리시스 해제 임계값 */
    private val releaseThreshold: Float = 0.65f,
    /** (미사용, 호환용) */
    private val minFrameDelta: Float = 0.010f,
    /** 속도 EMA 스무딩 계수 (1=즉시 반영) */
    private val velSmoothing: Float = 0.70f,
    /** (미사용, 호환용) */
    private val velocityScale: Float = 3.5f,
    /** 핀치 후 손가락 오므림 찰나의 튐을 무시하기 위한 웜업 프레임 가드 */
    private val warmupFrames: Int = 0,
    /** 플링에 필요한 최소 변위 (손 크기 대비 비율, "많이"). */
    private val activationThreshold: Float = 0.065f,
    /** 플링에 필요한 최소 속도 (프레임당 손 크기 대비 이동량 EMA, "빨리"). */
    private val flingSpeed: Float = 0.030f
) {
    data class ScrollResult(
        /** 현재 핀치 상태인지 (움직임 없어도 true) */
        val isPinched: Boolean,
        /** 이 프레임에 플링이 발동했는지 (원샷) */
        val isScrolling: Boolean,
        /** 정규화 수평 속도: 음수=왼쪽, 양수=오른쪽 */
        val velocityX: Float = 0f,
        /** 정규화 수직 속도: 음수=위, 양수=아래 */
        val velocityY: Float = 0f,
        /** 핀치 두 손끝의 중간 좌표 (커서 표시용) */
        val midPoint: FingerPoint? = null,
        /** 이 프레임에 앵커(중앙) 복귀로 재무장(초기화)됐는지 */
        val justRearmed: Boolean = false,
        /** 앵커로부터의 변위 (디버그용) */
        val dispX: Float = 0f,
        val dispY: Float = 0f,
        /** 순간 속도 EMA (디버그용) */
        val speed: Float = 0f
    )

    private var pinched = false
    private var hasPrev = false
    private var pinchWarmupFrames = 0
    private var releaseFrameCount = 0

    // 앵커(핀치 시작점=중앙) + 속도 기반 플링 상태
    private var anchorX = 0f
    private var anchorY = 0f
    private var prevMotionX = 0f
    private var prevMotionY = 0f
    private var velocityEMA = 0f
    /** 이번 외출(중앙을 벗어난 구간)에서 이미 플링했는지 — 복귀 전까지 추가 플링 금지 */
    private var flungThisExcursion = false

    fun process(points: List<FingerPoint>, logicalWidth: Int = 0, logicalHeight: Int = 0): ScrollResult {
        if (points.size < 13) return IDLE

        val wrist     = points[WRIST]
        val indexMcp  = points[INDEX_MCP]
        val indexPip  = points[INDEX_PIP]
        val indexDip  = points[INDEX_DIP]
        val indexTip  = points[INDEX_TIP]
        val thumbIp   = points[THUMB_IP]
        val thumbTip  = points[THUMB_TIP]
        val middleTip = points[MIDDLE_TIP]
        val middleMcp = points[MIDDLE_MCP]
        val middlePip = points[MIDDLE_PIP]
        val middleDip = points[MIDDLE_DIP]

        val scaleX = if (logicalWidth > 0) logicalWidth.toFloat() else 1f
        val scaleY = if (logicalHeight > 0) logicalHeight.toFloat() else 1f
        val minHandSize = if (logicalWidth > 0 && logicalHeight > 0) 10f else 0.05f

        val dxWristMcp = (indexMcp.x - wrist.x) * scaleX
        val dyWristMcp = (indexMcp.y - wrist.y) * scaleY
        val handSize = hypot(dxWristMcp, dyWristMcp).coerceAtLeast(minHandSize)

        val geometryReliable = isFingerChainVisible(points, INDEX_MCP, INDEX_PIP, INDEX_DIP, INDEX_TIP) &&
            isFingerChainVisible(points, MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP, MIDDLE_TIP)
        if (!geometryReliable) {
            reset()
            return IDLE
        }

        // 검지 중지 펴짐 판정 (주먹 쥠 방지용)
        val dxIndex = (indexTip.x - indexMcp.x) * scaleX
        val dyIndex = (indexTip.y - indexMcp.y) * scaleY
        val indexExtension = hypot(dxIndex, dyIndex) / handSize

        val dxMiddle = (middleTip.x - middleMcp.x) * scaleX
        val dyMiddle = (middleTip.y - middleMcp.y) * scaleY
        val middleExtension = hypot(dxMiddle, dyMiddle) / handSize

        val tipNormDist = distancePx(indexTip, middleTip, scaleX, scaleY) / handSize
        val contactNormDist = minOf(
            segmentDistancePx(indexDip, indexTip, middleDip, middleTip, scaleX, scaleY),
            segmentDistancePx(indexPip, indexTip, middlePip, middleTip, scaleX, scaleY),
            pointToSegmentDistancePx(indexTip, middlePip, middleTip, scaleX, scaleY),
            pointToSegmentDistancePx(middleTip, indexPip, indexTip, scaleX, scaleY)
        ) / handSize
        val thumbIndexTipNormDist = distancePx(thumbTip, indexTip, scaleX, scaleY) / handSize
        val thumbIndexContactNormDist = minOf(
            pointToSegmentDistancePx(thumbTip, indexDip, indexTip, scaleX, scaleY),
            pointToSegmentDistancePx(indexTip, thumbIp, thumbTip, scaleX, scaleY),
            segmentDistancePx(thumbIp, thumbTip, indexDip, indexTip, scaleX, scaleY)
        ) / handSize

        val wasPinched = pinched
        val normPinchThreshold = if (wasPinched) releaseThreshold else pinchThreshold

        val isDistancePinched = tipNormDist < normPinchThreshold ||
            contactNormDist < if (wasPinched) CONTACT_RELEASE_THRESHOLD else CONTACT_ENTER_THRESHOLD
        // 펴짐 가드는 진입 시에만 체크하고 유지 시에는 면제
        val isFingersExtended = if (wasPinched) {
            indexExtension > 0.35f && middleExtension > 0.35f
        } else {
            indexExtension > 0.35f &&
                middleExtension > 0.35f &&
                isFingerChainExtended(points, INDEX_MCP, INDEX_PIP, INDEX_DIP, INDEX_TIP, scaleX, scaleY, handSize) &&
                isFingerChainExtended(points, MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP, MIDDLE_TIP, scaleX, scaleY, handSize)
        }
        val isThumbIndexTapLike = thumbIndexTipNormDist < THUMB_INDEX_VETO_THRESHOLD ||
            thumbIndexContactNormDist < THUMB_INDEX_CONTACT_VETO_THRESHOLD

        val isTargetPinched = isDistancePinched && isFingersExtended && !isThumbIndexTapLike

        // 핀치 해제 디바운스 (연속 4프레임 해제 시에만 실제 해제)
        if (wasPinched) {
            if (!isTargetPinched) {
                releaseFrameCount++
                if (releaseFrameCount >= 4) {
                    pinched = false
                    releaseFrameCount = 0
                } else {
                    pinched = true
                }
            } else {
                pinched = true
                releaseFrameCount = 0
            }
        } else {
            pinched = isTargetPinched
            releaseFrameCount = 0
        }

        val midX = (indexTip.x + middleTip.x) / 2f
        val midY = (indexTip.y + middleTip.y) / 2f
        val mid  = FingerPoint(midX, midY)
        val motionX = wrist.x * WRIST_MOTION_WEIGHT + indexMcp.x * MCP_MOTION_WEIGHT + middleMcp.x * MCP_MOTION_WEIGHT
        val motionY = wrist.y * WRIST_MOTION_WEIGHT + indexMcp.y * MCP_MOTION_WEIGHT + middleMcp.y * MCP_MOTION_WEIGHT

        if (!pinched) {
            reset()
            return IDLE
        }

        pinchWarmupFrames++

        // 핀치 시작 첫 프레임: 앵커(중앙) 설정
        if (!hasPrev) {
            anchorX = motionX
            anchorY = motionY
            prevMotionX = motionX
            prevMotionY = motionY
            hasPrev = true
            velocityEMA = 0f
            flungThisExcursion = false
            return ScrollResult(isPinched = true, isScrolling = false, midPoint = mid)
        }

        // 웜업: 핀치 형성 찰나의 "속도 노이즈"만 무시한다.
        // 앵커는 진입 시점으로 고정(재설정 금지)해 변위 누적을 보존 → 핀치하며 바로 휙 하는
        // 자연스러운 동작도 웜업 직후 즉시 플링으로 잡힌다(앵커를 재설정하면 그 움직임이 흡수돼 사라짐).
        if (pinchWarmupFrames <= warmupFrames) {
            prevMotionX = motionX
            prevMotionY = motionY
            velocityEMA = 0f
            return ScrollResult(isPinched = true, isScrolling = false, midPoint = mid)
        }

        // 속도(이번 프레임 이동량, 손 크기 정규화)
        val frameDelta = hypot((motionX - prevMotionX) * scaleX, (motionY - prevMotionY) * scaleY) / handSize
        prevMotionX = motionX
        prevMotionY = motionY
        velocityEMA = velocityEMA * (1f - velSmoothing) + frameDelta * velSmoothing

        // 앵커(중앙)로부터의 변위
        val dispX = (motionX - anchorX) * scaleX / handSize
        val dispY = (motionY - anchorY) * scaleY / handSize
        val dist = hypot(dispX, dispY)

        // 앵커(중앙) 근처로 복귀 → 재무장(초기화). 직전에 플링했었다면 이번이 재무장 전이.
        if (dist < activationThreshold) {
            val rearmed = flungThisExcursion
            flungThisExcursion = false
            return ScrollResult(
                isPinched = true,
                isScrolling = false,
                midPoint = mid,
                justRearmed = rearmed,
                dispX = dispX,
                dispY = dispY,
                speed = velocityEMA
            )
        }

        // 데드존 밖. 이미 이 외출에서 플링했으면 추가 금지(되돌리는 동작이 역스크롤로 잡히지 않게).
        if (flungThisExcursion) {
            return ScrollResult(
                isPinched = true, isScrolling = false, midPoint = mid,
                dispX = dispX, dispY = dispY, speed = velocityEMA
            )
        }

        // "빨리(속도)"가 충족돼야 플링. 천천히 큰 변위는 무시.
        if (velocityEMA < flingSpeed) {
            return ScrollResult(
                isPinched = true, isScrolling = false, midPoint = mid,
                dispX = dispX, dispY = dispY, speed = velocityEMA
            )
        }

        // 플링 발동! 변위가 큰 축의 부호로 방향 결정.
        flungThisExcursion = true
        val lockVertical = abs(dispY) >= abs(dispX)
        val axisDisp = if (lockVertical) dispY else dispX
        val sign = if (axisDisp >= 0f) 1f else -1f
        val velX = if (lockVertical) 0f else sign
        val velY = if (lockVertical) sign else 0f

        return ScrollResult(
            isPinched = true,
            isScrolling = true,
            velocityX = velX,
            velocityY = velY,
            midPoint = mid,
            dispX = dispX,
            dispY = dispY,
            speed = velocityEMA
        )
    }

    fun reset() {
        pinched = false
        hasPrev = false
        pinchWarmupFrames = 0
        releaseFrameCount = 0
        anchorX = 0f
        anchorY = 0f
        prevMotionX = 0f
        prevMotionY = 0f
        velocityEMA = 0f
        flungThisExcursion = false
    }

    private fun isFingerChainVisible(
        points: List<FingerPoint>,
        mcp: Int,
        pip: Int,
        dip: Int,
        tip: Int
    ): Boolean {
        return listOf(mcp, pip, dip, tip).all { idx ->
            val point = points[idx]
            point.x in EDGE_MARGIN..(1f - EDGE_MARGIN) &&
                point.y in EDGE_MARGIN..(1f - EDGE_MARGIN)
        }
    }

    private fun isFingerChainExtended(
        points: List<FingerPoint>,
        mcp: Int,
        pip: Int,
        dip: Int,
        tip: Int,
        scaleX: Float,
        scaleY: Float,
        handSize: Float
    ): Boolean {
        fun dist(a: FingerPoint, b: FingerPoint): Float =
            hypot((a.x - b.x) * scaleX, (a.y - b.y) * scaleY)

        val mcpPoint = points[mcp]
        val pipPoint = points[pip]
        val dipPoint = points[dip]
        val tipPoint = points[tip]
        val direct = dist(mcpPoint, tipPoint) / handSize
        val path = (dist(mcpPoint, pipPoint) + dist(pipPoint, dipPoint) + dist(dipPoint, tipPoint)) / handSize
        val foldedness = if (path <= 0f) 0f else direct / path
        return direct > 0.45f && foldedness > 0.72f
    }

    private fun distancePx(a: FingerPoint, b: FingerPoint, scaleX: Float, scaleY: Float): Float =
        hypot((a.x - b.x) * scaleX, (a.y - b.y) * scaleY)

    private fun pointToSegmentDistancePx(
        point: FingerPoint,
        segA: FingerPoint,
        segB: FingerPoint,
        scaleX: Float,
        scaleY: Float
    ): Float {
        val px = point.x * scaleX
        val py = point.y * scaleY
        val ax = segA.x * scaleX
        val ay = segA.y * scaleY
        val bx = segB.x * scaleX
        val by = segB.y * scaleY
        val vx = bx - ax
        val vy = by - ay
        val lenSq = vx * vx + vy * vy
        if (lenSq <= 0.0001f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * vx + (py - ay) * vy) / lenSq).coerceIn(0f, 1f)
        val cx = ax + vx * t
        val cy = ay + vy * t
        return hypot(px - cx, py - cy)
    }

    private fun segmentDistancePx(
        a1: FingerPoint,
        a2: FingerPoint,
        b1: FingerPoint,
        b2: FingerPoint,
        scaleX: Float,
        scaleY: Float
    ): Float = minOf(
        pointToSegmentDistancePx(a1, b1, b2, scaleX, scaleY),
        pointToSegmentDistancePx(a2, b1, b2, scaleX, scaleY),
        pointToSegmentDistancePx(b1, a1, a2, scaleX, scaleY),
        pointToSegmentDistancePx(b2, a1, a2, scaleX, scaleY)
    )

    private companion object {
        val IDLE = ScrollResult(isPinched = false, isScrolling = false)

        const val WRIST      = 0
        const val THUMB_IP   = 3
        const val THUMB_TIP  = 4
        const val INDEX_MCP  = 5
        const val INDEX_PIP  = 6
        const val INDEX_DIP  = 7
        const val INDEX_TIP  = 8
        const val MIDDLE_MCP = 9
        const val MIDDLE_PIP = 10
        const val MIDDLE_DIP = 11
        const val MIDDLE_TIP = 12
        const val EDGE_MARGIN = 0.04f
        const val THUMB_INDEX_VETO_THRESHOLD = 0.48f
        const val THUMB_INDEX_CONTACT_VETO_THRESHOLD = 0.30f
        const val CONTACT_ENTER_THRESHOLD = 0.20f
        const val CONTACT_RELEASE_THRESHOLD = 0.30f
        const val WRIST_MOTION_WEIGHT = 0.40f
        const val MCP_MOTION_WEIGHT = 0.30f
    }
}
