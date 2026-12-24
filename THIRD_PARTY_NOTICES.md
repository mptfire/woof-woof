# THIRD_PARTY_NOTICES

Woof Woof — The Nostr App Checker (`de.mptfire.woofwoof`, `de.mptfire.woofwoof.foss`)
Copyright (C) 2026 mptf / dogtoshi — GPL-3.0-only

This application incorporates the following third-party software.
All libraries are Apache License 2.0 unless noted. Full license
texts are reproduced below where required by the license.

## Bundled libraries (compile-time)

| Library | License | Origin |
|---|---|---|
| AndroidX core / activity-compose / navigation-compose / lifecycle | Apache-2.0 | androidx.dev (Google) |
| Jetpack Compose (ui, material3, runtime) + BOM | Apache-2.0 | androidx.dev |
| Room (runtime, ktx, compiler via KSP) | Apache-2.0 | androidx.dev |
| WorkManager | Apache-2.0 | androidx.dev |
| androidx.biometric | Apache-2.0 | androidx.dev |
| Kotlin stdlib + coroutines + serialization | Apache-2.0 | JetBrains |
| Koin (android, androidx-compose) | Apache-2.0 | Insert Koin |
| Shizuku API + provider | Apache-2.0 | RikkaApps |

## Runtime interaction (NOT bundled)

- Amber (or any NIP-55 signer) / NIP-46 bunker — external app;
  integration via documented public intents/protocol only.
- Orbot (Tor SOCKS5) — optional user-configured local proxy.
- Nostr client library — pending Q2 decision; will be added here
  with its license before any release build.

## Declarations

- No Google Mobile Services, no ads, no analytics, no crash
  reporting SDKs are bundled (CI-enforced dex scan).
- The `:app-foss` build requests no INTERNET permission.
- UI/UX design: Woof Woof UI kit (project-original work).
- Mascot and brand assets: project-original (mptf / dogtoshi).

## Apache License 2.0 notice (per-library requirement)

"Copyright" lines per library are recorded in their upstream
repositories; this notice file fulfills the attribution clause
of the Apache License 2.0 for each library listed above. The full
Apache License 2.0 text is available at
https://www.apache.org/licenses/LICENSE-2.0.txt and must ship
with every distribution of this application.

---

GPL-3.0 full text: see the LICENSE file in this repository.
