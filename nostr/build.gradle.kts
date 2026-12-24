plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "de.mptfire.woofwoof.nostr"
    compileSdk = 36
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Nostr rails behind NostrFacade. TRANSPORT DEFERRED (staging
// first): every Central Quartz line (verified 2.10.1-2.15.1)
// requires compileSdk 37 + AGP 9.1.0 androidx deps — toolchain
// migration needed. Contracts (NostrFacade, GiftWrappedRpc,
// RelayUrlValidator, IdentityPort) stand; impl lands after
// staging GO + AGP 9 migration.
dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
}
