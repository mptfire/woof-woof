package de.mptfire.woofwoof.nostr.identity

/**
 * N1 identity port. Two disjoint key worlds (privacy spine):
 *  - DEVICE key: used for unattended N2/N3/N4 ops. Q2 client lib
 *    will supply the secp256k1 material (Android Keystore cannot
 *    generate secp256k1); wrapped-at-rest storage is the rule.
 *  - SOCIAL/controller key: only via external signer (NIP-55 Amber
 *    / NIP-46 bunker) — the app NEVER imports social nsecs.
 *
 * IMPLEMENTATION PENDING Q2 (Quartz pin vs rust-nostr). Until
 * then the facade stays connect-only and identity stays null —
 * provably zero publishes.
 */
interface IdentityPort {
    /** Hex-encoded public key of the active device identity, or null. */
    suspend fun devicePublicKeyHex(): String?

    /** True once a device identity exists (created or imported). */
    suspend fun hasDeviceIdentity(): Boolean = devicePublicKeyHex() != null
}
