# Phase 10 — DSP Engine

Version 0.10.0 (source milestone, no APK build).

## Implementation
- Service-owned ExoPlayer uses a custom DefaultRenderersFactory / DefaultAudioSink with a BaseAudioProcessor. Processing occurs in the Media3 decoded PCM16 path; no file modification, recording permission, online service or new dependency.
- Master DSP bypass defaults off (processing disabled). In bypass, incoming PCM16 bytes are copied unchanged, including while metering. This is not bit-perfect output: decoder, PCM conversion, Android mixer and device route may still modify the signal.
- Mono and stereo processing: preamp -24 to +6 dB, automatic estimated headroom, first-order bass enhancement around 120 Hz (0 to +12 dB), mid/side width 0–200%, stereo balance, mono sum with unchanged channel layout.
- Linked peak compressor: threshold -48 to 0 dBFS, ratio 1:1–12:1, attack 1–100 ms, release 20–1000 ms; no makeup gain. Linked instantaneous sample-peak limiter with ceiling -12 to -0.1 dBFS and 80 ms release; output saturates to PCM16 range when needed. Continuous gain/spatial parameters smoothed at 20 ms.
- Peak and RMS meters of actual processor PCM, input peak, maximum compressor/limiter reduction per measurement window, cumulative pre-quantization clamp count since processor flush. Analyzer uses Hann-windowed 2048-point FFT, 24 logarithmic bands (30 Hz to min(20 kHz, Nyquist)), mono sum and approximate peak-bin amplitude. Meter updates limited to about 10 Hz; analysis active only when Audio Lab is visible and activity foreground.
- Audio Lab exposes controls, measured meters, current processing availability, reset confirmation, clipping warning and persistent SharedPreferences configuration. Settings snapshots passed across threads via StateFlow. Processing remains active in background even though analyzer is disabled.
- Eight JVM tests written for bypass, multichannel passthrough, preamp, mono/balance, limiter, compressor, headroom/validation and FFT tone detection.

## Verification and boundaries
No APK, Gradle compilation, lint or unit-test execution requested or triggered. Media3 remains pinned to 1.5.1. Integration references the documented BaseAudioProcessor and custom audio sink APIs; actual pinned-version compilation and device audio behavior must be confirmed at the next build. Last verified APK is Phase 08 (24/24 user-reported acceptance checks). Phase 09 and Phase 10 are source-only milestones.

Processing is limited to decoded PCM16 mono/stereo. Multichannel PCM passes unchanged; non-PCM, passthrough and routes that bypass the processor cannot be processed or metered. Float output is disabled to use the standard processor chain. No native C++/Oboe, high-resolution DSP, bit-perfect mode, parametric EQ, convolution, ReplayGain, loudness normalization or actual DAC measurement yet. The limiter is not true-peak, lookahead or a hearing-safety limiter. Automatic headroom is an estimate, not a guarantee. Analyzer measures buffered processor output, not acoustic or hardware output, and mono-summing may cancel out-of-phase signals. Low-frequency resolution is limited by FFT size. CPU load, audio underruns, parameter changes, clipping, device output routing and background playback regressions remain untested. Use modest listening volume when enabling DSP.

Next phase: Phase 11 — Advanced Equalizer. Next planned APK build: Phase 13.
