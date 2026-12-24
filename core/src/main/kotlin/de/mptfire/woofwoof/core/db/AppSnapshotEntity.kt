package de.mptfire.woofwoof.core.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Latest observed state per installed package.
 * Never purged by age — rows are deleted only AFTER recording a REMOVED AppChangeEntity.
 */
@Entity(tableName = "app_snapshots")
data class AppSnapshotEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val installerPackage: String?,
    val signingCertSha256: String,
    val signingSchemeVersion: Int,
    val baseApkSha256: String?,        // Matched against NIP-82 kind:3063 assets
    val splitApksSha256: String?,      // Deterministic SHA-256 over sorted splitSourceDirs
    val isSystemApp: Boolean,
    val isEnabled: Boolean,
    val isDebuggable: Boolean,
    val usesCleartextTraffic: Boolean,
    val allowBackup: Boolean,
    val unguardedExportedCount: Int,
    val trackerCount: Int,
    val permissionsJson: String,       // Sorted JSON array of requested permissions
    val trackersJson: String,          // Sorted JSON array of offline-matched tracker IDs
    val firstInstallTimeMs: Long,
    val lastUpdateTimeMs: Long,
    val lastSeenAtMs: Long,
    // REVIEW PATCH (2026-12-23): original app's feature #3 parity —
    // component counts for the M1 components viewer. Added while
    // schema is still v1 (pre-release) to avoid a Room migration.
    val activitiesCount: Int,
    val servicesCount: Int,
    val receiversCount: Int,
    val providersCount: Int,
    // REVIEW PATCH 2 (2026-12-23): original parity — package paths.
    val apkPath: String?,
    val dataDir: String?,
    // M1 viewers: full component + permission detail as JSON.
    val componentsJson: String,
    // PLAY-LISTING PARITY PATCH (2026-12-23): fields our RE index
    // missed — storage size, last-used, battery-optimization state.
    // storage/lastUsed require PACKAGE_USAGE_STATS (special access);
    // defaults signal "unavailable" exactly like the original gates.
    val storageBytes: Long,          // -1 = usage access not granted
    val lastUsedAtMs: Long,          // 0 = usage access not granted
    val batteryOptimizationExempt: Boolean,
)
