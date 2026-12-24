package de.mptfire.woofwoof.core.security

import java.io.File

object ExportSanitizer {
    private val SAFE_NAME = Regex("[^A-Za-z0-9._-]")
    private val CSV_DANGEROUS_PREFIXES = setOf('=', '+', '-', '@', '\t', '\r')

    fun resolveSafeCacheFile(allowedDir: File, requestedName: String): File {
        val cleaned = requestedName.replace(SAFE_NAME, "_").trim('.')
        require(cleaned.isNotEmpty()) { "Invalid export filename" }
        val canonicalBase = allowedDir.canonicalFile
        canonicalBase.mkdirs()
        val candidate = File(canonicalBase, cleaned).canonicalFile
        require(candidate.path.startsWith(canonicalBase.path + File.separator)) {
            "Path traversal blocked"
        }
        return candidate
    }

    fun escapeCsvCell(raw: String?): String {
        val value = raw.orEmpty()
        val neutralized = if (value.isNotEmpty() && value.first() in CSV_DANGEROUS_PREFIXES) {
            "'$value"
        } else {
            value
        }
        val quoted = neutralized.replace("\"", "\"\"")
        return "\"$quoted\""
    }

    /** HTML entity escaping — prevents stored XSS in HTML reports. */
    fun escapeHtml(raw: String?): String = buildString {
        for (ch in raw.orEmpty()) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
