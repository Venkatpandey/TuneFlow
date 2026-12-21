package com.tuneflow.feature.video

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface PreferredVideoServiceHealth {
    data object Disabled : PreferredVideoServiceHealth

    data object Reachable : PreferredVideoServiceHealth

    data object Incompatible : PreferredVideoServiceHealth

    data object Unavailable : PreferredVideoServiceHealth
}

suspend fun checkPreferredVideoServiceHealth(
    baseUrl: String,
    client: OkHttpClient = sharedHealthClient,
): PreferredVideoServiceHealth {
    val serviceUrl = preferredVideoServiceHttpUrl(baseUrl) ?: return PreferredVideoServiceHealth.Disabled
    val request =
        Request.Builder()
            .url(serviceUrl.newBuilder().addPathSegment("healthz").build())
            .header("Accept", "application/json")
            .get()
            .build()
    return try {
        withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                val body = runCatching { response.peekBody(MAX_HEALTH_BODY_BYTES).string() }.getOrNull()
                classifyPreferredVideoServiceHealth(response.code, body)
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: IOException) {
        PreferredVideoServiceHealth.Unavailable
    } catch (_: IllegalArgumentException) {
        PreferredVideoServiceHealth.Unavailable
    }
}

internal fun classifyPreferredVideoServiceHealth(
    status: Int,
    body: String?,
): PreferredVideoServiceHealth {
    val envelope = body?.let { runCatching { HealthJson.decodeFromString<HealthEnvelope>(it) }.getOrNull() }
    val tuneFlowEnvelope = envelope?.takeIf { it.apiVersion == API_VERSION }
    return when {
        status == 200 && tuneFlowEnvelope?.status == "ok" -> PreferredVideoServiceHealth.Reachable
        tuneFlowEnvelope != null -> PreferredVideoServiceHealth.Unavailable
        status in 502..504 -> PreferredVideoServiceHealth.Unavailable
        else -> PreferredVideoServiceHealth.Incompatible
    }
}

private val sharedHealthClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(5_000L, TimeUnit.MILLISECONDS)
        .readTimeout(5_000L, TimeUnit.MILLISECONDS)
        .writeTimeout(5_000L, TimeUnit.MILLISECONDS)
        .callTimeout(10_000L, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

private const val API_VERSION = "v1"
private const val MAX_HEALTH_BODY_BYTES = 16L * 1024L
private val HealthJson = Json { ignoreUnknownKeys = true }

@Serializable
private data class HealthEnvelope(
    val apiVersion: String,
    val status: String? = null,
    val error: HealthError? = null,
)

@Serializable
private data class HealthError(
    val code: String? = null,
    val message: String? = null,
)
