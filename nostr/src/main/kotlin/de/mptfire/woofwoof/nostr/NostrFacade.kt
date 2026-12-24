package de.mptfire.woofwoof.nostr

/**
 * Strict boundary between :core and :nostr.
 * :core NEVER imports Nostr SDK or crypto types directly.
 */
interface NostrFacade {
    suspend fun connectRelaysOnly(relayUrls: List<String>, torSocksPort: Int? = null): Result<Unit>
    suspend fun publishEncryptedInventory(
        recipientPubkeyHex: String,
        tier: DisclosureTier,
        gzippedPayload: ByteArray,
        relayUrls: List<String>,
        expirationEpochSec: Long? = null
    ): Result<String>

    suspend fun sendGiftWrappedAlert(
        recipientPubkeyHex: String,
        dmInboxRelays: List<String>, // NIP-17 kind:10050
        alertJson: String,
        expirationEpochSec: Long? = null
    ): Result<String>

    suspend fun verifyCatalogBundles(
        catalogRelays: List<String>, // NIP-AC kind:10067 / NIP-82 relays
        installedBaseHashes: Map<String, String>
    ): Result<Map<String, ApkVerificationStatus>>
}

enum class DisclosureTier { MINIMAL, POSTURE_SUMMARY, FULL }

sealed interface ApkVerificationStatus {
    data class Verified(val publisherPubkeyHex: String, val assetEventId: String) : ApkVerificationStatus
    data object HashMismatch : ApkVerificationStatus
    data object NotInCatalog : ApkVerificationStatus
}
