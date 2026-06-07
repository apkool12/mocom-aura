package com.eunsik.aura.ui.screen.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eunsik.aura.domain.model.HandRecognitionState
import com.eunsik.aura.ui.viewmodel.SessionPerfSummary
import com.eunsik.aura.ui.theme.AuraError
import com.eunsik.aura.ui.theme.AuraInfo
import com.eunsik.aura.ui.theme.AuraSuccess
import com.eunsik.aura.ui.theme.AuraTextSecondary
import com.eunsik.aura.ui.theme.AuraWarning

@Composable
fun DiagnosticsPanel(
    enabled: Boolean,
    state: HandRecognitionState,
    debugStats: String,
    errorMessage: String?,
    sessionPerfSummary: SessionPerfSummary
) {
    val (message, color) = if (!enabled) {
        "에어 터치 비활성화" to AuraTextSecondary
    } else {
        when (state) {
            HandRecognitionState.NO_HAND      -> "손 인식 안 됨" to AuraError
            HandRecognitionState.TRACKING     -> "손 인식 중" to AuraSuccess
            HandRecognitionState.CLICK_READY  -> "클릭 준비" to AuraWarning
            HandRecognitionState.CLICKED      -> "클릭 실행" to AuraSuccess
            HandRecognitionState.SCROLL_ACTIVE -> "스크롤 중" to AuraInfo
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        color = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = message, color = color, fontSize = 20.sp)
            Text(text = debugStats, color = AuraTextSecondary, fontSize = 12.sp)
            Text(
                text = "세션 ${sessionPerfSummary.durationSec}s  click=${sessionPerfSummary.clickCount}  " +
                    "lost=${sessionPerfSummary.handLostCount}  frame=${sessionPerfSummary.trackedFrames}",
                color = AuraTextSecondary,
                fontSize = 12.sp
            )
            Text(
                text = "perf=${sessionPerfSummary.perfByMode}",
                color = AuraTextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
            if (!errorMessage.isNullOrBlank()) {
                Text(text = errorMessage, color = AuraWarning, fontSize = 13.sp)
            }
        }
    }
}
