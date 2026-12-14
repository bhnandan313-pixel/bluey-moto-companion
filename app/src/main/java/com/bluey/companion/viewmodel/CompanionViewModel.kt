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
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class CompanionUiState(
    val pairUrlInput: String = "",
    val connectionPhase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val connectionMessage: String = "Enter or scan the current host Pair URL.",
    val displayAddress: String = "",
    val selectedProvider: String = "openrouter",
    val modelOverride: String = "",
    val providerMessage: String = "Provider not confirmed by host.",
    val isAgentThinking: Boolean = false,
    val agentProgress: String = "",
    val pendingConfirmation: PendingAction? = null,
    val isConfirmationInFlight: Boolean = false,
    val agentReply: String = "",
    val confirmationMessage: String = "",
    val actionLog: List<String> = emptyList(),
    val mouseX: Float = 0.5f,
    val mouseY: Float = 0.5f,
    val isSpeaking: Boolean = false,
    val isFrozen: Boolean? = null,
    val isFrameLoading: Boolean = false,
    val lastFrameBitmap: Bitmap? = null,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val frameMime: String = "",
    val showQrScanner: Boolean = false,
    val lastMessage: String = "Ready to pair with Lenovo LOQ"
)

class CompanionViewModel(
    clientFactory: ((HostEvent) -> Unit) -> CompanionSocket = { callback ->
        HostWebSocketClient(callback)
    }
) : ViewModel() {
    private val _uiState = MutableStateFlow(CompanionUiState())
    val uiState: StateFlow<CompanionUiState> = _uiState.asStateFlow()
    private val client = clientFactory(::handleHostEvent)
    private var pendingProvider: String? = null
    private var awaitingConfirmationResult = false
    private val attemptedApprovals = mutableSetOf<String>()
    private val frameGeneration = AtomicLong(0)

    private fun handleHostEvent(event: HostEvent) {
        when (event) {
            HostEvent.Connected -> _uiState.update {
                it.copy(
                    connectionPhase = ConnectionPhase.CONNECTED,
                    connectionMessage = "Connected to the paired host.",
                    showQrScanner = false,
                    lastMessage = "WebSocket session open"
                )
            }
            is HostEvent.ConnectionClosed -> {
                awaitingConfirmationResult = false
                pendingProvider = null
                _uiState.update {
                    val approvalInterrupted = it.isConfirmationInFlight || it.pendingConfirmation != null
                    val approvalMessage = if (approvalInterrupted) {
                        "Connection closed while approval was pending. The approval is no longer available; request the action again. It was not retried."
                    } else {
                        it.confirmationMessage
                    }
                    it.copy(
                        connectionPhase = if (event.code == 4001) ConnectionPhase.ERROR else ConnectionPhase.DISCONNECTED,
                        connectionMessage = if (event.code == 4001) {
                            "Pairing token rejected. Scan or enter the host's current Pair URL."
                        } else {
                            "Host disconnected."
                        },
                        isAgentThinking = false,
                        pendingConfirmation = null,
                        isConfirmationInFlight = false,
                        confirmationMessage = approvalMessage,
                        lastMessage = "Connection closed (${event.code})."
                    )
                }
            }
            is HostEvent.ConnectionFailed -> {
                awaitingConfirmationResult = false
                pendingProvider = null
                _uiState.update {
                    val approvalInterrupted = it.isConfirmationInFlight || it.pendingConfirmation != null
                    val approvalMessage = if (approvalInterrupted) {
                        "Connection failed while approval was pending. The approval is unavailable; request the action again. It was not retried."
                    } else {
                        it.confirmationMessage
                    }
                    it.copy(
                        connectionPhase = ConnectionPhase.ERROR,
                        connectionMessage = event.message,
                        isAgentThinking = false,
                        pendingConfirmation = null,
                        isConfirmationInFlight = false,
                        confirmationMessage = approvalMessage,
                        lastMessage = event.message
                    )
                }
            }
            is HostEvent.MouseMoved -> _uiState.update { it.copy(mouseX = event.x, mouseY = event.y) }
            is HostEvent.ScreenFrameReceived -> receiveFrame(event)
            is HostEvent.Acknowledgement -> _uiState.update {
                it.copy(lastMessage = "${event.command} acknowledged${event.status.takeIf(String::isNotBlank)?.let { status -> ": $status" }.orEmpty()}")
            }
            is HostEvent.FrozenStatus -> _uiState.update {
                it.copy(isFrozen = event.frozen, lastMessage = if (event.frozen) "Host frozen." else "Host unfrozen.")
            }
            is HostEvent.ProviderStatus -> {
                val succeeded = event.status == "ok" || event.status == "success"
                val resolvedProvider = event.provider.ifBlank { pendingProvider.orEmpty() }
                pendingProvider = null
                _uiState.update {
                    it.copy(
                        selectedProvider = if (succeeded && resolvedProvider.isNotBlank()) resolvedProvider else it.selectedProvider,
                        modelOverride = if (succeeded) event.model else it.modelOverride,
                        providerMessage = if (succeeded) {
                            "Active: ${resolvedProvider.ifBlank { it.selectedProvider }}${event.model.takeIf(String::isNotBlank)?.let { model -> " / $model" }.orEmpty()}"
                        } else {
                            "Provider error: ${event.error.ifBlank { event.status.ifBlank { "Unknown host response." } }}"
                        },
                        lastMessage = if (succeeded) "Provider updated." else "Provider update failed."
                    )
                }
            }
            is HostEvent.AgentProgress -> _uiState.update {
                it.copy(
                    isAgentThinking = true,
                    agentProgress = event.message,
                    lastMessage = event.message,
                    actionLog = appendLog(it.actionLog, "agent: ${event.message}")
                )
            }
            is HostEvent.AgentResult -> _uiState.update {
                val needsConfirmation = event.status == "needs_confirmation"
                it.copy(
                    isAgentThinking = false,
                    agentProgress = "",
                    agentReply = event.reply.ifBlank { event.error },
                    pendingConfirmation = event.pendingAction.takeIf { needsConfirmation },
                    confirmationMessage = if (needsConfirmation && event.pendingAction?.id.isNullOrBlank()) {
                        "Host omitted the approval ID. This action cannot be approved from the phone."
                    } else {
                        it.confirmationMessage
                    },
                    lastMessage = when {
                        needsConfirmation -> "Approval required before the requested action can run."
                        event.status == "error" -> "Agent error: ${event.error.ifBlank { "Unknown agent error." }}"
                        else -> "Agent completed (${event.status})."
                    },
                    actionLog = appendLog(
                        it.actionLog,
                        if (needsConfirmation) {
                            "Needs approval: ${event.pendingAction?.actionType ?: "unknown action"}"
                        } else {
                            "agent_result: ${event.status}"
                        }
                    )
                )
            }
            is HostEvent.ActionResult -> _uiState.update {
                it.copy(
                    lastMessage = event.error.ifBlank { "Action ${event.action}: ${event.status}" },
                    actionLog = appendLog(it.actionLog, "action ${event.action}: ${event.status}")
                )
            }
            is HostEvent.ConfirmationResult -> {
                awaitingConfirmationResult = false
                val message = when {
                    event.contextChanged -> "Approval expired: the active window changed. Request the action again."
                    event.error.contains("expired", ignoreCase = true) ||
                        event.error.contains("not found", ignoreCase = true) ->
                        "Approval expired or is missing. Request the action again; it was not retried."
                    event.error.isNotBlank() -> "Approval result error: ${event.error}"
                    event.resultStatus.isNotBlank() -> "Approved action result: ${event.resultStatus}"
                    else -> "Approval result: ${event.status.ifBlank { "received" }}"
                }
                _uiState.update {
                    it.copy(
                        isConfirmationInFlight = false,
                        pendingConfirmation = null,
                        confirmationMessage = message,
                        lastMessage = message,
                        actionLog = appendLog(it.actionLog, message)
                    )
                }
            }
            is HostEvent.ServerError -> {
                val wasConfirming = awaitingConfirmationResult
                val expired = wasConfirming &&
                    (event.message.contains("expired", true) || event.message.contains("not found", true))
                if (wasConfirming) awaitingConfirmationResult = false
                val message = if (expired) {
                    "Approval expired or is missing. Request the action again; it was not retried."
                } else {
                    "Host error: ${event.message}"
                }
                _uiState.update {
                    it.copy(
                        isConfirmationInFlight = if (wasConfirming) false else it.isConfirmationInFlight,
                        pendingConfirmation = if (wasConfirming) null else it.pendingConfirmation,
                        confirmationMessage = if (wasConfirming) message else it.confirmationMessage,
                        lastMessage = message,
                        actionLog = appendLog(it.actionLog, message)
                    )
                }
            }
            is HostEvent.MalformedResponse -> _uiState.update {
                it.copy(
                    lastMessage = event.message,
                    actionLog = appendLog(it.actionLog, event.message)
                )
            }
            is HostEvent.UnsupportedResponse -> _uiState.update {
                val message = "Unsupported host response type: ${event.type}"
                it.copy(lastMessage = message, actionLog = appendLog(it.actionLog, message))
            }
        }
    }

    fun updatePairUrl(value: String) {
        _uiState.update { it.copy(pairUrlInput = value) }
    }

    fun updateModelOverride(model: String) {
        _uiState.update { it.copy(modelOverride = model) }
    }

    fun connect(pairUrlInput: String? = null) {
        val source = pairUrlInput ?: _uiState.value.pairUrlInput
        val parsed = try {
            PairingUrl.parse(source)
        } catch (error: PairingUrlException) {
            client.disconnect()
            awaitingConfirmationResult = false
            pendingProvider = null
            _uiState.update {
                val approvalInterrupted = it.isConfirmationInFlight || it.pendingConfirmation != null
                it.copy(
                    pairUrlInput = source,
                    connectionPhase = ConnectionPhase.ERROR,
                    showQrScanner = false,
                    connectionMessage = error.message ?: "Invalid host Pair URL.",
                    pendingConfirmation = null,
                    isConfirmationInFlight = false,
                    confirmationMessage = if (approvalInterrupted) {
                        "Pairing changed while an approval was pending. Request the action again; no retry was sent."
                    } else {
                        it.confirmationMessage
                    },
                    lastMessage = error.message ?: "Invalid host Pair URL."
                )
            }
            return
        }

        awaitingConfirmationResult = false
        pendingProvider = null
        _uiState.update {
            val approvalInterrupted = it.isConfirmationInFlight || it.pendingConfirmation != null
            it.copy(
                pairUrlInput = source,
                connectionPhase = ConnectionPhase.CONNECTING,
                connectionMessage = "Connecting to ${parsed.displayAddress}…",
                displayAddress = parsed.displayAddress,
                showQrScanner = false,
                isAgentThinking = false,
                isConfirmationInFlight = false,
                pendingConfirmation = null,
                confirmationMessage = if (approvalInterrupted) {
                    "Reconnected with a different session; the previous approval is no longer available."
                } else {
                    it.confirmationMessage
                },
                lastMessage = "Connecting to ${parsed.displayAddress}."
            )
        }
        client.connect(parsed)
    }

    fun disconnect() {
        client.disconnect()
        awaitingConfirmationResult = false
        pendingProvider = null
        _uiState.update {
            val approvalInterrupted = it.isConfirmationInFlight || it.pendingConfirmation != null
            it.copy(
                connectionPhase = ConnectionPhase.DISCONNECTED,
                connectionMessage = "Disconnected. Pair URL remains private in this session.",
                isAgentThinking = false,
                pendingConfirmation = null,
                isConfirmationInFlight = false,
                confirmationMessage = if (approvalInterrupted) {
                    "Disconnected with an approval pending. It cannot be resumed; request the action again. No retry was sent."
                } else {
                    it.confirmationMessage
                },
                lastMessage = "Closed connection."
            )
        }
    }

    fun setScannerVisible(visible: Boolean) {
        _uiState.update { it.copy(showQrScanner = visible) }
    }

    fun reportIssue(message: String) {
        setFailure(message)
    }

    fun selectProvider(provider: String) {
        if (provider !in SUPPORTED_PROVIDERS) return
        val current = _uiState.value
        if (!isConnected(current)) {
            setFailure("Cannot change provider while disconnected.")
            return
        }
        pendingProvider = provider
        _uiState.update {
            it.copy(providerMessage = "Applying ${providerLabel(provider)}…")
        }
        if (!client.setProvider(provider, current.modelOverride.trim().takeIf(String::isNotEmpty))) {
            pendingProvider = null
            setFailure("Provider request could not be queued. Check the connection.")
            return
        }
        _uiState.update { it.copy(lastMessage = "Provider change requested.") }
    }

    fun applyProviderSelection() {
        selectProvider(_uiState.value.selectedProvider)
    }

    fun sendAgentTurn(prompt: String, imageB64: String? = null) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return
        if (!isConnected(_uiState.value)) {
            setFailure("Cannot send prompt while disconnected.")
            return
        }
        if (!client.sendAgentTurn(cleanPrompt, imageB64)) {
            setFailure("Agent request could not be queued. Check the connection.")
            return
        }
        _uiState.update {
            it.copy(
                isAgentThinking = true,
                agentProgress = "Waiting for host…",
                agentReply = "",
                pendingConfirmation = null,
                confirmationMessage = "",
                lastMessage = "Agent request sent.",
                actionLog = appendLog(it.actionLog, "agent_turn sent")
            )
        }
    }

    fun approvePendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        if (pending.id.isBlank()) {
            setFailure("Cannot approve: the host omitted the pending action ID.")
            return
        }
        if (!attemptedApprovals.add(pending.id)) {
            _uiState.update { it.copy(lastMessage = "This approval was already submitted and will not be sent again.") }
            return
        }

        val queued = client.sendConfirmAction(pending.id)
        awaitingConfirmationResult = queued
        _uiState.update {
            it.copy(
                pendingConfirmation = null,
                isConfirmationInFlight = queued,
                confirmationMessage = if (queued) {
                    "Approval sent once. Waiting for the host result…"
                } else {
                    "Approval could not be sent and will not be retried. Request the action again."
                },
                lastMessage = if (queued) "Approval sent once." else "Approval not sent; no retry will be attempted.",
                actionLog = appendLog(it.actionLog, if (queued) "confirm_action sent once" else "confirm_action not sent")
            )
        }
    }

    fun dismissPendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update {
            it.copy(
                pendingConfirmation = null,
                confirmationMessage = "Declined locally. The host received no rejection command; the action was not run.",
                lastMessage = "Approval declined locally; no command sent.",
                actionLog = appendLog(it.actionLog, "Approval declined locally")
            )
        }
        attemptedApprovals.add(pending.id)
    }

    fun sendPointTo(x: Float, y: Float, hint: String? = null) {
        sendControl("point_to", client.sendPointTo(x, y, hint))
    }

    fun hidePointer() {
        sendControl("hide_pointer", client.sendHidePointer())
    }

    fun captureScreen() {
        if (!isConnected(_uiState.value)) {
            setFailure("Cannot capture the desktop while disconnected.")
            return
        }
        val sent = client.requestScreenCapture()
        if (!sent) {
            setFailure("Screen capture request could not be queued.")
            return
        }
        _uiState.update {
            it.copy(isFrameLoading = true, lastMessage = "Waiting for desktop preview…")
        }
    }

    fun setFrozen(frozen: Boolean) {
        sendControl("set_frozen", client.setFrozen(frozen))
    }

    private fun sendControl(command: String, sent: Boolean) {
        if (!isConnected(_uiState.value)) {
            setFailure("Cannot send $command while disconnected.")
        } else if (!sent) {
            setFailure("$command could not be queued.")
        } else {
            _uiState.update {
                it.copy(
                    lastMessage = "$command sent.",
                    actionLog = appendLog(it.actionLog, "$command sent")
                )
            }
        }
    }

    private fun receiveFrame(event: HostEvent.ScreenFrameReceived) {
        val generation = frameGeneration.incrementAndGet()
        _uiState.update { it.copy(isFrameLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val bitmap = decodeFrame(event.dataB64, event.width, event.height)
            if (generation != frameGeneration.get()) {
                bitmap?.recycle()
                return@launch
            }
            if (bitmap == null) {
                _uiState.update {
                    it.copy(
                        isFrameLoading = false,
                        lastMessage = "Desktop preview could not be decoded.",
                        actionLog = appendLog(it.actionLog, "Invalid screen_frame image data")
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
                    lastMessage = "Desktop preview received (${event.width}×${event.height}).",
                    actionLog = appendLog(it.actionLog, "capture_screen received (${event.width}x${event.height})")
                )
            }
        }
    }

    private fun decodeFrame(dataB64: String, width: Int, height: Int): Bitmap? {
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
            )?.takeIf { bitmap ->
                bitmap.width > 0 && bitmap.height > 0 &&
                    width > 0 && height > 0
            }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun setFailure(message: String) {
        _uiState.update {
            it.copy(
                lastMessage = message,
                actionLog = appendLog(it.actionLog, message)
            )
        }
    }

    private fun isConnected(state: CompanionUiState): Boolean =
        state.connectionPhase == ConnectionPhase.CONNECTED

    private fun appendLog(current: List<String>, entry: String): List<String> =
        (current + entry).takeLast(MAX_ACTION_LOG_ENTRIES)

    override fun onCleared() {
        client.disconnect()
        _uiState.value.lastFrameBitmap?.recycle()
        super.onCleared()
    }

    private companion object {
        const val MAX_ACTION_LOG_ENTRIES = 10
        const val MAX_FRAME_PIXELS = 4_000_000L
        const val MAX_FRAME_BASE64_CHARS = 32 * 1024 * 1024
        val SUPPORTED_PROVIDERS = setOf("openrouter", "ollama", "antigravity")

        fun providerLabel(provider: String): String = when (provider) {
            "openrouter" -> "OpenRouter"
            "ollama" -> "Ollama"
            else -> "Antigravity"
        }
    }
}
