# NEXUS Audio v0.8.0 — Device acceptance test

Date reported: December 7, 2026 (Philippines).
Build: v0.8.0 debug alpha, GitHub Actions run 47682396444, commit b4a2115126a2f3c6194cfdc7fb08ae3e6153b35e.
Evidence: User-reported manual testing results, not independently instrumented. Device model and Android version were not explicitly confirmed in the test report.

## Results

| Area | Test | Result |
|---|---|---|
| Application | Launch without crashing | PASS |
| Music library | Grant audio permission | PASS |
| Music library | Discover local music files | PASS |
| Music library | Display embedded album artwork | PASS |
| Music library | Search and sort songs | PASS |
| Playback | Play MP3 and FLAC files | PASS |
| Playback | Pause, resume and seek | PASS |
| Playback | Skip tracks and enable shuffle | PASS |
| Background | Continue playing when minimized | PASS |
| Background | Continue playing when screen is locked | PASS |
| Background | Use notification media controls | PASS |
| Background | Use Bluetooth headphone controls | PASS |
| Now Playing | Verify adaptive artwork colors | PASS |
| Now Playing | Swipe artwork to change tracks | PASS |
| Now Playing | Reorder playback queue | PASS |
| Now Playing | Test sleep timer | PASS |
| Playlists | Create and rename playlists | PASS |
| Playlists | Add favorites and restart application | PASS |
| Playlists | Import and export M3U8 | PASS |
| Lyrics | Import an LRC file | PASS |
| Lyrics | Verify synchronized highlighting | PASS |
| Lyrics | Tap a line to seek | PASS |
| Lyrics | Adjust synchronization offset | PASS |
| Lyrics | Verify saved lyrics after restarting | PASS |

Total: 24/24 passed; zero failures reported. CI compilation, unit-test and lint tasks also passed for this build.

## Acceptance and boundaries

Phase 08 alpha acceptance checklist satisfied. This does not establish production readiness, multi-device compatibility, long-duration performance, all audio formats, all embedded lyric variants or exhaustive edge-case coverage. Those remain in the later QA scope.

Next: Phase 09 metadata management. Next planned APK milestone: Phase 13. Documentation-only changes must not trigger a build.
