@file:Suppress("MatchingDeclarationName")

package com.tuneflow.feature.video

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

object VideoCandidateRanker {
    const val AUTOPLAY_THRESHOLD = 0.78

    private val unwantedTerms =
        setOf(
            "cover",
            "karaoke",
            "reaction",
            "tutorial",
            "fan edit",
            "lyric video",
            "lyrics video",
            "lyrics",
            "lyric",
            "sped up",
            "slowed",
            "nightcore",
            "bass boosted",
            "8d audio",
            "pitch shifted",
            "reverb",
            "status",
            "tiktok",
            "mashup",
            "parody",
            "shorts",
        )
    private val variants = setOf("live", "remix", "acoustic", "instrumental")

    fun rank(
        query: VideoTrackQuery,
        candidates: List<VideoCandidate>,
    ): List<VideoCandidate> =
        candidates
            .map { it.copy(score = score(query, it)) }
            .filter { it.score > 0.0 }
            .sortedWith(
                compareByDescending<VideoCandidate>(VideoCandidate::score)
                    .thenByDescending(VideoCandidate::viewCount)
                    .thenBy(VideoCandidate::videoId),
            )

    fun shouldAutoplay(candidates: List<VideoCandidate>): Boolean {
        val top = candidates.firstOrNull() ?: return false
        val runnerUp = candidates.getOrNull(1)
        return top.score >= AUTOPLAY_THRESHOLD &&
            (runnerUp == null || top.score - runnerUp.score >= MIN_AUTOPLAY_MARGIN)
    }

    @Suppress("CyclomaticComplexMethod", "ReturnCount", "LongMethod")
    fun score(
        query: VideoTrackQuery,
        candidate: VideoCandidate,
    ): Double {
        val trackTitle = normalizeTrackTitleForMatching(query.title)
        val artistAliases = videoArtistAliases(query.artist)
        val candidateTitle = normalizeVideoText(candidate.title)
        val candidatePublisher = normalizeVideoText(candidate.publisher)
        if (trackTitle.isBlank() || artistAliases.isEmpty()) return 0.0

        val titleSimilarity = tokenSimilarity(trackTitle, candidateTitle)
        if (titleSimilarity < MIN_TITLE_MATCH) return 0.0

        val isOfficialArtist = isOfficialArtistPublisher(artistAliases, candidatePublisher)
        val titleArtistSimilarity = artistAliases.maxOf { tokenSimilarity(it, candidateTitle) }
        val isRecordLabel =
            !isOfficialArtist &&
                isOfficialRecordLabel(candidatePublisher) &&
                (artistAliases.any(candidateTitle::containsPhrase) || titleArtistSimilarity >= MIN_ARTIST_MATCH)
        val isFanOrLyricChannel = isThirdPartyFanOrLyricChannel(candidatePublisher)

        val publisherMatch = isOfficialArtist || isRecordLabel
        if (!publisherMatch && titleArtistSimilarity < MIN_ARTIST_MATCH) return 0.0

        var matchScore = 0.0
        matchScore += if (candidateTitle.containsPhrase(trackTitle)) 0.38 else titleSimilarity * 0.38
        matchScore +=
            when {
                isOfficialArtist -> 0.35
                isRecordLabel -> 0.28
                artistAliases.any(candidateTitle::containsPhrase) -> 0.16
                else -> titleArtistSimilarity * 0.14
            }

        if (isFanOrLyricChannel && !isOfficialArtist) {
            matchScore -= 0.25
        }

        if (query.durationMs > 0L && candidate.durationMs > 0L) {
            val tolerance = max(DURATION_TOLERANCE_MS, (query.durationMs * DURATION_TOLERANCE_RATIO).toLong())
            val difference = abs(query.durationMs - candidate.durationMs)
            matchScore += if (difference <= tolerance) 0.05 else -0.08
        }
        if (candidate.musicCategory) matchScore += 0.03
        if (isOfficialVideoTitle(candidateTitle)) {
            val hasVerifiedOfficialStanding =
                isOfficialArtist || isRecordLabel || candidate.viewCount >= MIN_HIGH_VIEW_COUNT
            matchScore += if (hasVerifiedOfficialStanding) 0.14 else 0.04
        }

        unwantedTerms.forEach { term ->
            if (candidateTitle.containsPhrase(term) && !trackTitle.containsPhrase(term)) matchScore -= 0.30
        }
        variants.forEach { variant ->
            if (candidateTitle.containsPhrase(variant) && !trackTitle.containsPhrase(variant)) matchScore -= 0.24
        }

        val popularityScore =
            (log10(candidate.viewCount.coerceAtLeast(0L).toDouble() + 1.0) / MAX_VIEW_COUNT_LOG10)
                .coerceIn(0.0, 1.0)
        return (matchScore + popularityScore * POPULARITY_WEIGHT).coerceIn(0.0, 1.0)
    }

    private fun tokenSimilarity(
        expected: String,
        actual: String,
    ): Double {
        val expectedTokens = expected.split(' ').filter(String::isNotBlank).toSet()
        val actualTokens = actual.split(' ').filter(String::isNotBlank).toSet()
        if (expectedTokens.isEmpty() || actualTokens.isEmpty()) return 0.0
        return expectedTokens.intersect(actualTokens).size.toDouble() / expectedTokens.size.toDouble()
    }

    private fun isOfficialArtistPublisher(
        artistAliases: List<String>,
        publisher: String,
    ): Boolean {
        if (isThirdPartyFanOrLyricChannel(publisher)) return false
        val compactPublisher =
            publisher
                .replace(" ", "")
                .replace("official", "")
                .replace("vevo", "")
                .replace("topic", "")
                .replace("music", "")
                .replace("channel", "")
        return artistAliases.any { artist ->
            val compactArtist = artist.replace(" ", "")
            compactArtist.length >= MIN_COMPACT_ARTIST_LENGTH &&
                (
                    compactPublisher == compactArtist ||
                        compactArtist.length >= MIN_PARTIAL_ARTIST_LENGTH && compactPublisher.contains(compactArtist)
                )
        }
    }

    private fun isOfficialRecordLabel(publisher: String): Boolean {
        val normalized = normalizeVideoText(publisher)
        return OFFICIAL_RECORD_LABELS.any { label -> normalized.containsPhrase(label) || normalized == label }
    }

    private fun isThirdPartyFanOrLyricChannel(publisher: String): Boolean {
        val normalized = normalizeVideoText(publisher)
        return FAN_OR_LYRIC_CHANNEL_TERMS.any { term -> normalized.containsPhrase(term) }
    }

    private fun isOfficialVideoTitle(title: String): Boolean {
        val tokens = title.split(' ').toSet()
        return "official" in tokens && ("video" in tokens || "mv" in tokens)
    }

    private const val DURATION_TOLERANCE_MS = 45_000L
    private const val DURATION_TOLERANCE_RATIO = 0.15
    private const val MIN_AUTOPLAY_MARGIN = 0.08
    private const val MIN_COMPACT_ARTIST_LENGTH = 3
    private const val MIN_PARTIAL_ARTIST_LENGTH = 5
    private const val MIN_TITLE_MATCH = 0.60
    private const val MIN_ARTIST_MATCH = 0.60
    private const val POPULARITY_WEIGHT = 0.22
    private const val MAX_VIEW_COUNT_LOG10 = 8.5
    private const val MIN_HIGH_VIEW_COUNT = 1_000_000L

    private val OFFICIAL_RECORD_LABELS =
        setOf(
            "warner records",
            "warner music",
            "atlantic records",
            "columbia records",
            "sony music",
            "universal music",
            "universal music group",
            "umg",
            "interscope records",
            "republic records",
            "def jam",
            "def jam recordings",
            "epic records",
            "rca records",
            "fueled by ramen",
            "spinnin records",
            "ultra records",
            "ultra music",
            "armada music",
            "monstercat",
            "rhino",
            "sub pop",
            "matador records",
            "domino recording co",
            "xl recordings",
            "ninja tune",
            "4ad",
            "bmg",
            "epitaph records",
            "nuclear blast",
            "napalm records",
            "fearless records",
            "sumerian records",
            "hopeless records",
            "dirty hit",
            "awal",
            "hollywood records",
            "virgin music",
            "capitol records",
            "island records",
        )

    private val FAN_OR_LYRIC_CHANNEL_TERMS =
        setOf("fan", "lyrics", "lyric", "edits", "edit", "status", "covers", "chill", "vibes")
}

internal fun normalizeVideoText(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKD)
        .lowercase(Locale.ROOT)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

internal fun normalizeTrackTitleForMatching(value: String): String {
    val withoutFeatureCredit = value.replace(FEATURE_CREDIT_SUFFIX, "")
    val withoutBracketedMetadata = withoutFeatureCredit.replace(BRACKETED_AUDIO_METADATA, "")
    return normalizeVideoText(withoutBracketedMetadata.replace(TRAILING_AUDIO_METADATA, ""))
        .ifBlank { normalizeVideoText(value) }
}

internal fun videoArtistAliases(value: String): List<String> {
    val fullCredit = normalizeVideoText(value)
    val individualArtists = value.split(ARTIST_CREDIT_SEPARATOR).map(::normalizeVideoText)
    return (listOf(fullCredit) + individualArtists)
        .filter { it.length >= MIN_ARTIST_ALIAS_LENGTH }
        .distinct()
}

internal fun filterUnwantedVideoCandidates(
    query: VideoTrackQuery,
    candidates: List<VideoCandidate>,
): List<VideoCandidate> {
    val requestedTitle = normalizeVideoText(query.title)
    return candidates.distinctBy(VideoCandidate::videoId).filter { candidate ->
        val candidateTitle = normalizeVideoText(candidate.title)
        HARD_EXCLUDED_TERMS.none { term -> candidateTitle.containsPhrase(term) && !requestedTitle.containsPhrase(term) } &&
            CONDITIONAL_VARIANTS.none { term ->
                candidateTitle.containsPhrase(term) && !requestedTitle.containsPhrase(term)
            }
    }
}

private const val MIN_RELATED_MATCHES = 3
private const val RELATED_ARTIST_WEIGHT = 3
private const val RELATED_TITLE_WEIGHT = 2
private const val RELATED_ALBUM_WEIGHT = 1

internal fun rankRelatedVideos(
    track: VideoTrackDetails,
    candidates: List<VideoCandidate>,
): List<VideoCandidate> {
    val trackTitle = normalizeTrackTitleForMatching(track.title)
    val artistAliases = videoArtistAliases(track.artist)
    val album = normalizeVideoText(track.album)
    val scored =
        candidates
            .map { candidate ->
                candidate to
                    relatedRelevance(
                        candidate = candidate,
                        trackTitle = trackTitle,
                        artistAliases = artistAliases,
                        album = album,
                    )
            }
            .sortedWith(
                compareByDescending<Pair<VideoCandidate, Int>> { it.second }
                    .thenByDescending { it.first.viewCount }
                    .thenBy { it.first.videoId },
            )
    val relevant = scored.filter { it.second > 0 }
    return (if (relevant.size >= MIN_RELATED_MATCHES) relevant else scored)
        .map(Pair<VideoCandidate, Int>::first)
}

private fun relatedRelevance(
    candidate: VideoCandidate,
    trackTitle: String,
    artistAliases: List<String>,
    album: String,
): Int {
    val candidateTitle = normalizeVideoText(candidate.title)
    val candidatePublisher = normalizeVideoText(candidate.publisher)
    var score = 0
    val matchesArtist =
        artistAliases.any { alias ->
            candidateTitle.containsPhrase(alias) || candidatePublisher.containsPhrase(alias)
        }
    if (matchesArtist) score += RELATED_ARTIST_WEIGHT
    if (trackTitle.isNotBlank() && sharedTokenCount(trackTitle, candidateTitle) > 0) {
        score += RELATED_TITLE_WEIGHT
    }
    if (album.isNotBlank() && candidateTitle.containsPhrase(album)) {
        score += RELATED_ALBUM_WEIGHT
    }
    return score
}

private fun sharedTokenCount(
    first: String,
    second: String,
): Int {
    val firstTokens = first.split(' ').filter(String::isNotBlank).toSet()
    val secondTokens = second.split(' ').filter(String::isNotBlank).toSet()
    return firstTokens.intersect(secondTokens).size
}

private fun String.containsPhrase(phrase: String): Boolean = " $this ".contains(" $phrase ")

private val HARD_EXCLUDED_TERMS = setOf("karaoke", "reaction", "cover", "shorts")
private val CONDITIONAL_VARIANTS = setOf("remix", "live", "acoustic")
private val ARTIST_CREDIT_SEPARATOR =
    Regex(
        """\s*(?:,|&|/|;|\bfeat(?:uring)?\.?\b|\bft\.?\b|\bx\b|\band\b)\s*""",
        RegexOption.IGNORE_CASE,
    )
private val FEATURE_CREDIT_SUFFIX =
    Regex("""\s*(?:[\[(]\s*)?(?:feat(?:uring)?|ft)\.?\s+.*$""", RegexOption.IGNORE_CASE)
private val BRACKETED_AUDIO_METADATA =
    Regex(
        """\s*[\[(][^)\]]*(?:remaster(?:ed)?|album version|single version|radio edit|explicit|clean|mono|stereo|bonus track|original mix)[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE,
    )
private val TRAILING_AUDIO_METADATA =
    Regex(
        """\s*[-–—]\s*(?:\d{4}\s*)?(?:remaster(?:ed)?|album version|single version|radio edit|explicit|clean|mono|stereo|bonus track|original mix).*$""",
        RegexOption.IGNORE_CASE,
    )
private const val MIN_ARTIST_ALIAS_LENGTH = 3
