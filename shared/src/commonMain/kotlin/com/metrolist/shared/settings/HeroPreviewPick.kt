/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.settings

/**
 * Which kind of row the viewer tapped for an artist's hero preview. One track can be offered both as
 * a canvas and as a music video, so the kind has to travel with the song id.
 */
internal enum class HeroPickKind {
    CANVAS,
    MV,
    ANY,
}

internal class HeroPick(
    val songId: String,
    val kind: HeroPickKind,
    val startMs: Long? = null,
    val endMs: Long? = null,
) {
    val hasTrimRange: Boolean
        get() = startMs != null && endMs != null && startMs >= 0L && endMs > startMs
}

/**
 * Per-artist hero preview pick, stored as "artistId=mv:songId", "artistId=mv:songId@startMs-endMs",
 * or "artistId=canvas:songId" pairs in one preference string. Values written before kinds or trim
 * ranges existed parse with [HeroPickKind.ANY] and null [HeroPick.startMs]/[HeroPick.endMs],
 * keeping the original canvas-first and chorus-start behaviour.
 */
internal fun heroPickFor(
    picks: String,
    artistId: String,
): HeroPick? =
    picks
        .split(';')
        .firstOrNull { it.startsWith("$artistId=") }
        ?.substringAfter('=')
        ?.takeIf { it.isNotBlank() }
        ?.let { value ->
            val (kind, body) =
                when {
                    value.startsWith("mv:") -> HeroPickKind.MV to value.removePrefix("mv:")
                    value.startsWith("canvas:") -> HeroPickKind.CANVAS to value.removePrefix("canvas:")
                    else -> HeroPickKind.ANY to value
                }
            val songId = body.substringBefore('@')
            val rangePart = body.substringAfter('@', "")
            val parsedRange = if (kind == HeroPickKind.MV) parseTrimRange(rangePart) else null
            HeroPick(
                songId = songId,
                kind = kind,
                startMs = parsedRange?.first,
                endMs = parsedRange?.second,
            )
        }?.takeIf { it.songId.isNotBlank() }

private fun parseTrimRange(raw: String): Pair<Long, Long>? {
    if (raw.isBlank()) return null
    val dash = raw.indexOf('-')
    if (dash <= 0 || dash >= raw.lastIndex) return null
    val start = raw.substring(0, dash).toLongOrNull() ?: return null
    val end = raw.substring(dash + 1).toLongOrNull() ?: return null
    if (start < 0L || end <= start) return null
    return start to end
}

/** Rewrites the pick for [artistId]; a null [songId] puts that artist back to automatic. */
internal fun withHeroPick(
    picks: String,
    artistId: String,
    songId: String?,
    kind: HeroPickKind = HeroPickKind.ANY,
    startMs: Long? = null,
    endMs: Long? = null,
): String {
    val rest = picks.split(';').filter { it.isNotBlank() && !it.startsWith("$artistId=") }
    val added =
        if (songId.isNullOrBlank()) {
            emptyList()
        } else {
            val prefix =
                when (kind) {
                    HeroPickKind.CANVAS -> "canvas:"
                    HeroPickKind.MV -> "mv:"
                    HeroPickKind.ANY -> ""
                }
            val safeStart = startMs?.coerceAtLeast(0L)
            val rangeSuffix =
                if (kind == HeroPickKind.MV && safeStart != null && endMs != null && endMs > safeStart) {
                    "@$safeStart-$endMs"
                } else {
                    ""
                }
            listOf("$artistId=$prefix$songId$rangeSuffix")
        }
    return (rest + added).joinToString(";")
}

/** Artist ids that currently carry an explicit pick, in saved order. */
internal fun heroPickArtistIds(picks: String): List<String> =
    picks
        .split(';')
        .mapNotNull { entry -> entry.substringBefore('=', "").trim().takeIf { it.isNotEmpty() } }
