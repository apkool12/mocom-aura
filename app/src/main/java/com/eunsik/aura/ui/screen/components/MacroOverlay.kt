package com.eunsik.aura.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.eunsik.aura.data.app.AppInfo
import com.eunsik.aura.domain.macro.AuraMacro
import com.eunsik.aura.domain.macro.MacroActionType
import com.eunsik.aura.domain.macro.MacroTriggerGesture
import com.eunsik.aura.ui.theme.AuraError
import com.eunsik.aura.ui.theme.AuraGlowAmber
import com.eunsik.aura.ui.theme.AuraSuccess
import com.eunsik.aura.ui.theme.AuraTextPrimary
import com.eunsik.aura.ui.theme.AuraTextSecondary
import com.eunsik.aura.ui.theme.AuraWarning

@Composable
internal fun MacroManagementOverlay(
    macros: List<AuraMacro>,
    isRecording: Boolean,
    recordingTapCount: Int,
    draftName: String,
    installedApps: List<AppInfo>,
    onDraftNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onStartRecording: () -> Unit,
    onDiscardRecording: () -> Unit,
    onSaveRecording: (String, MacroTriggerGesture, MacroActionType, String?) -> Unit,
    onLoadInstalledApps: () -> Unit,
    onPlay: (String) -> Unit,
    onRequestDelete: (String) -> Unit
) {
    val consumeClicks = remember { MutableInteractionSource() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .blur(18.dp)
                    .background(Color.Black.copy(alpha = 0.18f))
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clickable(indication = null, interactionSource = consumeClicks) {}
                    .background(
                        color = Color(0xFF0E0F14).copy(alpha = 0.98f),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .fillMaxHeight(0.86f)
                    .padding(horizontal = 20.dp, vertical = 20.dp)
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .background(Color.White.copy(alpha = 0.20f), RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(modifier = Modifier.fillMaxSize()) {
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
                        "특정 손 모양(트리거)을 취하면 등록한 동작이 실행됩니다. 탭 시퀀스·앱 실행·볼륨·뒤로가기 등.",
                        color = AuraTextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    if (isRecording) {
                        var selectedGesture by remember { mutableStateOf(MacroTriggerGesture.NONE) }
                        var selectedAction by remember { mutableStateOf(MacroActionType.TAP_SEQUENCE) }
                        var selectedPackage by remember { mutableStateOf<String?>(null) }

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

                        Spacer(modifier = Modifier.height(12.dp))
                        Text("동작", color = AuraTextPrimary, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MacroActionType.entries.forEach { action ->
                                ChoiceChip(
                                    label = action.label,
                                    active = selectedAction == action,
                                    onClick = {
                                        selectedAction = action
                                        if (action == MacroActionType.LAUNCH_APP) onLoadInstalledApps()
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text("트리거 손 모양", color = AuraTextPrimary, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MacroTriggerGesture.entries.forEach { gesture ->
                                ChoiceChip(
                                    label = when (gesture) {
                                        MacroTriggerGesture.NONE -> "없음"
                                        MacroTriggerGesture.V_SIGN -> "V"
                                        MacroTriggerGesture.PINKY_SIGN -> "약속"
                                        MacroTriggerGesture.THUMB_UP -> "엄지척"
                                    },
                                    active = selectedGesture == gesture,
                                    onClick = { selectedGesture = gesture }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "에어 터치를 켠 상태에서 선택한 손모양을 약 0.6초 유지하면 이 매크로가 실행됩니다. " +
                                "(V=검지+중지, 약속=소지만, 엄지척=엄지만 펴기)",
                            color = AuraTextSecondary, fontSize = 11.sp, lineHeight = 15.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        when (selectedAction) {
                            MacroActionType.TAP_SEQUENCE -> {
                                Text(
                                    "에어 클릭으로 탭 위치를 순서대로 추가하세요.",
                                    color = AuraTextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("기록된 탭: $recordingTapCount", color = AuraWarning, fontSize = 14.sp)
                            }
                            MacroActionType.LAUNCH_APP -> {
                                LaunchedEffect(Unit) { onLoadInstalledApps() }
                                Text("실행할 앱 선택", color = AuraTextPrimary, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(6.dp))
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(installedApps, key = { it.packageName }) { app ->
                                        val active = selectedPackage == app.packageName
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    color = if (active) AuraGlowAmber.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.30f),
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (active) AuraGlowAmber else Color.White.copy(alpha = 0.10f),
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .clickable { selectedPackage = app.packageName }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                app.label,
                                                color = if (active) AuraGlowAmber else AuraTextPrimary,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                            else -> {
                                Text(
                                    "「${selectedAction.label}」 동작을 트리거 손 모양으로 실행합니다.",
                                    color = AuraTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onDiscardRecording) {
                                Text("취소", color = AuraTextSecondary)
                            }
                            Button(onClick = {
                                onSaveRecording(draftName, selectedGesture, selectedAction, selectedPackage)
                            }) {
                                Text("저장")
                            }
                        }
                    } else {
                        OutlinedButton(onClick = onStartRecording) {
                            Text("새 매크로 추가", color = AuraTextPrimary)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("저장된 매크로", color = AuraTextPrimary, fontSize = 15.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(macros, key = { it.id }) { macro ->
                            Surface(color = Color.Black.copy(alpha = 0.35f), shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(macro.name, color = AuraTextPrimary, fontSize = 16.sp)
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = if (macro.actionType == MacroActionType.TAP_SEQUENCE) {
                                                        "${macro.taps.size}탭"
                                                    } else {
                                                        macro.actionType.label
                                                    },
                                                    color = AuraTextSecondary,
                                                    fontSize = 12.sp
                                                )
                                                if (macro.triggerGesture != MacroTriggerGesture.NONE) {
                                                    Text(
                                                        text = "트리거: ${macro.triggerGesture.label}",
                                                        color = AuraGlowAmber,
                                                        fontSize = 11.sp,
                                                        modifier = Modifier
                                                            .background(AuraGlowAmber.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { onPlay(macro.id) }) {
                                            Text("실행", color = AuraSuccess)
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
private fun ChoiceChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                color = if (active) AuraGlowAmber.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.35f),
                shape = RoundedCornerShape(8.dp)
            )
            .border(
                width = 1.dp,
                color = if (active) AuraGlowAmber else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) AuraGlowAmber else AuraTextSecondary,
            fontSize = 12.sp
        )
    }
}
