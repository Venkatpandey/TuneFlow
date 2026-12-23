package com.tuneflow.feature.video

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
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

    @Test
    fun gatewayErrorStatusIsUnavailable() {
        assertEquals(
            PreferredVideoServiceHealth.Unavailable,
            classifyPreferredVideoServiceHealth(502, null),
        )
    }

    @Test
    fun blankOrUnsupportedUrlIsDisabled() =
        runTest {
            assertEquals(PreferredVideoServiceHealth.Disabled, checkPreferredVideoServiceHealth(""))
            assertEquals(PreferredVideoServiceHealth.Disabled, checkPreferredVideoServiceHealth("ftp://192.168.1.10:8090"))
        }

    @Test
    fun healthyEndpointResolvesFromBasePathPrefix() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"apiVersion":"v1","status":"ok"}"""))
                server.start()

                val result = checkPreferredVideoServiceHealth(server.url("/prefix/").toString())

                assertEquals(PreferredVideoServiceHealth.Reachable, result)
                assertEquals("/prefix/healthz", server.takeRequest().path)
            }
        }

    @Test
    fun nonEnvelopeHttpResponseIsIncompatible() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setResponseCode(404))
                server.start()

                assertEquals(
                    PreferredVideoServiceHealth.Incompatible,
                    checkPreferredVideoServiceHealth(server.url("/").toString()),
                )
            }
        }

    @Test
    fun connectionFailureIsUnavailable() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
                server.start()

                assertEquals(
                    PreferredVideoServiceHealth.Unavailable,
                    checkPreferredVideoServiceHealth(server.url("/").toString()),
                )
            }
        }
}
