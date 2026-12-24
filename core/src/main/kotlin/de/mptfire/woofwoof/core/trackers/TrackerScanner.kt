package de.mptfire.woofwoof.core.trackers

import java.io.File
import java.util.zip.ZipFile

/**
 * Offline tracker-signature scanner (signature-based offline heuristics, zero
 * network): byte-matches known tracker class-path strings inside
 * an APK's dex pools. Cost contained by the repository's
 * hash-reuse rule — only NEW/UPDATED APKs are scanned.
 */
object TrackerScanner {

    data class Sig(
        val id: String,
        val name: String,
        val category: String, // Ads | Analytics | Crash | Social | Identity
        val pattern: String,  // dex string-pool marker
    ) {
        val patternBytes: ByteArray = pattern.toByteArray(Charsets.US_ASCII)
    }

    // Curated subset of widely-used SDK class-path markers.
    val SIGNATURES: List<Sig> = listOf(
        Sig("admob", "Google AdMob", "Ads", "com/google/android/gms/ads/"),
        Sig("gads-inter", "Google Ads Interstitial", "Ads", "com/google/android/gms/interstitial/"),
        Sig("doubleclick", "DoubleClick", "Ads", "com/google/ads/doubleclick/"),
        Sig("facebook-ads", "Meta Audience Network", "Ads", "com/facebook/ads/"),
        Sig("applovin", "AppLovin", "Ads", "com/applovin/adview"),
        Sig("applovin-max", "AppLovin MAX", "Ads", "com/applovin/mediation/"),
        Sig("unity-ads", "Unity Ads", "Ads", "com/unity3d/ads/"),
        Sig("ironsource", "ironSource", "Ads", "com/ironsource/sdk/"),
        Sig("chartboost", "ChartBoost", "Ads", "com/chartboost/sdk/"),
        Sig("inmobi", "InMobi", "Ads", "com/inmobi/ads/"),
        Sig("mopub", "MoPub", "Ads", "com/mopub/mobileads/"),
        Sig("vungle", "Vungle", "Ads", "com/vungle/warren/"),
        Sig("adcolony", "AdColony", "Ads", "com/adcolony/sdk/"),
        Sig("tapjoy", "Tapjoy", "Ads", "com/tapjoy/"),
        Sig("startapp", "StartApp", "Ads", "com/startapp/android/"),
        Sig("appbrain", "AppBrain", "Ads", "com/appbrain/"),
        Sig("firebase-analytics", "Firebase Analytics", "Analytics", "com/google/firebase/analytics/"),
        Sig("firebase-measurement", "Firebase Measurement", "Analytics", "com/google/android/gms/measurement/"),
        Sig("flurry", "Flurry", "Analytics", "com/flurry/android/"),
        Sig("mixpanel", "Mixpanel", "Analytics", "com/mixpanel/android/"),
        Sig("amplitude", "Amplitude", "Analytics", "com/amplitude/api/"),
        Sig("segment", "Segment", "Analytics", "com/segment/analytics/"),
        Sig("answers", "Answers (Fabric)", "Analytics", "com/crashlytics/android/answers/"),
        Sig("yandex-metrica", "Yandex Metrica", "Analytics", "com/yandex/metrica/"),
        Sig("localytics", "Localytics", "Analytics", "com/localytics/android/"),
        Sig("kochava", "Kochava", "Analytics", "com/kochava/base/"),
        Sig("adjust", "Adjust", "Analytics", "com/adjust/sdk/"),
        Sig("appsflyer", "AppsFlyer", "Analytics", "com/appsflyer/"),
        Sig("branch", "Branch", "Analytics", "io/branch/indexing/"),
        Sig("countly", "Countly", "Analytics", "ly/countly/sdk/"),
        Sig("crashlytics", "Crashlytics", "Crash", "com/crashlytics/android/"),
        Sig("firebase-crash", "Firebase Crash", "Crash", "com/google/firebase/crash/"),
        Sig("bugsnag", "Bugsnag", "Crash", "com/bugsnag/android/"),
        Sig("sentry", "Sentry", "Crash", "io/sentry/android/"),
        Sig("acra", "ACRA", "Crash", "org/acra/"),
        Sig("instabug", "Instabug", "Crash", "com/instabug/library/"),
        Sig("facebook-core", "Facebook Core", "Social", "com/facebook/FacebookSdk"),
        Sig("facebook-login", "Facebook Login", "Social", "com/facebook/login/"),
        Sig("twitter-core", "Twitter Core", "Social", "com/twitter/sdk/android/core/"),
        Sig("tumblr", "Tumblr Share", "Social", "com/tumblr/"),
        Sig("appset", "App Set ID", "Identity", "com/google/android/gms/appset/"),
        Sig("adid", "Advertising ID", "Identity", "com/google/android/gms/ads/identifier/"),
        Sig("fido", "FIDO", "Identity", "com/google/android/gms/fido/"),
        Sig("flags", "Firebase Remote Config", "Analytics", "com/google/firebase/remoteconfig/"),
        Sig("gcm", "Google Cloud Messaging", "Identity", "com/google/android/gms/gcm/"),
        Sig("fcm", "Firebase Cloud Messaging", "Analytics", "com/google/firebase/messaging/"),
        Sig("play-billing", "Play Billing", "Identity", "com/android/billingclient/"),
        Sig("tagmanager", "Google Tag Manager", "Analytics", "com/google/android/gms/tagmanager/"),
        Sig("datalayer", "Google Data Layer", "Analytics", "com/google/android/datatransport/"),
    ).sortedByDescending { it.pattern.length } // longest match wins

    private val MAX_PATTERN_LEN = SIGNATURES.maxOf { it.patternBytes.size }
    private val OVERLAP = MAX_PATTERN_LEN - 1
    private const val CHUNK_SIZE = 256 * 1024

    /**
     * Uses ZipFile (random access) so data-descriptor dex entries with
     * size == -1 are never skipped, and streams in fixed 256 KB chunks
     * to avoid duplicating entire dex files as String objects on heap.
     *
     * @return (count, matched signatures as JSON string)
     * JSON shape: [{"id","name","cat"}]
     */
    fun scanApk(
        apk: File,
        onProgress: ((doneDex: Int, totalDex: Int) -> Unit)? = null,
    ): Pair<Int, String> {
        if (!apk.exists() || !apk.canRead()) return 0 to "[]"
        val matched = LinkedHashMap<String, Sig>()
        val buf = ByteArray(OVERLAP + CHUNK_SIZE)
        runCatching {
            ZipFile(apk).use { zip ->
                val dexEntries = zip.entries().asSequence()
                    .filter { it.name.startsWith("classes") && it.name.endsWith(".dex") }
                    .toList()
                val totalDex = dexEntries.size
                onProgress?.invoke(0, totalDex)
                dexEntries.forEachIndexed { idx, entry ->
                    if (matched.size == SIGNATURES.size) return@forEachIndexed
                    zip.getInputStream(entry).use { input ->
                        // Verify DEX magic ("dex\n") from first chunk.
                        var carry = 0
                        var firstChunk = true
                        while (true) {
                            val read = input.read(buf, carry, CHUNK_SIZE)
                            if (read <= 0) break
                            val total = carry + read
                            if (firstChunk) {
                                firstChunk = false
                                if (total < 4 || buf[0] != 0x64.toByte() || buf[1] != 0x65.toByte() ||
                                    buf[2] != 0x78.toByte() || buf[3] != 0x0a.toByte()
                                ) break
                            }
                            for (sig in SIGNATURES) {
                                if (sig.id !in matched && containsBytes(buf, total, sig.patternBytes)) {
                                    matched[sig.id] = sig
                                }
                            }
                            if (matched.size == SIGNATURES.size) break
                            carry = minOf(OVERLAP, total)
                            System.arraycopy(buf, total - carry, buf, 0, carry)
                        }
                    }
                    onProgress?.invoke(idx + 1, totalDex)
                }
            }
        }
        val list = matched.values
        val json = buildString {
            append("[")
            list.forEachIndexed { i, s ->
                if (i > 0) append(",")
                append("""{"id":${q(s.id)},"name":${q(s.name)},"cat":${q(s.category)}}""")
            }
            append("]")
        }
        return list.size to json
    }

    private fun containsBytes(haystack: ByteArray, length: Int, needle: ByteArray): Boolean {
        val nLen = needle.size
        if (nLen == 0) return true
        val limit = length - nLen
        if (limit < 0) return false
        val first = needle[0]
        var i = 0
        while (i <= limit) {
            if (haystack[i] != first) {
                while (++i <= limit && haystack[i] != first) { /* scan */ }
            }
            if (i <= limit) {
                var j = 1
                while (j < nLen && haystack[i + j] == needle[j]) j++
                if (j == nLen) return true
                i++
            }
        }
        return false
    }

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
