package de.mptfire.woofwoof.core.verify

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure-JVM offline APK verifier following NIP-82 / local hash bundle security invariants:
 *  1. Zero per-app network queries — runs strictly against user-pasted hashes or local files.
 *  2. Full split-APK coverage — a matching base APK never masks a tampered split.
 *  3. Two-way identity binding — packageName + normalized cert SHA-256 + APK SHA-256.
 */
enum class OfflineVerifyStatus {
    MATCH_APK,
    MATCH_CERT,
    MATCH_BOTH,
    HASH_MISMATCH,
    CERT_MISMATCH,
    INVALID_INPUT,
}

data class OfflineVerifyResult(
    val status: OfflineVerifyStatus,
    val summary: String,
)

data class BundleHashEntry(
    val packageName: String? = null,
    val fileName: String? = null,
    val apkSha256: String? = null,
    val certSha256: String? = null,
    val source: String = "bundle",
)

data class BundleMatchRow(
    val packageName: String,
    val label: String,
    val status: OfflineVerifyStatus,
    val detail: String,
)

object ApkVerifier {

    private val HEX_64 = Regex("^[0-9a-f]{64}$")
    private val json = Json { ignoreUnknownKeys = true }

    fun normalizeDigest(raw: String?): String =
        raw.orEmpty()
            .trim()
            .removePrefix("sha256:")
            .removePrefix("SHA256:")
            .replace(":", "")
            .replace(" ", "")
            .lowercase()

    fun isValidSha256(raw: String?): Boolean = HEX_64.matches(normalizeDigest(raw))

    /** Single-app instant comparison against a user-pasted SHA-256 (from GitHub, ngit, F-Droid, or release checksums). */
    fun verifySingle(
        pastedRaw: String,
        installedBaseHash: String?,
        installedCertHash: String?,
        installedSplitHash: String? = null,
    ): OfflineVerifyResult {
        val target = normalizeDigest(pastedRaw)
        if (!HEX_64.matches(target)) {
            return OfflineVerifyResult(
                OfflineVerifyStatus.INVALID_INPUT,
                "Expected 64-char SHA-256 hex (colons/sha256: prefix allowed).",
            )
        }
        val base = normalizeDigest(installedBaseHash)
        val cert = normalizeDigest(installedCertHash)
        val split = normalizeDigest(installedSplitHash)

        return when {
            base.isNotEmpty() && target == base ->
                OfflineVerifyResult(OfflineVerifyStatus.MATCH_APK, "EXACT MATCH: Base APK SHA-256")
            cert.isNotEmpty() && target == cert ->
                OfflineVerifyResult(OfflineVerifyStatus.MATCH_CERT, "EXACT MATCH: Signing Certificate SHA-256")
            split.isNotEmpty() && target == split ->
                OfflineVerifyResult(OfflineVerifyStatus.MATCH_APK, "EXACT MATCH: Combined Split APKs SHA-256")
            base.isEmpty() && cert.isEmpty() ->
                OfflineVerifyResult(OfflineVerifyStatus.INVALID_INPUT, "Run hash scan on this app first.")
            else ->
                OfflineVerifyResult(OfflineVerifyStatus.HASH_MISMATCH, "MISMATCH: does not match base APK, split, or cert SHA-256.")
        }
    }

    /**
     * Parses local verification bundles offline:
     *  - SHA256SUMS plain text (`<64-hex>  <filename.apk>`)
     *  - GitHub Release JSON (`assets[].digest` = `sha256:...` + `assets[].name`)
     *  - F-Droid `index-v2.json` subset (`packages.<pkg>.versions.*.file.sha256`)
     *  - Generic / NIP-82 bundle JSON (`[{"packageName","apkSha256","certSha256"}]` or `{"assets":[...]}`)
     */
    fun parseBundle(text: String): List<BundleHashEntry> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJsonBundle(trimmed)
        } else {
            parseSha256Sums(trimmed)
        }
    }

    private fun parseSha256Sums(text: String): List<BundleHashEntry> {
        val out = mutableListOf<BundleHashEntry>()
        val lineRe = Regex("^([0-9a-fA-F:]{64,95})\\s+\\*?(.+)$")
        for (rawLine in text.lineSequence()) {
            val m = lineRe.matchEntire(rawLine.trim()) ?: continue
            val digest = normalizeDigest(m.groupValues[1])
            if (!HEX_64.matches(digest)) continue
            val fileName = m.groupValues[2].trim()
            val pkgGuess = Regex("([a-z][a-z0-9_]*(\\.[a-z0-9_]+)+)", RegexOption.IGNORE_CASE)
                .find(fileName)?.groupValues?.get(1)
            out += BundleHashEntry(packageName = pkgGuess, fileName = fileName, apkSha256 = digest, source = "SHA256SUMS")
        }
        return out
    }

    private fun parseJsonBundle(text: String): List<BundleHashEntry> = runCatching {
        val root = json.parseToJsonElement(text)
        when (root) {
            is JsonArray -> root.mapNotNull { (it as? JsonObject)?.let(::parseGenericObj) }
            is JsonObject -> {
                val out = mutableListOf<BundleHashEntry>()
                // GitHub Releases JSON: {"assets": [{"name": "...", "digest": "sha256:..."}]}
                val assets = root["assets"] as? JsonArray
                if (assets != null) {
                    for (el in assets) {
                        val obj = el as? JsonObject ?: continue
                        val name = obj["name"]?.jsonPrimitive?.contentOrNull
                        val digest = normalizeDigest(obj["digest"]?.jsonPrimitive?.contentOrNull ?: obj["apkSha256"]?.jsonPrimitive?.contentOrNull)
                        val pkg = obj["packageName"]?.jsonPrimitive?.contentOrNull
                        val cert = normalizeDigest(obj["certSha256"]?.jsonPrimitive?.contentOrNull)
                        if (HEX_64.matches(digest) || HEX_64.matches(cert)) {
                            out += BundleHashEntry(
                                packageName = pkg,
                                fileName = name,
                                apkSha256 = digest.takeIf { HEX_64.matches(it) },
                                certSha256 = cert.takeIf { HEX_64.matches(it) },
                                source = if (obj.containsKey("digest")) "GitHub Release" else "JSON Bundle",
                            )
                        }
                    }
                }
                // F-Droid index-v2 subset: {"packages": {"pkg": {"versions": {"...": {"file": {"sha256": "..."}}}}}}
                val packages = root["packages"] as? JsonObject
                if (packages != null) {
                    for ((pkg, pkgEl) in packages) {
                        val versions = (pkgEl as? JsonObject)?.get("versions") as? JsonObject ?: continue
                        for ((_, verEl) in versions) {
                            val verObj = verEl as? JsonObject ?: continue
                            val fileObj = verObj["file"] as? JsonObject
                            val sha = normalizeDigest(fileObj?.get("sha256")?.jsonPrimitive?.contentOrNull)
                            val signer = ((verObj["manifest"] as? JsonObject)?.get("signer") as? JsonObject)
                                ?.get("sha256")?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
                                ?.let(::normalizeDigest)
                            if (HEX_64.matches(sha) || (signer != null && HEX_64.matches(signer))) {
                                out += BundleHashEntry(
                                    packageName = pkg,
                                    fileName = fileObj?.get("name")?.jsonPrimitive?.contentOrNull,
                                    apkSha256 = sha.takeIf { HEX_64.matches(it) },
                                    certSha256 = signer?.takeIf { HEX_64.matches(it) },
                                    source = "F-Droid index",
                                )
                                break
                            }
                        }
                    }
                }
                // Fallback single object entry
                if (out.isEmpty()) parseGenericObj(root)?.let { out += it }
                out
            }
            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    private fun parseGenericObj(obj: JsonObject): BundleHashEntry? {
        val pkg = obj["packageName"]?.jsonPrimitive?.contentOrNull ?: obj["id"]?.jsonPrimitive?.contentOrNull
        val sha = normalizeDigest(
            obj["apkSha256"]?.jsonPrimitive?.contentOrNull
                ?: obj["sha256"]?.jsonPrimitive?.contentOrNull
                ?: obj["digest"]?.jsonPrimitive?.contentOrNull,
        ).takeIf { HEX_64.matches(it) }
        val cert = normalizeDigest(
            obj["certSha256"]?.jsonPrimitive?.contentOrNull
                ?: obj["apkCertSha256"]?.jsonPrimitive?.contentOrNull,
        ).takeIf { HEX_64.matches(it) }
        if (sha == null && cert == null) return null
        return BundleHashEntry(
            packageName = pkg,
            fileName = obj["fileName"]?.jsonPrimitive?.contentOrNull ?: obj["name"]?.jsonPrimitive?.contentOrNull,
            apkSha256 = sha,
            certSha256 = cert,
            source = "Bundle",
        )
    }

    /** Matches parsed bundle entries against installed snapshots (zero network). */
    fun matchAgainstInstalled(
        entries: List<BundleHashEntry>,
        installed: List<Triple<String, String, Pair<String?, String>>>, // (pkg, label, (apkHash, certHash))
    ): List<BundleMatchRow> {
        val byPkg = installed.associateBy { it.first }
        val byApkHash = installed.mapNotNull { row ->
            val h = normalizeDigest(row.third.first)
            if (HEX_64.matches(h)) h to row else null
        }.toMap()
        val results = mutableListOf<BundleMatchRow>()
        val seen = HashSet<String>()

        for (e in entries) {
            val matchedApp = (e.packageName?.let { byPkg[it] })
                ?: (e.apkSha256?.let { byApkHash[it] })
                ?: continue
            if (!seen.add(matchedApp.first)) continue
            val apkNorm = normalizeDigest(matchedApp.third.first)
            val certNorm = normalizeDigest(matchedApp.third.second)
            val apkMatch = e.apkSha256 != null && apkNorm.isNotEmpty() && e.apkSha256 == apkNorm
            val certMatch = e.certSha256 != null && certNorm.isNotEmpty() && e.certSha256 == certNorm
            val status = when {
                apkMatch && certMatch -> OfflineVerifyStatus.MATCH_BOTH
                e.certSha256 != null && certNorm.isNotEmpty() && !certMatch -> OfflineVerifyStatus.CERT_MISMATCH
                apkMatch -> OfflineVerifyStatus.MATCH_APK
                certMatch -> OfflineVerifyStatus.MATCH_CERT
                else -> OfflineVerifyStatus.HASH_MISMATCH
            }
            val detail = "${e.source}: ${
                when (status) {
                    OfflineVerifyStatus.MATCH_BOTH -> "APK + cert verified"
                    OfflineVerifyStatus.MATCH_APK -> "APK SHA-256 verified"
                    OfflineVerifyStatus.MATCH_CERT -> "cert SHA-256 verified"
                    OfflineVerifyStatus.CERT_MISMATCH -> "SIGNING CERT MISMATCH"
                    else -> "APK hash mismatch / not yet hashed"
                }
            }"
            results += BundleMatchRow(matchedApp.first, matchedApp.second, status, detail)
        }
        return results.sortedBy { it.label.lowercase() }
    }
}
