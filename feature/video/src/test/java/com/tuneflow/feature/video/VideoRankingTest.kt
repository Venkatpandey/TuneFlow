package com.tuneflow.feature.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoRankingTest {
    private val query =
        VideoTrackQuery(
            trackId = "song-1",
            title = "Enjoy the Silence",
            artist = "Depeche Mode",
            album = "Violator",
            durationMs = 250_000L,
            regionCode = "DE",
            languageCode = "en",
        )

    @Test
    fun exactOfficialMusicVideoRanksAboveCover() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate("cover", "Enjoy the Silence cover", "Bedroom Music", 248_000L),
                    candidate("official", "Depeche Mode - Enjoy the Silence (Official Video)", "Depeche Mode", 251_000L),
                ),
            )

        assertEquals("official", ranked.first().videoId)
        assertTrue(ranked.first().score >= VideoCandidateRanker.AUTOPLAY_THRESHOLD)
    }

    @Test
    fun unwantedVariantIsPenalizedUnlessTrackRequestsIt() {
        val live = candidate("live", "Depeche Mode - Enjoy the Silence live", "Concert Archive", 250_000L)
        val studioScore = VideoCandidateRanker.score(query, live)
        val requestedLiveScore = VideoCandidateRanker.score(query.copy(title = "Enjoy the Silence live"), live)

        assertTrue(requestedLiveScore > studioScore)
    }

    @Test
    fun closeScoresRequirePicker() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate("a", "Depeche Mode Enjoy the Silence official video", "Label A", 250_000L),
                    candidate("b", "Depeche Mode Enjoy the Silence official video", "Label B", 250_000L),
                ),
            )

        assertFalse(VideoCandidateRanker.shouldAutoplay(ranked))
        assertEquals("a", ranked.first().videoId)
    }

    @Test
    fun artistPublisherRanksAboveEquivalentFanUpload() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate("fan", "Depeche Mode - Enjoy the Silence", "Music Fan Uploads", 250_000L),
                    candidate("artist", "Enjoy the Silence", "DepecheModeVEVO", 250_000L),
                ),
            )

        assertEquals("artist", ranked.first().videoId)
        assertTrue(ranked.first().score > ranked.last().score)
    }

    @Test
    fun higherViewCountBreaksEquivalentMatchTie() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate("less-played", "Enjoy the Silence", "Depeche Mode", 250_000L, 1_000_000L),
                    candidate("most-played", "Enjoy the Silence", "Depeche Mode", 250_000L, 900_000_000L),
                ),
            )

        assertEquals("most-played", ranked.first().videoId)
        assertTrue(ranked.first().score > ranked.last().score)
    }

    @Test
    fun artistPublisherStillBeatsMorePlayedFanUpload() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate("fan", "Depeche Mode - Enjoy the Silence", "Music Fan Uploads", 250_000L, 9_000_000_000L),
                    candidate("artist", "Enjoy the Silence", "DepecheModeVEVO", 250_000L, 1_000_000L),
                ),
            )

        assertEquals("artist", ranked.first().videoId)
    }

    @Test
    fun officialArtistVideoWithManyViewsWinsForNoisyAudioTitle() {
        val noisyQuery = query.copy(title = "Enjoy the Silence (2011 Remastered) [Explicit]")
        val ranked =
            VideoCandidateRanker.rank(
                noisyQuery,
                listOf(
                    candidate(
                        "fan",
                        "Depeche Mode - Enjoy the Silence",
                        "Classic Music Uploads",
                        250_000L,
                        950_000_000L,
                    ),
                    candidate(
                        "artist-official",
                        "Depeche Mode - Enjoy the Silence (Official Music Video)",
                        "DepecheModeVEVO",
                        251_000L,
                        860_000_000L,
                    ),
                ),
            )

        assertEquals("artist-official", ranked.first().videoId)
        assertEquals("enjoy the silence", normalizeTrackTitleForMatching(noisyQuery.title))
    }

    @Test
    fun anyCreditedArtistChannelCanBeTheOfficialPublisher() {
        val collaboration = query.copy(artist = "Artist One feat. Artist Two", title = "Shared Song")
        val ranked =
            VideoCandidateRanker.rank(
                collaboration,
                listOf(
                    candidate(
                        "fan",
                        "Artist One Artist Two - Shared Song (Official Music Video)",
                        "Fan Archive",
                        250_000L,
                        900_000_000L,
                    ),
                    candidate(
                        "second-artist",
                        "Artist One & Artist Two - Shared Song [Official Video]",
                        "ArtistTwoVEVO",
                        250_000L,
                        400_000_000L,
                    ),
                ),
            )

        assertEquals(listOf("artist one feat artist two", "artist one", "artist two"), videoArtistAliases(collaboration.artist))
        assertEquals("second-artist", ranked.first().videoId)
    }

    @Test
    fun unrelatedPopularVideoIsRejected() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate("unrelated", "Completely Different Hit", "DepecheModeVEVO", 250_000L, 9_000_000_000L),
                    candidate("match", "Enjoy the Silence (Official Music Video)", "Depeche Mode", 250_000L, 1_000_000L),
                ),
            )

        assertEquals(listOf("match"), ranked.map(VideoCandidate::videoId))
    }

    @Test
    fun recordLabelPublisherRanksAboveUserUpload() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate(
                        id = "fan",
                        title = "Depeche Mode - Enjoy the Silence (Official Video)",
                        publisher = "RandomUser123",
                        durationMs = 250_000L,
                        viewCount = 5_000L,
                    ),
                    candidate(
                        id = "label",
                        title = "Depeche Mode - Enjoy the Silence",
                        publisher = "Warner Records",
                        durationMs = 250_000L,
                        viewCount = 45_000_000L,
                    ),
                ),
            )

        assertEquals("label", ranked.first().videoId)
        assertTrue(ranked.first().score > ranked.last().score)
    }

    @Test
    fun highViewCountBeatsLowViewFanUploadWithOfficialInTitle() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate(
                        id = "low-view-fan",
                        title = "Depeche Mode - Enjoy the Silence (Official Video)",
                        publisher = "RandomUploader",
                        durationMs = 250_000L,
                        viewCount = 500L,
                    ),
                    candidate(
                        id = "high-view-video",
                        title = "Depeche Mode - Enjoy the Silence",
                        publisher = "Classic Hits",
                        durationMs = 250_000L,
                        viewCount = 120_000_000L,
                    ),
                ),
            )

        assertEquals("high-view-video", ranked.first().videoId)
    }

    @Test
    fun cinematicIntroDurationDoesNotPenalizeOfficialVideoBelowFanUpload() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate(
                        id = "fan-exact-duration",
                        title = "Depeche Mode - Enjoy the Silence",
                        publisher = "Bedroom Uploader",
                        durationMs = 250_000L,
                        viewCount = 10_000L,
                    ),
                    candidate(
                        id = "official-cinematic",
                        title = "Depeche Mode - Enjoy the Silence (Official Video)",
                        publisher = "DepecheModeVEVO",
                        // 35 seconds of cinematic intro/outro
                        durationMs = 285_000L,
                        viewCount = 90_000_000L,
                    ),
                ),
            )

        assertEquals("official-cinematic", ranked.first().videoId)
        assertTrue(ranked.first().score >= VideoCandidateRanker.AUTOPLAY_THRESHOLD)
    }

    @Test
    fun unwantedLyricAndNightcoreTermsPenalized() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate(
                        id = "lyrics",
                        title = "Depeche Mode - Enjoy the Silence (Lyrics)",
                        publisher = "7clouds",
                        durationMs = 250_000L,
                        viewCount = 5_000_000L,
                    ),
                    candidate(
                        id = "nightcore",
                        title = "Depeche Mode - Enjoy the Silence (Nightcore)",
                        publisher = "NightcoreVibes",
                        durationMs = 210_000L,
                        viewCount = 2_000_000L,
                    ),
                    candidate(
                        id = "official",
                        title = "Depeche Mode - Enjoy the Silence (Official Video)",
                        publisher = "DepecheModeVEVO",
                        durationMs = 251_000L,
                        viewCount = 50_000_000L,
                    ),
                ),
            )

        assertEquals("official", ranked.first().videoId)
        assertTrue(ranked.first().score > ranked[1].score + 0.20)
    }

    @Test
    fun fanChannelWithArtistNameDoesNotGetOfficialScore() {
        val ranked =
            VideoCandidateRanker.rank(
                query,
                listOf(
                    candidate(
                        id = "fan-club",
                        title = "Depeche Mode - Enjoy the Silence",
                        publisher = "Depeche Mode Fan Club",
                        durationMs = 250_000L,
                        viewCount = 100_000L,
                    ),
                    candidate(
                        id = "official-vevo",
                        title = "Depeche Mode - Enjoy the Silence",
                        publisher = "DepecheModeVEVO",
                        durationMs = 250_000L,
                        viewCount = 100_000L,
                    ),
                ),
            )

        assertEquals("official-vevo", ranked.first().videoId)
        assertTrue(ranked.first().score > ranked.last().score)
    }

    @Test
    fun relatedRankingPutsArtistAndAlbumMatchesFirst() {
        val track = VideoTrackDetails("Enjoy the Silence", "Depeche Mode", "Violator")
        val ranked =
            rankRelatedVideos(
                track,
                listOf(
                    candidate("unrelated", "Some Popular Song", "Random Channel", 200_000L, viewCount = 999_999L),
                    candidate("cover", "Enjoy the Silence cover", "Bedroom Music", 250_000L),
                    candidate("artist", "Depeche Mode - Enjoy the Silence", "Depeche Mode", 250_000L),
                    candidate("album", "Enjoy the Silence (Violator)", "Depeche Mode", 250_000L),
                ),
            )

        assertEquals(
            listOf("album", "artist", "cover", "unrelated"),
            ranked.map(VideoCandidate::videoId),
        )
    }

    private fun candidate(
        id: String,
        title: String,
        publisher: String,
        durationMs: Long,
        viewCount: Long = 0L,
    ) = VideoCandidate(
        videoId = id,
        title = title,
        publisher = publisher,
        thumbnailUrl = null,
        durationMs = durationMs,
        musicCategory = true,
        viewCount = viewCount,
    )
}
