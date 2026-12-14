# Phase 14 — Music Intelligence

Version 0.14.0. Source-only milestone; no APK build.

## Implementation
- On-demand offline MediaExtractor/MediaCodec decoding, sequential analysis of up to 120 seconds from the beginning of each indexed audio track; one track at a time, up to 100 tracks per batch, cancellable between decoder buffers. Supports decoder-provided PCM16/24/32, float and PCM8 where available; raw PCM extraction path. Three-minute per-track processing deadline checked between calls. No playback or changes to source files.
- Full-rate, all-channel RMS and sample peak in dBFS, crest factor (peak minus RMS), near-full-scale sample count, RMS-derived relative energy score. Hann-windowed 4096-point FFT on averaged, decimated mono signal, spectral flux onset autocorrelation (60–200 BPM search), pitch-class spectral peak accumulation and major/minor template matching, relative bass/mid/upper-band power. Tempo and key are estimates and low-confidence results are withheld.
- SQLite persistent feature cache keyed by track URI, modification timestamp and size. Stale results excluded, hidden and unindexed tracks excluded from mixes. Cancellable activity ViewModel scan continues while navigating in the app, not an OS-guaranteed background worker; process termination interrupts analysis. Completed per-track results saved. Failed tracks deprioritized in later batches during the session, individual retry available.
- Library > Music intelligence: scan progress, stop, clear cache, search, per-track results and reanalyze. Six ranked smart mixes: lower/higher energy, bass-heavy, higher crest factor, upbeat tempo, similar to current analyzed track. Up to 50 tracks per mix; play, shuffle, append queue or save as a static ordinary playlist. Recommendations use feature distance, not trained ML or internet.
- Six JVM tests written: tempo, silence, key, full-rate RMS/peak, spectral balance, smart-mix ranking and invalidation.

## Boundaries
No full-track analysis for tracks over 120 seconds, no LUFS/EBU R128 or true peak, no standardized dynamic range or genre/mood classifier. Crest factor and RMS are proxies. Spectral features use mono downsampling with a simple averaging filter; high-frequency range depends on decimated rate, stereo cancellation and aliasing can affect estimates. BPM may be half/double time and key can be wrong on ambiguous/polyphonic or modulating music. No automatic tag writing or online recommendations. CPU use, decoder compatibility, cancellation and database behavior require device testing; no Android compilation, lint or tests run this phase. Phase 13 compiled successfully; its physical-device acceptance is still pending.

Next Phase 15 — Producer Studio. Planned next APK milestone Phase 17.
