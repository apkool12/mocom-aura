package com.eunsik.aura.ui.screen

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eunsik.aura.ui.screen.components.CameraPipSection
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.model.HandRecognitionState
import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.domain.model.CursorTuningPreset
import com.eunsik.aura.domain.model.VisionInputMode
import com.eunsik.aura.ui.theme.AuraBackgroundStart
import com.eunsik.aura.ui.theme.AuraBackgroundEnd
import com.eunsik.aura.ui.theme.AuraButtonDark
import com.eunsik.aura.ui.theme.AuraButtonDarkBorder
import com.eunsik.aura.ui.theme.AuraButtonLight
import com.eunsik.aura.ui.theme.AuraCardBlack
import com.eunsik.aura.ui.theme.AuraError
import com.eunsik.aura.ui.theme.AuraGlowAmber
import com.eunsik.aura.ui.theme.AuraGlowPink
import com.eunsik.aura.ui.theme.AuraGlowCyan
import com.eunsik.aura.ui.theme.AuraSuccess
import com.eunsik.aura.ui.theme.AuraTextPrimary
import com.eunsik.aura.ui.theme.AuraTextSecondary
import com.eunsik.aura.ui.theme.AuraWarning
import com.eunsik.aura.ui.viewmodel.CalibrationStage
import com.eunsik.aura.ui.viewmodel.AuraScreen
import com.eunsik.aura.ui.viewmodel.SessionPerfSummary
import com.eunsik.aura.ui.viewmodel.AuraViewModel
import com.eunsik.aura.ui.viewmodel.AuraViewModelFactory
import com.eunsik.aura.R
import androidx.compose.foundation.layout.ColumnScope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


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
): Color {
    return when {
        modeStat.mode == "PARSE_ERR" -> AuraError
        modeStat.avgMs >= criticalAvgMs || modeStat.drop >= criticalDrop -> AuraWarning
        modeStat.avgMs >= warningAvgMs || modeStat.drop >= warningDrop -> Color(0xFFE8C87A)
        else -> AuraSuccess
    }
}

fun parsePerfByMode(raw: String): List<PerfModeStat> {
    val parsed = raw.split(";").mapNotNull { part ->
        if (part.isBlank()) return@mapNotNull null
        val modeAndRest = part.split(":")
        if (modeAndRest.size < 2) return@mapNotNull null
        val mode = modeAndRest[0]
        val avg = Regex("avg=(\\d+)ms").find(part)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val drop = Regex("drop=(\\d+)").find(part)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        PerfModeStat(mode = mode, avgMs = avg, drop = drop)
    }
    return when {
        parsed.isNotEmpty() -> parsed
        raw.isBlank() -> listOf(PerfModeStat(mode = "NO_DATA", avgMs = 0L, drop = 0L))
        else -> listOf(PerfModeStat(mode = "PARSE_ERR", avgMs = 0L, drop = 0L))
    }
}

@Composable
fun AuraApp() {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val viewModel: AuraViewModel = viewModel(factory = AuraViewModelFactory(app))
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsState()
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showSplash by remember { mutableStateOf(true) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) viewModel.onCameraPermissionDenied()
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.onAppPause()
                Lifecycle.Event.ON_RESUME -> viewModel.onAppResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Transparent
    ) {
        Crossfade(
            targetState = showSplash,
            animationSpec = tween(durationMillis = 1000), // 1초 동안 부드럽게 전환
            label = "SplashToMainTransition"
        ) { isSplashing ->
            if (isSplashing) {
                AuraSplashScreen(onFinished = { showSplash = false })
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(AuraBackgroundStart, AuraBackgroundEnd)
                            )
                        )
                ) {
            if (!uiState.isOnboardingDone || uiState.showGuideOverlay) {
                AuraOnboardingOverlay(
                    onStart = {
                        if (uiState.isOnboardingDone) {
                            viewModel.closeGuideOverlay()
                        } else {
                            viewModel.completeOnboarding()
                        }
                    }
                )
            }
            if (hasCameraPermission &&
                uiState.isAirTouchEnabled &&
                uiState.trackingMode == TrackingMode.CAMERA
            ) {
                CameraPipSection(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 4.dp, start = 16.dp, end = 16.dp)
                        .fillMaxWidth()
                        .height(200.dp),
                    visionInputMode = uiState.visionInputMode,
                    handLandmarks = uiState.previewHandLandmarks,
                    isPinching = uiState.isPinching,
                    analysisImageWidth = uiState.analysisImageWidth,
                    analysisImageHeight = uiState.analysisImageHeight,
                    analyzerLoadScale = uiState.analyzerLoadScale,
                    overlayDetailLevel = uiState.overlayDetailLevel,
                    onLandmarkResult = viewModel::onCameraLandmarks,
                    onMetricsText = viewModel::onAnalyzerMetricsText,
                    onMetricsSample = viewModel::onAnalyzerMetricsSample,
                    onAnalysisFrameSize = viewModel::onAnalysisFrameSize,
                    onMediaPipeModelReady = viewModel::setMediaPipeModelLoaded,
                    onCameraBindError = viewModel::onCameraBindingFailed
                )
            }
            when (uiState.currentScreen) {
                AuraScreen.MAIN -> AuraMainContent(
                    isAirTouchEnabled = uiState.isAirTouchEnabled,
                    onToggleAirTouch = viewModel::toggleAirTouch,
                    errorMessage = uiState.errorMessage,
                    hasCameraPermission = hasCameraPermission,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = viewModel::openSettings,
                    onOpenGuide = viewModel::openGuideOverlay,
                    macros = uiState.macros,
                    isMacroRecording = uiState.isMacroRecording,
                    macroRecordingTapCount = uiState.macroRecordingTapCount,
                    onStartMacroRecording = viewModel::startMacroRecording,
                    onDiscardMacroRecording = viewModel::discardMacroRecording,
                    onSaveMacroRecording = viewModel::saveMacroRecording,
                    onDeleteMacro = viewModel::deleteMacro,
                    onPlayMacro = viewModel::playMacro
                )
                AuraScreen.SETTINGS -> AuraSettingsScreen(
                    experimentalVisionPathEnabled = uiState.experimentalVisionPathEnabled,
                    onExperimentalVisionToggle = viewModel::setExperimentalVisionPathEnabled,
                    defaultVisionInputMode = uiState.visionInputMode,
                    onDefaultVisionModeChange = viewModel::setDefaultVisionInputMode,
                    remoteDefaultVisionInputMode = uiState.remoteDefaultVisionInputMode,
                    remoteExperimentalVisionPathEnabled = uiState.remoteExperimentalVisionPathEnabled,
                    defaultVisionModeOverridden = uiState.defaultVisionModeOverridden,
                    experimentalVisionOverridden = uiState.experimentalVisionOverridden,
                    remoteConfigAvailable = uiState.remoteConfigAvailable,
                    sessionPerfHistory = uiState.sessionPerfHistory,
                    onClearSessionHistory = viewModel::clearSessionPerfHistory,
                    onPerfParseError = viewModel::onPerfByModeParseError,
                    warningAvgMs = uiState.warningAvgMs,
                    criticalAvgMs = uiState.criticalAvgMs,
                    warningDrop = uiState.warningDrop,
                    criticalDrop = uiState.criticalDrop,
                    perfThresholdPreset = uiState.perfThresholdPreset,
                    perfPresetFeedbackMessage = uiState.perfPresetFeedbackMessage,
                    perfPresetDiffMessage = uiState.perfPresetDiffMessage,
                    perfPresetButtonsEnabled = uiState.perfPresetButtonsEnabled,
                    onPerfThresholdChange = viewModel::updatePerfThresholds,
                    onPerfPresetApply = viewModel::applyPerfThresholdPreset,
                    cursorTuningPreset = uiState.cursorTuningPreset,
                    onCursorTuningPresetChange = viewModel::setCursorTuningPreset,
                    invertX = uiState.invertX,
                    invertY = uiState.invertY,
                    onInvertAxesChange = viewModel::setInvertAxes,
                    lastProcessMs = uiState.lastProcessMs,
                    processEmaMs = uiState.processEmaMs,
                    effectiveIntervalMs = uiState.effectiveIntervalMs,
                    droppedFrames = uiState.droppedFrames,
                    totalFrames = uiState.totalFrames,
                    liveStreamRecommended = uiState.liveStreamRecommended,
                    trackingMode = uiState.trackingMode,
                    onTrackingModeChange = { mode ->
                        if (uiState.trackingMode != mode) viewModel.toggleTrackingMode()
                    },
                    accessibilityTouchEnabled = uiState.accessibilityTouchEnabled,
                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                    isOverlayServiceRunning = uiState.isOverlayServiceRunning,
                    onToggleOverlayService = viewModel::toggleOverlayService,
                    onClose = viewModel::closeSettings
                )
            }
            AuraCursorOverlay(
                normalizedX = uiState.cursorPoint.x.coerceIn(0f, 1f),
                normalizedY = uiState.cursorPoint.y.coerceIn(0f, 1f),
                visible = uiState.isAirTouchEnabled,
                clickFlash = uiState.clickFlash
            )
        }
    }
}
}
}

@Composable
private fun AuraOnboardingOverlay(onStart: () -> Unit) {
    Dialog(
        onDismissRequest = onStart,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .blur(16.dp)
                    .background(Color.Black.copy(alpha = 0.12f))
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = AuraCardBlack.copy(alpha = 0.97f),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .padding(horizontal = 28.dp, vertical = 28.dp)
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "Aura",
                    style = TextStyle(
                        brush = Brush.horizontalGradient(
                            colors = listOf(AuraGlowPink, AuraGlowCyan)
                        ),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraLight
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "손동작으로 화면을 제어하세요",
                    color = AuraTextSecondary,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(24.dp))
                listOf(
                    Icons.Filled.CameraAlt to "카메라 권한을 허용해주세요",
                    Icons.Filled.TouchApp to "중앙 버튼을 눌러 에어 터치를 활성화하세요",
                    Icons.Filled.PanTool to "손가락을 오므려(pinch) 클릭하세요"
                ).forEach { (icon, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = AuraGlowCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(text = label, color = AuraTextSecondary, fontSize = 14.sp)
                    }
                }
                Spacer(modifier = Modifier.height(28.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(AuraGlowPink, AuraGlowCyan)
                            ),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable(onClick = onStart),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "시작하기",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun AuraMainContent(
    isAirTouchEnabled: Boolean,
    onToggleAirTouch: () -> Unit,
    errorMessage: String?,
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGuide: () -> Unit,
    macros: List<AuraMacro>,
    isMacroRecording: Boolean,
    macroRecordingTapCount: Int,
    onStartMacroRecording: () -> Unit,
    onDiscardMacroRecording: () -> Unit,
    onSaveMacroRecording: (String) -> Unit,
    onDeleteMacro: (String) -> Unit,
    onPlayMacro: (String) -> Unit
) {
    var showMacroPanel by remember { mutableStateOf(false) }
    var macroDraftName by remember { mutableStateOf("") }
    var deleteMacroId by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── 상단 헤더 ──
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Aura",
                    style = TextStyle(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFFFFFFFF), Color(0xFF999999))
                        ),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraLight,
                        textAlign = TextAlign.Center
                    )
                )
                Row(modifier = Modifier.align(Alignment.CenterEnd)) {
                    IconButton(onClick = onOpenGuide) {
                        Icon(Icons.AutoMirrored.Filled.Help, contentDescription = "help", tint = AuraTextPrimary)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Menu, contentDescription = "menu", tint = AuraTextPrimary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isAirTouchEnabled) "에어 모션 활성화" else "길게 눌러서 활성화",
                style = TextStyle(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFFFFFFFF), Color(0xFF999999))
                    ),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraLight,
                    textAlign = TextAlign.Center
                )
            )

            if (!hasCameraPermission) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onRequestPermission) {
                    Text("카메라 권한 다시 요청", color = AuraTextPrimary)
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage,
                    color = AuraWarning,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // ── 중앙 로고: 상단 텍스트나 에러 메시지 변화와 무관하게 화면 정중앙 고정 ──
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            AnimatedAuraLogo(
                isActive = isAirTouchEnabled,
                onClick = onToggleAirTouch
            )
        }

        // ── 하단 카드 버튼들: 상단/중앙 콘텐츠 변화와 무관하게 하단 고정 ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .navigationBarsPadding()
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BottomCardButton(title = "매크로 등록하기", onClick = { showMacroPanel = true })
            Spacer(modifier = Modifier.height(12.dp))
            BottomCardButton(title = "자주 쓰는 앱 등록하기", onClick = { /* 추후: 앱 숫컷 */ })
        }

        if (showMacroPanel) {
            MacroManagementOverlay(
                macros = macros,
                isRecording = isMacroRecording,
                recordingTapCount = macroRecordingTapCount,
                draftName = macroDraftName,
                onDraftNameChange = { macroDraftName = it },
                onDismiss = { showMacroPanel = false },
                onStartRecording = {
                    macroDraftName = ""
                    onStartMacroRecording()
                },
                onDiscardRecording = {
                    onDiscardMacroRecording()
                    macroDraftName = ""
                },
                onSaveRecording = {
                    onSaveMacroRecording(it)
                    macroDraftName = ""
                    showMacroPanel = false
                },
                onPlay = { onPlayMacro(it) },
                onRequestDelete = { deleteMacroId = it }
            )
        }

        if (deleteMacroId != null) {
            AlertDialog(
                onDismissRequest = { deleteMacroId = null },
                title = { Text("매크로 삭제", color = AuraTextPrimary) },
                text = { Text("이 매크로를 삭제할까요?", color = AuraTextSecondary) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            deleteMacroId?.let(onDeleteMacro)
                            deleteMacroId = null
                        }
                    ) { Text("삭제", color = AuraError) }
                },
                dismissButton = {
                    TextButton(onClick = { deleteMacroId = null }) {
                        Text("취소", color = AuraTextPrimary)
                    }
                }
            )
        }
    }
}

@Composable
private fun AuraSettingsScreen(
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
    lastProcessMs: Long,
    processEmaMs: Float,
    effectiveIntervalMs: Long,
    droppedFrames: Long,
    totalFrames: Long,
    liveStreamRecommended: Boolean,
    trackingMode: TrackingMode,
    onTrackingModeChange: (TrackingMode) -> Unit,
    accessibilityTouchEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    isOverlayServiceRunning: Boolean,
    onToggleOverlayService: () -> Unit,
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
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.White, Color(0xFF999999))
                    ),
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

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.06f),
                thickness = 1.dp
            )

            SettingsToggleRow(
                label = "실제 터치 실행",
                description = if (accessibilityTouchEnabled) "접근성 권한 연결됨" else "접근성 권한 필요 — 탭하여 설정",
                checked = accessibilityTouchEnabled,
                onCheckedChange = { if (!it || !accessibilityTouchEnabled) onOpenAccessibilitySettings() }
            )

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.06f),
                thickness = 1.dp
            )

            SettingsToggleRow(
                label = "외부 앱에서 사용",
                description = "백그라운드 오버레이로 다른 앱 위에서 제어",
                checked = isOverlayServiceRunning,
                onCheckedChange = { onToggleOverlayService() }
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
                FilterChip(
                    selected = cursorTuningPreset == CursorTuningPreset.FAST,
                    onClick = { onCursorTuningPresetChange(CursorTuningPreset.FAST) },
                    label = { Text("빠름") }
                )
                FilterChip(
                    selected = cursorTuningPreset == CursorTuningPreset.BALANCED,
                    onClick = { onCursorTuningPresetChange(CursorTuningPreset.BALANCED) },
                    label = { Text("기본") }
                )
                FilterChip(
                    selected = cursorTuningPreset == CursorTuningPreset.STABLE,
                    onClick = { onCursorTuningPresetChange(CursorTuningPreset.STABLE) },
                    label = { Text("안정") }
                )
            }

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.06f),
                thickness = 1.dp
            )

            SettingsToggleRow(
                label = "좌우 반전",
                checked = invertX,
                onCheckedChange = { onInvertAxesChange(it, invertY) }
            )
            Spacer(modifier = Modifier.height(8.dp))
            SettingsToggleRow(
                label = "상하 반전",
                checked = invertY,
                onCheckedChange = { onInvertAxesChange(invertX, it) }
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
                FilterChip(
                    selected = defaultVisionInputMode == VisionInputMode.FAST,
                    onClick = { onDefaultVisionModeChange(VisionInputMode.FAST) },
                    label = { Text("FAST") }
                )
                FilterChip(
                    selected = defaultVisionInputMode == VisionInputMode.BALANCED,
                    onClick = { onDefaultVisionModeChange(VisionInputMode.BALANCED) },
                    label = { Text("BAL") }
                )
                FilterChip(
                    selected = defaultVisionInputMode == VisionInputMode.QUALITY,
                    onClick = { onDefaultVisionModeChange(VisionInputMode.QUALITY) },
                    label = { Text("QUAL") }
                )
            }

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.06f),
                thickness = 1.dp
            )

            Text("실시간 분석 지표", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text("last=${lastProcessMs}ms / ema=${".1f".format(processEmaMs)}ms", color = AuraTextSecondary, fontSize = 12.sp)
            Text("interval=${effectiveIntervalMs}ms", color = AuraTextSecondary, fontSize = 12.sp)
            val dropRate = if (totalFrames <= 0L) 0f else droppedFrames.toFloat() / totalFrames.toFloat() * 100f
            Text("drop=${droppedFrames}/${totalFrames} (${String.format(Locale.getDefault(), "%.1f", dropRate)}%)", color = AuraTextSecondary, fontSize = 12.sp)
            if (liveStreamRecommended) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "권장: 현재 기기 부하가 높아 LIVE_STREAM 전환 검토 필요",
                    color = AuraWarning,
                    fontSize = 12.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        // ── [섹션] 고급 설정 ──
        GlassCard {
            SettingsSectionHeader("고급 설정")
            Spacer(modifier = Modifier.height(8.dp))

            SettingsToggleRow(
                label = "실험 Vision 경로",
                checked = experimentalVisionPathEnabled,
                onCheckedChange = onExperimentalVisionToggle
            )

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.06f),
                thickness = 1.dp
            )

            Text("성능 경고 임계치", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = perfThresholdPreset == "CONSERVATIVE",
                    onClick = { onPerfPresetApply("CONSERVATIVE") },
                    enabled = perfPresetButtonsEnabled,
                    label = { Text("보수") }
                )
                FilterChip(
                    selected = perfThresholdPreset == "BALANCED",
                    onClick = { onPerfPresetApply("BALANCED") },
                    enabled = perfPresetButtonsEnabled,
                    label = { Text("균형") }
                )
                FilterChip(
                    selected = perfThresholdPreset == "SENSITIVE",
                    onClick = { onPerfPresetApply("SENSITIVE") },
                    enabled = perfPresetButtonsEnabled,
                    label = { Text("민감") }
                )
                FilterChip(
                    selected = perfThresholdPreset == "CUSTOM",
                    onClick = {},
                    label = { Text("CUSTOM") }
                )
            }
            if (perfThresholdPreset == "CUSTOM") {
                Text(
                    "수동 조정 상태입니다. 프리셋과 임계치가 다릅니다.",
                    color = AuraWarning,
                    fontSize = 12.sp
                )
            }
            AnimatedVisibility(
                visible = !perfPresetFeedbackMessage.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val isNoChange = perfPresetDiffMessage == "변경 없음"
                val isRateLimited = perfPresetFeedbackMessage?.contains("ms 후 다시") == true
                val isNeutralFeedback = isNoChange || isRateLimited
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    color = if (isNeutralFeedback) {
                        AuraTextSecondary.copy(alpha = 0.18f)
                    } else {
                        AuraSuccess.copy(alpha = 0.18f)
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(
                            (if (isNeutralFeedback) "i " else "✓ ") + perfPresetFeedbackMessage.orEmpty(),
                            color = if (isNeutralFeedback) AuraTextSecondary else AuraSuccess,
                            fontSize = 12.sp
                        )
                        if (!perfPresetDiffMessage.isNullOrBlank()) {
                            Text(perfPresetDiffMessage, color = AuraTextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
                        }
                    }
                }
            }
            Text("warn avg=${warningAvgMs}ms / crit avg=${criticalAvgMs}ms", color = AuraTextSecondary, fontSize = 12.sp)
            Slider(
                value = warningAvgMs.toFloat(),
                onValueChange = {
                    onPerfThresholdChange(
                        it.toLong(),
                        criticalAvgMs.coerceAtLeast(it.toLong()),
                        warningDrop,
                        criticalDrop
                    )
                },
                valueRange = 20f..200f
            )
            Slider(
                value = criticalAvgMs.toFloat(),
                onValueChange = {
                    onPerfThresholdChange(
                        warningAvgMs,
                        it.toLong().coerceAtLeast(warningAvgMs),
                        warningDrop,
                        criticalDrop
                    )
                },
                valueRange = warningAvgMs.toFloat()..250f
            )
            Text("warn drop=${warningDrop} / crit drop=${criticalDrop}", color = AuraTextSecondary, fontSize = 12.sp)
            Slider(
                value = warningDrop.toFloat(),
                onValueChange = {
                    onPerfThresholdChange(
                        warningAvgMs,
                        criticalAvgMs,
                        it.toLong(),
                        criticalDrop.coerceAtLeast(it.toLong())
                    )
                },
                valueRange = 0f..20f
            )
            Slider(
                value = criticalDrop.toFloat(),
                onValueChange = {
                    onPerfThresholdChange(
                        warningAvgMs,
                        criticalAvgMs,
                        warningDrop,
                        it.toLong().coerceAtLeast(warningDrop)
                    )
                },
                valueRange = warningDrop.toFloat()..40f
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    PerfModeStat("SAMPLE_OK", 30, 0),
                    PerfModeStat("SAMPLE_WARN", warningAvgMs, warningDrop),
                    PerfModeStat("SAMPLE_CRIT", criticalAvgMs, criticalDrop)
                ).forEach { sample ->
                    val severityColor = calculateSeverityColor(
                        modeStat = sample,
                        warningAvgMs = warningAvgMs,
                        criticalAvgMs = criticalAvgMs,
                        warningDrop = warningDrop,
                        criticalDrop = criticalDrop
                    )
                    FilterChip(
                        selected = true,
                        onClick = {},
                        label = { Text("${sample.mode} ${sample.avgMs}ms d${sample.drop}") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = severityColor.copy(alpha = 0.22f),
                            selectedLabelColor = severityColor
                        )
                    )
                }
            }

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.06f),
                thickness = 1.dp
            )

            Text("구성 비교", color = AuraTextPrimary, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(6.dp))
            ConfigCompareRow(left = "항목", middle = "REMOTE", right = "LOCAL(적용)", header = true)
            ConfigCompareRow(
                left = "default_mode",
                middle = remoteDefaultVisionInputMode.name,
                right = defaultVisionInputMode.name,
                highlight = remoteDefaultVisionInputMode != defaultVisionInputMode
            )
            ConfigCompareRow(
                left = "experimental",
                middle = remoteExperimentalVisionPathEnabled.toString(),
                right = experimentalVisionPathEnabled.toString(),
                highlight = remoteExperimentalVisionPathEnabled != experimentalVisionPathEnabled
            )
            ConfigCompareRow(
                left = "source(default)",
                middle = "REMOTE",
                right = if (defaultVisionModeOverridden) "LOCAL" else "REMOTE"
            )
            ConfigCompareRow(
                left = "source(experimental)",
                middle = "REMOTE",
                right = if (experimentalVisionOverridden) "LOCAL" else "REMOTE"
            )

            if (!remoteConfigAvailable) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "경고: Firebase Remote Config를 읽지 못했습니다.",
                    color = AuraWarning,
                    fontSize = 12.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        // ── [섹션] 진단 & 히스토리 ──
        GlassCard {
            SettingsSectionHeader("진단 & 히스토리")
            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = historyModeFilter == "ALL", onClick = { historyModeFilter = "ALL" }, label = { Text("ALL") })
                FilterChip(selected = historyModeFilter == "DUMMY", onClick = { historyModeFilter = "DUMMY" }, label = { Text("DUMMY") })
                FilterChip(selected = historyModeFilter == "CAMERA", onClick = { historyModeFilter = "CAMERA" }, label = { Text("CAMERA") })
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = historySortOrder == "LATEST", onClick = { historySortOrder = "LATEST" }, label = { Text("최신순") })
                FilterChip(selected = historySortOrder == "OLDEST", onClick = { historySortOrder = "OLDEST" }, label = { Text("오래된순") })
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "결과 ${filteredHistory.size}건 / 전체 ${sessionPerfHistory.size}건",
                color = AuraTextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (filteredHistory.isEmpty()) {
                Text("아직 세션 기록이 없습니다.", color = AuraTextSecondary, fontSize = 12.sp)
            } else {
                filteredHistory.forEachIndexed { index, s ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedHistoryIndex = index
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                        color = if (selectedHistoryIndex == index) {
                            Color.White.copy(alpha = 0.10f)
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "#${index + 1} ${formatSessionLabel(s)}",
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

            val selected = selectedHistoryIndex?.let { filteredHistory.getOrNull(it) }
            if (selected != null) {
                Divider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    thickness = 1.dp
                )
                Text("선택 세션 상세", color = AuraTextPrimary, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "duration=${selected.durationSec}s click=${selected.clickCount} " +
                        "lost=${selected.handLostCount} frame=${selected.trackedFrames} mode=${selected.trackingMode.name}",
                    color = AuraTextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text("mode stats", color = AuraTextSecondary, fontSize = 12.sp)
                val parsedStats = parsePerfByMode(selected.perfByMode)
                LaunchedEffect(selected.perfByMode) {
                    if (parsedStats.any { it.mode == "PARSE_ERR" }) {
                        onPerfParseError(selected.perfByMode, historyModeFilter, historySortOrder)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (modeStat in parsedStats) {
                        val severityColor = calculateSeverityColor(
                            modeStat = modeStat,
                            warningAvgMs = warningAvgMs,
                            criticalAvgMs = criticalAvgMs,
                            warningDrop = warningDrop,
                            criticalDrop = criticalDrop
                        )
                        FilterChip(
                            selected = true,
                            onClick = {},
                            label = { Text("${modeStat.mode} ${modeStat.avgMs}ms d${modeStat.drop}".take(26)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = severityColor.copy(alpha = 0.22f),
                                selectedLabelColor = severityColor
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
                    TextButton(
                        onClick = {
                            onClearSessionHistory()
                            selectedHistoryIndex = null
                            showClearDialog = false
                        }
                    ) { Text("삭제", color = AuraWarning) }
                },
                dismissButton = {
                    TextButton(onClick = { showClearDialog = false }) {
                        Text("취소", color = AuraTextSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = Color.White.copy(alpha = 0.05f),
                shape = RoundedCornerShape(20.dp)
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(20.dp),
        content = content
    )
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(16.dp)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(AuraGlowPink, AuraGlowCyan)
                    ),
                    shape = RoundedCornerShape(2.dp)
                )
        )
        Text(
            text = title.uppercase(Locale.getDefault()),
            color = AuraTextSecondary.copy(alpha = 0.7f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.5.sp
        )
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, color = AuraTextPrimary, fontSize = 15.sp)
            if (description != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = description, color = AuraTextSecondary, fontSize = 12.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AuraGlowCyan,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = AuraTextSecondary.copy(alpha = 0.3f)
            )
        )
    }
}

private fun formatSessionLabel(summary: SessionPerfSummary): String {
    val time = if (summary.endedAtMs > 0L) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(summary.endedAtMs))
    } else {
        "--:--:--"
    }
    return "$time ${summary.trackingMode.name} ${summary.durationSec}s " +
        "click=${summary.clickCount} lost=${summary.handLostCount} frame=${summary.trackedFrames}"
}



@Composable
private fun ConfigCompareRow(
    left: String,
    middle: String,
    right: String,
    header: Boolean = false,
    highlight: Boolean = false
) {
    val color = if (header) AuraTextPrimary else AuraTextSecondary
    val weight = if (header) FontWeight.SemiBold else FontWeight.Normal
    val rightColor = if (!header && highlight) AuraWarning else color
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(text = left, color = color, fontSize = 12.sp, fontWeight = weight, modifier = Modifier.weight(1.3f))
        Text(text = middle, color = color, fontSize = 12.sp, fontWeight = weight, modifier = Modifier.weight(1f))
        Text(text = right, color = rightColor, fontSize = 12.sp, fontWeight = weight, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MacroManagementOverlay(
    macros: List<AuraMacro>,
    isRecording: Boolean,
    recordingTapCount: Int,
    draftName: String,
    onDraftNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onStartRecording: () -> Unit,
    onDiscardRecording: () -> Unit,
    onSaveRecording: (String) -> Unit,
    onPlay: (String) -> Unit,
    onRequestDelete: (String) -> Unit
) {
    val consumeClicks = remember { MutableInteractionSource() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // 전체 화면을 완전히 소비하는 최상위 터치 장벽 레이어
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss
                )
        ) {
            // 배경 쪽에 흐림 레이어를 한 번 더 깔아 버튼 UI가 뒤로 물러나 보이게 한다.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .blur(18.dp)
                    .background(Color.Black.copy(alpha = 0.18f))
            )

            // 하단에서 올라오는 바텀시트 패널
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // 패널 내부 터치는 다시 소비해서 뒤 배경 dismiss로 새지 않게 한다.
                    .clickable(
                        indication = null,
                        interactionSource = consumeClicks
                    ) { }
                    .background(
                        color = Color(0xFF0E0F14).copy(alpha = 0.98f),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .fillMaxHeight(0.82f)
                    .padding(horizontal = 20.dp, vertical = 20.dp)
                    .navigationBarsPadding()
            ) {
                // 상단 드래그 핸들 표시
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .background(
                            color = Color.White.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(2.dp)
                        )
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("매크로", color = AuraTextPrimary, fontSize = 22.sp)
                        TextButton(onClick = onDismiss) { Text("닫기", color = AuraTextSecondary) }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "에어 클릭으로 화면 위치를 순서대로 저장합니다. 재생 시 커서가 해당 지점을 순회합니다.",
                        color = AuraTextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    if (isRecording) {
                        OutlinedTextField(
                            value = draftName,
                            onValueChange = onDraftNameChange,
                            label = { Text("매크로 이름") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(
                                focusedTextColor = AuraTextPrimary,
                                unfocusedTextColor = AuraTextPrimary,
                                focusedLabelColor = AuraTextSecondary,
                                unfocusedLabelColor = AuraTextSecondary,
                                focusedContainerColor = Color.Black.copy(alpha = 0.35f),
                                unfocusedContainerColor = Color.Black.copy(alpha = 0.35f),
                                focusedIndicatorColor = AuraGlowAmber,
                                unfocusedIndicatorColor = AuraTextSecondary.copy(alpha = 0.5f)
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "기록된 탭: $recordingTapCount",
                            color = AuraWarning,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onDiscardRecording) {
                                Text("취소", color = AuraTextSecondary)
                            }
                            Button(onClick = { onSaveRecording(draftName) }) {
                                Text("저장")
                            }
                        }
                    } else {
                        OutlinedButton(onClick = onStartRecording) {
                            Text("새 매크로 기록", color = AuraTextPrimary)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("저장된 매크로", color = AuraTextPrimary, fontSize = 15.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = true)
                    ) {
                        items(macros, key = { it.id }) { macro ->
                            Surface(
                                color = Color.Black.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(macro.name, color = AuraTextPrimary, fontSize = 16.sp)
                                    Text("${macro.taps.size}탭", color = AuraTextSecondary, fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { onPlay(macro.id) }) {
                                            Text("재생", color = AuraSuccess)
                                        }
                                        TextButton(onClick = { onRequestDelete(macro.id) }) {
                                            Text("삭제", color = AuraError)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomCardButton(title: String, onClick: () -> Unit = {}) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = AuraCardBlack,
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .border(
                width = 1.dp,
                color = AuraButtonDarkBorder,
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = AuraTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "add",
                tint = AuraTextPrimary
            )
        }
    }
}

@Composable
private fun AuraCursorOverlay(
    normalizedX: Float,
    normalizedY: Float,
    visible: Boolean,
    clickFlash: Boolean
) {
    if (!visible) return

    val screen = LocalConfiguration.current
    val targetX = screen.screenWidthDp * normalizedX
    val targetY = screen.screenHeightDp * normalizedY

    val animatedX by animateFloatAsState(targetValue = targetX, label = "cursorX")
    val animatedY by animateFloatAsState(targetValue = targetY, label = "cursorY")

    Canvas(modifier = Modifier.fillMaxSize()) {
        val px = (animatedX * density)
        val py = (animatedY * density)
        val radius = if (clickFlash) 24.dp.toPx() else 18.dp.toPx()

        drawCircle(
            color = Color.White.copy(alpha = if (clickFlash) 0.95f else 0.78f),
            radius = radius,
            center = Offset(px, py)
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.4f),
            radius = radius + 8.dp.toPx(),
            style = Stroke(width = 3.dp.toPx()),
            center = Offset(px, py)
        )
    }
}

@Composable
fun AnimatedAuraLogo(isActive: Boolean, onClick: () -> Unit) {
    // 자연스럽고 예쁜 애니메이션을 위해 updateTransition 사용
    val transition = updateTransition(targetState = isActive, label = "LogoTransition")

    // 터치 전(false)이 밝은색, 터치 후(true)가 어두운색
    val glowTopColor by transition.animateColor(
        label = "GlowTop",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { state: Boolean ->
        if (!state) Color(0xFFFF7BCA) else Color.Black
    }

    val glowBottomColor by transition.animateColor(
        label = "GlowBottom",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { state: Boolean ->
        if (!state) Color(0x75FFC56F) else Color(0xFF240202)
    }

    // 솔리드 원(가운데 선명한 원)의 색상
    val circleColor by transition.animateColor(
        label = "CircleColor",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { state: Boolean ->
        if (!state) Color.White else Color(0xFF1A1A1A) // 어두운 색상은 진한 회색/검정으로 설정
    }

    // 원의 크기
    val circleSize by transition.animateDp(
        label = "CircleSize",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { state ->
        if (!state) 282.dp else 265.dp
    }

    // 로고 이미지 크기
    val logoWidth = 113.dp
    val logoHeight = 165.dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(24.dp) // 터치 영역 및 글로우가 퍼질 여유 공간 확보
    ) {
        // 1. 맨 뒤에 깔리는 은은한 이펙트 (Glow Layer)
        // 실제 원의 크기(circleSize)와 똑같이 그리고, 블러를 줘서 밖으로 은은하게 퍼져나가게 합니다.
        Box(
            modifier = Modifier
                .size(circleSize + 40.dp)
                .blur(20.dp)
                .padding(20.dp)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(glowTopColor, glowBottomColor)
                    ),
                    shape = CircleShape
                )
        )

        // 2. 중간에 깔리는 선명한 원 (Solid Circle Layer - 블러 없음)
        Box(
            modifier = Modifier
                .size(circleSize)
                .background(color = circleColor, shape = CircleShape)
        )

        // 3. 맨 위에 올라가는 로고 이미지
        Crossfade(
            targetState = isActive,
            animationSpec = tween(800, easing = FastOutSlowInEasing),
            label = "LogoImage"
        ) { state ->
            Image(
                painter = painterResource(id = if (!state) R.drawable.aura_main_1 else R.drawable.aura_main_2),
                contentDescription = "Aura Logo",
                modifier = Modifier.size(width = logoWidth, height = logoHeight)
            )
        }
    }
}

@Composable
fun AuraSplashScreen(onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }

    // 3개의 경로를 순차적으로 그리기 위해 0f ~ 3f까지 애니메이션 (약 2.5초)
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 3f,
            animationSpec = tween(durationMillis = 2500, easing = FastOutSlowInEasing)
        )
        kotlinx.coroutines.delay(800) // 모두 그려진 후 여운을 위해 잠시 대기
        onFinished()
    }

    // SVG 경로 데이터를 Compose Path로 변환 (제공해주신 최신 SVG 데이터 기준)
    val pathABody = remember {
        Path().apply {
            moveTo(6.50063f, 140.309f)
            cubicTo(20.941f, 86.5238f, 42.9415f, 6.60286f, 43.4774f, 2.58364f)
            cubicTo(44.0133f, -1.43557f, 80.4542f, 140.309f, 80.4542f, 140.309f)
        }
    }
    val pathABar = remember {
        Path().apply {
            moveTo(13.2057f, 62.2168f)
            lineTo(76.6941f, 29.9487f)
        }
    }
    val pathRBody = remember {
        Path().apply {
            moveTo(45.0546f, 77.0122f)
            cubicTo(45.0546f, 77.0122f, 80.8161f, 137.784f, 61.3544f, 141.376f)
            cubicTo(41.8926f, 144.968f, 46.8945f, 47.7083f, 96.5006f, 68.1988f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF212121))
    ) {
        // 1. 로고 애니메이션 (화면 전체를 도화지로 사용)
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val p = progress.value
            val baseScale = 3.5f // 요청하신 대형 사이즈
            val finalScale = baseScale * density // 화면 밀도까지 고려한 최종 스케일
            val strokeWidth = 1.5.dp.toPx() // 요청하신 얇은 선 두께

            val logoWidth = 103f * finalScale
            val logoHeight = 152f * finalScale

            // 화면 전체 크기(size.width, size.height) 기준으로 정확히 중앙 여백 계산
            val dx = (size.width - logoWidth) / 2f
            val dy = (size.height - logoHeight) / 2f

            // 그라데이션 브러시 설정 (SVG 데이터와 일치)
            val barBrush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFF5B5858)),
                startY = 29.9487f,
                endY = 62.2168f
            )
            val rBrush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFF999999)),
                startY = 65.3596f,
                endY = 141.473f
            )

            // 계산된 여백(dx, dy)만큼 이동한 후, 로고 스케일 적용
            translate(left = dx, top = dy) {
                scale(scale = finalScale, pivot = Offset.Zero) {
                    // 1단계: A 몸통 (0.0 ~ 1.0) - 흰색
                    if (p > 0f) {
                        drawPathSegment(pathABody, p.coerceIn(0f, 1f), SolidColor(Color.White), strokeWidth / finalScale)
                    }
                    // 2단계: A 짝대기 (1.0 ~ 2.0) - 그라데이션
                    if (p > 1f) {
                        drawPathSegment(pathABar, (p - 1f).coerceIn(0f, 1f), barBrush, strokeWidth / finalScale)
                    }
                    // 3단계: r 몸통 (2.0 ~ 3.0) - 그라데이션
                    if (p > 2f) {
                        drawPathSegment(pathRBody, (p - 2f).coerceIn(0f, 1f), rBrush, strokeWidth / finalScale)
                    }
                }
            }
        }

        // 2. 하단 슬로건 텍스트
        Text(
            text = "Advanced User Remote Action",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 64.dp),
            style = TextStyle(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFF999999))
                ),
                fontSize = 18.sp,
                fontWeight = FontWeight.W100,
                textAlign = TextAlign.Center,
                letterSpacing = 1.5.sp
            )
        )
    }
}

// 경로의 특정 부분까지만 그리는 헬퍼 함수
private fun DrawScope.drawPathSegment(
    path: Path,
    progress: Float,
    brush: Brush,
    strokeWidth: Float
) {
    val pathMeasure = PathMeasure()
    pathMeasure.setPath(path, false)
    val totalLength = pathMeasure.length
    val segmentPath = Path()
    pathMeasure.getSegment(0f, totalLength * progress, segmentPath, true)

    drawPath(
        path = segmentPath,
        brush = brush,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}
