package de.mptfire.woofwoof.nostr.relay

import android.content.Context
import de.mptfire.woofwoof.core.relay.RelayCatalog
import de.mptfire.woofwoof.core.relay.RelayEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class RelayConfig(
    val url: String,
    val read: Boolean = true,
    val write: Boolean = true,
)

/**
 * User relay allowlist (NIP-65-style in/outbox toggles). No
 * defaults, no fallback relays — the FOSS privacy spine. Actual
 * connection logic lands with the Q2 client decision.
 */
class RelayStore(context: Context) : RelayCatalog {

    private val prefs = context.getSharedPreferences("nostr_relays", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(): MutableList<RelayConfig> =
        runCatching {
            json.decodeFromString<List<RelayConfig>>(
                prefs.getString("relays", "[]") ?: "[]"
            )
        }.getOrDefault(emptyList()).toMutableList()

    private fun write(list: List<RelayConfig>) {
        prefs.edit().putString("relays", json.encodeToString(list)).apply()
    }

    override fun all(): List<RelayEntry> =
        read().map { RelayEntry(it.url, it.read, it.write) }

    override fun add(url: String): Boolean {
        val clean = url.trim().let { if (!it.startsWith("wss://") && !it.startsWith("ws://")) "wss://$it" else it }
        if (!clean.contains('.') && !clean.contains('/')) return false
        val list = read()
        if (list.any { it.url.equals(clean, ignoreCase = true) }) return false
        list.add(RelayConfig(clean))
        write(list)
        return true
    }

    override fun remove(url: String): Boolean {
        val list = read()
        val removed = list.removeAll { it.url == url }
        if (removed) write(list)
        return removed
    }

    override fun toggleDirection(url: String, read: Boolean, write: Boolean) {
        val list = read()
        val idx = list.indexOfFirst { it.url == url }
        if (idx >= 0) {
            list[idx] = list[idx].copy(read = read, write = write)
            write(list)
        }
    }
}
