package com.tuneflow.tv

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tuneflow.core.design.TuneFlowActionSurface
import com.tuneflow.core.design.TuneFlowArtwork
import com.tuneflow.core.design.TuneFlowShapes
import com.tuneflow.core.network.HomeSectionId
import com.tuneflow.core.network.HomeSectionOrder
import com.tuneflow.core.network.MotionPreference
import com.tuneflow.core.network.PlaylistFavoriteStore
import com.tuneflow.core.network.ScreenScaleOption
import com.tuneflow.core.network.TrackFavoriteStore
import com.tuneflow.core.player.PlaybackQueue
import com.tuneflow.core.player.QueueItem
import com.tuneflow.feature.playback.Lyrics
import com.tuneflow.feature.playback.LyricsRenderer
import com.tuneflow.feature.playback.LyricsUiState
import com.tuneflow.feature.video.NativeVideoPlayerSurface
import com.tuneflow.feature.video.VideoUiState
import com.tuneflow.feature.video.VideoViewModel
import com.tuneflow.feature.video.activeSession
import com.tuneflow.feature.video.activeTrackDetails
import com.tuneflow.feature.video.hasVisiblePlayer
import com.tuneflow.feature.video.isFullscreen
import com.tuneflow.feature.video.isVideoSessionActive
import kotlin.math.roundToInt
import android.view.KeyEvent as AndroidKeyEvent

internal const val NOW_PLAYING_WIDGET_HEIGHT_DP = 224

@Composable
internal fun TuneFlowShellLayout(
    currentSection: NavSection,
    currentDestination: ShellDestination,
    navigationDepth: Int,
    premiumFeaturesEnabled: Boolean,
    showNowPlaying: Boolean,
    username: String,
    currentTimeText: String,
    appVersionName: String,
    serverUrl: String,
    buildInfo: AppBuildInfo,
    updateCheckState: AppUpdateCheckUiState,
    appUpdateState: AppUpdateUiState,
    updatesEnabled: Boolean,
    onCheckForUpdates: () -> Unit,
    currentThemeId: String,
    onPreviewTheme: (String) -> Unit,
    onSaveTheme: (String) -> Unit,
    onCancelThemePreview: () -> Unit,
    screenScale: ScreenScaleOption,
    onScreenScaleSelected: (ScreenScaleOption) -> Unit,
    motionPreference: MotionPreference,
    onMotionPreferenceSelected: (MotionPreference) -> Unit,
    onSaveHomeSectionOrder: (List<HomeSectionId>) -> Unit,
    onLogout: () -> Unit,
    playbackQueue: PlaybackQueue,
    playbackPositionMs: Long,
    screensaverActive: Boolean,
    lyricsState: LyricsUiState,
    homeViewModel: HomeViewModel,
    favoriteStore: TrackFavoriteStore,
    playlistFavoriteStore: PlaylistFavoriteStore,
    recentPlaylistIds: List<String>,
    albumsViewModel: com.tuneflow.feature.browse.AlbumsViewModel,
    homeCategoryViewModel: com.tuneflow.feature.browse.HomeCategoryViewModel,
    albumDetailViewModel: com.tuneflow.feature.browse.AlbumDetailViewModel,
    artistDetailViewModel: com.tuneflow.feature.browse.ArtistDetailViewModel,
    playlistsViewModel: com.tuneflow.feature.browse.PlaylistsViewModel,
    searchViewModel: com.tuneflow.feature.browse.SearchViewModel,
    playbackViewModel: com.tuneflow.feature.playback.PlaybackViewModel,
    videoViewModel: VideoViewModel,
    videoState: VideoUiState,
    videoOverlayHost: FrameLayout,
    preselectedPlaylistId: String?,
    focusRestoreTarget: com.tuneflow.feature.browse.BrowseFocusTarget?,
    streamModeLabel: String,
    crossfadeLabel: String,
    crossfadeDurationMs: Int,
    autoFocusNowPlayingTransport: Boolean,
    onSectionSelected: (NavSection) -> Unit,
    onNowPlaying: () -> Unit,
    onCycleStreamMode: () -> Unit,
    onCycleCrossfade: () -> Unit,
    onNowPlayingAutoFocusConsumed: () -> Unit,
    onFocusRestoreConsumed: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenSection: (NavSection) -> Unit,
    onOpenHomeCategory: (com.tuneflow.feature.browse.HomeCategoryKind) -> Unit,
    onOpenPlaylist: (String?) -> Unit,
    onPreselectedPlaylistConsumed: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenVideoHistory: () -> Unit,
    onPlayVideo: (com.tuneflow.feature.video.VideoHistoryEntry) -> Unit,
    onPlayTracks: (List<com.tuneflow.core.network.TrackSummary>, Int) -> Unit,
    onShuffleTracks: (List<com.tuneflow.core.network.TrackSummary>) -> Unit,
    onPlayPlaylistTracks: (String, String, List<com.tuneflow.core.network.TrackSummary>, Int) -> Unit,
    onShufflePlaylistTracks: (String, String, List<com.tuneflow.core.network.TrackSummary>) -> Unit,
    preferredVideoServiceUrl: String,
    onPreferredVideoServiceUrlChanged: (String) -> Unit,
    showExitPrompt: Boolean,
    favoriteErrorMessage: String?,
    onOpenSettings: () -> Unit,
    homeSectionOrder: List<HomeSectionId> = HomeSectionOrder.defaultOrder,
) {
    val videoSurfacePlayer by videoViewModel.surfacePlayer.collectAsState()
    var videoViewportBounds by remember { mutableStateOf<IntRect?>(null) }
    var videoRailViewportBounds by remember { mutableStateOf<IntRect?>(null) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val isSettingsActive = currentDestination == ShellDestination.Settings
    BackHandler(enabled = videoState.isFullscreen) {
        videoViewModel.exitFullscreen()
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .onSizeChanged { rootSize = it }
                .onPreviewKeyEvent { event ->
                    event.type == KeyEventType.KeyDown &&
                        handleVideoModeMediaKey(
                            event.nativeKeyEvent.keyCode,
                            videoViewModel,
                        )
                }
                .background(MaterialTheme.colorScheme.background),
    ) {
        TuneFlowSafeArea {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .clip(TuneFlowShapes.surface)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
                            shape = TuneFlowShapes.surface,
                        ),
            ) {
                TuneFlowScaledContent(scaleFactor = ScreenScaleOption.Compact.factor) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(22.dp),
                    ) {
                        NavRail(
                            currentSection = currentSection,
                            playbackQueue = playbackQueue,
                            playbackPositionMs =
                                (videoState as? VideoUiState.Playing)?.positionMs ?: playbackPositionMs,
                            videoVisible = videoState.hasVisiblePlayer,
                            onVideoViewportBoundsChanged = { videoRailViewportBounds = it },
                            onSectionSelected = onSectionSelected,
                            onNowPlaying = onNowPlaying,
                            isNowPlayingActive = showNowPlaying,
                            isSettingsActive = isSettingsActive,
                            username = username,
                            currentTimeText = currentTimeText,
                            appVersionName = appVersionName,
                            onOpenSettings = onOpenSettings,
                        )

                        Spacer(Modifier.width(22.dp))

                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                        ) {
                            ShellContent(
                                currentDestination = currentDestination,
                                navigationDepth = navigationDepth,
                                premiumFeaturesEnabled = premiumFeaturesEnabled,
                                preselectedPlaylistId = preselectedPlaylistId,
                                focusRestoreTarget = focusRestoreTarget,
                                playbackQueue = playbackQueue,
                                playbackPositionMs = playbackPositionMs,
                                homeViewModel = homeViewModel,
                                favoriteStore = favoriteStore,
                                playlistFavoriteStore = playlistFavoriteStore,
                                recentPlaylistIds = recentPlaylistIds,
                                albumsViewModel = albumsViewModel,
                                homeCategoryViewModel = homeCategoryViewModel,
                                albumDetailViewModel = albumDetailViewModel,
                                artistDetailViewModel = artistDetailViewModel,
                                playlistsViewModel = playlistsViewModel,
                                searchViewModel = searchViewModel,
                                playbackViewModel = playbackViewModel,
                                videoViewModel = videoViewModel,
                                streamModeLabel = streamModeLabel,
                                onCycleStreamMode = onCycleStreamMode,
                                crossfadeLabel = crossfadeLabel,
                                onCycleCrossfade = onCycleCrossfade,
                                crossfadeDurationMs = crossfadeDurationMs,
                                username = username,
                                serverUrl = serverUrl,
                                buildInfo = buildInfo,
                                updateCheckState = updateCheckState,
                                appUpdateState = appUpdateState,
                                updatesEnabled = updatesEnabled,
                                onCheckForUpdates = onCheckForUpdates,
                                currentThemeId = currentThemeId,
                                onPreviewTheme = onPreviewTheme,
                                onSaveTheme = onSaveTheme,
                                onCancelThemePreview = onCancelThemePreview,
                                screenScale = screenScale,
                                onScreenScaleSelected = onScreenScaleSelected,
                                motionPreference = motionPreference,
                                onMotionPreferenceSelected = onMotionPreferenceSelected,
                                onSaveHomeSectionOrder = onSaveHomeSectionOrder,
                                onLogout = onLogout,
                                autoFocusNowPlayingTransport = autoFocusNowPlayingTransport,
                                onNowPlayingAutoFocusConsumed = onNowPlayingAutoFocusConsumed,
                                onVideoViewportBoundsChanged = { videoViewportBounds = it },
                                onFocusRestoreConsumed = onFocusRestoreConsumed,
                                onOpenAlbum = onOpenAlbum,
                                onOpenArtist = onOpenArtist,
                                onOpenSection = onOpenSection,
                                onOpenHomeCategory = onOpenHomeCategory,
                                onOpenPlaylist = onOpenPlaylist,
                                onPreselectedPlaylistConsumed = onPreselectedPlaylistConsumed,
                                onOpenNowPlaying = onOpenNowPlaying,
                                onOpenVideoHistory = onOpenVideoHistory,
                                onPlayVideo = onPlayVideo,
                                onPlayTracks = onPlayTracks,
                                onShuffleTracks = onShuffleTracks,
                                onPlayPlaylistTracks = onPlayPlaylistTracks,
                                onShufflePlaylistTracks = onShufflePlaylistTracks,
                                preferredVideoServiceUrl = preferredVideoServiceUrl,
                                onPreferredVideoServiceUrlChanged = onPreferredVideoServiceUrlChanged,
                                homeSectionOrder = homeSectionOrder,
                            )
                        }
                    }
                }
            }
        }

        ExitPromptBanner(
            visible = showExitPrompt,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp),
        )

        FavoriteFeedbackBanner(
            message = favoriteErrorMessage,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (showExitPrompt) 84.dp else 28.dp),
        )

        if (screensaverActive) {
            PlaybackScreensaverOverlay(
                playbackQueue = playbackQueue,
                playbackPositionMs = playbackPositionMs,
                lyricsState = lyricsState,
                premiumFeaturesEnabled = premiumFeaturesEnabled,
                currentTimeText = currentTimeText,
            )
        }

        val playerContainerBounds =
            if (videoState.isFullscreen) {
                IntRect(0, 0, rootSize.width, rootSize.height)
            } else if (currentDestination == ShellDestination.NowPlaying) {
                videoViewportBounds ?: videoRailViewportBounds
            } else {
                videoRailViewportBounds
            }
        val playerBounds = playerContainerBounds?.let(::fitYouTubePlayerBounds)
        FullscreenVideoBackdrop(visible = videoState.isFullscreen)
        if (videoState.hasVisiblePlayer && playerBounds != null && playerBounds.width > 0 && playerBounds.height > 0) {
            val playerModifier =
                with(density) {
                    Modifier
                        .offset { IntOffset(playerBounds.left, playerBounds.top) }
                        .size(playerBounds.width.toDp(), playerBounds.height.toDp())
                }
            Box(
                modifier =
                    playerModifier
                        .background(Color.Black),
            )
            key(videoState.activeSession) {
                NativeVideoPlayerSurface(
                    player = videoSurfacePlayer,
                    trackDetails = requireNotNull(videoState.activeTrackDetails),
                    trackId = requireNotNull(videoState.trackId),
                    host = videoOverlayHost,
                    bounds = playerBounds,
                    requestFocus = videoState.isFullscreen,
                    onKeyEvent = { event ->
                        handleVideoOverlayMediaKey(event, videoViewModel)
                    },
                    onExitFullscreen = videoViewModel::exitFullscreen,
                    onChooseAnother = videoViewModel::chooseAnother,
                    onStop = videoViewModel::stopVideo,
                    queueItems = playbackQueue.items,
                    currentQueueIndex = playbackQueue.currentIndex,
                    onSelectQueueTrack = videoViewModel::playFromIndex,
                    recommendationsState = videoViewModel.recommendations,
                    preferredVideoState = videoViewModel.preferredVideoState,
                    onShowRecommendations = videoViewModel::showRecommendations,
                    onDismissRecommendations = videoViewModel::dismissRecommendations,
                    onSelectRecommendation = videoViewModel::selectRecommendation,
                    onPick = videoViewModel::pickCurrentVideo,
                    onDeleteMapping = videoViewModel::unpickCurrentVideo,
                )
            }
        }
    }
}

@Composable
private fun FullscreenVideoBackdrop(visible: Boolean) {
    if (visible) Box(modifier = Modifier.fillMaxSize().background(Color.Black))
}

internal fun fitYouTubePlayerBounds(container: IntRect): IntRect {
    if (container.width <= 0 || container.height <= 0) return container
    val widthAtContainerHeight =
        (container.height.toLong() * YOUTUBE_PLAYER_ASPECT_WIDTH / YOUTUBE_PLAYER_ASPECT_HEIGHT).toInt()
    val fittedWidth: Int
    val fittedHeight: Int
    if (widthAtContainerHeight <= container.width) {
        fittedWidth = widthAtContainerHeight
        fittedHeight = container.height
    } else {
        fittedWidth = container.width
        fittedHeight =
            (container.width.toLong() * YOUTUBE_PLAYER_ASPECT_HEIGHT / YOUTUBE_PLAYER_ASPECT_WIDTH).toInt()
    }
    val left = container.left + (container.width - fittedWidth) / 2
    val top = container.top + (container.height - fittedHeight) / 2
    return IntRect(
        left = left,
        top = top,
        right = left + fittedWidth,
        bottom = top + fittedHeight,
    )
}

private const val YOUTUBE_PLAYER_ASPECT_WIDTH = 16L
private const val YOUTUBE_PLAYER_ASPECT_HEIGHT = 9L

private fun handleVideoOverlayMediaKey(
    event: AndroidKeyEvent,
    videoViewModel: VideoViewModel,
): Boolean {
    if (event.action != AndroidKeyEvent.ACTION_DOWN || isYouTubeProviderKey(event.keyCode)) return false
    return handleVideoModeMediaKey(event.keyCode, videoViewModel)
}

internal fun handleVideoModeMediaKey(
    keyCode: Int,
    videoViewModel: VideoViewModel,
): Boolean {
    if (!videoViewModel.uiState.value.isVideoSessionActive) return false
    return when (keyCode) {
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        AndroidKeyEvent.KEYCODE_HEADSETHOOK,
        -> videoViewModel.togglePlayPause()
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> videoViewModel.play()
        AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> videoViewModel.pause()
        AndroidKeyEvent.KEYCODE_MEDIA_STOP -> {
            videoViewModel.stopVideo()
            true
        }
        AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> videoViewModel.seekBy(10_000L)
        AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> videoViewModel.seekBy(-10_000L)
        AndroidKeyEvent.KEYCODE_MEDIA_NEXT -> {
            videoViewModel.nextTrack()
        }
        AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
            videoViewModel.previousTrack()
        }
        else -> false
    }
}

internal fun isYouTubeProviderKey(keyCode: Int): Boolean =
    keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
        keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT ||
        keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP ||
        keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN ||
        keyCode == AndroidKeyEvent.KEYCODE_BACK

@Composable
private fun NavRail(
    currentSection: NavSection,
    playbackQueue: PlaybackQueue,
    playbackPositionMs: Long,
    videoVisible: Boolean,
    onVideoViewportBoundsChanged: (IntRect?) -> Unit,
    onSectionSelected: (NavSection) -> Unit,
    onNowPlaying: () -> Unit,
    isNowPlayingActive: Boolean,
    isSettingsActive: Boolean,
    username: String,
    currentTimeText: String,
    appVersionName: String,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .width(148.dp)
                .fillMaxHeight()
                .clip(TuneFlowShapes.container)
                .background(MaterialTheme.colorScheme.background)
                .padding(vertical = 20.dp, horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProfileHeader(
            username = username,
            currentTimeText = currentTimeText,
            appVersionName = appVersionName,
            onOpenSettings = onOpenSettings,
            selected = isSettingsActive,
        )

        NavRailItem(
            label = "Home",
            selected = currentSection == NavSection.Home && !isNowPlayingActive && !isSettingsActive,
            onClick = { onSectionSelected(NavSection.Home) },
        )
        NavRailItem(
            label = "Albums",
            selected = currentSection == NavSection.Albums && !isNowPlayingActive && !isSettingsActive,
            onClick = { onSectionSelected(NavSection.Albums) },
        )
        NavRailItem(
            label = "Playlists",
            selected = currentSection == NavSection.Playlists && !isNowPlayingActive && !isSettingsActive,
            onClick = { onSectionSelected(NavSection.Playlists) },
        )
        NavRailItem(
            label = "Search",
            selected = currentSection == NavSection.Search && !isNowPlayingActive && !isSettingsActive,
            onClick = { onSectionSelected(NavSection.Search) },
        )

        Spacer(modifier = Modifier.weight(1f))

        NowPlayingRailWidget(
            playbackQueue = playbackQueue,
            playbackPositionMs = playbackPositionMs,
            videoVisible = videoVisible,
            onVideoViewportBoundsChanged = onVideoViewportBoundsChanged,
            selected = isNowPlayingActive,
            onClick = onNowPlaying,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ProfileHeader(
    username: String,
    currentTimeText: String,
    appVersionName: String,
    onOpenSettings: () -> Unit,
    selected: Boolean,
) {
    TuneFlowActionSurface(
        onClick = onOpenSettings,
        selected = selected,
        shape = TuneFlowShapes.row,
        contentPadding = PaddingValues(6.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    contentDescription =
                        "Settings. Signed in as ${username.ifBlank { "TuneFlow" }}. " +
                        "App version $appVersionName."
                },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(TuneFlowShapes.avatar)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            TuneFlowShapes.avatar,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = username.ifBlank { "TuneFlow" }.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column {
                Text(
                    text = currentTimeText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = "v$appVersionName",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun NavRailItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val active = selected || focused

    TuneFlowActionSurface(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Tab
                    this.selected = selected
                    contentDescription = "$label navigation tab. ${if (selected) "Selected." else ""}"
                },
        selected = selected,
        shape = TuneFlowShapes.row,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        onFocusedChange = { focused = it },
        onClick = onClick,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
@Suppress("CyclomaticComplexMethod")
internal fun NowPlayingRailWidget(
    playbackQueue: PlaybackQueue,
    playbackPositionMs: Long,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    videoVisible: Boolean = false,
    onVideoViewportBoundsChanged: (IntRect?) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val active = interactive && (selected || focused)
    val currentItem = playbackQueue.currentItem
    val durationMs = currentItem?.durationMs ?: 0L
    val positionMs = playbackPositionMs.coerceAtLeast(0L)
    val progress =
        if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    Box(
        modifier =
            modifier
                .height(NOW_PLAYING_WIDGET_HEIGHT_DP.dp)
                .then(
                    if (interactive) {
                        Modifier
                            .onFocusChanged { focusState -> focused = focusState.isFocused }
                            .focusable()
                    } else {
                        Modifier
                    },
                )
                .clip(TuneFlowShapes.card)
                .background(
                    if (active) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                    },
                )
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color =
                        when {
                            focused -> MaterialTheme.colorScheme.onSurface
                            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                        },
                    shape = TuneFlowShapes.card,
                )
                .then(if (interactive) Modifier.clickable(onClick = onClick) else Modifier)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription =
                        if (currentItem != null) {
                            "Now Playing: ${currentItem.title} by ${currentItem.artist}. Select to open player."
                        } else {
                            "Now Playing: Nothing playing."
                        }
                    stateDescription = "${railFormatTime(positionMs)} of ${railFormatTime(durationMs)}"
                }
                .padding(10.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Now Playing",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            RailArtworkViewport(
                currentItem = currentItem,
                videoVisible = videoVisible,
                onVideoViewportBoundsChanged = onVideoViewportBoundsChanged,
            )

            RailMarqueeText(
                text = currentItem?.title ?: "Nothing playing",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            RailMarqueeText(
                text =
                    listOfNotNull(
                        currentItem?.artist?.takeIf { it.isNotBlank() },
                        currentItem?.album?.takeIf { it.isNotBlank() },
                    ).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.weight(1f))

            LinearProgressIndicator(
                progress = { progress },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(TuneFlowShapes.progressTrack),
                trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
            )
            Text(
                text = "${railFormatTime(positionMs)} / ${railFormatTime(durationMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaybackScreensaverOverlay(
    playbackQueue: PlaybackQueue,
    playbackPositionMs: Long,
    lyricsState: LyricsUiState,
    premiumFeaturesEnabled: Boolean,
    currentTimeText: String,
) {
    if (premiumFeaturesEnabled) {
        CinematicPlaybackScreensaverOverlay(
            playbackQueue = playbackQueue,
            playbackPositionMs = playbackPositionMs,
            lyricsState = lyricsState,
            currentTimeText = currentTimeText,
        )
        return
    }
    val currentItem = playbackQueue.currentItem ?: return
    val lyrics = resolveScreensaverLyrics(lyricsState, currentItem.id)

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black),
    ) {
        TuneFlowArtwork(
            model = currentItem.artUrl,
            contentDescription = null,
            width = 1280.dp,
            height = 720.dp,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = 0.42f,
            placeholderText = currentItem.title,
            fallbackPainterResId = com.tuneflow.core.design.R.drawable.ic_tuneflow_brand_v2,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f)),
        )

        NowPlayingRailWidget(
            playbackQueue = playbackQueue,
            playbackPositionMs = playbackPositionMs,
            selected = false,
            onClick = {},
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 44.dp, bottom = 40.dp)
                    .width(190.dp),
            interactive = false,
        )

        if (lyrics != null) {
            Column(
                modifier =
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(vertical = 52.dp, horizontal = 64.dp)
                        .width(430.dp)
                        .fillMaxHeight()
                        .clip(TuneFlowShapes.panel)
                        .background(Color.Black.copy(alpha = 0.34f))
                        .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Lyrics",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LyricsRenderer(
                    lyrics = lyrics,
                    positionMs = playbackPositionMs,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    autoFollow = true,
                    interactive = false,
                )
            }
        }
    }
}

internal fun resolveScreensaverLyrics(
    lyricsState: LyricsUiState,
    currentTrackId: String,
): Lyrics? =
    (lyricsState as? LyricsUiState.Available)
        ?.takeIf { it.trackId == currentTrackId }
        ?.lyrics

private fun railFormatTime(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

@Composable
private fun RailArtworkViewport(
    currentItem: QueueItem?,
    videoVisible: Boolean,
    onVideoViewportBoundsChanged: (IntRect?) -> Unit,
) {
    LaunchedEffect(videoVisible) {
        if (!videoVisible) onVideoViewportBoundsChanged(null)
    }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(84.dp)
                .onGloballyPositioned { coordinates ->
                    if (videoVisible) {
                        val bounds = coordinates.boundsInRoot()
                        onVideoViewportBoundsChanged(
                            IntRect(
                                left = bounds.left.roundToInt(),
                                top = bounds.top.roundToInt(),
                                right = bounds.right.roundToInt(),
                                bottom = bounds.bottom.roundToInt(),
                            ),
                        )
                    }
                }
                .clip(TuneFlowShapes.artwork)
                .background(
                    if (videoVisible) Color.Black else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (!videoVisible) {
            TuneFlowArtwork(
                model = currentItem?.artUrl,
                contentDescription = null,
                width = 128.dp,
                height = 92.dp,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholderText = currentItem?.title ?: "Nothing playing",
                fallbackPainterResId = com.tuneflow.core.design.R.drawable.ic_tuneflow_brand_v2,
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun RailMarqueeText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: androidx.compose.ui.graphics.Color,
) {
    if (text.isBlank()) return

    Box(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false,
            modifier = Modifier.basicMarquee().fillMaxWidth(),
        )
    }
}
