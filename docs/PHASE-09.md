# Phase 09 — Metadata Management

Source milestone: 0.9.0. No APK build requested.

## Implemented
- Library single-track and filtered batch editor (up to 50 tracks). Title, artist, album, album artist, genre, composer, year, track/total, disc/total; only checked fields are applied; blank checked values remove supported tags.
- Embedded artwork keep, replace or remove all with JPEG/PNG selection (5 MiB / 6000px limit). MP3 ID3v2.3/v2.4 and native FLAC Vorbis comment/picture metadata writes using a dependency-free container rewriter.
- Existing tag inspection, missing core-tag validation, numeric and filename validation, source technical details (codec, sample rate, channels, reported bitrate, duration, bytes).
- Safe-copy default and only embedded-writing mode: copy the complete original to private backup storage, rewrite into staging, verify SHA-256 of unchanged post-metadata payload, copy into a pending MediaStore entry, verify full output bytes, publish. Originals untouched. New indexed copies stored under Music/NEXUS Audio/Edited. Batch errors reported per file.
- Full original-file backup management with export and confirmed deletion. 512 MiB per input, 2 GiB aggregate private backup limits. Backups retained even if later copy processing fails. Exported original can be manually restored; no destructive one-click overwrite.
- Existing-file rename via Android 11+ MediaStore write consent; blocked when track is queued. Android 10 only edited-copy naming. Library refresh after successful operations.
- Five JVM tests written using synthetic container data for rewrite integrity and validation. No tests run this phase.

## Boundaries
No in-place embedded tag edits. Edited copies have new URIs and do not replace existing favorites, playlists, lyric associations or playback queue entries. Original rename preserves file content; URI stability depends on provider behavior. No batch rename. Unknown/flagged ID3 frames, extended headers, ID3v2.2, leading ID3 on FLAC, malformed metadata and unsupported containers are rejected conservatively. ID3v1/trailing tags are preserved in payload, so old fallback fields may still exist. Other audio formats are read-only for embedded metadata. FLAC/MP3 sample payload hashing verifies byte preservation, not actual decoder or bit-perfect hardware output. Backup management is app-private until export, uninstall removes private backups. Device/provider behavior, crash recovery of pending entries, real media fixture tests, compilation and lint are unverified. No network permission or external dependency added.

Next build milestone remains Phase 13; Phase 08 is last verified APK and user acceptance milestone.
