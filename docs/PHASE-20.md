# Phase 20 — Production release preparation

Version 1.0.0 (versionCode 20), Android 10+, target/compile 35.

- Release build type enables R8 and resource shrinking, with narrow keep rules for reflective ViewModel constructors and retained retrace mapping.
- Signing is external and all-or-none; no production keystore or password is committed. Missing signing credentials intentionally yield unsigned APK/AAB.
- Final dark/violet vector launcher branding, Android 12+ splash theme, cleartext disabled; same application ID and local data schemas.
- CI verifies accumulated debug/release JVM tests, debug/release lint, debug and release packaging, packaged APK Internet permission absence, debug signature, checksums, six emulator integration tests, and optimized-release startup using a temporary emulator-only signature. The smoke test is not a full release integration suite.
- Owner-triggered production workflow gates signing on a successful exact-commit CI run and explicit physical acceptance, uses environment secrets, verifies signed packages, and prepares a draft release (no automatic public publication).
- Updated README, changelog and release guide.

Release gates still pending until verified: actual CI outcome, physical-device acceptance, sustained battery/thermal/audio measurements, accessibility acceptance, durable owner key, signed production packages and owner publication. No production-ready claim or signed release exists merely because versionName is 1.0.0.
