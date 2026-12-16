package com.bluey.companion.viewmodel

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bluey.companion.network.CompanionSocket
import com.bluey.companion.network.HostEvent
import com.bluey.companion.network.HostWebSocketClient
import com.bluey.companion.network.PairingUrl
import com.bluey.companion.network.PairingUrlException
import com.bluey.companion.network.PendingAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

enum class ConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

enum class CompanionTab {
    HUD,
    VISION,
    LINK
}

enum class FaceMood {
    SLEEPING,
    IDLE,
    THINKING,
    ALERT,
    FROZEN
}

data class ChatEntry(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val meta: String = "",
    val isError: Boolean = false,
    val canContinue: Boolean = false
)

data class CompanionUiState(
    val activeTab: CompanionTab = CompanionTab.HUD,
    val pairUrlInput: String = "",
    val connectionPhase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val connectionMessage: String = "Scan the QR code from Bluey LOQ Host to pair.",
    val displayAddress: String = "",
    val isSecureConnection: Boolean = false,
    val selectedProvider: String = "auto",
    val modelOverride: String = "",
    val activeProviderSummary: String = "Auto Racer",
    val providerError: String = "",
    val selectedLane: String = "",
    val isAgentThinking: Boolean = false,
    val thinkingElapsedMs: Long = 0L,
    val pipelineStepIndex: Int = 0, // 0=idle, 1=route, 2=model, 3=cursor/tool, 4=verify
    val agentStage: String = "",
    val agentProgress: String = "",
    val activeRacers: List<String> = emptyList(),
    val lastLane: String = "",
    val lastWinner: String = "",
    val lastLatencyMs: Int? = null,
    val chatHistory: List<ChatEntry> = emptyList(),
    val pendingConfirmation: PendingAction? = null,
    val isConfirmationInFlight: Boolean = false,
    val confirmationMessage: String = "",
    val actionLog: List<String> = emptyList(),
    val mouseX: Float = 0.5f,
    val mouseY: Float = 0.5f,
    val pointerX: Float? = null,
    val pointerY: Float? = null,
    val isFrozen: Boolean? = null,
    val isFrameLoading: Boolean = false,
    val lastFrameBitmap: Bitmap? = null,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val frameMime: String = "",
    val activeWindowTitle: String = "",
    val showQrScanner: Boolean = false,
    val isFaceMaximized: Boolean = false,
    val lastMessage: String = "Ready to pair with Lenovo LOQ"
) {
    val isBackgroundWorking: Boolean
        get() = isAgentThinking || isFrameLoading || isConfirmationInFlight

    val faceMood: FaceMood
        get() = when {
            isFrozen == true -> FaceMood.FROZEN
            pendingConfirmation != null -> FaceMood.ALERT
            isBackgroundWorking -> FaceMood.THINKING
            connectionPhase == ConnectionPhase.CONNECTED -> FaceMood.IDLE
            else -> FaceMood.SLEEPING
        }
}

class CompanionViewModel(
    clientFactory: ((HostEvent) -> Unit) -> CompanionSocket = { callback ->
        HostWebSocketClient(callback)
    }
) : ViewModel() {

    private val _uiState = MutableStateFlow(CompanionUiState())
    val uiState: StateFlow<CompanionUiState> = _uiState.asStateFlow()

    private val client = clientFactory { event ->
        viewModelScope.launch(Dispatchers.Main.immediate) {
            handleHostEvent(event)
        }
    }

    private var pendingProvider: String? = null
    private var awaitingConfirmationResult = false
    private val attemptedApprovals = mutableSetOf<String>()
    private val frameGeneration = AtomicLong(0)
    private var workingTimerJob: Job? = null

    private fun startWorkingTimer() {
        workingTimerJob?.cancel()
        val startMs = System.currentTimeMillis()
        workingTimerJob = viewModelScope.launch(Dispatchers.Main.immediate) {
            while (true) {
                _uiState.update { it.copy(thinkingElapsedMs = System.currentTimeMillis() - startMs) }
                delay(100L)
            }
        }
    }

    private fun stopWorkingTimer() {
        workingTimerJob?.cancel()
        workingTimerJob = null
    }

    private fun stageToPipelineIndex(stage: String): Int = when (stage) {
        "sending", "routed" -> 1
        "model_race", "model_fallback", "model_won", "thinking" -> 2
        "moving_cursor", "clicking", "tool_call" -> 3
        "tool_result", "verifying" -> 4
        else -> 2
    }

    private fun handleHostEvent(event: HostEvent) {
        when (event) {
            HostEvent.Connected -> _uiState.update {
                it.copy(
                    connectionPhase = ConnectionPhase.CONNECTED,
                    connectionMessage = "Live telemetry & smooth cursor link active.",
                    showQrScanner = false,
                    activeTab = CompanionTab.HUD,
                    lastMessage = "Connected to ${it.displayAddress}",
                    actionLog = appendLog(it.actionLog, "Connected to ${it.displayAddress}")
                )
            }

            is HostEvent.ConnectionClosed -> {
                stopWorkingTimer()
                awaitingConfirmationResult = false
                pendingProvider = null
                val pairingRejected = event.code == 4001 || event.code == 1008
                if (pairingRejected) client.disconnect()
                _uiState.update {
                    val approvalInterrupted = it.isConfirmationInFlight || it.pendingConfirmation != null
                    val approvalMsg = if (approvalInterrupted) {
                        "Connection closed while approval was pending. Request the action again."
                    } else {
                        it.confirmationMessage
                    }
                    it.copy(
                        pairUrlInput = if (pairingRejected) "" else it.pairUrlInput,
                        displayAddress = if (pairingRejected) "" else it.displayAddress,
                        isSecureConnection = if (pairingRejected) false else it.isSecureConnection,
                        connectionPhase = if (pairingRejected) ConnectionPhase.ERROR else ConnectionPhase.DISCONNECTED,
                        connectionMessage = if (pairingRejected) {
                            "Host restarted — scan its new QR code to re-pair."
                        } else {
                            "Disconnected from host (${event.code})."
                        },
                        isAgentThinking = false,
                        thinkingElapsedMs = 0L,
                        pipelineStepIndex = 0,
                        isFrameLoading = false,
                        activeRacers = emptyList(),
                        pendingConfirmation = null,
                        isConfirmationInFlight = false,
                        confirmationMessage = approvalMsg,
                        lastMessage = "Session closed (${event.code}).",
                        actionLog = appendLog(it.actionLog, "Closed (${event.code})")
                    )
                }
            }

            is HostEvent.ConnectionFailed -> {
                stopWorkingTimer()
                awaitingConfirmationResult = false
                pendingProvider = null
                if (event.pairingRejected) client.disconnect()
                _uiState.update {
                    val approvalInterrupted = it.isConfirmationInFlight || it.pendingConfirmation != null
                    val approvalMsg = if (approvalInterrupted) {
                        "Connection lost during pending approval. Action was not retried."
                    } else {
                        it.confirmationMessage
                    }
                    it.copy(
                        pairUrlInput = if (event.pairingRejected) "" else it.pairUrlInput,
                        displayAddress = if (event.pairingRejected) "" else it.displayAddress,
                        isSecureConnection = if (event.pairingRejected) false else it.isSecureConnection,
                        connectionPhase = ConnectionPhase.ERROR,
                        connectionMessage = if (event.pairingRejected) {
                            "Host restarted — scan its new QR code to re-pair."
                        } else {
                            event.message
                        },
                        isAgentThinking = false,
                        thinkingElapsedMs = 0L,
                        pipelineStepIndex = 0,
                        isFrameLoading = false,
                        activeRacers = emptyList(),
                        pendingConfirmation = null,
                        isConfirmationInFlight = false,
                        confirmationMessage = approvalMsg,
                        lastMessage = if (event.pairingRejected) {
                            "Pairing credentials rejected. Scan the current host QR."
                        } else {
                            event.message
                        },
                        actionLog = appendLog(
                            it.actionLog,
                            if (event.pairingRejected) {
                                "Host rejected the saved pairing URL; scan a new QR."
                            } else {
                                event.message
                            }
                        )
                    )
                }
            }

            is HostEvent.MouseMoved -> _uiState.update {
                it.copy(
                    mouseX = event.x,
                    mouseY = event.y,
                    // Keep ghost pointer synced visually when Bluey is actively moving the cursor
                    pointerX = if (it.isAgentThinking) event.x else it.pointerX,
                    pointerY = if (it.isAgentThinking) event.y else it.pointerY
                )
            }

            is HostEvent.ScreenFrameReceived -> receiveFrame(event)

            is HostEvent.Acknowledgement -> _uiState.update {
                val msg = "${event.command}: ${event.status.ifBlank { "ok" }}"
                it.copy(
                    pointerX = if (event.command == "hide_pointer") null else it.pointerX,
                    pointerY = if (event.command == "hide_pointer") null else it.pointerY,
                    lastMessage = msg
                )
            }

            is HostEvent.PointerResult -> _uiState.update {
                val msg = if (event.status == "frozen") {
                    "Pointer blocked: host input is frozen."
                } else {
                    "Pointer ${event.command}: ${event.status}"
                }
                it.copy(lastMessage = msg, actionLog = appendLog(it.actionLog, msg))
            }

            is HostEvent.FrozenStatus -> _uiState.update {
                val msg = if (event.frozen) "Host input FROZEN." else "Host input active."
                it.copy(
                    isFrozen = event.frozen,
                    lastMessage = msg,
                    actionLog = appendLog(it.actionLog, msg)
                )
            }

            is HostEvent.ProviderStatus -> {
                val ok = event.status == "ok" || event.status == "success"
                val resolved = event.provider.ifBlank { pendingProvider.orEmpty() }
                pendingProvider = null
                _uiState.update {
                    it.copy(
                        selectedProvider = if (ok && resolved.isNotBlank()) resolved else it.selectedProvider,
                        activeProviderSummary = if (ok) {
                            formatProviderSummary(resolved.ifBlank { it.selectedProvider }, event.model)
                        } else {
                            it.activeProviderSummary
                        },
                        providerError = if (ok) "" else event.error.ifBlank { "Provider update failed." },
                        lastMessage = if (ok) {
                            "Routing: ${formatProviderSummary(resolved, event.model)}"
                        } else {
                            "Provider error: ${event.error}"
                        },
                        actionLog = appendLog(
                            it.actionLog,
                            if (ok) "Provider -> $resolved / ${event.model}" else "Provider error: ${event.error}"
                        )
                    )
                }
            }

            is HostEvent.AgentProgress -> {
                if (workingTimerJob == null) startWorkingTimer()
                val friendlyProgress = when (event.stage) {
                    "moving_cursor" -> "Gliding cursor smoothly to target…"
                    "clicking" -> "Hover settled — executing click…"
                    "verifying" -> "Verifying screen state…"
                    else -> event.message
                }
                _uiState.update {
                    it.copy(
                        isAgentThinking = true,
                        pipelineStepIndex = stageToPipelineIndex(event.stage),
                        agentStage = event.stage,
                        agentProgress = friendlyProgress,
                        lastLane = event.lane.ifBlank { it.lastLane },
                        activeRacers = if (event.racers.isNotEmpty()) event.racers else it.activeRacers,
                        lastWinner = event.winner.ifBlank { it.lastWinner },
                        lastLatencyMs = event.latencyMs ?: it.lastLatencyMs,
                        lastMessage = friendlyProgress,
                        actionLog = appendLog(it.actionLog, friendlyProgress)
                    )
                }
            }

            is HostEvent.AgentResult -> {
                stopWorkingTimer()
                _uiState.update { state ->
                    val needsApproval = event.status == "needs_confirmation"
                    val winnerLabel = if (event.provider.isNotBlank() && event.model.isNotBlank()) {
                        "${event.provider}/${event.model}"
                    } else {
                        state.lastWinner
                    }
                    val metaParts = buildList {
                        if (event.lane.isNotBlank()) add(event.lane.uppercase(Locale.US))
                        if (winnerLabel.isNotBlank()) add(winnerLabel.substringAfterLast('/'))
                        event.latencyMs?.let { add("${it}ms") }
                        event.toolCalls?.takeIf { it > 0 }?.let { add("$it tool${if (it == 1) "" else "s"}") }
                    }.joinToString(" · ")

                    val hitStepLimit = event.reply.contains("safety limit", ignoreCase = true) ||
                        event.reply.contains("step limit", ignoreCase = true)

                    val updatedChat = when {
                        needsApproval -> state.chatHistory
                        event.status == "error" -> appendChat(
                            state.chatHistory,
                            ChatEntry(
                                isUser = false,
                                text = event.error.ifBlank { "Agent request failed." },
                                meta = "ERROR",
                                isError = true
                            )
                        )
                        else -> appendChat(
                            state.chatHistory,
                            ChatEntry(
                                isUser = false,
                                text = event.reply.ifBlank { "Done (${event.status})." },
                                meta = metaParts,
                                canContinue = hitStepLimit
                            )
                        )
                    }

                    state.copy(
                        isAgentThinking = false,
                        thinkingElapsedMs = 0L,
                        pipelineStepIndex = 0,
                        agentStage = "",
                        agentProgress = "",
                        activeRacers = emptyList(),
                        lastLane = event.lane.ifBlank { state.lastLane },
                        lastWinner = winnerLabel,
                        lastLatencyMs = event.latencyMs ?: state.lastLatencyMs,
                        chatHistory = updatedChat,
                        pendingConfirmation = event.pendingAction.takeIf { needsApproval },
                        confirmationMessage = if (needsApproval && event.pendingAction?.id.isNullOrBlank()) {
                            "Host omitted approval ID; action cannot be approved."
                        } else {
                            ""
                        },
                        lastMessage = when {
                            needsApproval -> "Approval required for high-risk window."
                            event.status == "error" -> event.error.ifBlank { "Agent error." }
                            else -> "Completed (${metaParts.ifBlank { event.status }})"
                        },
                        actionLog = appendLog(
                            state.actionLog,
                            if (needsApproval) "Approval paused: ${event.pendingAction?.actionType}"
                            else "Result [${event.status}] $metaParts"
                        )
                    )
                }
            }

            is HostEvent.ActionResult -> _uiState.update {
                val msg = event.error.ifBlank { "Action ${event.action}: ${event.status}" }
                it.copy(lastMessage = msg, actionLog = appendLog(it.actionLog, msg))
            }

            is HostEvent.ConfirmationResult -> {
                stopWorkingTimer()
                awaitingConfirmationResult = false
                val message = when {
                    event.contextChanged -> "Approval expired: active window changed on LOQ."
                    event.status == "expired" ||
                        event.error.contains("expired", ignoreCase = true) ||
                        event.error.contains("not found", ignoreCase = true) ->
                        "Approval expired. Request the action again."
                    event.error.isNotBlank() -> "Approval error: ${event.error}"
                    event.resultStatus.isNotBlank() -> "Approved action executed (${event.resultStatus})."
                    else -> "Approval result: ${event.status.ifBlank { "done" }}"
                }
                _uiState.update {
                    it.copy(
                        isConfirmationInFlight = false,
                        thinkingElapsedMs = 0L,
                        pendingConfirmation = null,
                        confirmationMessage = message,
                        chatHistory = appendChat(
                            it.chatHistory,
                            ChatEntry(
                                isUser = false,
                                text = message,
                                meta = "APPROVAL",
                                isError = event.contextChanged || event.error.isNotBlank()
                            )
                        ),
                        lastMessage = message,
                        actionLog = appendLog(it.actionLog, message)
                    )
                }
            }

            is HostEvent.ServerError -> {
                stopWorkingTimer()
                val wasConfirming = awaitingConfirmationResult
                if (wasConfirming) awaitingConfirmationResult = false
                val msg = "Host error: ${event.message}"
                _uiState.update {
                    it.copy(
                        isAgentThinking = false,
                        thinkingElapsedMs = 0L,
                        pipelineStepIndex = 0,
                        isFrameLoading = false,
                        activeRacers = emptyList(),
                        isConfirmationInFlight = if (wasConfirming) false else it.isConfirmationInFlight,
                        pendingConfirmation = if (wasConfirming) null else it.pendingConfirmation,
                        confirmationMessage = if (wasConfirming) msg else it.confirmationMessage,
                        lastMessage = msg,
                        actionLog = appendLog(it.actionLog, msg)
                    )
                }
            }

            is HostEvent.MalformedResponse -> _uiState.update {
                it.copy(
                    isFrameLoading = false,
                    lastMessage = event.message,
                    actionLog = appendLog(it.actionLog, event.message)
                )
            }

            is HostEvent.UnsupportedResponse -> _uiState.update {
                val msg = "Unsupported host message: ${event.type}"
                it.copy(lastMessage = msg, actionLog = appendLog(it.actionLog, msg))
            }
        }
    }

    fun selectTab(tab: CompanionTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectLane(lane: String) {
        _uiState.update { it.copy(selectedLane = lane) }
    }

    fun updatePairUrl(value: String) {
        _uiState.update { it.copy(pairUrlInput = value) }
    }

    fun updateModelOverride(model: String) {
        _uiState.update { it.copy(modelOverride = model) }
    }

    fun connect(pairUrlInput: String? = null) {
        val source = (pairUrlInput ?: _uiState.value.pairUrlInput).trim()
        val parsed = try {
            PairingUrl.parse(source)
        } catch (error: PairingUrlException) {
            client.disconnect()
            stopWorkingTimer()
            awaitingConfirmationResult = false
            pendingProvider = null
            _uiState.update {
                it.copy(
                    pairUrlInput = source,
                    connectionPhase = ConnectionPhase.ERROR,
                    showQrScanner = false,
                    connectionMessage = error.message ?: "Invalid host Pair URL.",
                    isAgentThinking = false,
                    thinkingElapsedMs = 0L,
                    pipelineStepIndex = 0,
                    isFrameLoading = false,
                    pendingConfirmation = null,
                    isConfirmationInFlight = false,
                    lastMessage = error.message ?: "Invalid host Pair URL."
                )
            }
            return
        }

        awaitingConfirmationResult = false
        pendingProvider = null
        _uiState.update {
            it.copy(
                pairUrlInput = source,
                connectionPhase = ConnectionPhase.CONNECTING,
                connectionMessage = "Connecting to ${parsed.displayAddress}…",
                displayAddress = parsed.displayAddress,
                isSecureConnection = parsed.isSecure,
                showQrScanner = false,
                isAgentThinking = false,
                thinkingElapsedMs = 0L,
                pipelineStepIndex = 0,
                isFrameLoading = false,
                pendingConfirmation = null,
                isConfirmationInFlight = false,
                lastMessage = "Connecting to ${parsed.displayAddress}…"
            )
        }
        client.connect(parsed)
    }

    fun disconnect() {
        client.disconnect()
        stopWorkingTimer()
        awaitingConfirmationResult = false
        pendingProvider = null
        _uiState.update {
            it.copy(
                connectionPhase = ConnectionPhase.DISCONNECTED,
                connectionMessage = "Disconnected. Scan QR or tap Connect to resume.",
                isAgentThinking = false,
                thinkingElapsedMs = 0L,
                pipelineStepIndex = 0,
                isFrameLoading = false,
                activeRacers = emptyList(),
                pendingConfirmation = null,
                isConfirmationInFlight = false,
                lastMessage = "Disconnected.",
                actionLog = appendLog(it.actionLog, "Disconnected by user")
            )
        }
    }

    fun setScannerVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showQrScanner = visible,
                isFaceMaximized = if (visible) false else it.isFaceMaximized
            )
        }
    }

    fun setFaceMaximized(maximized: Boolean) {
        _uiState.update { it.copy(isFaceMaximized = maximized) }
    }

    fun reportIssue(message: String) {
        _uiState.update {
            it.copy(lastMessage = message, actionLog = appendLog(it.actionLog, message))
        }
    }

    fun selectProvider(provider: String, useOverride: Boolean = false) {
        if (provider !in SUPPORTED_PROVIDERS) return
        val current = _uiState.value
        if (current.connectionPhase != ConnectionPhase.CONNECTED) {
            reportIssue("Connect to the LOQ host before changing provider.")
            return
        }
        val modelArg = if (useOverride && provider != "auto") {
            current.modelOverride.trim().takeIf(String::isNotEmpty)
        } else {
            null
        }
        pendingProvider = provider
        _uiState.update {
            it.copy(
                providerError = "",
                modelOverride = if (provider == "auto") "" else it.modelOverride
            )
        }
        if (!client.setProvider(provider, modelArg)) {
            pendingProvider = null
            reportIssue("Could not queue provider change.")
        }
    }

    fun applyManualModelOverride() {
        val current = _uiState.value
        selectProvider(current.selectedProvider, useOverride = true)
    }

    fun sendAgentTurn(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val current = _uiState.value
        if (current.connectionPhase != ConnectionPhase.CONNECTED) {
            reportIssue("Connect to your Lenovo LOQ first.")
            return
        }
        val laneArg = current.selectedLane.takeIf(String::isNotBlank)
        if (!client.sendAgentTurn(clean, lane = laneArg)) {
            reportIssue("Could not queue prompt. Check connection.")
            return
        }
        startWorkingTimer()
        _uiState.update {
            it.copy(
                isAgentThinking = true,
                thinkingElapsedMs = 0L,
                pipelineStepIndex = 1,
                agentStage = "sending",
                agentProgress = if (laneArg != null) "Routing to ${laneArg.uppercase(Locale.US)}…" else "Routing task & starting smooth pipeline…",
                activeRacers = emptyList(),
                pendingConfirmation = null,
                confirmationMessage = "",
                chatHistory = appendChat(
                    it.chatHistory,
                    ChatEntry(
                        isUser = true,
                        text = clean,
                        meta = laneArg?.uppercase(Locale.US) ?: "AUTO"
                    )
                ),
                lastMessage = "Bluey working in background…",
                actionLog = appendLog(it.actionLog, "Sent prompt (${laneArg ?: "auto"})")
            )
        }
    }

    fun approvePendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        if (pending.id.isBlank()) {
            reportIssue("Cannot approve: host omitted approval ID.")
            return
        }
        if (!attemptedApprovals.add(pending.id)) {
            reportIssue("Approval already submitted.")
            return
        }
        val sent = client.sendConfirmAction(pending.id)
        awaitingConfirmationResult = sent
        if (sent) startWorkingTimer()
        _uiState.update {
            it.copy(
                pendingConfirmation = null,
                isConfirmationInFlight = sent,
                confirmationMessage = if (sent) "Approval sent once. Running on LOQ…" else "Approval could not be sent.",
                lastMessage = if (sent) "Approval sent." else "Approval failed to send.",
                actionLog = appendLog(it.actionLog, "confirm_action sent")
            )
        }
    }

    fun dismissPendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        attemptedApprovals.add(pending.id)
        _uiState.update {
            it.copy(
                pendingConfirmation = null,
                confirmationMessage = "Declined locally. Action was not executed.",
                lastMessage = "Approval declined.",
                actionLog = appendLog(it.actionLog, "Approval declined locally")
            )
        }
    }

    fun sendPointTo(x: Float, y: Float, hint: String? = null) {
        if (_uiState.value.connectionPhase != ConnectionPhase.CONNECTED) {
            reportIssue("Connect to LOQ before moving pointer.")
            return
        }
        val cx = x.coerceIn(0f, 1f)
        val cy = y.coerceIn(0f, 1f)
        if (!client.sendPointTo(cx, cy, hint)) {
            reportIssue("Could not queue point_to.")
            return
        }
        _uiState.update {
            it.copy(
                pointerX = cx,
                pointerY = cy,
                lastMessage = "Pointer gliding -> (${"%.2f".format(Locale.US, cx)}, ${"%.2f".format(Locale.US, cy)})",
                actionLog = appendLog(it.actionLog, "point_to (${"%.2f".format(Locale.US, cx)}, ${"%.2f".format(Locale.US, cy)})")
            )
        }
    }

    fun hidePointer() {
        if (_uiState.value.connectionPhase != ConnectionPhase.CONNECTED) return
        if (client.sendHidePointer()) {
            _uiState.update {
                it.copy(
                    pointerX = null,
                    pointerY = null,
                    lastMessage = "Ghost pointer hidden.",
                    actionLog = appendLog(it.actionLog, "hide_pointer sent")
                )
            }
        }
    }

    fun sendScroll(clicks: Int) {
        if (_uiState.value.connectionPhase != ConnectionPhase.CONNECTED) return
        if (client.sendScroll(clicks)) {
            _uiState.update {
                it.copy(lastMessage = "Smooth scroll ($clicks) sent.")
            }
        }
    }

    fun captureScreen() {
        if (_uiState.value.connectionPhase != ConnectionPhase.CONNECTED) {
            reportIssue("Connect to LOQ before capturing desktop.")
            return
        }
        if (!client.requestScreenCapture()) {
            reportIssue("Could not queue capture_screen.")
            return
        }
        _uiState.update {
            it.copy(isFrameLoading = true, lastMessage = "Capturing desktop frame…")
        }
    }

    fun setFrozen(frozen: Boolean) {
        if (_uiState.value.connectionPhase != ConnectionPhase.CONNECTED) {
            reportIssue("Connect to LOQ before toggling Freeze.")
            return
        }
        if (!client.setFrozen(frozen)) {
            reportIssue("Could not queue freeze toggle.")
        }
    }

    fun clearChat() {
        _uiState.update { it.copy(chatHistory = emptyList()) }
    }

    private fun receiveFrame(event: HostEvent.ScreenFrameReceived) {
        val generation = frameGeneration.incrementAndGet()
        _uiState.update { it.copy(isFrameLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val bitmap = decodeFrame(event.dataB64)
            launch(Dispatchers.Main.immediate) {
                if (generation != frameGeneration.get()) return@launch
                if (bitmap == null) {
                    _uiState.update {
                        it.copy(
                            isFrameLoading = false,
                            lastMessage = "Desktop preview could not be decoded.",
                            actionLog = appendLog(it.actionLog, "Invalid screen_frame data")
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        isFrameLoading = false,
                        lastFrameBitmap = bitmap,
                        frameWidth = event.width,
                        frameHeight = event.height,
                        frameMime = event.mime,
                        activeWindowTitle = event.activeWindow,
                        lastMessage = "Captured ${event.width}×${event.height}",
                        actionLog = appendLog(it.actionLog, "Frame ${event.width}×${event.height}")
                    )
                }
            }
        }
    }

    private fun decodeFrame(dataB64: String): Bitmap? {
        if (dataB64.length > MAX_FRAME_BASE64_CHARS) return null
        return try {
            val bytes = Base64.decode(dataB64, Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (
                (bounds.outWidth / sampleSize).toLong() *
                    (bounds.outHeight / sampleSize).toLong() > MAX_FRAME_PIXELS
            ) {
                sampleSize *= 2
            }
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
            )
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun appendChat(current: List<ChatEntry>, entry: ChatEntry): List<ChatEntry> =
        (current + entry).takeLast(MAX_CHAT_ENTRIES)

    private fun appendLog(current: List<String>, entry: String): List<String> {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        return (current + "[$stamp] $entry").takeLast(MAX_ACTION_LOG_ENTRIES)
    }

    private fun formatProviderSummary(provider: String, model: String): String = when (provider) {
        "auto" -> "Auto ${model.ifBlank { "Racer" }}"
        "openrouter" -> "OpenRouter · ${model.substringAfterLast('/')}"
        "ollama" -> "Ollama · $model"
        "github_models" -> "GitHub/Foundry · ${model.substringAfterLast('/')}"
        else -> "$provider ${model.ifBlank { "" }}".trim()
    }

    override fun onCleared() {
        stopWorkingTimer()
        client.disconnect()
        super.onCleared()
    }

    private companion object {
        const val MAX_ACTION_LOG_ENTRIES = 30
        const val MAX_CHAT_ENTRIES = 40
        const val MAX_FRAME_PIXELS = 4_000_000L
        const val MAX_FRAME_BASE64_CHARS = 32 * 1024 * 1024
        val SUPPORTED_PROVIDERS = setOf("auto", "openrouter", "ollama", "github_models")
    }
}