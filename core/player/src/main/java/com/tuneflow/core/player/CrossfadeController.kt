package com.tuneflow.core.player

import android.os.SystemClock
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val RAMP_STEP_MS = 50L
private const val HANDOFF_RAMP_MS = 250L
private const val HANDOFF_TIMEOUT_MS = 3_000L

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
) {
    private var durationMs: Int = 0
    private var secondary: ExoPlayer? = null
    private var activeJob: Job? = null
    private var started = false
    private var primary: ExoPlayer? = null

    val isActive: Boolean
        get() = started

    fun setDurationMs(value: Int) {
        durationMs = value.coerceAtLeast(0)
        if (durationMs == 0) cancel()
    }

    fun maybeStart(
        primary: ExoPlayer,
        queue: PlaybackQueue,
    ) {
        if (started || queue.items.isEmpty() || !primary.isPlaying) return
        val eligible =
            crossfadeEligible(
                currentIndex = queue.currentIndex,
                itemCount = queue.items.size,
                durationMs = primary.duration,
                positionMs = primary.currentPosition,
                fadeMs = durationMs,
            )
        if (!eligible) return

        this.primary = primary
        val deck =
            secondary ?: playerFactory().also { newDeck ->
                newDeck.addListener(
                    object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            scope.launch { cancel() }
                        }
                    },
                )
                secondary = newDeck
            }
        deck.stop()
        deck.clearMediaItems()
        deck.volume = 0f
        deck.playWhenReady = true
        deck.setMediaItem(queue.items[queue.currentIndex + 1].toMediaItem())
        deck.prepare()
        deck.play()

        started = true
        activeJob =
            scope.launch {
                val steps = (durationMs / RAMP_STEP_MS).toInt().coerceAtLeast(1)
                for (step in 1..steps) {
                    val t = step.toFloat() / steps
                    primary.volume = 1f - t
                    deck.volume = t
                    delay(RAMP_STEP_MS)
                }
            }
    }

    fun onPrimaryTransitioned(primary: ExoPlayer) {
        val deck = secondary
        if (!started || deck == null) {
            cancel(primary)
            return
        }

        activeJob?.cancel()
        activeJob =
            scope.launch {
                awaitPrimaryReady(primary)
                primary.playWhenReady = true
                primary.seekTo(deck.currentPosition.coerceAtLeast(0L))

                val steps = (HANDOFF_RAMP_MS / RAMP_STEP_MS).toInt().coerceAtLeast(1)
                for (step in 1..steps) {
                    val t = step.toFloat() / steps
                    primary.volume = t
                    deck.volume = 1f - t
                    delay(RAMP_STEP_MS)
                }

                primary.volume = 1f
                deck.stop()
                deck.clearMediaItems()
                started = false
            }
    }

    fun cancel(primary: ExoPlayer? = null) {
        activeJob?.cancel()
        activeJob = null
        secondary?.let { deck ->
            deck.stop()
            deck.clearMediaItems()
        }
        started = false
        (primary ?: this.primary)?.volume = 1f
        this.primary = null
    }

    fun release() {
        activeJob?.cancel()
        activeJob = null
        secondary?.release()
        secondary = null
        started = false
    }

    private suspend fun awaitPrimaryReady(primary: ExoPlayer) {
        val deadline = SystemClock.uptimeMillis() + HANDOFF_TIMEOUT_MS
        while (isActive && (primary.playbackState != Player.STATE_READY || !primary.playWhenReady)) {
            if (SystemClock.uptimeMillis() >= deadline) return
            delay(20L)
        }
    }
}
