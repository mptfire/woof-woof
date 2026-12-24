package de.mptfire.woofwoof.core.relay

/** User-configured relay entry (N1). */
data class RelayEntry(
    val url: String,
    val read: Boolean = true,
    val write: Boolean = true,
)

/**
 * Relay allowlist storage contract (:core = framework-free).
 * Real persistence lives in :nostr (RelayStore); the offline
 * build binds the no-op catalog.
 */
interface RelayCatalog {
    fun all(): List<RelayEntry>
    fun add(url: String): Boolean
    fun remove(url: String): Boolean
    fun toggleDirection(url: String, read: Boolean, write: Boolean)
}

/** Offline-build catalog: empty, immutable. */
class NoopRelayCatalog : RelayCatalog {
    override fun all() = emptyList<RelayEntry>()
    override fun add(url: String) = false
    override fun remove(url: String) = false
    override fun toggleDirection(url: String, read: Boolean, write: Boolean) = Unit
}
