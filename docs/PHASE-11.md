# Phase 11 — Advanced Equalizer

Version 0.11.0 — source milestone; no APK build.

## Implemented
- Independent 10-band octave and 31-band third-octave graphic EQ modes with fixed center frequencies and approximate bandwidth Q, plus up to 16 fully configurable parametric sections. Modes retain separate settings.
- Real-time cascaded RBJ biquad filter bank in the existing decoded PCM16 DSP pipeline before stereo processing, compressor and limiter. Double-precision coefficients and filter state; stability checks; separate state per channel. Filter changes crossfade banks over approximately 20 ms, with latest change queued if another transition is active.
- Peaking, low shelf, high shelf, low pass, high pass, notch filters. Frequency 20–20,000 Hz, gain ±15 dB, Q 0.1–10 where applicable. Shelves use fixed monotonic slope S=1; pass/notch have no gain parameter. Bands at/above Nyquist skipped. Per-band, EQ-only and master DSP bypass.
- Calculated cascaded magnitude response graph over logarithmic frequency; uses observed PCM sample rate or 48 kHz reference, and displays EQ alone (not headroom or other effects).
- Combined automatic headroom uses conservative sum of positive section maxima including pass-filter resonance, plus existing preamp/bass/stereo allowance. Can be disabled independently. Not an absolute transient-peak guarantee.
- Persistent EQ mode and bands in DSP preferences. Custom preset save/apply/rename/delete (100 preset cap); versioned NEXUS EQ JSON import/export through Android Storage Access Framework (128 KiB import cap, parameter validation). Presets contain EQ settings for all modes, not other DSP settings; no AutoEQ/Equalizer APO import.
- AMOLED Audio Lab editor with band selection, graphic band sliders, parametric type/frequency/gain/Q controls and mode reset. EQ default disabled; master DSP must also be enabled.
- Nine JVM tests written for independent modes, peaking response, shelves, pass/notch response, bypass/Nyquist, stability, headroom, signal processing, repeated changes.

## Limitations and verification
No APK generation, Android compilation, lint or unit-test execution was requested or triggered in this phase. Source commits only. Last verified APK remains v0.8.0 with 24/24 user-reported functional acceptance checks. Phase 09–11 require accumulated integration verification at Phase 13.
DSP applies to PCM16 mono/stereo; no float/high-resolution processing, multichannel EQ or bit-perfect hardware output. Graphic modes use cascaded peaking filters, not a brick-wall filter bank. Low/high-pass filters are second order (12 dB/octave asymptotic slope). Headroom may be substantially over-conservative with many boosted bands; transition transients may still reach limiter. Coefficient design and bank replacement occur at buffer boundaries on the audio thread; CPU performance, audible transitions, latency, clipping, persistence, SAF and Bluetooth routes remain device-untested. Preset export is NEXUS-specific JSON; no third-party compatibility promised. No new external libraries.
Next: Phase 12 — Audiophile Features. Next APK milestone: Phase 13.
