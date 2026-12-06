# Phase 04 — Music Library

Version 0.4.0 (source milestone, not an APK release).

## Implemented
- MediaStore external audio discovery across indexed storage volumes. Android 13+ READ_MEDIA_AUDIO and Android 10–12 READ_EXTERNAL_STORAGE; manual file picker remains available without broad access.
- Automatic refresh on activity resume, debounced MediaStore change observation and manual refresh.
- SQLite cached metadata index, transactional replacement after successful scans, URI-based deduplication, refresh error and permission-revocation handling.
- Metadata from MediaStore: title, artist, album, duration, file name, folder, volume, MIME type, size, year, track number and timestamps. Genre and album artist use MediaMetadataRetriever fallback when missing.
- Songs, albums, artists, genres and folders; album grouping is volume-aware. Search across metadata, six track sort modes, ascending/descending and hidden-track filtering.
- Embedded artwork extracted asynchronously with sampled decoding, two concurrent loader slots, bounded 24 MiB bitmap cache and fallback artwork. Used in library, Now Playing and mini-player.
- Play selected track within filtered collection, play all, append track or group, metadata details, hide/restore without deleting source audio.
- Five JVM tests for query matching, URI deduplication, hidden filtering, sorting and grouping.

## Boundaries
MediaStore discovery only covers indexed, accessible audio; inaccessible/private or non-indexed folders require the system picker. Identical file contents under different URIs are not deduplicated. Artwork is embedded-only, with no remote lookup or folder-cover scanning. Metadata accuracy depends on file tags and Android provider/decoder support. Cached index can briefly contain stale entries during refresh; file deletion/tag editing, playlist persistence, playback queue persistence and background playback are deferred. Library groups are alphabetically ordered; selected track sort applies within groups. Library permission denial does not prevent manual playback. No actual devices, SD cards or large-library performance have been tested.

## Verification
APK workflow remains manual-only (workflow_dispatch). No APK, Gradle compilation, lint or test execution was requested for this phase; unit tests are written but unexecuted. Phase 02 remains the last verified compiled milestone.
