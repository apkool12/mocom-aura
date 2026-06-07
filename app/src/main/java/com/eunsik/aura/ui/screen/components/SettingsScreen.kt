package com.eunsik.aura.ui.screen.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.PerformanceState
import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.ui.theme.AuraError
import com.eunsik.aura.ui.theme.AuraSuccess
import com.eunsik.aura.ui.theme.AuraTextPrimary
import com.eunsik.aura.ui.theme.AuraTextSecondary
import com.eunsik.aura.ui.theme.AuraWarning
import com.eunsik.aura.ui.viewmodel.SessionPerfSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── 성능 통계 모델 & 헬퍼 ──────────────────────────────────────────────────

data class PerfModeStat(
    val mode: String,
    val avgMs: Long,
    val drop: Long
)

fun calculateSeverityColor(
    modeStat: PerfModeStat,
    warningAvgMs: Long,
    criticalAvgMs: Long,
    warningDrop: Long,
    criticalDrop: Long
): Color = when {
    modeStat.mode == "PARSE_ERR"                                           -> AuraError
    modeStat.avgMs >= criticalAvgMs || modeStat.drop >= criticalDrop       -> AuraWarning
    modeStat.avgMs >= warningAvgMs  || modeStat.drop >= warningDrop        -> Color(0xFFE8C87A)
    else                                                                   -> AuraSuccess
}

fun parsePerfByMode(raw: String): List<PerfModeStat> {
    val parsed = raw.split(";").mapNotNull { part ->
        if (part.isBlank()) return@mapNotNull null
        val cols = part.split(":")
        if (cols.size < 2) return@mapNotNull null
        val mode = cols[0]
        val avg  = Regex("avg=(\\d+)ms").find(part)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val drop = Regex("drop=(\\d+)").find(part)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        PerfModeStat(mode = mode, avgMs = avg, drop = drop)
    }
    return when {
        parsed.isNotEmpty() -> parsed
        raw.isBlank()       -> listOf(PerfModeStat("NO_DATA",   0L, 0L))
        else                -> listOf(PerfModeStat("PARSE_ERR", 0L, 0L))
    }
}

private fun formatSessionLabel(s: SessionPerfSummary): String {
    val time = if (s.endedAtMs > 0L) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(s.endedAtMs))
    } else "--:--:--"
    return "$time ${s.trackingMode.name} ${s.durationSec}s " +
        "click=${s.clickCount} lost=${s.handLostCount} frame=${s.trackedFrames}"
}

// ── 설정 화면 ──────────────────────────────────────────────────────────────

@Composable
internal fun AuraSettingsScreen(
    experimentalVisionPathEnabled: Boolean,
    onExperimentalVisionToggle: (Boolean) -> Unit,
    defaultVisionInputMode: VisionInputMode,
    onDefaultVisionModeChange: (VisionInputMode) -> Unit,
    remoteDefaultVisionInputMode: VisionInputMode,
    remoteExperimentalVisionPathEnabled: Boolean,
    defaultVisionModeOverridden: Boolean,
    experimentalVisionOverridden: Boolean,
    remoteConfigAvailable: Boolean,
    sessionPerfHistory: List<SessionPerfSummary>,
    onClearSessionHistory: () -> Unit,
    onPerfParseError: (String, String, String) -> Unit,
    warningAvgMs: Long,
    criticalAvgMs: Long,
    warningDrop: Long,
    criticalDrop: Long,
    perfThresholdPreset: String,
    perfPresetFeedbackMessage: String?,
    perfPresetDiffMessage: String?,
    perfPresetButtonsEnabled: Boolean,
    onPerfThresholdChange: (Long, Long, Long, Long) -> Unit,
    onPerfPresetApply: (String) -> Unit,
    cursorTuningPreset: CursorTuningPreset,
    onCursorTuningPresetChange: (CursorTuningPreset) -> Unit,
    invertX: Boolean,
    invertY: Boolean,
    onInvertAxesChange: (Boolean, Boolean) -> Unit,
    scrollSensitivity: Float,
    tapSensitivity: Float,
    onScrollSensitivityChange: (Float) -> Unit,
    onTapSensitivityChange: (Float) -> Unit,
    showGestureDebug: Boolean,
    onShowGestureDebugChange: (Boolean) -> Unit,
    lastProcessMs: Long,
    processEmaMs: Float,
    effectiveIntervalMs: Long,
    droppedFrames: Long,
    totalFrames: Long,
    performanceState: PerformanceState,
    trackingMode: TrackingMode,
    onTrackingModeChange: (TrackingMode) -> Unit,
    accessibilityTouchEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    overlayPermissionGranted: Boolean,
    externalUseEnabled: Boolean,
    isOverlayServiceRunning: Boolean,
    onToggleExternalUse: () -> Unit,
    onClose: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var selectedHistoryIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }
    var historyModeFilter by rememberSaveable { mutableStateOf("ALL") }
    var historySortOrder by rememberSaveable { mutableStateOf("LATEST") }

    val sortedHistory = if (historySortOrder == "LATEST") sessionPerfHistory else sessionPerfHistory.reversed()
    val filteredHistory = sortedHistory.filter {
        historyModeFilter == "ALL" || it.trackingMode.name == historyModeFilter
    }
    LaunchedEffect(filteredHistory.size) {
        if (selectedHistoryIndex != null && selectedHistoryIndex!! >= filteredHistory.size) {
            selectedHistoryIndex = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        // ── 헤더 ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "설정",
                style = TextStyle(
                    brush = Brush.horizontalGradient(listOf(Color.White, Color(0xFF999999))),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraLight
                )
            )
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "뒤로",
                    tint = AuraTextSecondary
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))

        // ── [섹션] 제어 설정 ──
        GlassCard {
            SettingsSectionHeader("제어 설정")
            Spacer(modifier = Modifier.height(8.dp))
            Text("손 추적 모드", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = trackingMode == TrackingMode.DUMMY,
                    onClick = { onTrackingModeChange(TrackingMode.DUMMY) },
                    label = { Text("시뮬레이션") }
                )
                FilterChip(
                    selected = trackingMode == TrackingMode.CAMERA,
                    onClick = { onTrackingModeChange(TrackingMode.CAMERA) },
                    label = { Text("카메라") }
                )
            }
            SettingsDivider()
            SettingsToggleRow(
                label = "실제 터치 실행",
                description = if (accessibilityTouchEnabled) "접근성 권한 연결됨"
                              else "1단계 필요 — 탭하면 Android 접근성 설정으로 이동",
                checked = accessibilityTouchEnabled,
                onCheckedChange = { if (!it || !accessibilityTouchEnabled) onOpenAccessibilitySettings() }
            )
            SettingsDivider()
            SettingsToggleRow(
                label = "외부 앱에서 사용",
                description = when {
                    !accessibilityTouchEnabled -> "실제 터치 권한을 먼저 켜야 외부 앱에서 탭 가능"
                    !overlayPermissionGranted  -> "2단계 필요 — 다른 앱 위에 그리기 권한 필요"
                    isOverlayServiceRunning    -> "외부 앱 위에서 실행 중"
                    externalUseEnabled         -> "에어 터치를 켜면 외부 앱 위에서도 이어서 사용"
                    else                       -> "Aura가 켜질 때 다른 앱 위에서도 이어서 사용"
                },
                checked = externalUseEnabled,
                onCheckedChange = { onToggleExternalUse() }
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        // ── [섹션] 커서 & 인식 ──
        GlassCard {
            SettingsSectionHeader("커서 & 인식")
            Spacer(modifier = Modifier.height(8.dp))
            Text("커서 추적 프리셋", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CursorTuningPreset.entries.zip(listOf("빠름", "기본", "안정")).forEach { (preset, label) ->
                    FilterChip(
                        selected = cursorTuningPreset == preset,
                        onClick = { onCursorTuningPresetChange(preset) },
                        label = { Text(label) }
                    )
                }
            }
            SettingsDivider()
            SettingsToggleRow("좌우 반전", checked = invertX,
                onCheckedChange = { onInvertAxesChange(it, invertY) })
            Spacer(modifier = Modifier.height(8.dp))
            SettingsToggleRow("상하 반전", checked = invertY,
                onCheckedChange = { onInvertAxesChange(invertX, it) })
        }
        Spacer(modifier = Modifier.height(12.dp))

        // ── [섹션] 제스처 감도 ──
        GlassCard {
            SettingsSectionHeader("제스처 감도")
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "내 손·카메라에 맞게 조절하세요. 높일수록 더 쉽게(작고 느린 동작에도) 반응합니다.",
                color = AuraTextSecondary, fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "스크롤 감도  ${(scrollSensitivity * 100).toInt()}%",
                color = AuraTextPrimary, fontSize = 15.sp
            )
            Slider(
                value = scrollSensitivity,
                valueRange = 0f..1f,
                onValueChange = onScrollSensitivityChange
            )
            Text(
                "낮음=세고 크게 휙 해야 스크롤 / 높음=살짝만 움직여도 스크롤",
                color = AuraTextSecondary, fontSize = 11.sp
            )
            SettingsDivider()
            Text(
                "클릭(탭) 감도  ${(tapSensitivity * 100).toInt()}%",
                color = AuraTextPrimary, fontSize = 15.sp
            )
            Slider(
                value = tapSensitivity,
                valueRange = 0f..1f,
                onValueChange = onTapSensitivityChange
            )
            Text(
                "낮음=손가락을 확실히 떼야 클릭 / 높음=살짝 떼도 클릭",
                color = AuraTextSecondary, fontSize = 11.sp
            )
            SettingsDivider()
            SettingsToggleRow(
                "제스처 디버그 표시",
                checked = showGestureDebug,
                onCheckedChange = onShowGestureDebugChange
            )
            Text(
                "켜면 손 모양·스크롤 방향/속도가 화면에 표시됩니다(감도 조절용). 상용 사용 시 끄세요.",
                color = AuraTextSecondary, fontSize = 11.sp
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        // ── [섹션] 성능 최적화 ──
        GlassCard {
            SettingsSectionHeader("성능 최적화")
            Spacer(modifier = Modifier.height(8.dp))
            Text("기본 Vision 모드", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(VisionInputMode.FAST to "FAST", VisionInputMode.BALANCED to "BAL", VisionInputMode.QUALITY to "QUAL")
                    .forEach { (mode, label) ->
                        FilterChip(
                            selected = defaultVisionInputMode == mode,
                            onClick = { onDefaultVisionModeChange(mode) },
                            label = { Text(label) }
                        )
                    }
            }
            SettingsDivider()
            Text("실시간 분석 지표", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(4.dp))
            val dropPct = if (totalFrames > 0L) droppedFrames.toFloat() / totalFrames * 100f else 0f
            Text("state=${performanceState.name}", color = AuraTextSecondary, fontSize = 12.sp)
            Text("last=${lastProcessMs}ms / ema=${"%.1f".format(processEmaMs)}ms", color = AuraTextSecondary, fontSize = 12.sp)
            Text("interval=${effectiveIntervalMs}ms", color = AuraTextSecondary, fontSize = 12.sp)
            Text(
                "drop=${droppedFrames}/${totalFrames} (${String.format(Locale.getDefault(), "%.1f", dropPct)}%)",
                color = AuraTextSecondary,
                fontSize = 12.sp
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        // ── [섹션] 고급 설정 ──
        GlassCard {
            SettingsSectionHeader("고급 설정")
            Spacer(modifier = Modifier.height(8.dp))
            SettingsToggleRow("실험 Vision 경로",
                checked = experimentalVisionPathEnabled,
                onCheckedChange = onExperimentalVisionToggle)
            SettingsDivider()

            // 성능 경고 임계치 프리셋
            Text("성능 경고 임계치", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("CONSERVATIVE" to "보수", "BALANCED" to "균형", "SENSITIVE" to "민감").forEach { (id, label) ->
                    FilterChip(
                        selected = perfThresholdPreset == id,
                        onClick = { onPerfPresetApply(id) },
                        enabled = perfPresetButtonsEnabled,
                        label = { Text(label) }
                    )
                }
                FilterChip(selected = perfThresholdPreset == "CUSTOM", onClick = {}, label = { Text("CUSTOM") })
            }
            if (perfThresholdPreset == "CUSTOM") {
                Text("수동 조정 상태입니다. 프리셋과 임계치가 다릅니다.", color = AuraWarning, fontSize = 12.sp)
            }
            AnimatedVisibility(visible = !perfPresetFeedbackMessage.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
                val isNeutral = perfPresetDiffMessage == "변경 없음" || perfPresetFeedbackMessage?.contains("ms 후 다시") == true
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    color = if (isNeutral) AuraTextSecondary.copy(0.18f) else AuraSuccess.copy(0.18f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp, 8.dp)) {
                        Text((if (isNeutral) "i " else "✓ ") + perfPresetFeedbackMessage.orEmpty(),
                            color = if (isNeutral) AuraTextSecondary else AuraSuccess, fontSize = 12.sp)
                        if (!perfPresetDiffMessage.isNullOrBlank()) {
                            Text(perfPresetDiffMessage, color = AuraTextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
                        }
                    }
                }
            }
            Text("warn avg=${warningAvgMs}ms / crit avg=${criticalAvgMs}ms", color = AuraTextSecondary, fontSize = 12.sp)
            Slider(value = warningAvgMs.toFloat(), valueRange = 20f..200f,
                onValueChange = { onPerfThresholdChange(it.toLong(), criticalAvgMs.coerceAtLeast(it.toLong()), warningDrop, criticalDrop) })
            Slider(value = criticalAvgMs.toFloat(), valueRange = warningAvgMs.toFloat()..250f,
                onValueChange = { onPerfThresholdChange(warningAvgMs, it.toLong().coerceAtLeast(warningAvgMs), warningDrop, criticalDrop) })
            Text("warn drop=${warningDrop} / crit drop=${criticalDrop}", color = AuraTextSecondary, fontSize = 12.sp)
            Slider(value = warningDrop.toFloat(), valueRange = 0f..20f,
                onValueChange = { onPerfThresholdChange(warningAvgMs, criticalAvgMs, it.toLong(), criticalDrop.coerceAtLeast(it.toLong())) })
            Slider(value = criticalDrop.toFloat(), valueRange = warningDrop.toFloat()..40f,
                onValueChange = { onPerfThresholdChange(warningAvgMs, criticalAvgMs, warningDrop, it.toLong().coerceAtLeast(warningDrop)) })

            // 색상 샘플 칩
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    PerfModeStat("SAMPLE_OK",   30,            0),
                    PerfModeStat("SAMPLE_WARN", warningAvgMs,  warningDrop),
                    PerfModeStat("SAMPLE_CRIT", criticalAvgMs, criticalDrop)
                ).forEach { s ->
                    val color = calculateSeverityColor(s, warningAvgMs, criticalAvgMs, warningDrop, criticalDrop)
                    FilterChip(selected = true, onClick = {},
                        label = { Text("${s.mode} ${s.avgMs}ms d${s.drop}") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = color.copy(alpha = 0.22f),
                            selectedLabelColor = color
                        )
                    )
                }
            }
            SettingsDivider()

            // 구성 비교
            Text("구성 비교", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(6.dp))
            ConfigCompareRow("항목", "REMOTE", "LOCAL(적용)", header = true)
            ConfigCompareRow("default_mode",
                remoteDefaultVisionInputMode.name,
                defaultVisionInputMode.name,
                highlight = remoteDefaultVisionInputMode != defaultVisionInputMode)
            ConfigCompareRow("experimental",
                remoteExperimentalVisionPathEnabled.toString(),
                experimentalVisionPathEnabled.toString(),
                highlight = remoteExperimentalVisionPathEnabled != experimentalVisionPathEnabled)
            ConfigCompareRow("source(default)",  "REMOTE", if (defaultVisionModeOverridden)      "LOCAL" else "REMOTE")
            ConfigCompareRow("source(experimental)", "REMOTE", if (experimentalVisionOverridden) "LOCAL" else "REMOTE")
            if (!remoteConfigAvailable) {
                Spacer(modifier = Modifier.height(6.dp))
                Text("경고: Firebase Remote Config를 읽지 못했습니다.", color = AuraWarning, fontSize = 12.sp)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        // ── [섹션] 진단 & 히스토리 ──
        GlassCard {
            SettingsSectionHeader("진단 & 히스토리")
            Spacer(modifier = Modifier.height(8.dp))

            // 필터 & 정렬
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "DUMMY", "CAMERA").forEach { f ->
                    FilterChip(selected = historyModeFilter == f, onClick = { historyModeFilter = f },
                        label = { Text(f) })
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = historySortOrder == "LATEST", onClick = { historySortOrder = "LATEST" }, label = { Text("최신순") })
                FilterChip(selected = historySortOrder == "OLDEST", onClick = { historySortOrder = "OLDEST" }, label = { Text("오래된순") })
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text("결과 ${filteredHistory.size}건 / 전체 ${sessionPerfHistory.size}건", color = AuraTextSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))

            if (filteredHistory.isEmpty()) {
                Text("아직 세션 기록이 없습니다.", color = AuraTextSecondary, fontSize = 12.sp)
            } else {
                filteredHistory.forEachIndexed { index, s ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedHistoryIndex = index
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        color = if (selectedHistoryIndex == index) Color.White.copy(0.10f) else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            "#${index + 1} ${formatSessionLabel(s)}",
                            color = if (selectedHistoryIndex == index) AuraTextPrimary else AuraTextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { showClearDialog = true }) {
                    Text("히스토리 초기화", color = AuraWarning)
                }
            }

            // 선택 세션 상세
            val selected = selectedHistoryIndex?.let { filteredHistory.getOrNull(it) }
            if (selected != null) {
                SettingsDivider()
                Text("선택 세션 상세", color = AuraTextPrimary, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "duration=${selected.durationSec}s click=${selected.clickCount} " +
                        "lost=${selected.handLostCount} frame=${selected.trackedFrames} mode=${selected.trackingMode.name}",
                    color = AuraTextSecondary, fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text("mode stats", color = AuraTextSecondary, fontSize = 12.sp)
                val parsedStats = parsePerfByMode(selected.perfByMode)
                LaunchedEffect(selected.perfByMode) {
                    if (parsedStats.any { it.mode == "PARSE_ERR" }) {
                        onPerfParseError(selected.perfByMode, historyModeFilter, historySortOrder)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    parsedStats.forEach { ms ->
                        val color = calculateSeverityColor(ms, warningAvgMs, criticalAvgMs, warningDrop, criticalDrop)
                        FilterChip(selected = true, onClick = {},
                            label = { Text("${ms.mode} ${ms.avgMs}ms d${ms.drop}".take(26)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = color.copy(0.22f),
                                selectedLabelColor = color
                            )
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        if (showClearDialog) {
            AlertDialog(
                onDismissRequest = { showClearDialog = false },
                title = { Text("히스토리 초기화", color = AuraTextPrimary) },
                text = { Text("최근 세션 진단 히스토리를 모두 삭제합니다.", color = AuraTextSecondary) },
                confirmButton = {
                    TextButton(onClick = {
                        onClearSessionHistory()
                        selectedHistoryIndex = null
                        showClearDialog = false
                    }) { Text("삭제", color = AuraWarning) }
                },
                dismissButton = {
                    TextButton(onClick = { showClearDialog = false }) { Text("취소", color = AuraTextSecondary) }
                }
            )
        }
    }
}
