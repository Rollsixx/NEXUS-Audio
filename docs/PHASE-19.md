# Phase 19 — Quality Assurance / Release Candidate

Version 0.19.0, debug-signed RC for testing, not production-signed release.

## Automated verification
- Existing accumulated JVM suite, plus three Phase 19 regressions: 10,000 synthetic tracks including duplicates/hidden items; sustained DSP and 512-tap stereo FIR at four sample rates; processing/underrun counter accounting.
- Android integration suite: namespaced private test storage; all-category archive roundtrip and selective replacement; staged recovery and rollback after a foreign-key failure; v1->v2 playlist and listening database migrations; reject path traversal in imported lyrics. Generated three-second PCM WAV through actual Media3 renderer/precision sink, seek and repeat player release. No physical output fidelity measurement.
- CI runs JVM tests, lint, debug and instrumentation APK compilation, checks packaged permissions for absence of INTERNET, and uploads RC. Separate API 35 x86_64 emulator job runs connectedDebugAndroidTest and uploads reports. Artifact presence alone does not mean emulator job passed.
- ADB benchmark collector: scripts/benchmark_android.py, opt-in cold starts, memory/battery/thermal samples. Use `python scripts/benchmark_android.py --launches 5 --samples 5 --interval 5 --output nexus-benchmark.json`. Launch tests interrupt playback. Battery snapshots are device-level, not app-attributed energy. Diagnostic underrun and DSP ratios must be recorded separately in-app.

## Static audit and fixes
- Validates exported backup category structure before writing; rejects content URIs without authority and invalid negative analysis sizes/counts. Existing bounded archive, allowlisted preference keys/tables, hashed lyric filenames, SHA-256 and transaction/rollback mechanisms retained. Source manifest has no network permission; exported MediaSession is guarded by controller identity/trust checks and local content URI handling. Packaged permission check is separate CI gate. This is not a penetration test or dependency vulnerability certification.
- Suppress stale visible library selections after permission loss. Add semantic descriptions to DSP sliders, studio transport and per-track actions. Existing player buttons and preference switches already have labels. This is a targeted static review; TalkBack, contrast across adaptive artwork, large fonts, switch access and touch target sizes need device acceptance.

## Release gates (record actual outcome, never assume pass)
1. Successful JVM tests, Android lint, instrumentation compilation and debug APK upload; emulator tests must also pass.
2. Physical device: update/install, library permission grant/revoke, local media, background/lock-screen/Bluetooth, noisy-route handling, seek/queue, lyrics/metadata, DSP/EQ/FIR/ReplayGain, USB DAC if available, Studio A/B and loops, analytics opt-in and deletion.
3. Backup with disposable data; selective/full restore, corrupt backup rejection, reset preserves original music, restart and upgrade v0.17.0 databases.
4. Record cold/warm launches, memory PSS/heap, 30-minute audio stability/underrun deltas, thermal/battery snapshots and large real library behavior; compare comparable device conditions against v0.17.0. No hardcoded performance pass or invented numbers.
5. TalkBack labels, font scale, navigation, focus, contrast, import errors and security/privacy acceptance. Production signing/release artifact, final documentation, migration acceptance and unresolved bugs reviewed at Phase 20.

Physical-device acceptance of v0.13.0 onward is still pending. Automated source tests are not substitutes for physical benchmarks. APK remains debug-signed; no production release or performance guarantee.
