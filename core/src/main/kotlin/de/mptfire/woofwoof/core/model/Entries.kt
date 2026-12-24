package de.mptfire.woofwoof.core.model

import kotlinx.serialization.Serializable

/** One declared component (M1 components viewer). */
@Serializable
data class ComponentEntry(
    val t: String,          // activity | service | receiver | provider
    val n: String,          // full class name
    val e: Boolean,         // exported
    val p: String? = null,  // guard permission, if any
)

/** One requested permission with runtime grant state (M1 viewer). */
@Serializable
data class PermissionEntry(
    val n: String,
    val g: Boolean,
)

enum class PermTier { SENSITIVE, SPECIAL, STANDARD }

object PermissionTiers {
    private val SENSITIVE = setOf(
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.RECEIVE_MMS",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.READ_CALL_LOG",
        "android.permission.WRITE_CALL_LOG",
        "android.permission.CALL_PHONE",
        "android.permission.ANSWER_PHONE_CALLS",
        "android.permission.READ_PHONE_STATE",
        "android.permission.READ_PHONE_NUMBERS",
        "android.permission.BODY_SENSORS",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
    )

    private val SPECIAL = setOf(
        "android.permission.WRITE_SETTINGS",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.REQUEST_DELETE_PACKAGES",
        "android.permission.ACCESS_NOTIFICATION_POLICY",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
    )

    fun tierOf(perm: String): PermTier = when {
        perm in SENSITIVE || perm.endsWith("LOCATION") ||
            perm.contains("SMS") || perm.contains("CONTACTS") ||
            perm.contains("CALL_LOG") || perm.contains("RECORD_AUDIO") ||
            perm.contains("MICROPHONE") -> PermTier.SENSITIVE
        perm in SPECIAL || perm.contains("SETTINGS") ||
            perm.startsWith("android.permission.BIND_") -> PermTier.SPECIAL
        else -> PermTier.STANDARD
    }
}
