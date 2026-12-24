package de.mptfire.woofwoof.core.privileged

/**
 * Variant-specific settings actions. :app-foss binds null (no
 * Shizuku); :app-nostr binds a real authorize lambda. Keeps the
 * shared settings screen free of Shizuku imports.
 */
class SettingsActions(val authorizeShizuku: (() -> Unit)?)
