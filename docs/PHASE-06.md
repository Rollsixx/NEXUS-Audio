# Phase 06 — Now Playing Experience

Version 0.6.0 (source milestone; no APK generated).

## Implemented
- AMOLED Now Playing layout with responsive cover sizing, artwork fallback, artwork hue-derived bright accents and a dark gradient.
- Artwork crossfade and animated accent transitions respect the existing in-app motion preference.
- Custom transport glyphs, accessible button descriptions, seek bar, elapsed/total time, repeat and shuffle.
- Horizontal artwork swipes select previous/next tracks (72 dp threshold).
- Queue dialog uses lazy rows, stable item IDs, current-track highlighting, artwork and artist metadata. Play, move up/down, play next, remove, append, replace and confirm clear. Play next is disabled during shuffle or repeat-one.
- Source audio details read asynchronously using MediaExtractor and MediaMetadataRetriever: audio MIME, sample rate, channel count and reported bitrate when available.
- Sleep timer supports preset and custom 1–180 minute countdown, remaining time and cancellation. Uses elapsedRealtime deadline; same-process playback service consumes expiration and pauses audio, including background playback while service remains alive.
- Redesigned mini-player: artwork, metadata, progress, play/pause and next.
- Four JVM tests written for timer calculation and queue positioning.

## Verification and limitations
APK workflow remains workflow_dispatch only; no build, lint or unit-test execution was triggered. Last verified compilation is Phase 02. Android rendering, controls, hardware compatibility and sleep timing remain untested. Timer is process-local, does not persist after service/process death, and may be delayed by deep sleep or OS scheduling. It does not fade audio or stop at end of track. Technical metadata describes source, not DAC output; bit depth and bit-perfect status not measured. Artwork is embedded-only; adaptive accent is a sampled dominant hue rather than full palette extraction. Queue reordering uses menu actions, not drag-and-drop. Existing motion toggle controls app transitions; system accessibility behavior requires device testing. No additional external dependencies or network permissions introduced.
