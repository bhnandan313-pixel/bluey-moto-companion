package com.bluey.companion.network

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLHandshakeException

interface CompanionSocket {
    fun connect(pairingUrl: PairingUrl)
    fun disconnect()
    fun sendPointTo(x: Float, y: Float, hint: String? = null): Boolean
    fun sendHidePointer(): Boolean
    fun requestScreenCapture(): Boolean
    fun setFrozen(frozen: Boolean): Boolean
    fun setProvider(provider: String, model: String? = null): Boolean
    fun sendAgentTurn(prompt: String, lane: String? = null, imageB64: String? = null): Boolean
    fun sendConfirmAction(pendingId: String): Boolean
    fun sendScroll(clicks: Int): Boolean
}

class HostWebSocketClient(
    private val onEvent: (HostEvent) -> Unit
) : CompanionSocket {
    private companion object {
        const val TAG = "BlueyWS"
    }

    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val connectionGeneration = AtomicLong(0)
    private val socketLock = Any()

    @Volatile
    private var socket: WebSocket? = null

    override fun connect(pairingUrl: PairingUrl) {
        val generation = connectionGeneration.incrementAndGet()
        val previous = synchronized(socketLock) {
            socket.also { socket = null }
        }
        previous?.cancel()

        val request = try {
            Request.Builder()
                .url(pairingUrl.requestUrl)
                .build()
        } catch (_: IllegalArgumentException) {
            onEvent(HostEvent.ConnectionFailed("The host Pair URL is invalid."))
            return
        }

        val terminal = AtomicBoolean(false)
        val webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i(TAG, "WebSocket opened: HTTP ${response.code}")
                if (isCurrent(generation)) onEvent(HostEvent.Connected)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!isCurrent(generation)) return
                try {
                    onEvent(HostMessageParser.parse(text))
                } catch (error: Exception) {
                    Log.e(TAG, "Failed to process host WebSocket message: ${error.message}", error)
                    try {
                        onEvent(HostEvent.MalformedResponse("Could not process a host message."))
                    } catch (callbackError: Exception) {
                        Log.e(TAG, "Could not report host message processing failure: ${callbackError.message}", callbackError)
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.i(TAG, "WebSocket closing: code=$code reason=${reason.ifBlank { "<empty>" }}")
                if (isPairingRejection(code) && terminal.compareAndSet(false, true)) {
                    if (isCurrent(generation)) {
                        synchronized(socketLock) {
                            if (socket === webSocket) socket = null
                        }
                        onEvent(
                            HostEvent.ConnectionFailed(
                                message = "Host restarted — scan its new QR code to re-pair.",
                                pairingRejected = true
                            )
                        )
                    }
                }
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.i(TAG, "WebSocket closed: code=$code reason=${reason.ifBlank { "<empty>" }}")
                if (terminal.compareAndSet(false, true) && isCurrent(generation)) {
                    synchronized(socketLock) {
                        if (socket === webSocket) socket = null
                    }
                    onEvent(HostEvent.ConnectionClosed(code, reason))
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val httpCode = response?.code
                Log.e(
                    TAG,
                    "WebSocket failure: ${t.javaClass.simpleName}: ${t.message}; " +
                        "HTTP ${httpCode ?: "<none>"} ${response?.message.orEmpty()}",
                    t
                )
                if (terminal.compareAndSet(false, true) && isCurrent(generation)) {
                    synchronized(socketLock) {
                        if (socket === webSocket) socket = null
                    }
                    onEvent(
                        HostEvent.ConnectionFailed(
                            message = connectionFailureMessage(t, httpCode),
                            pairingRejected = httpCode == 401 || httpCode == 403
                        )
                    )
                }
            }
        })

        synchronized(socketLock) {
            if (isCurrent(generation) && !terminal.get()) {
                socket = webSocket
            } else {
                webSocket.cancel()
            }
        }
    }

    override fun disconnect() {
        connectionGeneration.incrementAndGet()
        val current = synchronized(socketLock) {
            socket.also { socket = null }
        }
        current?.close(1000, "Client disconnect")
    }

    override fun sendPointTo(x: Float, y: Float, hint: String?): Boolean {
        if (!x.isFinite() || !y.isFinite()) return false
        val payload = JSONObject()
            .put("cmd", "point_to")
            .put("x", x.coerceIn(0f, 1f))
            .put("y", y.coerceIn(0f, 1f))
        if (!hint.isNullOrBlank()) payload.put("hint", hint.trim())
        return send(payload)
    }

    override fun sendHidePointer(): Boolean =
        send(JSONObject().put("cmd", "hide_pointer"))

    override fun requestScreenCapture(): Boolean =
        send(JSONObject().put("cmd", "capture_screen"))

    override fun setFrozen(frozen: Boolean): Boolean =
        send(JSONObject().put("cmd", "set_frozen").put("frozen", frozen))

    override fun setProvider(provider: String, model: String?): Boolean {
        val payload = JSONObject()
            .put("cmd", "set_provider")
            .put("provider", provider)
        if (!model.isNullOrBlank()) payload.put("model", model.trim())
        return send(payload)
    }

    override fun sendAgentTurn(prompt: String, lane: String?, imageB64: String?): Boolean {
        if (prompt.isBlank()) return false
        val payload = JSONObject()
            .put("cmd", "agent_turn")
            .put("prompt", prompt.trim())
        if (!lane.isNullOrBlank()) payload.put("lane", lane)
        if (!imageB64.isNullOrBlank()) payload.put("image_b64", imageB64)
        return send(payload)
    }

    override fun sendConfirmAction(pendingId: String): Boolean {
        if (pendingId.isBlank()) return false
        return send(
            JSONObject()
                .put("cmd", "confirm_action")
                .put("pending_id", pendingId)
        )
    }

    override fun sendScroll(clicks: Int): Boolean =
        send(
            JSONObject()
                .put("cmd", "action")
                .put("action", "scroll")
                .put("clicks", clicks.coerceIn(-20, 20))
        )

    private fun send(payload: JSONObject): Boolean {
        val queued = socket?.send(payload.toString()) == true
        if (!queued) {
            Log.w(TAG, "WebSocket send was not queued (no active socket or socket closing)")
        }
        return queued
    }

    private fun isCurrent(generation: Long): Boolean =
        connectionGeneration.get() == generation

    private fun isPairingRejection(code: Int): Boolean =
        code == 4001 || code == 1008

    private fun connectionFailureMessage(error: Throwable, httpCode: Int?): String = when {
        httpCode == 401 || httpCode == 403 ->
            "Host restarted — scan its new QR code to re-pair."
        error is UnknownHostException ->
            "Host not found. Verify Wi-Fi/USB network and Pair URL."
        error is ConnectException ->
            "Cannot reach LOQ host. Verify python main.py is running and firewall allows the port."
        error is SSLHandshakeException ->
            "TLS handshake failed. Check the host certificate."
        error is SocketTimeoutException ->
            "Connection timed out waiting for LOQ host."
        else ->
            "WebSocket connection failed (${error.javaClass.simpleName})."
    }
}