package de.mptfire.woofwoof.core.uad

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Offline read-only system package encyclopedia.
 * Zero network, zero privileged execution — explains cryptic OEM/system packages.
 */
enum class UadTier(val label: String) {
    RECOMMENDED("SAFE"),
    ADVANCED("ADVANCED"),
    EXPERT("EXPERT"),
    UNSAFE("UNSAFE"),
}

@Serializable
data class UadEntry(
    val list: String = "Misc",
    val removal: String = "Expert",
    val description: String = "",
) {
    fun tier(): UadTier = when (removal.lowercase()) {
        "recommended" -> UadTier.RECOMMENDED
        "advanced" -> UadTier.ADVANCED
        "unsafe" -> UadTier.UNSAFE
        else -> UadTier.EXPERT
    }
}

object UadDatabase {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile
    private var entries: Map<String, UadEntry>? = null

    fun ensureLoaded(context: Context): Map<String, UadEntry> {
        entries?.let { return it }
        return synchronized(this) {
            entries ?: loadFromAssets(context).also { entries = it }
        }
    }

    fun lookup(context: Context, packageName: String): UadEntry? =
        ensureLoaded(context)[packageName]

    private fun loadFromAssets(context: Context): Map<String, UadEntry> = runCatching {
        context.assets.open("uad_mini.json").bufferedReader().use { r ->
            json.decodeFromString<Map<String, UadEntry>>(r.readText())
        }
    }.getOrDefault(emptyMap())
}
