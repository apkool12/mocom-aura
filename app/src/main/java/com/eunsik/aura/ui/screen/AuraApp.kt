package com.eunsik.aura.ui.screen

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import com.eunsik.aura.domain.model.HandRecognitionState
import com.eunsik.aura.domain.model.TrackingMode
import com.eunsik.aura.ui.screen.components.AnimatedAuraLogo
import com.eunsik.aura.ui.screen.components.AuraSplashScreen
import com.eunsik.aura.ui.screen.components.AuraSettingsScreen
import com.eunsik.aura.ui.screen.components.BottomCardButton
import com.eunsik.aura.ui.screen.components.CameraPipSection
import com.eunsik.aura.ui.screen.components.MacroManagementOverlay
import com.eunsik.aura.ui.screen.components.FavoriteAppsOverlay
import com.eunsik.aura.ui.theme.AuraBackgroundEnd
import com.eunsik.aura.ui.theme.AuraBackgroundStart
import com.eunsik.aura.ui.theme.AuraCardBlack
import com.eunsik.aura.ui.theme.AuraError
import com.eunsik.aura.ui.theme.AuraGlowAmber
import com.eunsik.aura.ui.theme.AuraGlowCyan
import com.eunsik.aura.ui.theme.AuraGlowPink
import com.eunsik.aura.ui.theme.AuraTextPrimary
import com.eunsik.aura.ui.theme.AuraTextSecondary
import com.eunsik.aura.ui.theme.AuraWarning
import com.eunsik.aura.ui.viewmodel.AuraScreen
import com.eunsik.aura.ui.viewmodel.AuraViewModel
import com.eunsik.aura.ui.viewmodel.AuraViewModelFactory

// ── 앱 진입점 ──────────────────────────────────────────────────────────────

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
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) viewModel.onCameraPermissionDenied()
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // Android 13+: 외부 앱 모드 포그라운드 서비스 알림(중지 버튼 포함)이 보이도록 알림 권한을 1회 요청
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 결과 무관: 거부해도 앱 기능은 동작, 알림만 숨겨짐 */ }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE  -> viewModel.onAppPause()
                Lifecycle.Event.ON_RESUME -> viewModel.onAppResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        Crossfade(
            targetState = showSplash,
            animationSpec = tween(1000),
            label = "SplashToMain"
        ) { isSplashing ->
            if (isSplashing) {
                AuraSplashScreen(onFinished = { showSplash = false })
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(AuraBackgroundStart, AuraBackgroundEnd)))
                ) {
                    if (!uiState.isOnboardingDone || uiState.showGuideOverlay) {
                        AuraOnboardingOverlay(
                            onStart = {
                                if (uiState.isOnboardingDone) viewModel.closeGuideOverlay()
                                else viewModel.completeOnboarding()
                            }
                        )
                    }

                    if (hasCameraPermission &&
                        uiState.isAirTouchEnabled &&
                        !uiState.isOverlayServiceRunning &&
                        uiState.trackingMode == TrackingMode.CAMERA
                    ) {
                        CameraPipSection(
                            visionInputMode = uiState.visionInputMode,
                            analyzerLoadScale = uiState.analyzerLoadScale,
                            performanceState = uiState.performanceState,
                            onLandmarkResult = viewModel::onCameraLandmarks,
                            onMetricsSample = viewModel::onAnalyzerMetricsSample,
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
                            onPlayMacro = viewModel::playMacro,
                            installedApps = uiState.installedApps,
                            restrictToAllowedApps = uiState.restrictToAllowedApps,
                            allowedAppPackages = uiState.allowedAppPackages,
                            onLoadInstalledApps = viewModel::loadInstalledApps,
                            onSetRestrictToAllowedApps = viewModel::setRestrictToAllowedApps,
                            onToggleAllowedApp = viewModel::toggleAllowedApp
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
                            scrollSensitivity = uiState.scrollSensitivity,
                            tapSensitivity = uiState.tapSensitivity,
                            onScrollSensitivityChange = viewModel::updateScrollSensitivity,
                            onTapSensitivityChange = viewModel::updateTapSensitivity,
                            showGestureDebug = uiState.showGestureDebug,
                            onShowGestureDebugChange = viewModel::setShowGestureDebug,
                            lastProcessMs = uiState.lastProcessMs,
                            processEmaMs = uiState.processEmaMs,
                            effectiveIntervalMs = uiState.effectiveIntervalMs,
                            droppedFrames = uiState.droppedFrames,
                            totalFrames = uiState.totalFrames,
                            performanceState = uiState.performanceState,
                            trackingMode = uiState.trackingMode,
                            onTrackingModeChange = {
                                if (uiState.trackingMode != it) viewModel.toggleTrackingMode()
                            },
                            accessibilityTouchEnabled = uiState.accessibilityTouchEnabled,
                            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                            overlayPermissionGranted = uiState.overlayPermissionGranted,
                            externalUseEnabled = uiState.externalUseEnabled,
                            isOverlayServiceRunning = uiState.isOverlayServiceRunning,
                            onToggleExternalUse = viewModel::toggleExternalUseEnabled,
                            onClose = viewModel::closeSettings
                        )
                    }

                    // ── 제스처 트리거 프로그레스 오버레이 (Floating Glassmorphic Card) ──
                    if (uiState.activeTriggerGesture != com.eunsik.aura.domain.macro.MacroTriggerGesture.NONE &&
                        uiState.gestureTriggerProgress > 0f &&
                        uiState.gestureTriggerProgress < 1f
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(y = (-80).dp)
                                .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                                .border(1.5.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${uiState.activeTriggerGesture.label} 인식 중...",
                                    color = AuraTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Light
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .width(120.dp)
                                        .height(4.dp)
                                        .background(Color.White.copy(alpha = 0.20f), RoundedCornerShape(2.dp))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(uiState.gestureTriggerProgress)
                                            .height(4.dp)
                                            .background(AuraGlowAmber, RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }
                    }

                    AuraCursorOverlay(
                        normalizedX  = uiState.cursorPoint.x.coerceIn(0f, 1f),
                        normalizedY  = uiState.cursorPoint.y.coerceIn(0f, 1f),
                        visible      = uiState.isAirTouchEnabled &&
                            !uiState.isOverlayServiceRunning &&
                            uiState.recognitionState != HandRecognitionState.NO_HAND,
                        clickFlash   = uiState.clickFlash,
                        isPinchActive  = uiState.isPinchActive,
                        isScrollActive = uiState.recognitionState == HandRecognitionState.SCROLL_ACTIVE
                    )
                }
            }
        }
    }
}

// ── 온보딩 오버레이 ────────────────────────────────────────────────────────

@Composable
private fun AuraOnboardingOverlay(onStart: () -> Unit) {
    Dialog(
        // 뒤로가기/바깥 탭으로 온보딩이 "완료" 처리되지 않도록 명시적 '시작하기' 버튼만 허용
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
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
                        brush = Brush.horizontalGradient(listOf(AuraGlowPink, AuraGlowCyan)),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraLight
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("손동작으로 화면을 제어하세요", color = AuraTextSecondary, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(24.dp))
                listOf(
                    Icons.Filled.CameraAlt  to "카메라 권한을 허용해주세요",
                    Icons.Filled.TouchApp   to "중앙 버튼을 눌러 에어 터치를 활성화하세요",
                    Icons.Filled.PanTool    to "클릭: 엄지와 검지를 붙였다 떼세요",
                    Icons.Filled.PanTool    to "스크롤: 검지·중지를 붙이고 위/아래로 빠르게 휙 (중앙으로 되돌리면 다음 스크롤)",
                    Icons.Filled.PanTool    to "매크로: V·약속(소지)·엄지척 손모양을 잠깐 유지"
                ).forEach { (icon, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = AuraGlowCyan, modifier = Modifier.size(20.dp))
                        Text(label, color = AuraTextSecondary, fontSize = 14.sp)
                    }
                }
                Spacer(modifier = Modifier.height(28.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            brush = Brush.horizontalGradient(listOf(AuraGlowPink, AuraGlowCyan)),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable(onClick = onStart),
                    contentAlignment = Alignment.Center
                ) {
                    Text("시작하기", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ── 메인 콘텐츠 ────────────────────────────────────────────────────────────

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
    onSaveMacroRecording: (String, MacroTriggerGesture, com.eunsik.aura.domain.macro.MacroActionType, String?) -> Unit,
    onDeleteMacro: (String) -> Unit,
    onPlayMacro: (String) -> Unit,
    installedApps: List<com.eunsik.aura.data.app.AppInfo>,
    restrictToAllowedApps: Boolean,
    allowedAppPackages: Set<String>,
    onLoadInstalledApps: () -> Unit,
    onSetRestrictToAllowedApps: (Boolean) -> Unit,
    onToggleAllowedApp: (String) -> Unit
) {
    var showMacroPanel by remember { mutableStateOf(false) }
    var showFavoriteAppsPanel by remember { mutableStateOf(false) }
    var macroDraftName by remember { mutableStateOf("") }
    var deleteMacroId by remember { mutableStateOf<String?>(null) }
    val mainButtonLift = 14.dp

    Box(modifier = Modifier.fillMaxSize()) {
        // ── 상단 헤더 ──
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Aura",
                    style = TextStyle(
                        brush = Brush.horizontalGradient(listOf(Color(0xFFFFFFFF), Color(0xFF999999))),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraLight,
                        textAlign = TextAlign.Center
                    )
                )
                Row(modifier = Modifier.align(Alignment.CenterEnd)) {
                    IconButton(onClick = onOpenGuide) {
                        Icon(Icons.AutoMirrored.Filled.Help, "help", tint = AuraTextPrimary)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Menu, "menu", tint = AuraTextPrimary)
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isAirTouchEnabled) "에어 모션 활성화" else "길게 눌러서 활성화",
                style = TextStyle(
                    brush = Brush.horizontalGradient(listOf(Color(0xFFFFFFFF), Color(0xFF999999))),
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
                Text(errorMessage, color = AuraWarning, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }

        // ── 중앙 로고 ──
        Box(
            modifier = Modifier.fillMaxSize().offset(y = -mainButtonLift),
            contentAlignment = Alignment.Center
        ) {
            AnimatedAuraLogo(isActive = isAirTouchEnabled, onClick = onToggleAirTouch)
        }

        // ── 하단 카드 버튼 ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .offset(y = -mainButtonLift)
                .padding(horizontal = 28.dp)
                .navigationBarsPadding()
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BottomCardButton(title = "매크로 등록하기", onClick = { showMacroPanel = true })
            Spacer(modifier = Modifier.height(12.dp))
            BottomCardButton(title = "자주 쓰는 앱 등록하기", onClick = { showFavoriteAppsPanel = true })
        }

        // ── 매크로 패널 ──
        if (showMacroPanel) {
            MacroManagementOverlay(
                macros = macros,
                isRecording = isMacroRecording,
                recordingTapCount = macroRecordingTapCount,
                draftName = macroDraftName,
                installedApps = installedApps,
                onDraftNameChange = { macroDraftName = it },
                onDismiss = { showMacroPanel = false },
                onStartRecording = { macroDraftName = ""; onStartMacroRecording() },
                onDiscardRecording = { onDiscardMacroRecording(); macroDraftName = "" },
                onSaveRecording = { name, gesture, action, pkg ->
                    onSaveMacroRecording(name, gesture, action, pkg)
                    macroDraftName = ""
                    showMacroPanel = false
                },
                onLoadInstalledApps = onLoadInstalledApps,
                onPlay = onPlayMacro,
                onRequestDelete = { deleteMacroId = it }
            )
        }

        // ── 자주 쓰는 앱 패널 ──
        if (showFavoriteAppsPanel) {
            FavoriteAppsOverlay(
                installedApps = installedApps,
                allowedPackages = allowedAppPackages,
                restrictEnabled = restrictToAllowedApps,
                onLoadInstalledApps = onLoadInstalledApps,
                onToggleRestrict = onSetRestrictToAllowedApps,
                onToggleApp = onToggleAllowedApp,
                onDismiss = { showFavoriteAppsPanel = false }
            )
        }

        // ── 삭제 확인 다이얼로그 ──
        if (deleteMacroId != null) {
            AlertDialog(
                onDismissRequest = { deleteMacroId = null },
                title = { Text("매크로 삭제", color = AuraTextPrimary) },
                text = { Text("이 매크로를 삭제할까요?", color = AuraTextSecondary) },
                confirmButton = {
                    TextButton(onClick = { deleteMacroId?.let(onDeleteMacro); deleteMacroId = null }) {
                        Text("삭제", color = AuraError)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteMacroId = null }) { Text("취소", color = AuraTextPrimary) }
                }
            )
        }
    }
}

// ── 커서 오버레이 ──────────────────────────────────────────────────────────

/**
 * AirTouch 커서 오버레이 (Compose 앱 내 모드).
 *
 * ## 비주얼 상태
 * - **normal**   : 흰 원 + 검정 반투명 링
 * - **pinch**    : 흰 원 + 얇은 cyan 링  ("스크롤 준비")
 * - **scroll**   : 큰 흰 원 + 두꺼운 cyan 링 ("스크롤 중")
 * - **click**    : 더 큰 흰 원 + 흰 링 (탭 플래시)
 */
@Composable
private fun AuraCursorOverlay(
    normalizedX: Float,
    normalizedY: Float,
    visible: Boolean,
    clickFlash: Boolean,
    isPinchActive: Boolean = false,
    isScrollActive: Boolean = false
) {
    if (!visible) return
    val screen = LocalConfiguration.current

    val targetXDp = screen.screenWidthDp  * normalizedX
    val targetYDp = screen.screenHeightDp * normalizedY

    val latestTargetX by rememberUpdatedState(targetXDp)
    val latestTargetY by rememberUpdatedState(targetYDp)
    val latestPinch by rememberUpdatedState(isPinchActive)

    val dispX = remember { mutableFloatStateOf(targetXDp) }
    val dispY = remember { mutableFloatStateOf(targetYDp) }

    // 목표가 바뀔 때만 60fps lerp — 정지 시 프레임 루프 중단(발열·GPU 절감)
    LaunchedEffect(Unit) {
        var tx = latestTargetX
        var ty = latestTargetY
        while (isActive) {
            while (isActive) {
                val dx = tx - dispX.floatValue
                val dy = ty - dispY.floatValue
                if (kotlin.math.hypot(dx, dy) <= CURSOR_SETTLE_DP) {
                    dispX.floatValue = tx
                    dispY.floatValue = ty
                    break
                }
                val lerpAlpha = if (latestPinch) CURSOR_LERP_ALPHA_PINCH else CURSOR_LERP_ALPHA
                withFrameNanos {
                    dispX.floatValue += dx * lerpAlpha
                    dispY.floatValue += dy * lerpAlpha
                }
            }
            snapshotFlow { latestTargetX to latestTargetY }
                .distinctUntilChanged()
                .filter { (nx, ny) -> nx != tx || ny != ty }
                .first()
            tx = latestTargetX
            ty = latestTargetY
        }
    }

    // cyan 색상 (핀치/스크롤 표시)
    val cyanColor = Color(0xFF00BCD4)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val px = dispX.floatValue * density
        val py = dispY.floatValue * density
        val center = Offset(px, py)

        when {
            clickFlash -> {
                val r = 24.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.95f), r, center)
                drawCircle(Color.White.copy(alpha = 0.5f), r + 9.dp.toPx(),
                    center = center, style = Stroke(3.dp.toPx()))
            }
            isScrollActive -> {
                // 두꺼운 cyan 링 + 큰 원
                val r = 22.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.85f), r, center)
                drawCircle(cyanColor.copy(alpha = 1.0f), r + 10.dp.toPx(),
                    center = center, style = Stroke(5.dp.toPx()))
            }
            isPinchActive -> {
                // 얇은 cyan 링: "스크롤 준비" 힌트
                val r = 18.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.78f), r, center)
                drawCircle(cyanColor.copy(alpha = 0.85f), r + 8.dp.toPx(),
                    center = center, style = Stroke(3.dp.toPx()))
            }
            else -> {
                val r = 18.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.78f), r, center)
                drawCircle(Color.Black.copy(alpha = 0.4f), r + 8.dp.toPx(),
                    center = center, style = Stroke(3.dp.toPx()))
            }
        }
    }
}

private const val CURSOR_LERP_ALPHA = 0.6f
/** 핀치 중 목표 고정 — lerp step↓로 Compose 프레임 부하 미세 절감 */
private const val CURSOR_LERP_ALPHA_PINCH = 0.35f
private const val CURSOR_SETTLE_DP = 0.3f
