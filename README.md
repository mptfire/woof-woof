# Woof Woof — The App Checker

Privacy-first, local-only Android app security checker, deterministic 4-pillar posture auditor, offline APK hash/certificate verifier, and terminal change log.

- **License**: `GPL-3.0-only`
- **Offline Twin (`:app-foss`, `de.mptfire.woofwoof.foss`)**: Provably zero `INTERNET` permission, zero Google/Play Services, zero analytics, zero ads.
- **Core (`:core`)**: Room DB (`v3`: snapshots, security-graded change log, user app groups, weekly posture history), deterministic 4-pillar `WoofPostureCalculator`, `SnapshotDiffEngine`, offline DEX tracker scanner, offline hash/bundle verifier, and SAF exporters (CSV/TXT/JSON/HTML/PDF).

## Build & Verify

```bash
gradle :core:testDebugUnitTest :app-foss:assembleDebug --no-daemon
bash ci/scripts/verify-apk-security.sh app-foss/build/outputs/apk/debug/app-foss-debug.apk --offline
```
