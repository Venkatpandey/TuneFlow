package com.tuneflow.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutPreferencesStoreTest {
    @Test
    fun parseReturnsDefaultOrderOnNullOrBlank() {
        assertEquals(HomeSectionOrder.defaultOrder, HomeSectionOrder.parse(null))
        assertEquals(HomeSectionOrder.defaultOrder, HomeSectionOrder.parse(""))
        assertEquals(HomeSectionOrder.defaultOrder, HomeSectionOrder.parse("   "))
    }

    @Test
    fun parseDeduplicatesIgnoresUnknownAndAppendsMissingSections() {
        val parsed =
            HomeSectionOrder.parse(
                "recently_played,recently_added,unknown_section,recently_played,favorites",
            )
        assertEquals(
            listOf(
                HomeSectionId.RecentlyPlayed,
                HomeSectionId.RecentlyAdded,
                HomeSectionId.Favorites,
                HomeSectionId.RecentlyPlayedVideos,
                HomeSectionId.Artists,
                HomeSectionId.Playlists,
                HomeSectionId.QuickActions,
            ),
            parsed,
        )
    }

    @Test
    fun serializeAndParseRoundTripPreservesOrder() {
        val customOrder =
            listOf(
                HomeSectionId.RecentlyPlayed,
                HomeSectionId.RecentlyAdded,
                HomeSectionId.Playlists,
                HomeSectionId.Artists,
                HomeSectionId.Favorites,
                HomeSectionId.QuickActions,
                HomeSectionId.RecentlyPlayedVideos,
            )

        val serialized = HomeSectionOrder.serialize(customOrder)
        assertEquals(customOrder, HomeSectionOrder.parse(serialized))
    }

    @Test
    fun moveUpAndMoveDownRespectBounds() {
        val initial = HomeSectionOrder.defaultOrder
        assertEquals(initial, HomeSectionOrder.moveUp(initial, HomeSectionId.RecentlyPlayedVideos))
        assertEquals(initial, HomeSectionOrder.moveDown(initial, HomeSectionId.QuickActions))

        val movedUp = HomeSectionOrder.moveUp(initial, HomeSectionId.RecentlyPlayed)
        assertEquals(1, movedUp.indexOf(HomeSectionId.RecentlyPlayed))
        assertEquals(2, movedUp.indexOf(HomeSectionId.Favorites))

        val movedDown = HomeSectionOrder.moveDown(movedUp, HomeSectionId.RecentlyPlayed)
        assertEquals(initial, movedDown)
    }

    @Test
    fun sectionOrderKeyScopedToProfileServerAndUsername() {
        val session1 =
            SessionData(
                serverUrl = "https://music.example.com/",
                username = "alice",
                token = "token1",
                salt = "salt1",
            )
        val session2 =
            SessionData(
                serverUrl = "https://music.example.com",
                username = "bob",
                token = "token2",
                salt = "salt2",
            )

        assertEquals("home_section_order:https://music.example.com:alice", HomeLayoutPreferencesStore.sectionOrderKey(session1).name)
        assertEquals("home_section_order:https://music.example.com:bob", HomeLayoutPreferencesStore.sectionOrderKey(session2).name)
    }
}
