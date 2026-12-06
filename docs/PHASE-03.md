# Phase 03 — Core Playback Engine

Version: 0.3.0 (source milestone, not a compiled release).

## Implemented
- Media3 ExoPlayer, Android audio focus and headphone-disconnect handling.
- Android document picker for one or more audio files. No broad storage permission or app internet permission.
- Activity-retained AndroidViewModel; single shared player across screens, main-thread controls, periodic state updates, release on ViewModel cleanup.
- Play/pause, previous/next, seek, shuffle and repeat; queue replacement, append, selection, removal, reordering and clear.
- Current track metadata when reported by Media3, with display-name fallback; buffering and playback-error state, retry.
- Functional Now Playing and mini-player; Home and Library file entry points.
- JVM tests for time formatting, repeat mode helper and queue selection state.

## Boundaries
Foreground-only playback: the player pauses when the activity stops except during configuration changes. Phase 05 will introduce MediaSessionService, background playback and notification controls. File access and queue are session-scoped; Phase 04 will implement indexed library access. Queue persistence, embedded artwork, codec/device support verification, DSP, gapless validation and listening history are deferred. The document picker can expose provider-backed files; offline use requires locally available files.

## Build policy
As requested, APK workflow is manual-dispatch only. No APK build or unit-test execution is requested for this phase. Compilation, runtime behavior and physical-device testing remain unverified until an explicit build/test milestone. Phase 02 CI passed on commit df16dc9059af32aaaff60d3bced575e3024d5f25 (run 10).
