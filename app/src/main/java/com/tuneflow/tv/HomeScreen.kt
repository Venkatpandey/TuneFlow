@file:Suppress("TooManyFunctions")

package com.tuneflow.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tuneflow.core.design.ArtworkPlaceholder
import com.tuneflow.core.design.InitialFocusEffect
import com.tuneflow.core.design.TuneFlowActionSurface
import com.tuneflow.core.design.TuneFlowArtwork
import com.tuneflow.core.design.TuneFlowFocusableCard
import com.tuneflow.core.design.TuneFlowShapes
import com.tuneflow.core.network.AlbumSummary
import com.tuneflow.core.network.ArtistSummary
import com.tuneflow.core.network.FavoritesBundle
import com.tuneflow.core.network.HomeSectionId
import com.tuneflow.core.network.HomeSectionOrder
import com.tuneflow.core.network.PlaylistSummary
import com.tuneflow.core.network.TrackFavoriteState
import com.tuneflow.core.network.TrackFavoriteStore
import com.tuneflow.core.network.TrackSummary
import com.tuneflow.core.player.PlaybackQueue
import com.tuneflow.feature.browse.BrowseFocusTarget
import com.tuneflow.feature.browse.BrowseFocusTargetKind
import com.tuneflow.feature.browse.HomeCategoryKind
import com.tuneflow.feature.video.VideoHistoryEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import android.view.KeyEvent as AndroidKeyEvent

@Composable
@Suppress("CyclomaticComplexMethod")
fun HomeScreen(
    viewModel: HomeViewModel,
    favoriteStore: TrackFavoriteStore,
    playbackQueue: PlaybackQueue,
    focusRestoreTarget: BrowseFocusTarget? = null,
    onFocusRestoreConsumed: () -> Unit = {},
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenHomeCategory: (HomeCategoryKind) -> Unit,
    onOpenAlbums: () -> Unit,
    onOpenPlaylists: (String?) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenVideoHistory: () -> Unit,
    onPlayVideo: (VideoHistoryEntry) -> Unit,
    onPlayTracks: (List<TrackSummary>, Int) -> Unit,
    onShuffleLibrary: () -> Unit = {},
    preferredVideoServiceUrl: String,
    onPreferredVideoServiceUrlChanged: (String) -> Unit,
    sectionOrder: List<HomeSectionId> = HomeSectionOrder.defaultOrder,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteStates by favoriteStore.states.collectAsStateWithLifecycle()
    val orderedSections = remember(sectionOrder) { HomeSectionOrder.normalize(sectionOrder) }
    val homeListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val videoHistoryRowState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val favoritesRowState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val recentlyPlayedRowState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val recentlyAddedRowState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val artistsRowState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val albumsRowState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val playlistsRowState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val initialFocusRequester = remember { FocusRequester() }
    val restoredItemFocusRequester = remember { FocusRequester() }
    var showPreferredVideoServiceDialog by rememberSaveable { mutableStateOf(false) }
    val visibleFavorites =
        state.favorites.copy(
            tracks =
                state.favorites.tracks.filter { track ->
                    val favoriteState = favoriteStates[track.id] ?: TrackFavoriteState(isFavorite = false)
                    favoriteState.isFavorite || favoriteState.isPending
                },
        )

    InitialFocusEffect(
        focusRequester = initialFocusRequester,
        targetAvailable = true,
        restorationPending = focusRestoreTarget != null,
    )

    LaunchedEffect(homeListState, viewModel, state.rails) {
        snapshotFlow { homeListState.layoutInfo.visibleItemsInfo.map { it.key } }
            .distinctUntilChanged()
            .collect { keys ->
                HomeCategoryKind.entries.forEach { category ->
                    val rowKey =
                        when (category) {
                            HomeCategoryKind.RecentlyPlayed -> "recently-played-row"
                            HomeCategoryKind.RecentlyAdded -> "recently-added-row"
                            else -> "${category.name.lowercase()}-row"
                        }
                    if (rowKey in keys) viewModel.loadRail(category)
                }
            }
    }

    LaunchedEffect(focusRestoreTarget, state, orderedSections) {
        val target = focusRestoreTarget ?: return@LaunchedEffect
        val location = state.copy(favorites = visibleFavorites).focusLocation(target, orderedSections)
        if (location == null) {
            val categories =
                when (target.kind) {
                    BrowseFocusTargetKind.Album ->
                        listOf(
                            HomeCategoryKind.Favorites,
                            HomeCategoryKind.RecentlyPlayed,
                            HomeCategoryKind.RecentlyAdded,
                            HomeCategoryKind.Albums,
                        )
                    BrowseFocusTargetKind.Artist -> listOf(HomeCategoryKind.Artists)
                    BrowseFocusTargetKind.Playlist -> listOf(HomeCategoryKind.Playlists)
                    BrowseFocusTargetKind.HomeCategory -> emptyList()
                }
            val pending = categories.filter { !state.rail(it).isLoaded && state.rail(it).error == null }
            pending.forEach(viewModel::loadRail)
            if (pending.isNotEmpty()) return@LaunchedEffect
            runCatching { initialFocusRequester.requestFocus() }
            onFocusRestoreConsumed()
            return@LaunchedEffect
        }
        homeListState.scrollToItem(location.sectionRowIndex)
        val rowState =
            when (location.category) {
                HomeCategoryKind.Favorites -> favoritesRowState
                HomeCategoryKind.RecentlyPlayed -> recentlyPlayedRowState
                HomeCategoryKind.RecentlyAdded -> recentlyAddedRowState
                HomeCategoryKind.Artists -> artistsRowState
                HomeCategoryKind.Albums -> albumsRowState
                HomeCategoryKind.Playlists -> playlistsRowState
            }
        rowState.scrollToItem(location.rowItemIndex)
        withFrameNanos { }
        runCatching { restoredItemFocusRequester.requestFocus() }
        onFocusRestoreConsumed()
    }

    LaunchedEffect(state.shuffleError) {
        if (state.shuffleError != null) {
            delay(4000L)
            viewModel.clearShuffleError()
        }
    }

    LazyColumn(
        state = homeListState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "hero") {
            HomeHero(
                playbackQueue = playbackQueue,
                onPrimaryAction = if (playbackQueue.items.isNotEmpty()) onOpenNowPlaying else onOpenSearch,
                onSecondaryAction = onOpenAlbums,
                onShuffleLibrary = onShuffleLibrary,
                isShuffling = state.isShufflingLibrary,
                primaryActionModifier = Modifier.focusRequester(initialFocusRequester),
            )
        }

        if (state.shuffleError != null) {
            item(key = "shuffle-error") {
                FavoriteFeedbackBanner(
                    message = state.shuffleError,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }

        val visibleSections =
            orderedSections.filter { section ->
                section != HomeSectionId.RecentlyPlayedVideos || state.videoHistory.isNotEmpty()
            }
        val bottomSection = visibleSections.lastOrNull()
        visibleSections.forEach { section ->
            val isBottomSection = section == bottomSection
            when (section) {
                HomeSectionId.RecentlyPlayedVideos ->
                    homeVideoHistorySection(
                        state = state,
                        rowState = videoHistoryRowState,
                        isBottomSection = isBottomSection,
                        onOpenVideoHistory = onOpenVideoHistory,
                        onPlayVideo = onPlayVideo,
                        onLoadMore = viewModel::loadMoreVideoHistory,
                    )
                HomeSectionId.Favorites ->
                    homeFavoritesSection(
                        state = state,
                        visibleFavorites = visibleFavorites,
                        rowState = favoritesRowState,
                        focusRestoreTarget = focusRestoreTarget,
                        restoredItemFocusRequester = restoredItemFocusRequester,
                        isBottomSection = isBottomSection,
                        onOpenAlbum = onOpenAlbum,
                        onPlayTrack = { track -> onPlayTracks(listOf(track), 0) },
                        onOpenHomeCategory = onOpenHomeCategory,
                        onLoadMore = { viewModel.loadMoreRail(HomeCategoryKind.Favorites) },
                    )
                HomeSectionId.RecentlyPlayed ->
                    homeRecentlyPlayedSection(
                        state = state,
                        rowState = recentlyPlayedRowState,
                        focusRestoreTarget = focusRestoreTarget,
                        restoredItemFocusRequester = restoredItemFocusRequester,
                        isBottomSection = isBottomSection,
                        onOpenAlbum = onOpenAlbum,
                        onOpenHomeCategory = onOpenHomeCategory,
                        onLoadMore = { viewModel.loadMoreRail(HomeCategoryKind.RecentlyPlayed) },
                    )
                HomeSectionId.RecentlyAdded ->
                    homeRecentlyAddedSection(
                        state = state,
                        rowState = recentlyAddedRowState,
                        focusRestoreTarget = focusRestoreTarget,
                        restoredItemFocusRequester = restoredItemFocusRequester,
                        isBottomSection = isBottomSection,
                        onOpenAlbum = onOpenAlbum,
                        onOpenHomeCategory = onOpenHomeCategory,
                        onLoadMore = { category -> viewModel.loadMoreRail(category) },
                    )
                HomeSectionId.Artists ->
                    homeArtistsSection(
                        state = state,
                        rowState = artistsRowState,
                        focusRestoreTarget = focusRestoreTarget,
                        restoredItemFocusRequester = restoredItemFocusRequester,
                        isBottomSection = isBottomSection,
                        onOpenArtist = onOpenArtist,
                        onOpenHomeCategory = onOpenHomeCategory,
                        onLoadMore = { viewModel.loadMoreRail(HomeCategoryKind.Artists) },
                    )
                HomeSectionId.Playlists ->
                    homePlaylistsSection(
                        state = state,
                        rowState = playlistsRowState,
                        focusRestoreTarget = focusRestoreTarget,
                        restoredItemFocusRequester = restoredItemFocusRequester,
                        isBottomSection = isBottomSection,
                        onOpenPlaylists = onOpenPlaylists,
                        onOpenHomeCategory = onOpenHomeCategory,
                        onLoadMore = { viewModel.loadMoreRail(HomeCategoryKind.Playlists) },
                    )
                HomeSectionId.QuickActions ->
                    homeQuickActionsSection(
                        preferredVideoServiceUrl = preferredVideoServiceUrl,
                        isBottomSection = isBottomSection,
                        onOpenSearch = onOpenSearch,
                        onOpenAlbums = onOpenAlbums,
                        onOpenPlaylists = onOpenPlaylists,
                        onOpenVideoServiceDialog = { showPreferredVideoServiceDialog = true },
                    )
            }
        }
    }

    if (showPreferredVideoServiceDialog) {
        PreferredVideoServiceDialog(
            currentUrl = preferredVideoServiceUrl,
            onSave = onPreferredVideoServiceUrlChanged,
            onDismiss = { showPreferredVideoServiceDialog = false },
        )
    }
}

private fun LazyListScope.homeVideoHistorySection(
    state: HomeUiState,
    rowState: LazyListState,
    isBottomSection: Boolean,
    onOpenVideoHistory: () -> Unit,
    onPlayVideo: (VideoHistoryEntry) -> Unit,
    onLoadMore: () -> Unit,
) {
    item(key = "video-history-heading") { SectionHeading("Recently played videos") }
    item(key = "video-history-row") {
        HomeContentRow(
            items = state.visibleVideoHistory,
            listState = rowState,
            key = { _, video -> "video:${video.videoId}" },
            onShowAll = onOpenVideoHistory,
            hasMore = state.hasMoreVideoHistory,
            onLoadMore = onLoadMore,
            modifier = Modifier.homeBottomBoundaryItem(isBottomSection),
        ) { video ->
            HomeVideoCard(video = video, onClick = { onPlayVideo(video) })
        }
    }
}

private fun LazyListScope.homeFavoritesSection(
    state: HomeUiState,
    visibleFavorites: FavoritesBundle,
    rowState: LazyListState,
    focusRestoreTarget: BrowseFocusTarget?,
    restoredItemFocusRequester: FocusRequester,
    isBottomSection: Boolean,
    onOpenAlbum: (String) -> Unit,
    onPlayTrack: (TrackSummary) -> Unit,
    onOpenHomeCategory: (HomeCategoryKind) -> Unit,
    onLoadMore: () -> Unit,
) {
    item(key = "favorites-heading") { SectionHeading("Favorites") }
    item(key = "favorites-row") {
        FavoriteRail(
            favorites = visibleFavorites,
            listState = rowState,
            focusRestoreTarget = focusRestoreTarget,
            restoredItemFocusRequester = restoredItemFocusRequester,
            onOpenAlbum = onOpenAlbum,
            onPlayTrack = onPlayTrack,
            onShowAll = { onOpenHomeCategory(HomeCategoryKind.Favorites) },
            hasMore = state.rail(HomeCategoryKind.Favorites).hasMore,
            isLoading = state.rail(HomeCategoryKind.Favorites).isLoading,
            onLoadMore = onLoadMore,
            showAllModifier =
                showAllFocusModifier(
                    target = focusRestoreTarget,
                    category = HomeCategoryKind.Favorites,
                    focusRequester = restoredItemFocusRequester,
                ),
            modifier = Modifier.homeBottomBoundaryItem(isBottomSection),
        )
    }
    item(key = "favorites-status") {
        HomeRailFeedback(
            rail = state.rail(HomeCategoryKind.Favorites),
            isEmpty = visibleFavorites.albums.isEmpty() && visibleFavorites.tracks.isEmpty(),
            emptyMessage = "No favorite albums or tracks.",
            onRetry = onLoadMore,
        )
    }
}

private fun LazyListScope.homeRecentlyPlayedSection(
    state: HomeUiState,
    rowState: LazyListState,
    focusRestoreTarget: BrowseFocusTarget?,
    restoredItemFocusRequester: FocusRequester,
    isBottomSection: Boolean,
    onOpenAlbum: (String) -> Unit,
    onOpenHomeCategory: (HomeCategoryKind) -> Unit,
    onLoadMore: () -> Unit,
) {
    item(key = "recently-played-heading") { SectionHeading("Recently Played") }
    item(key = "recently-played-row") {
        HomeContentRow(
            items = state.recentlyPlayedAlbums,
            listState = rowState,
            key = { _, album -> "recent-played-${album.id}" },
            onShowAll = { onOpenHomeCategory(HomeCategoryKind.RecentlyPlayed) },
            hasMore = state.rail(HomeCategoryKind.RecentlyPlayed).hasMore,
            isLoading = state.rail(HomeCategoryKind.RecentlyPlayed).isLoading,
            onLoadMore = onLoadMore,
            showAllModifier =
                showAllFocusModifier(
                    target = focusRestoreTarget,
                    category = HomeCategoryKind.RecentlyPlayed,
                    focusRequester = restoredItemFocusRequester,
                ),
            modifier = Modifier.homeBottomBoundaryItem(isBottomSection),
        ) { album ->
            HomeAlbumCard(
                album = album,
                onClick = { onOpenAlbum(album.id) },
                modifier =
                    itemFocusModifier(
                        target = focusRestoreTarget,
                        kind = BrowseFocusTargetKind.Album,
                        id = album.id,
                        focusRequester = restoredItemFocusRequester,
                    ),
            )
        }
    }
    item(key = "recently-played-status") {
        HomeRailFeedback(
            rail = state.rail(HomeCategoryKind.RecentlyPlayed),
            isEmpty = state.recentlyPlayedAlbums.isEmpty(),
            emptyMessage = "No recently played albums.",
            onRetry = onLoadMore,
        )
    }
}

private fun LazyListScope.homeRecentlyAddedSection(
    state: HomeUiState,
    rowState: LazyListState,
    focusRestoreTarget: BrowseFocusTarget?,
    restoredItemFocusRequester: FocusRequester,
    isBottomSection: Boolean,
    onOpenAlbum: (String) -> Unit,
    onOpenHomeCategory: (HomeCategoryKind) -> Unit,
    onLoadMore: (HomeCategoryKind) -> Unit,
) {
    item(key = "recently-added-heading") { SectionHeading("Recently Added") }
    item(key = "recently-added-row") {
        val albums = state.recentlyAddedAlbums.ifEmpty { state.recentAlbums }
        HomeContentRow(
            items = albums,
            listState = rowState,
            key = { _, album -> "recent-added-${album.id}" },
            onShowAll = { onOpenHomeCategory(HomeCategoryKind.RecentlyAdded) },
            hasMore = state.rail(HomeCategoryKind.RecentlyAdded).hasMore || state.rail(HomeCategoryKind.Albums).hasMore,
            isLoading = state.rail(HomeCategoryKind.RecentlyAdded).isLoading || state.rail(HomeCategoryKind.Albums).isLoading,
            onLoadMore = {
                if (state.rail(HomeCategoryKind.RecentlyAdded).hasMore) {
                    onLoadMore(HomeCategoryKind.RecentlyAdded)
                } else {
                    onLoadMore(HomeCategoryKind.Albums)
                }
            },
            showAllModifier =
                showAllFocusModifier(
                    target = focusRestoreTarget,
                    category = HomeCategoryKind.RecentlyAdded,
                    focusRequester = restoredItemFocusRequester,
                ),
            modifier = Modifier.homeBottomBoundaryItem(isBottomSection),
        ) { album ->
            HomeAlbumCard(
                album = album,
                onClick = { onOpenAlbum(album.id) },
                modifier =
                    itemFocusModifier(
                        target = focusRestoreTarget,
                        kind = BrowseFocusTargetKind.Album,
                        id = album.id,
                        focusRequester = restoredItemFocusRequester,
                    ),
            )
        }
    }
    item(key = "recently-added-status") {
        val albums = state.recentlyAddedAlbums.ifEmpty { state.recentAlbums }
        val railState =
            if (state.rail(HomeCategoryKind.RecentlyAdded).isLoaded) {
                state.rail(HomeCategoryKind.RecentlyAdded)
            } else {
                state.rail(HomeCategoryKind.Albums)
            }
        HomeRailFeedback(
            rail = railState,
            isEmpty = albums.isEmpty(),
            emptyMessage = "No recently added albums.",
        ) {
            if (state.rail(HomeCategoryKind.RecentlyAdded).error != null) {
                onLoadMore(HomeCategoryKind.RecentlyAdded)
            } else {
                onLoadMore(HomeCategoryKind.Albums)
            }
        }
    }
}

private fun LazyListScope.homeArtistsSection(
    state: HomeUiState,
    rowState: LazyListState,
    focusRestoreTarget: BrowseFocusTarget?,
    restoredItemFocusRequester: FocusRequester,
    isBottomSection: Boolean,
    onOpenArtist: (String) -> Unit,
    onOpenHomeCategory: (HomeCategoryKind) -> Unit,
    onLoadMore: () -> Unit,
) {
    item(key = "artists-heading") { SectionHeading("Artists") }
    item(key = "artists-row") {
        HomeContentRow(
            items = state.artists,
            listState = rowState,
            key = { _, artist -> artist.id },
            onShowAll = { onOpenHomeCategory(HomeCategoryKind.Artists) },
            hasMore = state.rail(HomeCategoryKind.Artists).hasMore,
            isLoading = state.rail(HomeCategoryKind.Artists).isLoading,
            onLoadMore = onLoadMore,
            showAllModifier =
                showAllFocusModifier(
                    target = focusRestoreTarget,
                    category = HomeCategoryKind.Artists,
                    focusRequester = restoredItemFocusRequester,
                ),
            modifier = Modifier.homeBottomBoundaryItem(isBottomSection),
        ) { artist ->
            HomeArtistCard(
                artist = artist,
                onClick = { onOpenArtist(artist.id) },
                modifier =
                    itemFocusModifier(
                        target = focusRestoreTarget,
                        kind = BrowseFocusTargetKind.Artist,
                        id = artist.id,
                        focusRequester = restoredItemFocusRequester,
                    ),
            )
        }
    }
    item(key = "artists-status") {
        HomeRailFeedback(
            rail = state.rail(HomeCategoryKind.Artists),
            isEmpty = state.artists.isEmpty(),
            emptyMessage = "No artists found.",
            onRetry = onLoadMore,
        )
    }
}

private fun LazyListScope.homePlaylistsSection(
    state: HomeUiState,
    rowState: LazyListState,
    focusRestoreTarget: BrowseFocusTarget?,
    restoredItemFocusRequester: FocusRequester,
    isBottomSection: Boolean,
    onOpenPlaylists: (String?) -> Unit,
    onOpenHomeCategory: (HomeCategoryKind) -> Unit,
    onLoadMore: () -> Unit,
) {
    item(key = "playlists-heading") { SectionHeading("Playlists") }
    item(key = "playlists-row") {
        HomeContentRow(
            items = state.playlists,
            listState = rowState,
            key = { _, playlist -> playlist.id },
            onShowAll = { onOpenHomeCategory(HomeCategoryKind.Playlists) },
            hasMore = state.rail(HomeCategoryKind.Playlists).hasMore,
            isLoading = state.rail(HomeCategoryKind.Playlists).isLoading,
            onLoadMore = onLoadMore,
            showAllModifier =
                showAllFocusModifier(
                    target = focusRestoreTarget,
                    category = HomeCategoryKind.Playlists,
                    focusRequester = restoredItemFocusRequester,
                ),
            modifier = Modifier.homeBottomBoundaryItem(isBottomSection),
        ) { playlist ->
            HomePlaylistCard(
                playlist = playlist,
                onClick = { onOpenPlaylists(playlist.id) },
                modifier =
                    itemFocusModifier(
                        target = focusRestoreTarget,
                        kind = BrowseFocusTargetKind.Playlist,
                        id = playlist.id,
                        focusRequester = restoredItemFocusRequester,
                    ),
            )
        }
    }
    item(key = "playlists-status") {
        HomeRailFeedback(
            rail = state.rail(HomeCategoryKind.Playlists),
            isEmpty = state.playlists.isEmpty(),
            emptyMessage = "No playlists found.",
            onRetry = onLoadMore,
        )
    }
}

private fun LazyListScope.homeQuickActionsSection(
    preferredVideoServiceUrl: String,
    isBottomSection: Boolean,
    onOpenSearch: () -> Unit,
    onOpenAlbums: () -> Unit,
    onOpenPlaylists: (String?) -> Unit,
    onOpenVideoServiceDialog: () -> Unit,
) {
    item(key = "quick-actions-heading") { SectionHeading("Quick Actions") }
    item(key = "quick-actions-row") {
        LazyRow(
            modifier = Modifier.focusGroup().homeBottomBoundaryItem(isBottomSection),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                ActionCard(
                    title = "Search",
                    onClick = onOpenSearch,
                )
            }
            item {
                ActionCard(
                    title = "Browse Albums",
                    onClick = onOpenAlbums,
                )
            }
            item {
                ActionCard(
                    title = "All Playlists",
                    onClick = { onOpenPlaylists(null) },
                )
            }
            item {
                ActionCard(
                    title = if (preferredVideoServiceUrl.isBlank()) "Video Service: Off" else "Video Service",
                    onClick = onOpenVideoServiceDialog,
                )
            }
        }
    }
}

internal fun HomeUiState.focusLocation(
    target: BrowseFocusTarget,
    sectionOrder: List<HomeSectionId> = HomeSectionOrder.defaultOrder,
): HomeFocusLocation? {
    val sectionsByKind = focusSections().associateBy { it.category }
    var currentIndex = 1 + if (shuffleError != null) 1 else 0
    for (sectionId in HomeSectionOrder.normalize(sectionOrder)) {
        val itemCount =
            when (sectionId) {
                HomeSectionId.RecentlyPlayedVideos -> if (videoHistory.isNotEmpty()) 2 else 0
                HomeSectionId.QuickActions -> 2
                else -> 3
            }
        val category = sectionId.toFocusCategory()
        val focusSection = category?.let(sectionsByKind::get)
        if (focusSection != null && focusSection.matches(target)) {
            return HomeFocusLocation(
                category = focusSection.category,
                sectionRowIndex = currentIndex + 1,
                rowItemIndex = focusSection.focusItemIndex(target),
            )
        }
        currentIndex += itemCount
    }
    return null
}

private fun HomeSectionId.toFocusCategory(): HomeCategoryKind? =
    when (this) {
        HomeSectionId.Favorites -> HomeCategoryKind.Favorites
        HomeSectionId.RecentlyPlayed -> HomeCategoryKind.RecentlyPlayed
        HomeSectionId.RecentlyAdded -> HomeCategoryKind.RecentlyAdded
        HomeSectionId.Artists -> HomeCategoryKind.Artists
        HomeSectionId.Playlists -> HomeCategoryKind.Playlists
        HomeSectionId.RecentlyPlayedVideos,
        HomeSectionId.QuickActions,
        -> null
    }

internal data class HomeFocusLocation(
    val category: HomeCategoryKind,
    val sectionRowIndex: Int,
    val rowItemIndex: Int,
)

private data class HomeFocusSection(
    val category: HomeCategoryKind,
    val itemTargets: List<BrowseFocusTarget>,
    val contentItemCount: Int,
) {
    fun matches(target: BrowseFocusTarget): Boolean = target.matchesHomeCategory(category) || target in itemTargets

    fun focusItemIndex(target: BrowseFocusTarget): Int =
        if (target.matchesHomeCategory(category)) contentItemCount else itemTargets.indexOf(target).coerceAtLeast(0)
}

private fun HomeUiState.focusSections(): List<HomeFocusSection> {
    val addedAlbums = recentlyAddedAlbums.ifEmpty { recentAlbums }
    return listOf(
        HomeFocusSection(
            category = HomeCategoryKind.Favorites,
            itemTargets =
                favorites.albums
                    .map { BrowseFocusTarget(BrowseFocusTargetKind.Album, it.id) },
            contentItemCount =
                favorites.albums.size + favorites.tracks.size + if (rail(HomeCategoryKind.Favorites).hasMore) 1 else 0,
        ),
        HomeFocusSection(
            category = HomeCategoryKind.RecentlyPlayed,
            itemTargets =
                recentlyPlayedAlbums
                    .map { BrowseFocusTarget(BrowseFocusTargetKind.Album, it.id) },
            contentItemCount = recentlyPlayedAlbums.size + if (rail(HomeCategoryKind.RecentlyPlayed).hasMore) 1 else 0,
        ),
        HomeFocusSection(
            category = HomeCategoryKind.RecentlyAdded,
            itemTargets =
                addedAlbums
                    .map { BrowseFocusTarget(BrowseFocusTargetKind.Album, it.id) },
            contentItemCount =
                addedAlbums.size +
                    if (rail(HomeCategoryKind.RecentlyAdded).hasMore || rail(HomeCategoryKind.Albums).hasMore) 1 else 0,
        ),
        HomeFocusSection(
            category = HomeCategoryKind.Artists,
            itemTargets =
                artists
                    .map { BrowseFocusTarget(BrowseFocusTargetKind.Artist, it.id) },
            contentItemCount = artists.size + if (rail(HomeCategoryKind.Artists).hasMore) 1 else 0,
        ),
        HomeFocusSection(
            category = HomeCategoryKind.Playlists,
            itemTargets =
                playlists
                    .map { BrowseFocusTarget(BrowseFocusTargetKind.Playlist, it.id) },
            contentItemCount = playlists.size + if (rail(HomeCategoryKind.Playlists).hasMore) 1 else 0,
        ),
    )
}

private fun BrowseFocusTarget.matchesHomeCategory(category: HomeCategoryKind): Boolean =
    kind == BrowseFocusTargetKind.HomeCategory && (id == category.name || (category == HomeCategoryKind.RecentlyAdded && id == HomeCategoryKind.Albums.name))

private fun showAllFocusModifier(
    target: BrowseFocusTarget?,
    category: HomeCategoryKind,
    focusRequester: FocusRequester,
): Modifier =
    if (target?.matchesHomeCategory(category) == true) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

private fun itemFocusModifier(
    target: BrowseFocusTarget?,
    kind: BrowseFocusTargetKind,
    id: String,
    focusRequester: FocusRequester,
): Modifier =
    if (target?.kind == kind && target.id == id) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

@Composable
private fun <T> HomeContentRow(
    items: List<T>,
    listState: LazyListState,
    key: (Int, T) -> Any,
    onShowAll: () -> Unit,
    hasMore: Boolean = false,
    isLoading: Boolean = false,
    onLoadMore: () -> Unit = {},
    showAllModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    itemContent: @Composable (T) -> Unit,
) {
    val showAllRequester = remember { FocusRequester() }
    var pagingInitiated by remember { mutableStateOf(false) }
    LaunchedEffect(items.size, hasMore, isLoading) {
        if (pagingInitiated && !isLoading) {
            if (!hasMore) {
                withFrameNanos { }
                runCatching { showAllRequester.requestFocus() }
            }
            pagingInitiated = false
        }
    }
    LazyRow(
        state = listState,
        modifier = modifier.heightIn(min = 300.dp).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(items, key = key) { _, item ->
            itemContent(item)
        }
        if (hasMore) {
            item(key = "load-more") {
                ShowAllCard(onClick = {
                    pagingInitiated = true
                    onLoadMore()
                }, label = "Load more")
            }
        }
        item(key = "show-all") {
            ShowAllCard(onClick = onShowAll, modifier = showAllModifier.focusRequester(showAllRequester))
        }
    }
}

@Composable
private fun HomeRailFeedback(
    rail: HomeRailUiState,
    isEmpty: Boolean,
    emptyMessage: String = "No items in this rail.",
    onRetry: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .heightIn(min = 24.dp)
                .semantics {
                    liveRegion = if (rail.error != null) LiveRegionMode.Assertive else LiveRegionMode.Polite
                },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rail.error != null) {
            Text(rail.error, color = MaterialTheme.colorScheme.error)
            HeroActionButton(label = "Retry", onClick = onRetry)
        } else if (rail.isLoading) {
            Text(if (rail.isLoaded) "Loading more…" else "Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (rail.isLoaded && isEmpty) {
            Text(emptyMessage, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HomeHero(
    playbackQueue: PlaybackQueue,
    onPrimaryAction: () -> Unit,
    onSecondaryAction: () -> Unit,
    onShuffleLibrary: () -> Unit,
    isShuffling: Boolean = false,
    primaryActionModifier: Modifier = Modifier,
) {
    val currentItem = playbackQueue.currentItem

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(246.dp)
                .clip(TuneFlowShapes.container)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)),
    ) {
        if (currentItem?.artUrl != null) {
            TuneFlowArtwork(
                model = currentItem.artUrl,
                contentDescription = null,
                width = 1280.dp,
                height = 246.dp,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alpha = 0.42f,
                placeholderText = currentItem.title,
            )
        }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to MaterialTheme.colorScheme.background.copy(alpha = 0.86f),
                            1f to MaterialTheme.colorScheme.background.copy(alpha = 0.18f),
                        ),
                    ),
        )

        Row(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (currentItem != null) "Continue Listening" else "Welcome to TuneFlow",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = currentItem?.title ?: "Make time for music.",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        currentItem?.let { "${it.artist} • ${it.album}" }
                            ?: "Find an old favourite or play something new.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    HeroActionButton(
                        label = if (currentItem != null) "Resume" else "Find music",
                        accent = true,
                        onClick = onPrimaryAction,
                        modifier = primaryActionModifier,
                    )
                    HeroActionButton(
                        label = if (isShuffling) "Shuffling…" else "Shuffle Library",
                        enabled = !isShuffling,
                        onClick = onShuffleLibrary,
                    )
                    HeroActionButton(
                        label = "Browse Albums",
                        onClick = onSecondaryAction,
                    )
                }
            }

            Spacer(Modifier.width(18.dp))

            Box(
                modifier =
                    Modifier
                        .size(168.dp)
                        .clip(TuneFlowShapes.artwork)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center,
            ) {
                if (currentItem != null) {
                    TuneFlowArtwork(
                        model = currentItem.artUrl,
                        contentDescription = null,
                        width = 168.dp,
                        height = 168.dp,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        placeholderText = currentItem.title,
                        fallbackPainterResId = com.tuneflow.core.design.R.drawable.ic_tuneflow_brand_v2,
                    )
                } else {
                    ArtworkPlaceholder(
                        fallbackPainterResId = com.tuneflow.core.design.R.drawable.ic_tuneflow_brand_v2,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroActionButton(
    label: String,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TuneFlowActionSurface(
        modifier =
            modifier
                .widthIn(min = 160.dp)
                .semantics {
                    role = Role.Button
                    if (!enabled) {
                        stateDescription = "Disabled"
                    }
                },
        accent = accent,
        enabled = enabled,
        onClick = onClick,
    ) {
        Text(
            text = label,
            color =
                if (accent) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FavoriteRail(
    favorites: FavoritesBundle,
    listState: LazyListState,
    focusRestoreTarget: BrowseFocusTarget?,
    restoredItemFocusRequester: FocusRequester,
    onOpenAlbum: (String) -> Unit,
    onPlayTrack: (TrackSummary) -> Unit,
    onShowAll: () -> Unit,
    hasMore: Boolean,
    isLoading: Boolean,
    onLoadMore: () -> Unit,
    showAllModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val favoriteAlbums = favorites.albums
    val favoriteTracks = favorites.tracks
    val showAllRequester = remember { FocusRequester() }
    var pagingInitiated by remember { mutableStateOf(false) }
    LaunchedEffect(favoriteAlbums.size + favoriteTracks.size, hasMore, isLoading) {
        if (pagingInitiated && !isLoading) {
            if (!hasMore) {
                withFrameNanos { }
                runCatching { showAllRequester.requestFocus() }
            }
            pagingInitiated = false
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier.heightIn(min = 300.dp).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(favoriteAlbums, key = { "album-${it.id}" }) { album ->
            HomeAlbumCard(
                album = album,
                onClick = { onOpenAlbum(album.id) },
                modifier =
                    itemFocusModifier(
                        target = focusRestoreTarget,
                        kind = BrowseFocusTargetKind.Album,
                        id = album.id,
                        focusRequester = restoredItemFocusRequester,
                    ),
            )
        }
        items(favoriteTracks, key = { "track-${it.id}" }) { track ->
            FavoriteTrackCard(track = track, onClick = { onPlayTrack(track) })
        }
        if (hasMore) {
            item(key = "load-more") {
                ShowAllCard(onClick = {
                    pagingInitiated = true
                    onLoadMore()
                }, label = "Load more")
            }
        }
        item(key = "show-all") {
            ShowAllCard(onClick = onShowAll, modifier = showAllModifier.focusRequester(showAllRequester))
        }
    }
}

@Composable
private fun FavoriteTrackCard(
    track: TrackSummary,
    onClick: () -> Unit,
) {
    FocusCard(
        modifier =
            Modifier
                .width(196.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Track: ${track.title} by ${track.artist}"
                },
        onClick = onClick,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(196.dp)
                        .clip(TuneFlowShapes.artwork)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)),
            ) {
                TuneFlowArtwork(
                    model = track.artUrl,
                    contentDescription = null,
                    width = 196.dp,
                    height = 196.dp,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholderText = track.title,
                )
            }
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${track.artist} • ${track.album}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeVideoCard(
    video: VideoHistoryEntry,
    onClick: () -> Unit,
) {
    FocusCard(
        modifier =
            Modifier
                .width(280.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Video: ${video.title} by ${video.publisher}"
                },
        onClick = onClick,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                        .clip(TuneFlowShapes.artwork)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)),
            ) {
                TuneFlowArtwork(
                    model = video.thumbnailUrl,
                    contentDescription = null,
                    width = 256.dp,
                    height = 144.dp,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholderText = video.title,
                )
            }
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = video.publisher,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeArtistCard(
    artist: ArtistSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusCard(
        modifier =
            modifier
                .width(208.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Artist: ${artist.name}, ${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"}"
                },
        onClick = onClick,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .clip(TuneFlowShapes.artwork)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)),
            ) {
                TuneFlowArtwork(
                    model = artist.artUrl,
                    contentDescription = null,
                    width = 208.dp,
                    height = 172.dp,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholderText = artist.name,
                )
            }
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${artist.albumCount} albums",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionHeading(title: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HomeAlbumCard(
    album: AlbumSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusCard(
        modifier =
            modifier
                .width(196.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Album: ${album.title} by ${album.artist}"
                },
        onClick = onClick,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(196.dp)
                        .clip(TuneFlowShapes.artwork)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)),
            ) {
                TuneFlowArtwork(
                    model = album.artUrl,
                    contentDescription = null,
                    width = 196.dp,
                    height = 196.dp,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholderText = album.title,
                )
            }
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomePlaylistCard(
    playlist: PlaylistSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusCard(
        modifier =
            modifier
                .width(236.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Playlist: ${playlist.name}, ${playlist.songCount} ${if (playlist.songCount == 1) "track" else "tracks"}"
                },
        onClick = onClick,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(176.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PlaylistArtCollage(playlist = playlist)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.songCount} tracks",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlaylistArtCollage(playlist: PlaylistSummary) {
    val artUrls =
        when {
            playlist.artUrls.isEmpty() -> List(4) { null }
            playlist.artUrls.size >= 4 -> playlist.artUrls.take(4)
            else -> List(4) { index -> playlist.artUrls[index % playlist.artUrls.size] }
        }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(TuneFlowShapes.artwork)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (rowIndex in 0 until 2) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (columnIndex in 0 until 2) {
                    val artUrl = artUrls[rowIndex * 2 + columnIndex]
                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        TuneFlowArtwork(
                            model = artUrl,
                            contentDescription = null,
                            width = 58.dp,
                            height = 58.dp,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            placeholderText = playlist.name,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusCard(
        modifier =
            modifier
                .width(208.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = title
                },
        onClick = onClick,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(92.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ShowAllCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Show all",
) {
    FocusCard(
        modifier =
            modifier
                .width(208.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = label
                },
        onClick = onClick,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(92.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun FocusCard(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    TuneFlowFocusableCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(content = content)
    }
}

private fun Modifier.homeBottomBoundaryItem(enabled: Boolean): Modifier =
    if (enabled) {
        onPreviewKeyEvent { event ->
            event.type == KeyEventType.KeyDown &&
                event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN
        }
    } else {
        Modifier
    }
