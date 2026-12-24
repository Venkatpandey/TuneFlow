# YouTube Recommendations Plan

Branch: `feat/youtube-recommendations`, cut from `main` at `b8893a5`.

## Summary

Show up to 15 YouTube recommendations for the video currently playing. The user opens the list from fullscreen video controls or from the Now Playing video rail, picks one, and TuneFlow plays it. After each pick, the list reloads for the newly playing video, so the user can keep chaining recommendations. Picking does not write the preferred-video service.

## Goal and success criteria

1. A user watching a YouTube video can open related videos without stopping playback.
2. The list shows at most 15 related videos, each with thumbnail, title, publisher, duration, and view count.
3. Selecting a video plays it immediately.
4. After selection, the list reloads for the newly playing video and the chain continues.
5. Picking a recommendation does not replace the track's existing preferred mapping and does not touch recent history.
6. Empty results and network errors degrade without breaking playback.

## Scope

In scope:

- Related videos for the active YouTube video, sourced from SmartTube metadata.
- Fullscreen overlay entry point and a Now Playing panel entry point.
- Continuous chaining from one picked video to its recommendations.
- D-pad navigation, focus, Back handling, loading, empty, and error states.

Out of scope for v1:

- Recommendations for the audio track before any video plays.
- Autoplay of a recommendation when a video ends.
- Infinite scrolling beyond 15 items.
- Caching recommendations on device.
- YouTube account, subscriptions, or general browse recommendations.
- Saving a picked recommendation as an additional mapping or history entry.

## Current state

- `core/youtube-native` wraps SmartTube search and playback. `SmartTubeYouTubeNativeSearchClient.search` maps search results with `mapSmartTubeSearchItems`.
- `feature/video/VideoViewModel` owns video search, candidate selection, fullscreen/mini presentation, and preferred-video persistence.
- `NativeVideoBackend.search(query)` returns `VideoCandidate` for the current track.
- The LAN service stores one preferred video per track and tracks `lastPlayedAt` for recent history.
- Fullscreen controls live in `NativeVideoControlsOverlay` inside `VideoComposables.kt`.
- The Now Playing screen renders candidate lists through `VideoCandidatePicker` in `NowPlayingScreen.kt`.

## Recommendations source

SmartTube exposes related videos through `MediaItemService.getMetadata(videoId)`. The returned `MediaItemMetadata.getSuggestions()` is a list of `MediaGroup` sections whose `mediaItems` are related videos.

`YouTubeServiceManager.instance().mediaItemService` provides the service. The call is synchronous, so wrap it in `withContext(Dispatchers.IO)`, matching search.

Map suggestion items with the existing `mapSmartTubeSearchItems` helper. It already drops non-playable items, live streams, upcoming items, and Shorts, and de-duplicates by video ID.

## Interface changes

`core/youtube-native/YouTubeNativeModels.kt`:

```kotlin
interface YouTubeNativeSearchClient {
    suspend fun search(artist: String, title: String): List<YouTubeNativeSearchResult>
    suspend fun related(videoId: String): List<YouTubeNativeSearchResult>
}
```

`core/youtube-native/SmartTubeYouTubeNativeSearchClient.kt`:

```kotlin
override suspend fun related(videoId: String): List<YouTubeNativeSearchResult> =
    withContext(Dispatchers.IO) {
        val metadata = YouTubeServiceManager.instance().mediaItemService.getMetadata(videoId)
        metadata.suggestions
            .orEmpty()
            .flatMap { it.mediaItems.orEmpty() }
            .let(::mapSmartTubeSearchItems)
            .filterNot { it.videoId == videoId }
    }
```

`feature/video/VideoModels.kt`:

```kotlin
interface NativeVideoBackend {
    val player: NativeVideoPlayer
    suspend fun search(query: VideoTrackQuery): List<VideoCandidate>
    suspend fun related(videoId: String): List<VideoCandidate>
}
```

`app/src/main/java/com/tuneflow/tv/NativeVideoBackendFactory.kt` delegates `related` to `searchClient.related` and maps results to `VideoCandidate` with the same mapping used by `search`.

## ViewModel changes

Add a recommendation state separate from `VideoUiState`:

```kotlin
sealed interface RecommendationUiState {
    data object Idle : RecommendationUiState
    data class Loading(val videoId: String) : RecommendationUiState
    data class Ready(val videoId: String, val candidates: List<VideoCandidate>) : RecommendationUiState
    data class Error(val videoId: String, val message: String) : RecommendationUiState
}
```

`VideoViewModel` gains:

- `val recommendations: StateFlow<RecommendationUiState>`
- `fun showRecommendations()`
- `fun dismissRecommendations()`
- `fun selectRecommendation(candidate: VideoCandidate)`

`showRecommendations()` reads `activeCandidate`, sets `Loading`, increments a generation counter, and calls `nativeBackend.related(videoId)`. On success it filters the current video, caps the list at 15, and publishes `Ready`. On timeout or exception it publishes `Error`. The generation guard discards stale results.

`selectRecommendation(candidate)`:

1. Resolve the target track from `audio.queue.value.currentItem`, falling back to the track captured for the active session.
2. Call `startCandidate` with `PlaybackPersistenceAction.None` and `enableVideoPreferred = false`.
3. Immediately call `showRecommendations()` for the new `candidate.videoId` so the panel reloads for the newly playing video.

`startCandidate` already pauses audio, prepares the player, and plays the new video. No persistence action means the preferred mapping and recent history stay untouched.

Reset `recommendations` to `Idle` only inside `clearVideoSession()`. Keep the state intact across `startCandidate()` so the rail stays open while the next video loads.

## UI changes

### Fullscreen

`NativeVideoControlsOverlay` gains `recommendationsState`, `onShowRecommendations`, `onSelectRecommendation`, and `onDismissRecommendations`.

- Add a `VideoTextButton` labeled `Related` next to `Choose video`.
- Add `recommendationsVisible` local state, mutually exclusive with `queueVisible`.
- When visible, render `VideoRecommendationRail` above the track details block, in the same position as the queue rail.
- Loading state shows a progress row. Empty or error state shows a single message row.
- D-pad: `DPAD_UP` or `Back` hides the rail. Left and right move across cards. Center selects the focused card.

`NativeVideoPlayerSurface` passes these new parameters through to the overlay. `TuneFlowShellLayout` wires them to `VideoViewModel`.

### Now Playing mini rail

- Add `NowPlayingPanel.VideoRecommendations`.
- Add a `Related` button in `TransportControls` when a video is active.
- Pressing it opens the panel and calls `showRecommendations()`.
- `VideoRecommendationPicker` renders loading, ready, and error states, reusing `VideoCandidateRow`.
- Selecting a card calls `selectRecommendation()` and keeps the panel open while the next recommendations load.

## Persistence decision

Additional mappings are out of scope for v1. The service stores one row per track with `track_id` as the primary key. Supporting multiple videos per track means a one-to-many schema, new list and append APIs, and new client resolution rules for Video preferred mode. That work crosses the Go service, its SQLite migrations, and the Android client.

The fallback the user approved applies here. Picking a recommendation plays it and does not save it. The existing preferred mapping for the audio track stays as it was.

Future option, tracked separately: add a watch-history table or a per-track video choices table, then let the user save a recommendation without replacing the primary mapping.

## Edge cases

- Recommendation request returns empty: show `No related videos available`.
- Metadata call fails or times out: show `Could not load recommendations`.
- Track changes while loading: generation guard drops the stale response.
- User stops or exits the video while loading: `clearVideoSession` resets state.
- User picks another recommendation while one loads: new request supersedes the old one through the generation guard.
- Duplicate or Short/live items: filtered at the native mapping layer.

## Testing

Unit tests:

- `core/youtube-native`: mapping suggestion groups filters non-playable, live, upcoming, Shorts, and duplicate IDs; `related` excludes the source video.
- `feature/video`: `showRecommendations` transitions Loading to Ready and caps at 15; error and timeout paths; stale generation is ignored; `selectRecommendation` starts playback with no persistence and reloads recommendations for the new video; state resets on stop and track change.
- Extend `FakeNativeBackend` in `VideoViewModelTest` with `related`.

Manual QA on Fire TV:

1. Play a YouTube video and open Related in fullscreen.
2. Confirm at most 15 cards render and D-pad focus moves across them.
3. Confirm Back and DPAD_UP close the rail without stopping playback.
4. Select a card and confirm the new video plays.
5. Confirm the rail reloads with the new video's recommendations and another pick keeps the chain going.
6. Confirm the track's existing preferred mapping in Now Playing is unchanged after picking.

## Documentation

- `README.md`: add recommendation capability to the YouTube feature list and Privacy section, noting that related requests send the active video ID.
- `core/youtube-native/README.md`: move `suggestions` from excluded to included scope for active-video metadata.
- `docs/navigation.md`: document the new panel escape behavior.

## Implementation order

1. Add `related` to `YouTubeNativeSearchClient` and the SmartTube implementation.
2. Add `related` to `NativeVideoBackend` and the factory adapter.
3. Add `RecommendationUiState` and ViewModel methods.
4. Add fullscreen `Related` button and rail.
5. Add Now Playing panel and mini button.
6. Add tests and update docs.

No service or schema changes are required for v1.

## Verification commands

```bash
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
./gradlew :app:detekt
./gradlew :app:ktlintCheck
./gradlew test
```
