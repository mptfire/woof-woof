package de.mptfire.woofwoof.core.privileged

/**
 * Read-only privileged inspection port (:core has ZERO Shizuku/Sui
 * imports — adapters live in the app modules).
 *
 * HARD RULE: implementations must never bridge remote Nostr RPC
 * (N4) into shell/binder calls, and must never silently grant,
 * uninstall, or modify anything.
 */
enum class PrivilegeTier { STANDARD, SHIZUKU_SHELL, SHIZUKU_ROOT }

data class DeepDiveFindings(
    val tier: PrivilegeTier,
    val uid: Int?,
    val seLinuxContext: String?,
    val totalTcpSockets: Int?,
    val totalTcp6Sockets: Int?,
    val packageNotes: Map<String, String> = emptyMap(),
)

interface PrivilegedInspectorPort {
    suspend fun currentTier(): PrivilegeTier
    suspend fun isAuthorized(): Boolean
    suspend fun inspectPackages(packageNames: Set<String>): Result<DeepDiveFindings>
}
