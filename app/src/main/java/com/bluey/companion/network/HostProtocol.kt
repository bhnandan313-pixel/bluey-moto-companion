package com.bluey.companion.network

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class PendingAction(
    val id: String,
    val actionType: String,
    val windowTitle: String,
    val summary: String
)

sealed interface HostEvent {
    data object Connected : HostEvent
    data class ConnectionClosed(val code: Int, val reason: String) : HostEvent
    data class ConnectionFailed(val message: String, val pairingRejected: Boolean = false) : HostEvent
    data class MouseMoved(val x: Float, val y: Float) : HostEvent
    data class ScreenFrameReceived(
        val width: Int,
        val height: Int,
        val mime: String,
        val activeWindow: String,
        val dataB64: String
    ) : HostEvent
    data class Acknowledgement(val command: String, val status: String) : HostEvent
    data class PointerResult(val command: String, val status: String) : HostEvent
    data class FrozenStatus(val frozen: Boolean) : HostEvent
    data class ProviderStatus(
        val status: String,
        val provider: String,
        val model: String,
        val error: String
    ) : HostEvent
    data class AgentProgress(
        val stage: String,
        val message: String,
        val lane: String,
        val racers: List<String>,
        val winner: String,
        val latencyMs: Int?,
        val step: Int?,
        val tool: String
    ) : HostEvent
    data class AgentResult(
        val status: String,
        val reply: String,
        val error: String,
        val lane: String,
        val provider: String,
        val model: String,
        val latencyMs: Int?,
        val pendingAction: PendingAction?,
        val toolCalls: Int?
    ) : HostEvent
    data class ActionResult(
        val status: String,
        val action: String,
        val windowTitle: String,
        val error: String
    ) : HostEvent
    data class ConfirmationResult(
        val pendingId: String,
        val status: String,
        val contextChanged: Boolean,
        val error: String,
        val resultStatus: String
    ) : HostEvent
    data class ServerError(val message: String) : HostEvent
    data class MalformedResponse(val message: String) : HostEvent
    data class UnsupportedResponse(val type: String) : HostEvent
}

internal object HostMessageParser {
    fun parse(json: String): HostEvent = try {
        route(JSONObject(json).toValueMap())
    } catch (_: Exception) {
        HostEvent.MalformedResponse("Host sent an invalid JSON message.")
    }

    internal fun route(message: Map<String, Any?>): HostEvent {
        val type = message["type"] as? String
            ?: return HostEvent.MalformedResponse("Host response is missing its type.")

        return when (type) {
            "mouse" -> {
                val x = message["x"].asFiniteFloat()
                val y = message["y"].asFiniteFloat()
                if (x == null || y == null) {
                    HostEvent.MalformedResponse("Host sent invalid mouse coordinates.")
                } else {
                    HostEvent.MouseMoved(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
                }
            }
            "screen_frame" -> {
                val width = (message["width"] as? Number)?.toInt() ?: 0
                val height = (message["height"] as? Number)?.toInt() ?: 0
                val mime = message["mime"].asSafeString()
                val activeWindow = message["active_window"].asSafeString()
                val data = message["data_b64"] as? String ?: ""
                if (width <= 0 || height <= 0 || !mime.startsWith("image/") || data.isBlank()) {
                    HostEvent.MalformedResponse("Host sent an incomplete screen frame.")
                } else {
                    HostEvent.ScreenFrameReceived(width, height, mime, activeWindow, data)
                }
            }
            "ack" -> HostEvent.Acknowledgement(
                command = message["cmd"].asSafeString(),
                status = message["status"].asSafeString()
            )
            "pointer_result" -> HostEvent.PointerResult(
                command = message["cmd"].asSafeString(),
                status = message["status"].asSafeString()
            )
            "freeze_status" -> {
                val frozen = message["frozen"] as? Boolean
                if (frozen == null) {
                    HostEvent.MalformedResponse("Host sent an invalid freeze status.")
                } else {
                    HostEvent.FrozenStatus(frozen)
                }
            }
            "provider_status" -> HostEvent.ProviderStatus(
                status = message["status"].asSafeString(),
                provider = message["provider"].asSafeString(),
                model = message["model"].asSafeString(),
                error = message["error"].asSafeString()
            )
            "agent_update" -> parseAgentUpdate(message)
            "agent_result" -> {
                val pending = message["pending_action"].asStringMap()
                val actionResult = message["action_result"].asStringMap()
                val status = message["status"].asSafeString()
                val pendingAction = if (status == "needs_confirmation") {
                    PendingAction(
                        id = message["pending_id"].asSafeString(),
                        actionType = describeAction(pending),
                        windowTitle = actionResult["window_title"].asSafeString()
                            .ifBlank { pending["window_title"].asSafeString() },
                        summary = message["reply"].asSafeString()
                            .ifBlank { actionResult["reason"].asSafeString() }
                    )
                } else {
                    null
                }
                HostEvent.AgentResult(
                    status = status,
                    reply = message["reply"].asSafeString(),
                    error = message["error"].asSafeString(),
                    lane = message["lane"].asSafeString(),
                    provider = message["provider"].asSafeString(),
                    model = message["model"].asSafeString(),
                    latencyMs = (message["latency_ms"] as? Number)?.toInt(),
                    pendingAction = pendingAction,
                    toolCalls = (message["tool_calls"] as? Number)?.toInt()
                )
            }
            "action_result" -> HostEvent.ActionResult(
                status = message["status"].asSafeString(),
                action = message["action"].asSafeString(),
                windowTitle = message["window_title"].asSafeString(),
                error = message["error"].asSafeString()
            )
            "confirmation_result" -> {
                val result = message["result"].asStringMap()
                val status = message["status"].asSafeString().ifBlank {
                    result["status"].asSafeString()
                }
                HostEvent.ConfirmationResult(
                    pendingId = message["pending_id"].asSafeString(),
                    status = status,
                    contextChanged = status == "context_changed",
                    error = message["error"].asSafeString().ifBlank {
                        result["error"].asSafeString()
                    },
                    resultStatus = result["status"].asSafeString()
                )
            }
            "error" -> HostEvent.ServerError(
                message["error"].asSafeString().ifBlank { "Host rejected the request." }
            )
            else -> HostEvent.UnsupportedResponse(redactSecrets(type).take(MAX_EVENT_LABEL_LENGTH))
        }
    }

    private fun parseAgentUpdate(message: Map<String, Any?>): HostEvent.AgentProgress {
        val stage = message["stage"].asSafeString()
        val lane = message["lane"].asSafeString()
        val tool = message["tool"].asSafeString()
        val step = (message["step"] as? Number)?.toInt()
        val latencyMs = (message["latency_ms"] as? Number)?.toInt()
        val racers = (message["racers"] as? List<*>)
            ?.mapNotNull { (it as? String)?.let(::redactSecrets) }
            .orEmpty()
        val provider = message["provider"].asSafeString()
        val model = message["model"].asSafeString()
        val winner = if (provider.isNotBlank() && model.isNotBlank()) "$provider/$model" else ""

        val summary = when (stage) {
            "routed" -> {
                val reason = message["reason"].asSafeString()
                "Routed to ${lane.uppercase(Locale.US)}${reason.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()}"
            }
            "model_race" -> {
                val list = racers.joinToString(" vs ") { shortenModelName(it) }
                "Racing ${racers.size} model(s): $list"
            }
            "model_fallback" -> {
                val from = shortenModelName(message["from_model"].asSafeString())
                val to = shortenModelName(message["to_model"].asSafeString())
                val reason = message["reason"].asSafeString()
                "Failover ($reason): $from → $to"
            }
            "model_won" -> {
                val ms = latencyMs?.let { " in ${it}ms" }.orEmpty()
                "Winner: ${shortenModelName(winner)}$ms"
            }
            "tool_call" -> "Step ${step ?: 1}: executing $tool"
            "tool_result" -> "Step ${step ?: 1}: $tool finished"
            else -> listOfNotNull(
                stage.takeIf(String::isNotBlank),
                tool.takeIf(String::isNotBlank),
                step?.let { "step $it" }
            ).joinToString(" · ").ifBlank { "Agent working…" }
        }

        return HostEvent.AgentProgress(
            stage = stage,
            message = redactSecrets(summary),
            lane = lane,
            racers = racers,
            winner = winner,
            latencyMs = latencyMs,
            step = step,
            tool = tool
        )
    }

    private fun describeAction(action: Map<String, Any?>): String {
        val name = action["action"].asSafeString().ifBlank { "Unknown action" }
        val x = action["x"].asFiniteFloat()
        val y = action["y"].asFiniteFloat()
        return when {
            name in setOf("click", "double_click", "right_click") && x != null && y != null ->
                "${name.replace('_', ' ').replaceFirstChar { it.uppercase() }} at (${formatCoord(x)}, ${formatCoord(y)})"
            name == "type" -> {
                val len = (action["text"] as? String)?.length ?: 0
                "Type text ($len characters)"
            }
            name == "hotkey" -> {
                val keys = (action["keys"] as? List<*>)?.joinToString(" + ").orEmpty()
                "Press hotkey ($keys)"
            }
            name == "scroll" -> "Scroll (${(action["clicks"] as? Number)?.toInt() ?: 0} notches)"
            else -> name
        }
    }

    private fun shortenModelName(full: String): String {
        if (full.length <= 36) return full
        return full.substringAfterLast('/')
    }

    private fun formatCoord(value: Float): String = "%.2f".format(Locale.US, value)

    private fun JSONObject.toValueMap(): Map<String, Any?> {
        val result = mutableMapOf<String, Any?>()
        val keys = keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = when (val value = get(key)) {
                is JSONObject -> value.toValueMap()
                is JSONArray -> value.toValueList()
                JSONObject.NULL -> null
                else -> value
            }
        }
        return result
    }

    private fun JSONArray.toValueList(): List<Any?> =
        (0 until length()).map { index ->
            when (val value = get(index)) {
                is JSONObject -> value.toValueMap()
                is JSONArray -> value.toValueList()
                JSONObject.NULL -> null
                else -> value
            }
        }

    private fun Any?.asStringMap(): Map<String, Any?> =
        (this as? Map<*, *>)
            ?.entries
            ?.mapNotNull { (key, value) -> (key as? String)?.let { it to value } }
            ?.toMap()
            .orEmpty()

    private fun Any?.asSafeString(): String =
        (this as? String)?.let(::redactSecrets).orEmpty()

    private fun Any?.asFiniteFloat(): Float? =
        (this as? Number)?.toFloat()?.takeIf { it.isFinite() }

    private fun redactSecrets(value: String): String = value
        .replace(Regex("""(?i)([?&]token=)[^&\s]+"""), "$1[redacted]")
        .replace(
            Regex("""(?i)\b([A-Z0-9_]*(?:API[_-]?KEY|ACCESS[_-]?TOKEN|AUTH[_-]?TOKEN))[A-Z0-9_]*\s*[:=]\s*([^\s,;]+)"""),
            "$1=[redacted]"
        )
        .replace(Regex("""(?i)\b(api[_-]?key|authorization)\s*[:=]\s*([^\s,;]+)"""), "$1=[redacted]")
        .replace(Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/-]+=*"""), "Bearer [redacted]")
        .replace(Regex("""\bsk-[A-Za-z0-9_-]{12,}\b"""), "[redacted key]")
        .replace(Regex("""\bgh[pousr]_[A-Za-z0-9]{20,}\b"""), "[redacted key]")
        .replace(Regex("""\bgithub_pat_[A-Za-z0-9_]{20,}\b"""), "[redacted key]")

    private const val MAX_EVENT_LABEL_LENGTH = 80
}