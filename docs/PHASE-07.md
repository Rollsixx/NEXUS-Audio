# Phase 07 — Playlist System

Version 0.7.0 (source milestone, not a compiled release).

## Implementation
- Persistent SQLite playlist database with ordered, URI-unique entries and cascading removal. Built-in Favorites cannot be deleted. Custom playlists support create, rename, delete, add, remove and move up/down.
- Dedicated playlist screen linked from Library, search by playlist name or track metadata, sort custom playlists by update time, name or track count, first available track artwork, and automatic Recently added collection (30 days).
- Add individual tracks or entire filtered collections from Library; favorite and playlist actions for indexed current tracks from Now Playing.
- Play or shuffle playlists, append collections to queue, insert an individual track next (disabled in shuffle or repeat-one). Saved order is independent of live playback queue.
- UTF-8 M3U/M3U8 import through Android document picker, matching existing indexed audio by URI, volume-aware path, unambiguous relative path or filename; skip unmatched, remote or ambiguous entries and duplicate URIs. 2 MiB input cap. Export UTF-8 extended M3U as .m3u8 via Android document picker with paths where known and URI fallback. No audio files copied or deleted.
- Five JVM logic tests written for order, deduplication, matching, volume ambiguity and recently-added window.

## Boundaries
Playlist entries refer to MediaStore-indexed tracks; manually selected documents not indexed by MediaStore cannot be added from Now Playing. Unavailable entries remain saved and are skipped for playback/export. Existing hidden tracks can still appear in explicitly saved playlists. Import is UTF-8 only, accepts local indexed entries rather than streaming HLS playlists; ambiguous or unmatched entries are not imported. Paths can change between devices and URI fallback is device-specific; export is not a full metadata/audio backup. Playlist artwork is from first indexed track, not a custom collage. Reordering uses menu actions. Compilation, SQLite migration/runtime behavior, UI and SAF provider behavior are unverified.

## Build policy
No APK build, lint or unit-test execution in this phase. Workflow remains workflow_dispatch only. Recommended milestone builds: Phase 08, 13, 17, 19 and production release Phase 20. Phase 02 remains last verified compiled milestone. The Phase 08 build should validate all accumulated changes, not merely lyrics.
