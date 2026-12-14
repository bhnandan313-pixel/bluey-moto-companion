package com.bluey.companion.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostMessageParserTest {
    @Test
    fun routesMouseSeparatelyAndClampsNormalizedCoordinates() {
        val event = HostMessageParser.route(
            mapOf("type" to "mouse", "x" to 1.4, "y" to -0.2)
        )

        assertEquals(HostEvent.MouseMoved(1f, 0f), event)
    }

    @Test
    fun parsesScreenFrameProtocolFields() {
        val event = HostMessageParser.route(
            mapOf(
                "type" to "screen_frame",
                "mime" to "image/jpeg",
                "width" to 1280,
                "height" to 720,
                "data_b64" to "aGVsbG8="
            )
        )

        assertEquals(
            HostEvent.ScreenFrameReceived(1280, 720, "image/jpeg", "aGVsbG8="),
            event
        )
    }

    @Test
    fun preservesProgressUntilDistinctAgentResultAndBuildsPendingApproval() {
        val progress = HostMessageParser.route(
            mapOf("type" to "agent_update", "stage" to "tool_call", "tool" to "action")
        )
        assertTrue(progress is HostEvent.AgentProgress)

        val result = HostMessageParser.route(
            mapOf(
                "type" to "agent_result",
                "status" to "needs_confirmation",
                "pending_id" to "pending-1",
                "reply" to "Waiting for your approval.",
                "pending_action" to mapOf("action" to "click", "x" to 0.25, "y" to 0.75),
                "action_result" to mapOf("window_title" to "Settings")
            )
        )

        assertTrue(result is HostEvent.AgentResult)
        val agentResult = result as HostEvent.AgentResult
        assertEquals("pending-1", agentResult.pendingAction?.id)
        assertEquals("Settings", agentResult.pendingAction?.windowTitle)
        assertEquals("Click at (0.25, 0.75)", agentResult.pendingAction?.actionType)
    }

    @Test
    fun parsesConfirmationContextChangeAndRedactsSecretsInErrors() {
        val contextChanged = HostMessageParser.route(
            mapOf(
                "type" to "confirmation_result",
                "status" to "context_changed",
                "pending_id" to "pending-1",
                "error" to "Active window changed."
            )
        )
        assertEquals(true, (contextChanged as HostEvent.ConfirmationResult).contextChanged)

        val error = HostMessageParser.route(
            mapOf("type" to "error", "error" to "invalid key sk-or-v1-12345678901234567890")
        ) as HostEvent.ServerError
        assertTrue(error.message.contains("[redacted key]"))
        assertTrue(!error.message.contains("12345678901234567890"))
    }

    @Test
    fun identifiesMalformedAndUnsupportedMessages() {
        assertTrue(
            HostMessageParser.route(mapOf("type" to "screen_frame", "data_b64" to ""))
                is HostEvent.MalformedResponse
        )
        assertEquals(
            HostEvent.UnsupportedResponse("future_type"),
            HostMessageParser.route(mapOf("type" to "future_type"))
        )
        assertEquals(
            HostEvent.UnsupportedResponse("unknown?token=[redacted]"),
            HostMessageParser.route(mapOf("type" to "unknown?token=must-not-display"))
        )
    }
}
