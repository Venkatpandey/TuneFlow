package com.tuneflow.tv

import com.tuneflow.feature.browse.BrowseFocusTarget
import com.tuneflow.feature.browse.BrowseFocusTargetKind
import com.tuneflow.feature.browse.HomeCategoryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TuneFlowShellStateTransitionsTest {
    @Test
    fun shellMotion_usesDepthAndNowPlayingHierarchy() {
        val home = ShellContentTransitionState(ShellDestination.Home, depth = 1)
        val album = ShellContentTransitionState(ShellDestination.Album("album-1"), depth = 2)
        val nowPlaying = ShellContentTransitionState(ShellDestination.NowPlaying, depth = 3)

        assertEquals(ShellMotionDirection.Forward, resolveShellMotionDirection(home, album))
        assertEquals(ShellMotionDirection.Back, resolveShellMotionDirection(album, home))
        assertEquals(ShellMotionDirection.OpenNowPlaying, resolveShellMotionDirection(album, nowPlaying))
        assertEquals(ShellMotionDirection.CloseNowPlaying, resolveShellMotionDirection(nowPlaying, album))
        assertEquals(
            ShellMotionDirection.Fade,
            resolveShellMotionDirection(home, ShellContentTransitionState(ShellDestination.Search, depth = 1)),
        )
    }

    @Test
    fun searchArtistAlbum_backPopsOneLayerAtATime() {
        val albumState =
            TuneFlowShellState()
                .openSection(NavSection.Search)
                .openArtist("artist-1")
                .openAlbum("album-1")

        assertEquals(ShellDestination.Album("album-1"), albumState.currentDestination)
        assertEquals(ShellBackAction.PopDestination, resolveShellBackAction(albumState))

        val artistState = albumState.popDestination()
        assertEquals(ShellDestination.Artist("artist-1"), artistState.currentDestination)
        assertEquals(BrowseFocusTarget(BrowseFocusTargetKind.Album, "album-1"), artistState.pendingFocusRestore)

        val searchState = artistState.popDestination()
        assertEquals(ShellDestination.Search, searchState.currentDestination)
        assertEquals(BrowseFocusTarget(BrowseFocusTargetKind.Artist, "artist-1"), searchState.pendingFocusRestore)
    }

    @Test
    fun nowPlaying_backReturnsToExactUnderlyingDetail() {
        val artistState =
            TuneFlowShellState()
                .openSection(NavSection.Search)
                .openArtist("artist-1")

        val nowPlayingState = artistState.openNowPlaying()
        val returnedState = nowPlayingState.popDestination()

        assertEquals(ShellDestination.Artist("artist-1"), returnedState.currentDestination)
        assertEquals(artistState.backStack, returnedState.backStack)
    }

    @Test
    fun nowPlayingTransportFocusCanBeRequestedWhenAlreadyOpen() {
        val state = TuneFlowShellState().openNowPlaying().enableNowPlayingTransportFocus()

        assertTrue(state.showNowPlaying)
        assertTrue(state.autoFocusNowPlayingTransport)
    }

    @Test
    fun playlistOpenedFromHomeCategory_returnsToCategory() {
        val playlistState =
            TuneFlowShellState()
                .openHomeCategory(HomeCategoryKind.Playlists)
                .openPlaylist("playlist-42")

        assertEquals(ShellDestination.Playlists, playlistState.currentDestination)
        assertEquals(NavSection.Playlists, playlistState.currentSection)

        val categoryState = playlistState.popDestination()
        assertEquals(ShellDestination.HomeCategory(HomeCategoryKind.Playlists), categoryState.currentDestination)
        assertEquals(BrowseFocusTarget(BrowseFocusTargetKind.Playlist, "playlist-42"), categoryState.pendingFocusRestore)
    }

    @Test
    fun homeCategory_backRestoresItsShowAllAction() {
        val categoryState = TuneFlowShellState().openHomeCategory(HomeCategoryKind.Albums)

        val homeState = categoryState.popDestination()

        assertEquals(ShellDestination.Home, homeState.currentDestination)
        assertEquals(
            BrowseFocusTarget(BrowseFocusTargetKind.HomeCategory, HomeCategoryKind.Albums.name),
            homeState.pendingFocusRestore,
        )
    }

    @Test
    fun videoHistoryOpensFromHomeAndBackReturnsHome() {
        val historyState = TuneFlowShellState().openVideoHistory()

        assertEquals(ShellDestination.VideoHistory, historyState.currentDestination)
        assertEquals(NavSection.Home, historyState.currentSection)
        assertEquals(ShellDestination.Home, historyState.popDestination().currentDestination)
    }

    @Test
    fun settingsOpensFromHomeAndBackReturnsHome() {
        val settingsState = TuneFlowShellState().openSettings()

        assertEquals(ShellDestination.Settings, settingsState.currentDestination)
        assertEquals(NavSection.Home, settingsState.currentSection)
        assertEquals(ShellDestination.Home, settingsState.popDestination().currentDestination)
    }

    @Test
    fun settingsOpensOverAlbumsAndPreservesUnderlyingSection() {
        val settingsState = TuneFlowShellState().openSection(NavSection.Albums).openSettings()

        assertEquals(ShellDestination.Settings, settingsState.currentDestination)
        assertEquals(NavSection.Albums, settingsState.currentSection)
        assertEquals(ShellDestination.Albums, settingsState.popDestination().currentDestination)
    }

    @Test
    fun settingsOpenIsIdempotent() {
        val state = TuneFlowShellState().openSettings()

        assertEquals(state, state.openSettings())
        assertEquals(2, state.backStack.size)
    }

    @Test
    fun settingsStackEntryRoundTrips() {
        val entry = ShellStackEntry(ShellDestination.Settings)

        assertEquals(entry, ShellStackEntry.decode(entry.encode()))
    }

    @Test
    fun topLevelSection_backGoesHome_thenRequestsExit() {
        val albumsState = TuneFlowShellState().openSection(NavSection.Albums)

        assertEquals(ShellBackAction.GoHome, resolveShellBackAction(albumsState))

        val homeState = albumsState.goHome()
        assertEquals(ShellDestination.Home, homeState.currentDestination)
        assertEquals(ShellBackAction.RequestExit, resolveShellBackAction(homeState))
    }

    @Test
    fun topLevelSelection_resetsNestedStack() {
        val nestedState =
            TuneFlowShellState()
                .openSection(NavSection.Search)
                .openArtist("artist-1")
                .openAlbum("album-1")

        val playlistsState = nestedState.openSection(NavSection.Playlists)

        assertEquals(listOf(ShellStackEntry(ShellDestination.Playlists)), playlistsState.backStack)
        assertNull(playlistsState.pendingFocusRestore)
    }

    @Test
    fun stackEntryEncoding_roundTripsIdsAndFocus() {
        val entry =
            ShellStackEntry(
                destination = ShellDestination.Album("album:1 / favorite"),
                returnFocus = BrowseFocusTarget(BrowseFocusTargetKind.Album, "album:1 / favorite"),
            )

        assertEquals(entry, ShellStackEntry.decode(entry.encode()))
    }
}
