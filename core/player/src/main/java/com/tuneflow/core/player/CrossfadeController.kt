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
private const val HANDOFF_TIMEOUT_MS = 3_000L
private const val SEEK_WAIT_TIMEOUT_MS = 500L
private const val ALIGN_TOLERANCE_MS = 60L
private const val ALIGN_MAX_ATTEMPTS = 3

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
    private val onCancelled: () -> Unit = {},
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
    ): Boolean {
        val eligible =
            !started &&
                queue.items.isNotEmpty() &&
                primary.isPlaying &&
                crossfadeEligible(
                    currentIndex = queue.currentIndex,
                    itemCount = queue.items.size,
                    durationMs = primary.duration,
                    positionMs = primary.currentPosition,
                    fadeMs = durationMs,
                )
        if (!eligible) return false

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
        return true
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
                alignToDeck(primary, deck)
                awaitPrimaryReady(primary)
                primary.volume = 1f
                deck.volume = 0f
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
        onCancelled()
    }

    fun release() {
        activeJob?.cancel()
        activeJob = null
        secondary?.release()
        secondary = null
        started = false
        onCancelled()
    }

    private suspend fun awaitPrimaryReady(primary: ExoPlayer) {
        val deadline = SystemClock.uptimeMillis() + HANDOFF_TIMEOUT_MS
        while (isActive && (primary.playbackState != Player.STATE_READY || !primary.playWhenReady || !primary.isPlaying)) {
            if (SystemClock.uptimeMillis() >= deadline) return
            delay(20L)
        }
    }

    private suspend fun alignToDeck(
        primary: ExoPlayer,
        deck: ExoPlayer,
    ) {
        repeat(ALIGN_MAX_ATTEMPTS) {
            awaitPrimaryReady(primary)
            val target = deck.currentPosition.coerceAtLeast(0L)
            primary.seekTo(target)
            awaitPrimaryPosition(primary, target)
            if (deck.currentPosition - primary.currentPosition <= ALIGN_TOLERANCE_MS) return
        }
    }

    private suspend fun awaitPrimaryPosition(
        primary: ExoPlayer,
        minPositionMs: Long,
    ) {
        val deadline = SystemClock.uptimeMillis() + SEEK_WAIT_TIMEOUT_MS
        while (isActive && primary.currentPosition < minPositionMs) {
            if (SystemClock.uptimeMillis() >= deadline) return
            delay(10L)
        }
    }
}
