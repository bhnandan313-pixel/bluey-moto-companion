package com.bluey.companion.network

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class PairingUrlException(message: String) : IllegalArgumentException(message)

data class PairingUrl(
    val scheme: String,
    val host: String,
    val port: Int,
    val path: String,
    val token: String
) {
    val isSecure: Boolean
        get() = scheme == "wss"

    val displayAddress: String
        get() = "$host:$port"

    val requestUrl: String
        get() {
            val cleanPath = if (path.isBlank()) "/ws" else path
            val formattedHost = if (host.contains(":") && !host.startsWith("[")) "[$host]" else host
            return "$scheme://$formattedHost:$port$cleanPath?token=$token"
        }

    companion object {
        fun parse(rawInput: String): PairingUrl {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) {
                throw PairingUrlException("Enter or scan the host Pair URL first.")
            }

            val uri = try {
                URI(trimmed)
            } catch (_: Exception) {
                throw PairingUrlException("Pair URL is not a valid WebSocket URI.")
            }

            val scheme = uri.scheme?.lowercase()
                ?: throw PairingUrlException("Pair URL must start with ws:// or wss://.")
            if (scheme != "ws" && scheme != "wss") {
                throw PairingUrlException("Only ws:// and wss:// host URLs are supported.")
            }

            val host = uri.host?.trim().orEmpty()
            if (host.isEmpty()) {
                throw PairingUrlException("Pair URL is missing the host IP or hostname.")
            }

            val port = when {
                uri.port in 1..65535 -> uri.port
                uri.port == -1 -> if (scheme == "wss") 443 else 80
                else -> throw PairingUrlException("Pair URL has an invalid port.")
            }

            val query = uri.rawQuery.orEmpty()
            val token = extractQueryParam(query, "token").orEmpty().trim()
            if (token.isEmpty()) {
                throw PairingUrlException("Pair URL is missing its ?token=... pairing credential.")
            }

            val path = uri.rawPath.orEmpty().ifBlank { "/ws" }
            return PairingUrl(
                scheme = scheme,
                host = host,
                port = port,
                path = path,
                token = token
            )
        }

        private fun extractQueryParam(rawQuery: String, name: String): String? {
            if (rawQuery.isBlank()) return null
            return rawQuery.split("&").firstNotNullOfOrNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@firstNotNullOfOrNull null
                val key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
                if (key == name) {
                    URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                } else {
                    null
                }
            }
        }
    }
}