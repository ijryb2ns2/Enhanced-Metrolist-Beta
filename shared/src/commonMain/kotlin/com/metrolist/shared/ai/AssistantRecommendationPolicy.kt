/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ai

import com.metrolist.shared.model.SongItem

internal fun assistantNormalize(value: String): String =
    value.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        .split(' ').filter { it.isNotBlank() }.joinToString(" ")

internal fun assistantSongKey(song: SongItem): String =
    "${assistantNormalize(song.title)}|${assistantNormalize(song.artists.firstOrNull()?.name.orEmpty())}"

// Metadata is not proof of provenance: reject only explicit labels, not every unverified artist.
internal fun assistantHasSyntheticLabel(song: SongItem): Boolean {
    val text = "${song.title} ${song.artists.joinToString(" ") { it.name }} ${song.album?.name.orEmpty()}".lowercase()
    return Regex("""\b(?:ai[ -](?:generated|music|cover|song|voice)|(?:generated|made) by ai|suno ai|udio ai)\b""")
        .containsMatchIn(text) || listOf("ai生成", "ai 生成", "人工智慧生成", "人工智能生成").any { text.contains(it) }
}

internal fun assistantMatchesReference(song: SongItem, reference: String): Boolean {
    val normalized = assistantNormalize(reference)
    if (normalized.isBlank()) return false
    return song.artists.any { assistantNormalize(it.name) == normalized } || assistantNormalize(song.title) == normalized
}

internal fun assistantIsReferenceImpersonation(song: SongItem, reference: String): Boolean {
    val normalized = assistantNormalize(reference)
    if (normalized.isBlank()) return false
    return song.artists.any {
        val artist = assistantNormalize(it.name)
        artist != normalized && (artist == "$normalized s" || artist == "$normalized official")
    }
}

internal fun assistantHasCjkTitle(song: SongItem): Boolean =
    song.title.any { it in '\u3400'..'\u9fff' || it in '\u3040'..'\u30ff' || it in '\uac00'..'\ud7af' }

internal fun assistantSelectRecommendations(
    songs: List<SongItem>,
    excludedIds: Set<String> = emptySet(),
    excludedKeys: Set<String> = emptySet(),
    reference: String? = null,
    preferLatinTitles: Boolean = false,
    allowSynthetic: Boolean = false,
): List<SongItem> {
    val ids = mutableSetOf<String>()
    val keys = mutableSetOf<String>()
    return songs.filter { song ->
        val key = assistantSongKey(song)
        song.id !in excludedIds && key !in excludedKeys &&
            (allowSynthetic || !assistantHasSyntheticLabel(song)) &&
            (reference == null || !assistantIsReferenceImpersonation(song, reference)) &&
            (!preferLatinTitles || !assistantHasCjkTitle(song)) &&
            ids.add(song.id) && keys.add(key)
    }
}

internal fun assistantWantsDiscovery(prompt: String): Boolean =
    listOf("找新歌", "推薦新歌", "探索新歌", "發掘新歌", "discover new", "find new music", "new music", "new songs")
        .any { prompt.lowercase().contains(it) }

internal fun assistantAllowsSynthetic(prompt: String): Boolean =
    listOf("ai生成", "ai 生成", "ai歌曲", "ai 歌", "ai music", "ai generated", "ai cover")
        .any { prompt.lowercase().contains(it) }

internal fun assistantWantsLatinTitles(prompt: String): Boolean {
    val lower = prompt.lowercase()
    return listOf("英文歌", "西洋", "歐美", "english songs", "english music", "western pop").any { lower.contains(it) }
}
