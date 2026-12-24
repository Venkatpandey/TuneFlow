package com.tuneflow.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadePreferenceTest {
    @Test
    fun `off is the default preference`() {
        assertEquals(0, CrossfadePreference.fromDurationMs(0).durationMs)
        assertEquals(CrossfadePreference.Off, CrossfadePreference.fromDurationMs(0))
    }

    @Test
    fun `duration resolution`() {
        assertEquals(CrossfadePreference.Short, CrossfadePreference.fromDurationMs(2_000))
        assertEquals(CrossfadePreference.Medium, CrossfadePreference.fromDurationMs(4_000))
        assertEquals(CrossfadePreference.Long, CrossfadePreference.fromDurationMs(8_000))
        assertEquals(CrossfadePreference.Off, CrossfadePreference.fromDurationMs(999))
        assertEquals(CrossfadePreference.Off, CrossfadePreference.fromDurationMs(-1))
    }
}
