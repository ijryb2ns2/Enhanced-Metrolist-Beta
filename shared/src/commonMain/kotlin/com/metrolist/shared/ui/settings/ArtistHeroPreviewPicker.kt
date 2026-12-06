/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("FunctionName", "ktlint:standard:no-wildcard-imports")

package com.metrolist.shared.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.metrolist.shared.model.isPodcast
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
import com.metrolist.shared.utils.formatDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform
import kotlin.math.abs
import kotlin.math.roundToLong

private const val HERO_PICK_SEARCH_RESULTS = 12
private const val HERO_PICK_CANVAS_PROBES = 10
private const val HERO_PICK_CANVAS_BATCH_SIZE = 4
private const val HERO_CANVAS_PROBE_TIMEOUT_MS = 12_000L
private const val HERO_PICK_MV_ROWS = 20
private const val HERO_TRIM_FALLBACK_DURATION_MS = 180_000L
private const val HERO_TRIM_MIN_SPAN_MS = 3_000L
private const val HERO_TRIM_STEP_MS = 1_000L

private enum class TrimDragHandle {
    START,
    END,
    WINDOW,
}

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
    var pageLoading by remember { mutableStateOf(false) }
    var canvasProbing by remember { mutableStateOf(false) }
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
        pageLoading = true
        canvasProbing = false
        val page =
            try {
                withContext(Dispatchers.IO) { GlobalYouTubeRepository.instance.getArtist(target.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        val artistName =
            page
                ?.sections
                ?.get("header")
                ?.filterIsInstance<ArtistItem>()
                ?.firstOrNull()
                ?.title
                ?.takeIf(String::isNotBlank)
                ?: target.name
        val songs =
            page
                ?.sections
                ?.values
                ?.flatten()
                ?.filterIsInstance<SongItem>()
                ?.distinctBy { it.id }
                .orEmpty()
        // Populate MV rows immediately so Canvas probing latency or failures never affect MV choices.
        mvClips =
            songs
                .filter { it.isVideoSong }
                .sortedByDescending { it.isOfficialMusicVideo }
                .take(HERO_PICK_MV_ROWS)
        pageLoading = false
        val savedCanvasSongId =
            heroPickFor(Settings.shared.artistHeroPicks, target.id)
                ?.takeIf { it.kind == HeroPickKind.CANVAS }
                ?.songId
        val candidates = buildCanvasProbeCandidates(songs, savedCanvasSongId)
        if (candidates.isEmpty()) return@LaunchedEffect

        // Probe Canvas independently on picker open (bypassing artist-page probe memory,
        // enableAnimatedCovers, and mobile-data gates); any failure hides only Canvas rows.
        canvasProbing = true
        val sharedService = KoinPlatform.getKoinOrNull()?.getOrNull<AnimatedArtworkService>()
        val canvasService = sharedService ?: AnimatedArtworkService(GlobalYouTube.client)
        val ownsCanvasService = sharedService == null
        try {
            val found = mutableListOf<SongItem>()
            for (batch in candidates.chunked(HERO_PICK_CANVAS_BATCH_SIZE)) {
                val hits =
                    coroutineScope {
                        batch
                            .map { song ->
                                async(Dispatchers.IO) {
                                    val url = probeCanvasUrl(song, artistName, canvasService)
                                    if (!url.isNullOrBlank()) song else null
                                }
                            }.awaitAll()
                    }.filterNotNull()
                if (hits.isNotEmpty()) {
                    found += hits
                    canvasClips = found.toList()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Leave mvClips untouched; any already-discovered Canvas hits stay or section stays hidden.
        } finally {
            canvasProbing = false
            if (ownsCanvasService) canvasService.dispose()
        }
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
                                    HeroPickerArtistRow(entry, selected = heroPickFor(picks, entry.id) != null) {
                                        chosen = entry
                                    }
                                }
                            }
                        }
                        if (savedArtists.isNotEmpty()) {
                            item(key = "label-saved") {
                                HeroPickerSectionLabel(stringResource(Res.string.artist_hero_pick_bookmarked))
                            }
                            savedArtists.forEach { entry ->
                                item(key = "saved-${entry.id}") {
                                    HeroPickerArtistRow(entry, selected = heroPickFor(picks, entry.id) != null) {
                                        chosen = entry
                                    }
                                }
                            }
                        }
                        if (recentArtists.isNotEmpty()) {
                            item(key = "label-recent") {
                                HeroPickerSectionLabel(stringResource(Res.string.artist_hero_pick_recent))
                            }
                            recentArtists.forEach { entry ->
                                item(key = "recent-${entry.id}") {
                                    HeroPickerArtistRow(entry, selected = heroPickFor(picks, entry.id) != null) {
                                        chosen = entry
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val current = remember(picks, target.id) { heroPickFor(picks, target.id) }
                var trimmingSong by remember(target.id) { mutableStateOf<SongItem?>(null) }
                val savePick: (String?, HeroPickKind, Long?, Long?, Boolean) -> Unit =
                    { songId, kind, startMs, endMs, dismiss ->
                        Settings.shared.artistHeroPicks =
                            withHeroPick(Settings.shared.artistHeroPicks, target.id, songId, kind, startMs, endMs)
                        if (dismiss) onDismiss()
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
                    val listMaxHeight = if (trimmingSong != null) 220.dp else 400.dp
                    DragScrollableColumn(Modifier.fillMaxWidth().heightIn(max = listMaxHeight)) {
                        item(key = "auto") {
                            HeroPickerChoiceRow(
                                selected = current == null,
                                onClick = { savePick(null, HeroPickKind.ANY, null, null, true) },
                            ) {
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
                        if (pageLoading) {
                            item(key = "loading") { HeroPickerLoadingRow() }
                        }
                        if (canvasClips.isNotEmpty()) {
                            item(key = "label-canvas") {
                                HeroPickerSectionLabel(stringResource(Res.string.canvas))
                            }
                            canvasClips.forEach { song ->
                                item(key = "canvas-${song.id}") {
                                    HeroPickerChoiceRow(
                                        selected = current?.songId == song.id && current.kind != HeroPickKind.MV,
                                        onClick = { savePick(song.id, HeroPickKind.CANVAS, null, null, true) },
                                    ) {
                                        Column {
                                            Text(
                                                text = "Canvas · ${song.title}",
                                                style = MaterialTheme.typography.bodyLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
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
                        }
                        if (canvasProbing) {
                            item(key = "canvas-probing") {
                                HeroPickerLoadingRow(stringResource(Res.string.artist_hero_pick_checking_canvas))
                            }
                        }
                        if (mvClips.isNotEmpty()) {
                            item(key = "label-mv") {
                                HeroPickerSectionLabel(stringResource(Res.string.artist_hero_pick_section_mv))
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
                                val isSelected = current?.songId == song.id && current.kind == HeroPickKind.MV
                                val savedStart = current?.takeIf { isSelected && it.hasTrimRange }?.startMs
                                val savedEnd = current?.takeIf { isSelected && it.hasTrimRange }?.endMs
                                val isTrimming = trimmingSong?.id == song.id
                                HeroPickerChoiceRow(
                                    selected = isSelected,
                                    onClick = {
                                        // Keep existing trim when re-tapping the same MV; newly selected MVs
                                        // stay untrimmed (chorus start) until the user saves a range below.
                                        savePick(song.id, HeroPickKind.MV, savedStart, savedEnd, false)
                                        trimmingSong = song
                                    },
                                    trailing = {
                                        IconButton(
                                            onClick = { trimmingSong = if (isTrimming) null else song },
                                            modifier = Modifier.size(36.dp),
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = MetrolistIcons.Outlined.Tune,
                                                contentDescription = stringResource(Res.string.artist_hero_trim_action),
                                                tint =
                                                    if (isTrimming || savedStart != null) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                            )
                                        }
                                    },
                                ) {
                                    Column {
                                        Text(
                                            text = "MV · ${song.title}",
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (artists.isBlank()) typeLabel else "$typeLabel · $artists",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (savedStart != null && savedEnd != null) {
                                            Text(
                                                text = "${formatDuration(savedStart)} – ${formatDuration(savedEnd)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (!pageLoading && !canvasProbing && canvasClips.isEmpty() && mvClips.isEmpty()) {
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
                    val activeTrim = trimmingSong
                    if (activeTrim != null) {
                        val existingPick =
                            current?.takeIf { it.songId == activeTrim.id && it.kind == HeroPickKind.MV && it.hasTrimRange }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        HeroMvTrimPanel(
                            song = activeTrim,
                            initialStartMs = existingPick?.startMs,
                            initialEndMs = existingPick?.endMs,
                            onUseChorus = {
                                savePick(activeTrim.id, HeroPickKind.MV, null, null, false)
                                trimmingSong = null
                            },
                            onCancel = { trimmingSong = null },
                            onSave = { startMs, endMs ->
                                savePick(activeTrim.id, HeroPickKind.MV, startMs, endMs, false)
                                trimmingSong = null
                            },
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(Res.string.done))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMvTrimPanel(
    song: SongItem,
    initialStartMs: Long?,
    initialEndMs: Long?,
    onUseChorus: () -> Unit,
    onCancel: () -> Unit,
    onSave: (Long, Long) -> Unit,
) {
    val knownDurationMs = song.duration?.takeIf { it > 0L }?.times(1000L)
    val initialTrim =
        if (initialStartMs != null && initialEndMs != null && initialEndMs > initialStartMs) {
            initialStartMs.coerceAtLeast(0L) to initialEndMs
        } else {
            null
        }
    var totalDurationMs by remember(song.id) {
        val seed = knownDurationMs ?: maxOf(HERO_TRIM_FALLBACK_DURATION_MS, initialTrim?.second ?: 0L)
        mutableLongStateOf(seed)
    }
    var durationLoading by remember(song.id) { mutableStateOf(knownDurationMs == null) }
    var userEdited by remember(song.id, initialStartMs, initialEndMs) { mutableStateOf(false) }
    var startMs by remember(song.id, initialStartMs, initialEndMs) {
        val minSpan = minOf(HERO_TRIM_MIN_SPAN_MS, totalDurationMs).coerceAtLeast(1_000L)
        val safeEnd = initialTrim?.second?.coerceIn(minSpan, totalDurationMs) ?: totalDurationMs
        val safeStart = initialTrim?.first?.coerceIn(0L, (safeEnd - minSpan).coerceAtLeast(0L)) ?: 0L
        mutableLongStateOf(safeStart)
    }
    var endMs by remember(song.id, initialStartMs, initialEndMs) {
        val minSpan = minOf(HERO_TRIM_MIN_SPAN_MS, totalDurationMs).coerceAtLeast(1_000L)
        val safeEnd = initialTrim?.second?.coerceIn(minSpan, totalDurationMs) ?: totalDurationMs
        mutableLongStateOf(safeEnd)
    }
    var draggingHandle by remember(song.id) { mutableStateOf<TrimDragHandle?>(null) }

    LaunchedEffect(song.id) {
        if (knownDurationMs != null) return@LaunchedEffect
        val fetchedMs =
            runCatching {
                withContext(Dispatchers.IO) { GlobalYouTubeRepository.instance.getSongMetadata(song.id) }
            }.getOrNull()
                ?.duration
                ?.takeIf { it > 0L }
                ?.times(1000L)
        durationLoading = false
        if (fetchedMs != null && fetchedMs > 0L) {
            totalDurationMs = fetchedMs
            val minSpan = minOf(HERO_TRIM_MIN_SPAN_MS, fetchedMs).coerceAtLeast(1_000L)
            if (!userEdited && initialTrim == null) {
                // First-time default covers the full clip [0, duration].
                startMs = 0L
                endMs = fetchedMs
            } else {
                val clampedEnd = endMs.coerceIn(minSpan, fetchedMs)
                endMs = clampedEnd
                startMs = startMs.coerceIn(0L, (clampedEnd - minSpan).coerceAtLeast(0L))
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.artist_hero_trim_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (durationLoading) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            }
        }

        // Active start / selected-duration / end timestamp badges.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val startActive = draggingHandle == TrimDragHandle.START || draggingHandle == TrimDragHandle.WINDOW
            val endActive = draggingHandle == TrimDragHandle.END || draggingHandle == TrimDragHandle.WINDOW
            Text(
                text = formatDuration(startMs),
                style = MaterialTheme.typography.labelLarge,
                color = if (startActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (startActive) FontWeight.Bold else FontWeight.Medium,
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = stringResource(Res.string.artist_hero_trim_duration, formatDuration((endMs - startMs).coerceAtLeast(0L))),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
            Text(
                text = formatDuration(endMs),
                style = MaterialTheme.typography.labelLarge,
                color = if (endActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (endActive) FontWeight.Bold else FontWeight.Medium,
            )
        }

        HeroMvTrimTimeline(
            totalDurationMs = totalDurationMs,
            startMs = startMs,
            endMs = endMs,
            activeHandle = draggingHandle,
            onActiveHandleChange = { draggingHandle = it },
            onRangeChange = { newStart, newEnd ->
                userEdited = true
                startMs = newStart
                endMs = newEnd
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDuration(0L),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatDuration(totalDurationMs / 2L),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatDuration(totalDurationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = stringResource(Res.string.artist_hero_trim_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onUseChorus, shapes = ButtonDefaults.shapes()) {
                Text(
                    text = stringResource(Res.string.artist_hero_trim_chorus),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) {
                Text(
                    text = stringResource(Res.string.cancel),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = { onSave(startMs, endMs) },
                enabled = endMs > startMs,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    text = stringResource(Res.string.save),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HeroMvTrimTimeline(
    totalDurationMs: Long,
    startMs: Long,
    endMs: Long,
    activeHandle: TrimDragHandle?,
    onActiveHandleChange: (TrimDragHandle?) -> Unit,
    onRangeChange: (Long, Long) -> Unit,
) {
    val safeDurationMs = totalDurationMs.coerceAtLeast(1_000L)
    val latestDurationMs by rememberUpdatedState(safeDurationMs)
    val latestStartMs by rememberUpdatedState(startMs)
    val latestEndMs by rememberUpdatedState(endMs)
    val latestOnHandle by rememberUpdatedState(onActiveHandleChange)
    val latestOnRange by rememberUpdatedState(onRangeChange)

    val trackBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val cadenceColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val activeCadenceColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val frameDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val selectedTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val accentColor = MaterialTheme.colorScheme.primary
    val activeAccentColor = MaterialTheme.colorScheme.tertiary
    val gripColor = MaterialTheme.colorScheme.onPrimary
    val dimMask = Color.Black.copy(alpha = 0.54f)

    Canvas(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .pointerInput(safeDurationMs) {
                    val handleWidthPx = 16.dp.toPx()
                    var currentTarget: TrimDragHandle? = null
                    var rawStart = 0f
                    var rawEnd = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val duration = latestDurationMs.toFloat()
                            val trackLeft = handleWidthPx
                            val trackWidth = (size.width - handleWidthPx * 2f).coerceAtLeast(1f)
                            rawStart = latestStartMs.toFloat()
                            rawEnd = latestEndMs.toFloat()
                            val selLeft = trackLeft + (rawStart / duration) * trackWidth
                            val selRight = trackLeft + (rawEnd / duration) * trackWidth
                            val leftCenter = selLeft - handleWidthPx * 0.5f
                            val rightCenter = selRight + handleWidthPx * 0.5f
                            val distLeft = abs(startOffset.x - leftCenter)
                            val distRight = abs(startOffset.x - rightCenter)
                            val hitSlop = handleWidthPx * 1.9f
                            val canSlideWindow = (rawEnd - rawStart) < duration - HERO_TRIM_STEP_MS
                            currentTarget =
                                when {
                                    distLeft <= hitSlop && distLeft <= distRight -> TrimDragHandle.START
                                    distRight <= hitSlop -> TrimDragHandle.END
                                    canSlideWindow && startOffset.x in selLeft..selRight -> TrimDragHandle.WINDOW
                                    distLeft <= distRight -> TrimDragHandle.START
                                    else -> TrimDragHandle.END
                                }
                            latestOnHandle(currentTarget)
                        },
                        onDragEnd = {
                            currentTarget = null
                            latestOnHandle(null)
                        },
                        onDragCancel = {
                            currentTarget = null
                            latestOnHandle(null)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val target = currentTarget ?: return@detectHorizontalDragGestures
                            val durationLong = latestDurationMs
                            val duration = durationLong.toFloat()
                            val minSpanLong = minOf(HERO_TRIM_MIN_SPAN_MS, durationLong).coerceAtLeast(1_000L)
                            val minSpan = minSpanLong.toFloat()
                            val trackWidth = (size.width - handleWidthPx * 2f).coerceAtLeast(1f)
                            val deltaMs = (dragAmount / trackWidth) * duration
                            when (target) {
                                TrimDragHandle.START -> {
                                    rawStart = (rawStart + deltaMs).coerceIn(0f, (rawEnd - minSpan).coerceAtLeast(0f))
                                    val maxStart = (latestEndMs - minSpanLong).coerceAtLeast(0L)
                                    val snapped = snapTrimMs(rawStart, durationLong).coerceIn(0L, maxStart)
                                    if (snapped != latestStartMs) latestOnRange(snapped, latestEndMs)
                                }

                                TrimDragHandle.END -> {
                                    rawEnd = (rawEnd + deltaMs).coerceIn((rawStart + minSpan).coerceAtMost(duration), duration)
                                    val minEnd = (latestStartMs + minSpanLong).coerceAtMost(durationLong)
                                    val snapped = snapTrimMs(rawEnd, durationLong).coerceIn(minEnd, durationLong)
                                    if (snapped != latestEndMs) latestOnRange(latestStartMs, snapped)
                                }

                                TrimDragHandle.WINDOW -> {
                                    val span = (rawEnd - rawStart).coerceAtLeast(minSpan)
                                    val spanLong = (latestEndMs - latestStartMs).coerceAtLeast(minSpanLong)
                                    rawStart = (rawStart + deltaMs).coerceIn(0f, (duration - span).coerceAtLeast(0f))
                                    rawEnd = rawStart + span
                                    val maxStart = (durationLong - spanLong).coerceAtLeast(0L)
                                    val snappedStart = snapTrimMs(rawStart, durationLong).coerceIn(0L, maxStart)
                                    val snappedEnd = (snappedStart + spanLong).coerceAtMost(durationLong)
                                    if (snappedStart != latestStartMs || snappedEnd != latestEndMs) {
                                        latestOnRange(snappedStart, snappedEnd)
                                    }
                                }
                            }
                        },
                    )
                },
    ) {
        val w = size.width
        val h = size.height
        val handleW = 16.dp.toPx()
        val borderH = 3.dp.toPx()
        val innerTop = borderH
        val innerHeight = (h - borderH * 2f).coerceAtLeast(1f)
        val trackLeft = handleW
        val trackRight = (w - handleW).coerceAtLeast(trackLeft + 1f)
        val trackWidth = trackRight - trackLeft

        val startFrac = (startMs.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 1f)
        val endFrac = (endMs.toFloat() / safeDurationMs.toFloat()).coerceIn(startFrac, 1f)
        val selLeft = trackLeft + startFrac * trackWidth
        val selRight = trackLeft + endFrac * trackWidth

        // Filmstrip base rail.
        drawRoundRect(
            color = trackBg,
            topLeft = Offset(trackLeft, innerTop),
            size = Size(trackWidth, innerHeight),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )

        // Subtle filmstrip frame ticks + cadence bars evoking a video editor timeline.
        val frameCount = 8
        for (i in 1 until frameCount) {
            val x = trackLeft + (trackWidth * i) / frameCount
            drawLine(
                color = frameDividerColor,
                start = Offset(x, innerTop + 3.dp.toPx()),
                end = Offset(x, innerTop + innerHeight - 3.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
        }
        val barCount = 36
        val barWidth = 2.dp.toPx()
        val stepX = trackWidth / barCount
        for (i in 0 until barCount) {
            val x = trackLeft + stepX * (i + 0.5f) - barWidth * 0.5f
            val weight = 0.25f + (((i * 7 + 3) % 11) / 10f) * 0.55f
            val barH = innerHeight * weight
            val barTop = innerTop + (innerHeight - barH) * 0.5f
            val insideSelection = x in selLeft..selRight
            drawRoundRect(
                color = if (insideSelection) activeCadenceColor else cadenceColor,
                topLeft = Offset(x, barTop),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth * 0.5f, barWidth * 0.5f),
            )
        }

        // Dimmed masks over trimmed-out outer regions.
        if (selLeft > trackLeft) {
            drawRect(
                color = dimMask,
                topLeft = Offset(trackLeft, innerTop),
                size = Size(selLeft - trackLeft, innerHeight),
            )
        }
        if (trackRight > selRight) {
            drawRect(
                color = dimMask,
                topLeft = Offset(selRight, innerTop),
                size = Size(trackRight - selRight, innerHeight),
            )
        }

        // Highlighted active clip range.
        drawRect(
            color = selectedTint,
            topLeft = Offset(selLeft, innerTop),
            size = Size((selRight - selLeft).coerceAtLeast(0f), innerHeight),
        )

        val isWindowActive = activeHandle == TrimDragHandle.WINDOW
        val frameColor = if (isWindowActive) activeAccentColor else accentColor
        val leftColor = if (activeHandle == TrimDragHandle.START || isWindowActive) activeAccentColor else accentColor
        val rightColor = if (activeHandle == TrimDragHandle.END || isWindowActive) activeAccentColor else accentColor

        // Top and bottom selection borders joining both outer brackets.
        val railWidth = (selRight - selLeft + 2f).coerceAtLeast(0f)
        drawRect(color = frameColor, topLeft = Offset(selLeft - 1f, 0f), size = Size(railWidth, borderH))
        drawRect(color = frameColor, topLeft = Offset(selLeft - 1f, h - borderH), size = Size(railWidth, borderH))

        // CapCut-style outer-rounded start and end handles with flat inner edges.
        val handleRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        val leftX = selLeft - handleW
        drawRoundRect(color = leftColor, topLeft = Offset(leftX, 0f), size = Size(handleW, h), cornerRadius = handleRadius)
        drawRect(color = leftColor, topLeft = Offset(leftX + handleW * 0.5f, 0f), size = Size(handleW * 0.5f, h))

        drawRoundRect(color = rightColor, topLeft = Offset(selRight, 0f), size = Size(handleW, h), cornerRadius = handleRadius)
        drawRect(color = rightColor, topLeft = Offset(selRight, 0f), size = Size(handleW * 0.5f, h))

        // Vertical grip pills centered inside each handle.
        val gripW = 3.dp.toPx()
        val gripH = 20.dp.toPx()
        val gripTop = (h - gripH) * 0.5f
        val gripRadius = CornerRadius(gripW * 0.5f, gripW * 0.5f)
        drawRoundRect(
            color = gripColor,
            topLeft = Offset(leftX + (handleW - gripW) * 0.5f, gripTop),
            size = Size(gripW, gripH),
            cornerRadius = gripRadius,
        )
        drawRoundRect(
            color = gripColor,
            topLeft = Offset(selRight + (handleW - gripW) * 0.5f, gripTop),
            size = Size(gripW, gripH),
            cornerRadius = gripRadius,
        )
    }
}

private fun snapTrimMs(
    rawMs: Float,
    durationMs: Long,
): Long = ((rawMs / HERO_TRIM_STEP_MS).roundToLong() * HERO_TRIM_STEP_MS).coerceIn(0L, durationMs)

@Composable
private fun HeroPickerSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
    )
}

private fun buildCanvasProbeCandidates(
    songs: List<SongItem>,
    savedCanvasSongId: String?,
): List<SongItem> {
    val prioritized =
        buildList {
            savedCanvasSongId?.let { id -> songs.firstOrNull { it.id == id }?.let(::add) }
            addAll(songs.filter { !it.isVideoSong && !it.isPodcast })
            addAll(songs.filter { it.isOfficialMusicVideo })
            addAll(songs.filter { it.isVideoSong && !it.isOfficialMusicVideo })
        }
    val seenIds = mutableSetOf<String>()
    val seenTitles = mutableSetOf<String>()
    val result = mutableListOf<SongItem>()
    for (song in prioritized) {
        if (!seenIds.add(song.id)) continue
        val titleKey = song.title.trim().lowercase()
        val isSaved = song.id == savedCanvasSongId
        if (!isSaved && titleKey.isNotEmpty() && !seenTitles.add(titleKey)) continue
        if (isSaved && titleKey.isNotEmpty()) seenTitles.add(titleKey)
        result += song
        if (result.size >= HERO_PICK_CANVAS_PROBES) break
    }
    return result
}

private suspend fun probeCanvasUrl(
    song: SongItem,
    artistName: String,
    canvasService: AnimatedArtworkService,
): String? {
    val primaryArtist = song.artists.firstOrNull()?.name
    val durationMs = song.duration?.takeIf { it > 0L }?.times(1000L)
    val spotifyUrl =
        try {
            withTimeoutOrNull(HERO_CANVAS_PROBE_TIMEOUT_MS) {
                SpotifyCanvasResolver.resolve(
                    title = song.title,
                    artist = artistName,
                    album = song.album?.name,
                    durationMs = durationMs,
                    primaryArtist = primaryArtist,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    if (!spotifyUrl.isNullOrBlank()) return spotifyUrl
    return try {
        withTimeoutOrNull(HERO_CANVAS_PROBE_TIMEOUT_MS) {
            canvasService
                .fetchAnimatedCover(
                    title = song.title,
                    artist = artistName,
                    album = song.album?.name,
                    explicit = song.artworkExplicitness,
                    resolution = AnimatedCoverResolution.ORIGINAL,
                    ignoreSettingsGate = true,
                    skipNegativeCache = true,
                )?.let { it.url.takeIf(String::isNotBlank) ?: it.tallUrl?.takeIf(String::isNotBlank) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun HeroPickerLoadingRow(label: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp))
        Text(
            text = label ?: stringResource(Res.string.loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HeroPickerArtistRow(
    artist: HeroPreviewArtist,
    selected: Boolean,
    onClick: () -> Unit,
) {
    HeroPickerChoiceRow(selected = selected, onClick = onClick) {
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
    trailing: (@Composable () -> Unit)? = null,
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
        trailing?.invoke()
        if (selected) Icon(MetrolistIcons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}
