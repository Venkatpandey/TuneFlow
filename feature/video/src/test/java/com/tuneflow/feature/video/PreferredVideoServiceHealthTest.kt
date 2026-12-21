package com.tuneflow.feature.video

import org.junit.Assert.assertEquals
import org.junit.Test

class PreferredVideoServiceHealthTest {
    @Test
    fun healthyTuneFlowServiceIsReachable() {
        assertEquals(
            PreferredVideoServiceHealth.Reachable,
            classifyPreferredVideoServiceHealth(200, """{"apiVersion":"v1","status":"ok"}"""),
        )
    }

    @Test
    fun tuneFlowErrorEnvelopeIsUnavailable() {
        assertEquals(
            PreferredVideoServiceHealth.Unavailable,
            classifyPreferredVideoServiceHealth(503, """{"apiVersion":"v1","error":{"code":"unavailable"}}"""),
        )
    }

    @Test
    fun unrelatedHttpResponseIsIncompatible() {
        assertEquals(
            PreferredVideoServiceHealth.Incompatible,
            classifyPreferredVideoServiceHealth(200, """{"hello":"world"}"""),
        )
        assertEquals(
            PreferredVideoServiceHealth.Incompatible,
            classifyPreferredVideoServiceHealth(404, null),
        )
    }

    @Test
    fun tuneFlowEnvelopeWithUnexpectedStatusIsUnavailable() {
        assertEquals(
            PreferredVideoServiceHealth.Unavailable,
            classifyPreferredVideoServiceHealth(200, """{"apiVersion":"v1","status":"degraded"}"""),
        )
    }
}
