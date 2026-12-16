package com.bluey.companion.ui

import android.app.Activity
import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.bluey.companion.network.PendingAction
import com.bluey.companion.ui.theme.BlueyColors
import com.bluey.companion.viewmodel.ChatEntry
import com.bluey.companion.viewmodel.CompanionTab
import com.bluey.companion.viewmodel.CompanionUiState
import com.bluey.companion.viewmodel.CompanionViewModel
import com.bluey.companion.viewmodel.ConnectionPhase
import com.bluey.companion.viewmodel.FaceMood
import java.util.Locale

private val laneOptions = listOf(
    "" to "Auto",
    "vision" to "Vision",
    "tool_calling" to "Tools",
    "reasoning" to "Reasoning",
    "simple" to "Simple"
)

private val providerOptions = listOf(
    "auto" to "Auto Racer",
    "openrouter" to "OpenRouter",
    "ollama" to "Ollama",
    "github_models" to "GitHub/Foundry"
)

private val pipelineStages = listOf(
    1 to "Route",
    2 to "AI Model",
    3 to "Cursor",
    4 to "Verify"
)

@Composable
fun BlueyCompanionScreen(
    viewModel: CompanionViewModel,
    uiState: CompanionUiState
) {
    val context = LocalContext.current
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.setScannerVisible(true)
        else viewModel.reportIssue("Camera permission is needed to scan a Pair QR code.")
    }

    val openQrScanner = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.setScannerVisible(true)
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val view = LocalView.current
    LaunchedEffect(uiState.isFaceMaximized) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(activity.window, view)
        if (uiState.isFaceMaximized) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    if (uiState.isFaceMaximized) {
        BackHandler(enabled = true) {
            viewModel.setFaceMaximized(false)
        }
        MaximizedLandscapeFaceHud(
            state = uiState,
            onMinimize = { viewModel.setFaceMaximized(false) },
            onToggleFreeze = { viewModel.setFrozen(uiState.isFrozen != true) },
            onApprove = viewModel::approvePendingAction,
            onDismissApproval = viewModel::dismissPendingAction
        )
        return
    }

    if (uiState.showQrScanner) {
        QrScannerView(
            onQrScanned = viewModel::connect,
            onCancel = { viewModel.setScannerVisible(false) },
            onScanError = {
                viewModel.setScannerVisible(false)
                viewModel.reportIssue(it)
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF080D1B), BlueyColors.Void)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        TacticalHeader(
            state = uiState,
            onToggleFreeze = { viewModel.setFrozen(uiState.isFrozen != true) },
            onQuickScan = openQrScanner
        )

        // Global Background Activity Loader (visible across HUD, Vision & Link tabs)
        BackgroundWorkingBanner(state = uiState)

        SegmentedTabBar(
            activeTab = uiState.activeTab,
            hasPendingApproval = uiState.pendingConfirmation != null,
            onSelect = viewModel::selectTab
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (uiState.activeTab) {
                CompanionTab.HUD -> HudCommandTab(
                    state = uiState,
                    onSelectLane = viewModel::selectLane,
                    onSendPrompt = viewModel::sendAgentTurn,
                    onApprove = viewModel::approvePendingAction,
                    onDismissApproval = viewModel::dismissPendingAction,
                    onOpenQr = openQrScanner,
                    onMaximizeFace = { viewModel.setFaceMaximized(true) },
                    onClearChat = viewModel::clearChat
                )

                CompanionTab.VISION -> VisionViewportTab(
                    state = uiState,
                    onCapture = viewModel::captureScreen,
                    onPointTo = viewModel::sendPointTo,
                    onHidePointer = viewModel::hidePointer,
                    onScroll = viewModel::sendScroll,
                    onInvalidInput = viewModel::reportIssue
                )

                CompanionTab.LINK -> LinkControlTab(
                    state = uiState,
                    onPairUrlChange = viewModel::updatePairUrl,
                    onConnect = { viewModel.connect() },
                    onDisconnect = viewModel::disconnect,
                    onScanQr = openQrScanner,
                    onSelectProvider = { viewModel.selectProvider(it, useOverride = false) },
                    onModelChange = viewModel::updateModelOverride,
                    onApplyModel = viewModel::applyManualModelOverride
                )
            }
        }
    }
}

@Composable
private fun BackgroundWorkingBanner(state: CompanionUiState) {
    AnimatedVisibility(
        visible = state.isBackgroundWorking,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        val elapsedSec = "%.1fs".format(Locale.US, state.thinkingElapsedMs / 1000f)
        Surface(
            color = BlueyColors.VioletDim.copy(alpha = 0.92f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, BlueyColors.Violet.copy(alpha = 0.75f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Loader3Spinner(
                            color = BlueyColors.Cyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = state.agentProgress.ifBlank {
                                if (state.isFrameLoading) "Capturing LOQ desktop frame…"
                                else "Bluey working in background…"
                            },
                            color = BlueyColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = elapsedSec,
                        color = BlueyColors.Cyan,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (state.isAgentThinking) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        pipelineStages.forEach { (idx, label) ->
                            val active = state.pipelineStepIndex == idx
                            val done = state.pipelineStepIndex > idx
                            Surface(
                                color = when {
                                    active -> BlueyColors.Cyan.copy(alpha = 0.24f)
                                    done -> BlueyColors.EmeraldDim
                                    else -> BlueyColors.Void.copy(alpha = 0.6f)
                                },
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        active -> BlueyColors.Cyan
                                        done -> BlueyColors.Emerald.copy(alpha = 0.6f)
                                        else -> BlueyColors.Hairline
                                    }
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "$idx.$label",
                                    color = when {
                                        active -> BlueyColors.Cyan
                                        done -> BlueyColors.Emerald
                                        else -> BlueyColors.TextMuted
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Loader3Spinner(
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "loader3")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "loader3Rotation"
    )

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val innerRadius = size.minDimension * 0.18f
        val outerRadius = size.minDimension * 0.43f
        val bladeWidth = size.minDimension * 0.13f

        repeat(8) { index ->
            val angle = index * 45f
            val alphaOffset = ((angle - rotation + 360f) % 360f) / 360f
            rotate(degrees = angle, pivot = center) {
                drawLine(
                    color = color.copy(alpha = 0.18f + 0.82f * (1f - alphaOffset)),
                    start = Offset(center.x, center.y - innerRadius),
                    end = Offset(center.x, center.y - outerRadius),
                    strokeWidth = bladeWidth,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun TacticalHeader(
    state: CompanionUiState,
    onToggleFreeze: () -> Unit,
    onQuickScan: () -> Unit
) {
    val isConnected = state.connectionPhase == ConnectionPhase.CONNECTED
    val statusDotColor = when {
        state.isBackgroundWorking -> BlueyColors.Violet
        state.connectionPhase == ConnectionPhase.CONNECTED -> BlueyColors.Emerald
        state.connectionPhase == ConnectionPhase.CONNECTING -> BlueyColors.Amber
        state.connectionPhase == ConnectionPhase.ERROR -> BlueyColors.Crimson
        else -> BlueyColors.TextMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(statusDotColor, CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "BLUEY HUD",
                    color = BlueyColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = if (state.displayAddress.isNotBlank()) {
                        "${state.displayAddress} · ${state.activeProviderSummary}"
                    } else {
                        "Not paired · Tap QR to link"
                    },
                    color = BlueyColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isConnected) {
                val frozen = state.isFrozen == true
                Surface(
                    color = if (frozen) BlueyColors.CrimsonDim else BlueyColors.SurfaceElevated,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(
                        1.dp,
                        if (frozen) BlueyColors.Crimson else BlueyColors.Hairline
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onToggleFreeze)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (frozen) Icons.Rounded.PlayArrow else Icons.Rounded.AcUnit,
                            contentDescription = null,
                            tint = if (frozen) BlueyColors.Crimson else BlueyColors.Cyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (frozen) "FROZEN" else "FREEZE",
                            color = if (frozen) Color(0xFFFCA5A5) else BlueyColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            } else {
                Surface(
                    color = BlueyColors.CyanDim,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, BlueyColors.Cyan),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onQuickScan)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = "Scan QR",
                            tint = BlueyColors.Cyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "PAIR QR",
                            color = BlueyColors.Cyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedTabBar(
    activeTab: CompanionTab,
    hasPendingApproval: Boolean,
    onSelect: (CompanionTab) -> Unit
) {
    Surface(
        color = BlueyColors.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BlueyColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TabPill(
                label = "HUD",
                icon = Icons.Rounded.Bolt,
                selected = activeTab == CompanionTab.HUD,
                alertDot = hasPendingApproval,
                onClick = { onSelect(CompanionTab.HUD) },
                modifier = Modifier.weight(1f)
            )
            TabPill(
                label = "Vision",
                icon = Icons.Rounded.DesktopWindows,
                selected = activeTab == CompanionTab.VISION,
                alertDot = false,
                onClick = { onSelect(CompanionTab.VISION) },
                modifier = Modifier.weight(1f)
            )
            TabPill(
                label = "Link",
                icon = Icons.Rounded.Hub,
                selected = activeTab == CompanionTab.LINK,
                alertDot = false,
                onClick = { onSelect(CompanionTab.LINK) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    alertDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) BlueyColors.CyanDim else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        border = if (selected) BorderStroke(1.dp, BlueyColors.Cyan.copy(alpha = 0.65f)) else null,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) BlueyColors.Cyan else BlueyColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (selected) BlueyColors.TextPrimary else BlueyColors.TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
            if (alertDot) {
                Spacer(Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(BlueyColors.Crimson, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun HudCommandTab(
    state: CompanionUiState,
    onSelectLane: (String) -> Unit,
    onSendPrompt: (String) -> Unit,
    onApprove: () -> Unit,
    onDismissApproval: () -> Unit,
    onOpenQr: () -> Unit,
    onMaximizeFace: () -> Unit,
    onClearChat: () -> Unit
) {
    var promptText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isConnected = state.connectionPhase == ConnectionPhase.CONNECTED

    LaunchedEffect(state.chatHistory.size) {
        if (state.chatHistory.isNotEmpty()) {
            listState.animateScrollToItem(state.chatHistory.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = BlueyColors.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                1.dp,
                when (state.faceMood) {
                    FaceMood.THINKING -> BlueyColors.Violet.copy(alpha = 0.70f)
                    FaceMood.ALERT -> BlueyColors.Amber
                    FaceMood.FROZEN -> BlueyColors.Crimson
                    FaceMood.IDLE -> BlueyColors.Hairline
                    FaceMood.SLEEPING -> BlueyColors.Hairline
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BlueyFaceCanvas(
                        mouseX = state.mouseX,
                        mouseY = state.mouseY,
                        mood = state.faceMood,
                        modifier = Modifier
                            .width(122.dp)
                            .height(100.dp)
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val moodLabel = when (state.faceMood) {
                            FaceMood.SLEEPING -> "STANDBY"
                            FaceMood.IDLE -> "ONLINE · SMOOTH SYNC"
                            FaceMood.THINKING -> "WORKING IN BACKGROUND"
                            FaceMood.ALERT -> "APPROVAL NEEDED"
                            FaceMood.FROZEN -> "SAFETY LOCKED"
                        }
                        val moodColor = when (state.faceMood) {
                            FaceMood.SLEEPING -> BlueyColors.TextMuted
                            FaceMood.IDLE -> BlueyColors.Cyan
                            FaceMood.THINKING -> BlueyColors.Violet
                            FaceMood.ALERT -> BlueyColors.Amber
                            FaceMood.FROZEN -> BlueyColors.Crimson
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(text = moodLabel, color = moodColor)

                            Surface(
                                color = BlueyColors.SurfaceElevated,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, BlueyColors.Hairline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onMaximizeFace)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = "Maximize Face in Landscape",
                                    tint = BlueyColors.Cyan,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(18.dp)
                                )
                            }
                        }

                        Text(
                            text = if (state.isAgentThinking) {
                                state.agentProgress.ifBlank { "Bluey is executing your task…" }
                            } else {
                                state.lastMessage
                            },
                            color = BlueyColors.TextPrimary,
                            fontSize = 12.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "XY ${"%.2f".format(Locale.US, state.mouseX)}, ${"%.2f".format(Locale.US, state.mouseY)}",
                                color = BlueyColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                            if (state.lastLane.isNotBlank()) {
                                Text(
                                    text = "· ${state.lastLane.uppercase(Locale.US)}",
                                    color = BlueyColors.Cyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            state.lastLatencyMs?.let { ms ->
                                Text(
                                    text = "· ${ms}ms",
                                    color = BlueyColors.Emerald,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                if (state.isAgentThinking) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        color = BlueyColors.Violet,
                        trackColor = BlueyColors.VioletDim,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                    if (state.activeRacers.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.activeRacers.forEach { racer ->
                                Surface(
                                    color = BlueyColors.VioletDim,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = racer.substringAfterLast('/'),
                                        color = Color(0xFFDDD6FE),
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        state.pendingConfirmation?.let { pending ->
            ApprovalBanner(
                pending = pending,
                inFlight = state.isConfirmationInFlight,
                onApprove = onApprove,
                onCancel = onDismissApproval,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (state.chatHistory.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isConnected) "Ready for smooth desktop commands" else "Pair with your Lenovo LOQ",
                        color = BlueyColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isConnected) {
                            "Bluey smoothly glides the Windows cursor, settles on targets before clicking, and shows live progress."
                        } else {
                            "Open the Bluey LOQ Host dashboard on your laptop and scan the QR code to start."
                        },
                        color = BlueyColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                    if (!isConnected) {
                        Button(
                            onClick = onOpenQr,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BlueyColors.Cyan,
                                contentColor = Color(0xFF04131D)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Scan Host Pair QR", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SESSION FEED",
                    color = BlueyColors.TextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                IconButton(onClick = onClearChat, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Clear feed",
                        tint = BlueyColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.chatHistory, key = { it.id }) { entry ->
                    ChatBubble(
                        entry = entry,
                        onContinueTask = { onSendPrompt("continue") }
                    )
                }
            }
        }

        Surface(
            color = BlueyColors.Surface,
            border = BorderStroke(1.dp, BlueyColors.Hairline),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    laneOptions.forEach { (laneKey, label) ->
                        val selected = state.selectedLane == laneKey
                        Surface(
                            color = if (selected) BlueyColors.CyanDim else BlueyColors.Void,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) BlueyColors.Cyan else BlueyColors.Hairline
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onSelectLane(laneKey) }
                        ) {
                            Text(
                                text = label,
                                color = if (selected) BlueyColors.Cyan else BlueyColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val submit = {
                        if (promptText.isNotBlank() && isConnected && !state.isAgentThinking) {
                            onSendPrompt(promptText)
                            promptText = ""
                        }
                    }
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        placeholder = {
                            Text(
                                if (isConnected) "Command or ask Bluey…" else "Pair to send commands…",
                                fontSize = 13.5.sp,
                                color = BlueyColors.TextMuted
                            )
                        },
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        colors = tacticalFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )

                    val canSend = isConnected && !state.isAgentThinking && promptText.isNotBlank()
                    Surface(
                        color = if (canSend) BlueyColors.Cyan else BlueyColors.SurfaceElevated,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canSend, onClick = submit)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send",
                                tint = if (canSend) Color(0xFF04131D) else BlueyColors.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    entry: ChatEntry,
    onContinueTask: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (entry.isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = when {
                entry.isError -> BlueyColors.CrimsonDim
                entry.isUser -> BlueyColors.CyanDim
                else -> BlueyColors.SurfaceElevated
            },
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (entry.isUser) 14.dp else 4.dp,
                bottomEnd = if (entry.isUser) 4.dp else 14.dp
            ),
            border = BorderStroke(
                1.dp,
                when {
                    entry.isError -> BlueyColors.Crimson.copy(alpha = 0.7f)
                    entry.isUser -> BlueyColors.Cyan.copy(alpha = 0.45f)
                    else -> BlueyColors.Hairline
                }
            ),
            modifier = Modifier.fillMaxWidth(0.88f)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = entry.text,
                    color = BlueyColors.TextPrimary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
                if (entry.canContinue) {
                    Button(
                        onClick = onContinueTask,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlueyColors.CyanDim,
                            contentColor = BlueyColors.Cyan
                        ),
                        border = BorderStroke(1.dp, BlueyColors.Cyan),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Continue Task", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (entry.meta.isNotBlank()) {
                    Text(
                        text = entry.meta,
                        color = if (entry.isError) Color(0xFFFCA5A5) else BlueyColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ApprovalBanner(
    pending: PendingAction,
    inFlight: Boolean,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = BlueyColors.CrimsonDim,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, BlueyColors.Crimson),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFFCA5A5),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "HIGH-RISK ACTION APPROVAL",
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
            Text(
                text = "Window: ${pending.windowTitle.ifBlank { "Protected window" }}",
                color = BlueyColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = pending.actionType,
                color = Color(0xFFE2E8F0),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
            if (pending.summary.isNotBlank()) {
                Text(
                    text = pending.summary,
                    color = Color(0xFFFECACA),
                    fontSize = 12.sp
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Button(
                    onClick = onApprove,
                    enabled = pending.id.isNotBlank() && !inFlight,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueyColors.Crimson,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (inFlight) "Executing…" else "Approve & Run", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onCancel, enabled = !inFlight) {
                    Text("Decline", color = Color(0xFFFECACA))
                }
            }
        }
    }
}

@Composable
private fun VisionViewportTab(
    state: CompanionUiState,
    onCapture: () -> Unit,
    onPointTo: (Float, Float, String?) -> Unit,
    onHidePointer: () -> Unit,
    onScroll: (Int) -> Unit,
    onInvalidInput: (String) -> Unit
) {
    val isConnected = state.connectionPhase == ConnectionPhase.CONNECTED
    var pointX by remember { mutableStateOf("0.50") }
    var pointY by remember { mutableStateOf("0.50") }
    var hint by remember { mutableStateOf("") }

    // Smoothly interpolate live OS cursor and ghost pointer across the viewport
    val animMouseX by animateFloatAsState(
        targetValue = state.mouseX,
        animationSpec = tween(durationMillis = 65, easing = LinearEasing),
        label = "reticleMouseX"
    )
    val animMouseY by animateFloatAsState(
        targetValue = state.mouseY,
        animationSpec = tween(durationMillis = 65, easing = LinearEasing),
        label = "reticleMouseY"
    )
    val animPointerX by animateFloatAsState(
        targetValue = state.pointerX ?: animMouseX,
        animationSpec = tween(durationMillis = 90, easing = LinearEasing),
        label = "reticlePtrX"
    )
    val animPointerY by animateFloatAsState(
        targetValue = state.pointerY ?: animMouseY,
        animationSpec = tween(durationMillis = 90, easing = LinearEasing),
        label = "reticlePtrY"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TacticalCard(
            title = "DESKTOP VIEWPORT",
            trailing = {
                Text(
                    text = if (state.frameWidth > 0) "${state.frameWidth}×${state.frameHeight}" else "16:9",
                    color = BlueyColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        ) {
            val ratio = if (state.frameWidth > 0 && state.frameHeight > 0) {
                state.frameWidth.toFloat() / state.frameHeight.toFloat()
            } else {
                16f / 9f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio.coerceIn(1.1f, 2.2f))
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF04070E))
                    .border(1.dp, BlueyColors.Hairline, RoundedCornerShape(12.dp))
                    .pointerInput(isConnected, hint) {
                        detectTapGestures { offset ->
                            if (!isConnected) return@detectTapGestures
                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            pointX = "%.2f".format(Locale.US, nx)
                            pointY = "%.2f".format(Locale.US, ny)
                            onPointTo(nx, ny, hint.takeIf(String::isNotBlank))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (state.lastFrameBitmap != null) {
                    Image(
                        bitmap = state.lastFrameBitmap.asImageBitmap(),
                        contentDescription = "Desktop frame",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DesktopWindows,
                            contentDescription = null,
                            tint = BlueyColors.TextMuted,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "Tap Capture to inspect your LOQ screen",
                            color = BlueyColors.TextSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val mx = animMouseX * size.width
                    val my = animMouseY * size.height
                    val spotlightRadius = 56.dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                BlueyColors.Cyan.copy(alpha = 0.16f),
                                BlueyColors.Cyan.copy(alpha = 0f)
                            ),
                            center = Offset(mx, my),
                            radius = spotlightRadius
                        ),
                        radius = spotlightRadius,
                        center = Offset(mx, my)
                    )

                    val gridSpacing = 12.dp.toPx()
                    val firstGridX = (mx / gridSpacing).toInt() * gridSpacing
                    val firstGridY = (my / gridSpacing).toInt() * gridSpacing
                    var gridX = firstGridX - spotlightRadius
                    while (gridX <= firstGridX + spotlightRadius) {
                        var gridY = firstGridY - spotlightRadius
                        while (gridY <= firstGridY + spotlightRadius) {
                            val distance = (Offset(gridX, gridY) - Offset(mx, my)).getDistance()
                            if (distance < spotlightRadius) {
                                drawCircle(
                                    color = BlueyColors.Cyan.copy(
                                        alpha = 0.34f * (1f - distance / spotlightRadius)
                                    ),
                                    radius = 0.7.dp.toPx(),
                                    center = Offset(gridX, gridY)
                                )
                            }
                            gridY += gridSpacing
                        }
                        gridX += gridSpacing
                    }

                    drawCircle(
                        color = BlueyColors.Emerald,
                        radius = 4.5.dp.toPx(),
                        center = Offset(mx, my)
                    )
                    if (state.pointerX != null && state.pointerY != null) {
                        val px = animPointerX * size.width
                        val py = animPointerY * size.height
                        drawCircle(
                            color = BlueyColors.Cyan,
                            radius = 12.dp.toPx(),
                            center = Offset(px, py),
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = BlueyColors.Cyan,
                            radius = 3.dp.toPx(),
                            center = Offset(px, py)
                        )
                    }
                }
            }

            if (state.isFrameLoading) {
                LinearProgressIndicator(
                    color = BlueyColors.Cyan,
                    trackColor = BlueyColors.CyanDim,
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                )
            }

            if (state.activeWindowTitle.isNotBlank()) {
                Text(
                    text = "Active window: ${state.activeWindowTitle}",
                    color = BlueyColors.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = "Tap anywhere on the preview to smoothly glide the Windows cursor and blue ghost pointer there.",
                color = BlueyColors.TextMuted,
                fontSize = 11.5.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCapture,
                    enabled = isConnected && !state.isFrameLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueyColors.Cyan,
                        contentColor = Color(0xFF04131D)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Capture", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { onScroll(5) },
                    enabled = isConnected,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Scroll Up")
                }
                OutlinedButton(
                    onClick = { onScroll(-5) },
                    enabled = isConnected,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Scroll Down")
                }
            }
        }

        TacticalCard(title = "GHOST POINTER CONTROLS") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = pointX,
                    onValueChange = { pointX = it },
                    label = { Text("X (0.0 – 1.0)") },
                    singleLine = true,
                    colors = tacticalFieldColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = pointY,
                    onValueChange = { pointY = it },
                    label = { Text("Y (0.0 – 1.0)") },
                    singleLine = true,
                    colors = tacticalFieldColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = hint,
                onValueChange = { hint = it },
                label = { Text("Optional floating label on PC screen") },
                singleLine = true,
                colors = tacticalFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val x = pointX.toFloatOrNull()
                        val y = pointY.toFloatOrNull()
                        if (x == null || y == null || x !in 0f..1f || y !in 0f..1f) {
                            onInvalidInput("Coordinates X and Y must be between 0.0 and 1.0.")
                        } else {
                            onPointTo(x, y, hint.takeIf(String::isNotBlank))
                        }
                    },
                    enabled = isConnected,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueyColors.SurfaceElevated,
                        contentColor = BlueyColors.Cyan
                    ),
                    border = BorderStroke(1.dp, BlueyColors.Cyan.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Point To")
                }
                OutlinedButton(
                    onClick = onHidePointer,
                    enabled = isConnected,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Hide Pointer")
                }
            }
        }
    }
}

@Composable
private fun LinkControlTab(
    state: CompanionUiState,
    onPairUrlChange: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onScanQr: () -> Unit,
    onSelectProvider: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onApplyModel: () -> Unit
) {
    val isConnected = state.connectionPhase == ConnectionPhase.CONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TacticalCard(
            title = "HOST PAIRING",
            trailing = {
                StatusBadge(
                    text = state.connectionPhase.name,
                    color = when (state.connectionPhase) {
                        ConnectionPhase.CONNECTED -> BlueyColors.Emerald
                        ConnectionPhase.CONNECTING -> BlueyColors.Amber
                        ConnectionPhase.ERROR -> BlueyColors.Crimson
                        ConnectionPhase.DISCONNECTED -> BlueyColors.TextMuted
                    }
                )
            }
        ) {
            Text(
                text = state.connectionMessage,
                color = BlueyColors.TextSecondary,
                fontSize = 12.5.sp
            )

            Button(
                onClick = onScanQr,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlueyColors.Cyan,
                    contentColor = Color(0xFF04131D)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Scan Pair QR from LOQ Web UI", fontWeight = FontWeight.Bold)
            }

            OutlinedTextField(
                value = state.pairUrlInput,
                onValueChange = onPairUrlChange,
                label = { Text("Pair URL (masked on screen)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = tacticalFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onConnect,
                    enabled = state.connectionPhase != ConnectionPhase.CONNECTING,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueyColors.SurfaceElevated,
                        contentColor = BlueyColors.TextPrimary
                    ),
                    border = BorderStroke(1.dp, BlueyColors.Hairline),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isConnected) "Reconnect" else "Connect")
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = isConnected || state.connectionPhase == ConnectionPhase.CONNECTING,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Disconnect")
                }
            }
        }

        TacticalCard(
            title = "AI ROUTING OVERRIDE",
            trailing = {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = BlueyColors.Cyan,
                    modifier = Modifier.size(16.dp)
                )
            }
        ) {
            Text(
                text = "Active on host: ${state.activeProviderSummary}",
                color = BlueyColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (state.providerError.isNotBlank()) {
                Text(
                    text = state.providerError,
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                providerOptions.forEach { (key, label) ->
                    val selected = state.selectedProvider == key
                    Surface(
                        color = if (selected) BlueyColors.CyanDim else BlueyColors.Void,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) BlueyColors.Cyan else BlueyColors.Hairline
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = isConnected) { onSelectProvider(key) }
                    ) {
                        Text(
                            text = label,
                            color = when {
                                !isConnected -> BlueyColors.TextMuted
                                selected -> BlueyColors.Cyan
                                else -> BlueyColors.TextSecondary
                            },
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            if (state.selectedProvider != "auto") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = state.modelOverride,
                        onValueChange = onModelChange,
                        label = { Text("Optional exact model ID") },
                        singleLine = true,
                        colors = tacticalFieldColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = onApplyModel,
                        enabled = isConnected,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlueyColors.Cyan,
                            contentColor = Color(0xFF04131D)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Apply", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Text(
                    text = "Auto Racer uses the Vision, Tools, Reasoning & Simple queues configured in your LOQ Web Dashboard.",
                    color = BlueyColors.TextMuted,
                    fontSize = 11.5.sp
                )
            }
        }

        TacticalCard(title = "TELEMETRY & EVENT LOG") {
            if (state.actionLog.isEmpty()) {
                Text(
                    text = "No host events recorded yet.",
                    color = BlueyColors.TextMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(BlueyColors.Void)
                        .border(1.dp, BlueyColors.Hairline, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    state.actionLog.takeLast(14).reversed().forEach { line ->
                        Text(
                            text = line,
                            color = BlueyColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TacticalCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        color = BlueyColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BlueyColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = BlueyColors.Cyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun StatusBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun tacticalFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = BlueyColors.Cyan,
    unfocusedBorderColor = BlueyColors.Hairline,
    focusedTextColor = BlueyColors.TextPrimary,
    unfocusedTextColor = BlueyColors.TextPrimary,
    focusedContainerColor = BlueyColors.Void,
    unfocusedContainerColor = BlueyColors.Void,
    focusedLabelColor = BlueyColors.Cyan,
    unfocusedLabelColor = BlueyColors.TextSecondary,
    cursorColor = BlueyColors.Cyan
)

@Composable
private fun MaximizedLandscapeFaceHud(
    state: CompanionUiState,
    onMinimize: () -> Unit,
    onToggleFreeze: () -> Unit,
    onApprove: () -> Unit,
    onDismissApproval: () -> Unit
) {
    val isConnected = state.connectionPhase == ConnectionPhase.CONNECTED
    val frozen = state.isFrozen == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0C152B), BlueyColors.Void)
                )
            )
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        BlueyFaceCanvas(
            mouseX = state.mouseX,
            mouseY = state.mouseY,
            mood = state.faceMood,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 12.dp)
        )

        Row(
            modifier = Modifier.align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val badgeColor = when (state.faceMood) {
                FaceMood.SLEEPING -> BlueyColors.TextMuted
                FaceMood.IDLE -> BlueyColors.Cyan
                FaceMood.THINKING -> BlueyColors.Violet
                FaceMood.ALERT -> BlueyColors.Amber
                FaceMood.FROZEN -> BlueyColors.Crimson
            }
            val badgeText = when (state.faceMood) {
                FaceMood.SLEEPING -> "STANDBY"
                FaceMood.IDLE -> "LIVE · ${state.displayAddress}"
                FaceMood.THINKING -> "WORKING · ${"%.1fs".format(Locale.US, state.thinkingElapsedMs / 1000f)}"
                FaceMood.ALERT -> "APPROVAL NEEDED"
                FaceMood.FROZEN -> "SAFETY LOCKED"
            }
            StatusBadge(text = badgeText, color = badgeColor)

            Text(
                text = "XY ${"%.2f".format(Locale.US, state.mouseX)}, ${"%.2f".format(Locale.US, state.mouseY)}",
                color = BlueyColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
        }

        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isConnected) {
                Surface(
                    color = if (frozen) BlueyColors.CrimsonDim else BlueyColors.Surface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, if (frozen) BlueyColors.Crimson else BlueyColors.Hairline),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onToggleFreeze)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (frozen) Icons.Rounded.PlayArrow else Icons.Rounded.AcUnit,
                            contentDescription = null,
                            tint = if (frozen) BlueyColors.Crimson else BlueyColors.Cyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (frozen) "FROZEN" else "FREEZE",
                            color = if (frozen) Color(0xFFFCA5A5) else BlueyColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Surface(
                color = BlueyColors.CyanDim.copy(alpha = 0.92f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, BlueyColors.Cyan),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onMinimize)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FullscreenExit,
                        contentDescription = "Minimize to normal view",
                        tint = BlueyColors.Cyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Minimize",
                        color = BlueyColors.Cyan,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (state.isBackgroundWorking) {
            Surface(
                color = BlueyColors.VioletDim.copy(alpha = 0.90f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, BlueyColors.Violet.copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Loader3Spinner(
                        color = BlueyColors.Cyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = state.agentProgress.ifBlank { "Bluey working in background…" },
                        color = BlueyColors.TextPrimary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        state.pendingConfirmation?.let { pending ->
            ApprovalBanner(
                pending = pending,
                inFlight = state.isConfirmationInFlight,
                onApprove = onApprove,
                onCancel = onDismissApproval,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.75f)
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}