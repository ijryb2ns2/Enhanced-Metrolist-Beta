/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ai

import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssistantRecommendationPolicyTest {
    private fun song(id: String, title: String, artist: String) =
        SongItem(id, title, null, listOf(ArtistTiny(null, artist)), null)

    @Test
    fun filtersDuplicatesLabelsImpersonationAndUnrequestedLanguage() {
        val songs =
            listOf(
                song("1", "Radiant Echo, Shanghai M", "Olivia Dean's"),
                song("2", "Love Me Not", "Ravyn Lenae"),
                song("3", "Love Me Not!", "Ravyn Lenae"),
                song("4", "AI Generated Song", "Someone"),
                song("5", "小情歌", "Someone"),
                song("6", "Man I Need", "Olivia Dean"),
            )
        val selected = assistantSelectRecommendations(songs, reference = "Olivia Dean", preferLatinTitles = true)
        assertEquals(listOf("2", "6"), selected.map { it.id })
        assertTrue(assistantMatchesReference(songs.last(), "Olivia Dean"))
        assertFalse(assistantMatchesReference(songs.first(), "Olivia Dean"))
    }

    @Test
    fun supportsExplicitAiAndDiscoveryWithoutReintroducingExcludedSongs() {
        val original = song("1", "A Song", "Artist")
        val otherVersion = song("2", "A Song!", "Artist")
        val synthetic = song("3", "AI Generated Song", "Artist")
        assertTrue(assistantWantsDiscovery("幫我找新歌"))
        assertTrue(assistantAllowsSynthetic("推薦 AI 生成的歌"))
        assertEquals(
            listOf("3"),
            assistantSelectRecommendations(
                listOf(original, otherVersion, synthetic),
                excludedIds = setOf("1"),
                excludedKeys = setOf(assistantSongKey(original)),
                allowSynthetic = true,
            ).map { it.id },
        )
        assertEquals(listOf("2"), assistantSelectRecommendations(listOf(otherVersion, synthetic)).map { it.id })
    }
}
