package com.tuneflow.core.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val CROSSFADE_POLL_INTERVAL_MS = 100L

@Suppress("TooManyFunctions")
class TvPlayerManager(
    context: Context,
    private val queueStore: QueueStore,
    scrobbleReporter: ScrobbleReporter = NoOpScrobbleReporter,
) : PlaybackController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val appContext = context.applicationContext
    private var lastError: PlaybackException? = null
    private var expectedToPlay = false
    private var fallbackMonitorJob: Job? = null
    private var crossfadePollJob: Job? = null
    private var crossfadeDurationMs = 0
    private val _crossfadeTarget = MutableStateFlow<QueueItem?>(null)
    private val crossfadeController =
        CrossfadeController(
            playerFactory = { createPlayer(handleAudioFocus = false) },
            scope = scope,
            onCancelled = { _crossfadeTarget.value = null },
        )
    private val listenSessionTracker = ListenSessionTracker(scope, scrobbleReporter)

    private val _queue = MutableStateFlow(PlaybackQueue())
    override val queue: StateFlow<PlaybackQueue> = _queue.asStateFlow()
    override val crossfadeTarget: StateFlow<QueueItem?> = _crossfadeTarget.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playbackStatus = MutableStateFlow(PlaybackStatus())
    override val playbackStatus: StateFlow<PlaybackStatus> = _playbackStatus.asStateFlow()

    private val _playbackMode = MutableStateFlow(PlaybackMode.Default)
    override val playbackMode: StateFlow<PlaybackMode> = _playbackMode.asStateFlow()

    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    val player: ExoPlayer =
        createPlayer().also { exo ->
            exo.playWhenReady = true
            exo.addListener(
                object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _isPlaying.value = isPlaying
                        if (isPlaying) {
                            startCurrentListen()
                            lastError = null
                            cancelFallbackMonitor()
                        } else if (expectedToPlay) {
                            pauseCurrentListen()
                            scheduleFallbackMonitor()
                        } else {
                            pauseCurrentListen()
                        }
                        updatePlaybackStatus()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> {
                                pauseCurrentListen()
                                if (expectedToPlay) scheduleFallbackMonitor()
                            }
                            Player.STATE_READY -> {
                                lastError = null
                                if (exo.isPlaying) {
                                    startCurrentListen()
                                    cancelFallbackMonitor()
                                } else if (expectedToPlay) {
                                    pauseCurrentListen()
                                    scheduleFallbackMonitor()
                                }
                            }
                            Player.STATE_ENDED -> {
                                endCurrentListen()
                                if (!crossfadeController.isActive && _playbackMode.value != PlaybackMode.Loop) {
                                    expectedToPlay = false
                                    cancelFallbackMonitor()
                                }
                            }
                            Player.STATE_IDLE -> {
                                pauseCurrentListen()
                                crossfadeController.cancel(exo)
                                if (expectedToPlay) scheduleFallbackMonitor()
                            }
                        }
                        updateQueueIndex(exo.currentMediaItemIndex)
                        updatePlaybackStatus()
                    }

                    override fun onPlayWhenReadyChanged(
                        playWhenReady: Boolean,
                        reason: Int,
                    ) {
                        if (!playWhenReady) {
                            crossfadeController.cancel(exo)
                        }
                        if (!playWhenReady && !exo.isPlaying) {
                            pauseCurrentListen()
                            expectedToPlay = false
                            cancelFallbackMonitor()
                        }
                        updatePlaybackStatus()
                    }

                    override fun onMediaItemTransition(
                        mediaItem: MediaItem?,
                        reason: Int,
                    ) {
                        lastError = null
                        if (reason.isNaturalTransition()) {
                            endCurrentListen()
                        }
                        updateQueueIndex(exo.currentMediaItemIndex)
                        listenSessionTracker.onMediaChanged(
                            trackId = mediaItem?.mediaId,
                            forceNewSession = reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
                        )
                        if (exo.isPlaying) {
                            startCurrentListen()
                        }
                        if (expectedToPlay) {
                            scheduleFallbackMonitor()
                        }
                        if (crossfadeController.isActive && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                            crossfadeController.onPrimaryTransitioned(exo)
                            _crossfadeTarget.value = null
                        }
                        updatePlaybackStatus()
                        persist()
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        _queue.update { it.seek(exo.currentPosition) }
                        updateQueueIndex(exo.currentMediaItemIndex)
                        updatePlaybackStatus()
                        if (shouldPersistOnPositionDiscontinuity(reason)) {
                            persist()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        pauseCurrentListen()
                        lastError = error
                        crossfadeController.cancel(exo)
                        if (!tryFallbackForCurrentItem()) {
                            _isPlaying.value = false
                            cancelFallbackMonitor()
                        }
                        updatePlaybackStatus()
                    }
                },
            )
            // NOTE: Do NOT call updatePlaybackStatus() here.
            // The `player` val is not yet assigned when this .also{} block runs,
            // so updatePlaybackStatus() would NPE on player.playWhenReady (API 25).
            // The initial PlaybackStatus() default value is already correct.
        }

    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    private fun createPlayer(handleAudioFocus: Boolean = true): ExoPlayer =
        ExoPlayer.Builder(
            appContext,
            DefaultRenderersFactory(appContext)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true),
        )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { exo ->
                exo.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    handleAudioFocus,
                )
            }

    fun setCrossfadeDurationMs(durationMs: Int) {
        crossfadeDurationMs = durationMs
        crossfadeController.setDurationMs(durationMs)
        restartCrossfadePolling()
    }

    suspend fun restore() {
        val restored =
            queueStore.queueFlow
                .mapNotNullOnce()
                ?: return

        if (restored.items.isNotEmpty()) {
            _queue.value = restored
            player.setMediaItems(restored.items.map { it.toMediaItem() }, restored.currentIndex, restored.currentPositionMs)
            player.prepare()
            updatePlaybackStatus()
            restartCrossfadePolling()
        }
    }

    override fun playQueue(
        items: List<QueueItem>,
        startIndex: Int,
        sourcePlaylistId: String?,
        sourcePlaylistName: String?,
        playWhenReady: Boolean,
    ) {
        if (items.isEmpty()) return

        crossfadeController.cancel(player)
        listenSessionTracker.reset()
        val queue = PlaybackQueue().replace(items, startIndex, sourcePlaylistId, sourcePlaylistName)
        _queue.value = queue
        lastError = null
        expectedToPlay = playWhenReady

        val mediaItems = items.map { it.toMediaItem() }
        player.playWhenReady = playWhenReady
        if (!playWhenReady) player.stop()
        player.setMediaItems(mediaItems, queue.currentIndex, 0L)
        player.repeatMode = Player.REPEAT_MODE_OFF
        if (playWhenReady) {
            player.prepare()
            player.play()
            scheduleFallbackMonitor()
        } else {
            player.pause()
        }
        updatePlaybackStatus()
        persist()
    }

    override fun play() {
        if (_queue.value.items.isEmpty()) return
        lastError = null
        expectedToPlay = true
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
        scheduleFallbackMonitor()
        restartCrossfadePolling()
        updatePlaybackStatus()
    }

    override fun pause() {
        pauseCurrentListen()
        expectedToPlay = false
        crossfadeController.cancel(player)
        player.pause()
        cancelFallbackMonitor()
        updatePlaybackStatus()
        persist()
    }

    override fun seekTo(positionMs: Long) {
        crossfadeController.cancel(player)
        player.seekTo(positionMs)
        _queue.update { it.seek(positionMs) }
        updatePlaybackStatus()
    }

    override fun playFromIndex(
        index: Int,
        playWhenReady: Boolean,
    ) {
        val queue = _queue.value
        if (queue.items.isEmpty()) return

        crossfadeController.cancel(player)
        val clamped = index.coerceIn(0, queue.items.lastIndex)
        listenSessionTracker.reset()
        lastError = null
        expectedToPlay = playWhenReady
        player.playWhenReady = playWhenReady
        if (!playWhenReady) player.stop()
        player.seekToDefaultPosition(clamped)
        if (playWhenReady && player.playbackState == Player.STATE_IDLE) {
            player.prepare()
        }
        if (playWhenReady) {
            player.play()
            scheduleFallbackMonitor()
        } else {
            player.pause()
        }
        updateQueueIndex(clamped)
        updatePlaybackStatus()
        persist()
    }

    override fun retryCurrent() {
        if (_queue.value.items.isEmpty()) return
        lastError = null
        expectedToPlay = true
        crossfadeController.cancel(player)
        if (player.playbackState == Player.STATE_IDLE) {
            player.prepare()
        }
        player.playWhenReady = true
        player.play()
        scheduleFallbackMonitor()
        updatePlaybackStatus()
    }

    override fun stopAndClear() {
        listenSessionTracker.reset()
        expectedToPlay = false
        lastError = null
        crossfadeController.cancel(player)
        cancelFallbackMonitor()
        player.pause()
        player.stop()
        player.clearMediaItems()
        _queue.value = PlaybackQueue()
        _isPlaying.value = false
        _playbackStatus.value = PlaybackStatus()
        _playbackMode.value = PlaybackMode.Default
        player.repeatMode = Player.REPEAT_MODE_OFF
        scope.launch {
            queueStore.clear()
        }
    }

    override fun next() {
        listenSessionTracker.reset()
        lastError = null
        expectedToPlay = player.playWhenReady || _isPlaying.value
        crossfadeController.cancel(player)
        player.seekToNextMediaItem()
        updateQueueIndex(player.currentMediaItemIndex)
        scheduleFallbackMonitor()
        updatePlaybackStatus()
        persist()
    }

    override fun previous() {
        listenSessionTracker.reset()
        lastError = null
        expectedToPlay = player.playWhenReady || _isPlaying.value
        crossfadeController.cancel(player)
        player.seekToPreviousMediaItem()
        updateQueueIndex(player.currentMediaItemIndex)
        scheduleFallbackMonitor()
        updatePlaybackStatus()
        persist()
    }

    override fun currentPositionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    override fun durationMs(): Long = player.duration.coerceAtLeast(0L)

    override fun cyclePlaybackMode() {
        when (_playbackMode.value) {
            PlaybackMode.Default -> {
                val queue = _queue.value
                if (queue.items.isEmpty()) return

                crossfadeController.cancel(player)
                val currentItem = queue.currentItem
                val remainingItems = queue.items.filterIndexed { index, _ -> index != queue.currentIndex }.shuffled()
                val reorderedItems = listOfNotNull(currentItem) + remainingItems
                val currentPositionMs = player.currentPosition.coerceAtLeast(0L)

                _queue.value = queue.copy(items = reorderedItems, currentIndex = 0, currentPositionMs = currentPositionMs)
                player.setMediaItems(reorderedItems.map { it.toMediaItem() }, 0, currentPositionMs)
                player.repeatMode = Player.REPEAT_MODE_OFF
                player.prepare()
                if (expectedToPlay || _isPlaying.value) {
                    player.playWhenReady = true
                    player.play()
                }
                _playbackMode.value = PlaybackMode.Shuffle
                updatePlaybackStatus()
                persist()
            }

            PlaybackMode.Shuffle -> {
                _playbackMode.value = PlaybackMode.Loop
                player.repeatMode = Player.REPEAT_MODE_ALL
                updatePlaybackStatus()
                persist()
            }

            PlaybackMode.Loop -> {
                _playbackMode.value = PlaybackMode.Default
                player.repeatMode = Player.REPEAT_MODE_OFF
                updatePlaybackStatus()
                persist()
            }
        }
    }

    fun release() {
        listenSessionTracker.reset()
        cancelFallbackMonitor()
        crossfadeController.release()
        persist()
        player.release()
    }

    fun setScrobbleReporter(reporter: ScrobbleReporter) {
        listenSessionTracker.setReporter(reporter)
        if (player.isPlaying) startCurrentListen()
    }

    private fun startCurrentListen() {
        val track = _queue.value.currentItem ?: return
        listenSessionTracker.onPlaying(track.id, track.durationMs)
    }

    private fun pauseCurrentListen() {
        _queue.value.currentItem?.let { listenSessionTracker.onPaused(it.id) }
    }

    private fun endCurrentListen() {
        listenSessionTracker.onEnded()
    }

    private fun Int.isNaturalTransition(): Boolean =
        this == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
            this == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT

    private fun scheduleFallbackMonitor() {
        cancelFallbackMonitor()

        val queueSnapshot = _queue.value
        val trackIndex = queueSnapshot.currentIndex
        val track = queueSnapshot.currentItem ?: return
        if (track.fallbackStreamUrl.isNullOrBlank()) return

        fallbackMonitorJob =
            scope.launch {
                delay(5_000L)
                if (!expectedToPlay) return@launch
                if (_queue.value.currentIndex != trackIndex) return@launch
                if (player.isPlaying) return@launch
                tryFallbackForCurrentItem()
                updatePlaybackStatus()
            }
    }

    private fun cancelFallbackMonitor() {
        fallbackMonitorJob?.cancel()
        fallbackMonitorJob = null
    }

    private fun restartCrossfadePolling() {
        crossfadePollJob?.cancel()
        crossfadePollJob = null
        if (crossfadeDurationMs <= 0) return

        crossfadePollJob =
            scope.launch {
                while (isActive) {
                    if (crossfadeController.maybeStart(player, _queue.value)) {
                        val queue = _queue.value
                        _crossfadeTarget.value = queue.items.getOrNull(queue.currentIndex + 1)
                    }
                    delay(CROSSFADE_POLL_INTERVAL_MS)
                }
            }
    }

    private fun tryFallbackForCurrentItem(): Boolean {
        crossfadeController.cancel(player)
        val queue = _queue.value
        val fallbackItem = queue.currentItem?.audioFallback(expectedToPlay) ?: return false
        val updatedItems = queue.items.mapIndexed { index, item -> if (index == queue.currentIndex) fallbackItem else item }
        val updatedQueue = queue.copy(items = updatedItems, currentPositionMs = player.currentPosition.coerceAtLeast(0L))

        _queue.value = updatedQueue
        lastError = null
        player.setMediaItems(updatedItems.map { it.toMediaItem() }, updatedQueue.currentIndex, updatedQueue.currentPositionMs)
        player.prepare()
        if (expectedToPlay) player.play()
        scheduleFallbackMonitor()
        persist()
        return true
    }

    private fun updateQueueIndex(index: Int) {
        _queue.update { queue ->
            if (queue.items.isEmpty()) {
                queue
            } else {
                queue.copy(
                    currentIndex = index.coerceIn(0, queue.items.lastIndex),
                    currentPositionMs = player.currentPosition.coerceAtLeast(0L),
                )
            }
        }
    }

    private fun updatePlaybackStatus() {
        val suppressionMessage =
            if (player.playWhenReady && player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                "Playback is currently suppressed by the device."
            } else {
                null
            }

        _playbackStatus.value =
            PlaybackStatus(
                phase =
                    when (player.playbackState) {
                        Player.STATE_BUFFERING -> PlaybackPhase.Buffering
                        Player.STATE_READY -> PlaybackPhase.Ready
                        Player.STATE_ENDED -> PlaybackPhase.Ended
                        else -> PlaybackPhase.Idle
                    },
                currentIndex = _queue.value.currentIndex,
                expectedToPlay = expectedToPlay || player.playWhenReady,
                errorCategory = lastError?.errorCodeName,
                errorMessage = lastError?.localizedMessage ?: suppressionMessage,
            )
    }

    private fun persist() {
        scope.launch {
            queueStore.save(
                _queue.value.copy(currentPositionMs = player.currentPosition.coerceAtLeast(0L)),
            )
        }
    }
}

internal fun QueueItem.toMediaItem(): MediaItem {
    val builder =
        MediaItem.Builder()
            .setUri(streamUrl)
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .build(),
            )
    resolvedStreamMimeType()?.let(builder::setMimeType)
    return builder.build()
}

internal fun QueueItem.resolvedStreamMimeType(): String? =
    streamMimeType?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        ?: when (streamFormatLabel.uppercase()) {
            "FLAC" -> FLAC_AUDIO_MIME_TYPE
            "MP3" -> MPEG_AUDIO_MIME_TYPE
            else -> null
        }

private suspend fun kotlinx.coroutines.flow.Flow<PlaybackQueue?>.mapNotNullOnce(): PlaybackQueue? {
    return first()
}

internal fun shouldPersistOnPositionDiscontinuity(reason: Int): Boolean {
    return reason == Player.DISCONTINUITY_REASON_SEEK
}

internal fun QueueItem.audioFallback(expectedToPlay: Boolean): QueueItem? {
    if (!expectedToPlay || fallbackStreamUrl.isNullOrBlank() || streamUrl == fallbackStreamUrl) return null
    return copy(
        streamUrl = fallbackStreamUrl,
        fallbackStreamUrl = null,
        streamFormatLabel = "MP3",
        streamBitrateLabel = "Max",
        streamMimeType = MPEG_AUDIO_MIME_TYPE,
    )
}
