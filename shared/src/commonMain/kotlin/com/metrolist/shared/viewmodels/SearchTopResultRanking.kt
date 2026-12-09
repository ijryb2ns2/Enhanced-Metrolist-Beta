/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.viewmodels

import com.metrolist.shared.model.SearchSummary
import com.metrolist.shared.model.SearchSummaryPage
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem

private fun searchWords(value: String): List<String> =
    value.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        .split(' ').filter { it.isNotBlank() }

// Relevance before popularity: never promote a popular but unrelated song over a title match.
internal fun searchTitleRelevance(query: String, item: YTItem): Int {
    val queryWords = searchWords(query)
    val titleWords = searchWords(item.title)
    if (queryWords.isEmpty() || titleWords.isEmpty()) return 0
    val queryText = queryWords.joinToString(" ")
    val titleText = titleWords.joinToString(" ")
    if (queryText == titleText) return 1000
    if ((queryWords.size >= 2 || queryText.any { it in '\u3400'..'\u9fff' }) && titleText.contains(queryText)) return 900
    val distinctQuery = queryWords.toSet()
    val artistWords = (item as? SongItem)?.artists.orEmpty().flatMap { searchWords(it.name) }
    val searchableWords = (titleWords + artistWords).toSet()
    val matched = distinctQuery.count { it in searchableWords }
    if (distinctQuery.size < 2 || matched < 2) return 0
    return matched * 100 / distinctQuery.size
}

internal fun rankSearchTopResult(page: SearchSummaryPage, query: String): SearchSummaryPage {
    val top = page.summaries.firstOrNull { it.isTopResult } ?: return page
    val original = top.items.firstOrNull() ?: return page
    val originalScore = searchTitleRelevance(query, original)
    // Preserve YouTube's ranking for already relevant results, artists and short/ambiguous queries.
    val words = searchWords(query)
    val cjkQuery = query.length >= 2 && query.any { it in '\u3400'..'\u9fff' }
    if (originalScore >= 70 || (words.size < 2 && !cjkQuery)) return page
    val candidate =
        page.summaries.asSequence()
            .flatMap { it.items.asSequence() }
            .filterIsInstance<SongItem>()
            .map { it to searchTitleRelevance(query, it) }
            .filter { it.second >= 80 }
            .maxByOrNull { it.second }
            ?.first ?: return page.copy(summaries = page.summaries.filterNot { it === top })
    if (candidate.id == original.id) return page
    val newTop = SearchSummary(top.title, listOf(candidate), isTopResult = true)
    return page.copy(summaries = page.summaries.map { if (it === top) newTop else it })
}
