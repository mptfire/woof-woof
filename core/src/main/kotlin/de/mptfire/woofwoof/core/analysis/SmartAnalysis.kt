package de.mptfire.woofwoof.core.analysis

import android.content.Context
import de.mptfire.woofwoof.core.audit.AppAuditSnapshot
import de.mptfire.woofwoof.core.audit.WoofPostureCalculator
import de.mptfire.woofwoof.core.audit.WoofPostureReport
import de.mptfire.woofwoof.core.db.AppChangeEntity
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import de.mptfire.woofwoof.core.db.ChangeSeverity
import de.mptfire.woofwoof.core.db.ChangeType
import de.mptfire.woofwoof.core.model.PermissionEntry
import de.mptfire.woofwoof.core.model.PermissionTiers
import de.mptfire.woofwoof.core.model.PermTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private val json = Json { ignoreUnknownKeys = true }

/** Single-pass decode of permissionsJson (avoids decoding JSON twice per app). */
private data class ParsedPerms(
    val grantedSensitive: Set<String>,
    val hasInternet: Boolean,
)

private fun parsePermissionsOnce(row: AppSnapshotEntity): ParsedPerms =
    runCatching {
        val list = json.decodeFromString<List<PermissionEntry>>(row.permissionsJson)
        val sensitive = HashSet<String>()
        var internet = false
        for (p in list) {
            if (p.n == "android.permission.INTERNET") internet = true
            if (p.g && PermissionTiers.tierOf(p.n) == PermTier.SENSITIVE) sensitive += p.n
        }
        ParsedPerms(sensitive, internet)
    }.getOrDefault(ParsedPerms(emptySet(), true))

fun grantedSensitiveCount(row: AppSnapshotEntity): Int = parsePermissionsOnce(row).grantedSensitive.size

private fun trackerIdsOf(trackersJson: String): Set<String> {
    if (trackersJson.isBlank() || trackersJson == "[]") return emptySet()
    return runCatching {
        val arr = json.parseToJsonElement(trackersJson) as? JsonArray ?: return emptySet()
        arr.mapNotNullTo(HashSet()) { el ->
            (el as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull
        }
    }.getOrDefault(emptySet())
}

/** Severity tier grouping for Analysis findings. */
enum class AuditTier(val label: String) {
    CRITICAL("CRITICAL"),
    HIGH("HIGH"),
    MEDIUM("MEDIUM"),
    INFO("INFO"),
}

/** One Smart Analysis section entry. */
data class SectionEntry(
    val packageName: String,
    val label: String,
    val detail: String,
)

enum class SmartSection(
    val title: String,
    val tier: AuditTier,
    val shortHint: String,
    val explainer: String,
) {
    DEBUGGABLE_APPS(
        "Debuggable APKs",
        AuditTier.CRITICAL,
        "android:debuggable=true on installed app",
        "Debuggable builds allow runtime code inspection, memory attachment, and data extraction over ADB. Production apps should never ship with debuggable=true.",
    ),
    LEGACY_V1_SIG(
        "Legacy v1 JAR signature",
        AuditTier.CRITICAL,
        "Missing APK Signature Scheme v2/v3 block",
        "APK v1-only signatures do not authenticate ZIP metadata and are vulnerable to Janus-class padding attacks. Modern Android apps should use v2 or v3 signing.",
    ),
    CRITICAL_CHANGES(
        "Critical change alerts (7d)",
        AuditTier.CRITICAL,
        "Cert changes or version downgrades detected",
        "A signing certificate swap or version downgrade can indicate an untrusted repackaged build or rollback attack. Inspect the app and change log immediately.",
    ),
    CLEARTEXT_HTTP(
        "Cleartext HTTP permitted",
        AuditTier.HIGH,
        "Unencrypted HTTP allowed on network-enabled apps",
        "Apps that declare INTERNET and permit cleartext traffic can transmit data over unencrypted HTTP on untrusted Wi-Fi. Note: domain-specific exceptions in network_security_config.xml are checked at runtime by Android.",
    ),
    UNGUARDED_EXPORTS(
        "Unguarded exported components",
        AuditTier.HIGH,
        "Active non-launcher components with no permission guard",
        "Exported activities, services, receivers, or read/write-open content providers without an android:permission guard can be invoked by any other app on the device. Standard MAIN/LAUNCHER entrypoints and disabled components are excluded.",
    ),
    RISKY_PERMISSIONS(
        "3+ granted sensitive permissions",
        AuditTier.HIGH,
        "Apps holding multiple high-sensitivity grants",
        "Apps with 3 or more granted sensitive permissions (camera, microphone, location, SMS, contacts, call log) have broad access to personal data. Review and revoke unused grants in Android App Info.",
    ),
    OLD_TARGET_SDK(
        "Outdated target SDK (< 33)",
        AuditTier.MEDIUM,
        "User apps targeting older Android security baselines",
        "Apps targeting API < 33 opt out of newer Android runtime privacy controls, stricter exported-component rules, and modern storage isolation.",
    ),
    TRACKER_SDKS(
        "Embedded tracker SDKs",
        AuditTier.MEDIUM,
        "Matched during offline DEX signature scan",
        "Advertising, analytics, and attribution SDKs embedded inside app bytecode. Detected 100% offline against Woof Woof's bundled signature list — run Deep Audit to scan unscanned apps.",
    ),
    ALLOW_BACKUP(
        "Backup enabled (default)",
        AuditTier.INFO,
        "android:allowBackup=true (informational)",
        "Android defaults allowBackup to true unless explicitly disabled. On Android 12+ (API 31+), cloud and device-to-device transfers are restricted, so this is informational unless the app stores sensitive keys or wallets.",
    ),
    BATTERY_EXEMPT(
        "Battery-optimization exempt",
        AuditTier.INFO,
        "Allowed unrestricted background execution",
        "Often legitimate for alarms, VPNs, messaging, or syncing tools, but worth reviewing to ensure unwanted apps are not running continuously in the background.",
    ),
    STALE_APPS(
        "Stale apps (>90d unused)",
        AuditTier.INFO,
        "Not opened in the last 90 days",
        "Unused apps still hold permissions and expand your device's attack surface. Consider removing apps you no longer use.",
    ),
    STORAGE_HOGS(
        "Storage hogs (top 10)",
        AuditTier.INFO,
        "Largest apps by app + data size",
        "Highlights the biggest storage consumers on your device so you can audit heavy caches or bloated packages.",
    ),
}

data class SmartSectionResult(
    val section: SmartSection,
    val entries: List<SectionEntry>,
    val usageGated: Boolean = false,
    val pendingDeepAudit: Boolean = false,
)

data class AnalysisResult(
    val posture: WoofPostureReport,
    val sections: List<SmartSectionResult>,
) {
    val score: Int get() = posture.totalScore
    val scanned: Int get() = posture.analyzedCount

    fun sectionsForTier(tier: AuditTier): List<SmartSectionResult> =
        sections.filter { it.section.tier == tier }
}

/**
 * Deterministic, on-device Smart Analysis. Zero network, zero opaque scoring:
 * every pillar and finding is computed directly from local Room snapshots via
 * [WoofPostureCalculator].
 */
object SmartAnalysis {

    const val STALE_DAYS = 90L
    const val OLD_TARGET_SDK = WoofPostureCalculator.OLD_TARGET_SDK_THRESHOLD

    fun analyze(
        apps: List<AppSnapshotEntity>,
        excluded: Set<String>,
        recentChanges: List<AppChangeEntity> = emptyList(),
        hasUsageAccess: Boolean = apps.any { it.storageBytes >= 0 },
    ): AnalysisResult {
        val now = System.currentTimeMillis()
        val usable = apps.filter { it.packageName !in excluded }
        val byPkg = usable.associateBy { it.packageName }
        val sevenDaysAgo = now - 7L * 86_400_000L

        val parsedPerms = usable.associate { it.packageName to parsePermissionsOnce(it) }
        val trackerCache = usable.associate { it.packageName to trackerIdsOf(it.trackersJson) }

        val recentCriticalEvents = recentChanges.filter {
            it.detectedAtMs >= sevenDaysAgo &&
                (it.severity == ChangeSeverity.CRITICAL ||
                    it.changeType == ChangeType.VERSION_DOWNGRADE ||
                    it.changeType == ChangeType.CERT_CHANGED ||
                    it.changeType == ChangeType.APK_HASH_CHANGED)
        }
        val recentHighCriticalCount = recentChanges.count {
            it.detectedAtMs >= sevenDaysAgo &&
                (it.severity == ChangeSeverity.CRITICAL || it.severity == ChangeSeverity.HIGH)
        }

        val auditSnapshots = usable.map { row ->
            val pInfo = parsedPerms[row.packageName]
            val tIds = trackerCache[row.packageName].orEmpty()
            AppAuditSnapshot(
                packageName = row.packageName,
                label = row.label,
                versionName = row.versionName,
                versionCode = row.versionCode,
                targetSdk = row.targetSdk,
                isSystemApp = row.isSystemApp,
                isDebuggable = row.isDebuggable,
                usesCleartextTraffic = row.usesCleartextTraffic,
                hasInternetPermission = pInfo?.hasInternet ?: true,
                allowBackup = row.allowBackup,
                signingCertSha256 = row.signingCertSha256,
                signingSchemeVersion = row.signingSchemeVersion,
                baseApkSha256 = row.baseApkSha256,
                installerPackage = row.installerPackage,
                totalSizeBytes = row.storageBytes,
                unguardedExportedCount = row.unguardedExportedCount,
                grantedDangerousPermissions = pInfo?.grantedSensitive.orEmpty(),
                trackerIds = tIds,
                trackerScanned = row.baseApkSha256 != null || row.trackersJson != "[]",
                batteryExempt = row.batteryOptimizationExempt,
                lastUsedAtMs = row.lastUsedAtMs,
                lastUpdateTimeMs = row.lastUpdateTimeMs,
            )
        }

        val posture = WoofPostureCalculator.calculate(
            apps = auditSnapshots,
            recentHighCriticalChanges = recentHighCriticalCount,
            nowMs = now,
        )
        val deepPending = posture.deepScannedCount == 0 && usable.isNotEmpty()

        // CRITICAL
        val debuggable = usable
            .filter { it.isDebuggable }
            .map { SectionEntry(it.packageName, it.label, "android:debuggable=true") }

        val legacyV1 = usable
            .filter { it.signingSchemeVersion == 1 }
            .map { SectionEntry(it.packageName, it.label, "APK signature v1 only") }

        val critChanges = recentCriticalEvents
            .distinctBy { "${it.packageName}:${it.changeType}" }
            .map { ev ->
                val label = byPkg[ev.packageName]?.label ?: ev.packageName
                SectionEntry(ev.packageName, label, "${ev.changeType.name} (${ev.severity.name})")
            }

        // HIGH
        val cleartext = usable
            .filter { it.usesCleartextTraffic && (parsedPerms[it.packageName]?.hasInternet ?: true) }
            .map { SectionEntry(it.packageName, it.label, "cleartext HTTP + INTERNET") }

        val unguarded = usable
            .filter { it.unguardedExportedCount > 0 }
            .sortedByDescending { it.unguardedExportedCount }
            .map {
                SectionEntry(
                    it.packageName,
                    it.label,
                    "${it.unguardedExportedCount} open exported component${if (it.unguardedExportedCount == 1) "" else "s"}",
                )
            }

        val riskyPerms = usable
            .map { it to (parsedPerms[it.packageName]?.grantedSensitive?.size ?: 0) }
            .filter { (_, count) -> count >= 3 }
            .sortedByDescending { (_, count) -> count }
            .take(15)
            .map { (app, count) ->
                SectionEntry(app.packageName, app.label, "$count granted sensitive perms")
            }

        // MEDIUM
        val oldSdk = usable
            .filter { it.targetSdk in 1 until OLD_TARGET_SDK && !it.isSystemApp }
            .sortedBy { it.targetSdk }
            .map { SectionEntry(it.packageName, it.label, "target SDK ${it.targetSdk}") }

        val trackers = usable
            .filter { it.trackerCount > 0 }
            .sortedByDescending { it.trackerCount }
            .map {
                SectionEntry(
                    it.packageName,
                    it.label,
                    "${it.trackerCount} tracker SDK${if (it.trackerCount == 1) "" else "s"}",
                )
            }

        // INFO
        val backupEnabled = usable
            .filter { it.allowBackup }
            .map { SectionEntry(it.packageName, it.label, "allowBackup=true (Android default)") }

        val battery = usable
            .filter { it.batteryOptimizationExempt }
            .map { SectionEntry(it.packageName, it.label, "ignoring battery optimizations") }

        val hasStorageData = hasUsageAccess || usable.any { it.storageBytes >= 0 }
        val hasLastUsedData = hasUsageAccess || usable.any { it.lastUsedAtMs > 0L }

        val stale = usable
            .filter { it.lastUsedAtMs > 0 && now - it.lastUsedAtMs > STALE_DAYS * 86400_000L }
            .sortedBy { it.lastUsedAtMs }
            .take(10)
            .map {
                SectionEntry(
                    it.packageName,
                    it.label,
                    "unused ${((now - it.lastUsedAtMs) / 86400_000L)}d",
                )
            }

        val storageHogs = usable
            .filter { it.storageBytes > 0 }
            .sortedByDescending { it.storageBytes }
            .take(10)
            .map {
                SectionEntry(
                    it.packageName,
                    it.label,
                    "%.1f MB".format(it.storageBytes / 1e6),
                )
            }

        val sections = listOf(
            SmartSectionResult(SmartSection.DEBUGGABLE_APPS, debuggable),
            SmartSectionResult(SmartSection.LEGACY_V1_SIG, legacyV1, pendingDeepAudit = deepPending),
            SmartSectionResult(SmartSection.CRITICAL_CHANGES, critChanges),
            SmartSectionResult(SmartSection.CLEARTEXT_HTTP, cleartext),
            SmartSectionResult(SmartSection.UNGUARDED_EXPORTS, unguarded, pendingDeepAudit = deepPending),
            SmartSectionResult(SmartSection.RISKY_PERMISSIONS, riskyPerms),
            SmartSectionResult(SmartSection.OLD_TARGET_SDK, oldSdk),
            SmartSectionResult(SmartSection.TRACKER_SDKS, trackers, pendingDeepAudit = deepPending),
            SmartSectionResult(SmartSection.ALLOW_BACKUP, backupEnabled),
            SmartSectionResult(SmartSection.BATTERY_EXEMPT, battery),
            SmartSectionResult(SmartSection.STALE_APPS, stale, usageGated = !hasLastUsedData),
            SmartSectionResult(SmartSection.STORAGE_HOGS, storageHogs, usageGated = !hasStorageData),
        )

        return AnalysisResult(posture = posture, sections = sections)
    }
}

/** User-managed exclusions persisted locally with reactive shared StateFlow. */
class ExclusionStore(context: Context) {
    private val prefs = context.getSharedPreferences("analysis_exclusions", Context.MODE_PRIVATE)
    private val _excluded = MutableStateFlow(readPrefs())
    val excludedFlow: StateFlow<Set<String>> = _excluded.asStateFlow()

    private fun readPrefs(): Set<String> = prefs.getStringSet("pkgs", emptySet())?.toSet() ?: emptySet()

    fun excluded(): Set<String> = _excluded.value

    fun toggle(pkg: String): Set<String> {
        val cur = _excluded.value.toMutableSet()
        if (!cur.add(pkg)) cur.remove(pkg)
        val snap = cur.toSet()
        prefs.edit().putStringSet("pkgs", snap).apply()
        _excluded.value = snap
        return snap
    }
}
