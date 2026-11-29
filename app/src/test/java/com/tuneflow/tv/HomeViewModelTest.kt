package com.tuneflow.tv

import com.tuneflow.core.network.AlbumDto
import com.tuneflow.core.network.AlbumSummary
import com.tuneflow.core.network.ArtistDto
import com.tuneflow.core.network.HomeSectionId
import com.tuneflow.core.network.NavidromeClient
import com.tuneflow.core.network.NavidromeClientProvider
import com.tuneflow.core.network.NetworkResult
import com.tuneflow.core.network.PlaylistDetailDto
import com.tuneflow.core.network.PlaylistDto
import com.tuneflow.core.network.SessionData
import com.tuneflow.core.network.SessionProvider
import com.tuneflow.core.network.SongDto
import com.tuneflow.core.network.Starred2Dto
import com.tuneflow.feature.browse.BrowseFocusTarget
import com.tuneflow.feature.browse.BrowseFocusTargetKind
import com.tuneflow.feature.browse.BrowseRepository
import com.tuneflow.feature.browse.HomeCategoryKind
import com.tuneflow.feature.video.PreferredVideoLookupResult
import com.tuneflow.feature.video.PreferredVideoStore
import com.tuneflow.feature.video.PreferredVideoTrack
import com.tuneflow.feature.video.VideoCandidate
import com.tuneflow.feature.video.VideoHistoryEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun slowVideoHistoryDoesNotBlockOtherHomeContent() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.Albums)

            runCurrent()

            assertTrue(viewModel.uiState.value.rail(HomeCategoryKind.Albums).isLoaded)
            assertEquals(5, viewModel.uiState.value.recentAlbums.size)
        }

    @Test
    fun videoHistoryPaginatesByTenAndSupportsLoadMore() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val videos =
                (1..25).map {
                    VideoHistoryEntry(
                        trackId = "track-$it",
                        provider = "youtube",
                        videoId = "video${it.toString().padStart(6, '0')}",
                        title = "Video $it",
                        publisher = "Publisher",
                        thumbnailUrl = null,
                        durationMs = 180_000L,
                        viewCount = 100L,
                        mappingUpdatedAt = "2026-09-01T00:00:00Z",
                        lastPlayedAt = "2026-09-01T00:00:00Z",
                    )
                }
            val store = PopulatedPreferredVideoStore(videos)
            val viewModel = HomeViewModel(browseRepository(client), store)
            runCurrent()

            assertEquals(25, viewModel.uiState.value.videoHistory.size)
            assertEquals(10, viewModel.uiState.value.visibleVideoHistory.size)
            assertTrue(viewModel.uiState.value.hasMoreVideoHistory)

            viewModel.loadMoreVideoHistory()
            runCurrent()

            assertEquals(20, viewModel.uiState.value.visibleVideoHistory.size)
            assertTrue(viewModel.uiState.value.hasMoreVideoHistory)

            viewModel.loadMoreVideoHistory()
            runCurrent()

            assertEquals(25, viewModel.uiState.value.visibleVideoHistory.size)
            assertFalse(viewModel.uiState.value.hasMoreVideoHistory)

            viewModel.refresh()
            runCurrent()

            assertEquals(10, viewModel.uiState.value.visibleVideoHistory.size)
            assertTrue(viewModel.uiState.value.hasMoreVideoHistory)
        }

    @Test
    fun homeDoesNotFetchOffscreenRails() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            runCurrent()
            assertEquals(0, client.totalCalls)
            viewModel.loadRail(HomeCategoryKind.Artists)
            viewModel.loadRail(HomeCategoryKind.Artists)
            runCurrent()
            assertEquals(1, client.totalCalls)
            assertEquals(5, viewModel.uiState.value.artists.size)
            viewModel.loadMoreRail(HomeCategoryKind.Artists)
            runCurrent()
            assertEquals(10, viewModel.uiState.value.artists.size)
            assertEquals(1, client.totalCalls)
        }

    @Test
    fun albumsAppendWithoutReplacingExistingItemsAndRetrySameOffset() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.Albums)
            runCurrent()
            val firstPage = viewModel.uiState.value.recentAlbums
            client.failAlbums = true
            viewModel.loadMoreRail(HomeCategoryKind.Albums)
            runCurrent()
            assertEquals(firstPage, viewModel.uiState.value.recentAlbums)
            assertEquals("Offline", viewModel.uiState.value.rail(HomeCategoryKind.Albums).error)
            client.failAlbums = false
            viewModel.loadMoreRail(HomeCategoryKind.Albums)
            runCurrent()
            assertEquals(firstPage, viewModel.uiState.value.recentAlbums.take(5))
            assertEquals(listOf(0, 5, 5), client.albumOffsets)
            viewModel.loadMoreRail(HomeCategoryKind.Albums)
            runCurrent()
            assertEquals(12, viewModel.uiState.value.recentAlbums.size)
            assertFalse(viewModel.uiState.value.rail(HomeCategoryKind.Albums).hasMore)
            viewModel.loadMoreRail(HomeCategoryKind.Albums)
            runCurrent()
            assertEquals(listOf(0, 5, 5, 10), client.albumOffsets)
        }

    @Test
    fun cancelledRefreshCannotPublishStaleRailResults() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val pending = CompletableDeferred<NetworkResult<List<AlbumDto>>>()
            client.pendingAlbums = pending
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.Albums)
            runCurrent()
            viewModel.refresh()
            client.pendingAlbums = null
            viewModel.loadRail(HomeCategoryKind.Albums)
            runCurrent()
            pending.complete(NetworkResult.Success(listOf(AlbumDto("stale", "Stale"))))
            runCurrent()
            assertEquals((0 until 5).map { "album-$it" }, viewModel.uiState.value.recentAlbums.map { it.id })
        }

    @Test
    fun favoritesGrowAcrossAlbumsAndTracksWithoutRefetching() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.Favorites)
            runCurrent()
            assertEquals(3, viewModel.uiState.value.favorites.albums.size)
            assertEquals(2, viewModel.uiState.value.favorites.tracks.size)
            viewModel.loadMoreRail(HomeCategoryKind.Favorites)
            runCurrent()
            assertEquals(7, viewModel.uiState.value.favorites.tracks.size)
            viewModel.loadMoreRail(HomeCategoryKind.Favorites)
            runCurrent()
            assertEquals(9, viewModel.uiState.value.favorites.tracks.size)
            assertFalse(viewModel.uiState.value.rail(HomeCategoryKind.Favorites).hasMore)
            assertEquals(1, client.totalCalls)
        }

    @Test
    fun playlistArtworkIsFetchedOnlyForExposedPage() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.Playlists)
            runCurrent()
            assertEquals(5, viewModel.uiState.value.playlists.size)
            assertEquals(5, client.detailIds.size)
            viewModel.loadMoreRail(HomeCategoryKind.Playlists)
            runCurrent()
            assertEquals(10, viewModel.uiState.value.playlists.size)
            assertEquals(10, client.detailIds.size)
            assertEquals(10, client.detailIds.distinct().size)
        }

    @Test
    fun focusRestorationUsesAppendedItemsAndStableSectionSlots() {
        val albums = (0 until 10).map { AlbumSummary(id = "album-$it", title = "Album $it", artist = "Artist", coverArtId = null) }
        val state =
            HomeUiState(
                recentlyAddedAlbums = albums,
                rails = mapOf(HomeCategoryKind.RecentlyAdded to HomeRailUiState(isLoaded = true, hasMore = true)),
            )
        val appendedItem = state.focusLocation(BrowseFocusTarget(BrowseFocusTargetKind.Album, "album-8"))
        assertEquals(8, appendedItem?.rowItemIndex)
        assertEquals(8, appendedItem?.sectionRowIndex)
        val showAll = state.focusLocation(BrowseFocusTarget(BrowseFocusTargetKind.HomeCategory, HomeCategoryKind.RecentlyAdded.name))
        assertEquals(11, showAll?.rowItemIndex)
        assertEquals(8, showAll?.sectionRowIndex)
        val showAllAlbumsAlias = state.focusLocation(BrowseFocusTarget(BrowseFocusTargetKind.HomeCategory, HomeCategoryKind.Albums.name))
        assertEquals(11, showAllAlbumsAlias?.rowItemIndex)
        assertEquals(8, showAllAlbumsAlias?.sectionRowIndex)
        assertEquals(
            0,
            HomeUiState().focusLocation(
                BrowseFocusTarget(BrowseFocusTargetKind.HomeCategory, HomeCategoryKind.Playlists.name),
            )?.rowItemIndex,
        )
        assertEquals(
            14,
            HomeUiState().focusLocation(
                BrowseFocusTarget(BrowseFocusTargetKind.HomeCategory, HomeCategoryKind.Playlists.name),
            )?.sectionRowIndex,
        )
    }

    @Test
    fun focusRestorationRespectsCustomSectionOrder() {
        val recentAlbums = listOf(AlbumSummary(id = "recent-1", title = "Recent 1", artist = "Artist", coverArtId = null))
        val addedAlbums = listOf(AlbumSummary(id = "added-1", title = "Added 1", artist = "Artist", coverArtId = null))
        val customOrder =
            listOf(
                HomeSectionId.RecentlyPlayed,
                HomeSectionId.QuickActions,
                HomeSectionId.RecentlyAdded,
                HomeSectionId.RecentlyPlayedVideos,
                HomeSectionId.Favorites,
                HomeSectionId.Artists,
                HomeSectionId.Playlists,
            )
        val state =
            HomeUiState(
                recentlyPlayedAlbums = recentAlbums,
                recentlyAddedAlbums = addedAlbums,
            )

        // Hero (0), RecentlyPlayed: heading(1), row(2), status(3)
        val recentLocation = state.focusLocation(BrowseFocusTarget(BrowseFocusTargetKind.Album, "recent-1"), customOrder)
        assertEquals(HomeCategoryKind.RecentlyPlayed, recentLocation?.category)
        assertEquals(2, recentLocation?.sectionRowIndex)
        assertEquals(0, recentLocation?.rowItemIndex)

        // QuickActions: heading(4), row(5); RecentlyAdded: heading(6), row(7), status(8)
        val addedLocation = state.focusLocation(BrowseFocusTarget(BrowseFocusTargetKind.Album, "added-1"), customOrder)
        assertEquals(HomeCategoryKind.RecentlyAdded, addedLocation?.category)
        assertEquals(7, addedLocation?.sectionRowIndex)
        assertEquals(0, addedLocation?.rowItemIndex)

        // With videoHistory empty, RecentlyPlayedVideos adds 0 items, so Favorites row is at 9 + 1 = 10
        val favoritesLocation =
            state.focusLocation(
                BrowseFocusTarget(BrowseFocusTargetKind.HomeCategory, HomeCategoryKind.Favorites.name),
                customOrder,
            )
        assertEquals(10, favoritesLocation?.sectionRowIndex)

        // With videoHistory populated, RecentlyPlayedVideos adds 2 items, shifting Favorites row to 12
        val videoState =
            state.copy(
                videoHistory =
                    listOf(
                        VideoHistoryEntry(
                            trackId = "t1",
                            provider = "youtube",
                            videoId = "v1234567890",
                            title = "Video",
                            publisher = "Pub",
                            thumbnailUrl = null,
                            durationMs = 1000L,
                            viewCount = 10L,
                            mappingUpdatedAt = "2026-09-01T00:00:00Z",
                            lastPlayedAt = "2026-09-01T00:00:00Z",
                        ),
                    ),
            )
        val shiftedFavorites =
            videoState.focusLocation(
                BrowseFocusTarget(BrowseFocusTargetKind.HomeCategory, HomeCategoryKind.Favorites.name),
                customOrder,
            )
        assertEquals(12, shiftedFavorites?.sectionRowIndex)
    }

    @Test
    fun recentlyPlayedAlbumsAppendAndLoadMore() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.RecentlyPlayed)
            runCurrent()

            assertTrue(viewModel.uiState.value.rail(HomeCategoryKind.RecentlyPlayed).isLoaded)
            assertEquals(5, viewModel.uiState.value.recentlyPlayedAlbums.size)
            assertTrue(viewModel.uiState.value.rail(HomeCategoryKind.RecentlyPlayed).hasMore)

            viewModel.loadMoreRail(HomeCategoryKind.RecentlyPlayed)
            runCurrent()

            assertEquals(8, viewModel.uiState.value.recentlyPlayedAlbums.size)
            assertFalse(viewModel.uiState.value.rail(HomeCategoryKind.RecentlyPlayed).hasMore)
        }

    @Test
    fun recentlyAddedAlbumsAppendAndLoadMore() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.RecentlyAdded)
            runCurrent()

            assertTrue(viewModel.uiState.value.rail(HomeCategoryKind.RecentlyAdded).isLoaded)
            assertEquals(5, viewModel.uiState.value.recentlyAddedAlbums.size)
            assertTrue(viewModel.uiState.value.rail(HomeCategoryKind.RecentlyAdded).hasMore)

            viewModel.loadMoreRail(HomeCategoryKind.RecentlyAdded)
            runCurrent()

            assertEquals(10, viewModel.uiState.value.recentlyAddedAlbums.size)
        }

    @Test
    fun refreshResetsPaginationAndDefersReloadUntilVisible() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            viewModel.loadRail(HomeCategoryKind.Albums)
            runCurrent()
            viewModel.refresh()
            runCurrent()
            assertTrue(viewModel.uiState.value.recentAlbums.isEmpty())
            assertEquals(listOf(0), client.albumOffsets)
            viewModel.loadRail(HomeCategoryKind.Albums)
            runCurrent()
            assertEquals(listOf(0, 0), client.albumOffsets)
        }

    @Test
    fun shuffleLibrary_loadsTracksAndInvokesCallback() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            var loadedTracks = emptyList<com.tuneflow.core.network.TrackSummary>()

            viewModel.shuffleLibrary { tracks ->
                loadedTracks = tracks
            }
            assertTrue(viewModel.uiState.value.isShufflingLibrary)

            runCurrent()

            assertFalse(viewModel.uiState.value.isShufflingLibrary)
            assertEquals(10, loadedTracks.size)
            assertEquals("Random Song 0", loadedTracks.first().title)
        }

    @Test
    fun shuffleLibrary_handlesError() =
        runTest(dispatcher) {
            val client = PagedHomeClient().apply { failRandomSongs = true }
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            var callbackInvoked = false

            viewModel.shuffleLibrary {
                callbackInvoked = true
            }
            runCurrent()

            assertFalse(viewModel.uiState.value.isShufflingLibrary)
            assertFalse(callbackInvoked)
            assertEquals("Network error", viewModel.uiState.value.shuffleError)

            viewModel.clearShuffleError()
            assertEquals(null, viewModel.uiState.value.shuffleError)
        }

    @Test
    fun shuffleLibrary_handlesEmptyLibrary() =
        runTest(dispatcher) {
            val client = PagedHomeClient().apply { emptyRandomSongs = true }
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            var callbackInvoked = false

            viewModel.shuffleLibrary {
                callbackInvoked = true
            }
            runCurrent()

            assertFalse(viewModel.uiState.value.isShufflingLibrary)
            assertFalse(callbackInvoked)
            assertEquals("No songs found in library.", viewModel.uiState.value.shuffleError)
        }

    @Test
    fun shuffleLibrary_ignoresConcurrentRequests() =
        runTest(dispatcher) {
            val client = PagedHomeClient()
            val viewModel = HomeViewModel(browseRepository(client), SlowPreferredVideoStore())
            var callCount = 0

            viewModel.shuffleLibrary { callCount++ }
            viewModel.shuffleLibrary { callCount++ }
            runCurrent()

            assertEquals(1, callCount)
        }

    private fun browseRepository(client: NavidromeClient): BrowseRepository {
        val session = SessionData("https://demo", "user", "token", "salt")
        return BrowseRepository(
            sessionProvider = SessionProvider { session },
            clientProvider = NavidromeClientProvider { client },
        )
    }
}

private class PagedHomeClient : NavidromeClient(SessionData("https://demo", "user", "token", "salt")) {
    var totalCalls = 0
    var failAlbums = false
    var failRandomSongs = false
    var emptyRandomSongs = false
    var pendingAlbums: CompletableDeferred<NetworkResult<List<AlbumDto>>>? = null
    val albumOffsets = mutableListOf<Int>()
    val detailIds = mutableListOf<String>()

    override suspend fun getRandomSongs(size: Int): NetworkResult<List<SongDto>> {
        totalCalls++
        return when {
            failRandomSongs -> NetworkResult.Error("Network error")
            emptyRandomSongs -> NetworkResult.Success(emptyList())
            else -> NetworkResult.Success((0 until minOf(size, 10)).map { SongDto("rand-$it", "Random Song $it") })
        }
    }

    override suspend fun getRecentlyAddedAlbums(
        size: Int,
        offset: Int,
    ): NetworkResult<List<AlbumDto>> = getAlbums(size, offset)

    override suspend fun getRecentlyPlayedAlbums(
        size: Int,
        offset: Int,
    ): NetworkResult<List<AlbumDto>> {
        totalCalls++
        return NetworkResult.Success((offset until minOf(offset + size, 8)).map { AlbumDto("recent-$it", "Recent $it") })
    }

    override suspend fun getAlbums(
        size: Int,
        offset: Int,
    ): NetworkResult<List<AlbumDto>> {
        totalCalls++
        albumOffsets.add(offset)
        val pending = pendingAlbums
        return when {
            pending != null -> withContext(NonCancellable) { pending.await() }
            failAlbums -> NetworkResult.Error("Offline")
            else -> NetworkResult.Success((offset until minOf(offset + size, 12)).map { AlbumDto("album-$it", "Album $it") })
        }
    }

    override suspend fun getArtists(): NetworkResult<List<ArtistDto>> {
        totalCalls++
        return NetworkResult.Success((0 until 12).map { ArtistDto("artist-$it", "Artist $it") })
    }

    override suspend fun getStarred2(): NetworkResult<Starred2Dto> {
        totalCalls++
        return NetworkResult.Success(
            Starred2Dto(
                album = (0 until 3).map { AlbumDto("album-$it", "Album $it") },
                song = (0 until 9).map { SongDto("track-$it", "Track $it") },
            ),
        )
    }

    override suspend fun getPlaylists(): NetworkResult<List<PlaylistDto>> {
        totalCalls++
        return NetworkResult.Success((0 until 12).map { PlaylistDto("playlist-$it", "Playlist $it") })
    }

    override suspend fun getPlaylist(playlistId: String): NetworkResult<PlaylistDetailDto> {
        totalCalls++
        detailIds.add(playlistId)
        return NetworkResult.Success(PlaylistDetailDto(playlistId, playlistId))
    }
}

private class SlowPreferredVideoStore : PreferredVideoStore {
    override val history: StateFlow<List<VideoHistoryEntry>> = MutableStateFlow(emptyList())

    override suspend fun lookup(track: PreferredVideoTrack) = PreferredVideoLookupResult.Missing

    override suspend fun savePreferredVideo(
        track: PreferredVideoTrack,
        candidate: VideoCandidate,
    ) = true

    override suspend fun markPlayed(trackId: String) = true

    override suspend fun deletePreferredVideo(trackId: String) = true

    override suspend fun refreshHistory(limit: Int): Boolean {
        delay(10_000L)
        return false
    }
}

private class PopulatedPreferredVideoStore(
    entries: List<VideoHistoryEntry>,
) : PreferredVideoStore {
    override val history: StateFlow<List<VideoHistoryEntry>> = MutableStateFlow(entries)

    override suspend fun lookup(track: PreferredVideoTrack) = PreferredVideoLookupResult.Missing

    override suspend fun savePreferredVideo(
        track: PreferredVideoTrack,
        candidate: VideoCandidate,
    ) = true

    override suspend fun markPlayed(trackId: String) = true

    override suspend fun deletePreferredVideo(trackId: String) = true

    override suspend fun refreshHistory(limit: Int) = true
}
