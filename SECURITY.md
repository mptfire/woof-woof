# Security Policy — Woof Woof

- **Offline invariant**: Every `:app-foss` build is audited with `ci/scripts/verify-apk-security.sh --offline` to confirm zero `INTERNET` permission, zero Google `DependencyInfoBlock`, zero forbidden SDK packages, `allowBackup="false"`, and hardened `FileProvider` paths.
- **Export safety**: CSV exports neutralize formula injection (`=`, `+`, `-`, `@`, `\t`, `\r`); HTML exports escape special characters; file paths are canonicalized against directory traversal.
- **Reporting vulnerabilities**: Please open a security issue or contact the maintainer via the repository.
