package de.mptfire.woofwoof.core.scanner

import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import de.mptfire.woofwoof.core.model.ComponentEntry
import de.mptfire.woofwoof.core.model.PermissionEntry
import de.mptfire.woofwoof.core.security.ApkInspectHelpers
import de.mptfire.woofwoof.core.trackers.TrackerScanner
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json

/**
 * PackageManager scanner filling every AppSnapshotEntity field.
 * Zero network, zero telemetry — reads only local package state.
 *
 * Modes:
 * - light = true (fastScan): zero APK file I/O; reuses cached labels & heavy fields
 *   so 500+ apps populate Room in ~1-2 seconds.
 * - light = false (fullScan / scanOne): fetches components, APK hashes, signing cert,
 *   exact TLV sig-scheme, offline tracker dex-scan, storage size, and last-used.
 * - scanOneAudit: fast single-app audit (components + cert + TLV sig + optional DEX
 *   tracker scan without hashing giant APKs) for live Deep Audit.
 */
class AppScanner(private val context: Context) {

    private val pm: PackageManager get() = context.packageManager

    private val lightFlags = PackageManager.GET_PERMISSIONS
    private val heavyFlags =
        PackageManager.GET_PERMISSIONS or
            PackageManager.GET_SIGNING_CERTIFICATES or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS

    @Volatile private var cachedUsageMap: Map<String, Long> = emptyMap()
    @Volatile private var cachedUsageAtMs: Long = 0L

    class ScanContext(
        val hasUsageAccess: Boolean,
        val usageLastUsed: Map<String, Long>,
        val powerManager: PowerManager?,
        val deviceAdminPkgs: Set<String> = emptySet(),
        val launcherComponents: Set<ComponentName> = emptySet(),
    )

    fun buildScanContext(includeLaunchers: Boolean = true): ScanContext {
        val powerManager = runCatching {
            context.getSystemService(PowerManager::class.java)
        }.getOrNull()
        val admins = runCatching {
            val dpm = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
            dpm?.activeAdmins?.mapTo(HashSet()) { it.packageName }.orEmpty()
        }.getOrDefault(emptySet())
        val usageAccess = runCatching { ApkInspectHelpers.hasUsageStatsAccess(context) }.getOrDefault(false)
        val usageMap = if (usageAccess) queryAllLastUsed() else emptyMap()
        val launchers = if (includeLaunchers) queryLauncherComponents() else emptySet()
        return ScanContext(
            hasUsageAccess = usageAccess,
            usageLastUsed = usageMap,
            powerManager = powerManager,
            deviceAdminPkgs = admins,
            launcherComponents = launchers,
        )
    }

    /** Single PackageManager query per scan to exclude normal MAIN/LAUNCHER entrypoints. */
    private fun queryLauncherComponents(): Set<ComponentName> = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }
        resolved.mapNotNullTo(HashSet(resolved.size)) { ri ->
            val ai = ri.activityInfo ?: return@mapNotNullTo null
            ComponentName(ai.packageName, ai.name)
        }
    }.getOrDefault(emptySet())

    /** Single UsageStats query per scan with 3-min cache & fast 14-day event fallback. */
    private fun queryAllLastUsed(): Map<String, Long> {
        val elapsed = SystemClock.elapsedRealtime()
        if (cachedUsageMap.isNotEmpty() && elapsed - cachedUsageAtMs < USAGE_CACHE_TTL_MS) {
            return cachedUsageMap
        }
        val fresh = runCatching {
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_BEST,
                now - 90L * 86_400_000L,
                now,
            ) ?: emptyList()
            val map = HashMap<String, Long>(stats.size)
            for (s in stats) {
                val prev = map[s.packageName] ?: 0L
                if (s.lastTimeUsed > prev) map[s.packageName] = s.lastTimeUsed
            }
            // Fast 14-day event fallback (avoids iterating 90 days of raw events on every launch)
            runCatching {
                val ev = usm.queryEvents(now - 14L * 86_400_000L, now)
                val e = android.app.usage.UsageEvents.Event()
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    val pkg = e.packageName ?: continue
                    val prev = map[pkg] ?: 0L
                    if (e.timeStamp > prev) map[pkg] = e.timeStamp
                }
            }
            map
        }.getOrDefault(emptyMap())
        if (fresh.isNotEmpty()) {
            cachedUsageMap = fresh
            cachedUsageAtMs = elapsed
        }
        return fresh
    }

    suspend fun scan(
        previous: Map<String, AppSnapshotEntity>,
        light: Boolean = false,
        batchSize: Int = 50,
        onBatch: (suspend (List<AppSnapshotEntity>) -> Unit)? = null,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): List<AppSnapshotEntity> {
        val t0 = SystemClock.elapsedRealtime()
        val ctx = buildScanContext(includeLaunchers = !light)
        val results = mutableListOf<AppSnapshotEntity>()
        val batch = if (onBatch != null && batchSize > 0) ArrayList<AppSnapshotEntity>(batchSize) else null
        var skipped = 0

        if (light) {
            val infos = installedPackages(lightFlags)
            val total = infos.size
            val pmMs = SystemClock.elapsedRealtime() - t0
            onProgress?.invoke(0, total)
            for ((idx, info) in infos.withIndex()) {
                val snap = runCatching { info.toSnapshot(previous[info.packageName], light = true, ctx = ctx) }
                    .getOrNull()
                if (snap == null) {
                    skipped++
                    continue
                }
                results += snap
                if (batch != null) {
                    batch += snap
                    if (batch.size >= batchSize) {
                        onBatch?.invoke(batch.toList())
                        batch.clear()
                        onProgress?.invoke(idx + 1, total)
                    }
                }
            }
            if (batch != null && batch.isNotEmpty()) {
                onBatch?.invoke(batch.toList())
                batch.clear()
            }
            onProgress?.invoke(total, total)
            val totalMs = SystemClock.elapsedRealtime() - t0
            Log.i("WoofScan", "AppScanner(light=true): count=${results.size} skipped=$skipped pmMs=$pmMs totalMs=$totalMs")
        } else {
            // Query package names with flags=0 first, then per-package heavyFlags
            // to avoid TransactionTooLargeException on 500+ app devices.
            val names = installedPackages(0).map { it.packageName }
            val total = names.size
            val pmMs = SystemClock.elapsedRealtime() - t0
            onProgress?.invoke(0, total)
            for ((idx, pkg) in names.withIndex()) {
                val info = runCatching { packageInfoOf(pkg, heavyFlags) }.getOrNull()
                val snap = info?.let {
                    runCatching { it.toSnapshot(previous[pkg], light = false, ctx = ctx) }.getOrNull()
                }
                if (snap == null) {
                    skipped++
                    continue
                }
                results += snap
                if (batch != null) {
                    batch += snap
                    if (batch.size >= batchSize) {
                        onBatch?.invoke(batch.toList())
                        batch.clear()
                        onProgress?.invoke(idx + 1, total)
                    }
                } else if ((idx + 1) % 25 == 0) {
                    onProgress?.invoke(idx + 1, total)
                }
            }
            if (batch != null && batch.isNotEmpty()) {
                onBatch?.invoke(batch.toList())
                batch.clear()
            }
            onProgress?.invoke(total, total)
            val totalMs = SystemClock.elapsedRealtime() - t0
            Log.i("WoofScan", "AppScanner(light=false): count=${results.size} skipped=$skipped pmMs=$pmMs totalMs=$totalMs")
        }
        return results
    }

    /**
     * Phase 1 (<15 ms, zero APK hashing, zero DEX scan):
     * Immediately populates components, accurate unguarded exports, signing cert SHA-256,
     * TLV sig scheme, installer, storage, last-used, and battery state from PackageManager.
     */
    fun scanOneFast(
        packageName: String,
        prev: AppSnapshotEntity?,
        sharedCtx: ScanContext? = null,
    ): AppSnapshotEntity? = scanOneAudit(
        packageName = packageName,
        prev = prev,
        runTrackers = false,
        maxTrackerApkBytes = 0L,
        sharedCtx = sharedCtx,
    )

    /**
     * Fast deep-audit helper for single package: reads components, accurate unguarded
     * exports, cert SHA-256, TLV signature scheme, and optionally runs DEX TrackerScanner
     * on APKs <= [maxTrackerApkBytes] without doing full SHA-256 hashing.
     */
    fun scanOneAudit(
        packageName: String,
        prev: AppSnapshotEntity?,
        runTrackers: Boolean,
        maxTrackerApkBytes: Long = 80L * 1024 * 1024,
        sharedCtx: ScanContext? = null,
    ): AppSnapshotEntity? {
        val t0 = SystemClock.elapsedRealtime()
        val info = runCatching { packageInfoOf(packageName, heavyFlags) }.getOrNull() ?: return null
        val ai = info.applicationInfo ?: return null
        val ctx = sharedCtx ?: buildScanContext(includeLaunchers = true)
        val samePrev = if (prev != null &&
            prev.lastUpdateTimeMs == info.lastUpdateTime &&
            prev.versionCode == info.longVersionCode
        ) prev else null

        val label = when {
            samePrev != null && samePrev.label.isNotBlank() -> samePrev.label
            !ai.nonLocalizedLabel.isNullOrBlank() -> ai.nonLocalizedLabel.toString()
            else -> runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(packageName)
        }
        val cert = info.certSha256() ?: (samePrev?.signingCertSha256 ?: "")
        val sigScheme = info.signingSchemeVersion()
        val installer = installerOf(packageName) ?: prev?.installerPackage
        val isSysApp = isSystemLike(ai, packageName)
        val storage = if (ctx.hasUsageAccess) {
            ApkInspectHelpers.queryTotalStorageBytes(context, packageName) ?: (samePrev?.storageBytes ?: -1L)
        } else {
            samePrev?.storageBytes ?: -1L
        }
        val lastUsed = if (ctx.hasUsageAccess) {
            maxOf(ctx.usageLastUsed[packageName] ?: 0L, samePrev?.lastUsedAtMs ?: 0L)
        } else {
            samePrev?.lastUsedAtMs ?: 0L
        }
        val batteryExempt = runCatching {
            (ctx.powerManager?.isIgnoringBatteryOptimizations(packageName) ?: false) ||
                packageName in ctx.deviceAdminPkgs
        }.getOrDefault(false)

        val (trackerCount, trackersJson) = when {
            samePrev != null && (samePrev.trackersJson != "[]" || samePrev.baseApkSha256 != null) ->
                samePrev.trackerCount to samePrev.trackersJson
            runTrackers -> {
                val apkFile = ai.sourceDir?.let { File(it) }
                if (apkFile != null && apkFile.exists() && apkFile.length() <= maxTrackerApkBytes) {
                    TrackerScanner.scanApk(apkFile)
                } else {
                    (samePrev?.trackerCount ?: 0) to (samePrev?.trackersJson ?: "[]")
                }
            }
            else -> (samePrev?.trackerCount ?: 0) to (samePrev?.trackersJson ?: "[]")
        }

        val hasInternet = info.hasInternetPermission()
        val snap = AppSnapshotEntity(
            packageName = info.packageName,
            label = label,
            versionName = info.versionName,
            versionCode = info.longVersionCode,
            minSdk = ai.minSdkVersion,
            targetSdk = ai.targetSdkVersion,
            installerPackage = installer,
            signingCertSha256 = cert,
            signingSchemeVersion = sigScheme,
            baseApkSha256 = samePrev?.baseApkSha256,
            splitApksSha256 = samePrev?.splitApksSha256,
            isSystemApp = isSysApp,
            isEnabled = ai.enabled,
            isDebuggable = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            usesCleartextTraffic =
                hasInternet && ((ai.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0),
            allowBackup = (ai.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0,
            unguardedExportedCount = info.unguardedExported(ctx),
            trackerCount = trackerCount,
            permissionsJson = Json.encodeToString(info.permissionEntries()),
            trackersJson = trackersJson,
            firstInstallTimeMs = info.firstInstallTime,
            lastUpdateTimeMs = info.lastUpdateTime,
            lastSeenAtMs = System.currentTimeMillis(),
            activitiesCount = info.activities?.size ?: 0,
            servicesCount = info.services?.size ?: 0,
            receiversCount = info.receivers?.size ?: 0,
            providersCount = info.providers?.size ?: 0,
            apkPath = ai.sourceDir,
            dataDir = ai.dataDir,
            componentsJson = Json.encodeToString(info.componentEntries(ctx)),
            storageBytes = storage,
            lastUsedAtMs = lastUsed,
            batteryOptimizationExempt = batteryExempt,
        )
        Log.i("WoofScan", "AppScanner.scanOneAudit($packageName, trk=$runTrackers): ms=${SystemClock.elapsedRealtime() - t0}")
        return snap
    }

    /** Heavy single-package scan for on-demand AppDetail hash + DEX backfill with live progress. */
    suspend fun scanOne(
        packageName: String,
        prev: AppSnapshotEntity?,
        onProgress: ((step: Int, totalSteps: Int, label: String, fraction: Float) -> Unit)? = null,
    ): AppSnapshotEntity? {
        val t0 = SystemClock.elapsedRealtime()
        val info = runCatching { packageInfoOf(packageName, heavyFlags) }.getOrNull() ?: return null
        val ctx = buildScanContext(includeLaunchers = true)
        val snap = runCatching { info.toSnapshot(prev, light = false, ctx = ctx, onProgress = onProgress) }.getOrNull()
        Log.i("WoofScan", "AppScanner.scanOne($packageName): ok=${snap != null} ms=${SystemClock.elapsedRealtime() - t0}")
        return snap
    }

    private fun installedPackages(flags: Int): List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(flags)
        }

    private fun packageInfoOf(pkg: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, flags)
        }

    private fun PackageInfo.toSnapshot(
        prev: AppSnapshotEntity?,
        light: Boolean,
        ctx: ScanContext,
        onProgress: ((step: Int, totalSteps: Int, label: String, fraction: Float) -> Unit)? = null,
    ): AppSnapshotEntity {
        val ai = applicationInfo ?: throw IllegalArgumentException("no applicationInfo")
        val sameVersion = prev != null &&
            prev.lastUpdateTimeMs == lastUpdateTime &&
            prev.versionCode == longVersionCode
        val samePrev = if (sameVersion) prev else null
        val unchangedPrev = if (samePrev?.baseApkSha256 != null) samePrev else null

        val label = when {
            samePrev != null && samePrev.label.isNotBlank() -> samePrev.label
            !ai.nonLocalizedLabel.isNullOrBlank() -> ai.nonLocalizedLabel.toString()
            else -> runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(packageName)
        }

        val heavy = !light
        val signingCert = when {
            unchangedPrev != null && unchangedPrev.signingCertSha256.isNotEmpty() -> unchangedPrev.signingCertSha256
            heavy -> certSha256() ?: ""
            samePrev != null -> samePrev.signingCertSha256
            else -> ""
        }
        val sigScheme = when {
            unchangedPrev != null -> unchangedPrev.signingSchemeVersion
            heavy -> signingSchemeVersion()
            samePrev != null -> samePrev.signingSchemeVersion
            else -> 0
        }
        val hasSplits = !ai.splitSourceDirs.isNullOrEmpty()
        val baseHash = when {
            unchangedPrev != null -> unchangedPrev.baseApkSha256
            heavy -> {
                onProgress?.invoke(1, 3, "1/3 Hashing base APK 0%", 0.05f)
                hashFileSafely(ai.sourceDir) { pct ->
                    onProgress?.invoke(1, 3, "1/3 Hashing base APK $pct%", 0.05f + 0.35f * (pct / 100f))
                }
            }
            samePrev != null -> samePrev.baseApkSha256
            else -> null
        }
        val splitHashVal = when {
            unchangedPrev != null -> unchangedPrev.splitApksSha256
            heavy -> {
                if (hasSplits) {
                    val splitCount = ai.splitSourceDirs?.size ?: 0
                    onProgress?.invoke(2, 3, "2/3 Hashing $splitCount split APK(s)…", 0.42f)
                    splitHash(ai.splitSourceDirs) { done, total ->
                        val frac = 0.42f + 0.23f * (done.toFloat() / total.coerceAtLeast(1))
                        onProgress?.invoke(2, 3, "2/3 Splits ($done/$total)", frac)
                    }
                } else {
                    onProgress?.invoke(2, 3, "2/3 No split APKs", 0.65f)
                    null
                }
            }
            samePrev != null -> samePrev.splitApksSha256
            else -> null
        }
        val (trackerCount, trackersJson) = when {
            samePrev != null && samePrev.trackersJson != "[]" -> samePrev.trackerCount to samePrev.trackersJson
            unchangedPrev != null -> unchangedPrev.trackerCount to unchangedPrev.trackersJson
            heavy -> {
                onProgress?.invoke(3, 3, "3/3 Scanning DEX trackers…", 0.68f)
                TrackerScanner.scanApk(File(ai.sourceDir ?: "")) { done, total ->
                    val frac = 0.68f + 0.32f * (done.toFloat() / total.coerceAtLeast(1))
                    onProgress?.invoke(3, 3, "3/3 Scanning DEX ($done/$total)", frac)
                }
            }
            samePrev != null -> samePrev.trackerCount to samePrev.trackersJson
            else -> 0 to "[]"
        }
        if (heavy) onProgress?.invoke(3, 3, "Deep scan complete", 1f)

        val isSysApp = isSystemLike(ai, packageName)
        val installer = when {
            heavy -> installerOf(packageName)
            prev != null -> prev.installerPackage
            else -> null
        }
        val storage = when {
            ctx.hasUsageAccess && (heavy || (!isSysApp && (samePrev == null || samePrev.storageBytes < 0))) ->
                ApkInspectHelpers.queryTotalStorageBytes(context, packageName) ?: (samePrev?.storageBytes ?: -1L)
            samePrev != null -> samePrev.storageBytes
            else -> -1L
        }
        val lastUsed = when {
            ctx.hasUsageAccess -> maxOf(ctx.usageLastUsed[packageName] ?: 0L, samePrev?.lastUsedAtMs ?: 0L)
            samePrev != null -> samePrev.lastUsedAtMs
            else -> 0L
        }
        val batteryExempt = when {
            heavy || !isSysApp -> runCatching {
                (ctx.powerManager?.isIgnoringBatteryOptimizations(packageName) ?: false) ||
                    packageName in ctx.deviceAdminPkgs
            }.getOrDefault(false)
            samePrev != null -> samePrev.batteryOptimizationExempt
            else -> false
        }

        val actCount = if (heavy) (activities?.size ?: 0) else (samePrev?.activitiesCount ?: 0)
        val srvCount = if (heavy) (services?.size ?: 0) else (samePrev?.servicesCount ?: 0)
        val rcvCount = if (heavy) (receivers?.size ?: 0) else (samePrev?.receiversCount ?: 0)
        val prvCount = if (heavy) (providers?.size ?: 0) else (samePrev?.providersCount ?: 0)
        val unguarded = if (heavy) unguardedExported(ctx) else (samePrev?.unguardedExportedCount ?: 0)
        val compsJson = if (heavy) {
            Json.encodeToString(componentEntries(ctx))
        } else {
            samePrev?.componentsJson ?: "[]"
        }

        val hasInternet = hasInternetPermission()

        return AppSnapshotEntity(
            packageName = packageName,
            label = label,
            versionName = versionName,
            versionCode = longVersionCode,
            minSdk = ai.minSdkVersion,
            targetSdk = ai.targetSdkVersion,
            installerPackage = installer,
            signingCertSha256 = signingCert,
            signingSchemeVersion = sigScheme,
            baseApkSha256 = baseHash,
            splitApksSha256 = splitHashVal,
            isSystemApp = isSysApp,
            isEnabled = ai.enabled,
            isDebuggable = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            usesCleartextTraffic =
                hasInternet && ((ai.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0),
            allowBackup = (ai.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0,
            unguardedExportedCount = unguarded,
            trackerCount = trackerCount,
            permissionsJson = Json.encodeToString(permissionEntries()),
            trackersJson = trackersJson,
            firstInstallTimeMs = firstInstallTime,
            lastUpdateTimeMs = lastUpdateTime,
            lastSeenAtMs = System.currentTimeMillis(),
            activitiesCount = actCount,
            servicesCount = srvCount,
            receiversCount = rcvCount,
            providersCount = prvCount,
            apkPath = ai.sourceDir,
            dataDir = ai.dataDir,
            componentsJson = compsJson,
            storageBytes = storage,
            lastUsedAtMs = lastUsed,
            batteryOptimizationExempt = batteryExempt,
        )
    }

    private fun PackageInfo.hasInternetPermission(): Boolean =
        requestedPermissions?.any { it == "android.permission.INTERNET" } == true

    private fun installerOf(pkg: String): String? =
        runCatching { pm.getInstallSourceInfo(pkg).installingPackageName }.getOrNull()

    private fun isSystemLike(ai: ApplicationInfo, pkg: String): Boolean {
        val flags = ai.flags
        if ((flags and ApplicationInfo.FLAG_SYSTEM) != 0) return true
        if ((flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return true
        val src = ai.sourceDir.orEmpty()
        if (SYSTEM_PARTITIONS.any { src.startsWith(it) }) return true
        if (pkg in HEADLESS_GMS_SYSTEM) return true
        return false
    }

    /** Exact scheme from APK Signing Block TLV parse. */
    private fun PackageInfo.signingSchemeVersion(): Int =
        applicationInfo?.sourceDir?.let { src ->
            ApkInspectHelpers.detectHighestSigScheme(File(src))
        } ?: 1

    private fun PackageInfo.certSha256(): String? {
        val si = signingInfo ?: return null
        val first = si.apkContentsSigners?.firstOrNull()
            ?: si.signingCertificateHistory?.lastOrNull()
            ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(first.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun hashFileSafely(
        path: String?,
        onPercent: ((Int) -> Unit)? = null,
    ): String? {
        val f = path?.let { File(it) } ?: return null
        if (!f.exists() || !f.canRead()) return null
        return runCatching {
            val totalBytes = f.length().coerceAtLeast(1L)
            var readTotal = 0L
            var lastPct = -1
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                    if (onPercent != null) {
                        readTotal += n
                        val pct = ((readTotal * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        if (pct >= lastPct + 5 || pct == 100) {
                            lastPct = pct
                            onPercent(pct)
                        }
                    }
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    /** Deterministic SHA-256 over sorted splitSourceDirs (name:hash lines). */
    private fun splitHash(
        splits: Array<String>?,
        onSplit: ((done: Int, total: Int) -> Unit)? = null,
    ): String? {
        if (splits.isNullOrEmpty()) return null
        return runCatching {
            val sorted = splits.sorted()
            val lines = sorted.mapIndexedNotNull { idx, p ->
                val h = hashFileSafely(p)
                onSplit?.invoke(idx + 1, sorted.size)
                h?.let { "${File(p).name}:$it" }
            }
            if (lines.isEmpty()) return@runCatching null
            val md = MessageDigest.getInstance("SHA-256")
            md.digest(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    /** Zero-IPC grant lookup via PackageInfo.requestedPermissionsFlags. */
    private fun PackageInfo.permissionEntries(): List<PermissionEntry> {
        val perms = requestedPermissions ?: return emptyList()
        val pFlags = requestedPermissionsFlags
        return perms.mapIndexed { idx, p ->
            val granted = pFlags != null && idx < pFlags.size &&
                (pFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            PermissionEntry(n = p, g = granted)
        }
    }

    private fun PackageInfo.componentEntries(ctx: ScanContext): List<ComponentEntry> {
        val appPerm = applicationInfo?.permission?.takeIf { it.isNotBlank() }
        return buildList {
            (activities ?: emptyArray()).filterNotNull()
                .forEach { add(ComponentEntry("activity", it.name, it.exported, guardLabelOf(it, appPerm, ctx))) }
            (services ?: emptyArray()).filterNotNull()
                .forEach { add(ComponentEntry("service", it.name, it.exported, guardLabelOf(it, appPerm, ctx))) }
            (receivers ?: emptyArray()).filterNotNull()
                .forEach { add(ComponentEntry("receiver", it.name, it.exported, guardLabelOf(it, appPerm, ctx))) }
            (providers ?: emptyArray()).filterNotNull()
                .forEach { add(ComponentEntry("provider", it.name, it.exported, guardLabelOf(it, appPerm, ctx))) }
        }
    }

    private fun PackageInfo.isComponentEffectivelyEnabled(ci: ComponentInfo): Boolean {
        val state = runCatching {
            pm.getComponentEnabledSetting(ComponentName(packageName, ci.name))
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        return when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> ci.isEnabled
        }
    }

    private fun PackageInfo.isFullyGuarded(ci: ComponentInfo, appPerm: String?): Boolean {
        if (!appPerm.isNullOrBlank()) return true
        return when (ci) {
            is ProviderInfo -> !ci.readPermission.isNullOrBlank() && !ci.writePermission.isNullOrBlank()
            is android.content.pm.ActivityInfo -> !ci.permission.isNullOrBlank()
            is android.content.pm.ServiceInfo -> !ci.permission.isNullOrBlank()
            else -> false
        }
    }

    private fun PackageInfo.guardLabelOf(ci: ComponentInfo, appPerm: String?, ctx: ScanContext): String? {
        if (ci is android.content.pm.ActivityInfo && ComponentName(packageName, ci.name) in ctx.launcherComponents) {
            return "launcher-entrypoint"
        }
        return when (ci) {
            is ProviderInfo -> {
                val r = ci.readPermission?.takeIf { it.isNotBlank() }
                val w = ci.writePermission?.takeIf { it.isNotBlank() }
                when {
                    r != null && w != null -> "$r / $w"
                    r != null -> "read-only:$r (write open)"
                    w != null -> "write-only:$w (read open)"
                    else -> appPerm
                }
            }
            is android.content.pm.ActivityInfo -> ci.permission?.takeIf { it.isNotBlank() } ?: appPerm
            is android.content.pm.ServiceInfo -> ci.permission?.takeIf { it.isNotBlank() } ?: appPerm
            else -> appPerm
        }
    }

    /**
     * Accurate attack-surface count:
     *  - Excludes disabled components (manifest or runtime disabled).
     *  - Excludes normal MAIN/LAUNCHER activity entrypoints.
     *  - Respects ApplicationInfo.permission app-level fallback.
     *  - Requires BOTH read & write guards on exported ContentProviders.
     */
    private fun PackageInfo.unguardedExported(ctx: ScanContext): Int {
        val appPerm = applicationInfo?.permission?.takeIf { it.isNotBlank() }
        var count = 0
        fun tally(components: Array<out ComponentInfo>?, isActivity: Boolean = false) {
            components?.filterNotNull()?.forEach { ci ->
                if (!ci.exported) return@forEach
                if (!isComponentEffectivelyEnabled(ci)) return@forEach
                if (isActivity && ComponentName(packageName, ci.name) in ctx.launcherComponents) return@forEach
                if (!isFullyGuarded(ci, appPerm)) count++
            }
        }
        tally(activities, isActivity = true)
        tally(services)
        tally(receivers)
        tally(providers)
        return count
    }

    companion object {
        private const val USAGE_CACHE_TTL_MS = 180_000L // 3 minutes
        private val SYSTEM_PARTITIONS = listOf(
            "/system/",
            "/system_ext/",
            "/product/",
            "/vendor/",
            "/odm/",
            "/apex/",
        )
        private val HEADLESS_GMS_SYSTEM = setOf(
            "com.google.android.verifier",
            "com.google.android.safetycore",
            "com.google.android.contactkeys",
        )
    }
}
