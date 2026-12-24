package de.mptfire.woofwoof.core.audit

import de.mptfire.woofwoof.core.analysis.AppAutoGrouper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditEnginesTest {

    private fun app(
        pkg: String = "com.example.app",
        ver: Long = 10,
        targetSdk: Int = 35,
        cert: String = "aa:bb:cc",
        sigScheme: Int = 2,
        apkHash: String? = "11223344",
        size: Long = 5_000_000L,
        debuggable: Boolean = false,
        cleartext: Boolean = false,
        hasInternet: Boolean = true,
        backup: Boolean = false,
        unguarded: Int = 0,
        perms: Set<String> = emptySet(),
        trackers: Set<String> = emptySet(),
        trackerScanned: Boolean = apkHash != null,
        installer: String? = "org.fdroid.fdroid",
        isSystem: Boolean = false,
        lastUsedAtMs: Long = 0L,
        lastUpdateTimeMs: Long = 1_000_000L,
    ) = AppAuditSnapshot(
        packageName = pkg,
        label = pkg,
        versionName = "1.$ver",
        versionCode = ver,
        targetSdk = targetSdk,
        isSystemApp = isSystem,
        isDebuggable = debuggable,
        usesCleartextTraffic = cleartext,
        hasInternetPermission = hasInternet,
        allowBackup = backup,
        signingCertSha256 = cert,
        signingSchemeVersion = sigScheme,
        baseApkSha256 = apkHash,
        installerPackage = installer,
        totalSizeBytes = size,
        unguardedExportedCount = unguarded,
        grantedDangerousPermissions = perms,
        trackerIds = trackers,
        trackerScanned = trackerScanned,
        lastUsedAtMs = lastUsedAtMs,
        lastUpdateTimeMs = lastUpdateTimeMs,
    )

    @Test
    fun `baseline scan returns zero diff events silently`() {
        val current = listOf(app("a.b.c"), app("d.e.f"))
        val events = SnapshotDiffEngine.diff(previous = emptyList(), current = current)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `detects version downgrade, cert change, and normalizes cert colons and case`() {
        val prev = listOf(
            app("com.ok.same", cert = "aa:bb:cc"),
            app("com.bad.cert", cert = "aa:bb:cc", ver = 5),
        )
        val cur = listOf(
            app("com.ok.same", cert = "AABBCC"),
            app("com.bad.cert", cert = "DD:EE:FF", ver = 4),
        )
        val events = SnapshotDiffEngine.diff(prev, cur, includeHeavy = true)
        assertTrue(events.none { it.packageName == "com.ok.same" })
        val bad = events.filter { it.packageName == "com.bad.cert" }
        assertEquals(AuditChangeKind.CERT_CHANGED, bad.first().kind)
        assertEquals(AuditSeverity.CRITICAL, bad.first().severity)
        assertTrue(bad.any { it.kind == AuditChangeKind.VERSION_DOWNGRADE && it.severity == AuditSeverity.HIGH })
    }

    @Test
    fun `size spike requires both 50 percent ratio and 10MB growth`() {
        val prev = listOf(app("com.small", size = 1_000_000L), app("com.big", size = 20_000_000L))
        val cur = listOf(app("com.small", size = 3_000_000L), app("com.big", size = 35_000_000L))
        val events = SnapshotDiffEngine.diff(prev, cur)
        assertTrue(events.none { it.packageName == "com.small" })
        assertTrue(events.any { it.packageName == "com.big" && it.kind == AuditChangeKind.APP_SIZE_CHANGED })
    }

    @Test
    fun `4-pillar WoofPostureCalculator sums to 100 and grades cleanly`() {
        val clean = WoofPostureCalculator.calculate(listOf(app("a"), app("b")))
        assertEquals(100, clean.totalScore)
        assertEquals("A+", clean.grade)
        assertEquals(30, clean.hardening.earned)
        assertEquals(25, clean.exposure.earned)
        assertEquals(25, clean.privacy.earned)
        assertEquals(20, clean.hygiene.earned)

        val messy = WoofPostureCalculator.calculate(
            apps = List(10) { i ->
                app(
                    "com.risk.$i",
                    debuggable = true,
                    sigScheme = 1,
                    cleartext = true,
                    hasInternet = true,
                    backup = true,
                    unguarded = 2,
                    targetSdk = 29,
                    perms = setOf("CAM", "MIC", "LOC"),
                    trackers = setOf("admob"),
                    trackerScanned = true,
                )
            },
            recentHighCriticalChanges = 3,
        )
        assertEquals(
            messy.hardening.earned + messy.exposure.earned + messy.privacy.earned + messy.hygiene.earned,
            messy.totalScore,
        )
        assertTrue(messy.totalScore <= 25)
        assertEquals("F", messy.grade)
    }

    @Test
    fun `cleartext without INTERNET and unscanned trackers are never falsely penalized`() {
        val offlineApp = app(
            pkg = "com.offline.tool",
            cleartext = true,
            hasInternet = false,
            apkHash = null,
            trackerScanned = false,
            sigScheme = 2,
        )
        val report = WoofPostureCalculator.calculate(listOf(offlineApp))
        assertEquals(25, report.exposure.earned)
        assertEquals(25, report.privacy.earned)
        assertEquals(100, report.totalScore)
    }

    @Test
    fun `AppAutoGrouper classifies privacy, finance, work, social, sports, travel, shopping, health, games, tools cleanly`() {
        assertEquals("Privacy", AppAutoGrouper.classifyOne("com.beemdevelopment.aegis", "Aegis", -1))
        assertEquals("Finance", AppAutoGrouper.classifyOne("com.traderepublic.app", "Trade Republic", -1))
        assertEquals("Finance", AppAutoGrouper.classifyOne("io.trezor.suite", "Trezor Suite", -1))
        assertEquals("Work", AppAutoGrouper.classifyOne("com.termux", "Termux", -1))
        assertEquals("Social", AppAutoGrouper.classifyOne("org.thoughtcrime.securesms", "Signal", -1))
        assertEquals("Social", AppAutoGrouper.classifyOne("social.tbone.fork", "T-bone", -1))
        assertEquals("Sports", AppAutoGrouper.classifyOne("com.hole19golf.hole19.beta", "Hole19", -1))
        assertEquals("Travel", AppAutoGrouper.classifyOne("de.hafas.android.db", "DB Navigator", -1))
        assertEquals("Shopping", AppAutoGrouper.classifyOne("de.mcdonalds.mcdonaldsinfoapp", "McDonald's", -1))
        assertEquals("Shopping", AppAutoGrouper.classifyOne("com.kfc.de.mobileapp", "KFC Germany", -1))
        assertEquals("Health", AppAutoGrouper.classifyOne("nodomain.freeyourgadget.gadgetbridge", "Gadgetbridge", -1))
        assertEquals("Tools", AppAutoGrouper.classifyOne("com.tuya.smartlife", "SmartLife", -1))
        assertEquals("Media", AppAutoGrouper.classifyOne("com.lemon.lvoverseas", "CapCut", -1))
        assertEquals("Games", AppAutoGrouper.classifyOne("com.Goody.Epic.Gigapocalypse", "Gigapocalypse", -1, isLegacyGame = true))
        assertNull(AppAutoGrouper.classifyOne("com.unknown.xyz", "MysteryApp", -1))
    }
}
