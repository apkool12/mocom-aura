package com.eunsik.aura.ui.screen.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eunsik.aura.R
import kotlinx.coroutines.delay

@Composable
fun AnimatedAuraLogo(isActive: Boolean, onClick: () -> Unit) {
    val transition = updateTransition(targetState = isActive, label = "LogoTransition")

    val glowTopColor by transition.animateColor(
        label = "GlowTop",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { active -> if (!active) Color(0xFFFF7BCA) else Color.Black }

    val glowBottomColor by transition.animateColor(
        label = "GlowBottom",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { active -> if (!active) Color(0x75FFC56F) else Color(0xFF240202) }

    val circleColor by transition.animateColor(
        label = "CircleColor",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { active -> if (!active) Color.White else Color(0xFF1A1A1A) }

    val circleSize by transition.animateDp(
        label = "CircleSize",
        transitionSpec = { tween(1000, easing = FastOutSlowInEasing) }
    ) { active -> if (!active) 282.dp else 265.dp }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(24.dp)
    ) {
        Box(
            modifier = Modifier
                .size(circleSize + 40.dp)
                .blur(20.dp)
                .padding(20.dp)
                .background(
                    brush = Brush.verticalGradient(listOf(glowTopColor, glowBottomColor)),
                    shape = CircleShape
                )
        )
        Box(modifier = Modifier.size(circleSize).background(circleColor, CircleShape))
        Crossfade(
            targetState = isActive,
            animationSpec = tween(800, easing = FastOutSlowInEasing),
            label = "LogoImage"
        ) { active ->
            Image(
                painter = painterResource(id = if (!active) R.drawable.aura_main_1 else R.drawable.aura_main_2),
                contentDescription = "Aura Logo",
                modifier = Modifier.size(width = 113.dp, height = 165.dp)
            )
        }
    }
}

@Composable
fun AuraSplashScreen(onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 3f,
            animationSpec = tween(durationMillis = 2500, easing = FastOutSlowInEasing)
        )
        delay(800)
        onFinished()
    }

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
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = progress.value
            val baseScale = 3.5f
            val finalScale = baseScale * density
            val strokeWidth = 1.5.dp.toPx()
            val logoWidth  = 103f * finalScale
            val logoHeight = 152f * finalScale
            val dx = (size.width  - logoWidth)  / 2f
            val dy = (size.height - logoHeight) / 2f

            val barBrush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFF5B5858)),
                startY = 29.9487f, endY = 62.2168f
            )
            val rBrush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFF999999)),
                startY = 65.3596f, endY = 141.473f
            )
            translate(left = dx, top = dy) {
                scale(scale = finalScale, pivot = Offset.Zero) {
                    if (p > 0f) drawPathSegment(pathABody, p.coerceIn(0f, 1f), SolidColor(Color.White), strokeWidth / finalScale)
                    if (p > 1f) drawPathSegment(pathABar,  (p - 1f).coerceIn(0f, 1f), barBrush, strokeWidth / finalScale)
                    if (p > 2f) drawPathSegment(pathRBody, (p - 2f).coerceIn(0f, 1f), rBrush, strokeWidth / finalScale)
                }
            }
        }

        Text(
            text = "Advanced User Remote Action",
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp),
            style = TextStyle(
                brush = Brush.horizontalGradient(listOf(Color(0xFFFFFFFF), Color(0xFF999999))),
                fontSize = 18.sp,
                fontWeight = FontWeight.W100,
                textAlign = TextAlign.Center,
                letterSpacing = 1.5.sp
            )
        )
    }
}

private fun DrawScope.drawPathSegment(path: Path, progress: Float, brush: Brush, strokeWidth: Float) {
    val measure = PathMeasure()
    measure.setPath(path, false)
    val segment = Path()
    measure.getSegment(0f, measure.length * progress, segment, true)
    drawPath(
        path = segment,
        brush = brush,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
