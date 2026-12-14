package com.bluey.companion.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun BlueyFaceCanvas(
    mouseX: Float,
    mouseY: Float,
    isSpeaking: Boolean,
    modifier: Modifier = Modifier
) {
    val smoothX by animateFloatAsState(
        targetValue = mouseX,
        animationSpec = spring(stiffness = 220f),
        label = "pupilX"
    )
    val smoothY by animateFloatAsState(
        targetValue = mouseY,
        animationSpec = spring(stiffness = 220f),
        label = "pupilY"
    )

    val transition = rememberInfiniteTransition(label = "mouthWave")
    val wave by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 220),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mouthAmp"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0F))
    ) {
        val centerX = size.width / 2f
        val centerY = size.height * 0.45f
        val eyeSpacing = size.width * 0.16f
        val eyeRadius = (size.height * 0.20f).coerceAtMost(size.width * 0.12f)
        val maxPupilOffset = eyeRadius * 0.42f

        // Bias Y upward (-0.35f) because Moto G64 sits below the laptop screen
        val lookVecX = (smoothX - 0.5f) * 2f
        val lookVecY = ((smoothY - 0.5f) * 2f) - 0.35f

        val angle = atan2(lookVecY, lookVecX)
        val mag = hypot(lookVecX, lookVecY).coerceIn(0f, 1f)
        val pupilDx = cos(angle) * mag * maxPupilOffset
        val pupilDy = sin(angle) * mag * maxPupilOffset

        // Subtle character head aura
        drawCircle(
            color = Color(0xFF1E3A8A).copy(alpha = 0.28f),
            radius = eyeRadius * 2.1f,
            center = Offset(centerX, centerY)
        )

        listOf(centerX - eyeSpacing, centerX + eyeSpacing).forEach { eyeCenterX ->
            drawCircle(
                color = Color.White,
                radius = eyeRadius,
                center = Offset(eyeCenterX, centerY)
            )
            drawCircle(
                color = Color(0xFF0F172A),
                radius = eyeRadius * 0.50f,
                center = Offset(eyeCenterX + pupilDx, centerY + pupilDy)
            )
            drawCircle(
                color = Color.White,
                radius = eyeRadius * 0.15f,
                center = Offset(
                    eyeCenterX + pupilDx - eyeRadius * 0.14f,
                    centerY + pupilDy - eyeRadius * 0.14f
                )
            )
        }

        val mouthWidth = eyeRadius * 1.15f
        val mouthHeight = if (isSpeaking) {
            (eyeRadius * 0.14f) + (wave * eyeRadius * 0.34f)
        } else {
            eyeRadius * 0.12f
        }

        drawRoundRect(
            color = Color(0xFF38BDF8),
            topLeft = Offset(centerX - mouthWidth / 2f, centerY + eyeRadius * 1.28f),
            size = Size(mouthWidth, mouthHeight),
            cornerRadius = CornerRadius(mouthHeight / 2f, mouthHeight / 2f)
        )
    }
}