pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Q2 pending: if Quartz >= 2.19 ever adopted, its Magpie/Blossom
        // fetch must be reviewed for F-Droid determinism first.
    }
}
rootProject.name = "woof-woof"
include(":core", ":nostr", ":app-foss")
// :app-nostr dropped from staging build (N-phase restore):
// add it back with: include(":app-nostr")
