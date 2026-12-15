package com.bluey.companion.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.bluey.companion.ui.theme.BlueyColors
import com.bluey.companion.viewmodel.FaceMood
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun BlueyFaceCanvas(
    mouseX: Float,
    mouseY: Float,
    mood: FaceMood,
    modifier: Modifier = Modifier
) {
    // Critically damped spring (dampingRatio = 0.90f) eliminates eye jitter or overshoot
    val smoothX by animateFloatAsState(
        targetValue = if (mood == FaceMood.SLEEPING) 0.5f else mouseX,
        animationSpec = spring(stiffness = 150f, dampingRatio = 0.90f),
        label = "gazeX"
    )
    val smoothY by animateFloatAsState(
        targetValue = if (mood == FaceMood.SLEEPING) 0.65f else mouseY,
        animationSpec = spring(stiffness = 150f, dampingRatio = 0.90f),
        label = "gazeY"
    )

    var blinkTarget by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(mood) {
        if (mood == FaceMood.SLEEPING || mood == FaceMood.FROZEN) {
            blinkTarget = if (mood == FaceMood.SLEEPING) 0.16f else 0.72f
            return@LaunchedEffect
        }
        blinkTarget = 1f
        while (true) {
            delay(3600L)
            blinkTarget = 0.08f
            delay(130L)
            blinkTarget = 1f
        }
    }

    val eyeOpenRatio by animateFloatAsState(
        targetValue = blinkTarget,
        animationSpec = tween(durationMillis = 120),
        label = "eyeOpen"
    )

    val pulsePhase = if (mood == FaceMood.THINKING || mood == FaceMood.ALERT) {
        val transition = rememberInfiniteTransition(label = "hudPulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ringPulse"
        )
        value
    } else {
        0f
    }

    val auraColor by animateColorAsState(
        targetValue = when (mood) {
            FaceMood.SLEEPING -> Color(0xFF334155)
            FaceMood.IDLE -> BlueyColors.Cyan
            FaceMood.THINKING -> BlueyColors.Violet
            FaceMood.ALERT -> BlueyColors.Amber
            FaceMood.FROZEN -> BlueyColors.Crimson
        },
        animationSpec = tween(350),
        label = "auraColor"
    )

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height * 0.46f
        val eyeRadius = (size.height * 0.21f).coerceAtMost(size.width * 0.125f)
        val eyeSpacing = eyeRadius * 1.48f
        val maxPupilOffset = eyeRadius * 0.40f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(auraColor.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(cx, cy),
                radius = eyeRadius * 3.2f
            ),
            radius = eyeRadius * 3.2f,
            center = Offset(cx, cy)
        )

        drawCircle(
            color = auraColor.copy(alpha = 0.20f),
            radius = eyeRadius * 2.48f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5f)
        )

        if (mood == FaceMood.THINKING || mood == FaceMood.ALERT) {
            val sweepStart = pulsePhase * 360f
            drawArc(
                color = auraColor.copy(alpha = 0.90f),
                startAngle = sweepStart,
                sweepAngle = 86f,
                useCenter = false,
                topLeft = Offset(cx - eyeRadius * 2.48f, cy - eyeRadius * 2.48f),
                size = Size(eyeRadius * 4.96f, eyeRadius * 4.96f),
                style = Stroke(width = 3.5f, cap = StrokeCap.Round)
            )
            drawArc(
                color = auraColor.copy(alpha = 0.45f),
                startAngle = sweepStart + 180f,
                sweepAngle = 64f,
                useCenter = false,
                topLeft = Offset(cx - eyeRadius * 2.48f, cy - eyeRadius * 2.48f),
                size = Size(eyeRadius * 4.96f, eyeRadius * 4.96f),
                style = Stroke(width = 2.5f, cap = StrokeCap.Round)
            )
        }

        val lookX = (smoothX - 0.5f) * 2f
        val lookY = ((smoothY - 0.5f) * 2f) - 0.28f
        val angle = atan2(lookY, lookX)
        val mag = hypot(lookX, lookY).coerceIn(0f, 1f)
        val pupilDx = cos(angle) * mag * maxPupilOffset
        val pupilDy = sin(angle) * mag * maxPupilOffset

        val eyeHeight = (eyeRadius * 2f * eyeOpenRatio).coerceAtLeast(eyeRadius * 0.18f)
        val eyeWidth = eyeRadius * 1.92f

        listOf(cx - eyeSpacing, cx + eyeSpacing).forEach { eyeCenterX ->
            drawRoundRect(
                color = if (mood == FaceMood.SLEEPING) Color(0xFF94A3B8) else Color(0xFFF8FAFC),
                topLeft = Offset(eyeCenterX - eyeWidth / 2f, cy - eyeHeight / 2f),
                size = Size(eyeWidth, eyeHeight),
                cornerRadius = CornerRadius(eyeHeight / 2f, eyeHeight / 2f)
            )

            if (eyeOpenRatio > 0.35f) {
                val irisRadius = (eyeRadius * 0.52f).coerceAtMost(eyeHeight * 0.42f)
                val irisCenter = Offset(
                    eyeCenterX + pupilDx,
                    cy + (pupilDy * eyeOpenRatio)
                )
                drawCircle(
                    color = auraColor.copy(alpha = 0.48f),
                    radius = irisRadius * 1.18f,
                    center = irisCenter
                )
                drawCircle(
                    color = Color(0xFF060913),
                    radius = irisRadius,
                    center = irisCenter
                )
                drawCircle(
                    color = Color.White,
                    radius = irisRadius * 0.28f,
                    center = Offset(
                        irisCenter.x - irisRadius * 0.30f,
                        irisCenter.y - irisRadius * 0.30f
                    )
                )
            }
        }

        val mouthWidth = eyeRadius * 1.4f
        val mouthHeight = eyeRadius * 0.14f
        val mouthY = cy + eyeRadius * 1.38f

        if (mood == FaceMood.THINKING) {
            for (i in -1..1) {
                val localPhase = (pulsePhase + (i + 1) * 0.22f) % 1f
                val bump = sin(localPhase * Math.PI).toFloat()
                val h = mouthHeight * (1f + bump * 1.9f)
                drawRoundRect(
                    color = auraColor,
                    topLeft = Offset(cx + i * (eyeRadius * 0.42f) - eyeRadius * 0.12f, mouthY - h / 2f),
                    size = Size(eyeRadius * 0.24f, h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f)
                )
            }
        } else {
            drawRoundRect(
                color = auraColor.copy(alpha = if (mood == FaceMood.SLEEPING) 0.45f else 0.92f),
                topLeft = Offset(cx - mouthWidth / 2f, mouthY - mouthHeight / 2f),
                size = Size(mouthWidth, mouthHeight),
                cornerRadius = CornerRadius(mouthHeight / 2f, mouthHeight / 2f)
            )
        }
    }
}