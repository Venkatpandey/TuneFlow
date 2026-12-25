package com.tuneflow.core.player

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RAMP_STEP_MS = 50L

internal fun crossfadeEligible(
    currentIndex: Int,
    itemCount: Int,
    durationMs: Long,
    positionMs: Long,
    fadeMs: Int,
): Boolean =
    fadeMs > 0 &&
        itemCount > 1 &&
        currentIndex in 0 until itemCount - 1 &&
        durationMs > 0 &&
        positionMs >= 0 &&
        durationMs - positionMs <= fadeMs

class CrossfadeController(
    private val playerFactory: () -> ExoPlayer,
    private val scope: CoroutineScope,
    private val onTrackAdvanced: (Int) -> Unit,
    private val onActivePlayerChanged: (ExoPlayer) -> Unit,
) {
    private var durationMs: Int = 0
    private var primary: ExoPlayer? = null
    private var secondary: ExoPlayer? = null
    private var lead: ExoPlayer? = null
    private var nextDeck: ExoPlayer? = null
    private var queue: PlaybackQueue = PlaybackQueue()
    private var activeJob: Job? = null
    private var started = false

    val isActive: Boolean
        get() = started

    val activePlayer: ExoPlayer?
        get() = lead

    fun bind(primaryPlayer: ExoPlayer) {
        if (primary == null) {
            primary = primaryPlayer
            attachListener(primaryPlayer)
        }
        if (secondary == null) {
            secondary = playerFactory().also(::attachListener)
        }
        if (lead == null) {
            lead = primary
            nextDeck = secondary
        }
    }

    fun startQueue(
        primaryPlayer: ExoPlayer,
        newQueue: PlaybackQueue,
    ) {
        bind(primaryPlayer)
        activeJob?.cancel()
        activeJob = null
        queue = newQueue
        secondary?.stop()
        secondary?.clearMediaItems()
        lead = primary
        nextDeck = secondary
        started = false
        primary?.volume = 1f
    }

    fun setDurationMs(value: Int) {
        durationMs = value.coerceAtLeast(0)
        if (durationMs == 0) cancel()
    }

    fun tick(): Boolean {
        var didStart = false
        val currentLead = lead
        val deck = nextDeck
        if (currentLead != null && deck != null && durationMs > 0 && !started) {
            val nextIndex = queue.currentIndex + 1
            val eligible =
                nextIndex in queue.items.indices &&
                    currentLead.isPlaying &&
                    crossfadeEligible(
                        currentIndex = queue.currentIndex,
                        itemCount = queue.items.size,
                        durationMs = currentLead.duration,
                        positionMs = currentLead.currentPosition,
                        fadeMs = durationMs,
                    )
            if (eligible) {
                deck.stop()
                deck.clearMediaItems()
                deck.volume = 0f
                deck.playWhenReady = true
                deck.setMediaItem(queue.items[nextIndex].toMediaItem())
                deck.prepare()
                deck.play()

                started = true
                activeJob =
                    scope.launch {
                        val steps = (durationMs / RAMP_STEP_MS).toInt().coerceAtLeast(1)
                        for (step in 1..steps) {
                            val t = step.toFloat() / steps
                            currentLead.volume = 1f - t
                            deck.volume = t
                            delay(RAMP_STEP_MS)
                        }
                    }
                didStart = true
            }
        }
        return didStart
    }

    fun cancel(primaryPlayer: ExoPlayer? = null) {
        activeJob?.cancel()
        activeJob = null
        secondary?.stop()
        secondary?.clearMediaItems()
        started = false
        val restoredLead = primaryPlayer ?: primary
        lead = restoredLead
        nextDeck = secondary
        restoredLead?.volume = 1f
        restoredLead?.let(onActivePlayerChanged)
    }

    fun release() {
        activeJob?.cancel()
        activeJob = null
        secondary?.release()
        secondary = null
        started = false
    }

    private fun attachListener(player: ExoPlayer) {
        player.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED && started && player === lead) {
                        advance()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (player === secondary) {
                        scope.launch { cancel() }
                    }
                }
            },
        )
    }

    private fun advance() {
        val oldLead = lead ?: return
        val newLead = nextDeck ?: return
        val nextIndex = queue.currentIndex + 1
        activeJob?.cancel()
        activeJob = null
        oldLead.stop()
        oldLead.clearMediaItems()
        oldLead.volume = 1f
        newLead.volume = 1f
        lead = newLead
        nextDeck = oldLead
        started = false
        onTrackAdvanced(nextIndex)
        onActivePlayerChanged(newLead)
    }
}
