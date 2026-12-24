package de.mptfire.woofwoof.core.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import de.mptfire.woofwoof.core.security.ExportSanitizer
import java.io.File

/**
 * APK extraction (baseline parity: "Extract APK"). Copies the
 * base APK into app-private cache/extracted/ (P6: never shared
 * external storage) and shares it via FileProvider.
 */
class ApkExtractor(private val context: Context) {

    fun extractDir(): File =
        File(context.cacheDir, "extracted").apply { mkdirs() }

    fun extract(packageName: String): Result<File> = runCatching {
        val pm = context.packageManager
        val ai = pm.getApplicationInfo(packageName, 0)
        val src = File(ai.sourceDir ?: error("no sourceDir"))
        require(src.exists() && src.canRead()) { "APK not readable: $src" }
        val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(packageName)
        val ver = runCatching { pm.getPackageInfo(packageName, 0).longVersionCode }.getOrDefault(0L)
        val safe = ExportSanitizer.resolveSafeCacheFile(
            extractDir(),
            "${label.take(24)}-v$ver-$packageName.apk",
        )
        src.copyTo(safe, overwrite = true)
        safe
    }

    fun list(): List<File> =
        extractDir().listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun delete(file: File): Boolean = file.delete()

    fun shareUri(file: File): Uri = FileProvider.getUriForFile(
        context, "${context.packageName}.fileprovider", file,
    )
}
