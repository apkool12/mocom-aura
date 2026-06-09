# 자세 불변 제스처 인식 + V↔스크롤 분리 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 손의 회전·앞뒤 기울임·화면 위치와 무관하게 제스처를 인식하고(2D 투영 의존 제거), V 매크로와 검지+중지 스크롤을 절대 겹치지 않게 분리한다.

**Architecture:** MediaPipe `worldLandmarks()`(3D 미터, hand-center 원점)를 새로 파싱한다. 제스처 *손 모양 판정*은 등방 3D metric 공간에서 계산하는 공유 `HandGeometry`로 통일하고(worldPoints 없으면 2D 폴백 — 기존 수식과 수치적으로 동일), *손의 화면 이동*(스크롤 플링)과 *커서 위치*는 기존대로 2D를 쓴다. 매크로 감지를 `ProcessHandLandmarksUseCase`로 흡수해 모든 제스처 중재를 한 곳에서 한다.

**Tech Stack:** Kotlin, MediaPipe tasks-vision 0.10.26.1, JUnit4, Gradle. 도메인 레이어는 Android 임포트 없음.

---

## File Structure

| 파일 | 책임 | 작업 |
|------|------|------|
| `domain/model/HandLandmarks.kt` | 랜드마크 데이터 + `Landmark3` | Modify |
| `domain/geometry/Vec3.kt` | 3D 벡터 + 거리/세그먼트 헬퍼 | Create |
| `domain/geometry/HandGeometry.kt` | 프레임당 1회 손모양 기하(3D/2D 통일) | Create |
| `data/hand/MediaPipeHandLandmarkSource.kt` | worldLandmarks 파싱 | Modify |
| `data/hand/SyntheticHandLandmarks.kt` | 3D world 포즈 + yaw/pitch 회전 헬퍼 | Modify |
| `domain/gesture/ThumbIndexPinchTapDetector.kt` | 탭 핀치 판정 → HandGeometry | Modify |
| `domain/gesture/PinchScrollGestureDetector.kt` | 스크롤 핀치-포즈 → HandGeometry (이동은 2D 유지) | Modify |
| `domain/gesture/MacroGestureDetector.kt` | 손모양 + V 손끝간격 조건 → HandGeometry | Modify |
| `domain/usecase/ProcessHandLandmarksUseCase.kt` | 매크로 흡수 + 중재 + TrackingDecision 확장 | Modify |
| `domain/airtouch/AirTouchEngine.kt` | `process(..., armedTriggers)` 전달 | Modify |
| `ui/viewmodel/AuraViewModel.kt` | 중복 매크로 감지 삭제, decision 소비 | Modify |
| `service/AuraOverlayService.kt` | 중복 매크로 감지 삭제, decision 소비 | Modify |
| `test/.../HandGeometryTest.kt` | 3D/2D 기하 단위테스트 | Create |
| `test/.../OrientationSweepTest.kt` | yaw/pitch 스윕 분류 테스트 | Create |
| `test/.../ProcessHandLandmarksUseCaseTest.kt` | 교차 오발동 + 매크로 중재 테스트 추가 | Modify |
| `docs/TROUBLESHOOTING.md` | P0 인식 정확도 항목 | Modify |

---

## Task 1: 3D 데이터 모델 (`Landmark3` + `worldPoints`)

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/domain/model/HandLandmarks.kt`

- [ ] **Step 1: `Landmark3` 추가 및 `worldPoints` 필드 추가**

`HandLandmarks.kt`에서 `data class FingerPoint(...)` 바로 아래에 추가:

```kotlin
/** MediaPipe world landmark: hand-center 원점, 미터 단위 3D 좌표. 자세 불변 기하 계산용. */
data class Landmark3(
    val x: Float,
    val y: Float,
    val z: Float
)
```

그리고 `HandLandmarks` 데이터 클래스에 필드 추가(기존 필드 유지, `points` 다음 줄):

```kotlin
data class HandLandmarks(
    val indexFingerTip: FingerPoint,
    /** MediaPipe 21-point hand landmark order. Empty when a fallback source cannot provide joints. */
    val points: List<FingerPoint> = emptyList(),
    /** MediaPipe world landmarks (3D, 미터). 비어 있으면 2D 폴백. */
    val worldPoints: List<Landmark3> = emptyList(),
    val sourceRotationDegrees: Int = 0,
    val isHandDetected: Boolean = true,
    val logicalWidth: Int = 0,
    val logicalHeight: Int = 0
)
```

- [ ] **Step 2: 컴파일 확인**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (기존 호출부는 `worldPoints` 기본값으로 무영향)

- [ ] **Step 3: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/model/HandLandmarks.kt
git commit -m "feat: add Landmark3 and worldPoints to HandLandmarks"
```

---

## Task 2: `Vec3` 기하 헬퍼

**Files:**
- Create: `app/src/main/java/com/eunsik/aura/domain/geometry/Vec3.kt`
- Test: `app/src/test/java/com/eunsik/aura/domain/geometry/Vec3Test.kt`

- [ ] **Step 1: 실패 테스트 작성**

`Vec3Test.kt`:

```kotlin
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
```

- [ ] **Step 2: 실패 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.geometry.Vec3Test"`
Expected: FAIL — `Vec3` / `pointToSegmentDistance` unresolved

- [ ] **Step 3: 구현**

`Vec3.kt`:

```kotlin
package com.eunsik.aura.domain.geometry

import kotlin.math.sqrt

/** 등방(isotropic) metric 공간의 3D 점. 3D는 미터, 2D 폴백은 (x·scaleX, y·scaleY, 0). */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun distanceTo(o: Vec3): Float {
        val dx = x - o.x; val dy = y - o.y; val dz = z - o.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

/** 점 p에서 세그먼트 a-b까지의 최단 거리(세그먼트 밖이면 끝점까지). */
fun pointToSegmentDistance(p: Vec3, a: Vec3, b: Vec3): Float {
    val vx = b.x - a.x; val vy = b.y - a.y; val vz = b.z - a.z
    val lenSq = vx * vx + vy * vy + vz * vz
    if (lenSq <= 1e-12f) return p.distanceTo(a)
    val t = (((p.x - a.x) * vx + (p.y - a.y) * vy + (p.z - a.z) * vz) / lenSq).coerceIn(0f, 1f)
    val cx = a.x + vx * t; val cy = a.y + vy * t; val cz = a.z + vz * t
    return p.distanceTo(Vec3(cx, cy, cz))
}

/** 두 세그먼트 a1-a2, b1-b2 사이 최단 근사 거리(끝점/투영 4쌍 min). */
fun segmentToSegmentDistance(a1: Vec3, a2: Vec3, b1: Vec3, b2: Vec3): Float = minOf(
    pointToSegmentDistance(a1, b1, b2),
    pointToSegmentDistance(a2, b1, b2),
    pointToSegmentDistance(b1, a1, a2),
    pointToSegmentDistance(b2, a1, a2)
)
```

- [ ] **Step 4: 통과 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.geometry.Vec3Test"`
Expected: PASS

- [ ] **Step 5: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/geometry/Vec3.kt app/src/test/java/com/eunsik/aura/domain/geometry/Vec3Test.kt
git commit -m "feat: add Vec3 isotropic geometry helpers"
```

---

## Task 3: `HandGeometry` — 프레임당 1회 손모양 기하

`HandGeometry`는 손 모양 판정에 필요한 정규화 기하를 한 번만 계산한다. 입력에 `worldPoints`가 21개 있으면 3D(미터, 등방), 없으면 2D 폴백(`x·scaleX, y·scaleY, 0`)을 쓴다. 2D 폴백은 기존 디텍터 수식과 수치적으로 동일하다.

**Files:**
- Create: `app/src/main/java/com/eunsik/aura/domain/geometry/HandGeometry.kt`
- Test: `app/src/test/java/com/eunsik/aura/domain/geometry/HandGeometryTest.kt`

- [ ] **Step 1: 실패 테스트 작성**

`HandGeometryTest.kt`:

```kotlin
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
```

- [ ] **Step 2: 실패 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.geometry.HandGeometryTest"`
Expected: FAIL — `HandGeometry` unresolved

- [ ] **Step 3: 구현**

`HandGeometry.kt`:

```kotlin
package com.eunsik.aura.domain.geometry

import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.HandLandmarkTopology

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

    /** foldedness = 현/호. straightness와 동일 의미(가독용 별칭). */
    fun foldedness(mcp: Int, pip: Int, dip: Int, tip: Int): Float = straightness(mcp, pip, dip, tip)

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
            val scale = if (v.size > INDEX_MCP) v[WRIST].distanceTo(v[INDEX_MCP]).coerceAtLeast(minHand) else minHand
            return HandGeometry(v, is3D = false, handScale = scale)
        }

        private fun worldUsable(world: List<com.eunsik.aura.domain.model.Landmark3>): Boolean {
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
```

- [ ] **Step 4: 통과 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.geometry.HandGeometryTest"`
Expected: PASS

- [ ] **Step 5: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/geometry/HandGeometry.kt app/src/test/java/com/eunsik/aura/domain/geometry/HandGeometryTest.kt
git commit -m "feat: add HandGeometry (3D-first pose geometry with 2D fallback)"
```

---

## Task 4: MediaPipe worldLandmarks 파싱

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt` (`parseResult`, import)

- [ ] **Step 1: import 추가**

상단 import 블록에 추가:

```kotlin
import com.eunsik.aura.domain.model.Landmark3
```

- [ ] **Step 2: `parseResult`에서 worldLandmarks 파싱**

`parseResult` 함수(현재 218–235행)를 다음으로 교체:

```kotlin
    private fun parseResult(result: HandLandmarkerResult, rotationDegrees: Int): HandLandmarks? {
        val firstHand = result.landmarks().firstOrNull() ?: return null
        if (firstHand.size < HandLandmarkTopology.LANDMARK_COUNT) return null
        val points = ArrayList<FingerPoint>(HandLandmarkTopology.LANDMARK_COUNT)
        for (i in 0 until HandLandmarkTopology.LANDMARK_COUNT) {
            val p = firstHand[i]
            val x = if (mirrorHorizontal) 1f - p.x() else p.x()
            points.add(FingerPoint(x.coerceIn(0f, 1f), p.y().coerceIn(0f, 1f)))
        }
        // world landmarks(미터, hand-center 원점)는 자세 불변 기하용. 미러/회전 보정 불필요(거리는 미러 불변).
        val world = result.worldLandmarks().firstOrNull()
        val worldPoints = if (world != null && world.size >= HandLandmarkTopology.LANDMARK_COUNT) {
            ArrayList<Landmark3>(HandLandmarkTopology.LANDMARK_COUNT).apply {
                for (i in 0 until HandLandmarkTopology.LANDMARK_COUNT) {
                    val p = world[i]
                    add(Landmark3(p.x(), p.y(), p.z()))
                }
            }
        } else {
            emptyList()
        }
        return HandLandmarks(
            indexFingerTip = points[8],
            points = points,
            worldPoints = worldPoints,
            sourceRotationDegrees = rotationDegrees,
            isHandDetected = true,
            logicalWidth = pendingLogicalWidth,
            logicalHeight = pendingLogicalHeight
        )
    }
```

- [ ] **Step 3: 컴파일 확인**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt
git commit -m "feat: parse MediaPipe world landmarks into HandLandmarks"
```

---

## Task 5: 합성 3D 포즈 + yaw/pitch 회전 (테스트 인프라)

자세 스윕 테스트를 위해 2D 합성 손에 대응하는 3D world 포즈를 생성하고, yaw(좌우 회전)·pitch(앞뒤 기울임) 회전 행렬을 적용하는 헬퍼를 만든다. 3D 거리는 회전 불변이므로, 회전된 포즈로도 분류가 동일해야 한다.

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/data/hand/SyntheticHandLandmarks.kt`

- [ ] **Step 1: 3D 합성 + 회전 헬퍼 추가**

`SyntheticHandLandmarks.kt` 끝에 추가:

```kotlin
import com.eunsik.aura.domain.model.Landmark3
import kotlin.math.cos
import kotlin.math.sin

/**
 * 2D 합성 포인트(정면 가정)를 등방 3D world 포인트로 변환한다.
 * 정면 손은 z≈0 평면에 가깝다고 보고, 화면 중앙(0.5,0.5)을 원점으로 평행이동 후 부호를 맞춘다.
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
        var x = p.x - cx; var y = p.y - cy; var z = p.z - cz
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
```

- [ ] **Step 2: 컴파일 확인**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/data/hand/SyntheticHandLandmarks.kt
git commit -m "test: add 3D world synthetic pose and yaw/pitch rotation helpers"
```

---

## Task 6: `ThumbIndexPinchTapDetector` → HandGeometry

탭의 *핀치 판정*을 HandGeometry(3D 우선)로 옮긴다. 커서 좌표는 기존대로 2D `indexTip` 유지. 2D 폴백 경로는 수치 동일 → 기존 탭 테스트 무회귀.

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/domain/gesture/ThumbIndexPinchTapDetector.kt`
- Test: 기존 `ProcessHandLandmarksUseCaseTest` 의 탭 테스트로 회귀 검증.

- [ ] **Step 1: `process` 시그니처에 geometry 주입**

`process`가 `HandGeometry`를 받도록 오버로드를 추가한다(기존 시그니처는 내부에서 geometry 생성해 위임 → 호출부 무변경 보장).

`import` 추가:

```kotlin
import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.model.HandLandmarks
```

기존 `process(points, nowMs, logicalWidth, logicalHeight)` 본문 상단의 거리 계산부(59–72행, `scaleX`~`contactNormDist`)를 HandGeometry 호출로 교체. 구체적으로 다음 블록:

```kotlin
        val scaleX = if (logicalWidth > 0) logicalWidth.toFloat() else 1f
        val scaleY = if (logicalHeight > 0) logicalHeight.toFloat() else 1f
        val minHandSize = if (logicalWidth > 0 && logicalHeight > 0) 10f else 0.05f

        val dxWristMcp = (indexMcp.x - wrist.x) * scaleX
        val dyWristMcp = (indexMcp.y - wrist.y) * scaleY
        val handSize = hypot(dxWristMcp, dyWristMcp).coerceAtLeast(minHandSize)

        val tipNormDist = distancePx(thumbTip, indexTip, scaleX, scaleY) / handSize
        val contactNormDist = minOf(
            pointToSegmentDistancePx(thumbTip, indexDip, indexTip, scaleX, scaleY),
            pointToSegmentDistancePx(indexTip, thumbIp, thumbTip, scaleX, scaleY),
            segmentDistancePx(thumbIp, thumbTip, indexDip, indexTip, scaleX, scaleY)
        ) / handSize
```

를 다음으로 교체:

```kotlin
        val g = geometry ?: HandGeometry.of(
            HandLandmarks(indexFingerTip = indexTip, points = points, logicalWidth = logicalWidth, logicalHeight = logicalHeight)
        )
        val tipNormDist = g.normDist(THUMB_TIP, INDEX_TIP)
        val contactNormDist = minOf(
            g.normPointToSegment(THUMB_TIP, INDEX_DIP, INDEX_TIP),
            g.normPointToSegment(INDEX_TIP, THUMB_IP, THUMB_TIP),
            g.normSegmentToSegment(THUMB_IP, THUMB_TIP, INDEX_DIP, INDEX_TIP)
        )
```

`process` 시그니처를 다음으로 변경(파라미터 `geometry` 추가, 기본 null):

```kotlin
    fun process(
        points: List<FingerPoint>,
        nowMs: Long,
        logicalWidth: Int = 0,
        logicalHeight: Int = 0,
        geometry: HandGeometry? = null
    ): PinchTapResult {
```

랜드마크 인덱스 상수를 companion에 추가:

```kotlin
        const val WRIST = 0
        const val THUMB_IP = 3
        const val THUMB_TIP = 4
        const val INDEX_MCP = 5
        const val INDEX_DIP = 7
        const val INDEX_TIP = 8
```

`wrist`, `indexMcp`, `indexDip`, `thumbTip`, `thumbIp`, `indexTip` 지역변수는 `isPointUsable(thumbTip)`/커서 좌표용으로 계속 필요하므로 유지한다. 더 이상 쓰이지 않는 private 헬퍼(`distancePx`, `pointToSegmentDistancePx`, `segmentDistancePx`)와 `import kotlin.math.hypot`는 제거한다.

- [ ] **Step 2: 회귀 테스트 실행**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCaseTest"`
Expected: PASS (탭 관련 테스트 전부 — 2D 폴백 수치 동일)

- [ ] **Step 3: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/gesture/ThumbIndexPinchTapDetector.kt
git commit -m "refactor: tap detector uses HandGeometry for pinch geometry"
```

---

## Task 7: `PinchScrollGestureDetector` → HandGeometry (이동은 2D 유지)

스크롤의 *핀치-포즈 판정*(핀치 거리/접촉/펴짐/veto)을 HandGeometry로 옮긴다. **손의 화면 이동(앵커·속도·변위·플링)은 2D `points` 그대로 유지** — 사용자의 "휙 던지기"는 화면 좌표 이동이기 때문. 또한 화면 위치 의존 `isFingerChainVisible` 엣지-마진 거부를 완화해 중앙 이탈에서도 동작하게 한다.

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/domain/gesture/PinchScrollGestureDetector.kt`

- [ ] **Step 1: import + 시그니처**

import 추가:

```kotlin
import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.model.HandLandmarks
```

`process` 시그니처에 `geometry` 추가:

```kotlin
    fun process(
        points: List<FingerPoint>,
        logicalWidth: Int = 0,
        logicalHeight: Int = 0,
        geometry: HandGeometry? = null
    ): ScrollResult {
```

- [ ] **Step 2: 포즈 기하를 HandGeometry로 교체**

함수 상단에서 `geometry` 확보 후, 포즈 관련 정규화 계산(현재 85–121행의 `scaleX`~`thumbIndexContactNormDist`)을 HandGeometry 호출로 교체. 단 **`motionX/motionY` 및 앵커/속도 계산에 쓰는 2D 좌표는 그대로 둔다.**

`if (points.size < 13) return IDLE` 직후에 추가:

```kotlin
        val g = geometry ?: HandGeometry.of(
            HandLandmarks(indexFingerTip = points[INDEX_TIP], points = points, logicalWidth = logicalWidth, logicalHeight = logicalHeight)
        )
```

다음 블록(85–121행, `scaleX`부터 `thumbIndexContactNormDist`까지)을:

```kotlin
        val scaleX = ...
        ...
        val thumbIndexContactNormDist = minOf(...) / handSize
```

아래로 교체:

```kotlin
        val geometryReliable = g.straightness(INDEX_MCP, INDEX_PIP, INDEX_DIP, INDEX_TIP) > 0f &&
            g.straightness(MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP, MIDDLE_TIP) > 0f
        if (!geometryReliable) {
            reset()
            return IDLE
        }

        val indexExtension = g.extension(INDEX_MCP, INDEX_TIP)
        val middleExtension = g.extension(MIDDLE_MCP, MIDDLE_TIP)

        val tipNormDist = g.normDist(INDEX_TIP, MIDDLE_TIP)
        val contactNormDist = minOf(
            g.normSegmentToSegment(INDEX_DIP, INDEX_TIP, MIDDLE_DIP, MIDDLE_TIP),
            g.normSegmentToSegment(INDEX_PIP, INDEX_TIP, MIDDLE_PIP, MIDDLE_TIP),
            g.normPointToSegment(INDEX_TIP, MIDDLE_PIP, MIDDLE_TIP),
            g.normPointToSegment(MIDDLE_TIP, INDEX_PIP, INDEX_TIP)
        )
        val thumbIndexTipNormDist = g.normDist(THUMB_TIP, INDEX_TIP)
        val thumbIndexContactNormDist = minOf(
            g.normPointToSegment(THUMB_TIP, INDEX_DIP, INDEX_TIP),
            g.normPointToSegment(INDEX_TIP, THUMB_IP, THUMB_TIP),
            g.normSegmentToSegment(THUMB_IP, THUMB_TIP, INDEX_DIP, INDEX_TIP)
        )
```

`isFingerChainExtended(...)` 호출 두 개를 HandGeometry 기반으로 교체:

```kotlin
        val isFingersExtended = if (wasPinched) {
            indexExtension > 0.35f && middleExtension > 0.35f
        } else {
            indexExtension > 0.35f &&
                middleExtension > 0.35f &&
                g.straightness(INDEX_MCP, INDEX_PIP, INDEX_DIP, INDEX_TIP) > 0.72f &&
                g.straightness(MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP, MIDDLE_TIP) > 0.72f
        }
```

`motionX/motionY`(현재 164–165행)와 그 이후 앵커/속도/변위/플링 로직은 **변경하지 않는다**(2D `wrist`, `indexMcp`, `middleMcp` 사용). 단, 그 직전의 `val scaleX`/`scaleY`/`handSize`가 motion 정규화에 쓰이므로 motion용 2D handSize를 별도로 보존한다. `motion` 계산 직전에 추가:

```kotlin
        // 화면 이동(플링) 정규화는 2D 화면 좌표 기준 — 손의 실제 화면 이동량이 스크롤 의도이기 때문.
        val mScaleX = if (logicalWidth > 0) logicalWidth.toFloat() else 1f
        val mScaleY = if (logicalHeight > 0) logicalHeight.toFloat() else 1f
        val mMinHand = if (logicalWidth > 0 && logicalHeight > 0) 10f else 0.05f
        val handSize = hypot((indexMcp.x - wrist.x) * mScaleX, (indexMcp.y - wrist.y) * mScaleY).coerceAtLeast(mMinHand)
```

이후 `frameDelta`, `dispX`, `dispY`에서 쓰는 `scaleX`, `scaleY`, `handSize`를 각각 `mScaleX`, `mScaleY`, `handSize`(위에서 재정의)로 맞춘다. 더 이상 쓰이지 않는 `isFingerChainVisible`/`isFingerChainExtended`/`distancePx`/`pointToSegmentDistancePx`/`segmentDistancePx` private 헬퍼와 `EDGE_MARGIN` 상수는 제거한다(엣지-마진 거부 완화 = 중앙 이탈 대응).

- [ ] **Step 3: 회귀 테스트 실행**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCaseTest"`
Expected: PASS (스크롤 억제/쿨다운 테스트 — 2D 폴백 수치 동일)

> 만약 `isFingerChainVisible` 제거로 `makeHand`의 스크롤 핀치가 더 쉽게 잡혀 테스트가 흔들리면, 스크롤 핀치 자체는 의도된 것이므로 테스트 기대는 유지되어야 한다. 실패 시 `geometryReliable` 조건만으로 충분한지 점검.

- [ ] **Step 4: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/gesture/PinchScrollGestureDetector.kt
git commit -m "refactor: scroll pose uses HandGeometry; keep 2D motion; relax edge veto"
```

---

## Task 8: `MacroGestureDetector` → HandGeometry + V 손끝간격 조건

손모양 곧음 계산을 HandGeometry(3D)로 옮겨 자세 불변으로 만들고, V_SIGN에 **검지·중지 손끝 간격 조건**을 추가해 스크롤 핀치 자세(손끝 근접)가 V로 새지 않게 한다.

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/domain/gesture/MacroGestureDetector.kt`
- Test: `app/src/test/java/com/eunsik/aura/domain/gesture/MacroGestureDetectorTest.kt` (신규)

- [ ] **Step 1: 실패 테스트 작성**

`MacroGestureDetectorTest.kt`:

```kotlin
package com.eunsik.aura.domain.gesture

import com.eunsik.aura.domain.macro.MacroTriggerGesture
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import org.junit.Assert.assertEquals
import org.junit.Test

class MacroGestureDetectorTest {

    private fun spreadVHand(): HandLandmarks {
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)              // wrist
        p[5] = FingerPoint(0.45f, 0.62f)             // index mcp
        p[6] = FingerPoint(0.43f, 0.5f); p[7] = FingerPoint(0.41f, 0.4f); p[8] = FingerPoint(0.39f, 0.30f) // index 곧음
        p[9] = FingerPoint(0.55f, 0.62f)             // middle mcp
        p[10] = FingerPoint(0.58f, 0.5f); p[11] = FingerPoint(0.60f, 0.4f); p[12] = FingerPoint(0.62f, 0.30f) // middle 곧음, 검지와 벌어짐
        // 약지/소지 접힘
        p[13] = FingerPoint(0.6f, 0.62f); p[14] = FingerPoint(0.6f, 0.56f); p[15] = FingerPoint(0.6f, 0.6f); p[16] = FingerPoint(0.6f, 0.63f)
        p[17] = FingerPoint(0.66f, 0.62f); p[18] = FingerPoint(0.66f, 0.57f); p[19] = FingerPoint(0.66f, 0.6f); p[20] = FingerPoint(0.66f, 0.63f)
        return HandLandmarks(indexFingerTip = p[8], points = p, logicalWidth = 100, logicalHeight = 100)
    }

    private fun pinchScrollPoseHand(): HandLandmarks {
        // 검지·중지 곧지만 손끝이 거의 붙은 스크롤 자세 → V 로 잡히면 안 됨
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)
        p[5] = FingerPoint(0.48f, 0.62f); p[6] = FingerPoint(0.49f, 0.5f); p[7] = FingerPoint(0.495f, 0.4f); p[8] = FingerPoint(0.5f, 0.30f)
        p[9] = FingerPoint(0.52f, 0.62f); p[10] = FingerPoint(0.515f, 0.5f); p[11] = FingerPoint(0.508f, 0.4f); p[12] = FingerPoint(0.505f, 0.305f)
        p[13] = FingerPoint(0.6f, 0.62f); p[16] = FingerPoint(0.6f, 0.63f)
        p[17] = FingerPoint(0.66f, 0.62f); p[20] = FingerPoint(0.66f, 0.63f)
        return HandLandmarks(indexFingerTip = p[8], points = p, logicalWidth = 100, logicalHeight = 100)
    }

    @Test
    fun `spread V is detected`() {
        val d = MacroGestureDetector()
        val h = spreadVHand()
        // EMA 안정화 위해 수 프레임
        repeat(4) { d.detect(h.points, h.worldPoints, h.logicalWidth, h.logicalHeight) }
        assertEquals(MacroTriggerGesture.V_SIGN, d.detect(h.points, h.worldPoints, h.logicalWidth, h.logicalHeight))
    }

    @Test
    fun `near-together index-middle (scroll pose) is NOT a V`() {
        val d = MacroGestureDetector()
        val h = pinchScrollPoseHand()
        repeat(4) { d.detect(h.points, h.worldPoints, h.logicalWidth, h.logicalHeight) }
        assertEquals(MacroTriggerGesture.NONE, d.detect(h.points, h.worldPoints, h.logicalWidth, h.logicalHeight))
    }
}
```

- [ ] **Step 2: 실패 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.gesture.MacroGestureDetectorTest"`
Expected: FAIL — `detect`가 `worldPoints` 인자를 받지 않음 / V 손끝간격 미구현

- [ ] **Step 3: 구현**

`MacroGestureDetector.kt`에서:

import 추가:

```kotlin
import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.model.HandLandmarks
import com.eunsik.aura.domain.model.Landmark3
```

`detect` 시그니처에 `worldPoints` 추가하고 HandGeometry 사용:

```kotlin
    fun detect(
        points: List<FingerPoint>,
        worldPoints: List<Landmark3> = emptyList(),
        logicalWidth: Int = 0,
        logicalHeight: Int = 0
    ): MacroTriggerGesture {
        if (points.size < 21) {
            debug = "손 인식 대기"
            return MacroTriggerGesture.NONE
        }

        val g = HandGeometry.of(
            HandLandmarks(
                indexFingerTip = points[8],
                points = points,
                worldPoints = worldPoints,
                logicalWidth = logicalWidth,
                logicalHeight = logicalHeight
            )
        )

        val thumb  = g.straightness(1, 2, 3, 4)
        val index  = g.straightness(5, 6, 7, 8)
        val middle = g.straightness(9, 10, 11, 12)
        val ring   = g.straightness(13, 14, 15, 16)
        val pinky  = g.straightness(17, 18, 19, 20)
```

(이후 기존 `if (!hasInit) ... else ...` EMA 평활화 블록과 `*Extended` 판정은 그대로 둔다. `straightness` 지역함수와 `d` 지역함수, `scaleX/scaleY`는 제거.)

V_SIGN 판정에 손끝 간격 조건 추가:

```kotlin
        val indexMiddleTipGap = g.normDist(8, 12)   // handScale 정규화 검지·중지 손끝 간격
        // V_SIGN: 검지+중지 펴짐 & 약지·소지보다 확실히 곧음 & 손끝이 충분히 벌어짐(스크롤 핀치 자세 배제)
        val isVSign = indexExtended && middleExtended &&
            (minOf(indexSmooth, middleSmooth) - maxOf(ringSmooth, pinkySmooth)) > GAP &&
            indexMiddleTipGap > V_MIN_TIP_GAP
```

(`isPinkySign`, `isThumbUp`, `when(gesture)`, debug, return은 유지.)

companion에 상수 추가:

```kotlin
        /** V 성립 최소 검지·중지 손끝 간격(handScale 정규화). 스크롤 핀치(<~0.28)와 분리하는 밴드 상단. */
        const val V_MIN_TIP_GAP = 0.45f
```

- [ ] **Step 4: 통과 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.gesture.MacroGestureDetectorTest"`
Expected: PASS

> V가 안 잡히면 `V_MIN_TIP_GAP`을 0.40f까지 낮추고, 스크롤 자세가 V로 새면 0.50f로 올린다. 테스트로 밴드를 확정한다.

- [ ] **Step 5: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/gesture/MacroGestureDetector.kt app/src/test/java/com/eunsik/aura/domain/gesture/MacroGestureDetectorTest.kt
git commit -m "feat: macro detector uses 3D geometry; V requires fingertip spread (scroll separation)"
```

---

## Task 9: 매크로 감지를 UseCase로 흡수 + 중재 + TrackingDecision 확장

매크로 감지/홀드를 `ProcessHandLandmarksUseCase`로 옮겨 모든 제스처를 한 곳에서 중재한다. 매크로 홀드 활성 중에는 tap/scroll을 억제하고(시간적 veto), 스크롤 핀치 활성 중에는 매크로 홀드 진행을 막는다.

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/domain/usecase/ProcessHandLandmarksUseCase.kt`
- Test: `app/src/test/java/com/eunsik/aura/domain/usecase/ProcessHandLandmarksUseCaseTest.kt`

- [ ] **Step 1: 실패 테스트 작성 (교차 오발동 + 중재)**

`ProcessHandLandmarksUseCaseTest.kt`에 추가:

```kotlin
    @Test
    fun `scroll pinch does not advance macro hold`() {
        val now = 1000L
        val uc = ProcessHandLandmarksUseCase()
        val armed = setOf(com.eunsik.aura.domain.macro.MacroTriggerGesture.V_SIGN)
        val scrollPinch = makeHand(scrollPinched = true, tapPinched = false)
        // 스크롤 핀치를 길게 유지해도 V 매크로는 발동하면 안 됨
        var fired = false
        var t = now
        repeat(40) {
            val r = uc.execute(scrollPinch, t, armed)
            if (r.triggerJustFired) fired = true
            t += 33L
        }
        assertFalse("스크롤 핀치 중 매크로가 발동하면 안 된다", fired)
    }

    @Test
    fun `macro hold suppresses tap and scroll output`() {
        val now = 1000L
        val uc = ProcessHandLandmarksUseCase()
        val armed = setOf(com.eunsik.aura.domain.macro.MacroTriggerGesture.V_SIGN)
        val vHand = makeVHand()
        var t = now
        var sawSuppressed = false
        repeat(30) {
            val r = uc.execute(vHand, t, armed)
            if (r.activeTriggerGesture != com.eunsik.aura.domain.macro.MacroTriggerGesture.NONE) {
                assertFalse(r.isScrollActive)
                assertFalse(r.isClickTriggered)
                sawSuppressed = true
            }
            t += 33L
        }
        assertTrue("V 홀드 동안 출력 억제가 관측되어야 한다", sawSuppressed)
    }
```

그리고 V 손 헬퍼 추가(스크롤로 안 잡히게 검지·중지 손끝을 충분히 벌림):

```kotlin
    private fun makeVHand(): HandLandmarks {
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)
        p[5] = FingerPoint(0.45f, 0.62f); p[6] = FingerPoint(0.43f, 0.5f); p[7] = FingerPoint(0.41f, 0.4f); p[8] = FingerPoint(0.39f, 0.30f)
        p[9] = FingerPoint(0.55f, 0.62f); p[10] = FingerPoint(0.58f, 0.5f); p[11] = FingerPoint(0.60f, 0.4f); p[12] = FingerPoint(0.62f, 0.30f)
        p[13] = FingerPoint(0.6f, 0.62f); p[14] = FingerPoint(0.6f, 0.56f); p[15] = FingerPoint(0.6f, 0.6f); p[16] = FingerPoint(0.6f, 0.63f)
        p[17] = FingerPoint(0.66f, 0.62f); p[18] = FingerPoint(0.66f, 0.57f); p[19] = FingerPoint(0.66f, 0.6f); p[20] = FingerPoint(0.66f, 0.63f)
        return HandLandmarks(indexFingerTip = p[8], points = p, isHandDetected = true, logicalWidth = 100, logicalHeight = 100)
    }
```

- [ ] **Step 2: 실패 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCaseTest"`
Expected: FAIL — `execute(.., armed)` / `triggerJustFired` / `activeTriggerGesture` 미존재

- [ ] **Step 3: 구현 — TrackingDecision 확장**

`TrackingDecision`에 필드 추가(기존 필드 유지):

```kotlin
    /** 유지 중으로 인정되는 매크로 트리거 제스처(없으면 NONE) */
    val activeTriggerGesture: MacroTriggerGesture = MacroTriggerGesture.NONE,
    /** 매크로 트리거 유지 진행도 0~1 */
    val triggerProgress: Float = 0f,
    /** 이 프레임에 매크로 트리거가 발동했는지(원샷) */
    val triggerJustFired: Boolean = false,
    /** 매크로 홀드 활성으로 일반 입력(커서/탭/스크롤 주입)을 억제해야 하는지 */
    val suppressNormalInput: Boolean = false,
    /** 손모양 디버그 문자열(showGestureDebug 시 표시) */
    val poseDebug: String? = null
```

import 추가:

```kotlin
import com.eunsik.aura.domain.geometry.HandGeometry
import com.eunsik.aura.domain.gesture.MacroGestureDetector
import com.eunsik.aura.domain.gesture.MacroGestureHold
import com.eunsik.aura.domain.macro.MacroTriggerGesture
```

생성자에 디텍터/홀드 주입(기본값 제공):

```kotlin
    private val macroDetector: MacroGestureDetector = MacroGestureDetector(),
    private val macroHold: MacroGestureHold = MacroGestureHold(),
```

- [ ] **Step 4: 구현 — execute 시그니처 + HandGeometry 1회 계산 + 디텍터 주입**

`execute` 시그니처 변경:

```kotlin
    fun execute(
        landmarks: HandLandmarks,
        nowMs: Long,
        armedTriggers: Set<MacroTriggerGesture> = emptySet()
    ): TrackingDecision {
```

`hasFullPoints` 계산 직후 HandGeometry 1회 생성:

```kotlin
        val geometry = if (hasFullPoints) HandGeometry.of(landmarks) else null
```

스크롤/탭 디텍터 호출에 `geometry` 전달:

```kotlin
        val scrollResult = if (hasFullPoints) {
            scrollDetector.process(displayPoints2DforMotion(landmarks), landmarks.logicalWidth, landmarks.logicalHeight, geometry)
        } else { ... }
```

> 주의: 스크롤 detector의 *이동*은 2D `landmarks.points`(원본, 화면 회전 전) 기준 기존 동작을 유지한다. 현재 코드도 `displayPoints`가 아니라 `landmarks.points`/`displayPoints` 중 무엇을 쓰는지 확인하라 — 현재는 `scrollDetector.process(displayPoints, ...)`. 그대로 `displayPoints`를 쓰되 네 번째 인자로 `geometry`만 추가한다. (별도 헬퍼 `displayPoints2DforMotion`를 만들 필요 없음 — 위 의사코드는 인자 위치만 표기.)

정정된 호출:

```kotlin
        val scrollResult = if (hasFullPoints) {
            scrollDetector.process(displayPoints, landmarks.logicalWidth, landmarks.logicalHeight, geometry)
        } else {
            scrollDetector.reset()
            PinchScrollGestureDetector.ScrollResult(isPinched = false, isScrolling = false)
        }
```

탭 호출도 `geometry` 추가:

```kotlin
        val tapResult = if (hasFullPoints && !suppressTap) {
            tapDetector.process(landmarks.points, nowMs, landmarks.logicalWidth, landmarks.logicalHeight, geometry)
        } else { ... }
```

- [ ] **Step 5: 구현 — 매크로 감지/홀드 + 중재**

`clickTriggered` 계산 이후, `state` 전이 직전(또는 직후)에 매크로 블록 추가:

```kotlin
        // ── 매크로 손모양 감지 + 홀드 (단일 중재점) ──
        val rawGesture = if (hasFullPoints) {
            macroDetector.detect(landmarks.points, landmarks.worldPoints, landmarks.logicalWidth, landmarks.logicalHeight)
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
        ) rawGesture else MacroTriggerGesture.NONE
        val holdState = macroHold.update(gestureForHold, nowMs)
        val macroActive = holdState.activeGesture != MacroTriggerGesture.NONE

        // 시간적 veto: 매크로 홀드 활성 중 tap/scroll/click 출력 억제.
        val effClickTriggered = clickTriggered && !macroActive
        val effScrollActive = scrollResult.isScrolling && !macroActive
        val effPinchActive = scrollResult.isPinched && !macroActive
```

상태머신 전이와 반환에서 `clickTriggered`→`effClickTriggered`, `scrollResult.isScrolling`→`effScrollActive`, `scrollResult.isPinched`(시각용)→`effPinchActive`로 교체. 반환문에 새 필드 채움:

```kotlin
        return TrackingDecision(
            recognitionState = state,
            isFingerCurled   = tapResult.isPinched && !macroActive,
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
```

상태머신 `transition(...)` 호출의 `clickTriggered`/`scrollActive` 인자도 `effClickTriggered`/`effScrollActive`로 교체.

- [ ] **Step 6: 통과 확인**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.usecase.ProcessHandLandmarksUseCaseTest"`
Expected: PASS (신규 2건 + 기존 회귀 전부)

- [ ] **Step 7: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/usecase/ProcessHandLandmarksUseCase.kt app/src/test/java/com/eunsik/aura/domain/usecase/ProcessHandLandmarksUseCaseTest.kt
git commit -m "feat: consolidate macro detection into use case with V/scroll mutual veto"
```

---

## Task 10: `AirTouchEngine.process`에 armedTriggers 전달

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/domain/airtouch/AirTouchEngine.kt:96-110`

- [ ] **Step 1: process 시그니처 변경**

```kotlin
    fun process(
        landmarks: HandLandmarks,
        nowMs: Long,
        armedTriggers: Set<com.eunsik.aura.domain.macro.MacroTriggerGesture> = emptySet()
    ): AirTouchFrame {
        val decision = processUseCase.execute(landmarks, nowMs, armedTriggers)
        ...
```

(본문 나머지 무변경.)

- [ ] **Step 2: 컴파일 확인**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (호출부는 기본값으로 무영향, 다음 태스크에서 인자 전달)

- [ ] **Step 3: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/domain/airtouch/AirTouchEngine.kt
git commit -m "feat: thread armedTriggers through AirTouchEngine.process"
```

---

## Task 11: `AuraViewModel` 중복 매크로 감지 제거 → decision 소비

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt` (190-192, 616-617, 1180-1255, 1334, 1348)

- [ ] **Step 1: 필드/리셋 정리**

190-192행의 `macroGestureDetector`/`macroGestureHold` 필드를 제거한다. 616-617 및 1182-1183의 `macroGestureHold.reset()`/`macroGestureDetector.reset()` 호출도 제거한다(UseCase 내부가 소유).

- [ ] **Step 2: armedTriggers 전달 + decision 소비**

`updateWithLandmarks`에서 `airTouchEngine.process(landmarks, now)` 호출을 다음으로 교체:

```kotlin
        val armedTriggers = if (!_uiState.value.isCalibrating && !_uiState.value.isMacroRecording) {
            _uiState.value.macros.map { it.triggerGesture }.toSet()
        } else emptySet()
        val frame = airTouchEngine.process(landmarks, now, armedTriggers)
        val decision = frame.decision
```

1231-1255의 매크로 감지 블록(`var macroGestureDebug` ~ `playMacro` 호출)을 다음으로 교체:

```kotlin
        val macroGestureDebug: String? = if (_uiState.value.showGestureDebug) decision.poseDebug else null
        _uiState.update {
            it.copy(
                activeTriggerGesture = decision.activeTriggerGesture,
                gestureTriggerProgress = decision.triggerProgress
            )
        }
        if (decision.triggerJustFired) {
            val matchedMacro = _uiState.value.macros.find { it.triggerGesture == decision.activeTriggerGesture }
            if (matchedMacro != null) playMacro(matchedMacro.id)
        }
```

1334/1348의 `macroGestureDebug` 참조는 그대로 동작(이제 `decision.poseDebug` 기반).

- [ ] **Step 3: 컴파일 + 테스트**

Run: `./gradlew :app:compileDebugKotlin && ./gradlew :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, 전체 테스트 PASS

- [ ] **Step 4: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt
git commit -m "refactor: ViewModel consumes macro trigger from decision (remove duplicate detection)"
```

---

## Task 12: `AuraOverlayService` 중복 매크로 감지 제거 → decision 소비

**Files:**
- Modify: `app/src/main/java/com/eunsik/aura/service/AuraOverlayService.kt` (26, 83-84, 220-221, 301-317 detectAndRunMacro 및 호출부)

- [ ] **Step 1: process 호출에 armedTriggers 전달**

서비스의 랜드마크 처리부에서 `airTouchEngine.process(landmarks, now)` 호출 지점을 찾아(파일 내 유일) 다음으로 교체:

```kotlin
        val armedTriggers = currentMacros.map { it.triggerGesture }.toSet()
        val frame = airTouchEngine.process(landmarks, now, armedTriggers)
        val decision = frame.decision
```

- [ ] **Step 2: detectAndRunMacro 대체**

`detectAndRunMacro(landmarks, now)` 호출과 그 반환값으로 입력 억제하던 로직을 `decision` 기반으로 교체. 호출부에서:

```kotlin
        if (decision.triggerJustFired) {
            currentMacros.firstOrNull { it.triggerGesture == decision.activeTriggerGesture }?.let { runMacro(it) }
        }
        val suppressInput = decision.suppressNormalInput
        // suppressInput == true 면 커서/탭/스크롤 주입을 건너뛴다 (기존 detectAndRunMacro 반환값과 동일 역할)
```

기존 `detectAndRunMacro` private 함수(301-317)와 필드 `macroGestureDetector`/`macroGestureHold`(83-84), import(26), reset 호출(220-221)을 제거한다.

> 주의: 기존에 `detectAndRunMacro`의 true 반환이 막던 "일반 입력 주입"의 정확한 분기를 찾아 `suppressInput`으로 동일하게 가드해야 한다. 커서 이동/탭/스크롤 주입 호출 앞에 `if (suppressInput) return`/`if (!suppressInput) { ... }` 형태로 보존.

- [ ] **Step 3: 컴파일**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: 커밋**

```bash
git add app/src/main/java/com/eunsik/aura/service/AuraOverlayService.kt
git commit -m "refactor: overlay service consumes macro trigger from decision (remove duplicate detection)"
```

---

## Task 13: 자세 스윕 + 중앙 이탈 통합 테스트

3D world 포즈를 yaw/pitch로 회전시켜도 tap/scroll/V 분류가 보존되는지, 손이 화면 중앙을 벗어나도(2D 평행이동) 제스처가 동일하게 잡히는지 검증한다.

**Files:**
- Create: `app/src/test/java/com/eunsik/aura/domain/gesture/OrientationSweepTest.kt`

- [ ] **Step 1: 테스트 작성**

```kotlin
package com.eunsik.aura.domain.gesture

import com.eunsik.aura.data.hand.rotateWorld
import com.eunsik.aura.data.hand.worldFromFrontal2D
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import com.eunsik.aura.domain.model.FingerPoint
import com.eunsik.aura.domain.model.HandLandmarks
import org.junit.Assert.assertEquals
import org.junit.Test

class OrientationSweepTest {

    private fun frontalVPoints(): List<FingerPoint> {
        val p = MutableList(21) { FingerPoint(0.5f, 0.5f) }
        p[0] = FingerPoint(0.5f, 0.85f)
        p[5] = FingerPoint(0.45f, 0.62f); p[6] = FingerPoint(0.43f, 0.5f); p[7] = FingerPoint(0.41f, 0.4f); p[8] = FingerPoint(0.39f, 0.30f)
        p[9] = FingerPoint(0.55f, 0.62f); p[10] = FingerPoint(0.58f, 0.5f); p[11] = FingerPoint(0.60f, 0.4f); p[12] = FingerPoint(0.62f, 0.30f)
        p[13] = FingerPoint(0.6f, 0.62f); p[14] = FingerPoint(0.6f, 0.56f); p[15] = FingerPoint(0.6f, 0.6f); p[16] = FingerPoint(0.6f, 0.63f)
        p[17] = FingerPoint(0.66f, 0.62f); p[18] = FingerPoint(0.66f, 0.57f); p[19] = FingerPoint(0.66f, 0.6f); p[20] = FingerPoint(0.66f, 0.63f)
        return p
    }

    @Test
    fun `V is recognized across yaw and pitch sweep`() {
        val pts = frontalVPoints()
        val world0 = worldFromFrontal2D(pts)
        val angles = listOf(-45, -30, -15, 0, 15, 30, 45)
        for (yaw in angles) for (pitch in angles) {
            val world = rotateWorld(world0, Math.toRadians(yaw.toDouble()).toFloat(), Math.toRadians(pitch.toDouble()).toFloat())
            val d = MacroGestureDetector()
            var last = MacroTriggerGesture.NONE
            repeat(5) { last = d.detect(pts, world, 100, 100) }
            assertEquals("yaw=$yaw pitch=$pitch 에서 V 인식 실패", MacroTriggerGesture.V_SIGN, last)
        }
    }
}
```

- [ ] **Step 2: 실행**

Run: `./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.gesture.OrientationSweepTest"`
Expected: PASS — 전 49개(7×7) 조합 V 인식.

> 일부 극단 각(±45° 동시)에서 실패하면, 3D straightness가 회전 불변이므로 원인은 보통 `worldFromFrontal2D`가 평면(z=0)이라 pitch 회전 시 손가락이 카메라축과 정렬되어 chord가 짧아지는 경우다. 이는 합성의 한계이며, 실패 시 스윕을 ±35°로 제한하고 그 사실을 테스트 주석과 TROUBLESHOOTING에 명시(silent cap 금지).

- [ ] **Step 3: 커밋**

```bash
git add app/src/test/java/com/eunsik/aura/domain/gesture/OrientationSweepTest.kt
git commit -m "test: orientation sweep verifies V recognition across yaw/pitch"
```

---

## Task 14: 전체 빌드/테스트 + 회귀 확인

- [ ] **Step 1: 전체 단위테스트**

Run: `./gradlew :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL — 신규 + 기존 전부 PASS

- [ ] **Step 2: 디버그 APK 빌드**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: lint (선택)**

Run: `./gradlew :app:lint`
Expected: 신규 치명 이슈 없음

---

## Task 15: TROUBLESHOOTING 기록 + 블로그 재생성

**Files:**
- Modify: `docs/TROUBLESHOOTING.md`
- Regenerate: `docs/artifacts/` HTML

- [ ] **Step 1: 항목 추가**

`docs/TROUBLESHOOTING.md`에 템플릿(ID/증상/영향/재현/원인/해결/검증/회귀 방지/Go-No-Go)으로 추가:

- 증상: 손을 옆으로 눕히거나 앞뒤로 기울이면 인식 실패, 정면에서만 동작. V 매크로가 스크롤과 겹쳐 오발동.
- 원인: 제스처 기하가 2D 투영(aspect-corrected px)에만 의존 → 자세 변화에 취약. 매크로/스크롤 감지가 분리 실행되어 검지+중지 자세 공유 충돌.
- 해결: MediaPipe worldLandmarks(3D) 파싱 → `HandGeometry`로 손모양 판정을 등방 3D로 통일(2D 폴백 유지), 화면 이동만 2D. 매크로 감지를 UseCase로 흡수해 V↔스크롤 시간적 veto + 손끝 간격 분리 밴드 적용.
- 검증(정량): 자세 스윕 테스트 yaw/pitch {0,±15,±30,±45}° V 인식 100%(±35° 보수 시 명시), 교차 오발동 0회, `:app:testDebugUnitTest` green, p95 처리 < 35ms 유지(worldLandmarks는 모델이 이미 산출, 추가 비용 무시).
- Go: 위 테스트 green + APK 빌드 성공.

- [ ] **Step 2: 블로그 HTML 재생성**

Run: `python3 docs/artifacts/build_troubleshooting_blog.py`
Expected: HTML 갱신 (또는 `scripts/sync-troubleshooting-blog.sh`)

- [ ] **Step 3: 커밋**

```bash
git add docs/TROUBLESHOOTING.md docs/artifacts
git commit -m "docs: troubleshooting entry for orientation-invariant gestures"
```

---

## Self-Review 노트

- **Spec 커버리지:** 옆으로 눕힘/앞뒤 기울임/기기 방향(3D는 rotationDegrees로 정렬된 world 사용 → 자동) = Task 1·3·4·6·8·13; 중앙 이탈 = Task 7(엣지-마진 완화)+3D 위치 독립; V↔스크롤 = Task 8(밴드)+9(veto). 폴백/degenerate = Task 3. 측정 = Task 13·14·15.
- **타입 일관성:** `Landmark3`(model), `Vec3`(geometry), `HandGeometry.of/normDist/normPointToSegment/normSegmentToSegment/straightness/extension`, `detect(points, worldPoints, w, h)`, `execute(landmarks, nowMs, armedTriggers)`, `TrackingDecision.{activeTriggerGesture,triggerProgress,triggerJustFired,suppressNormalInput,poseDebug}` — 태스크 전반 일치.
- **주의(실행 중 확인):** Task 7에서 스크롤 motion용 2D handSize 보존이 정확한지, Task 12에서 기존 입력-억제 분기를 `suppressNormalInput`으로 정확히 대체했는지 실제 코드에서 검증할 것.
