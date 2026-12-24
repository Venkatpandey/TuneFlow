package com.tuneflow.feature.video

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tuneflow.core.design.LocalTuneFlowMotion
import com.tuneflow.core.design.TuneFlowActionSurface
import com.tuneflow.core.player.QueueItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.text.NumberFormat

@Composable
@Suppress("CyclomaticComplexMethod")
fun NativeVideoPlayerSurface(
    player: NativeVideoPlayer,
    trackDetails: VideoTrackDetails,
    trackId: String,
    host: FrameLayout,
    bounds: IntRect,
    requestFocus: Boolean,
    onKeyEvent: (KeyEvent) -> Boolean,
    onExitFullscreen: () -> Unit = {},
    onChooseAnother: () -> Unit = {},
    onStop: () -> Unit = {},
    queueItems: List<QueueItem> = emptyList(),
    currentQueueIndex: Int = 0,
    onSelectQueueTrack: (Int) -> Unit = {},
    recommendationsState: StateFlow<RecommendationUiState>,
    preferredVideoState: StateFlow<PreferredVideoState>,
    onShowRecommendations: () -> Unit = {},
    onDismissRecommendations: () -> Unit = {},
    onSelectRecommendation: (VideoCandidate) -> Unit = {},
    onPick: () -> Unit = {},
    onDeleteMapping: () -> Unit = {},
) {
    val view = remember(player, host) { player.createSurfaceView(host.context) }
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shapes = MaterialTheme.shapes
    val motion = LocalTuneFlowMotion.current
    val controlsView =
        remember(
            player,
            trackDetails,
            host,
            requestFocus,
            colorScheme,
            typography,
            shapes,
            motion,
            queueItems,
            currentQueueIndex,
            onShowRecommendations,
            onDismissRecommendations,
            onSelectRecommendation,
            onPick,
            onDeleteMapping,
        ) {
            if (requestFocus) {
                ComposeView(host.context).apply {
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                    setContent {
                        CompositionLocalProvider(LocalTuneFlowMotion provides motion) {
                            MaterialTheme(
                                colorScheme = colorScheme,
                                typography = typography,
                                shapes = shapes,
                            ) {
                                NativeVideoControlsOverlay(
                                    player = player,
                                    trackDetails = trackDetails,
                                    trackId = trackId,
                                    onExitFullscreen = onExitFullscreen,
                                    onChooseAnother = onChooseAnother,
                                    onStop = onStop,
                                    queueItems = queueItems,
                                    currentQueueIndex = currentQueueIndex,
                                    onSelectQueueTrack = onSelectQueueTrack,
                                    recommendationsState = recommendationsState,
                                    preferredVideoState = preferredVideoState,
                                    onShowRecommendations = onShowRecommendations,
                                    onDismissRecommendations = onDismissRecommendations,
                                    onSelectRecommendation = onSelectRecommendation,
                                    onPick = onPick,
                                    onDeleteMapping = onDeleteMapping,
                                )
                            }
                        }
                    }
                }
            } else {
                null
            }
        }
    val currentOnKeyEvent = rememberUpdatedState(onKeyEvent)
    DisposableEffect(player, host, view) {
        (view.parent as? ViewGroup)?.removeView(view)
        host.addView(
            view,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        host.visibility = View.VISIBLE
        host.bringToFront()
        view.setOnKeyListener { _, _, event -> currentOnKeyEvent.value(event) }
        view.onFocusChangeListener =
            View.OnFocusChangeListener { _, hasFocus ->
                if (hasFocus) player.focusPlayer() else player.clearPlayerFocus()
            }
        onDispose {
            view.setOnKeyListener(null)
            view.onFocusChangeListener = null
            host.removeView(view)
            if (host.childCount == 0) {
                host.visibility = View.GONE
            }
            player.disposeSurfaceView(view)
        }
    }

    DisposableEffect(host, controlsView) {
        if (controlsView != null) {
            (controlsView.parent as? ViewGroup)?.removeView(controlsView)
            host.addView(
                controlsView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            controlsView.bringToFront()
            controlsView.setOnKeyListener { _, _, event -> currentOnKeyEvent.value(event) }
        }
        onDispose {
            controlsView?.setOnKeyListener(null)
            if (controlsView != null) {
                host.removeView(controlsView)
            }
        }
    }

    DisposableEffect(host, bounds) {
        val currentBounds = host.layoutParams as? FrameLayout.LayoutParams
        if (
            currentBounds == null ||
            currentBounds.width != bounds.width ||
            currentBounds.height != bounds.height ||
            currentBounds.leftMargin != bounds.left ||
            currentBounds.topMargin != bounds.top
        ) {
            host.layoutParams =
                FrameLayout.LayoutParams(bounds.width, bounds.height).apply {
                    leftMargin = bounds.left
                    topMargin = bounds.top
                }
        }
        host.bringToFront()
        view.post {
            view.requestLayout()
            view.invalidate()
            player.onSurfaceBoundsChanged(view)
            controlsView?.bringToFront()
        }
        onDispose { }
    }

    DisposableEffect(view, requestFocus, controlsView) {
        val focusView = controlsView ?: view
        focusView.isFocusable = requestFocus
        focusView.isFocusableInTouchMode = requestFocus
        if (requestFocus) {
            focusView.requestFocus()
            player.focusPlayer()
        } else {
            player.clearPlayerFocus()
            focusView.clearFocus()
        }
        onDispose { }
    }
}

@Composable
@Suppress("CyclomaticComplexMethod")
private fun NativeVideoControlsOverlay(
    player: NativeVideoPlayer,
    trackDetails: VideoTrackDetails,
    trackId: String,
    onExitFullscreen: () -> Unit,
    onChooseAnother: () -> Unit,
    onStop: () -> Unit,
    queueItems: List<QueueItem>,
    currentQueueIndex: Int,
    onSelectQueueTrack: (Int) -> Unit,
    recommendationsState: StateFlow<RecommendationUiState>,
    preferredVideoState: StateFlow<PreferredVideoState>,
    onShowRecommendations: () -> Unit,
    onDismissRecommendations: () -> Unit,
    onSelectRecommendation: (VideoCandidate) -> Unit,
    onPick: () -> Unit,
    onDeleteMapping: () -> Unit,
) {
    val playerState by player.state.collectAsState()
    val controls by player.nativeControls.collectAsState()
    val recommendationsState by recommendationsState.collectAsState()
    val preferredVideoState by preferredVideoState.collectAsState()
    var controlsVisible by remember { mutableStateOf(true) }
    var queueVisible by remember { mutableStateOf(false) }
    var recommendationsVisible by remember { mutableStateOf(false) }
    var activityToken by remember { mutableStateOf(0L) }
    var qualityMenuVisible by remember { mutableStateOf(false) }
    var captionMenuVisible by remember { mutableStateOf(false) }
    val rootFocusRequester = remember { FocusRequester() }
    val playFocusRequester = remember { FocusRequester() }
    val positionMs = playerState.positionMsForControls()
    val durationMs = playerState.durationMsForControls()
    val loading = shouldShowNativeVideoLoading(playerState)

    LaunchedEffect(activityToken, controlsVisible, queueVisible, recommendationsVisible) {
        if (controlsVisible && !queueVisible && !recommendationsVisible) {
            delay(NATIVE_CONTROLS_HIDE_DELAY_MS)
            controlsVisible = false
            qualityMenuVisible = false
            captionMenuVisible = false
        }
    }
    LaunchedEffect(activityToken, queueVisible) {
        if (queueVisible) {
            delay(NATIVE_QUEUE_HIDE_DELAY_MS)
            queueVisible = false
            qualityMenuVisible = false
            captionMenuVisible = false
            activityToken += 1
        }
    }
    LaunchedEffect(controlsVisible, queueVisible) {
        if (controlsVisible && !queueVisible) {
            playFocusRequester.requestFocus()
        } else if (!controlsVisible) {
            rootFocusRequester.requestFocus()
        }
    }
    BackHandler {
        if (recommendationsVisible) {
            recommendationsVisible = false
            onDismissRecommendations()
            qualityMenuVisible = false
            captionMenuVisible = false
        } else if (queueVisible) {
            queueVisible = false
            qualityMenuVisible = false
            captionMenuVisible = false
        } else if (controlsVisible) {
            controlsVisible = false
            qualityMenuVisible = false
            captionMenuVisible = false
        } else {
            onExitFullscreen()
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (nativeControlAction(event.nativeKeyEvent.keyCode, controlsVisible, queueVisible, recommendationsVisible)) {
                        NativeControlAction.ShowControls -> {
                            controlsVisible = true
                            activityToken += 1
                            true
                        }
                        NativeControlAction.ShowQueue -> {
                            if (queueItems.size > 1) {
                                queueVisible = true
                                recommendationsVisible = false
                                onDismissRecommendations()
                                controlsVisible = true
                                activityToken += 1
                            }
                            true
                        }
                        NativeControlAction.HideQueue -> {
                            queueVisible = false
                            qualityMenuVisible = false
                            captionMenuVisible = false
                            activityToken += 1
                            true
                        }
                        NativeControlAction.HideRecommendations -> {
                            recommendationsVisible = false
                            onDismissRecommendations()
                            qualityMenuVisible = false
                            captionMenuVisible = false
                            activityToken += 1
                            true
                        }
                        NativeControlAction.HideControls -> {
                            controlsVisible = false
                            recommendationsVisible = false
                            onDismissRecommendations()
                            qualityMenuVisible = false
                            captionMenuVisible = false
                            true
                        }
                        NativeControlAction.ExitFullscreen -> {
                            onExitFullscreen()
                            true
                        }
                        NativeControlAction.SeekBack -> {
                            player.seekTo((positionMs - NATIVE_SEEK_MS).coerceAtLeast(0L))
                            true
                        }
                        NativeControlAction.SeekForward -> {
                            player.seekTo((positionMs + NATIVE_SEEK_MS).coerceAtMost(durationMs.coerceAtLeast(positionMs)))
                            true
                        }
                        NativeControlAction.None -> {
                            if (controlsVisible) activityToken += 1
                            false
                        }
                    }
                },
    ) {
        if (loading) {
            Column(
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .clip(MaterialTheme.shapes.medium)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 28.dp, vertical = 22.dp)
                        .testTag("native-video-loading"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(46.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.18f),
                )
                Text(
                    text = "Loading video…",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
            }
        }
        if (controlsVisible) {
            Column(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 34.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (queueVisible) {
                    VideoQueueRail(
                        items = queueItems,
                        currentIndex = currentQueueIndex,
                        onSelect = { index ->
                            queueVisible = false
                            activityToken += 1
                            onSelectQueueTrack(index)
                        },
                    )
                }
                if (recommendationsVisible) {
                    VideoRecommendationRail(
                        state = recommendationsState,
                        onSelect = { candidate ->
                            onSelectRecommendation(candidate)
                            activityToken += 1
                        },
                    )
                }
                VideoTrackDetailsBlock(trackDetails)
                LinearProgressIndicator(
                    progress = { if (durationMs > 0L) positionMs.toFloat() / durationMs else 0f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).progressSemantics(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(formatVideoTime(positionMs), color = Color.White)
                    Text(formatVideoTime(durationMs), color = Color.White)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoControlIconButton(
                        iconResId = R.drawable.smarttube_ic_rewind,
                        contentDescription = "Rewind 10 seconds",
                        onClick = {
                            player.seekTo((positionMs - NATIVE_SEEK_MS).coerceAtLeast(0L))
                            activityToken += 1
                        },
                    )
                    VideoControlIconButton(
                        iconResId =
                            if (playerState is NativeVideoPlayerState.Playing) {
                                R.drawable.smarttube_ic_pause
                            } else {
                                R.drawable.smarttube_ic_play
                            },
                        contentDescription = if (playerState is NativeVideoPlayerState.Playing) "Pause" else "Play",
                        accent = true,
                        onClick = {
                            if (playerState is NativeVideoPlayerState.Playing) player.pause() else player.play()
                            activityToken += 1
                        },
                        modifier = Modifier.focusRequester(playFocusRequester).size(width = 64.dp, height = 50.dp),
                    )
                    VideoControlIconButton(
                        iconResId = R.drawable.smarttube_ic_fast_forward,
                        contentDescription = "Fast-forward 10 seconds",
                        onClick = {
                            player.seekTo((positionMs + NATIVE_SEEK_MS).coerceAtMost(durationMs.coerceAtLeast(positionMs)))
                            activityToken += 1
                        },
                    )
                    VideoControlIconButton(
                        iconResId = R.drawable.smarttube_ic_stop,
                        contentDescription = "Stop video",
                        onClick = onStop,
                    )
                    if (controls.qualities.isNotEmpty()) {
                        VideoControlIconButton(
                            iconResId = R.drawable.smarttube_ic_quality,
                            contentDescription = "Video quality",
                            accent = qualityMenuVisible,
                            stateDescription =
                                controls.qualities
                                    .firstOrNull { it.id == controls.selectedQualityId }
                                    ?.label ?: "Auto",
                            onClick = {
                                qualityMenuVisible = !qualityMenuVisible
                                captionMenuVisible = false
                                activityToken += 1
                            },
                        )
                    }
                    if (controls.captions.isNotEmpty()) {
                        VideoControlIconButton(
                            iconResId = R.drawable.smarttube_ic_captions,
                            contentDescription = "Captions",
                            accent = captionMenuVisible,
                            stateDescription =
                                controls.captions
                                    .firstOrNull { it.id == controls.selectedCaptionId }
                                    ?.let { it.label } ?: "Off",
                            onClick = {
                                captionMenuVisible = !captionMenuVisible
                                qualityMenuVisible = false
                                activityToken += 1
                            },
                        )
                    }
                    controls.activeFormatLabel?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.82f),
                        )
                    }
                    Box(modifier = Modifier.weight(1f))
                    VideoControlIconButton(
                        iconResId = R.drawable.smarttube_ic_related,
                        contentDescription = "Related videos",
                        accent = recommendationsVisible,
                        onClick = {
                            if (recommendationsVisible) {
                                recommendationsVisible = false
                                onDismissRecommendations()
                            } else {
                                recommendationsVisible = true
                                queueVisible = false
                                onShowRecommendations()
                            }
                            activityToken += 1
                        },
                    )
                    VideoControlIconButton(
                        iconResId = R.drawable.smarttube_ic_video,
                        contentDescription = "Choose another video",
                        onClick = onChooseAnother,
                    )
                    val hasPreferredMapping =
                        preferredVideoState is PreferredVideoState.Mapped &&
                            preferredVideoState.trackId == trackId
                    if (hasPreferredMapping) {
                        VideoControlIconButton(
                            iconResId = R.drawable.smarttube_ic_unmap,
                            contentDescription = "Remove preferred video",
                            onClick = {
                                onDeleteMapping()
                                activityToken += 1
                            },
                        )
                    }
                    VideoControlIconButton(
                        iconResId = R.drawable.smarttube_ic_pick,
                        contentDescription = "Pick as preferred video",
                        onClick = {
                            onPick()
                            activityToken += 1
                        },
                    )
                    VideoControlIconButton(
                        iconResId = R.drawable.smarttube_ic_fullscreen_exit,
                        contentDescription = "Exit full screen",
                        onClick = onExitFullscreen,
                    )
                }
                if (qualityMenuVisible) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        controls.qualities.forEach { option ->
                            VideoTextButton(
                                label = option.label,
                                enabled = true,
                                accent = option.id == controls.selectedQualityId,
                                onClick = {
                                    player.selectQuality(option.id)
                                    qualityMenuVisible = false
                                    activityToken += 1
                                },
                                modifier = Modifier.width(150.dp).height(40.dp),
                            )
                        }
                    }
                }
                if (captionMenuVisible) {
                    LazyColumn(
                        modifier = Modifier.width(320.dp).height(180.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item {
                            VideoTextButton(
                                label = "Off",
                                enabled = true,
                                accent = controls.selectedCaptionId == null,
                                onClick = {
                                    player.selectCaption(null)
                                    captionMenuVisible = false
                                    activityToken += 1
                                },
                                modifier = Modifier.fillMaxWidth().height(40.dp),
                            )
                        }
                        itemsIndexed(
                            controls.captions,
                            key = { index, option -> "${option.id}:$index" },
                        ) { _, option ->
                            VideoTextButton(
                                label = option.label,
                                enabled = true,
                                accent = option.id == controls.selectedCaptionId,
                                onClick = {
                                    player.selectCaption(option.id)
                                    captionMenuVisible = false
                                    activityToken += 1
                                },
                                modifier = Modifier.fillMaxWidth().height(40.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoTrackDetailsBlock(trackDetails: VideoTrackDetails) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = trackDetails.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text =
                listOf(trackDetails.artist, trackDetails.album)
                    .filter(String::isNotBlank)
                    .joinToString(" • "),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun VideoQueueRail(
    items: List<QueueItem>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val currentItemFocusRequester = remember(items, currentIndex) { FocusRequester() }

    LaunchedEffect(items, currentIndex) {
        if (items.isEmpty()) return@LaunchedEffect
        val clampedIndex = currentIndex.coerceIn(0, items.lastIndex)
        listState.scrollToItem(clampedIndex)
        withFrameNanos { }
        currentItemFocusRequester.requestFocus()
    }

    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        itemsIndexed(items, key = { _, track -> track.id }) { index, track ->
            VideoQueueCard(
                item = track,
                isCurrent = index == currentIndex,
                focusRequester = currentItemFocusRequester.takeIf { index == currentIndex },
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun VideoQueueCard(
    item: QueueItem,
    isCurrent: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TuneFlowActionSurface(
        onClick = onClick,
        selected = isCurrent,
        shape = MaterialTheme.shapes.medium,
        modifier =
            modifier
                .width(176.dp)
                .height(112.dp)
                .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .semantics {
                    contentDescription = "Track: ${item.title} by ${item.artist}.${if (isCurrent) " Currently playing." else ""}"
                },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(62.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = item.artUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isCurrent) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(4.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(Color.Black.copy(alpha = 0.68f))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "Now playing",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VideoRecommendationRail(
    state: RecommendationUiState,
    onSelect: (VideoCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        RecommendationUiState.Idle -> Unit
        is RecommendationUiState.Loading ->
            RecommendationStatusRow(
                text = "Loading related videos…",
                showProgress = true,
                modifier = modifier,
            )
        is RecommendationUiState.Error ->
            RecommendationStatusRow(
                text = state.message,
                showProgress = false,
                modifier = modifier,
            )
        is RecommendationUiState.Ready -> {
            val listState = rememberLazyListState()
            val firstCandidateFocusRequester = remember { FocusRequester() }
            LaunchedEffect(state.videoId) {
                if (state.candidates.isNotEmpty()) {
                    listState.scrollToItem(0)
                    withFrameNanos { }
                    firstCandidateFocusRequester.requestFocus()
                }
            }
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Related videos",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                LazyRow(
                    state = listState,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(
                        state.candidates,
                        key = { _, candidate -> candidate.videoId },
                    ) { index, candidate ->
                        VideoRecommendationCard(
                            candidate = candidate,
                            focusRequester =
                                firstCandidateFocusRequester.takeIf { index == 0 },
                            onClick = { onSelect(candidate) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationStatusRow(
    text: String,
    showProgress: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(Color.Black.copy(alpha = 0.42f))
                .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showProgress) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.18f),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.9f),
        )
    }
}

@Composable
private fun VideoRecommendationCard(
    candidate: VideoCandidate,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TuneFlowActionSurface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        modifier =
            modifier
                .width(220.dp)
                .height(132.dp)
                .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .semantics {
                    contentDescription =
                        "Video: ${candidate.title} by ${candidate.publisher}, duration ${formatVideoDuration(candidate.durationMs)}"
                },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = candidate.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                text = candidate.title,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = candidate.publisher,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal enum class NativeControlAction {
    ShowControls,
    ShowQueue,
    HideQueue,
    HideRecommendations,
    HideControls,
    ExitFullscreen,
    SeekBack,
    SeekForward,
    None,
}

internal fun nativeControlAction(
    keyCode: Int,
    controlsVisible: Boolean,
    queueVisible: Boolean,
    recommendationsVisible: Boolean,
): NativeControlAction =
    if (recommendationsVisible) {
        nativeControlActionForRecommendations(keyCode)
    } else if (queueVisible) {
        nativeControlActionForQueue(keyCode)
    } else {
        nativeControlActionWithoutQueue(keyCode, controlsVisible)
    }

private fun nativeControlActionForQueue(keyCode: Int): NativeControlAction =
    when (keyCode) {
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_DPAD_UP,
        -> NativeControlAction.HideQueue
        else -> NativeControlAction.None
    }

private fun nativeControlActionForRecommendations(keyCode: Int): NativeControlAction =
    when (keyCode) {
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_DPAD_UP,
        -> NativeControlAction.HideRecommendations
        else -> NativeControlAction.None
    }

private fun nativeControlActionWithoutQueue(
    keyCode: Int,
    controlsVisible: Boolean,
): NativeControlAction =
    when (keyCode) {
        KeyEvent.KEYCODE_BACK -> if (controlsVisible) NativeControlAction.HideControls else NativeControlAction.ExitFullscreen
        KeyEvent.KEYCODE_DPAD_DOWN -> NativeControlAction.ShowQueue
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        -> if (controlsVisible) NativeControlAction.None else NativeControlAction.ShowControls
        KeyEvent.KEYCODE_DPAD_LEFT -> if (controlsVisible) NativeControlAction.None else NativeControlAction.SeekBack
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (controlsVisible) NativeControlAction.None else NativeControlAction.SeekForward
        else -> NativeControlAction.None
    }

private fun NativeVideoPlayerState.positionMsForControls(): Long =
    when (this) {
        is NativeVideoPlayerState.Playing -> positionMs
        is NativeVideoPlayerState.Paused -> positionMs
        is NativeVideoPlayerState.Buffering -> positionMs
        is NativeVideoPlayerState.Ended -> positionMs
        else -> 0L
    }

private fun NativeVideoPlayerState.durationMsForControls(): Long =
    when (this) {
        is NativeVideoPlayerState.Ready -> durationMs
        is NativeVideoPlayerState.Playing -> durationMs
        is NativeVideoPlayerState.Paused -> durationMs
        is NativeVideoPlayerState.Buffering -> durationMs
        is NativeVideoPlayerState.Ended -> durationMs
        else -> 0L
    }

internal fun shouldShowNativeVideoLoading(state: NativeVideoPlayerState): Boolean =
    when (state) {
        is NativeVideoPlayerState.Loading,
        is NativeVideoPlayerState.Ready,
        -> true
        is NativeVideoPlayerState.Buffering -> state.positionMs <= 0L
        else -> false
    }

private fun formatVideoTime(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(seconds / 60L, seconds % 60L)
}

private const val NATIVE_CONTROLS_HIDE_DELAY_MS = 3_000L
private const val NATIVE_QUEUE_HIDE_DELAY_MS = 5_000L
private const val NATIVE_SEEK_MS = 10_000L

@Composable
fun VideoActionButton(
    state: VideoUiState,
    enabled: Boolean,
    requestFocus: Boolean,
    onRequestedFocusApplied: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentDescription =
        when (state) {
            is VideoUiState.Searching -> "Searching for video"
            is VideoUiState.Loading -> "Choose another video"
            is VideoUiState.Playing -> "Choose another video"
            is VideoUiState.Candidates -> "Choose video"
            else -> "Play video"
        }
    VideoControlIconButton(
        iconResId = R.drawable.smarttube_ic_video,
        contentDescription = contentDescription,
        enabled = enabled,
        accent = state is VideoUiState.Playing || state is VideoUiState.Candidates,
        requestFocus = requestFocus,
        onRequestedFocusApplied = onRequestedFocusApplied,
        onClick = onClick,
        modifier = modifier.size(44.dp),
    )
}

@Composable
fun VideoCandidateLoadingPanel(modifier: Modifier = Modifier) {
    val motion = LocalTuneFlowMotion.current
    val placeholderAlpha =
        if (motion.enabled) {
            val transition = rememberInfiniteTransition(label = "video-search-skeleton")
            val alpha by
                transition.animateFloat(
                    initialValue = 0.32f,
                    targetValue = 0.72f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 800),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "video-search-skeleton-alpha",
                )
            alpha
        } else {
            0.52f
        }
    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = placeholderAlpha)

    Column(
        modifier =
            modifier
                .width(360.dp)
                .fillMaxHeight()
                .progressSemantics()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f), MaterialTheme.shapes.large)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Finding YouTube videos",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Searching for the best matches…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        repeat(VIDEO_CANDIDATE_SKELETON_COUNT) {
            VideoCandidateSkeletonRow(color = placeholderColor)
        }
    }
}

@Composable
private fun VideoCandidateSkeletonRow(color: Color) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(MaterialTheme.shapes.medium)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f), MaterialTheme.shapes.medium)
                .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = 112.dp, height = 63.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(color),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.92f)
                        .height(14.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(color),
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.58f)
                        .height(10.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(color),
            )
        }
    }
}

@Composable
fun VideoCandidatePicker(
    candidates: List<VideoCandidate>,
    onSelect: (VideoCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstCandidateFocusRequester = remember { FocusRequester() }
    LaunchedEffect(candidates.firstOrNull()?.videoId) {
        if (candidates.isNotEmpty()) firstCandidateFocusRequester.requestFocus()
    }
    Column(
        modifier =
            modifier
                .width(360.dp)
                .fillMaxHeight()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f), MaterialTheme.shapes.large)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Choose a YouTube video",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
        )
        Text(
            text = "${candidates.size} matches. Select one to play full screen.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(candidates, key = { _, candidate -> candidate.videoId }) { index, candidate ->
                VideoCandidateRow(
                    candidate = candidate,
                    onClick = { onSelect(candidate) },
                    modifier =
                        if (index == 0) {
                            Modifier.focusRequester(firstCandidateFocusRequester)
                        } else {
                            Modifier
                        },
                )
            }
        }
    }
}

@Composable
fun VideoRecommendationPicker(
    state: RecommendationUiState,
    onSelect: (VideoCandidate) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .width(360.dp)
                .fillMaxHeight()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f), MaterialTheme.shapes.large)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Related videos",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
        )
        when (state) {
            RecommendationUiState.Idle ->
                Text(
                    text = "Open related videos to see suggestions.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            is RecommendationUiState.Loading -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Loading related videos…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            is RecommendationUiState.Error -> {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                VideoTextButton(
                    label = "Retry",
                    enabled = true,
                    accent = false,
                    onClick = onRetry,
                    modifier = Modifier.width(100.dp).height(40.dp),
                )
            }
            is RecommendationUiState.Ready -> {
                val firstCandidateFocusRequester = remember { FocusRequester() }
                LaunchedEffect(state.videoId) {
                    if (state.candidates.isNotEmpty()) {
                        firstCandidateFocusRequester.requestFocus()
                    }
                }
                Text(
                    text = "${state.candidates.size} videos. Select one to play.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        state.candidates,
                        key = { _, candidate -> candidate.videoId },
                    ) { index, candidate ->
                        VideoCandidateRow(
                            candidate = candidate,
                            onClick = { onSelect(candidate) },
                            modifier =
                                if (index == 0) {
                                    Modifier.focusRequester(firstCandidateFocusRequester)
                                } else {
                                    Modifier
                                },
                        )
                    }
                }
            }
        }
    }
}

private const val VIDEO_CANDIDATE_SKELETON_COUNT = 5

@Composable
fun VideoDisclosureOverlay(
    onAccept: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).testTag("video-disclosure"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .width(620.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
                    .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = "Use YouTube video?",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text =
                    "TuneFlow sends this song's artist, title, album, duration, and your device/network " +
                        "information to YouTube for search and playback. Navidrome credentials, server URL, " +
                        "queue, and listening history are not sent. YouTube controls, branding, links, and ads remain visible.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                VideoTextButton(
                    label = "Continue",
                    enabled = true,
                    accent = true,
                    requestFocusId = 1L,
                    onClick = onAccept,
                    modifier = Modifier.width(150.dp).height(48.dp),
                )
                VideoTextButton(
                    label = "Cancel",
                    enabled = true,
                    accent = false,
                    onClick = onCancel,
                    modifier = Modifier.width(120.dp).height(48.dp),
                )
            }
        }
    }
}

@Composable
fun VideoErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.84f))
                .semantics { liveRegion = LiveRegionMode.Assertive }
                .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        VideoTextButton(
            label = "Retry",
            enabled = true,
            accent = false,
            requestFocusId = 1L,
            onClick = onRetry,
            modifier = Modifier.width(100.dp).height(40.dp),
        )
    }
}

@Composable
private fun VideoCandidateRow(
    candidate: VideoCandidate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.hasFocus }
                .focusable()
                .clip(MaterialTheme.shapes.medium)
                .background(
                    if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color.Transparent,
                )
                .border(
                    if (focused) 2.dp else 1.dp,
                    if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.20f),
                    MaterialTheme.shapes.medium,
                )
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription =
                        "Video: ${candidate.title} by ${candidate.publisher}, duration ${formatVideoDuration(candidate.durationMs)}"
                }
                .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = candidate.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.size(width = 112.dp, height = 63.dp).clip(MaterialTheme.shapes.small),
            contentScale = ContentScale.Crop,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = candidate.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text =
                    "${formatVideoViewCount(candidate.viewCount)} • ${candidate.publisher} • " +
                        formatVideoDuration(candidate.durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun VideoTextButton(
    label: String,
    enabled: Boolean,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    requestFocusId: Long = 0L,
    requestFocus: Boolean = false,
    onRequestedFocusApplied: () -> Unit = {},
) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(requestFocusId, requestFocus) {
        if (requestFocusId > 0L || requestFocus) {
            runCatching { requester.requestFocus() }
            if (requestFocus) onRequestedFocusApplied()
        }
    }
    TuneFlowActionSurface(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .focusRequester(requester),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun VideoControlIconButton(
    iconResId: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    stateDescription: String? = null,
    requestFocusId: Long = 0L,
    requestFocus: Boolean = false,
    onRequestedFocusApplied: () -> Unit = {},
) {
    val requester = remember { FocusRequester() }
    val requestsOwnFocus = requestFocusId > 0L || requestFocus
    LaunchedEffect(requestFocusId, requestFocus) {
        if (requestsOwnFocus) {
            runCatching { requester.requestFocus() }
            if (requestFocus) onRequestedFocusApplied()
        }
    }
    TuneFlowActionSurface(
        onClick = onClick,
        enabled = enabled,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        modifier =
            modifier
                .size(width = 56.dp, height = 46.dp)
                .semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                    if (stateDescription != null) {
                        this.stateDescription = stateDescription
                    }
                }
                .then(if (requestsOwnFocus) Modifier.focusRequester(requester) else Modifier),
    ) {
        Icon(
            painter = painterResource(iconResId),
            contentDescription = null,
            modifier = Modifier.size(30.dp),
            tint = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatVideoDuration(durationMs: Long): String {
    val seconds = (durationMs / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(seconds / 60L, seconds % 60L)
}

private fun formatVideoViewCount(viewCount: Long): String = "${NumberFormat.getIntegerInstance().format(viewCount.coerceAtLeast(0L))} views"
