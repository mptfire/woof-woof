package de.mptfire.woofwoof.core.privileged

/**
 * Fallback port for builds/devices without Shizuku: always
 * STANDARD tier, no findings. Keeps DI uniform across variants.
 */
class NoopInspectorPort : PrivilegedInspectorPort {
    override suspend fun currentTier() = PrivilegeTier.STANDARD
    override suspend fun isAuthorized() = false
    override suspend fun inspectPackages(packageNames: Set<String>) =
        Result.success(
            DeepDiveFindings(
                tier = PrivilegeTier.STANDARD,
                uid = null,
                seLinuxContext = null,
                totalTcpSockets = null,
                totalTcp6Sockets = null,
            )
        )
}
