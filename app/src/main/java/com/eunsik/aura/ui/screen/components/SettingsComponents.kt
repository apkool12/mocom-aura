package com.eunsik.aura.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eunsik.aura.ui.theme.AuraButtonDarkBorder
import com.eunsik.aura.ui.theme.AuraCardBlack
import com.eunsik.aura.ui.theme.AuraGlowCyan
import com.eunsik.aura.ui.theme.AuraGlowPink
import com.eunsik.aura.ui.theme.AuraTextPrimary
import com.eunsik.aura.ui.theme.AuraTextSecondary
import com.eunsik.aura.ui.theme.AuraWarning
import java.util.Locale

/** 반투명 유리 질감 카드 컨테이너. */
@Composable
internal fun GlassCard(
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

/** 섹션 제목 행. 좌측에 그라데이션 바가 붙는다. */
@Composable
internal fun SettingsSectionHeader(title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(16.dp)
                .background(
                    brush = Brush.verticalGradient(listOf(AuraGlowPink, AuraGlowCyan)),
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

/** 레이블 + 설명 + 스위치로 구성된 토글 행. */
@Composable
internal fun SettingsToggleRow(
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

/** 3컬럼 비교 행 — 설정 화면의 Remote/Local 구성 비교에 사용된다. */
@Composable
internal fun ConfigCompareRow(
    left: String,
    middle: String,
    right: String,
    header: Boolean = false,
    highlight: Boolean = false
) {
    val base = if (header) AuraTextPrimary else AuraTextSecondary
    val weight = if (header) FontWeight.SemiBold else FontWeight.Normal
    val rightColor = if (!header && highlight) AuraWarning else base
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(left,  color = base,       fontSize = 12.sp, fontWeight = weight, modifier = Modifier.weight(1.3f))
        Text(middle, color = base,      fontSize = 12.sp, fontWeight = weight, modifier = Modifier.weight(1f))
        Text(right,  color = rightColor, fontSize = 12.sp, fontWeight = weight, modifier = Modifier.weight(1f))
    }
}

/** 하단 영역에 사용되는 다크 테마 카드 버튼. */
@Composable
internal fun BottomCardButton(title: String, onClick: () -> Unit = {}) {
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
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
                contentDescription = null,
                tint = AuraTextPrimary
            )
        }
    }
}

/** 설정 섹션 내 구분선. */
@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        color = Color.White.copy(alpha = 0.06f),
        thickness = 1.dp
    )
}
