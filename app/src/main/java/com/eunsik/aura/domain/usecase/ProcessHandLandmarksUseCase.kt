package com.eunsik.aura.domain.usecase

import com.eunsik.aura.domain.filter.LowPassFilter2D
import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.gesture.GestureStateMachine
import com.eunsik.aura.domain.gesture.MacroGestureDetector
import com.eunsik.aura.domain.gesture.MacroGestureHold
import com.eunsik.aura.domain.gesture.PinchScrollGestureDetector
import com.eunsik.aura.domain.gesture.ThumbIndexPinchTapDetector
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarkTopology
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.HandRecognitionState

data class TrackingDecision(
    val recognitionState: HandRecognitionState,
    val isFingerCurled: Boolean,
    val isClickTriggered: Boolean,
    val cursorX: Float,
    val cursorY: Float,
    /** 검지+중지 핀치 스크롤 제스처 활성 여부 (실제 스크롤 이동 중) */
    val isScrollActive: Boolean = false,
    /** 핀치 상태 여부 (이동 없어도 true — 커서 시각 변화용) */
    val isPinchActive: Boolean = false,
    /** 정규화 수평 스크롤 속도 (−1..1, 양수=오른쪽) */
    val scrollVelocityX: Float = 0f,
    /** 정규화 수직 스크롤 속도 (−1..1, 양수=아래) */
    val scrollVelocityY: Float = 0f,
    /** 이 프레임에 스크롤이 중앙 복귀로 재무장(초기화)됐는지 */
    val scrollRearmed: Boolean = false,
    /** 이 프레임의 사람이 읽을 수 있는 이벤트 메시지(디버그/안내용). 없으면 null */
    val debugEvent: String? = null,
    /** 유지 중으로 인정되는 매크로 트리거 제스처(없으면 NONE) */
    val activeTriggerGesture: MacroTriggerGesture = MacroTriggerGesture.NONE,
    /** 매크로 트리거 유지 진행도 0~1 */
    val triggerProgress: Float = 0f,
    /** 이 프레임에 매크로 트리거가 발동했는지(원샷) */
    val triggerJustFired: Boolean = false,
    /** 매크로 홀드 활성으로 일반 입력(커서/탭/스크롤 주입)을 억제해야 하는지 */
    val suppressNormalInput: Boolean = false,
    /** 손모양 디버그 문자열(showGestureDebug 시 표시). 없으면 null */
    val poseDebug: String? = null
)

/**
 * 제스처 감지 파이프라인.
 *
 * ## 제스처 역할 분리
 * - 탭(클릭)  : 엄지(4) + 검지(8) 핀치 → [ThumbIndexPinchTapDetector]
 * - 스크롤    : 검지(8) + 중지(12) 핀치 + 손 이동 → [PinchScrollGestureDetector]
 *
 * 두 제스처가 동시에 일어나면 스크롤이 우선되어 탭은 억제된다.
 */
class ProcessHandLandmarksUseCase(
    private val tapDetector: ThumbIndexPinchTapDetector = ThumbIndexPinchTapDetector(),
    // 플링 스크롤: "많이(변위)" + "빨리(속도)" 둘 다 충족해야 1회 발동.
    // 손 크기의 18% 이상 변위 + 프레임당 4% 이상 속도로 휙 던져야 스크롤된다. 천천히/작게는 무시.
    private val scrollDetector: PinchScrollGestureDetector = PinchScrollGestureDetector(
        warmupFrames = 3,
        activationThreshold = 0.18f,
        flingSpeed = 0.040f
    ),
    private val stateMachine: GestureStateMachine = GestureStateMachine(),
    private val cursorFilter: LowPassFilter2D = LowPassFilter2D(),
    private val macroDetector: MacroGestureDetector = MacroGestureDetector(),
    private val macroHold: MacroGestureHold = MacroGestureHold()
) {
    // 핀치(스크롤) 진입 시점 커서 좌표 — 스크롤 핀치 동안 고정(필터는 갱신하지 않음)
    private var frozenCursorX = 0.5f
    private var frozenCursorY = 0.5f
    private var wasScrollPinched = false
    private var lastScrollIntentMs = Long.MIN_VALUE / 2
    private var cursorInitialized = false

    fun execute(
        landmarks: HandLandmarks,
        nowMs: Long,
        armedTriggers: Set<MacroTriggerGesture> = emptySet()
    ): TrackingDecision {
        val hasFullPoints = landmarks.points.size >= HandLandmarkTopology.LANDMARK_COUNT
        val displayPoints = if (hasFullPoints) {
            landmarks.points.map { rawPointToDisplayPoint(it, landmarks.sourceRotationDegrees) }
        } else {
            emptyList()
        }

        // 손 "모양" 판정용 자세 불변 기하(프레임당 1회). worldPoints 있으면 3D, 없으면 2D 폴백.
        // 거리·곧음은 미러/회전 불변이므로 raw landmarks 기준으로 계산해 모든 디텍터가 공유한다.
        val geometry = if (hasFullPoints) HandGeometry.of(landmarks) else null

        // ── 스크롤 감지 우선 (검지+중지 핀치) ───────────────────────────────
        // 스크롤을 먼저 평가한다. 스크롤 detector는 엄지+검지가 붙은 "탭 자세"를
        // thumb-index veto로 자동 배제하므로, 진짜 탭일 때는 스크롤이 잡히지 않아 충돌이 없다.
        val scrollResult = if (hasFullPoints) {
            scrollDetector.process(displayPoints, landmarks.logicalWidth, landmarks.logicalHeight, geometry)
        } else {
            scrollDetector.reset()
            PinchScrollGestureDetector.ScrollResult(isPinched = false, isScrolling = false)
        }

        // ── 탭 감지 (엄지+검지 핀치) ─────────────────────────────────────────
        // 스크롤 핀치가 진행 중이거나(현재/직전 프레임), 스크롤 의도 직후 쿨다운 동안에는 탭을 억제한다.
        // 추가로, 검지+중지가 붙어 있으면(스크롤 의도 자세) thumb-index veto로 스크롤이 잡히지 않더라도
        // 탭을 무조건 금지하여 "스크롤 모드에서 클릭이 새는" 오작동을 강하게 차단한다.
        // 검지+중지가 붙어도, 엄지가 검지에 붙어 있으면(=클릭 자세) veto하지 않는다.
        // 많은 사용자가 엄지-검지 핀치 시 중지를 검지 옆에 붙이는데, 이때 클릭이 억제되면 안 된다.
        val indexMiddleClose = indexMiddleNormDist(landmarks) < INDEX_MIDDLE_TAP_VETO &&
            thumbIndexNormDist(landmarks) > THUMB_AWAY_FROM_INDEX
        if (scrollResult.isPinched || scrollResult.isScrolling || indexMiddleClose) {
            lastScrollIntentMs = nowMs
        }
        val suppressTap = scrollResult.isPinched || wasScrollPinched ||
            (nowMs - lastScrollIntentMs) < SCROLL_TO_TAP_COOLDOWN_MS ||
            indexMiddleClose
        val tapResult = if (hasFullPoints && !suppressTap) {
            tapDetector.process(landmarks.points, nowMs, landmarks.logicalWidth, landmarks.logicalHeight, geometry)
        } else {
            tapDetector.reset()
            ThumbIndexPinchTapDetector.PinchTapResult(
                isPinched      = false,
                isTapTriggered = false,
                cursorPoint    = landmarks.indexFingerTip
            )
        }

        // ── 커서 위치 결정 ────────────────────────────────────────────────────
        // 스크롤 핀치 중에도 커서를 고정하지 않고 손을 그대로 따라가게 한다(위치 고정 제거).
        // 미세떨림은 LowPassFilter + 정지 데드존으로 흡수하고, 탭 핀치 중에는 LERP 댐핑으로 튐을 억제한다.
        val rawCursorPoint = cursorInputPoint(displayPoints, tapResult, landmarks)
        wasScrollPinched = scrollResult.isPinched

        val heldCursor = FingerPoint(frozenCursorX, frozenCursorY)
        val rawMoveDistance = distance(rawCursorPoint, heldCursor)
        val filtered = cursorFilter.apply(rawCursorPoint)

        val finalCursor = when {
            !cursorInitialized -> filtered
            tapResult.isPinched -> FingerPoint(
                x = frozenCursorX * 0.85f + filtered.x * 0.15f,
                y = frozenCursorY * 0.85f + filtered.y * 0.15f
            )
            rawMoveDistance < STATIONARY_DEADZONE -> heldCursor
            else -> filtered
        }

        frozenCursorX = finalCursor.x
        frozenCursorY = finalCursor.y
        cursorInitialized = true
        val cursorX = finalCursor.x
        val cursorY = finalCursor.y

        val clickTriggered = tapResult.isTapTriggered &&
            !scrollResult.isPinched && !scrollResult.isScrolling && !indexMiddleClose

        // ── 매크로 손모양 감지 + 홀드 (단일 중재점) ──────────────────────────
        val rawGesture = if (hasFullPoints) {
            macroDetector.detect(landmarks.points, landmarks.logicalWidth, landmarks.logicalHeight, landmarks.worldPoints)
        } else {
            macroDetector.reset()
            MacroTriggerGesture.NONE
        }
        val poseDebug = if (hasFullPoints) "손 모양: ${macroDetector.lastDebug()}" else null

        // 스크롤 핀치 활성 중에는 매크로 홀드를 진행시키지 않는다(검지+중지 자세 공유 충돌 방지).
        // 바인딩된(armed) 트리거만 홀드 대상 — 미바인딩 손모양으로 제어가 마비되지 않게.
        val gestureForHold = if (
            !scrollResult.isPinched && !scrollResult.isScrolling &&
            armedTriggers.contains(rawGesture)
        ) {
            rawGesture
        } else {
            MacroTriggerGesture.NONE
        }
        val holdState = macroHold.update(gestureForHold, nowMs)
        val macroActive = holdState.activeGesture != MacroTriggerGesture.NONE

        // ── 시간적 상호 veto: 매크로 홀드 활성 중 tap/scroll/click 출력 억제 ──
        val effClickTriggered = clickTriggered && !macroActive
        val effScrollActive = scrollResult.isScrolling && !macroActive
        val effPinchActive = scrollResult.isPinched && !macroActive

        // ── 상태머신 전이 ─────────────────────────────────────────────────────
        val state = stateMachine.transition(
            handDetected   = landmarks.isHandDetected,
            gestureActive  = tapResult.isPinched && !macroActive,   // 엄지+검지 핀치 진행 중
            clickTriggered = effClickTriggered,
            scrollActive   = effScrollActive
        )

        // ── 디버그 이벤트 메시지 (어디로 움직여 어느 방향 스크롤됐는지 / 클릭 조건 / 초기화) ──
        val debugEvent = when {
            effScrollActive -> {
                val dir = scrollDirectionLabel(scrollResult.velocityX, scrollResult.velocityY)
                val move = movementLabel(scrollResult.dispX, scrollResult.dispY)
                "스크롤 $dir · 손 %s · 속도 %.2f".format(move, scrollResult.speed)
            }
            scrollResult.justRearmed && !macroActive -> "↺ 초기화됨 — 이제 다시 스크롤 가능"
            effClickTriggered -> "클릭! (엄지+검지 핀치 해제)"
            else -> null
        }

        return TrackingDecision(
            recognitionState = state,
            isFingerCurled   = tapResult.isPinched && !macroActive,   // CLICK_READY 시각 표시용
            isClickTriggered = effClickTriggered,
            cursorX          = cursorX,
            cursorY          = cursorY,
            isScrollActive   = effScrollActive,
            isPinchActive    = effPinchActive,
            scrollVelocityX  = if (effScrollActive) scrollResult.velocityX else 0f,
            scrollVelocityY  = if (effScrollActive) scrollResult.velocityY else 0f,
            scrollRearmed    = scrollResult.justRearmed && !macroActive,
            debugEvent       = debugEvent,
            activeTriggerGesture = holdState.activeGesture,
            triggerProgress  = holdState.progress,
            triggerJustFired = holdState.justFired,
            suppressNormalInput = macroActive,
            poseDebug        = poseDebug
        )
    }

    /** 손을 놓쳤을 때 매크로 손모양 감지/홀드 상태를 초기화한다(stale 홀드의 재출현 오발동 방지). */
    fun resetGestureState() {
        macroHold.reset()
        macroDetector.reset()
    }

    private fun scrollDirectionLabel(vx: Float, vy: Float): String = when {
        kotlin.math.abs(vy) >= kotlin.math.abs(vx) && vy < 0f -> "▲위로"
        kotlin.math.abs(vy) >= kotlin.math.abs(vx) && vy > 0f -> "▼아래로"
        vx < 0f -> "◀왼쪽으로"
        vx > 0f -> "▶오른쪽으로"
        else -> "정지"
    }

    private fun movementLabel(dispX: Float, dispY: Float): String {
        val ax = kotlin.math.abs(dispX)
        val ay = kotlin.math.abs(dispY)
        return if (ay >= ax) {
            (if (dispY < 0f) "위로 %.2f" else "아래로 %.2f").format(ay)
        } else {
            (if (dispX < 0f) "왼쪽 %.2f" else "오른쪽 %.2f").format(ax)
        }
    }

    private fun rawPointToDisplayPoint(point: FingerPoint, rotationDegrees: Int): FingerPoint {
        val displayPoint = when ((rotationDegrees % 360 + 360) % 360) {
            90 -> FingerPoint(
                x = 1f - point.y,
                y = point.x
            )
            270 -> FingerPoint(
                x = point.y,
                y = 1f - point.x
            )
            180 -> FingerPoint(
                x = 1f - point.x,
                y = 1f - point.y
            )
            else -> point
        }
        return FingerPoint(
            x = 1f - displayPoint.x,
            y = displayPoint.y
        )
    }

    private fun distance(a: FingerPoint, b: FingerPoint): Float =
        kotlin.math.hypot(a.x - b.x, a.y - b.y)

    /**
     * 검지 끝(8)과 중지 끝(12) 사이의 손 크기 정규화 거리.
     * 이 값이 작으면(두 손가락이 붙음) 스크롤 의도 자세로 보고 탭을 금지한다.
     */
    private fun indexMiddleNormDist(landmarks: HandLandmarks): Float {
        val pts = landmarks.points
        if (pts.size < HandLandmarkTopology.LANDMARK_COUNT) return Float.MAX_VALUE
        val sx = if (landmarks.logicalWidth > 0) landmarks.logicalWidth.toFloat() else 1f
        val sy = if (landmarks.logicalHeight > 0) landmarks.logicalHeight.toFloat() else 1f
        val minHand = if (landmarks.logicalWidth > 0 && landmarks.logicalHeight > 0) 10f else 0.05f
        val wrist = pts[0]
        val indexMcp = pts[5]
        val handSize = kotlin.math.hypot(
            (indexMcp.x - wrist.x) * sx,
            (indexMcp.y - wrist.y) * sy
        ).coerceAtLeast(minHand)
        val indexTip = pts[8]
        val middleTip = pts[12]
        return kotlin.math.hypot(
            (indexTip.x - middleTip.x) * sx,
            (indexTip.y - middleTip.y) * sy
        ) / handSize
    }

    /** 엄지 끝(4)과 검지 끝(8) 사이의 손 크기 정규화 거리. 작으면 "클릭(엄지+검지 핀치) 자세". */
    private fun thumbIndexNormDist(landmarks: HandLandmarks): Float {
        val pts = landmarks.points
        if (pts.size < HandLandmarkTopology.LANDMARK_COUNT) return Float.MAX_VALUE
        val sx = if (landmarks.logicalWidth > 0) landmarks.logicalWidth.toFloat() else 1f
        val sy = if (landmarks.logicalHeight > 0) landmarks.logicalHeight.toFloat() else 1f
        val minHand = if (landmarks.logicalWidth > 0 && landmarks.logicalHeight > 0) 10f else 0.05f
        val wrist = pts[0]
        val indexMcp = pts[5]
        val handSize = kotlin.math.hypot(
            (indexMcp.x - wrist.x) * sx,
            (indexMcp.y - wrist.y) * sy
        ).coerceAtLeast(minHand)
        val thumbTip = pts[4]
        val indexTip = pts[8]
        return kotlin.math.hypot(
            (thumbTip.x - indexTip.x) * sx,
            (thumbTip.y - indexTip.y) * sy
        ) / handSize
    }

    private fun cursorInputPoint(
        displayPoints: List<FingerPoint>,
        tapResult: ThumbIndexPinchTapDetector.PinchTapResult,
        landmarks: HandLandmarks
    ): FingerPoint {
        if (displayPoints.size < HandLandmarkTopology.LANDMARK_COUNT) {
            return rawPointToDisplayPoint(tapResult.cursorPoint, landmarks.sourceRotationDegrees)
        }

        val pip = displayPoints[6]
        val dip = displayPoints[7]
        val tip = displayPoints[8]
        return FingerPoint(
            x = (tip.x * 0.50f + dip.x * 0.32f + pip.x * 0.18f).coerceIn(0f, 1f),
            y = (tip.y * 0.50f + dip.y * 0.32f + pip.y * 0.18f).coerceIn(0f, 1f)
        )
    }

    private companion object {
        // 스크롤 직후 탭을 금지하여 스크롤 마무리 동작의 엄지+검지 접촉 누설을 막는다.
        // 실사용에서는 손을 되돌리고 펴는 시간이 500ms를 넘는 경우가 잦아 1.2초로 래치한다.
        const val SCROLL_TO_TAP_COOLDOWN_MS = 1200L
        const val STATIONARY_DEADZONE = 0.025f
        /**
         * 검지+중지 "끝"이 이 정규화 거리 이내로 **붙어 있을 때만** 스크롤 의도로 보고 탭을 금지.
         * 0.70은 중지가 조금만 펴져도 정상 탭까지 막아 "탭이 안 되는" 원인이었음 → 0.35로 낮춰
         * 실제로 두 손끝이 맞닿은 스크롤 자세에서만 차단한다.
         */
        const val INDEX_MIDDLE_TAP_VETO = 0.35f
        /** 엄지-검지 거리가 이보다 멀어야(=엄지가 떨어진 스크롤 자세) 검지+중지 veto를 적용 */
        const val THUMB_AWAY_FROM_INDEX = 0.5f
    }
}
