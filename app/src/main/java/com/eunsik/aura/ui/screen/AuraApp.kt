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
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.PathParser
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eunsik.aura.ui.screen.components.CameraPipSection
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.model.HandRecognitionState
import com.eunsik.aura.domain.model.TrackingMode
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                    handState = uiState.recognitionState,
                    trackingMode = uiState.trackingMode,
                    onToggleTrackingMode = viewModel::toggleTrackingMode,
                    debugStats = uiState.debugStats,
                    errorMessage = uiState.errorMessage,
                    hasCameraPermission = hasCameraPermission,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    clickHoldMs = uiState.clickHoldMs,
                    onClickHoldChange = viewModel::updateClickHoldMs,
                    cursorSmoothingAlpha = uiState.cursorSmoothingAlpha,
                    onCursorSmoothingChange = viewModel::updateCursorSmoothingAlpha,
                    isCalibrating = uiState.isCalibrating,
                    calibrationProgress = uiState.calibrationProgress,
                    onStartCalibration = viewModel::startCalibration,
                    calibrationScaleX = uiState.calibrationScaleX,
                    calibrationScaleY = uiState.calibrationScaleY,
                    onCalibrationScaleChange = viewModel::updateCalibrationScale,
                    onResetCalibration = viewModel::resetCalibration,
                    visionInputMode = uiState.visionInputMode,
                    onVisionInputModeChange = viewModel::setVisionInputMode,
                    calibrationStage = uiState.calibrationStage,
                    onOpenSettings = viewModel::openSettings,
                    onOpenGuide = viewModel::openGuideOverlay,
                    sessionPerfSummary = uiState.sessionPerfSummary,
                    mediaPipeModelLoaded = uiState.mediaPipeModelLoaded,
                    accessibilityTouchEnabled = uiState.accessibilityTouchEnabled,
                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text("Aura 시작 가이드", color = AuraTextPrimary, fontSize = 30.sp)
            Spacer(modifier = Modifier.height(14.dp))
            Text("1) 카메라 권한 허용", color = AuraTextSecondary, fontSize = 18.sp)
            Text("2) 중앙 버튼으로 에어 터치 활성화", color = AuraTextSecondary, fontSize = 18.sp)
            Text("3) 손을 화면 중앙에 두고 pinch로 클릭", color = AuraTextSecondary, fontSize = 18.sp)
            Spacer(modifier = Modifier.height(20.dp))
            OutlinedButton(onClick = onStart) {
                Text("시작하기", color = AuraTextPrimary)
            }
        }
    }
}

@Composable
private fun AuraMainContent(
    isAirTouchEnabled: Boolean,
    onToggleAirTouch: () -> Unit,
    handState: HandRecognitionState,
    trackingMode: TrackingMode,
    onToggleTrackingMode: () -> Unit,
    debugStats: String,
    errorMessage: String?,
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    clickHoldMs: Long,
    onClickHoldChange: (Long) -> Unit,
    cursorSmoothingAlpha: Float,
    onCursorSmoothingChange: (Float) -> Unit,
    isCalibrating: Boolean,
    calibrationProgress: Float,
    onStartCalibration: () -> Unit,
    calibrationScaleX: Float,
    calibrationScaleY: Float,
    onCalibrationScaleChange: (Float, Float) -> Unit,
    onResetCalibration: () -> Unit,
    visionInputMode: VisionInputMode,
    onVisionInputModeChange: (VisionInputMode) -> Unit,
    calibrationStage: CalibrationStage,
    onOpenSettings: () -> Unit,
    onOpenGuide: () -> Unit,
    sessionPerfSummary: SessionPerfSummary,
    mediaPipeModelLoaded: Boolean?,
    accessibilityTouchEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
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
        // 로고 버튼을 Column과 완전히 분리하여 화면 정중앙에 '고정'시킵니다.
        // 위에 글씨가 몇 줄이 생기든 밀리지 않습니다.
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            AnimatedAuraLogo(
                isActive = isAirTouchEnabled,
                onClick = onToggleAirTouch
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                // 정중앙에 위치하는 그라데이션 텍스트
                Text(
                    text = "Aura",
                    style = TextStyle(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFFFFFFFF), Color(0xFF999999))
                        ),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraLight, // CSS weight 200에 해당
                        textAlign = TextAlign.Center
                    )
                )

                // 우측 끝에 고정되는 버튼들
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    IconButton(onClick = onOpenGuide) {
                        Icon(Icons.Filled.Help, contentDescription = "help", tint = AuraTextPrimary)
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
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(onClick = onRequestPermission) {
                    Text("카메라 권한 다시 요청", color = AuraTextPrimary)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = when (trackingMode) {
                    TrackingMode.DUMMY -> "손 추적: 더미 (시뮬, 카메라 미사용)"
                    TrackingMode.CAMERA -> "손 추적: 카메라"
                },
                color = AuraTextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onToggleTrackingMode) {
                Text(
                    text = if (trackingMode == TrackingMode.DUMMY) {
                        "카메라 손 추적으로 전환"
                    } else {
                        "더미(시뮬)로 전환"
                    },
                    color = AuraTextPrimary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (accessibilityTouchEnabled) {
                    "실제 터치: 접근성 권한 켜짐"
                } else {
                    "실제 터치: 접근성 권한 필요"
                },
                color = if (accessibilityTouchEnabled) AuraSuccess else AuraWarning,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(onClick = onOpenAccessibilitySettings) {
                Text("실제 터치 권한 열기", color = AuraTextPrimary)
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage,
                    color = AuraWarning,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // 남은 공간을 밀어내서 하단 버튼들을 맨 아래로 보냅니다.
            Spacer(modifier = Modifier.weight(1f))
            
            BottomCardButton(title = "매크로 등록하기", onClick = { showMacroPanel = true })
            Spacer(modifier = Modifier.height(16.dp))
            BottomCardButton(title = "자주 쓰는 앱 등록하기", onClick = { /* 추후: 앱 숏컷 */ })
            Spacer(modifier = Modifier.height(32.dp))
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
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "설정", color = AuraTextPrimary, fontSize = 32.sp)
            OutlinedButton(onClick = onClose) { Text("닫기", color = AuraTextPrimary) }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("실험 Vision 경로", color = AuraTextSecondary, fontSize = 18.sp)
            Switch(
                checked = experimentalVisionPathEnabled,
                onCheckedChange = onExperimentalVisionToggle
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.Black.copy(alpha = 0.30f),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "적용 우선순위",
                    color = AuraTextPrimary,
                    fontSize = 15.sp
                )
                Text(
                    text = "Local override > Remote",
                    color = AuraTextSecondary,
                    fontSize = 12.sp
                )
                if (!remoteConfigAvailable) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "경고: Firebase Remote Config를 읽지 못했습니다. google-services.json/키 설정을 확인하세요.",
                        color = AuraWarning,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.Black.copy(alpha = 0.30f),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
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
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.Black.copy(alpha = 0.30f),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("성능 경고 임계치", color = AuraTextPrimary, fontSize = 15.sp)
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
                        val severityColor = sample.severityColor(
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
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.Black.copy(alpha = 0.30f),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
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
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.Black.copy(alpha = 0.30f),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("진단 히스토리(최근 5회)", color = AuraTextPrimary, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(6.dp))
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
            }
        }
        val selected = selectedHistoryIndex?.let { filteredHistory.getOrNull(it) }
        if (selected != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color.Black.copy(alpha = 0.30f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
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
                        parsedStats.forEach { modeStat ->
                            val severityColor = modeStat.severityColor(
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
        }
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

private fun formatSessionLabel(summary: SessionPerfSummary): String {
    val time = if (summary.endedAtMs > 0L) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(summary.endedAtMs))
    } else {
        "--:--:--"
    }
    return "$time ${summary.trackingMode.name} ${summary.durationSec}s " +
        "click=${summary.clickCount} lost=${summary.handLostCount} frame=${summary.trackedFrames}"
}

private data class PerfModeStat(
    val mode: String,
    val avgMs: Long,
    val drop: Long
)

private fun PerfModeStat.severityColor(): Color {
    return severityColor(50L, 80L, 1L, 5L)
}

private fun PerfModeStat.severityColor(
    warningAvgMs: Long,
    criticalAvgMs: Long,
    warningDrop: Long,
    criticalDrop: Long
): Color {
    return when {
        mode == "PARSE_ERR" -> AuraError
        avgMs >= criticalAvgMs || drop >= criticalDrop -> AuraWarning
        avgMs >= warningAvgMs || drop >= warningDrop -> Color(0xFFE8C87A)
        else -> AuraSuccess
    }
}

private fun parsePerfByMode(raw: String): List<PerfModeStat> {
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
private fun AuraTuningPanel(
    clickHoldMs: Long,
    onClickHoldChange: (Long) -> Unit,
    cursorSmoothingAlpha: Float,
    onCursorSmoothingChange: (Float) -> Unit,
    isCalibrating: Boolean,
    calibrationProgress: Float,
    onStartCalibration: () -> Unit,
    calibrationScaleX: Float,
    calibrationScaleY: Float,
    onCalibrationScaleChange: (Float, Float) -> Unit,
    onResetCalibration: () -> Unit,
    visionInputMode: VisionInputMode,
    onVisionInputModeChange: (VisionInputMode) -> Unit,
    calibrationStage: CalibrationStage
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.30f),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = "클릭 유지시간: ${clickHoldMs}ms",
                color = AuraTextSecondary,
                fontSize = 13.sp
            )
            Slider(
                value = clickHoldMs.toFloat(),
                onValueChange = { onClickHoldChange(it.toLong()) },
                valueRange = 300f..1200f
            )
            Text(
                text = "커서 스무딩: ${"%.2f".format(cursorSmoothingAlpha)}",
                color = AuraTextSecondary,
                fontSize = 13.sp
            )
            Slider(
                value = cursorSmoothingAlpha,
                onValueChange = onCursorSmoothingChange,
                valueRange = 0.10f..0.60f
            )
            Text(
                text = "캘리브레이션 스케일 X: ${"%.2f".format(calibrationScaleX)}",
                color = AuraTextSecondary,
                fontSize = 13.sp
            )
            Slider(
                value = calibrationScaleX,
                onValueChange = { onCalibrationScaleChange(it, calibrationScaleY) },
                valueRange = 0.6f..1.6f
            )
            Text(
                text = "캘리브레이션 스케일 Y: ${"%.2f".format(calibrationScaleY)}",
                color = AuraTextSecondary,
                fontSize = 13.sp
            )
            Slider(
                value = calibrationScaleY,
                onValueChange = { onCalibrationScaleChange(calibrationScaleX, it) },
                valueRange = 0.6f..1.6f
            )
            OutlinedButton(
                onClick = onStartCalibration,
                enabled = !isCalibrating
            ) {
                Text(
                    text = if (isCalibrating) {
                        "캘리브레이션 진행중 ${((calibrationProgress * 100f).toInt())}%"
                    } else {
                        "커서 캘리브레이션 시작"
                    },
                    color = AuraTextPrimary
                )
            }
            OutlinedButton(onClick = onResetCalibration, enabled = !isCalibrating) {
                Text("캘리브레이션 초기화", color = AuraTextPrimary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = visionInputMode == VisionInputMode.FAST,
                    onClick = { onVisionInputModeChange(VisionInputMode.FAST) },
                    label = { Text("FAST") }
                )
                FilterChip(
                    selected = visionInputMode == VisionInputMode.BALANCED,
                    onClick = { onVisionInputModeChange(VisionInputMode.BALANCED) },
                    label = { Text("BAL") }
                )
                FilterChip(
                    selected = visionInputMode == VisionInputMode.QUALITY,
                    onClick = { onVisionInputModeChange(VisionInputMode.QUALITY) },
                    label = { Text("QUAL") }
                )
            }
            if (calibrationStage != CalibrationStage.IDLE) {
                Text(
                    text = when (calibrationStage) {
                        CalibrationStage.CENTER_HOLD -> "단계 1: 중앙 고정 중"
                        CalibrationStage.EDGE_TRACE -> "단계 2: 가장자리 트레이스 중"
                        CalibrationStage.IDLE -> ""
                    },
                    color = AuraWarning,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun AuraActivationButton(active: Boolean, onClick: () -> Unit) {
    val bgColor = if (active) AuraButtonDark else AuraButtonLight
    val logoStrokeColor = if (active) Color.White else Color.Black
    val glowAlpha by animateFloatAsState(targetValue = if (active) 1f else 0.0f, label = "glow")

    Box(contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(320.dp)
                    .blur(48.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                AuraGlowPink.copy(alpha = 0.65f * glowAlpha),
                                AuraGlowAmber.copy(alpha = 0.35f * glowAlpha),
                                AuraGlowCyan.copy(alpha = 0.15f * glowAlpha),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }
        
        Surface(
            modifier = Modifier
                .size(240.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                ),
            shape = CircleShape,
            color = Color.Transparent
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = if (active) {
                                listOf(Color(0xFF2A1016), Color(0xFF0F050A))
                            } else {
                                listOf(Color(0xFFFAFAFA), Color(0xFFEBEBEB))
                            }
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val path = androidx.compose.ui.graphics.Path().apply {
                        val cx = size.width / 2
                        val cy = size.height / 2
                        
                        // "A" left stroke
                        moveTo(cx - 50f, cy + 60f)
                        lineTo(cx - 10f, cy - 70f)
                        
                        // "A" right stroke
                        lineTo(cx + 30f, cy + 60f)
                        
                        // Horizontal curve and "r" shape
                        moveTo(cx - 35f, cy + 10f)
                        quadraticBezierTo(cx + 10f, cy - 20f, cx + 45f, cy - 30f)
                        quadraticBezierTo(cx + 65f, cy - 30f, cx + 60f, cy - 10f)
                        lineTo(cx + 40f, cy + 60f)
                    }

                    drawPath(
                        path = path,
                        color = logoStrokeColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 6.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            join = androidx.compose.ui.graphics.StrokeJoin.Round
                        )
                    )
                    
                    if (active) {
                        drawPath(
                            path = path,
                            color = Color.White.copy(alpha = 0.5f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 12.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                join = androidx.compose.ui.graphics.StrokeJoin.Round
                            )
                        )
                    }
                }
            }
        }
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(onClick = onDismiss)
    ) {
        Surface(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 18.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .clickable(
                    indication = null,
                    interactionSource = consumeClicks
                ) { },
            color = AuraCardBlack.copy(alpha = 0.94f),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxSize()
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
            center = androidx.compose.ui.geometry.Offset(px, py)
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.4f),
            radius = radius + 8.dp.toPx(),
            style = Stroke(width = 3.dp.toPx()),
            center = androidx.compose.ui.geometry.Offset(px, py)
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
    val pathA_Body = remember {
        Path().apply {
            moveTo(6.50063f, 140.309f)
            cubicTo(20.941f, 86.5238f, 42.9415f, 6.60286f, 43.4774f, 2.58364f)
            cubicTo(44.0133f, -1.43557f, 80.4542f, 140.309f, 80.4542f, 140.309f)
        }
    }
    val pathA_Bar = remember {
        Path().apply {
            moveTo(13.2057f, 62.2168f)
            lineTo(76.6941f, 29.9487f)
        }
    }
    val pathR_Body = remember {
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
                scale(scale = finalScale, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                    // 1단계: A 몸통 (0.0 ~ 1.0) - 흰색
                    if (p > 0f) {
                        drawPathSegment(pathA_Body, p.coerceIn(0f, 1f), SolidColor(Color.White), strokeWidth / finalScale)
                    }
                    // 2단계: A 짝대기 (1.0 ~ 2.0) - 그라데이션
                    if (p > 1f) {
                        drawPathSegment(pathA_Bar, (p - 1f).coerceIn(0f, 1f), barBrush, strokeWidth / finalScale)
                    }
                    // 3단계: r 몸통 (2.0 ~ 3.0) - 그라데이션
                    if (p > 2f) {
                        drawPathSegment(pathR_Body, (p - 2f).coerceIn(0f, 1f), rBrush, strokeWidth / finalScale)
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
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPathSegment(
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
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
    )
}
