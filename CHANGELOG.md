# Changelog

## 1.0.0 — release preparation

- Offline library, background playback, persistent queues, playlists and synchronized lyrics.
- Metadata editing with original-file preservation and backup controls.
- Real-time DSP, advanced EQ, ReplayGain, audiophile signal-path reporting, headphone correction and short FIR filters.
- Offline music intelligence, reference listening, source-level loudness estimates, stereo scope, loop controls and production notes.
- Opt-in listening analytics, selective application-data backups, integrity checks and rollback.
- Performance work: optimized FFT/FIR, artwork caching, library scanning, indexed SQLite migrations, underrun counters and diagnostics.
- Final QA: accumulated JVM tests, Android storage and playback integration tests, packaged network-permission check; version 1.0.0 release pipeline adds optimized APK/AAB and release launch smoke test.
- New launcher branding and production signing configuration. Public release is gated on CI, physical-device acceptance and owner signing.

Known limitations: estimates are not certified mastering measurements; USB mixer and formats vary by device; A/B switching and loops are seek-based; backup is plaintext, limited to 32 MiB and does not include music or original-audio safety copies. Physical acceptance and benchmarks must be recorded before production publication.
