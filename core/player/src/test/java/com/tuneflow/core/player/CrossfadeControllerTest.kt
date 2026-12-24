package com.tuneflow.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadeControllerTest {
    @Test
    fun `crossfade ineligible when disabled`() {
        assertFalse(crossfadeEligible(currentIndex = 0, itemCount = 2, durationMs = 10_000, positionMs = 9_000, fadeMs = 0))
    }

    @Test
    fun `crossfade eligible near end of track with a next item`() {
        assertTrue(crossfadeEligible(currentIndex = 0, itemCount = 2, durationMs = 10_000, positionMs = 9_000, fadeMs = 2_000))
    }

    @Test
    fun `crossfade ineligible on last item`() {
        assertFalse(crossfadeEligible(currentIndex = 1, itemCount = 2, durationMs = 10_000, positionMs = 9_000, fadeMs = 2_000))
    }

    @Test
    fun `crossfade ineligible without known duration`() {
        assertFalse(crossfadeEligible(currentIndex = 0, itemCount = 2, durationMs = 0, positionMs = 0, fadeMs = 2_000))
    }
}
