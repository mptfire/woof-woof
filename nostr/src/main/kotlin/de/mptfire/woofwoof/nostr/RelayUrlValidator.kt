package de.mptfire.woofwoof.nostr

import java.net.InetAddress
import java.net.URI

object RelayUrlValidator {
    sealed interface ValidationResult {
        data class Valid(val normalizedUrl: String) : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
    }

    fun validate(rawInput: String, allowTorOnionWs: Boolean = false): ValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.length > 256) {
            return ValidationResult.Invalid("Relay URL must be 1–256 characters")
        }
        val uri = runCatching { URI(trimmed) }.getOrElse {
            return ValidationResult.Invalid("Malformed URI")
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
            ?: return ValidationResult.Invalid("Missing host")

        if (uri.userInfo != null) return ValidationResult.Invalid("Embedded credentials forbidden")
        if (uri.fragment != null) return ValidationResult.Invalid("Fragments forbidden")

        val isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
        val isOnion = host.endsWith(".onion")

        when (scheme) {
            "wss" -> Unit
            "ws" -> if (!isLoopback && !(allowTorOnionWs && isOnion)) {
                return ValidationResult.Invalid("Cleartext ws:// allowed only for localhost or Tor .onion")
            }
            else -> return ValidationResult.Invalid("Scheme must be wss:// (or ws:// on loopback/Tor)")
        }

        // Reject raw private/link-local IPs unless loopback
        if (!isLoopback && !isOnion && host.matches(Regex("^[0-9.:=\\[\\]]+$"))) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull()
            if (addr != null && (addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress)) {
                return ValidationResult.Invalid("Private LAN IP relays are blocked")
            }
        }

        val portPart = when {
            uri.port == -1 -> ""
            scheme == "wss" && uri.port == 443 -> ""
            scheme == "ws" && uri.port == 80 -> ""
            else -> ":${uri.port}"
        }
        val path = uri.rawPath.orEmpty().trimEnd('/')
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return ValidationResult.Valid("$scheme://$host$portPart$path$query")
    }
}
