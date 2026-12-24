package de.mptfire.woofwoof.core.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import de.mptfire.woofwoof.core.model.ComponentEntry
import de.mptfire.woofwoof.core.model.PermissionEntry
import de.mptfire.woofwoof.core.security.ExportSanitizer
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Field groups users can toggle (baseline: "choose which fields"). */
data class ExportFields(
    val identity: Boolean = true,
    val dates: Boolean = true,
    val security: Boolean = true,
    val crypto: Boolean = true,
    val sources: Boolean = false,
    val components: Boolean = false,
)

enum class ExportFormat(val ext: String, val mime: String) {
    CSV("csv", "text/csv"),
    TXT("txt", "text/plain"),
    JSON("json", "application/json"),
    HTML("html", "text/html"),
    PDF("pdf", "application/pdf"),
}

/**
 * Offline report exporter. Everything stays local: user picks the
 * destination via SAF (or cache for sharing). Zero network.
 */
class ReportExporter(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    private fun fmtMs(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(dateFmt)

    private fun fmtNow(): String = fmtMs(System.currentTimeMillis())

    fun cacheFile(format: ExportFormat): File =
        ExportSanitizer.resolveSafeCacheFile(
            File(context.cacheDir, "exports").apply { mkdirs() },
            "woof-report-${System.currentTimeMillis()}.${format.ext}",
        )

    suspend fun writeTo(
        uri: Uri,
        format: ExportFormat,
        fields: ExportFields,
        rows: List<AppSnapshotEntity>,
    ): Result<Int> = runCatching {
        val bytes = render(format, fields, rows)
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(bytes)
        } ?: error("SAF stream unavailable")
        rows.size
    }

    /** Direct file variant (cache/share flows). */
    suspend fun writeTo(
        file: File,
        format: ExportFormat,
        fields: ExportFields,
        rows: List<AppSnapshotEntity>,
    ): Result<Int> = runCatching {
        file.outputStream().use { it.write(render(format, fields, rows)) }
        rows.size
    }

    private fun render(
        format: ExportFormat,
        fields: ExportFields,
        rows: List<AppSnapshotEntity>,
    ): ByteArray = when (format) {
        ExportFormat.CSV -> toCsv(rows, fields).toByteArray(Charsets.UTF_8)
        ExportFormat.TXT -> toTxt(rows, fields).toByteArray(Charsets.UTF_8)
        ExportFormat.JSON -> toJson(rows, fields).toByteArray(Charsets.UTF_8)
        ExportFormat.HTML -> toHtml(rows, fields).toByteArray(Charsets.UTF_8)
        ExportFormat.PDF -> toPdf(rows, fields)
    }

    // ---------- CSV ----------
    fun toCsv(rows: List<AppSnapshotEntity>, f: ExportFields): String {
        val header = columns(f)
        val body = rows.joinToString("\n") { r ->
            values(r, f).joinToString(",") { ExportSanitizer.escapeCsvCell(it) }
        }
        return header.joinToString(",") { ExportSanitizer.escapeCsvCell(it) } + "\n" + body + "\n"
    }

    // ---------- TXT ----------
    fun toTxt(rows: List<AppSnapshotEntity>, f: ExportFields): String = buildString {
        appendLine("Woof Woof — App Inventory Report")
        appendLine("Generated: ${fmtNow()} · ${rows.size} apps")
        appendLine("=".repeat(56))
        rows.forEach { r ->
            appendLine()
            values(r, f).chunked(2).forEach { pair ->
                appendLine("  " + pair.joinToString("    "))
            }
        }
    }

    // ---------- JSON ----------
    fun toJson(rows: List<AppSnapshotEntity>, f: ExportFields): String =
        buildJsonObject {
            put("generatedAt", fmtNow())
            put("count", rows.size)
            put(
                "apps",
                JsonArray(rows.map { r -> rowJson(r, f) }),
            )
        }.toString()

    private fun rowJson(r: AppSnapshotEntity, f: ExportFields): JsonObject = buildJsonObject {
        if (f.identity) {
            put("label", r.label); put("packageName", r.packageName)
            put("versionName", r.versionName); put("versionCode", r.versionCode)
            put("minSdk", r.minSdk); put("targetSdk", r.targetSdk)
            put("isSystem", r.isSystemApp); put("enabled", r.isEnabled)
        }
        if (f.dates) {
            put("installedAt", r.firstInstallTimeMs); put("updatedAt", r.lastUpdateTimeMs)
            put("storageBytes", r.storageBytes); put("lastUsedAt", r.lastUsedAtMs)
            put("batteryOptimizationExempt", r.batteryOptimizationExempt)
        }
        if (f.security) {
            put("debuggable", r.isDebuggable)
            put("cleartext", r.usesCleartextTraffic)
            put("allowBackup", r.allowBackup)
            put("unguardedExports", r.unguardedExportedCount)
            put("trackers", r.trackerCount)
        }
        if (f.crypto) {
            put("certSha256", r.signingCertSha256)
            put("signingScheme", r.signingSchemeVersion)
            put("baseApkSha256", r.baseApkSha256)
            put("splitApksSha256", r.splitApksSha256)
        }
        if (f.sources) {
            put("installer", r.installerPackage)
            put("apkPath", r.apkPath); put("dataDir", r.dataDir)
        }
        if (f.components) {
            put("components", runCatching { json.decodeFromString<JsonArray>(r.componentsJson) }
                .getOrDefault(JsonArray(emptyList())))
            put(
                "permissions",
                runCatching {
                    val perms = json.decodeFromString<List<PermissionEntry>>(r.permissionsJson)
                    buildJsonArray {
                        perms.forEach { p ->
                            add(buildJsonObject { put("name", p.n); put("granted", p.g) })
                        }
                    }
                }.getOrDefault(JsonArray(emptyList())),
            )
        }
    }

    // ---------- HTML ----------
    fun toHtml(rows: List<AppSnapshotEntity>, f: ExportFields): String {
        val esc = de.mptfire.woofwoof.core.security.ExportSanitizer::escapeHtml
        return buildString {
        appendLine("<!DOCTYPE html><html><head><meta charset='utf-8'>")
        appendLine("<title>Woof Woof Report</title><style>")
        appendLine("body{background:#0D0D12;color:#F8FAFC;font-family:monospace;padding:24px}")
        appendLine("table{border-collapse:collapse;width:100%}")
        appendLine("th,td{border:1px solid #2A2A40;padding:6px 8px;font-size:12px}")
        appendLine("th{background:#1F1F30;text-align:left}")
        appendLine("</style></head><body>")
        appendLine("<h1>Woof Woof — App Inventory</h1>")
        appendLine("<p>${rows.size} apps · generated ${esc(fmtNow())}</p>")
        appendLine("<table><thead><tr>${columns(f).joinToString("") { "<th>${esc(it)}</th>" }}</tr></thead><tbody>")
        rows.forEach { r ->
            appendLine("<tr>" + values(r, f).joinToString("") { "<td>${esc(it)}</td>" } + "</tr>")
        }
        appendLine("</tbody></table></body></html>")
        }
    }

    // ---------- PDF (android.graphics.pdf, no deps) ----------
    fun toPdf(rows: List<AppSnapshotEntity>, f: ExportFields): ByteArray {
        val doc = PdfDocument()
        try {
            val pageW = 595; val pageH = 842; val margin = 24f
            val headPaint = Paint().apply { isFakeBoldText = true; textSize = 11f; setARGB(255, 9, 9, 13) }
            val textPaint = Paint().apply { textSize = 9f; setARGB(255, 30, 30, 40) }
            // ~30 rows/page fits A4 at 25pt per row + margins (38 overflowed)
            val pages = rows.chunked(30).toMutableList()
            if (pages.isEmpty()) pages.add(emptyList())
            fun ellipsize(s: String, max: Int) =
                if (s.length > max) s.take(max - 1) + "…" else s
            pages.forEachIndexed { i, chunk ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create())
                val c: Canvas = page.canvas
                var y = margin
                if (i == 0) {
                    c.drawText(ellipsize("Woof Woof — App Inventory (${rows.size} apps)", 62), margin, y, headPaint); y += 18f
                }
                chunk.forEach { r ->
                    y += 14f
                    c.drawText(
                        ellipsize("${r.label} — ${r.packageName}", 66), margin, y, textPaint,
                    )
                    y += 11f
                    c.drawText(
                        ellipsize(
                            "v${r.versionName}(${r.versionCode}) sdk ${r.minSdk}/${r.targetSdk} " +
                                "trackers ${r.trackerCount} flags[${flagsOf(r)}]",
                            78,
                        ),
                        margin + 8f, y, textPaint,
                    )
                }
                doc.finishPage(page)
            }
            val out = java.io.ByteArrayOutputStream()
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }

    private fun flagsOf(r: AppSnapshotEntity): String = buildList {
        if (r.isDebuggable) add("dbg")
        if (r.usesCleartextTraffic) add("clr")
        if (r.allowBackup) add("bak")
        if (r.unguardedExportedCount > 0) add("exp:${r.unguardedExportedCount}")
    }.joinToString(",")

    // ---------- columns ----------
    fun columns(f: ExportFields): List<String> = buildList {
        if (f.identity) addAll(listOf("label", "package", "version", "versionCode", "minSdk", "targetSdk", "type"))
        if (f.dates) addAll(listOf("installedAt", "updatedAt", "storageBytes", "lastUsedAt", "batteryExempt"))
        if (f.security) addAll(listOf("debuggable", "cleartext", "allowBackup", "unguardedExports", "trackers"))
        if (f.crypto) addAll(listOf("certSha256", "signingScheme", "baseApkSha256", "splitApksSha256"))
        if (f.sources) addAll(listOf("installer", "apkPath", "dataDir"))
        if (f.components) addAll(listOf("activities", "services", "receivers", "providers"))
    }

    fun values(r: AppSnapshotEntity, f: ExportFields): List<String> = buildList {
        if (f.identity) addAll(listOf(
            r.label, r.packageName, r.versionName ?: "?", r.versionCode.toString(),
            r.minSdk.toString(), r.targetSdk.toString(),
            if (r.isSystemApp) "system" else "user",
        ))
        if (f.dates) addAll(listOf(
            fmtMs(r.firstInstallTimeMs), fmtMs(r.lastUpdateTimeMs),
            r.storageBytes.toString(),
            if (r.lastUsedAtMs > 0) fmtMs(r.lastUsedAtMs) else "n/a",
            r.batteryOptimizationExempt.toString(),
        ))
        if (f.security) addAll(listOf(
            r.isDebuggable.toString(), r.usesCleartextTraffic.toString(),
            r.allowBackup.toString(), r.unguardedExportedCount.toString(), r.trackerCount.toString(),
        ))
        if (f.crypto) addAll(listOf(
            r.signingCertSha256, r.signingSchemeVersion.toString(),
            r.baseApkSha256 ?: "", r.splitApksSha256 ?: "",
        ))
        if (f.sources) addAll(listOf(r.installerPackage ?: "", r.apkPath ?: "", r.dataDir ?: ""))
        if (f.components) addAll(listOf(
            r.activitiesCount.toString(), r.servicesCount.toString(),
            r.receiversCount.toString(), r.providersCount.toString(),
        ))
    }

    /** ComponentEntry helper kept here so callers never touch JSON. */
    fun decodeComponents(row: AppSnapshotEntity): List<ComponentEntry> =
        runCatching { json.decodeFromString<List<ComponentEntry>>(row.componentsJson) }
            .getOrDefault(emptyList())
}
