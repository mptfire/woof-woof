package de.mptfire.woofwoof.core.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persistent replay-protection cache for N4 Gift-Wrapped RPC requests.
 * Survives Android process death so replayed NIP-59 wraps are always rejected.
 */
@Entity(
    tableName = "rpc_nonces",
    indices = [Index("expiresAtMs")]
)
data class RpcNonceEntity(
    @PrimaryKey val nonce: String,
    val requesterPubkeyHex: String,
    val seenAtMs: Long,
    val expiresAtMs: Long
)
