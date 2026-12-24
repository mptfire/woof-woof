package de.mptfire.woofwoof.core.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ChangeType {
    INSTALLED,
    UPDATED,
    VERSION_DOWNGRADE,
    REMOVED,
    CERT_CHANGED,
    APK_HASH_CHANGED,
    NEW_DANGEROUS_PERMISSION,
    TRACKER_ADDED,
    INSTALLER_CHANGED,
    TARGET_SDK_DOWNGRADE,
    APP_SIZE_CHANGED,
}

enum class ChangeSeverity { INFO, MEDIUM, HIGH, CRITICAL }

/**
 * Immutable security-graded change log.
 * Subject to configurable retention purge (default 7 days).
 */
@Entity(
    tableName = "app_changes",
    indices = [Index("detectedAtMs"), Index("packageName")]
)
data class AppChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val changeType: ChangeType,
    val severity: ChangeSeverity,
    val oldValueJson: String?,
    val newValueJson: String?,
    val detectedAtMs: Long,
    val alertedAtMs: Long? = null
)
