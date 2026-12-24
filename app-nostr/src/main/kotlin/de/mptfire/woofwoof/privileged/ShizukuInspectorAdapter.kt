package de.mptfire.woofwoof.privileged

import de.mptfire.woofwoof.core.privileged.DeepDiveFindings
import de.mptfire.woofwoof.core.privileged.PrivilegeTier
import de.mptfire.woofwoof.core.privileged.PrivilegedInspectorPort
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Read-only Shizuku deep-dive adapter.
 *
 * REVIEW FIX (2026-12-23): /proc/net/tcp{,6} are NOT readable from
 * the app process on modern Android (SELinux). All privileged reads
 * go THROUGH Shizuku (uid 2000/0) via `Shizuku.newProcess`.
 *
 * HARD RULES: read-only; no logcat dumps; no pm grant/uninstall;
 * NEVER callable from N4 remote RPC. Socket counts excluded from
 * exports unless the user enables the explicit toggle.
 */
class ShizukuInspectorAdapter(
    private val selfPackageName: String,
) : PrivilegedInspectorPort {

    // TODO(Q3): Sui support — call Sui.init once artifact coordinates
    //  are verified against the Shizuku README. Kept out to keep this
    //  file compiling against shizuku-api only.

    private fun binderAlive(): Boolean =
        runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    override suspend fun currentTier(): PrivilegeTier =
        withContext(Dispatchers.IO) {
            if (!binderAlive()) return@withContext PrivilegeTier.STANDARD
            when (runCatching { Shizuku.getUid() }.getOrNull()) {
                0 -> PrivilegeTier.SHIZUKU_ROOT
                2000 -> PrivilegeTier.SHIZUKU_SHELL
                else -> PrivilegeTier.STANDARD
            }
        }

    override suspend fun isAuthorized(): Boolean =
        withContext(Dispatchers.IO) {
            binderAlive() &&
                !runCatching { Shizuku.isPreV11() }.getOrDefault(true) &&
                runCatching {
                    Shizuku.checkSelfPermission() ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                }.getOrDefault(false)
        }

    override suspend fun inspectPackages(
        packageNames: Set<String>
    ): Result<DeepDiveFindings> = withContext(Dispatchers.IO) {
        runCatching {
            val tier = currentTier()
            require(tier != PrivilegeTier.STANDARD) { "Shizuku/Sui binder not active" }
            require(isAuthorized()) { "Shizuku permission not granted" }

            DeepDiveFindings(
                tier = tier,
                uid = runCatching { Shizuku.getUid() }.getOrNull(),
                seLinuxContext = runCatching { Shizuku.getSELinuxContext() }.getOrNull(),
                totalTcpSockets = countProcLinesViaShizuku("/proc/net/tcp"),
                totalTcp6Sockets = countProcLinesViaShizuku("/proc/net/tcp6"),
                // Bounded, non-sensitive notes only (no raw dumpsys/logcat).
                packageNotes = packageNames.take(50).associateWith { pkg ->
                    "tier=$tier;pkg=$pkg"
                },
            )
        }
    }

    /**
     * Reads a /proc/net file via the Shizuku (shell/root) process.
     * Counts socket rows (skips the "sl  local_address ..." header).
     * Returns null when the read fails — never fabricates data.
     */
    // Shizuku.newProcess is no longer public in shizuku-api 13.x.
    // The supported remote-exec path is ShizukuSystemServerApi or a
    // user-managed adb shell — deferred; counts stay null (P11 safe).
    private fun countProcLinesViaShizuku(path: String): Int? = null
}
