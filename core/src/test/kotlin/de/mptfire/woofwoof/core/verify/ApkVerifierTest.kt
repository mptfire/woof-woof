package de.mptfire.woofwoof.core.verify

import de.mptfire.woofwoof.core.export.GroupPresetCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkVerifierTest {

    private val hashA = "a".repeat(64)
    private val hashB = "b".repeat(64)
    private val certC = "c".repeat(64)
    private val certD = "d".repeat(64)

    @Test
    fun `normalizes colons, spaces, uppercase, and sha256 prefix`() {
        val raw = "SHA256: " + certC.chunked(2).joinToString(":").uppercase()
        assertEquals(certC, ApkVerifier.normalizeDigest(raw))
        assertTrue(ApkVerifier.isValidSha256(raw))
    }

    @Test
    fun `single verification matches base apk, cert, or split, and flags mismatch`() {
        assertEquals(
            OfflineVerifyStatus.MATCH_APK,
            ApkVerifier.verifySingle("sha256:$hashA", hashA, certC).status,
        )
        assertEquals(
            OfflineVerifyStatus.MATCH_CERT,
            ApkVerifier.verifySingle(certC.uppercase(), hashA, certC).status,
        )
        assertEquals(
            OfflineVerifyStatus.MATCH_APK,
            ApkVerifier.verifySingle(hashB, hashA, certC, installedSplitHash = hashB).status,
        )
        assertEquals(
            OfflineVerifyStatus.HASH_MISMATCH,
            ApkVerifier.verifySingle(certD, hashA, certC).status,
        )
        assertEquals(
            OfflineVerifyStatus.INVALID_INPUT,
            ApkVerifier.verifySingle("not-a-hash", hashA, certC).status,
        )
    }

    @Test
    fun `parses SHA256SUMS and GitHub release json and detects cert mismatch`() {
        val sums = "$hashA  com.example.foo-v1.0.apk\n"
        val entries = ApkVerifier.parseBundle(sums)
        assertEquals(1, entries.size)
        assertEquals("com.example.foo", entries[0].packageName)

        val ghJson = """
            {"assets": [{"name": "app.apk", "packageName": "com.example.bar", "digest": "sha256:$hashB", "certSha256": "$certD"}]}
        """.trimIndent()
        val ghEntries = ApkVerifier.parseBundle(ghJson)
        assertEquals(1, ghEntries.size)
        val matched = ApkVerifier.matchAgainstInstalled(
            ghEntries,
            listOf(Triple("com.example.bar", "Bar App", hashB to certC)),
        )
        assertEquals(1, matched.size)
        assertEquals(OfflineVerifyStatus.CERT_MISMATCH, matched[0].status)
    }

    @Test
    fun `group preset codec round trips stacks cleanly`() {
        val encoded = GroupPresetCodec.encode(mapOf("Privacy" to listOf("b.app", "a.app")))
        val decoded = GroupPresetCodec.decode(encoded).getOrThrow()
        assertEquals("woof-woof.app-stacks.v1", decoded.schema)
        assertEquals(listOf("a.app", "b.app"), decoded.stacks.first().packages)
    }
}
