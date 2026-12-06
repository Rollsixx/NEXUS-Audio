# Phase 05 — Background Playback

Version 0.5.0 (source milestone; no compiled release).

## Implementation
- One ExoPlayer owned by a MediaSessionService, with MediaController in the retained UI ViewModel.
- Foreground mediaPlayback service declaration, foreground service permissions and local wake lock support. Media3 manages promotion and the standard media notification.
- Standard Android media session controls for notification, lock screen, Bluetooth and headset events while session is available. Session activity opens NEXUS Audio.
- Audio focus handled by ExoPlayer; audio-becoming-noisy pauses playback when appropriate. Activity onStop no longer pauses playback; UI ticker stops when not visible.
- Controller connection/error state and reconnect path. Trusted system/app controllers accepted; only same-app controller may add content URI items.
- Local session checkpoint at relevant player events, every five seconds during playback, and service destruction. Stores track metadata and URI, current index, position, repeat and shuffle setting. Restores paused on service creation; user initiates playback. Restores persistable document read grants when available; filters inaccessible grants and adjusts the index/position. Deleted or unavailable files that still have grants can fail at playback, with existing retry/skip handling.
- Media3 notification uses current item title/artist and available embedded artwork exposed by player metadata. No online artwork retrieval.
- Four JVM restoration-state tests added.

## Design boundaries
No automatic playback after process death or reboot. Restoration is on service creation (e.g. reopening app); cold-start hardware-button resumption and System UI playback-resumption cards are not implemented. Shuffle enabled state is saved, not exact randomized traversal order. Checkpoints may lose a few seconds after abrupt termination; force-stop and vendor background restrictions can stop playback. Document providers may deny persisted grants or grant a limited number. Bluetooth hardware, calls, notification rendering, lock screen, sleep/power management and device compatibility have not been exercised. Media3 remains pinned to 1.5.1; no new playback dependencies.

## Verification
Source reviewed and committed. No APK build, Gradle compile, lint or unit test execution was triggered; the APK workflow remains workflow_dispatch only. Phase 02 is the last verified compilation. Test at the next requested build milestone: play, lock/unlock, minimize, swipe task, wired/Bluetooth unplug, incoming call, media buttons, clear queue, service reconnection, restore after process termination, revoked file permission and inaccessible tracks.
