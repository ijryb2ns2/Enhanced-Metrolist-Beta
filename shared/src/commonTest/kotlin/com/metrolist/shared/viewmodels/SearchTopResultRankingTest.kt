/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.viewmodels

import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SearchSummary
import com.metrolist.shared.model.SearchSummaryPage
import com.metrolist.shared.model.SongItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SearchTopResultRankingTest {
    private fun song(id: String, title: String) = SongItem(id, title, null, listOf(ArtistTiny(null, "Artist")), null)

    @Test
    fun promotesTitleMatchInsteadOfUnrelatedTopHit() {
        val bad = song("bad", "I Thought I Saw Your Face Today")
        val match = song("good", "My Love Mine All Mine")
        val page = SearchSummaryPage(
            listOf(SearchSummary("", listOf(bad), true), SearchSummary("Songs", listOf(match))),
        )
        val ranked = rankSearchTopResult(page, "my love mine all mine")
        assertEquals("good", ranked.summaries.first().items.first().id)
        assertEquals(listOf(match), ranked.summaries[1].items)
    }

    @Test
    fun hidesUnrelatedTopWhenNoStrongMatchExists() {
        val bad = song("bad", "I Thought I Saw Your Face Today")
        val page = SearchSummaryPage(listOf(SearchSummary("", listOf(bad), true)))
        assertFalse(rankSearchTopResult(page, "my love mine all mine").summaries.any { it.isTopResult })
        assertEquals(page, rankSearchTopResult(page, "love"))
    }

    @Test
    fun promotesChineseTitleWithoutWordSeparators() {
        val bad = song("bad", "完全無關")
        val match = song("good", "小情歌（現場版）")
        val page = SearchSummaryPage(
            listOf(SearchSummary("", listOf(bad), true), SearchSummary("Songs", listOf(match))),
        )
        assertEquals("good", rankSearchTopResult(page, "小情歌").summaries.first().items.first().id)
    }

    @Test
    fun keepsRelevantTopAndRemoteOrdering() {
        val match = song("top", "My Love Mine All Mine")
        val alternative = song("other", "My Love Mine All Mine")
        val page = SearchSummaryPage(
            listOf(SearchSummary("", listOf(match), true), SearchSummary("Songs", listOf(alternative))),
        )
        assertEquals(page, rankSearchTopResult(page, "my love mine all mine"))
    }
}
