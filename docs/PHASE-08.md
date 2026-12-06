# Phase 08 — Lyrics Engine

Version 0.8.0. Local lyrics only; no cloud service or licensed lyrics catalog.

- LRC timestamps (multiple timestamps, fractions, global offset), plain text, enhanced word timestamps, position-based active line, seek to line, follow toggle and automatic scrolling.
- Immersive lyrics dialog with adaptive color, playback progress and play/pause.
- ID3v2.3/v2.4 USLT and millisecond SYLT frames; FLAC Vorbis lyric comments. Unsupported tags, Ogg/MP4 lyrics, compressed/unsynchronized ID3 and MPEG-frame-based SYLT are not decoded.
- Matching .lrc/.txt discovery through accessible MediaStore entries, with Android document-tree folder selection and manual file import. Scoped storage can hide sidecars from automatic discovery. UTF-8 and BOM-marked UTF-16 manual files, 1 MiB maximum.
- Imported lyrics copied into app-private storage with atomic writes; per-track synchronization offset saved independently. Reset removes imported text and searches again. Lyrics tied to current content URI; moved/reindexed files can require reimport.
- Positive offset advances displayed lines, negative delays. Word highlighting requires enhanced LRC word timestamps. No automatic speech-to-text or translation.
- Five JVM tests added. Device test still required for lyrics layout, audio synchronization, background playback and provider permissions.

Build milestone: run all unit tests, Android lint, and debug APK compilation. Actual CI status is determined by GitHub Actions, not this document. Ordinary code commits must not automatically build APKs.
