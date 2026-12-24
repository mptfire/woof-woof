# Woof Woof — The App Checker

**100% offline Android app security checker, deterministic 4-pillar posture auditor, offline APK hash/certificate verifier, and terminal change log.**

- **License**: `GPL-3.0-only` ([LICENSE](LICENSE))
- **Offline Build (`:app-foss`, `de.mptfire.woofwoof.foss`)**: Provably **zero `INTERNET` permission**, zero Google Play Services / Firebase / AdMob, zero analytics, zero ads.
- **Latest Release**: [v0.1.0](https://github.com/mptfire/woof-woof/releases/tag/v0.1.0) (`3.4 MB` signed Release APK + `SHA256SUMS`)

## Features (`v0.1.0`)
- **4-Pillar `WOOF AUDIT GRADE` (0–100, `A+`–`F`)**: Deterministic scoring across **Hardening (`/30`)**, **Exposure (`/25`)**, **Privacy (`/25`)**, and **Hygiene (`/20`)** with 4 severity-grouped findings (`CRITICAL`, `HIGH`, `MEDIUM`, `INFO`) and built-in `[ ? ]` plain-language risk explainers.
- **Per-App Deep Inspection (with live progress bar)**:
  - Instant component & permission viewer, accurate unguarded exported-component detection (excludes `MAIN`/`LAUNCHER` entrypoints and disabled components; checks app-level permission fallbacks and read/write `ContentProvider` guards).
  - Signing certificate SHA-256, exact APK Signature Scheme (`v1`/`v2`/`v3`) TLV detection, base + split APK SHA-256 hashing, and **49 offline DEX tracker SDK signatures**.
- **Smart Auto-Grouping & User Groups**: Automatic offline classification across 11 groups (`Privacy`, `Finance`, `Work`, `Social`, `Media`, `Travel`, `Shopping`, `Health`, `Sports`, `Games`, `Tools`), long-press batch moves, and portable JSON app-stack export/import.
- **Terminal Change Log**: Tracks installs, updates, version downgrades, removals, `targetSdk` downgrades, new dangerous permissions, and certificate changes.
- **Local-First Exports & Offline Verification**: CSV (formula-injection safe), TXT, JSON, HTML, PDF, APK extraction, icon saving, single-hash paste check, and offline `SHA256SUMS` / GitHub Release / F-Droid `index-v2` / NIP-82 bundle verification via Storage Access Framework.
- **Privacy Hardening**: Optional `FLAG_SECURE` screenshot blocking, device PIN/biometric App Lock, and `android:allowBackup="false"`.

## Install & Auto-Update

- **Self-Hosted F-Droid Repo (F-Droid / Droid-ify / Neo Store):**
  - **One-tap add page:** [mptfire.github.io/fdroid-repo](https://mptfire.github.io/fdroid-repo/)
  - **Repo URL:** `https://mptfire.github.io/fdroid-repo/fdroid/repo`
  - **Fingerprint:** `64110F0077CC516A1C211E60DC1EBECA08E9880E156BBCC5DC98B59567DE6B24`
- **Zapstore:** [zapstore.dev/apps/de.mptfire.woofwoof.foss](https://zapstore.dev/apps/de.mptfire.woofwoof.foss)
- **Obtainium (GitHub auto-updates):**
  1. Open Obtainium → **Add App** → paste `https://github.com/mptfire/woof-woof` (APK filter: `woof-woof-offline-.*\.apk$`), **or**
  2. Download [`obtainium.json`](https://raw.githubusercontent.com/mptfire/woof-woof/main/obtainium.json) and import it via **Settings → Import/Export → Import Obtainium JSON**.
- **Direct APK:** [GitHub Releases](https://github.com/mptfire/woof-woof/releases/latest)

## Verify Your Download

```bash
sha256sum -c SHA256SUMS
apksigner verify --print-certs woof-woof-offline-v0.1.0.apk
```

Expected release signing certificate SHA-256 (v3, RSA-4096):
```text
b90af596abd0d2506cc55585d9eeddd6da9ed93345cb9182a1a6a8576e017aeb
```

## Build & Verify From Source

```bash
./gradlew :core:testDebugUnitTest :app-foss:assembleDebug --no-daemon
bash ci/scripts/verify-apk-security.sh app-foss/build/outputs/apk/debug/app-foss-debug.apk --offline
```
