# Issue 260: Gapless playback and crossfade

## Goal

Play consecutive tracks without gaps, and add an optional crossfade between
tracks. Crossfade is off by default. FLAC and direct stream behavior must not
change.

## Current state

- `TvPlayerManager` owns one `ExoPlayer`. `playQueue()` calls
  `setMediaItems(items, startIndex, 0L)` and prepares the whole playlist once,
  so Media3 already prepares consecutive items back to back. Same-codec tracks
  should already transition without silence.
- Stream selection lives in `PlaybackPreferencesStore`
  (`preferDirectWithFallback`). `QueueItem` carries a direct stream and an MP3
  fallback. `format=raw` is the FLAC/direct path; `format=mp3&maxBitRate=0` is
  the transcoded fallback.
- There is no crossfade code today.
- `TuneFlowPlaybackService` binds one `MediaSession` to
  `TvPlayerManager.player`. Media3 1.4.1 provides both `MediaSession.setPlayer`
  and `androidx.media3.common.ForwardingPlayer`, so a two-player handoff is
  possible without losing session features.

## Decisions

1. Keep a single `ExoPlayer` for gapless playback. Do not introduce a second
   player for gapless alone. Verify the existing path and protect it with
   tests.
2. Implement crossfade with two `ExoPlayer` instances behind a
   `ForwardingPlayer` facade. Android mixes the two outputs; the controller
   ramps volumes and promotes the secondary player after the handoff.
3. Add a `CrossfadePreference` (Off by default, plus a small set of durations)
   to `PlaybackPreferencesStore`.
4. Crossfade only on natural end-of-track transitions
   (`MEDIA_ITEM_TRANSITION_REASON_AUTO`). Skip it for manual skip, seek,
   shuffle rebuild, single-item queue, repeat, or unknown duration.

## Implementation steps

1. Extend `PlaybackPreferencesStore` with `crossfadeDurationMs`
   (`intPreferencesKey`) and a `CrossfadePreference` enum
   (Off, Short, Medium, Long). Add flow, setter, and default Off.
2. Wire the setting through `MainActivity`, `SettingsScreen`, and
   `AppSettingsDialog`. Put a "Crossfade" row in the Playback section and
   surface the current value like the existing stream format row.
3. Add a `CrossfadeController` in `core/player`:
   - Build a secondary `ExoPlayer` with the same renderers and audio attributes
     as the primary.
   - When the primary reaches `duration - crossfadeMs` and the next item
     exists, prepare the secondary at the next item, start it muted, ramp it
     in, and ramp the primary out over the crossfade window.
   - On the primary reaching `STATE_ENDED` (or the fade completing), stop the
     primary, promote the secondary, and continue with the same queue index
     logic.
   - Gate `scheduleFallbackMonitor()` so a paused primary during handoff does
     not trigger a spurious MP3 fallback.
4. Keep `ListenSessionTracker`, queue index, and persistence correct across the
   handoff. End the scrobble session only once, at the transition.
5. Add unit tests for pure crossfade policy (eligibility, duration clamping,
   skip conditions) and a regression test for the gapless path.
6. Verify manually with a live album, a DJ mix, FLAC direct streams, and queue
   shuffle/repeat.

## Files likely touched

- `core/network/src/main/java/com/tuneflow/core/network/PlaybackPreferencesStore.kt`
- `app/src/main/java/com/tuneflow/tv/MainActivity.kt`
- `app/src/main/java/com/tuneflow/tv/SettingsScreen.kt`
- `app/src/main/java/com/tuneflow/tv/AppSettingsDialog.kt`
- `core/player/src/main/java/com/tuneflow/core/player/TvPlayerManager.kt`
- New `core/player/src/main/java/com/tuneflow/core/player/CrossfadeController.kt`
- Tests under `core/player/src/test`

## Risks

- Two simultaneous FLAC decoders can be heavy on low-end TV hardware. Keep
  crossfade off by default and observe CPU during verification.
- A stream with no known duration cannot schedule the fade; skip crossfade for
  `durationMs == 0`.
- The `ForwardingPlayer` facade must stay in sync with the active player so the
  media session and system controls keep working.
