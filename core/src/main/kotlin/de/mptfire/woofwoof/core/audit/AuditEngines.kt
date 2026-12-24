package de.mptfire.woofwoof.core.audit

/**
 * Pure-JVM audit models and deterministic engines (single source of truth).
 * Zero Android framework imports so unit tests run instantaneously on any JVM
 * and directly exercise the exact logic used in production.
 */
data class AppAuditSnapshot(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val targetSdk: Int,
    val isSystemApp: Boolean = false,
    val isDebuggable: Boolean = false,
    val usesCleartextTraffic: Boolean = false,
    val hasInternetPermission: Boolean = true,
    val allowBackup: Boolean = false,
    val signingCertSha256: String = "",
    val signingSchemeVersion: Int = 2,
    val baseApkSha256: String? = null,
    val installerPackage: String? = null,
    val totalSizeBytes: Long = -1L,
    val unguardedExportedCount: Int = 0,
    val grantedDangerousPermissions: Set<String> = emptySet(),
    val trackerIds: Set<String> = emptySet(),
    val trackerScanned: Boolean = false,
    val batteryExempt: Boolean = false,
    val lastUsedAtMs: Long = 0L,
    val lastUpdateTimeMs: Long = 0L,
)

enum class AuditSeverity(val priority: Int) {
    INFO(0),
    MEDIUM(1),
    HIGH(2),
    CRITICAL(3),
}

enum class AuditChangeKind {
    INSTALLED,
    UPDATED,
    VERSION_DOWNGRADE,
    REMOVED,
    CERT_CHANGED,
    APK_HASH_CHANGED,
    TARGET_SDK_DOWNGRADE,
    NEW_DANGEROUS_PERMISSION,
    TRACKER_ADDED,
    INSTALLER_CHANGED,
    APP_SIZE_CHANGED,
}

data class AuditChangeEvent(
    val packageName: String,
    val kind: AuditChangeKind,
    val severity: AuditSeverity,
    val oldValue: String? = null,
    val newValue: String? = null,
)

/** One pillar of the 4-pillar WOOF AUDIT GRADE (sums to 100 pts). */
data class AuditPillarScore(
    val name: String,
    val earned: Int,
    val max: Int,
    val summary: String,
)

/** Complete 4-pillar deterministic posture report. */
data class WoofPostureReport(
    val totalScore: Int,
    val grade: String,
    val hardening: AuditPillarScore,
    val exposure: AuditPillarScore,
    val privacy: AuditPillarScore,
    val hygiene: AuditPillarScore,
    val analyzedCount: Int,
    val deepScannedCount: Int,
    val criticalCount: Int,
) {
    val pillars: List<AuditPillarScore>
        get() = listOf(hardening, exposure, privacy, hygiene)
}

/**
 * Unique Woof Woof 4-Pillar Deterministic Posture Calculator:
 *  - Hardening (30 pts): Debuggable, Legacy v1 sig, Outdated targetSdk < 33, light allowBackup.
 *  - Exposure  (25 pts): Truly unguarded exported components, Cleartext HTTP (only w/ INTERNET).
 *  - Privacy   (25 pts): Granted sensitive permission load + tracker density (only on scanned APKs).
 *  - Hygiene   (20 pts): High/critical recent change-log events + stale apps (>90d).
 */
object WoofPostureCalculator {
    const val OLD_TARGET_SDK_THRESHOLD = 33
    const val STALE_MS = 90L * 86_400_000L

    fun gradeFor(score: Int): String = when {
        score >= 95 -> "A+"
        score >= 88 -> "A"
        score >= 75 -> "B"
        score >= 60 -> "C"
        score >= 45 -> "D"
        else -> "F"
    }

    fun calculate(
        apps: List<AppAuditSnapshot>,
        recentHighCriticalChanges: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
    ): WoofPostureReport {
        if (apps.isEmpty()) {
            return WoofPostureReport(
                totalScore = 100,
                grade = "A+",
                hardening = AuditPillarScore("HARDENING", 30, 30, "0 apps"),
                exposure = AuditPillarScore("EXPOSURE", 25, 25, "0 apps"),
                privacy = AuditPillarScore("PRIVACY", 25, 25, "0 apps"),
                hygiene = AuditPillarScore("HYGIENE", 20, 20, "0 apps"),
                analyzedCount = 0,
                deepScannedCount = 0,
                criticalCount = 0,
            )
        }

        val total = apps.size.toFloat()
        fun ratioDeduct(count: Int, weight: Float, cap: Int): Int =
            ((count / total) * weight).toInt().coerceIn(0, cap)

        // 1. HARDENING (30 pts)
        val debuggable = apps.count { it.isDebuggable }
        val legacyV1 = apps.count { it.signingSchemeVersion == 1 }
        val oldSdk = apps.count { it.targetSdk in 1 until OLD_TARGET_SDK_THRESHOLD && !it.isSystemApp }
        val backup = apps.count { it.allowBackup }
        val hardeningPenalty =
            minOf(14, debuggable * 7) +
                minOf(8, legacyV1 * 4) +
                ratioDeduct(oldSdk, 16f, 6) +
                ratioDeduct(backup, 3f, 2)
        val hardeningPts = (30 - hardeningPenalty).coerceIn(0, 30)

        // 2. EXPOSURE (25 pts) — cleartext only counts when INTERNET is declared
        val cleartext = apps.count { it.usesCleartextTraffic && it.hasInternetPermission }
        val unguardedApps = apps.count { it.unguardedExportedCount > 0 }
        val deepScanned = apps.count { it.signingSchemeVersion > 0 || it.baseApkSha256 != null || it.trackerScanned }
        val exposurePenalty =
            ratioDeduct(cleartext, 22f, 12) +
                if (deepScanned > 0) {
                    ((unguardedApps / deepScanned.toFloat()) * 20f).toInt().coerceIn(0, 13)
                } else {
                    0
                }
        val exposurePts = (25 - exposurePenalty).coerceIn(0, 25)

        // 3. PRIVACY (25 pts) — never penalizes unscanned APKs for trackers
        val heavyPermApps = apps.count { it.grantedDangerousPermissions.size >= 3 }
        val scannedForTrackers = apps.filter { it.trackerScanned || it.baseApkSha256 != null || it.trackerIds.isNotEmpty() }
        val trackerApps = scannedForTrackers.count { it.trackerIds.isNotEmpty() }
        val trackerPenalty = if (scannedForTrackers.isNotEmpty()) {
            ((trackerApps / scannedForTrackers.size.toFloat()) * 16f).toInt().coerceIn(0, 12)
        } else {
            0
        }
        val privacyPenalty = ratioDeduct(heavyPermApps, 24f, 13) + trackerPenalty
        val privacyPts = (25 - privacyPenalty).coerceIn(0, 25)

        // 4. HYGIENE (20 pts)
        val staleApps = apps.count { it.lastUsedAtMs > 0L && nowMs - it.lastUsedAtMs > STALE_MS }
        val hygienePenalty =
            minOf(12, recentHighCriticalChanges * 4) +
                ratioDeduct(staleApps, 14f, 8)
        val hygienePts = (20 - hygienePenalty).coerceIn(0, 20)

        val totalScore = (hardeningPts + exposurePts + privacyPts + hygienePts).coerceIn(0, 100)
        val criticalCount = debuggable + legacyV1 + recentHighCriticalChanges

        return WoofPostureReport(
            totalScore = totalScore,
            grade = gradeFor(totalScore),
            hardening = AuditPillarScore(
                "HARDENING",
                hardeningPts,
                30,
                "$debuggable dbg · $legacyV1 v1 · $oldSdk old-sdk",
            ),
            exposure = AuditPillarScore(
                "EXPOSURE",
                exposurePts,
                25,
                if (deepScanned == 0) "$cleartext http · exports pending"
                else "$cleartext http · $unguardedApps open",
            ),
            privacy = AuditPillarScore(
                "PRIVACY",
                privacyPts,
                25,
                "$heavyPermApps 3+perm · $trackerApps/${scannedForTrackers.size} trk",
            ),
            hygiene = AuditPillarScore(
                "HYGIENE",
                hygienePts,
                20,
                "$recentHighCriticalChanges alerts · $staleApps stale",
            ),
            analyzedCount = apps.size,
            deepScannedCount = deepScanned,
            criticalCount = criticalCount,
        )
    }
}

object SnapshotDiffEngine {
    const val SIZE_SPIKE_MIN_BYTES = 10L * 1024 * 1024
    const val SIZE_SPIKE_RATIO = 1.5

    fun normalizeCert(raw: String): String =
        raw.trim().replace(":", "").uppercase()

    /**
     * Computes severity-ordered diffs between two snapshot lists.
     * When [previous] is empty (first-run baseline), returns emptyList() silently.
     */
    fun diff(
        previous: List<AppAuditSnapshot>,
        current: List<AppAuditSnapshot>,
        includeHeavy: Boolean = true,
    ): List<AuditChangeEvent> {
        if (previous.isEmpty()) return emptyList()

        val prevByPkg = previous.associateBy { it.packageName }
        val curByPkg = current.associateBy { it.packageName }
        val events = mutableListOf<AuditChangeEvent>()

        for (cur in current) {
            val prev = prevByPkg[cur.packageName]
            if (prev == null) {
                events += AuditChangeEvent(
                    packageName = cur.packageName,
                    kind = AuditChangeKind.INSTALLED,
                    severity = AuditSeverity.INFO,
                    newValue = "${cur.versionName ?: ""}(${cur.versionCode})",
                )
                continue
            }

            if (cur.versionCode > prev.versionCode) {
                events += AuditChangeEvent(
                    packageName = cur.packageName,
                    kind = AuditChangeKind.UPDATED,
                    severity = AuditSeverity.INFO,
                    oldValue = "${prev.versionName ?: ""}(${prev.versionCode})",
                    newValue = "${cur.versionName ?: ""}(${cur.versionCode})",
                )
            } else if (cur.versionCode < prev.versionCode) {
                events += AuditChangeEvent(
                    packageName = cur.packageName,
                    kind = AuditChangeKind.VERSION_DOWNGRADE,
                    severity = AuditSeverity.HIGH,
                    oldValue = "${prev.versionName ?: ""}(${prev.versionCode})",
                    newValue = "${cur.versionName ?: ""}(${cur.versionCode})",
                )
            } else if (prev.lastUpdateTimeMs > 0L && cur.lastUpdateTimeMs > prev.lastUpdateTimeMs + 1000L) {
                events += AuditChangeEvent(
                    packageName = cur.packageName,
                    kind = AuditChangeKind.UPDATED,
                    severity = AuditSeverity.INFO,
                    oldValue = "${prev.versionName ?: ""}(${prev.versionCode})",
                    newValue = "${cur.versionName ?: ""}(${cur.versionCode}) [reinstalled]",
                )
            }

            if (cur.targetSdk in 1 until prev.targetSdk) {
                events += AuditChangeEvent(
                    packageName = cur.packageName,
                    kind = AuditChangeKind.TARGET_SDK_DOWNGRADE,
                    severity = AuditSeverity.HIGH,
                    oldValue = prev.targetSdk.toString(),
                    newValue = cur.targetSdk.toString(),
                )
            }

            val addedPerms = (cur.grantedDangerousPermissions - prev.grantedDangerousPermissions).sorted()
            if (addedPerms.isNotEmpty()) {
                events += AuditChangeEvent(
                    packageName = cur.packageName,
                    kind = AuditChangeKind.NEW_DANGEROUS_PERMISSION,
                    severity = AuditSeverity.HIGH,
                    newValue = addedPerms.joinToString(","),
                )
            }

            if (includeHeavy) {
                val pCert = normalizeCert(prev.signingCertSha256)
                val cCert = normalizeCert(cur.signingCertSha256)
                if (pCert.isNotEmpty() && cCert.isNotEmpty() && pCert != cCert) {
                    events += AuditChangeEvent(
                        packageName = cur.packageName,
                        kind = AuditChangeKind.CERT_CHANGED,
                        severity = AuditSeverity.CRITICAL,
                        oldValue = pCert.take(16),
                        newValue = cCert.take(16),
                    )
                }

                val pHash = prev.baseApkSha256?.let(::normalizeCert).orEmpty()
                val cHash = cur.baseApkSha256?.let(::normalizeCert).orEmpty()
                if (pHash.isNotEmpty() && cHash.isNotEmpty() && pHash != cHash) {
                    events += AuditChangeEvent(
                        packageName = cur.packageName,
                        kind = AuditChangeKind.APK_HASH_CHANGED,
                        severity = AuditSeverity.HIGH,
                        oldValue = pHash.take(16),
                        newValue = cHash.take(16),
                    )
                }

                if (prev.installerPackage != null && prev.installerPackage != cur.installerPackage) {
                    events += AuditChangeEvent(
                        packageName = cur.packageName,
                        kind = AuditChangeKind.INSTALLER_CHANGED,
                        severity = AuditSeverity.MEDIUM,
                        oldValue = prev.installerPackage,
                        newValue = cur.installerPackage,
                    )
                }

                val addedTrackers = (cur.trackerIds - prev.trackerIds).sorted()
                if (addedTrackers.isNotEmpty()) {
                    events += AuditChangeEvent(
                        packageName = cur.packageName,
                        kind = AuditChangeKind.TRACKER_ADDED,
                        severity = AuditSeverity.MEDIUM,
                        newValue = addedTrackers.joinToString(","),
                    )
                }

                if (prev.totalSizeBytes >= 0 && cur.totalSizeBytes >= 0 &&
                    cur.totalSizeBytes >= prev.totalSizeBytes * SIZE_SPIKE_RATIO &&
                    cur.totalSizeBytes - prev.totalSizeBytes >= SIZE_SPIKE_MIN_BYTES
                ) {
                    events += AuditChangeEvent(
                        packageName = cur.packageName,
                        kind = AuditChangeKind.APP_SIZE_CHANGED,
                        severity = AuditSeverity.MEDIUM,
                        oldValue = prev.totalSizeBytes.toString(),
                        newValue = cur.totalSizeBytes.toString(),
                    )
                }
            }
        }

        for (pkg in prevByPkg.keys - curByPkg.keys) {
            events += AuditChangeEvent(
                packageName = pkg,
                kind = AuditChangeKind.REMOVED,
                severity = AuditSeverity.MEDIUM,
                oldValue = prevByPkg[pkg]?.label,
            )
        }

        return events.sortedWith(
            compareByDescending<AuditChangeEvent> { it.severity.priority }
                .thenBy { it.packageName }
        )
    }

    /** Single-package diff helper for scanOneFast / scanOneHeavy. */
    fun diffPair(
        prev: AppAuditSnapshot,
        cur: AppAuditSnapshot,
        includeHeavy: Boolean,
    ): List<AuditChangeEvent> = diff(listOf(prev), listOf(cur), includeHeavy = includeHeavy)
}
