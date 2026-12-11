package com.tuneflow.feature.video

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class VideoHistoryEntry(
    val trackId: String,
    val provider: String,
    val videoId: String,
    val title: String,
    val publisher: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val viewCount: Long,
    val mappingUpdatedAt: String,
    val lastPlayedAt: String,
)

sealed interface PreferredVideoLookupResult {
    data class Found(val video: VideoHistoryEntry) : PreferredVideoLookupResult

    data object Missing : PreferredVideoLookupResult

    data object BackendUnavailable : PreferredVideoLookupResult
}

data class PreferredVideoTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
)

interface PreferredVideoStore {
    val history: StateFlow<List<VideoHistoryEntry>>

    suspend fun lookup(track: PreferredVideoTrack): PreferredVideoLookupResult

    suspend fun savePreferredVideo(
        track: PreferredVideoTrack,
        candidate: VideoCandidate,
    ): Boolean

    suspend fun markPlayed(trackId: String): Boolean

    suspend fun deletePreferredVideo(trackId: String): Boolean

    suspend fun refreshHistory(limit: Int = 0): Boolean
}

class RemotePreferredVideoStore(
    baseUrl: String,
    private val client: OkHttpClient = defaultPreferredVideoClient(),
) : PreferredVideoStore {
    @Volatile
    private var serviceUrl: HttpUrl? = preferredVideoServiceHttpUrl(baseUrl)
    private val json = Json { ignoreUnknownKeys = true }
    private val _history = MutableStateFlow<List<VideoHistoryEntry>>(emptyList())
    override val history: StateFlow<List<VideoHistoryEntry>> = _history.asStateFlow()

    fun updateServiceUrl(baseUrl: String) {
        serviceUrl = preferredVideoServiceHttpUrl(baseUrl)
        _history.value = emptyList()
    }

    @Suppress("ReturnCount")
    override suspend fun lookup(track: PreferredVideoTrack): PreferredVideoLookupResult {
        val cached = _history.value.firstOrNull { it.trackId == track.trackId }
        if (cached != null) {
            return PreferredVideoLookupResult.Found(cached)
        }
        val request =
            preferredVideoRequestBuilder(track)?.get()?.build()
                ?: return PreferredVideoLookupResult.BackendUnavailable
        return executeSafely(request) { response ->
            when (response.code) {
                200 ->
                    PreferredVideoLookupResult.Found(
                        decodeVideoResponse(response),
                    )
                404 -> PreferredVideoLookupResult.Missing
                else -> PreferredVideoLookupResult.BackendUnavailable
            }
        } ?: PreferredVideoLookupResult.BackendUnavailable
    }

    override suspend fun savePreferredVideo(
        track: PreferredVideoTrack,
        candidate: VideoCandidate,
    ): Boolean {
        val payload =
            PreferredVideoWrite(
                provider = YOUTUBE_PROVIDER,
                videoId = candidate.videoId,
                title = candidate.title,
                publisher = candidate.publisher,
                thumbnailUrl = candidate.thumbnailUrl,
                durationMs = candidate.durationMs,
                viewCount = candidate.viewCount,
            )
        val request =
            preferredVideoRequestBuilder(track)
                ?.put(json.encodeToString(payload).toRequestBody(JSON_MEDIA_TYPE))
                ?.build()
                ?: return false
        if (executeVideoWrite(request)) return true
        return reconcileCommittedMapping(track, candidate.videoId)
    }

    private suspend fun reconcileCommittedMapping(
        track: PreferredVideoTrack,
        videoId: String,
    ): Boolean {
        val result = lookup(track)
        val found = result as? PreferredVideoLookupResult.Found ?: return false
        if (found.video.videoId != videoId) return false
        _history.value = updatedRemoteHistory(_history.value, found.video)
        return true
    }

    override suspend fun markPlayed(trackId: String): Boolean {
        val request =
            requestBuilder("v1", "tracks", trackId, "preferred-video", "played")
                ?.post(EMPTY_JSON_BODY)
                ?.build()
                ?: return false
        return executeVideoWrite(request)
    }

    override suspend fun deletePreferredVideo(trackId: String): Boolean {
        val request =
            requestBuilder("v1", "tracks", trackId, "preferred-video")?.delete()?.build()
                ?: return false
        return executeSafely(request) { response -> response.code == 204 || response.code == 404 } ?: false
    }

    @Suppress("ReturnCount")
    override suspend fun refreshHistory(limit: Int): Boolean {
        val sourceUrl = serviceUrl
        val builder = requestBuilder("v1", "videos", "recent")
        if (builder == null) {
            _history.value = emptyList()
            return false
        }
        val baseUrl = builder.build().url
        val refreshed = mutableListOf<VideoHistoryEntry>()
        var offset = 0
        do {
            val pageSize = if (limit > 0) minOf(HISTORY_PAGE_SIZE, limit - refreshed.size) else HISTORY_PAGE_SIZE
            val url =
                baseUrl.newBuilder()
                    .addQueryParameter("limit", pageSize.toString())
                    .addQueryParameter("offset", offset.toString())
                    .build()
            val page = fetchHistoryPage(builder.url(url).get().build()) ?: return false
            if (page.videos.size > pageSize || serviceUrl != sourceUrl) return false
            refreshed.addAll(page.videos)
            val nextOffset = page.nextOffset
            if (nextOffset == null) {
                val legacy = fetchLegacyHistoryIfNeeded(builder, baseUrl, page, limit, offset)
                if (serviceUrl != sourceUrl) return false
                if (legacy != null) {
                    refreshed.clear()
                    refreshed.addAll(legacy)
                }
                break
            }
            if (page.videos.isEmpty() || nextOffset != offset + page.videos.size) return false
            offset = nextOffset
        } while (limit <= 0 || refreshed.size < limit)
        _history.value = refreshed.distinctBy(VideoHistoryEntry::videoId).distinctBy(VideoHistoryEntry::trackId)
        return true
    }

    private suspend fun fetchLegacyHistoryIfNeeded(
        builder: Request.Builder,
        baseUrl: HttpUrl,
        page: RecentVideosResponse,
        limit: Int,
        offset: Int,
    ): List<VideoHistoryEntry>? {
        if (limit > 0 || offset != 0 || page.videos.size != HISTORY_PAGE_SIZE) return null
        // Older services omit pagination but support limit=0 for the complete history.
        val url = baseUrl.newBuilder().addQueryParameter("limit", "0").build()
        return fetchHistoryPage(
            builder.url(url).get().build(),
            MAX_LEGACY_HISTORY_RESPONSE_CHARACTERS,
        )?.videos
    }

    private suspend fun fetchHistoryPage(
        request: Request,
        maxResponseCharacters: Int = MAX_RESPONSE_CHARACTERS,
    ): RecentVideosResponse? =
        executeSafely(request) { response ->
            if (response.code != 200) return@executeSafely null
            val envelope = json.decodeFromString<RecentVideosResponse>(response.requireBody(maxResponseCharacters))
            require(envelope.apiVersion == API_VERSION) { "Unsupported API version." }
            require(envelope.videos.all(::isValidVideoResponse)) { "Invalid video response." }
            envelope
        }

    private suspend fun executeVideoWrite(request: Request): Boolean =
        executeSafely(request) { response ->
            if (response.code != 200) return@executeSafely false
            val video = decodeVideoResponse(response)
            _history.value = updatedRemoteHistory(_history.value, video)
            true
        } ?: false

    private fun requestBuilder(vararg pathSegments: String): Request.Builder? {
        val base = serviceUrl ?: return null
        val url =
            base.newBuilder().apply {
                pathSegments.forEach(::addPathSegment)
            }.build()
        return Request.Builder()
            .url(url)
            .header("Accept", "application/json")
    }

    private fun preferredVideoRequestBuilder(track: PreferredVideoTrack): Request.Builder? =
        requestBuilder("v1", "tracks", track.trackId, "preferred-video")?.let { request ->
            if (!track.hasReliableIdentity) {
                request
            } else {
                val url =
                    request.build().url.newBuilder()
                        .addQueryParameter("trackTitle", track.title)
                        .addQueryParameter("trackArtist", track.artist)
                        .addQueryParameter("trackDurationMs", track.durationMs.toString())
                        .build()
                request.url(url)
            }
        }

    private val PreferredVideoTrack.hasReliableIdentity: Boolean
        get() =
            title.isNotBlank() &&
                artist.isNotBlank() &&
                !artist.equals(UNKNOWN_ARTIST, ignoreCase = true) &&
                title.length <= MAXIMUM_TRACK_TEXT_LENGTH &&
                artist.length <= MAXIMUM_TRACK_TEXT_LENGTH &&
                durationMs > 0L

    private suspend fun <T> executeSafely(
        request: Request,
        transform: (Response) -> T,
    ): T? =
        try {
            withContext(Dispatchers.IO) {
                client.newCall(request).execute().use(transform)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        }

    private fun decodeVideoResponse(response: Response): VideoHistoryEntry {
        val envelope = json.decodeFromString<VideoResponse>(response.requireBody())
        require(envelope.apiVersion == API_VERSION) { "Unsupported API version." }
        require(isValidVideoResponse(envelope.preferredVideo)) { "Invalid video response." }
        return envelope.preferredVideo
    }
}

object UnavailablePreferredVideoStore : PreferredVideoStore {
    override val history: StateFlow<List<VideoHistoryEntry>> = MutableStateFlow(emptyList())

    override suspend fun lookup(track: PreferredVideoTrack) = PreferredVideoLookupResult.BackendUnavailable

    override suspend fun savePreferredVideo(
        track: PreferredVideoTrack,
        candidate: VideoCandidate,
    ) = false

    override suspend fun markPlayed(trackId: String) = false

    override suspend fun deletePreferredVideo(trackId: String) = false

    override suspend fun refreshHistory(limit: Int) = false
}

fun VideoHistoryEntry.toVideoCandidate(): VideoCandidate =
    VideoCandidate(
        videoId = videoId,
        title = title,
        publisher = publisher,
        thumbnailUrl = thumbnailUrl,
        durationMs = durationMs,
        musicCategory = true,
        viewCount = viewCount,
    )

internal fun updatedRemoteHistory(
    current: List<VideoHistoryEntry>,
    entry: VideoHistoryEntry,
): List<VideoHistoryEntry> =
    buildList {
        add(entry)
        current.filterTo(this) { it.videoId != entry.videoId && it.trackId != entry.trackId }
    }

private fun Response.requireBody(maxCharacters: Int = MAX_RESPONSE_CHARACTERS): String {
    val content = body?.string() ?: error("Response body is missing.")
    require(content.length <= maxCharacters) { "Response body is too large." }
    return content
}

private fun isValidVideoResponse(video: VideoHistoryEntry): Boolean =
    video.trackId.isNotBlank() &&
        video.provider == YOUTUBE_PROVIDER &&
        YOUTUBE_VIDEO_ID.matches(video.videoId) &&
        video.title.isNotBlank() &&
        video.publisher.isNotBlank() &&
        video.durationMs >= 0L &&
        video.viewCount >= 0L &&
        video.mappingUpdatedAt.isNotBlank() &&
        video.lastPlayedAt.isNotBlank() &&
        (video.thumbnailUrl == null || video.thumbnailUrl.toHttpUrlOrNull() != null)

private fun preferredVideoServiceHttpUrl(baseUrl: String): HttpUrl? =
    normalizePreferredVideoServiceUrl(baseUrl)
        ?.takeIf(String::isNotEmpty)
        ?.plus("/")
        ?.toHttpUrlOrNull()

private fun defaultPreferredVideoClient(): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(5_000L, TimeUnit.MILLISECONDS)
        .readTimeout(5_000L, TimeUnit.MILLISECONDS)
        .writeTimeout(5_000L, TimeUnit.MILLISECONDS)
        .callTimeout(10_000L, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

@Serializable
private data class VideoResponse(
    val apiVersion: String,
    val preferredVideo: VideoHistoryEntry,
)

@Serializable
private data class RecentVideosResponse(
    val apiVersion: String,
    val videos: List<VideoHistoryEntry>,
    val nextOffset: Int? = null,
)

@Serializable
private data class PreferredVideoWrite(
    val provider: String,
    val videoId: String,
    val title: String,
    val publisher: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val viewCount: Long,
)

private const val HISTORY_PAGE_SIZE = 100
internal const val YOUTUBE_PROVIDER = "youtube"
private const val API_VERSION = "v1"
private const val MAX_RESPONSE_CHARACTERS = 256 * 1024
private const val MAX_LEGACY_HISTORY_RESPONSE_CHARACTERS = 16 * 1024 * 1024
private const val MAXIMUM_TRACK_TEXT_LENGTH = 512
private const val UNKNOWN_ARTIST = "Unknown Artist"
private val YOUTUBE_VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val EMPTY_JSON_BODY = ByteArray(0).toRequestBody(JSON_MEDIA_TYPE)
