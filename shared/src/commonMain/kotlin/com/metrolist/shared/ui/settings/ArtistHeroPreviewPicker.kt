/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("FunctionName", "ktlint:standard:no-wildcard-imports")

package com.metrolist.shared.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.api.artwork.AnimatedArtworkService
import com.metrolist.shared.api.artwork.SpotifyCanvasResolver
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.generated.resources.*
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.artworkExplicitness
import com.metrolist.shared.model.isLive
import com.metrolist.shared.model.isOfficialMusicVideo
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.settings.AnimatedCoverResolution
import com.metrolist.shared.settings.HeroPickKind
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.settings.heroPickArtistIds
import com.metrolist.shared.settings.heroPickFor
import com.metrolist.shared.settings.withHeroPick
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.ui.components.BasicAlertDialog
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.utils.DragScrollableColumn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform

private const val HERO_PICK_SEARCH_RESULTS = 12
private const val HERO_PICK_CANVAS_PROBES = 5
private const val HERO_PICK_MV_ROWS = 20

private class HeroPreviewArtist(
    val id: String,
    val name: String,
    val thumbnail: String?,
)

/**
 * Settings entry for the artist page preview: choose an artist (search, saved artists or recently
 * played ones), then choose which of that artist's music videos or Spotify Canvases plays fullscreen
 * when their page is opened. The artist page itself no longer carries a picker.
 */
@Composable
internal fun ArtistHeroPreviewPicker() {
    val picks by Settings.shared::artistHeroPicks
    val count = remember(picks) { heroPickArtistIds(picks).size }
    var open by remember { mutableStateOf(false) }
    val summary =
        if (count == 0) {
            stringResource(Res.string.artist_hero_pick_auto)
        } else {
            stringResource(Res.string.artist_hero_pick_summary_count, count)
        }
    AiPickerRow(
        title = stringResource(Res.string.artist_hero_pick_row),
        value = summary,
        description = stringResource(Res.string.artist_hero_pick_row_desc),
    ) {
        open = true
    }
    if (open) {
        HeroPreviewPickerDialog(onDismiss = { open = false })
    }
}

@Composable
private fun HeroPreviewPickerDialog(onDismiss: () -> Unit) {
    val database = remember { KoinPlatform.getKoin().get<MusicDatabase>() }
    val picks by Settings.shared::artistHeroPicks
    var chosen by remember { mutableStateOf<HeroPreviewArtist?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<HeroPreviewArtist>>(emptyList()) }
    var clipsLoading by remember { mutableStateOf(false) }
    var canvasClips by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    var mvClips by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    val bookmarked by database.dao().artistsBookmarkedByCreateDateAsc().collectAsState(initial = emptyList())
    val events by database.dao().events().collectAsState(initial = emptyList())
    val savedArtists =
        remember(bookmarked) {
            bookmarked
                .filter { it.artist.isYouTubeArtist }
                .take(30)
                .map { HeroPreviewArtist(it.id, it.title, it.thumbnailUrl) }
        }
    val recentArtists =
        remember(events) {
            events
                .sortedByDescending { it.event.timestamp }
                .asSequence()
                .flatMap { entry -> entry.songs.asSequence() }
                .flatMap { song -> song.artists.asSequence() }
                .filter { it.isYouTubeArtist }
                .distinctBy { it.id }
                .take(HERO_PICK_SEARCH_RESULTS)
                .map { HeroPreviewArtist(it.id, it.name, it.thumbnailUrl) }
                .toList()
        }
    val queryState = remember { TextFieldState() }
    LaunchedEffect(Unit) {
        snapshotFlow { queryState.text.toString() }
            .collect { raw ->
                val text = raw.trim()
                if (text.length < 2) {
                    searchResults = emptyList()
                    searching = false
                    return@collect
                }
                searching = true
                delay(400)
                if (queryState.text.toString().trim() != text) return@collect
                val found =
                    runCatching {
                        withContext(Dispatchers.IO) { GlobalYouTubeRepository.instance.search(text) }
                    }.getOrNull()
                searchResults =
                    found
                        ?.filterIsInstance<ArtistItem>()
                        ?.filter { it.id.isNotBlank() }
                        ?.take(HERO_PICK_SEARCH_RESULTS)
                        ?.map { HeroPreviewArtist(it.id, it.title, it.thumbnail) }
                        .orEmpty()
                searching = false
            }
    }
    LaunchedEffect(chosen?.id) {
        val target = chosen ?: return@LaunchedEffect
        canvasClips = emptyList()
        mvClips = emptyList()
        clipsLoading = true
        val page =
            runCatching {
                withContext(Dispatchers.IO) { GlobalYouTubeRepository.instance.getArtist(target.id) }
            }.getOrNull()
        val songs =
            page
                ?.sections
                ?.values
                ?.flatten()
                ?.filterIsInstance<SongItem>()
                ?.distinctBy { it.id }
                .orEmpty()
        mvClips =
            songs
                .filter { it.isVideoSong }
                .sortedByDescending { it.isOfficialMusicVideo }
                .take(HERO_PICK_MV_ROWS)
        val canvasService =
            KoinPlatform.getKoinOrNull()?.getOrNull<AnimatedArtworkService>()
                ?: AnimatedArtworkService(GlobalYouTube.client)
        val found = mutableListOf<SongItem>()
        for (song in songs.take(HERO_PICK_CANVAS_PROBES)) {
            val url =
                runCatching {
                    withContext(Dispatchers.IO) {
                        SpotifyCanvasResolver.resolve(
                            title = song.title,
                            artist = target.name,
                            album = song.album?.name,
                            durationMs = song.duration?.takeIf { it > 0 }?.times(1000L),
                            primaryArtist = song.artists.firstOrNull()?.name,
                        )
                    }
                }.getOrNull()
                    ?: runCatching {
                        withContext(Dispatchers.IO) {
                            canvasService.fetchAnimatedCover(
                                title = song.title,
                                artist = target.name,
                                album = song.album?.name,
                                explicit = song.artworkExplicitness,
                                resolution = AnimatedCoverResolution.ORIGINAL,
                            )
                        }
                    }.getOrNull()
                        ?.url
            if (!url.isNullOrBlank()) {
                found += song
                canvasClips = found.toList()
            }
        }
        clipsLoading = false
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        ) {
            val target = chosen
            if (target == null) {
                Column(Modifier.padding(top = 8.dp)) {
                    Text(
                        text = stringResource(Res.string.artist_hero_pick_sheet_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                    OutlinedTextField(
                        state = queryState,
                        label = { Text(stringResource(Res.string.artist_hero_pick_search_hint)) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    DragScrollableColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                        if (searching) {
                            item(key = "searching") { HeroPickerLoadingRow() }
                        }
                        if (searchResults.isNotEmpty()) {
                            item(key = "label-search") {
                                HeroPickerSectionLabel(stringResource(Res.string.artist_hero_pick_search_results))
                            }
                            searchResults.forEach { entry ->
                                item(key = "search-${entry.id}") {
                                    HeroPickerArtistRow(entry) { chosen = entry }
                                }
                            }
                        }
                        if (savedArtists.isNotEmpty()) {
                            item(key = "label-saved") {
                                HeroPickerSectionLabel(stringResource(Res.string.artist_hero_pick_bookmarked))
                            }
                            savedArtists.forEach { entry ->
                                item(key = "saved-${entry.id}") {
                                    HeroPickerArtistRow(entry) { chosen = entry }
                                }
                            }
                        }
                        if (recentArtists.isNotEmpty()) {
                            item(key = "label-recent") {
                                HeroPickerSectionLabel(stringResource(Res.string.artist_hero_pick_recent))
                            }
                            recentArtists.forEach { entry ->
                                item(key = "recent-${entry.id}") {
                                    HeroPickerArtistRow(entry) { chosen = entry }
                                }
                            }
                        }
                    }
                }
            } else {
                val current = remember(picks, target.id) { heroPickFor(picks, target.id) }
                val save = { songId: String?, kind: HeroPickKind ->
                    Settings.shared.artistHeroPicks =
                        withHeroPick(Settings.shared.artistHeroPicks, target.id, songId, kind)
                    onDismiss()
                }
                Column(Modifier.padding(top = 8.dp)) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton({ chosen = null }, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(Res.string.artist_hero_pick_back))
                        }
                        Text(
                            text = target.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 16.dp),
                        )
                    }
                    Text(
                        text = stringResource(Res.string.artist_hero_pick_clips_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    DragScrollableColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                        item(key = "auto") {
                            HeroPickerChoiceRow(selected = current == null, onClick = { save(null, HeroPickKind.ANY) }) {
                                Column {
                                    Text(
                                        text = stringResource(Res.string.artist_hero_pick_auto),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        text = stringResource(Res.string.artist_hero_pick_auto_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (clipsLoading) {
                            item(key = "loading") { HeroPickerLoadingRow() }
                        }
                        canvasClips.forEach { song ->
                            item(key = "canvas-${song.id}") {
                                HeroPickerChoiceRow(
                                    selected = current?.songId == song.id && current?.kind != HeroPickKind.MV,
                                    onClick = { save(song.id, HeroPickKind.CANVAS) },
                                ) {
                                    Column {
                                        Text("Canvas · ${song.title}", style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            text = song.artists.joinToString(", ") { it.name },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        mvClips.forEach { song ->
                            item(key = "mv-${song.id}") {
                                val typeLabel =
                                    when {
                                        song.isOfficialMusicVideo -> stringResource(Res.string.artist_hero_mv_official)
                                        song.isLive -> stringResource(Res.string.artist_hero_mv_live)
                                        else -> stringResource(Res.string.artist_hero_mv_video)
                                    }
                                val artists = song.artists.joinToString(", ") { it.name }
                                HeroPickerChoiceRow(
                                    selected = current?.songId == song.id && current?.kind == HeroPickKind.MV,
                                    onClick = { save(song.id, HeroPickKind.MV) },
                                ) {
                                    Column {
                                        Text("MV · ${song.title}", style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            text = if (artists.isBlank()) typeLabel else "$typeLabel · $artists",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        if (!clipsLoading && canvasClips.isEmpty() && mvClips.isEmpty()) {
                            item(key = "empty") {
                                Text(
                                    text = stringResource(Res.string.artist_hero_pick_none),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPickerSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
    )
}

@Composable
private fun HeroPickerLoadingRow() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp))
        Text(
            text = stringResource(Res.string.loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HeroPickerArtistRow(
    artist: HeroPreviewArtist,
    onClick: () -> Unit,
) {
    HeroPickerChoiceRow(selected = false, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(
                url = artist.thumbnail,
                contentDescription = null,
                shape = CircleShape,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = artist.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeroPickerChoiceRow(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f)) { content() }
        if (selected) Icon(MetrolistIcons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}
