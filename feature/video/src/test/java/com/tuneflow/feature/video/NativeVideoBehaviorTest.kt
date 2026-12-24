package com.tuneflow.feature.video

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeVideoBehaviorTest {
    @Test
    fun filtersDuplicatesAndUnwantedVariantsUnlessTrackRequestsThem() {
        val query = VideoTrackQuery("1", "Song", "Artist", "Album", 100L, null, null)
        val candidates =
            listOf(
                candidate("ok", "Artist Song official video"),
                candidate("ok", "duplicate"),
                candidate("discover", "Discover Artist Song"),
                candidate("cover", "Artist Song cover"),
                candidate("live", "Artist Song live"),
                candidate("reaction", "Artist Song reaction"),
            )
        assertEquals(listOf("ok", "discover"), filterUnwantedVideoCandidates(query, candidates).map(VideoCandidate::videoId))

        val liveQuery = query.copy(title = "Song Live")
        assertTrue(filterUnwantedVideoCandidates(liveQuery, listOf(candidates[4])).isNotEmpty())
    }

    @Test
    fun dpadBehaviorUsesTwoStageBackAndHiddenSeeking() {
        assertEquals(NativeControlAction.HideControls, nativeControlAction(KeyEvent.KEYCODE_BACK, true, false, false))
        assertEquals(NativeControlAction.ExitFullscreen, nativeControlAction(KeyEvent.KEYCODE_BACK, false, false, false))
        assertEquals(NativeControlAction.ShowControls, nativeControlAction(KeyEvent.KEYCODE_DPAD_CENTER, false, false, false))
        assertEquals(NativeControlAction.SeekBack, nativeControlAction(KeyEvent.KEYCODE_DPAD_LEFT, false, false, false))
        assertEquals(NativeControlAction.SeekForward, nativeControlAction(KeyEvent.KEYCODE_DPAD_RIGHT, false, false, false))
        assertEquals(NativeControlAction.None, nativeControlAction(KeyEvent.KEYCODE_DPAD_LEFT, true, false, false))
    }

    @Test
    fun dpadDownOpensQueueAndUpClosesIt() {
        assertEquals(NativeControlAction.ShowQueue, nativeControlAction(KeyEvent.KEYCODE_DPAD_DOWN, false, false, false))
        assertEquals(NativeControlAction.None, nativeControlAction(KeyEvent.KEYCODE_DPAD_DOWN, true, true, false))
        assertEquals(NativeControlAction.HideQueue, nativeControlAction(KeyEvent.KEYCODE_DPAD_UP, true, true, false))
        assertEquals(NativeControlAction.None, nativeControlAction(KeyEvent.KEYCODE_DPAD_UP, true, false, false))
        assertEquals(NativeControlAction.HideQueue, nativeControlAction(KeyEvent.KEYCODE_BACK, true, true, false))
        assertEquals(NativeControlAction.None, nativeControlAction(KeyEvent.KEYCODE_DPAD_CENTER, true, true, false))
        assertEquals(NativeControlAction.None, nativeControlAction(KeyEvent.KEYCODE_DPAD_LEFT, true, true, false))
        assertEquals(NativeControlAction.None, nativeControlAction(KeyEvent.KEYCODE_DPAD_RIGHT, true, true, false))
    }

    @Test
    fun recommendationsCloseOnBackAndUp() {
        assertEquals(
            NativeControlAction.HideRecommendations,
            nativeControlAction(KeyEvent.KEYCODE_BACK, true, false, true),
        )
        assertEquals(
            NativeControlAction.HideRecommendations,
            nativeControlAction(KeyEvent.KEYCODE_DPAD_UP, true, false, true),
        )
        assertEquals(
            NativeControlAction.None,
            nativeControlAction(KeyEvent.KEYCODE_DPAD_LEFT, true, false, true),
        )
    }

    @Test
    fun initialLoadingIndicatorStopsOncePlaybackHasStarted() {
        val session = VideoSessionKey(trackId = "track", generation = 1L)

        assertTrue(shouldShowNativeVideoLoading(NativeVideoPlayerState.Loading(session)))
        assertTrue(shouldShowNativeVideoLoading(NativeVideoPlayerState.Ready(session, durationMs = 60_000L)))
        assertTrue(
            shouldShowNativeVideoLoading(
                NativeVideoPlayerState.Buffering(session, positionMs = 0L, durationMs = 60_000L),
            ),
        )
        assertFalse(
            shouldShowNativeVideoLoading(
                NativeVideoPlayerState.Buffering(session, positionMs = 12_000L, durationMs = 60_000L),
            ),
        )
        assertFalse(
            shouldShowNativeVideoLoading(
                NativeVideoPlayerState.Playing(session, positionMs = 1L, durationMs = 60_000L),
            ),
        )
    }

    @Test
    fun autoplayRequiresConfidenceAndMargin() {
        val candidates = listOf(candidate("top", "Artist Song", 0.90), candidate("other", "Artist Song", 0.70))
        assertTrue(VideoCandidateRanker.shouldAutoplay(candidates))
        assertFalse(VideoCandidateRanker.shouldAutoplay(candidates.map { it.copy(score = 0.80) }))
    }

    private fun candidate(
        id: String,
        title: String,
        score: Double = 0.0,
    ) = VideoCandidate(
        videoId = id,
        title = title,
        publisher = "Artist",
        thumbnailUrl = null,
        durationMs = 100L,
        musicCategory = true,
        score = score,
    )
}
