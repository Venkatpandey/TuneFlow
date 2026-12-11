package com.tuneflow.core.network

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.io.IOException

private val Context.homeLayoutPreferencesDataStore by preferencesDataStore(name = "tuneflow_home_layout_preferences")

enum class HomeSectionId(
    val rawId: String,
    val displayName: String,
    val description: String,
) {
    RecentlyPlayedVideos(
        rawId = "video_history",
        displayName = "Recently Played Videos",
        description = "Video tracks you watched recently",
    ),
    Favorites(
        rawId = "favorites",
        displayName = "Favorites",
        description = "Your starred albums and tracks",
    ),
    RecentlyPlayed(
        rawId = "recently_played",
        displayName = "Recently Played",
        description = "Albums you listened to recently",
    ),
    RecentlyAdded(
        rawId = "recently_added",
        displayName = "Recently Added",
        description = "Newest albums in your library",
    ),
    Artists(
        rawId = "artists",
        displayName = "Artists",
        description = "Artists from your music library",
    ),
    Playlists(
        rawId = "playlists",
        displayName = "Playlists",
        description = "Your saved and curated playlists",
    ),
    QuickActions(
        rawId = "quick_actions",
        displayName = "Quick Actions",
        description = "Shortcuts to Search, Albums, Playlists, and Video Service",
    ),
    ;

    companion object {
        fun fromRawId(rawId: String?): HomeSectionId? =
            if (rawId.isNullOrBlank()) {
                null
            } else {
                entries.firstOrNull {
                    it.rawId.equals(rawId.trim(), ignoreCase = true) ||
                        it.name.equals(rawId.trim(), ignoreCase = true)
                }
            }
    }
}

object HomeSectionOrder {
    val defaultOrder: List<HomeSectionId> = HomeSectionId.entries.toList()

    fun normalize(sections: List<HomeSectionId>): List<HomeSectionId> {
        val seen = LinkedHashSet<HomeSectionId>(HomeSectionId.entries.size)
        sections.forEach { seen.add(it) }
        defaultOrder.forEach { seen.add(it) }
        return seen.toList()
    }

    fun parse(serialized: String?): List<HomeSectionId> {
        if (serialized.isNullOrBlank()) return defaultOrder
        val parsed = serialized.split(",").mapNotNull(HomeSectionId::fromRawId)
        return normalize(parsed)
    }

    fun serialize(sections: List<HomeSectionId>): String = normalize(sections).joinToString(separator = ",") { it.rawId }

    fun moveUp(
        sections: List<HomeSectionId>,
        section: HomeSectionId,
    ): List<HomeSectionId> {
        val normalized = normalize(sections).toMutableList()
        val index = normalized.indexOf(section)
        if (index > 0) {
            normalized[index] = normalized[index - 1]
            normalized[index - 1] = section
        }
        return normalized
    }

    fun moveDown(
        sections: List<HomeSectionId>,
        section: HomeSectionId,
    ): List<HomeSectionId> {
        val normalized = normalize(sections).toMutableList()
        val index = normalized.indexOf(section)
        if (index in 0 until normalized.lastIndex) {
            normalized[index] = normalized[index + 1]
            normalized[index + 1] = section
        }
        return normalized
    }
}

class HomeLayoutPreferencesStore(
    private val context: Context,
    private val sessionStore: SessionStore,
) {
    private val preferencesFlow: Flow<Preferences> =
        context.homeLayoutPreferencesDataStore.data.catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }

    val homeSectionOrderFlow: Flow<List<HomeSectionId>> =
        combine(sessionStore.sessionFlow, preferencesFlow) { session, preferences ->
            val profileKey = session?.let(::sectionOrderKey)
            val raw = profileKey?.let { preferences[it] } ?: preferences[GlobalSectionOrderKey]
            HomeSectionOrder.parse(raw)
        }

    suspend fun setHomeSectionOrder(order: List<HomeSectionId>) {
        val serialized = HomeSectionOrder.serialize(order)
        val session = sessionStore.sessionFlow.first()
        val profileKey = session?.let(::sectionOrderKey)
        context.homeLayoutPreferencesDataStore.edit { preferences ->
            if (profileKey != null) {
                preferences[profileKey] = serialized
            }
            preferences[GlobalSectionOrderKey] = serialized
        }
    }

    suspend fun resetHomeSectionOrder() {
        val session = sessionStore.sessionFlow.first()
        val profileKey = session?.let(::sectionOrderKey)
        context.homeLayoutPreferencesDataStore.edit { preferences ->
            if (profileKey != null) {
                preferences.remove(profileKey)
            }
            preferences.remove(GlobalSectionOrderKey)
        }
    }

    companion object {
        internal val GlobalSectionOrderKey = stringPreferencesKey("home_section_order:global")

        internal fun sectionOrderKey(session: SessionData): Preferences.Key<String> =
            stringPreferencesKey(
                "home_section_order:${session.serverUrl.trimEnd('/')}:${session.username}",
            )
    }
}
