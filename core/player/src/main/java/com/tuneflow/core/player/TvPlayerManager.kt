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
    var onSessionPlayerChanged: ((Player) -> Unit)? = null
    private val crossfadeController =
        CrossfadeController(
            playerFactory = { createPlayer(handleAudioFocus = false) },
            scope = scope,
            onTrackAdvanced = ::onCrossfadeTrackAdvanced,
            onActivePlayerChanged = ::onCrossfadeActivePlayerChanged,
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
                        if (crossfadeDurationMs > 0) {
                            updatePlaybackStatus()
                            return
                        }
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
                        if (crossfadeDurationMs > 0) {
                            updatePlaybackStatus()
                            return
                        }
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
                        if (crossfadeDurationMs > 0) {
                            if (!playWhenReady && crossfadeController.activePlayer === exo) {
                                expectedToPlay = false
                                crossfadeController.cancel(exo)
                            }
                            updatePlaybackStatus()
                            return
                        }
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
                        if (crossfadeDurationMs > 0) {
                            updatePlaybackStatus()
                            return
                        }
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
                        updatePlaybackStatus()
                        persist()
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        if (crossfadeDurationMs > 0) {
                            updatePlaybackStatus()
                            return
                        }
                        _queue.update { it.seek(exo.currentPosition) }
                        updateQueueIndex(exo.currentMediaItemIndex)
                        updatePlaybackStatus()
                        if (shouldPersistOnPositionDiscontinuity(reason)) {
                            persist()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (crossfadeDurationMs > 0) {
                            pauseCurrentListen()
                            lastError = error
                            crossfadeController.cancel(exo)
                            _isPlaying.value = false
                            updatePlaybackStatus()
                            return
                        }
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
        val wasEnabled = isCrossfadeEnabled()
        crossfadeDurationMs = durationMs
        crossfadeController.setDurationMs(durationMs)
        if (durationMs > 0) {
            crossfadeController.bind(player)
            if (!wasEnabled && _queue.value.items.isNotEmpty()) {
                val wasPlaying = _isPlaying.value || player.playWhenReady
                preparePrimaryForCrossfade(
                    index = _queue.value.currentIndex,
                    playWhenReady = wasPlaying,
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                )
            }
        } else if (wasEnabled) {
            val wasPlaying = _isPlaying.value || activeDeck().playWhenReady
            val positionMs = activeDeck().currentPosition.coerceAtLeast(0L)
            crossfadeController.cancel(player)
            rebuildPrimaryForGapless(wasPlaying, positionMs)
        }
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

        if (isCrossfadeEnabled()) {
            crossfadeController.bind(player)
            player.playWhenReady = playWhenReady
            if (!playWhenReady) player.stop()
            queue.currentItem?.let { player.setMediaItem(it.toMediaItem()) }
            player.repeatMode = Player.REPEAT_MODE_OFF
            if (playWhenReady) {
                player.prepare()
                player.play()
                scheduleFallbackMonitor()
            } else {
                player.pause()
            }
            crossfadeController.startQueue(player, queue)
        } else {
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
        }
        updatePlaybackStatus()
        persist()
    }

    override fun play() {
        if (_queue.value.items.isEmpty()) return
        lastError = null
        expectedToPlay = true
        if (isCrossfadeEnabled()) {
            val active = crossfadeController.activePlayer
            if (active != null && active !== player) {
                active.play()
            } else {
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
        } else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
        scheduleFallbackMonitor()
        restartCrossfadePolling()
        updatePlaybackStatus()
    }

    override fun pause() {
        pauseCurrentListen()
        expectedToPlay = false
        if (isCrossfadeEnabled()) {
            val positionMs = activeDeck().currentPosition.coerceAtLeast(0L)
            crossfadeController.cancel(player)
            if (_queue.value.items.isNotEmpty()) {
                preparePrimaryForCrossfade(
                    index = _queue.value.currentIndex,
                    playWhenReady = false,
                    positionMs = positionMs,
                )
            }
            cancelFallbackMonitor()
            updatePlaybackStatus()
            persist()
            return
        }
        crossfadeController.cancel(player)
        player.pause()
        cancelFallbackMonitor()
        updatePlaybackStatus()
        persist()
    }

    override fun seekTo(positionMs: Long) {
        if (isCrossfadeEnabled()) {
            val playWhenReady = activeDeck().playWhenReady
            crossfadeController.cancel(player)
            if (_queue.value.items.isNotEmpty()) {
                preparePrimaryForCrossfade(
                    index = _queue.value.currentIndex,
                    playWhenReady = playWhenReady,
                    positionMs = positionMs,
                )
            }
            player.seekTo(positionMs)
            _queue.update { it.seek(positionMs) }
            updatePlaybackStatus()
            return
        }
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

        val clamped = index.coerceIn(0, queue.items.lastIndex)
        listenSessionTracker.reset()
        lastError = null
        expectedToPlay = playWhenReady
        crossfadeController.cancel(player)
        _queue.value = queue.copy(currentIndex = clamped, currentPositionMs = 0L)

        if (isCrossfadeEnabled()) {
            preparePrimaryForCrossfade(clamped, playWhenReady)
        } else {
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
        }
        updatePlaybackStatus()
        persist()
    }

    override fun retryCurrent() {
        if (_queue.value.items.isEmpty()) return
        lastError = null
        expectedToPlay = true
        if (isCrossfadeEnabled()) {
            preparePrimaryForCrossfade(_queue.value.currentIndex, true)
        } else {
            crossfadeController.cancel(player)
            if (player.playbackState == Player.STATE_IDLE) {
                player.prepare()
            }
            player.playWhenReady = true
            player.play()
        }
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
        val queue = _queue.value
        if (queue.items.isEmpty()) return
        listenSessionTracker.reset()
        lastError = null
        expectedToPlay = player.playWhenReady || _isPlaying.value
        if (isCrossfadeEnabled()) {
            val target = (queue.currentIndex + 1).coerceAtMost(queue.items.lastIndex)
            crossfadeController.cancel(player)
            _queue.value = queue.copy(currentIndex = target, currentPositionMs = 0L)
            preparePrimaryForCrossfade(target, expectedToPlay)
            scheduleFallbackMonitor()
            updatePlaybackStatus()
            persist()
            return
        }
        crossfadeController.cancel(player)
        player.seekToNextMediaItem()
        updateQueueIndex(player.currentMediaItemIndex)
        scheduleFallbackMonitor()
        updatePlaybackStatus()
        persist()
    }

    override fun previous() {
        val queue = _queue.value
        if (queue.items.isEmpty()) return
        listenSessionTracker.reset()
        lastError = null
        expectedToPlay = player.playWhenReady || _isPlaying.value
        if (isCrossfadeEnabled()) {
            val target = (queue.currentIndex - 1).coerceAtLeast(0)
            crossfadeController.cancel(player)
            _queue.value = queue.copy(currentIndex = target, currentPositionMs = 0L)
            preparePrimaryForCrossfade(target, expectedToPlay)
            scheduleFallbackMonitor()
            updatePlaybackStatus()
            persist()
            return
        }
        crossfadeController.cancel(player)
        player.seekToPreviousMediaItem()
        updateQueueIndex(player.currentMediaItemIndex)
        scheduleFallbackMonitor()
        updatePlaybackStatus()
        persist()
    }

    override fun currentPositionMs(): Long = activeDeck().currentPosition.coerceAtLeast(0L)

    override fun durationMs(): Long = activeDeck().duration.coerceAtLeast(0L)

    override fun cyclePlaybackMode() {
        when (_playbackMode.value) {
            PlaybackMode.Default -> {
                val queue = _queue.value
                if (queue.items.isEmpty()) return

                crossfadeController.cancel(player)
                val currentItem = queue.currentItem
                val remainingItems = queue.items.filterIndexed { index, _ -> index != queue.currentIndex }.shuffled()
                val reorderedItems = listOfNotNull(currentItem) + remainingItems
                val currentPositionMs = activeDeck().currentPosition.coerceAtLeast(0L)

                _queue.value = queue.copy(items = reorderedItems, currentIndex = 0, currentPositionMs = currentPositionMs)
                if (isCrossfadeEnabled()) {
                    preparePrimaryForCrossfade(0, expectedToPlay || _isPlaying.value, currentPositionMs)
                } else {
                    player.setMediaItems(reorderedItems.map { it.toMediaItem() }, 0, currentPositionMs)
                    player.repeatMode = Player.REPEAT_MODE_OFF
                    player.prepare()
                    if (expectedToPlay || _isPlaying.value) {
                        player.playWhenReady = true
                        player.play()
                    }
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

    private fun isCrossfadeEnabled(): Boolean = crossfadeDurationMs > 0

    private fun activeDeck(): ExoPlayer = if (isCrossfadeEnabled()) crossfadeController.activePlayer ?: player else player

    private fun onCrossfadeTrackAdvanced(index: Int) {
        _queue.update { queue ->
            if (index in queue.items.indices) {
                queue.copy(currentIndex = index, currentPositionMs = 0L)
            } else {
                queue
            }
        }
        endCurrentListen()
        cancelFallbackMonitor()
        listenSessionTracker.onMediaChanged(
            trackId = _queue.value.items.getOrNull(index)?.id,
            forceNewSession = true,
        )
        if (activeDeck().isPlaying) startCurrentListen()
        updatePlaybackStatus()
        persist()
    }

    private fun onCrossfadeActivePlayerChanged(activePlayer: ExoPlayer) {
        onSessionPlayerChanged?.invoke(activePlayer)
        _crossfadeTarget.value = null
        _isPlaying.value = activePlayer.isPlaying
        updatePlaybackStatus()
    }

    private fun preparePrimaryForCrossfade(
        index: Int,
        playWhenReady: Boolean,
        positionMs: Long = 0L,
    ) {
        val queue = _queue.value
        val item = queue.items.getOrNull(index) ?: return
        crossfadeController.cancel(player)
        player.stop()
        player.clearMediaItems()
        player.playWhenReady = playWhenReady
        player.setMediaItem(item.toMediaItem(), positionMs)
        if (playWhenReady) {
            player.prepare()
            player.play()
            scheduleFallbackMonitor()
        } else {
            player.prepare()
            player.pause()
        }
        crossfadeController.startQueue(player, queue)
    }

    private fun rebuildPrimaryForGapless(
        playWhenReady: Boolean,
        positionMs: Long = player.currentPosition.coerceAtLeast(0L),
    ) {
        val queue = _queue.value
        if (queue.items.isEmpty()) return
        player.stop()
        player.clearMediaItems()
        player.playWhenReady = playWhenReady
        player.setMediaItems(queue.items.map { it.toMediaItem() }, queue.currentIndex, positionMs)
        player.repeatMode = if (_playbackMode.value == PlaybackMode.Loop) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        if (playWhenReady) {
            player.prepare()
            player.play()
            scheduleFallbackMonitor()
        } else {
            player.prepare()
            player.pause()
        }
        updatePlaybackStatus()
        persist()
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

        crossfadeController.bind(player)
        crossfadePollJob =
            scope.launch {
                while (isActive) {
                    if (crossfadeController.tick()) {
                        val queue = _queue.value
                        _crossfadeTarget.value = queue.items.getOrNull(queue.currentIndex + 1)
                    }
                    val active = crossfadeController.activePlayer
                    if (active != null) {
                        _isPlaying.value = active.isPlaying
                        expectedToPlay = active.playWhenReady
                        updatePlaybackStatus()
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
        val updatedQueue = queue.copy(items = updatedItems, currentPositionMs = activeDeck().currentPosition.coerceAtLeast(0L))

        _queue.value = updatedQueue
        lastError = null
        if (isCrossfadeEnabled()) {
            preparePrimaryForCrossfade(
                index = updatedQueue.currentIndex,
                playWhenReady = expectedToPlay,
                positionMs = updatedQueue.currentPositionMs,
            )
        } else {
            player.setMediaItems(updatedItems.map { it.toMediaItem() }, updatedQueue.currentIndex, updatedQueue.currentPositionMs)
            player.prepare()
            if (expectedToPlay) player.play()
        }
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
        val deck = activeDeck()
        val suppressionMessage =
            if (deck.playWhenReady && deck.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                "Playback is currently suppressed by the device."
            } else {
                null
            }

        _playbackStatus.value =
            PlaybackStatus(
                phase =
                    when (deck.playbackState) {
                        Player.STATE_BUFFERING -> PlaybackPhase.Buffering
                        Player.STATE_READY -> PlaybackPhase.Ready
                        Player.STATE_ENDED -> PlaybackPhase.Ended
                        else -> PlaybackPhase.Idle
                    },
                currentIndex = _queue.value.currentIndex,
                expectedToPlay = expectedToPlay || deck.playWhenReady,
                errorCategory = lastError?.errorCodeName,
                errorMessage = lastError?.localizedMessage ?: suppressionMessage,
            )
    }

    private fun persist() {
        scope.launch {
            queueStore.save(
                _queue.value.copy(currentPositionMs = activeDeck().currentPosition.coerceAtLeast(0L)),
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
