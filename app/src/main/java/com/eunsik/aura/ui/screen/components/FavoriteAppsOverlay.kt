package com.eunsik.aura.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.eunsik.aura.ui.theme.AuraGlowAmber
import com.eunsik.aura.ui.theme.AuraSuccess
import com.eunsik.aura.ui.theme.AuraTextPrimary
import com.eunsik.aura.ui.theme.AuraTextSecondary

/**
 * 자주 쓰는 앱(화이트리스트) 등록 패널.
 * - 스위치로 "등록한 앱에서만 작동" 모드를 켜고 끈다.
 * - 설치 앱 목록에서 허용할 앱을 선택(다중)한다.
 */
@Composable
internal fun FavoriteAppsOverlay(
    installedApps: List<AppInfo>,
    allowedPackages: Set<String>,
    restrictEnabled: Boolean,
    onLoadInstalledApps: () -> Unit,
    onToggleRestrict: (Boolean) -> Unit,
    onToggleApp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val consumeClicks = remember { MutableInteractionSource() }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { onLoadInstalledApps() }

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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("자주 쓰는 앱", color = AuraTextPrimary, fontSize = 22.sp)
                    TextButton(onClick = onDismiss) { Text("닫기", color = AuraTextSecondary) }
                }
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("등록한 앱에서만 작동", color = AuraTextPrimary, fontSize = 15.sp)
                        Text(
                            "켜면 아래에서 선택한 앱에서만 외부 제어가 동작합니다.",
                            color = AuraTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Switch(checked = restrictEnabled, onCheckedChange = onToggleRestrict)
                }
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("앱 검색") },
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
                Spacer(modifier = Modifier.height(10.dp))

                val filtered = remember(installedApps, query) {
                    if (query.isBlank()) installedApps
                    else installedApps.filter { it.label.contains(query, ignoreCase = true) }
                }

                if (installedApps.isEmpty()) {
                    Text("설치된 앱을 불러오는 중…", color = AuraTextSecondary, fontSize = 13.sp)
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val selected = app.packageName in allowedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (selected) AuraGlowAmber.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.30f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) AuraGlowAmber else Color.White.copy(alpha = 0.10f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onToggleApp(app.packageName) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, color = AuraTextPrimary, fontSize = 14.sp)
                                Text(app.packageName, color = AuraTextSecondary, fontSize = 11.sp)
                            }
                            if (selected) {
                                Text("선택됨", color = AuraSuccess, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
