package com.bluey.companion.viewmodel

import com.bluey.companion.network.CompanionSocket
import com.bluey.companion.network.HostEvent
import com.bluey.companion.network.PairingUrl
import com.bluey.companion.network.PendingAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionViewModelTest {
    @Test
    fun connectionErrorsAreVisibleAndReconnectUsesCurrentPairUrl() {
        val harness = ViewModelHarness()
        harness.viewModel.updatePairUrl("not a Pair URL")
        harness.viewModel.connect()
        assertEquals(ConnectionPhase.ERROR, harness.viewModel.uiState.value.connectionPhase)
        assertEquals(0, harness.socket.connectCount)

        harness.viewModel.updatePairUrl("ws://loq.local:8765?token=current-run")
        harness.viewModel.connect()
        assertEquals(ConnectionPhase.CONNECTING, harness.viewModel.uiState.value.connectionPhase)
        assertEquals("loq.local:8765", harness.socket.lastPairingUrl?.displayAddress)
        harness.emit(HostEvent.Connected)
        assertEquals(ConnectionPhase.CONNECTED, harness.viewModel.uiState.value.connectionPhase)

        harness.viewModel.connect()
        assertEquals(2, harness.socket.connectCount)
        harness.emit(HostEvent.ConnectionFailed("Host not found."))
        assertEquals(ConnectionPhase.ERROR, harness.viewModel.uiState.value.connectionPhase)
        assertEquals("Host not found.", harness.viewModel.uiState.value.connectionMessage)
    }

    @Test
    fun agentProgressRemainsActiveUntilAgentResult() {
        val harness = ViewModelHarness(connected = true)

        harness.viewModel.sendAgentTurn("Open settings")
        harness.emit(HostEvent.AgentProgress("tool_call · action", null, "action"))
        assertTrue(harness.viewModel.uiState.value.isAgentThinking)
        assertEquals("tool_call · action", harness.viewModel.uiState.value.agentProgress)

        harness.emit(HostEvent.AgentResult("complete", "Done", "", null, 1))
        assertFalse(harness.viewModel.uiState.value.isAgentThinking)
        assertEquals("Done", harness.viewModel.uiState.value.agentReply)
    }

    @Test
    fun approvalIsSentOnceAndLocalCancelSendsNoRejectOrConfirmationCommand() {
        val approved = ViewModelHarness(connected = true)
        approved.emit(needsConfirmation("pending-once"))
        approved.viewModel.approvePendingAction()
        approved.viewModel.approvePendingAction()
        assertEquals(listOf("pending-once"), approved.socket.confirmedIds)
        assertTrue(approved.viewModel.uiState.value.pendingConfirmation == null)

        val declined = ViewModelHarness(connected = true)
        declined.emit(needsConfirmation("pending-declined"))
        declined.viewModel.dismissPendingAction()
        assertTrue(declined.socket.confirmedIds.isEmpty())
        assertTrue(declined.viewModel.uiState.value.confirmationMessage.contains("no rejection command"))
    }

    @Test
    fun expiryAndContextChangeAreExplainedWithoutRetrying() {
        val expired = ViewModelHarness(connected = true)
        expired.emit(needsConfirmation("pending-expired"))
        expired.viewModel.approvePendingAction()
        expired.emit(HostEvent.ServerError("Pending action not found or expired."))
        assertTrue(expired.viewModel.uiState.value.confirmationMessage.contains("expired"))
        assertEquals(listOf("pending-expired"), expired.socket.confirmedIds)

        val changed = ViewModelHarness(connected = true)
        changed.emit(needsConfirmation("pending-context"))
        changed.viewModel.approvePendingAction()
        changed.emit(
            HostEvent.ConfirmationResult(
                pendingId = "pending-context",
                status = "context_changed",
                contextChanged = true,
                error = "Active window changed.",
                resultStatus = ""
            )
        )
        assertTrue(changed.viewModel.uiState.value.confirmationMessage.contains("window changed"))
        assertEquals(listOf("pending-context"), changed.socket.confirmedIds)
    }

    private fun needsConfirmation(id: String) = HostEvent.AgentResult(
        status = "needs_confirmation",
        reply = "Approval required.",
        error = "",
        pendingAction = PendingAction(id, "Click at (0.50, 0.50)", "Settings", "Open the menu"),
        toolCalls = 1
    )

    private class ViewModelHarness(connected: Boolean = false) {
        val socket = FakeSocket()
        lateinit var emit: (HostEvent) -> Unit
        val viewModel = CompanionViewModel { callback ->
            emit = callback
            socket
        }

        init {
            if (connected) {
                viewModel.updatePairUrl("ws://loq.local:8765?token=current-run")
                viewModel.connect()
                emit(HostEvent.Connected)
            }
        }
    }

    private class FakeSocket : CompanionSocket {
        var connectCount = 0
        var lastPairingUrl: PairingUrl? = null
        val confirmedIds = mutableListOf<String>()

        override fun connect(pairingUrl: PairingUrl) {
            connectCount++
            lastPairingUrl = pairingUrl
        }

        override fun disconnect() = Unit
        override fun sendPointTo(x: Float, y: Float, hint: String?) = true
        override fun sendHidePointer() = true
        override fun requestScreenCapture() = true
        override fun setFrozen(frozen: Boolean) = true
        override fun setProvider(provider: String, model: String?) = true
        override fun sendAgentTurn(prompt: String, imageB64: String?) = true
        override fun sendConfirmAction(pendingId: String): Boolean {
            confirmedIds += pendingId
            return true
        }
        override fun sendAction(action: String, x: Float, y: Float, text: String, clicks: Int) = true
    }
}
