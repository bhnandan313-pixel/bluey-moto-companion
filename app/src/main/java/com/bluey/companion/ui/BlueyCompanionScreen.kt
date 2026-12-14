package com.bluey.companion.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.bluey.companion.network.PendingAction
import com.bluey.companion.viewmodel.CompanionUiState
import com.bluey.companion.viewmodel.CompanionViewModel
import com.bluey.companion.viewmodel.ConnectionPhase

private val providerOptions = listOf(
    "openrouter" to "OpenRouter",
    "ollama" to "Ollama",
    "antigravity" to "Antigravity"
)

@Composable
fun BlueyCompanionScreen(
    viewModel: CompanionViewModel,
    uiState: CompanionUiState
) {
    val context = LocalContext.current
    var agentPrompt by remember { mutableStateOf("") }
    var pointX by remember { mutableStateOf("0.5") }
    var pointY by remember { mutableStateOf("0.5") }
    var pointHint by remember { mutableStateOf("") }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.setScannerVisible(true)
        else viewModel.reportIssue("Camera permission is needed to scan a Pair QR code.")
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
            .background(Color(0xFF0B0B0F))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Bluey Moto Companion",
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )

        PairingSection(
            state = uiState,
            onPairUrlChange = viewModel::updatePairUrl,
            onConnect = viewModel::connect,
            onDisconnect = viewModel::disconnect,
            onScan = {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) viewModel.setScannerVisible(true)
                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        )

        SectionCard(title = "Desktop preview") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlueyFaceCanvas(
                    mouseX = uiState.mouseX,
                    mouseY = uiState.mouseY,
                    isSpeaking = uiState.isSpeaking,
                    modifier = Modifier
                        .width(150.dp)
                        .height(112.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    if (uiState.lastFrameBitmap != null) {
                        Image(
                            bitmap = uiState.lastFrameBitmap.asImageBitmap(),
                            contentDescription = "Desktop screen preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(Color.Black, RoundedCornerShape(8.dp))
                        )
                        Text(
                            "${uiState.frameMime} · ${uiState.frameWidth}×${uiState.frameHeight}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    } else {
                        Text("No desktop frame received yet.", color = Color(0xFFCBD5E1))
                    }
                    if (uiState.isFrameLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = viewModel::captureScreen,
                            enabled = uiState.connectionPhase == ConnectionPhase.CONNECTED
                        ) {
                            Text("Capture screen")
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Mouse ${"%.2f".format(uiState.mouseX)}, ${"%.2f".format(uiState.mouseY)}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when (uiState.isFrozen) {
                        true -> "Host is frozen"
                        false -> "Host is unfrozen"
                        null -> "Frozen state not yet received"
                    },
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = uiState.isFrozen == true,
                    onCheckedChange = viewModel::setFrozen,
                    enabled = uiState.connectionPhase == ConnectionPhase.CONNECTED
                )
            }
        }

        AgentSection(
            state = uiState,
            prompt = agentPrompt,
            onPromptChange = { agentPrompt = it },
            onSend = {
                viewModel.sendAgentTurn(agentPrompt)
                agentPrompt = ""
            },
            onProviderSelected = viewModel::selectProvider,
            onModelChange = viewModel::updateModelOverride,
            onApplyProvider = viewModel::applyProviderSelection
        )

        uiState.pendingConfirmation?.let { pending ->
            PendingApprovalSection(
                pending = pending,
                inFlight = uiState.isConfirmationInFlight,
                onApprove = viewModel::approvePendingAction,
                onCancel = viewModel::dismissPendingAction
            )
        }
        if (uiState.confirmationMessage.isNotBlank()) {
            Text(
                text = uiState.confirmationMessage,
                color = Color(0xFFFBBF24),
                fontSize = 13.sp
            )
        }

        SectionCard(title = "Recent activity") {
            Text(uiState.lastMessage, color = Color(0xFFCBD5E1), fontSize = 12.sp)
            uiState.actionLog.takeLast(6).forEach { entry ->
                Text(
                    text = "• $entry",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = pointX,
                    onValueChange = { pointX = it },
                    label = { Text("x · 0–1") },
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
                OutlinedTextField(
                    value = pointY,
                    onValueChange = { pointY = it },
                    label = { Text("y · 0–1") },
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
                OutlinedTextField(
                    value = pointHint,
                    onValueChange = { pointHint = it },
                    label = { Text("Optional hint") },
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedButton(
                    onClick = {
                        val x = pointX.toFloatOrNull()
                        val y = pointY.toFloatOrNull()
                        if (x == null || y == null || x !in 0f..1f || y !in 0f..1f) {
                            viewModel.reportIssue("point_to coordinates must each be between 0 and 1.")
                        } else {
                            viewModel.sendPointTo(x, y, pointHint.takeIf(String::isNotBlank))
                        }
                    },
                    enabled = uiState.connectionPhase == ConnectionPhase.CONNECTED
                ) {
                    Text("Point to")
                }
                OutlinedButton(
                    onClick = viewModel::hidePointer,
                    enabled = uiState.connectionPhase == ConnectionPhase.CONNECTED
                ) {
                    Text("Hide")
                }
            }
        }
    }
}

@Composable
private fun PairingSection(
    state: CompanionUiState,
    onPairUrlChange: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onScan: () -> Unit
) {
    SectionCard(title = "Pairing & connection") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(connectionColor(state.connectionPhase), RoundedCornerShape(50))
            )
            Spacer(Modifier.width(8.dp))
            Text(
                connectionLabel(state.connectionPhase),
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
            if (state.displayAddress.isNotBlank()) {
                Text(" · ${state.displayAddress}", color = Color(0xFF94A3B8), fontSize = 12.sp)
            }
        }
        Text(state.connectionMessage, color = Color(0xFFCBD5E1), fontSize = 12.sp)
        OutlinedTextField(
            value = state.pairUrlInput,
            onValueChange = onPairUrlChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Host Pair URL (kept private)") },
            supportingText = { Text("The URL contains a per-run token and is masked on screen.") },
            visualTransformation = PasswordVisualTransformation()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onConnect,
                enabled = state.connectionPhase != ConnectionPhase.CONNECTING
            ) {
                Text(if (state.connectionPhase == ConnectionPhase.CONNECTED) "Reconnect" else "Connect")
            }
            OutlinedButton(
                onClick = onDisconnect,
                enabled = state.connectionPhase == ConnectionPhase.CONNECTED ||
                    state.connectionPhase == ConnectionPhase.CONNECTING
            ) {
                Text("Disconnect")
            }
            OutlinedButton(onClick = onScan) { Text("Scan Pair QR") }
        }
    }
}

@Composable
private fun AgentSection(
    state: CompanionUiState,
    prompt: String,
    onPromptChange: (String) -> Unit,
    onSend: () -> Unit,
    onProviderSelected: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onApplyProvider: () -> Unit
) {
    SectionCard(title = "Agent") {
        Text("Provider", color = Color(0xFFCBD5E1), fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            providerOptions.forEach { (provider, label) ->
                FilterChip(
                    selected = state.selectedProvider == provider,
                    onClick = { onProviderSelected(provider) },
                    enabled = state.connectionPhase == ConnectionPhase.CONNECTED,
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.modelOverride,
                onValueChange = onModelChange,
                label = { Text("Optional model") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onApplyProvider,
                enabled = state.connectionPhase == ConnectionPhase.CONNECTED
            ) { Text("Apply") }
        }
        Text(state.providerMessage, color = Color(0xFF94A3B8), fontSize = 11.sp)
        OutlinedTextField(
            value = prompt,
            onValueChange = onPromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Prompt the LOQ agent") },
            minLines = 1,
            maxLines = 3
        )
        Button(
            onClick = onSend,
            enabled = prompt.isNotBlank() &&
                !state.isAgentThinking &&
                state.connectionPhase == ConnectionPhase.CONNECTED
        ) {
            Text("Send agent_turn")
        }
        if (state.isAgentThinking) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                state.agentProgress.ifBlank { "Waiting for agent_result…" },
                color = Color(0xFFFBBF24),
                fontSize = 12.sp
            )
        }
        if (state.agentReply.isNotBlank()) {
            Text(state.agentReply, color = Color.White, fontSize = 13.sp)
        }
    }
}

@Composable
private fun PendingApprovalSection(
    pending: PendingAction,
    inFlight: Boolean,
    onApprove: () -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        color = Color(0xFF3B1D1D),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("EXPLICIT APPROVAL REQUIRED", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
            Text("Target window: ${pending.windowTitle.ifBlank { "Unknown window" }}", color = Color.White)
            Text("Requested action: ${pending.actionType}", color = Color.White)
            Text(pending.summary, color = Color(0xFFE2E8F0))
            Text(
                "The host will run this only after you approve. Approval is sent once.",
                color = Color(0xFFFECACA),
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onApprove,
                    enabled = pending.id.isNotBlank() && !inFlight
                ) {
                    Text(if (inFlight) "Waiting…" else "Approve & Run")
                }
                TextButton(onClick = onCancel, enabled = !inFlight) { Text("Cancel") }
            }
            if (pending.id.isBlank()) {
                Text(
                    "Host omitted the pending ID; approval is unavailable. Cancel locally or request again.",
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = Color(0xE6111827),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

private fun connectionLabel(phase: ConnectionPhase): String = when (phase) {
    ConnectionPhase.DISCONNECTED -> "Disconnected"
    ConnectionPhase.CONNECTING -> "Connecting"
    ConnectionPhase.CONNECTED -> "Connected"
    ConnectionPhase.ERROR -> "Connection error"
}

private fun connectionColor(phase: ConnectionPhase): Color = when (phase) {
    ConnectionPhase.DISCONNECTED -> Color(0xFF64748B)
    ConnectionPhase.CONNECTING -> Color(0xFFFBBF24)
    ConnectionPhase.CONNECTED -> Color(0xFF22C55E)
    ConnectionPhase.ERROR -> Color(0xFFEF4444)
}
