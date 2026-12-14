# NEXUS Audio

Offline music player and portable audio-engineering toolkit for Android 10+.

**Version 1.0.0 source — release verification pending.** This repository does not imply a production-signed or publicly published APK.

## Features

- Local audio library, playlists, favorites, queue, background playback, synchronized lyrics and metadata editing with original-audio safety copies.
- Real-time DSP, compressor/limiter, graphic and parametric EQ, headphone correction and short FIR impulse responses.
- Audiophile signal path inspection, ReplayGain, conditional USB mixer support and unprocessed playback.
- Offline tempo/key/energy estimates and smart mixes; Producer Studio with source measurements, stereo monitoring, A/B listening and notes.
- Opt-in local listening history, recap, versioned backup/restore, privacy and performance diagnostics.

No account, ads or runtime Internet permission. Music stays on the device. Measurements are estimates where identified; bit-perfect output, decoder support and sustained performance depend on hardware.

## Install and test

Use the successful Android APK workflow under [Actions](../../actions/workflows/android-build.yml). The debug APK is installable for acceptance testing; the unsigned release APK/AAB is **not** an installable production distribution. Extract the artifact ZIP before installing. Only install APKs you trust. Android may require permission to install from your chosen source.

If an existing debug installation has a different certificate, back up/export data before uninstalling. Uninstalling deletes app-private data, including metadata safety copies; export important copies separately. Reinstall and restore only after confirming your music remains accessible.

## Build locally

JDK 17, Gradle 8.9, Android SDK 35 and Build Tools 35.0.0:

```sh
gradle --no-daemon testDebugUnitTest testReleaseUnitTest lintDebug lintRelease assembleDebug assembleRelease bundleRelease
```

For instrumented tests, use a fresh emulator: `gradle connectedDebugAndroidTest`.
See [release instructions](docs/RELEASE.md), [QA notes](docs/PHASE-19.md), [Phase 20](docs/PHASE-20.md) and [changelog](CHANGELOG.md).

Production distribution requires your own durable signing key, successful exact-commit CI and physical-device acceptance. The owner-approved Production release workflow creates a draft for review rather than publishing automatically.
