package com.bluey.companion.network

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class PairingUrl private constructor(
    val scheme: String,
    val host: String,
    val port: Int,
    val path: String,
    private val token: String,
    internal val requestUrl: String
) {
    val displayAddress: String
        get() {
            val displayHost = if (host.contains(':')) "[$host]" else host
            return "$displayHost:$port"
        }

    override fun toString(): String = "PairingUrl($displayAddress, token=[redacted])"

    companion object {
        fun parse(value: String): PairingUrl {
            val uri = try {
                URI(value.trim())
            } catch (_: Exception) {
                throw PairingUrlException("Enter a valid host Pair URL.")
            }

            val scheme = uri.scheme?.lowercase()
            if (scheme != "ws" && scheme != "wss") {
                throw PairingUrlException("Pair URL must start with ws:// or wss://.")
            }
            if (uri.rawUserInfo != null || uri.rawFragment != null) {
                throw PairingUrlException("Pair URL must not contain user information or a fragment.")
            }

            val host = uri.host?.takeIf { it.isNotBlank() }
                ?: throw PairingUrlException("Pair URL must include a host.")
            val port = uri.port
            if (port != -1 && port !in 1..65535) {
                throw PairingUrlException("Pair URL contains an invalid port.")
            }

            val query = uri.rawQuery
                ?: throw PairingUrlException("Pair URL is missing its token.")
            val tokens = query.split('&').mapNotNull { item ->
                val separator = item.indexOf('=')
                val key = decodeQueryPart(if (separator < 0) item else item.substring(0, separator))
                if (key != "token") {
                    null
                } else {
                    decodeQueryPart(if (separator < 0) "" else item.substring(separator + 1))
                }
            }
            if (tokens.size != 1 || tokens.single().isBlank()) {
                throw PairingUrlException("Pair URL must contain exactly one non-empty token.")
            }

            val path = uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
            val authority = uri.rawAuthority
                ?: throw PairingUrlException("Pair URL must include a host.")
            val requestUrl = "$scheme://$authority$path?$query"
            val effectivePort = if (port == -1) {
                if (scheme == "wss") 443 else 80
            } else {
                port
            }

            return PairingUrl(
                scheme = scheme,
                host = host,
                port = effectivePort,
                path = path,
                token = tokens.single(),
                requestUrl = requestUrl
            )
        }

        private fun decodeQueryPart(value: String): String = try {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            throw PairingUrlException("Pair URL contains invalid query encoding.")
        } catch (_: java.io.UnsupportedEncodingException) {
            throw PairingUrlException("Pair URL contains invalid query encoding.")
        }
    }
}

class PairingUrlException(message: String) : IllegalArgumentException(message)
