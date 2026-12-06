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
)

/**
 * Per-artist hero preview pick, stored as "artistId=mv:songId" / "artistId=canvas:songId" pairs in
 * one preference string. Values written before kinds existed parse as [HeroPickKind.ANY], which keeps
 * the original canvas-first behaviour.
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
            when {
                value.startsWith("mv:") -> HeroPick(value.removePrefix("mv:"), HeroPickKind.MV)
                value.startsWith("canvas:") -> HeroPick(value.removePrefix("canvas:"), HeroPickKind.CANVAS)
                else -> HeroPick(value, HeroPickKind.ANY)
            }
        }?.takeIf { it.songId.isNotBlank() }

/** Rewrites the pick for [artistId]; a null [songId] puts that artist back to automatic. */
internal fun withHeroPick(
    picks: String,
    artistId: String,
    songId: String?,
    kind: HeroPickKind = HeroPickKind.ANY,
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
            listOf("$artistId=$prefix$songId")
        }
    return (rest + added).joinToString(";")
}

/** Artist ids that currently carry an explicit pick, in saved order. */
internal fun heroPickArtistIds(picks: String): List<String> =
    picks
        .split(';')
        .mapNotNull { entry -> entry.substringBefore('=', "").trim().takeIf { it.isNotEmpty() } }
