# Privacy Policy — Woof Woof Offline (`de.mptfire.woofwoof.foss`)

- **Zero network access**: `:app-foss` declares zero `INTERNET` permission in its merged Android manifest (enforced automatically by `ci/scripts/verify-apk-security.sh --offline`).
- **Zero telemetry, analytics, crash reporting, or ads**: No Google Play Services, Firebase, AdMob, or third-party tracking SDKs exist in this codebase.
- **100% local storage**: Snapshots, user groups, and change-log entries remain strictly in the local Room database on your device (`android:allowBackup="false"`).
- **Optional permissions**:
  - `PACKAGE_USAGE_STATS` (Usage Access): Optional, granted only by you in Android Settings to read app storage size and last-used timestamps.
  - `POST_NOTIFICATIONS`: Optional (default OFF), requested only if you enable local change alerts or analysis reminders.
- **Local exports**: Reports (CSV/TXT/JSON/HTML/PDF), extracted APKs, and saved icons are written only to locations you choose via Storage Access Framework or app-scoped cache dirs (`cache/extracted/`, `cache/exports/`, auto-pruned after 7 days).
