package de.mptfire.woofwoof.nostr

import de.mptfire.woofwoof.core.db.RpcNonceDao
import de.mptfire.woofwoof.core.db.RpcNonceEntity
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
data class WoofRpcRequest(
    val v: Int = 1,
    val op: String,             // "summary" | "diff" | "app_detail" | "verify_hash"
    val nonce: String,          // 128-bit hex random
    val issuedAtSec: Long,      // Real timestamp inside encrypted rumor (outer wrap is randomized)
    val packageName: String? = null
)

@Serializable
data class WoofRpcResponse(
    val v: Int = 1,
    val nonce: String,
    val status: String,         // "ok" | "error"
    val payloadJson: String
)

/**
 * Verifies an unwrapped NIP-59 rumor BEFORE executing any local query.
 * CRITICAL: `innerSealPubkeyHex` MUST come from the verified kind:13 seal,
 * NEVER from the ephemeral outer kind:1059 gift-wrap pubkey.
 */
class RpcRequestGuard(
    private val rpcNonceDao: RpcNonceDao,
    private val allowlistedPubkeysHex: Set<String>
) {
    suspend fun authorize(
        innerSealPubkeyHex: String,
        req: WoofRpcRequest,
        nowSec: Long,
        maxSkewSec: Long = 300L // 5 min live-listen; use 7200L for WorkManager poll
    ): Boolean {
        if (innerSealPubkeyHex !in allowlistedPubkeysHex) return false
        if (req.v != 1 || req.nonce.length < 16) return false
        if (abs(nowSec - req.issuedAtSec) > maxSkewSec) return false

        val nowMs = nowSec * 1000L
        rpcNonceDao.pruneExpired(nowMs)
        val inserted = rpcNonceDao.recordIfNew(
            RpcNonceEntity(
                nonce = req.nonce,
                requesterPubkeyHex = innerSealPubkeyHex,
                seenAtMs = nowMs,
                expiresAtMs = nowMs + 86_400_000L // 24h persistent replay window
            )
        )
        return inserted != -1L
    }
}
