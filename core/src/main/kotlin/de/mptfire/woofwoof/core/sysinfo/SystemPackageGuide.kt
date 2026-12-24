package de.mptfire.woofwoof.core.sysinfo

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Offline read-only system package reference guide.
 * Zero network, zero privileged execution — explains cryptic OEM/system packages.
 */
enum class SystemPackageTier(val label: String) {
    SAFE("SAFE"),
    ADVANCED("ADVANCED"),
    EXPERT("EXPERT"),
    UNSAFE("UNSAFE"),
}

@Serializable
data class SystemPackageEntry(
    val list: String = "Misc",
    val removal: String = "Expert",
    val description: String = "",
) {
    fun tier(): SystemPackageTier = when (removal.lowercase()) {
        "recommended" -> SystemPackageTier.SAFE
        "advanced" -> SystemPackageTier.ADVANCED
        "unsafe" -> SystemPackageTier.UNSAFE
        else -> SystemPackageTier.EXPERT
    }
}

object SystemPackageGuide {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile
    private var entries: Map<String, SystemPackageEntry>? = null

    fun ensureLoaded(context: Context): Map<String, SystemPackageEntry> {
        entries?.let { return it }
        return synchronized(this) {
            entries ?: loadFromAssets(context).also { entries = it }
        }
    }

    fun lookup(context: Context, packageName: String): SystemPackageEntry? =
        ensureLoaded(context)[packageName]

    private fun loadFromAssets(context: Context): Map<String, SystemPackageEntry> = runCatching {
        context.assets.open("system_packages.json").bufferedReader().use { r ->
            json.decodeFromString<Map<String, SystemPackageEntry>>(r.readText())
        }
    }.getOrDefault(emptyMap())
}
