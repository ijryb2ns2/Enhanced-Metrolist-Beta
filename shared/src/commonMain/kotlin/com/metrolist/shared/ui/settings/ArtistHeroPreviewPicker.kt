/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("FunctionName", "ktlint:standard:no-wildcard-imports")

package com.metrolist.shared.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrolist.shared.api.artwork.AnimatedArtworkService
import com.metrolist.shared.api.artwork.SpotifyCanvasResolver
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.generated.resources.*
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistPageResult
import com.metrolist.shared.model.SearchFilter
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
import com.metrolist.shared.ui.components.BlurredArtworkBackground
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.mobile.FullscreenOverlayPortal
import com.metrolist.shared.ui.mobile.HeroPreviewStream
import com.metrolist.shared.ui.mobile.LocalFullscreenOverlayHost
import com.metrolist.shared.ui.mobile.MobileHeroTrimVideo
import com.metrolist.shared.ui.mobile.resolveHeroPreviewStream
import com.metrolist.shared.ui.navigation.NavigationBackHandler
import com.metrolist.shared.ui.playback.LocalPlaybackController
import com.metrolist.shared.ui.utils.DragScrollableColumn
import com.metrolist.shared.utils.formatDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
private const val HERO_PICK_MV_ROWS = 200
private const val HERO_PICK_MV_SHELF_TIMEOUT_MS = 10_000L
private const val HERO_PICK_MV_SEARCH_TIMEOUT_MS = 8_000L
private const val HERO_PICK_MV_SEARCH_PAGES = 3
private const val HERO_PICK_MV_COLLAB_PAGES = 2
private const val HERO_TRIM_FALLBACK_DURATION_MS = 180_000L
private const val HERO_TRIM_MIN_SPAN_MS = 2_000L
private const val HERO_TRIM_STEP_MS = 250L
private const val HERO_TRIM_END_PREVIEW_LEAD_MS = 2_500L
private const val HERO_TRIM_STREAM_TIMEOUT_MS = 25_000L
private val EDITOR_STUDIO_BG = Color(0xFF0A0A0D)
private val EDITOR_PANEL_BG = Color(0xFF121217)
private val EDITOR_HANDLE_COLOR = Color.White
private val EDITOR_HANDLE_ACTIVE_COLOR = Color(0xFFE0E0E6)
private val EDITOR_PLAYHEAD_COLOR = Color.White

private enum class TrimDragTarget {
    START,
    END,
    PLAYHEAD,
    WINDOW,
}

private class HeroPreviewArtist(
    val id: String,
    val name: String,
    val thumbnail: String?,
)

private class CachedArtistClips(
    val mvClips: List<SongItem>,
    val canvasClips: List<SongItem>,
    val mvExpandComplete: Boolean,
    val canvasProbeComplete: Boolean,
)

private class PendingMvTrim(
    val artist: HeroPreviewArtist,
    val song: SongItem,
    val initialStartMs: Long?,
    val initialEndMs: Long?,
)

/**
 * Settings entry for the artist page preview: choose an artist (search, saved artists or recently
 * played ones), then choose which of that artist's music videos or Spotify Canvases plays fullscreen
 * when their page is opened. Tapping an MV opens the fullscreen video + audio clip editor.
 */
@Composable
internal fun ArtistHeroPreviewPicker() {
    val picks by Settings.shared::artistHeroPicks
    val count = remember(picks) { heroPickArtistIds(picks).size }
    var open by remember { mutableStateOf(false) }
    var chosenArtist by remember { mutableStateOf<HeroPreviewArtist?>(null) }
    var pendingTrim by remember { mutableStateOf<PendingMvTrim?>(null) }
    val clipsCache = remember { mutableStateMapOf<String, CachedArtistClips>() }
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
        chosenArtist = null
        pendingTrim = null
        open = true
    }
    // Hide the modal alert dialog while the fullscreen video editor is active so the dialog window
    // does not float above MobileApp's root fullscreen overlay layer on iOS.
    if (open && pendingTrim == null) {
        HeroPreviewPickerDialog(
            chosen = chosenArtist,
            onChosenChange = { chosenArtist = it },
            clipsCache = clipsCache,
            onOpenTrimEditor = { trim -> pendingTrim = trim },
            onDismiss = {
                open = false
                chosenArtist = null
                pendingTrim = null
            },
        )
    }
    val activeTrim = pendingTrim
    if (open && activeTrim != null) {
        val editorContent: @Composable () -> Unit = {
            HeroMvTrimFullscreenEditor(
                song = activeTrim.song,
                artistName = activeTrim.artist.name,
                initialStartMs = activeTrim.initialStartMs,
                initialEndMs = activeTrim.initialEndMs,
                onCancel = { pendingTrim = null },
                onSave = { startMs, endMs ->
                    Settings.shared.artistHeroPicks =
                        withHeroPick(
                            Settings.shared.artistHeroPicks,
                            activeTrim.artist.id,
                            activeTrim.song.id,
                            HeroPickKind.MV,
                            startMs,
                            endMs,
                        )
                    pendingTrim = null
                },
            )
        }
        if (LocalFullscreenOverlayHost.current != null) {
            FullscreenOverlayPortal(overlayKey = "artist_hero_mv_trim_editor", content = editorContent)
        } else {
            Dialog(
                onDismissRequest = { pendingTrim = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
                content = editorContent,
            )
        }
    }
}

@Composable
private fun HeroPreviewPickerDialog(
    chosen: HeroPreviewArtist?,
    onChosenChange: (HeroPreviewArtist?) -> Unit,
    clipsCache: MutableMap<String, CachedArtistClips>,
    onOpenTrimEditor: (PendingMvTrim) -> Unit,
    onDismiss: () -> Unit,
) {
    val database = remember { KoinPlatform.getKoin().get<MusicDatabase>() }
    val picks by Settings.shared::artistHeroPicks
    var searching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<HeroPreviewArtist>>(emptyList()) }
    var pageLoading by remember { mutableStateOf(false) }
    var mvExpanding by remember { mutableStateOf(false) }
    var canvasProbing by remember { mutableStateOf(false) }
    var resolvedArtistName by remember(chosen?.id) { mutableStateOf(chosen?.name.orEmpty()) }
    var canvasClips by remember(chosen?.id) {
        mutableStateOf(chosen?.id?.let { clipsCache[it]?.canvasClips }.orEmpty())
    }
    var mvClips by remember(chosen?.id) {
        mutableStateOf(chosen?.id?.let { clipsCache[it]?.mvClips }.orEmpty())
    }
    val clipFilterState = remember(chosen?.id) { TextFieldState() }
    var remoteFilterSearching by remember(chosen?.id) { mutableStateOf(false) }
    var remoteFilterMvs by remember(chosen?.id) { mutableStateOf<List<SongItem>>(emptyList()) }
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
        val cached = clipsCache[target.id]
        if (cached != null && cached.mvExpandComplete && cached.canvasProbeComplete) {
            mvClips = cached.mvClips
            canvasClips = cached.canvasClips
            pageLoading = false
            mvExpanding = false
            canvasProbing = false
            return@LaunchedEffect
        }
        var latestMvs = cached?.mvClips.orEmpty()
        var latestCanvases = cached?.canvasClips.orEmpty()
        var mvComplete = cached?.mvExpandComplete == true
        var canvasComplete = cached?.canvasProbeComplete == true
        canvasClips = latestCanvases
        mvClips = latestMvs
        pageLoading = cached == null
        mvExpanding = false
        canvasProbing = false
        val repo = GlobalYouTubeRepository.instance
        val page =
            try {
                withContext(Dispatchers.IO) { repo.getArtist(target.id) }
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
        resolvedArtistName = artistName
        val songs =
            page
                ?.sections
                ?.values
                ?.flatten()
                ?.filterIsInstance<SongItem>()
                ?.distinctBy { it.id }
                .orEmpty()
        val savedPick = heroPickFor(Settings.shared.artistHeroPicks, target.id)
        val savedMvSongId = savedPick?.takeIf { it.kind == HeroPickKind.MV }?.songId
        val savedCanvasSongId = savedPick?.takeIf { it.kind == HeroPickKind.CANVAS }?.songId
        val initialShelfVideos = extractInitialArtistVideos(page, songs)
        if (!mvComplete) {
            latestMvs =
                mergeArtistHeroMvCandidates(
                    ownShelfSongs = initialShelfVideos,
                    searchedSongs = latestMvs,
                    artistId = target.id,
                    artistName = artistName,
                    savedMvSongId = savedMvSongId,
                )
            mvClips = latestMvs
            clipsCache[target.id] = CachedArtistClips(latestMvs, latestCanvases, mvComplete, canvasComplete)
        }
        pageLoading = false

        coroutineScope {
            if (!mvComplete) {
                launch {
                    mvExpanding = true
                    try {
                        val expandedOwn =
                            fetchFullArtistVideoShelves(page, initialShelfVideos)
                        val searched =
                            fetchArtistHeroMvSearchResults(artistName)
                        val savedFallback =
                            if (savedMvSongId != null &&
                                expandedOwn.none { it.id == savedMvSongId } &&
                                searched.none { it.id == savedMvSongId }
                            ) {
                                runCatching {
                                    withTimeoutOrNull(HERO_PICK_MV_SEARCH_TIMEOUT_MS) {
                                        withContext(Dispatchers.IO) { repo.getSongMetadata(savedMvSongId) }
                                    }
                                }.getOrNull()
                            } else {
                                null
                            }
                        val allOwn = if (savedFallback != null) listOf(savedFallback) + expandedOwn else expandedOwn
                        latestMvs =
                            mergeArtistHeroMvCandidates(
                                ownShelfSongs = allOwn,
                                searchedSongs = searched,
                                artistId = target.id,
                                artistName = artistName,
                                savedMvSongId = savedMvSongId,
                            )
                        mvClips = latestMvs
                        mvComplete = true
                        clipsCache[target.id] = CachedArtistClips(latestMvs, latestCanvases, mvComplete, canvasComplete)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Keep initial MV rows intact when expansion fails.
                    } finally {
                        mvExpanding = false
                    }
                }
            }
            if (!canvasComplete) {
                launch {
                    val candidates = buildCanvasProbeCandidates(songs, savedCanvasSongId)
                    if (candidates.isEmpty()) {
                        canvasComplete = true
                        clipsCache[target.id] = CachedArtistClips(latestMvs, latestCanvases, mvComplete, canvasComplete)
                        return@launch
                    }
                    // Probe Canvas independently on picker open (bypassing artist-page probe memory,
                    // enableAnimatedCovers, and mobile-data gates); any failure hides only Canvas rows.
                    canvasProbing = true
                    val sharedService = KoinPlatform.getKoinOrNull()?.getOrNull<AnimatedArtworkService>()
                    val canvasService = sharedService ?: AnimatedArtworkService(GlobalYouTube.client)
                    val ownsCanvasService = sharedService == null
                    val found = latestCanvases.toMutableList()
                    val foundIds = found.mapTo(mutableSetOf()) { it.id }
                    try {
                        for (batch in candidates.chunked(HERO_PICK_CANVAS_BATCH_SIZE)) {
                            val hits =
                                coroutineScope {
                                    batch
                                        .map { song ->
                                            async(Dispatchers.IO) {
                                                if (song.id in foundIds) return@async null
                                                val url = probeCanvasUrl(song, artistName, canvasService)
                                                if (!url.isNullOrBlank()) song else null
                                            }
                                        }.awaitAll()
                                }.filterNotNull()
                            if (hits.isNotEmpty()) {
                                hits.forEach { if (foundIds.add(it.id)) found += it }
                                latestCanvases = found.toList()
                                canvasClips = latestCanvases
                                clipsCache[target.id] =
                                    CachedArtistClips(latestMvs, latestCanvases, mvComplete, canvasComplete)
                            }
                        }
                        canvasComplete = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Leave mvClips untouched; any already-discovered Canvas hits stay or section stays hidden.
                    } finally {
                        canvasProbing = false
                        if (canvasComplete) {
                            latestCanvases = found.toList()
                            clipsCache[target.id] =
                                CachedArtistClips(latestMvs, latestCanvases, mvComplete, canvasComplete)
                        }
                        if (ownsCanvasService) canvasService.dispose()
                    }
                }
            }
        }
    }
    LaunchedEffect(chosen?.id, resolvedArtistName) {
        val target = chosen ?: return@LaunchedEffect
        val artistName = resolvedArtistName.ifBlank { target.name }
        snapshotFlow { clipFilterState.text.toString() }
            .collect { raw ->
                val filter = raw.trim()
                if (filter.length < 2) {
                    remoteFilterMvs = emptyList()
                    remoteFilterSearching = false
                    return@collect
                }
                remoteFilterSearching = true
                delay(350)
                if (clipFilterState.text.toString().trim() != filter) return@collect
                val searchQuery =
                    if (artistName.isNotBlank() && !filter.contains(artistName, ignoreCase = true)) {
                        "$artistName $filter"
                    } else {
                        filter
                    }
                val hits = fetchVideoSearchPages(searchQuery, maxPages = 1)
                val matched = hits.filter { songMatchesArtistForHeroMv(it, target.id, artistName) }
                val unmatched = hits.filterNot { songMatchesArtistForHeroMv(it, target.id, artistName) }
                remoteFilterMvs =
                    (matched + unmatched)
                        .filter { it.id.isNotBlank() && !it.isPodcast && !it.isUploaded }
                        .distinctBy { it.id }
                remoteFilterSearching = false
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
                                        onChosenChange(entry)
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
                                        onChosenChange(entry)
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
                                        onChosenChange(entry)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val current = remember(picks, target.id) { heroPickFor(picks, target.id) }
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
                        TextButton({ onChosenChange(null) }, shapes = ButtonDefaults.shapes()) {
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
                    OutlinedTextField(
                        state = clipFilterState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = { Text(stringResource(Res.string.artist_hero_pick_filter_hint)) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                    )
                    val filterQuery = clipFilterState.text.toString().trim()
                    val filteredCanvases =
                        remember(canvasClips, filterQuery) {
                            if (filterQuery.isBlank()) {
                                canvasClips
                            } else {
                                canvasClips.filter { songMatchesClipFilter(it, filterQuery) }
                            }
                        }
                    val displayedMvs =
                        remember(mvClips, remoteFilterMvs, filterQuery) {
                            if (filterQuery.isBlank()) {
                                mvClips
                            } else {
                                val localHits = mvClips.filter { songMatchesClipFilter(it, filterQuery) }
                                val seen = localHits.mapTo(mutableSetOf()) { it.id }
                                localHits + remoteFilterMvs.filter { seen.add(it.id) }
                            }
                        }
                    val artistDisplayName = resolvedArtistName.ifBlank { target.name }
                    DragScrollableColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                        if (filterQuery.isBlank()) {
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
                        }
                        if (pageLoading) {
                            item(key = "loading") { HeroPickerLoadingRow() }
                        }
                        if (filteredCanvases.isNotEmpty()) {
                            item(key = "label-canvas") {
                                HeroPickerSectionLabel(stringResource(Res.string.canvas))
                            }
                            filteredCanvases.forEach { song ->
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
                        if (canvasProbing && filterQuery.isBlank()) {
                            item(key = "canvas-probing") {
                                HeroPickerLoadingRow(stringResource(Res.string.artist_hero_pick_checking_canvas))
                            }
                        }
                        if (displayedMvs.isNotEmpty()) {
                            item(key = "label-mv") {
                                HeroPickerSectionLabel(
                                    "${stringResource(Res.string.artist_hero_pick_section_mv)} (${displayedMvs.size})",
                                )
                            }
                        }
                        displayedMvs.forEach { song ->
                            item(key = "mv-${song.id}") {
                                val typeLabel =
                                    when {
                                        song.isOfficialMusicVideo -> stringResource(Res.string.artist_hero_mv_official)
                                        song.isLive -> stringResource(Res.string.artist_hero_mv_live)
                                        else -> stringResource(Res.string.artist_hero_mv_video)
                                    }
                                val featLabel =
                                    if (isFeaturedCollabHeroMv(song, target.id, artistDisplayName)) {
                                        stringResource(Res.string.artist_hero_mv_feat)
                                    } else {
                                        null
                                    }
                                val artists = song.artists.joinToString(", ") { it.name }
                                val durationLabel =
                                    song.duration?.takeIf { it > 0L }?.let { formatDuration(it * 1000L) }
                                val subtitle =
                                    listOfNotNull(
                                        typeLabel,
                                        featLabel,
                                        artists.takeIf(String::isNotBlank),
                                        durationLabel,
                                    ).joinToString(" · ")
                                val isSelected = current?.songId == song.id && current.kind == HeroPickKind.MV
                                val savedStart = current?.takeIf { isSelected && it.hasTrimRange }?.startMs
                                val savedEnd = current?.takeIf { isSelected && it.hasTrimRange }?.endMs
                                val launchEditor = {
                                    onOpenTrimEditor(
                                        PendingMvTrim(
                                            artist = target,
                                            song = song,
                                            initialStartMs = savedStart,
                                            initialEndMs = savedEnd,
                                        ),
                                    )
                                }
                                HeroPickerChoiceRow(
                                    selected = isSelected,
                                    onClick = {
                                        savePick(song.id, HeroPickKind.MV, savedStart, savedEnd, false)
                                        launchEditor()
                                    },
                                    trailing = {
                                        IconButton(
                                            onClick = launchEditor,
                                            modifier = Modifier.size(36.dp),
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = MetrolistIcons.Outlined.Tune,
                                                contentDescription = stringResource(Res.string.artist_hero_trim_action),
                                                tint =
                                                    if (savedStart != null) {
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
                                            text = subtitle,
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
                        if (remoteFilterSearching && filterQuery.length >= 2) {
                            item(key = "mv-searching") {
                                HeroPickerLoadingRow(stringResource(Res.string.artist_hero_pick_searching_mvs))
                            }
                        } else if (mvExpanding) {
                            item(key = "mv-expanding") {
                                HeroPickerLoadingRow(stringResource(Res.string.artist_hero_pick_loading_more_mvs))
                            }
                        }
                        val nothingFound =
                            !pageLoading &&
                                !canvasProbing &&
                                !mvExpanding &&
                                !remoteFilterSearching &&
                                filteredCanvases.isEmpty() &&
                                displayedMvs.isEmpty()
                        if (nothingFound) {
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

private fun defaultChorusRange(totalDurationMs: Long): Pair<Long, Long> {
    val safeTotal = totalDurationMs.coerceAtLeast(1_000L)
    val durationSec = safeTotal / 1000L
    if (durationSec <= 24L) return 0L to safeTotal
    val clipLenMs = Settings.shared.artistHeroMvSeconds.coerceIn(5, 20) * 1000L
    val maxStartMs = (safeTotal - HERO_TRIM_MIN_SPAN_MS).coerceAtLeast(0L)
    val startMs = ((durationSec * 35L / 100L).coerceIn(20L, 75L) * 1000L).coerceAtMost(maxStartMs)
    val endMs = (startMs + clipLenMs).coerceIn((startMs + HERO_TRIM_MIN_SPAN_MS).coerceAtMost(safeTotal), safeTotal)
    return startMs to endMs
}

/**
 * Fullscreen video + audio clip editor inspired by mobile NLE timelines: live video preview with
 * sound, continuous frame updates while dragging start/end handles or the playhead, quick
 * set-start/set-end actions, and automatic pausing/resuming of the main listening session.
 */
@Composable
private fun HeroMvTrimFullscreenEditor(
    song: SongItem,
    artistName: String,
    initialStartMs: Long?,
    initialEndMs: Long?,
    onCancel: () -> Unit,
    onSave: (Long, Long) -> Unit,
) {
    val playbackController = LocalPlaybackController.current
    val mainPlaybackState by playbackController.state.collectAsState()
    var pausedMainPlayer by remember(song.id) { mutableStateOf(false) }
    var pausedGateReady by remember(song.id) { mutableStateOf(false) }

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
    var userEdited by remember(song.id, initialStartMs, initialEndMs) { mutableStateOf(false) }
    val seedRange =
        remember(song.id, initialStartMs, initialEndMs) {
            if (initialTrim != null) {
                val minSpan = minOf(HERO_TRIM_MIN_SPAN_MS, totalDurationMs).coerceAtLeast(1_000L)
                val safeEnd = initialTrim.second.coerceIn(minSpan, totalDurationMs)
                val safeStart = initialTrim.first.coerceIn(0L, (safeEnd - minSpan).coerceAtLeast(0L))
                safeStart to safeEnd
            } else {
                defaultChorusRange(totalDurationMs)
            }
        }
    var startMs by remember(song.id, initialStartMs, initialEndMs) { mutableLongStateOf(seedRange.first) }
    var endMs by remember(song.id, initialStartMs, initialEndMs) { mutableLongStateOf(seedRange.second) }
    var playheadMs by remember(song.id, initialStartMs, initialEndMs) { mutableLongStateOf(seedRange.first) }
    var loopWithinRange by remember(song.id) { mutableStateOf(true) }
    var playing by remember(song.id) { mutableStateOf(true) }
    var wasPlayingBeforeDrag by remember(song.id) { mutableStateOf(true) }
    var muted by remember(song.id) { mutableStateOf(false) }
    var fillContainer by remember(song.id) { mutableStateOf(false) }
    var activeTarget by remember(song.id) { mutableStateOf<TrimDragTarget?>(null) }
    var seekRequestToken by remember(song.id) { mutableLongStateOf(0L) }
    var seekRequestMs by remember(song.id) { mutableLongStateOf(seedRange.first) }

    var stream by remember(song.id) { mutableStateOf<HeroPreviewStream?>(null) }
    var streamLoading by remember(song.id) { mutableStateOf(true) }
    var streamFailed by remember(song.id) { mutableStateOf(false) }
    var reloadAttempt by remember(song.id) { mutableIntStateOf(0) }
    var forceStreamRefresh by remember(song.id) { mutableStateOf(false) }
    var didAutoRefresh by remember(song.id) { mutableStateOf(false) }
    var failedStreamKeys by remember(song.id) { mutableStateOf(emptySet<Pair<String, String?>>()) }
    var videoReady by remember(song.id) { mutableStateOf(false) }
    var videoBuffering by remember(song.id) { mutableStateOf(true) }

    fun applyResolvedDuration(newDurationMs: Long) {
        if (newDurationMs <= 1_000L) return
        totalDurationMs = newDurationMs
        val minSpan = minOf(HERO_TRIM_MIN_SPAN_MS, newDurationMs).coerceAtLeast(1_000L)
        if (!userEdited && initialTrim == null) {
            val chorus = defaultChorusRange(newDurationMs)
            val shifted = abs(chorus.first - startMs) >= 500L || abs(chorus.second - endMs) >= 500L
            startMs = chorus.first
            endMs = chorus.second
            if (shifted) {
                playheadMs = chorus.first
                seekRequestMs = chorus.first
                seekRequestToken++
            }
        } else {
            val clampedEnd = endMs.coerceIn(minSpan, newDurationMs)
            val clampedStart = startMs.coerceIn(0L, (clampedEnd - minSpan).coerceAtLeast(0L))
            startMs = clampedStart
            endMs = clampedEnd
            playheadMs = playheadMs.coerceIn(0L, newDurationMs)
        }
    }

    fun requestDiscreteSeek(
        targetMs: Long,
        resumePlaying: Boolean = playing,
        keepLoopInRange: Boolean = targetMs in startMs..endMs,
    ) {
        val clamped = targetMs.coerceIn(0L, totalDurationMs)
        playheadMs = clamped
        loopWithinRange = keepLoopInRange
        playing = resumePlaying
        seekRequestMs = clamped
        seekRequestToken++
    }

    // Pause the main listening session while trimming so editor audio never overlaps the queue.
    LaunchedEffect(playbackController, song.id) {
        if (playbackController.state.value.isPlaying) {
            playbackController.togglePlayPause()
            pausedMainPlayer = true
            withTimeoutOrNull(400L) {
                snapshotFlow { playbackController.state.value.isPlaying }.first { !it }
            }
        }
        pausedGateReady = true
    }
    DisposableEffect(playbackController, song.id) {
        onDispose {
            if (pausedMainPlayer && !playbackController.state.value.isPlaying) {
                playbackController.togglePlayPause()
            }
        }
    }
    // If the user externally resumes main playback (e.g. Lock Screen / Control Center), mute & pause editor.
    LaunchedEffect(pausedGateReady, mainPlaybackState.isPlaying) {
        if (pausedGateReady && mainPlaybackState.isPlaying && playing) {
            pausedMainPlayer = false
            playing = false
        }
    }

    // Resolve metadata duration if missing on the SongItem.
    LaunchedEffect(song.id) {
        if (knownDurationMs != null) return@LaunchedEffect
        val fetchedMs =
            runCatching {
                withContext(Dispatchers.IO) { GlobalYouTubeRepository.instance.getSongMetadata(song.id) }
            }.getOrNull()
                ?.duration
                ?.takeIf { it > 0L }
                ?.times(1000L)
        if (fetchedMs != null) applyResolvedDuration(fetchedMs)
    }

    // Resolve the standalone playable MV stream (with audio and ordered fallback candidates).
    LaunchedEffect(song.id, reloadAttempt) {
        stream = null
        streamLoading = true
        streamFailed = false
        videoReady = false
        videoBuffering = true
        val refresh = forceStreamRefresh || reloadAttempt > 0
        val resolved =
            try {
                withTimeoutOrNull(HERO_TRIM_STREAM_TIMEOUT_MS) {
                    resolveHeroPreviewStream(playbackController, song, forceRefresh = refresh)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        val filtered =
            resolved?.let { base ->
                val all = base.allCandidates()
                val fresh = all.filterNot { (it.url to it.audioUrl) in failedStreamKeys }
                val chosen = if (fresh.isNotEmpty()) fresh else all
                chosen.firstOrNull()?.copy(fallbacks = chosen.drop(1))
            }
        streamLoading = false
        if (filtered == null) {
            streamFailed = true
            videoBuffering = false
        } else {
            stream = filtered
        }
    }

    NavigationBackHandler(enabled = true) { onCancel() }

    val coverAlpha by animateFloatAsState(
        targetValue = if (videoReady) 0f else 1f,
        animationSpec = tween(220),
        label = "trimEditorCoverAlpha",
    )
    val subtitle = song.artists.joinToString(", ") { it.name }.ifBlank { artistName }
    val isScrubbing = activeTarget != null
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
    val bottomInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom))

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(EDITOR_STUDIO_BG)
                .clickable(interactionSource = null, indication = null) {},
    ) {
        // Top header bar: close/cancel, song title, Fit/Fill preview toggle, primary Save pill.
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(topInsets)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(40.dp).background(Color.White.copy(alpha = 0.12f), CircleShape),
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = MetrolistIcons.Default.Close,
                    contentDescription = stringResource(Res.string.cancel),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = { fillContainer = !fillContainer },
                modifier = Modifier.size(40.dp).background(Color.White.copy(alpha = 0.12f), CircleShape),
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector =
                        if (fillContainer) MetrolistIcons.Outlined.FullscreenExit else MetrolistIcons.Outlined.Fullscreen,
                    contentDescription =
                        stringResource(
                            if (fillContainer) Res.string.artist_hero_trim_fit_frame else Res.string.artist_hero_trim_fill_frame,
                        ),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Button(
                onClick = { onSave(startMs, endMs) },
                enabled = endMs > startMs,
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = EDITOR_STUDIO_BG,
                        disabledContainerColor = Color.White.copy(alpha = 0.28f),
                        disabledContentColor = EDITOR_STUDIO_BG.copy(alpha = 0.6f),
                    ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(Res.string.save),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }

        // Large live video viewport (never wrap UIKitView in graphicsLayer alpha).
        val viewportPadding = if (fillContainer) 0.dp else 14.dp
        val viewportShape = if (fillContainer) RoundedCornerShape(0.dp) else RoundedCornerShape(18.dp)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = viewportPadding, vertical = 4.dp)
                    .clip(viewportShape)
                    .background(Color.Black)
                    .clickable(interactionSource = null, indication = null) {
                        if (stream != null && !streamFailed) {
                            if (!playing && loopWithinRange && playheadMs >= endMs - 150L) {
                                requestDiscreteSeek(startMs, resumePlaying = true, keepLoopInRange = true)
                            } else {
                                playing = !playing
                            }
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            val activeStream = stream
            if (activeStream != null && !streamFailed) {
                MobileHeroTrimVideo(
                    stream = activeStream,
                    scrubPositionMs = playheadMs,
                    scrubbing = isScrubbing,
                    seekRequestToken = seekRequestToken,
                    seekRequestMs = seekRequestMs,
                    loopStartMs = startMs,
                    loopEndMs = endMs,
                    loopWithinRange = loopWithinRange,
                    playing = playing && pausedGateReady,
                    audioEnabled = !muted && pausedGateReady,
                    fillContainer = fillContainer,
                    modifier = Modifier.fillMaxSize(),
                    onPositionChanged = { pos ->
                        if (activeTarget == null) {
                            playheadMs = pos.coerceIn(0L, totalDurationMs)
                        }
                    },
                    onDurationResolved = { resolvedMs -> applyResolvedDuration(resolvedMs) },
                    onReadyChanged = { ready -> videoReady = ready },
                    onBufferingChanged = { buffering -> videoBuffering = buffering },
                    onFailed = {
                        val failedKeys = activeStream.allCandidates().map { it.url to it.audioUrl }
                        failedStreamKeys = failedStreamKeys + failedKeys
                        if (!didAutoRefresh) {
                            // Direct clients all failed in AVPlayer (e.g. HTTP 403 without PO token):
                            // run one automatic refresh pass via StreamResolver before showing an error.
                            didAutoRefresh = true
                            forceStreamRefresh = true
                            reloadAttempt++
                        } else {
                            streamFailed = true
                            videoBuffering = false
                        }
                    },
                )
            }

            // Static blurred artwork + thumbnail drawn AFTER UIKitView until the first seeked frame renders.
            if (coverAlpha > 0.005f) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = coverAlpha }
                            .background(Color(0xFF14141A)),
                    contentAlignment = Alignment.Center,
                ) {
                    BlurredArtworkBackground(
                        url = song.thumbnail,
                        modifier = Modifier.fillMaxSize(),
                        blurRadiusPx = with(LocalDensity.current) { 42.dp.toPx() },
                        scrimAlpha = 0.55f,
                    )
                    if (song.thumbnail != null) {
                        AsyncImage(
                            url = song.thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                        )
                    }
                }
            }

            // Live loading / error / paused badge centered cleanly above video.
            when {
                streamFailed -> {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.artist_hero_trim_load_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                            )
                            Button(
                                onClick = {
                                    failedStreamKeys = emptySet()
                                    forceStreamRefresh = true
                                    reloadAttempt++
                                },
                                shape = CircleShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = EDITOR_STUDIO_BG,
                                    ),
                            ) {
                                Text(stringResource(Res.string.retry), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                streamLoading || !videoReady -> {
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(Res.string.artist_hero_trim_loading_video),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                        }
                    }
                }

                videoBuffering -> {
                    Box(
                        modifier =
                            Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.48f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.2.dp,
                        )
                    }
                }

                !playing && !isScrubbing -> {
                    Box(
                        modifier =
                            Modifier
                                .size(58.dp)
                                .background(Color.Black.copy(alpha = 0.52f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Rounded.PlayArrow,
                            contentDescription = stringResource(Res.string.play),
                            tint = Color.White,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
            }

            // Floating high-contrast time indicator while actively dragging a handle or the playhead.
            if (isScrubbing) {
                val badgeText =
                    when (activeTarget) {
                        TrimDragTarget.START -> "${formatTrimPrecise(startMs)} → ${formatDuration(endMs)}"
                        TrimDragTarget.END -> "${formatDuration(startMs)} → ${formatTrimPrecise(endMs)}"
                        TrimDragTarget.WINDOW -> "${formatDuration(startMs)} – ${formatDuration(endMs)}"
                        TrimDragTarget.PLAYHEAD, null -> formatTrimPrecise(playheadMs)
                    }
                Surface(
                    color = Color.Black.copy(alpha = 0.78f),
                    shape = CircleShape,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Bottom CapCut-style timeline dock.
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(EDITOR_PANEL_BG)
                    .windowInsetsPadding(bottomInsets)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Transport controls row: live timestamp · Replay / PlayPause / Mute · selected duration pill.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = formatTrimPrecise(playheadMs),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                    )
                    Text(
                        text = "/ ${formatDuration(totalDurationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.56f),
                        maxLines = 1,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconButton(
                        onClick = { requestDiscreteSeek(startMs, resumePlaying = true, keepLoopInRange = true) },
                        modifier = Modifier.size(38.dp).background(Color.White.copy(alpha = 0.12f), CircleShape),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Outlined.Replay,
                            contentDescription = stringResource(Res.string.artist_hero_trim_replay),
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            if (!playing && loopWithinRange && playheadMs >= endMs - 150L) {
                                requestDiscreteSeek(startMs, resumePlaying = true, keepLoopInRange = true)
                            } else {
                                playing = !playing
                            }
                        },
                        enabled = stream != null && !streamFailed,
                        modifier = Modifier.size(46.dp).background(Color.White, CircleShape),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = if (playing) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (playing) Res.string.pause else Res.string.play),
                            tint = EDITOR_STUDIO_BG,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    IconButton(
                        onClick = { muted = !muted },
                        modifier = Modifier.size(38.dp).background(Color.White.copy(alpha = 0.12f), CircleShape),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector =
                                if (muted) {
                                    MetrolistIcons.AutoMirrored.Filled.VolumeOff
                                } else {
                                    MetrolistIcons.AutoMirrored.Filled.VolumeUp
                                },
                            contentDescription = stringResource(if (muted) Res.string.unmute else Res.string.mute),
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text =
                                stringResource(
                                    Res.string.artist_hero_trim_duration,
                                    formatDuration((endMs - startMs).coerceAtLeast(0L)),
                                ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            // Start / end labels above the timeline.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val startLit = activeTarget == TrimDragTarget.START || activeTarget == TrimDragTarget.WINDOW
                val endLit = activeTarget == TrimDragTarget.END || activeTarget == TrimDragTarget.WINDOW
                Text(
                    text = formatTrimPrecise(startMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (startLit) Color.White else Color.White.copy(alpha = 0.72f),
                    fontWeight = if (startLit) FontWeight.Bold else FontWeight.Medium,
                )
                Text(
                    text = stringResource(Res.string.artist_hero_trim_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.48f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = 420.dp),
                )
                Text(
                    text = formatTrimPrecise(endMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (endLit) Color.White else Color.White.copy(alpha = 0.72f),
                    fontWeight = if (endLit) FontWeight.Bold else FontWeight.Medium,
                )
            }

            // Interactive CapCut filmstrip timeline + live playhead scrubber.
            HeroMvTrimTimeline(
                thumbnailUrl = song.thumbnail,
                totalDurationMs = totalDurationMs,
                startMs = startMs,
                endMs = endMs,
                playheadMs = playheadMs,
                activeTarget = activeTarget,
                onDragStart = { target ->
                    wasPlayingBeforeDrag = playing
                    activeTarget = target
                    playing = false
                },
                onDragEnd = { finishedTarget ->
                    activeTarget = null
                    when (finishedTarget) {
                        TrimDragTarget.START, TrimDragTarget.WINDOW -> {
                            playheadMs = startMs
                            loopWithinRange = true
                            playing = wasPlayingBeforeDrag
                        }

                        TrimDragTarget.END -> {
                            val resumeAt =
                                if (wasPlayingBeforeDrag) {
                                    (endMs - HERO_TRIM_END_PREVIEW_LEAD_MS).coerceAtLeast(startMs)
                                } else {
                                    endMs
                                }
                            playheadMs = resumeAt
                            loopWithinRange = true
                            playing = wasPlayingBeforeDrag
                        }

                        TrimDragTarget.PLAYHEAD -> {
                            loopWithinRange = playheadMs in startMs..(endMs - 150L).coerceAtLeast(startMs)
                            playing = wasPlayingBeforeDrag
                        }
                    }
                },
                onRangeChange = { newStart, newEnd, focusMs ->
                    userEdited = true
                    startMs = newStart
                    endMs = newEnd
                    playheadMs = focusMs
                    loopWithinRange = true
                },
                onPlayheadScrub = { newPos ->
                    playheadMs = newPos
                },
                onTapSeek = { tapMs ->
                    requestDiscreteSeek(
                        targetMs = tapMs,
                        resumePlaying = playing,
                        keepLoopInRange = tapMs in startMs..(endMs - 150L).coerceAtLeast(startMs),
                    )
                },
            )

            // Quick NLE action pills: Set start at playhead · Set end at playhead · Default chorus.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val minSpan = minOf(HERO_TRIM_MIN_SPAN_MS, totalDurationMs).coerceAtLeast(1_000L)
                EditorChipButton(
                    label = stringResource(Res.string.artist_hero_trim_set_start),
                    onClick = {
                        userEdited = true
                        val targetStart = snapTrimMs(playheadMs.toFloat(), totalDurationMs)
                        val clampedStart = targetStart.coerceIn(0L, (totalDurationMs - minSpan).coerceAtLeast(0L))
                        startMs = clampedStart
                        if (endMs - clampedStart < minSpan) {
                            endMs = (clampedStart + minSpan).coerceAtMost(totalDurationMs)
                        }
                        requestDiscreteSeek(clampedStart, resumePlaying = playing, keepLoopInRange = true)
                    },
                )
                EditorChipButton(
                    label = stringResource(Res.string.artist_hero_trim_set_end),
                    onClick = {
                        userEdited = true
                        val targetEnd = snapTrimMs(playheadMs.toFloat(), totalDurationMs)
                        val clampedEnd = targetEnd.coerceIn(minSpan, totalDurationMs)
                        endMs = clampedEnd
                        if (clampedEnd - startMs < minSpan) {
                            startMs = (clampedEnd - minSpan).coerceAtLeast(0L)
                        }
                        val previewFrom =
                            if (playing) {
                                (clampedEnd - HERO_TRIM_END_PREVIEW_LEAD_MS).coerceAtLeast(startMs)
                            } else {
                                clampedEnd
                            }
                        requestDiscreteSeek(previewFrom, resumePlaying = playing, keepLoopInRange = true)
                    },
                )
                EditorChipButton(
                    label = stringResource(Res.string.artist_hero_trim_chorus),
                    onClick = {
                        userEdited = true
                        val chorus = defaultChorusRange(totalDurationMs)
                        startMs = chorus.first
                        endMs = chorus.second
                        requestDiscreteSeek(chorus.first, resumePlaying = true, keepLoopInRange = true)
                    },
                )
            }
        }
    }
}

@Composable
private fun EditorChipButton(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.11f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeroMvTrimTimeline(
    thumbnailUrl: String?,
    totalDurationMs: Long,
    startMs: Long,
    endMs: Long,
    playheadMs: Long,
    activeTarget: TrimDragTarget?,
    onDragStart: (TrimDragTarget) -> Unit,
    onDragEnd: (TrimDragTarget) -> Unit,
    onRangeChange: (newStartMs: Long, newEndMs: Long, focusMs: Long) -> Unit,
    onPlayheadScrub: (Long) -> Unit,
    onTapSeek: (Long) -> Unit,
) {
    val safeDurationMs = totalDurationMs.coerceAtLeast(1_000L)
    val latestDurationMs by rememberUpdatedState(safeDurationMs)
    val latestStartMs by rememberUpdatedState(startMs)
    val latestEndMs by rememberUpdatedState(endMs)
    val latestPlayheadMs by rememberUpdatedState(playheadMs)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnRange by rememberUpdatedState(onRangeChange)
    val latestOnPlayhead by rememberUpdatedState(onPlayheadScrub)
    val latestOnTap by rememberUpdatedState(onTapSeek)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Time ruler markers above the filmstrip.
        val marks = 5
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            for (i in 0 until marks) {
                val ms = (safeDurationMs * i) / (marks - 1)
                Text(
                    text = formatDuration(ms),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.44f),
                )
            }
        }

        // Filmstrip + handles + glowing playhead.
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(78.dp),
        ) {
            // Soft thumbnail strip tint underneath the canvas brackets.
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1F2028)),
            ) {
                if (thumbnailUrl != null) {
                    AsyncImage(
                        url = thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.36f },
                    )
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.Black.copy(alpha = 0.25f),
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.25f),
                                        ),
                                    ),
                                ),
                    )
                }
            }

            Canvas(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .pointerInput(safeDurationMs) {
                            val handleWidthPx = 18.dp.toPx()
                            detectTapGestures { offset ->
                                val trackWidth = (size.width - handleWidthPx * 2f).coerceAtLeast(1f)
                                val frac = ((offset.x - handleWidthPx) / trackWidth).coerceIn(0f, 1f)
                                val targetMs = snapTrimMs(frac * latestDurationMs.toFloat(), latestDurationMs)
                                latestOnTap(targetMs)
                            }
                        }.pointerInput(safeDurationMs) {
                            val handleWidthPx = 18.dp.toPx()
                            var currentTarget: TrimDragTarget? = null
                            var rawStart = 0f
                            var rawEnd = 0f
                            var rawPlayhead = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { startOffset ->
                                    val duration = latestDurationMs.toFloat()
                                    val trackLeft = handleWidthPx
                                    val trackWidth = (size.width - handleWidthPx * 2f).coerceAtLeast(1f)
                                    rawStart = latestStartMs.toFloat()
                                    rawEnd = latestEndMs.toFloat()
                                    rawPlayhead = latestPlayheadMs.toFloat()
                                    val selLeft = trackLeft + (rawStart / duration) * trackWidth
                                    val selRight = trackLeft + (rawEnd / duration) * trackWidth
                                    val playheadX = trackLeft + (rawPlayhead / duration) * trackWidth
                                    val leftCenter = selLeft - handleWidthPx * 0.5f
                                    val rightCenter = selRight + handleWidthPx * 0.5f
                                    val distLeft = abs(startOffset.x - leftCenter)
                                    val distRight = abs(startOffset.x - rightCenter)
                                    val distPlayhead = abs(startOffset.x - playheadX)
                                    val handleHitSlop = handleWidthPx * 1.65f
                                    val playheadHitSlop = 16.dp.toPx()
                                    val canSlideWindow = (rawEnd - rawStart) < duration - HERO_TRIM_STEP_MS
                                    val topKnobZone = startOffset.y <= 18.dp.toPx()
                                    val picked =
                                        when {
                                            topKnobZone -> TrimDragTarget.PLAYHEAD
                                            distLeft <= handleHitSlop && distLeft <= distRight -> TrimDragTarget.START
                                            distRight <= handleHitSlop -> TrimDragTarget.END
                                            distPlayhead <= playheadHitSlop -> TrimDragTarget.PLAYHEAD
                                            canSlideWindow && startOffset.x in selLeft..selRight -> TrimDragTarget.WINDOW
                                            else -> TrimDragTarget.PLAYHEAD
                                        }
                                    currentTarget = picked
                                    latestOnDragStart(picked)
                                    if (picked == TrimDragTarget.PLAYHEAD && (topKnobZone || distPlayhead > playheadHitSlop)) {
                                        val frac = ((startOffset.x - trackLeft) / trackWidth).coerceIn(0f, 1f)
                                        rawPlayhead = frac * duration
                                        latestOnPlayhead(snapTrimMs(rawPlayhead, latestDurationMs))
                                    }
                                },
                                onDragEnd = {
                                    val finished = currentTarget ?: return@detectHorizontalDragGestures
                                    currentTarget = null
                                    latestOnDragEnd(finished)
                                },
                                onDragCancel = {
                                    val finished = currentTarget ?: return@detectHorizontalDragGestures
                                    currentTarget = null
                                    latestOnDragEnd(finished)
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
                                        TrimDragTarget.START -> {
                                            rawStart = (rawStart + deltaMs).coerceIn(0f, (rawEnd - minSpan).coerceAtLeast(0f))
                                            val maxStart = (latestEndMs - minSpanLong).coerceAtLeast(0L)
                                            val snapped = snapTrimMs(rawStart, durationLong).coerceIn(0L, maxStart)
                                            if (snapped != latestStartMs) {
                                                latestOnRange(snapped, latestEndMs, snapped)
                                            }
                                        }

                                        TrimDragTarget.END -> {
                                            rawEnd = (rawEnd + deltaMs).coerceIn((rawStart + minSpan).coerceAtMost(duration), duration)
                                            val minEnd = (latestStartMs + minSpanLong).coerceAtMost(durationLong)
                                            val snapped = snapTrimMs(rawEnd, durationLong).coerceIn(minEnd, durationLong)
                                            if (snapped != latestEndMs) {
                                                latestOnRange(latestStartMs, snapped, snapped)
                                            }
                                        }

                                        TrimDragTarget.WINDOW -> {
                                            val span = (rawEnd - rawStart).coerceAtLeast(minSpan)
                                            val spanLong = (latestEndMs - latestStartMs).coerceAtLeast(minSpanLong)
                                            rawStart = (rawStart + deltaMs).coerceIn(0f, (duration - span).coerceAtLeast(0f))
                                            rawEnd = rawStart + span
                                            val maxStart = (durationLong - spanLong).coerceAtLeast(0L)
                                            val snappedStart = snapTrimMs(rawStart, durationLong).coerceIn(0L, maxStart)
                                            val snappedEnd = (snappedStart + spanLong).coerceAtMost(durationLong)
                                            if (snappedStart != latestStartMs || snappedEnd != latestEndMs) {
                                                latestOnRange(snappedStart, snappedEnd, snappedStart)
                                            }
                                        }

                                        TrimDragTarget.PLAYHEAD -> {
                                            rawPlayhead = (rawPlayhead + deltaMs).coerceIn(0f, duration)
                                            val snapped = snapTrimMs(rawPlayhead, durationLong)
                                            if (snapped != latestPlayheadMs) {
                                                latestOnPlayhead(snapped)
                                            }
                                        }
                                    }
                                },
                            )
                        },
            ) {
                val w = size.width
                val h = size.height
                val handleW = 18.dp.toPx()
                val railTop = 6.dp.toPx()
                val railBottom = h - 6.dp.toPx()
                val railHeight = (railBottom - railTop).coerceAtLeast(1f)
                val borderH = 3.dp.toPx()
                val innerTop = railTop + borderH
                val innerHeight = (railHeight - borderH * 2f).coerceAtLeast(1f)
                val trackLeft = handleW
                val trackRight = (w - handleW).coerceAtLeast(trackLeft + 1f)
                val trackWidth = trackRight - trackLeft

                val startFrac = (startMs.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 1f)
                val endFrac = (endMs.toFloat() / safeDurationMs.toFloat()).coerceIn(startFrac, 1f)
                val playheadFrac = (playheadMs.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 1f)
                val selLeft = trackLeft + startFrac * trackWidth
                val selRight = trackLeft + endFrac * trackWidth
                val playheadX = trackLeft + playheadFrac * trackWidth

                // Filmstrip cell dividers + subtle waveform cadence bars.
                val frameCount = 10
                for (i in 1 until frameCount) {
                    val x = trackLeft + (trackWidth * i) / frameCount
                    drawLine(
                        color = Color.White.copy(alpha = 0.16f),
                        start = Offset(x, innerTop + 2.dp.toPx()),
                        end = Offset(x, innerTop + innerHeight - 2.dp.toPx()),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                val barCount = 48
                val barWidth = 2.dp.toPx()
                val stepX = trackWidth / barCount
                for (i in 0 until barCount) {
                    val x = trackLeft + stepX * (i + 0.5f) - barWidth * 0.5f
                    val weight = 0.22f + (((i * 7 + 3) % 11) / 10f) * 0.52f
                    val barH = innerHeight * weight
                    val barTop = innerTop + (innerHeight - barH) * 0.5f
                    val inside = x in selLeft..selRight
                    drawRoundRect(
                        color = if (inside) Color.White.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.22f),
                        topLeft = Offset(x, barTop),
                        size = Size(barWidth, barH),
                        cornerRadius = CornerRadius(barWidth * 0.5f, barWidth * 0.5f),
                    )
                }

                // Dimmed masks over trimmed-out outer sections.
                val dimMask = Color.Black.copy(alpha = 0.64f)
                if (selLeft > trackLeft) {
                    drawRect(color = dimMask, topLeft = Offset(trackLeft, innerTop), size = Size(selLeft - trackLeft, innerHeight))
                }
                if (trackRight > selRight) {
                    drawRect(color = dimMask, topLeft = Offset(selRight, innerTop), size = Size(trackRight - selRight, innerHeight))
                }

                // Soft highlight inside selected window.
                drawRect(
                    color = Color.White.copy(alpha = if (activeTarget == TrimDragTarget.WINDOW) 0.18f else 0.08f),
                    topLeft = Offset(selLeft, innerTop),
                    size = Size((selRight - selLeft).coerceAtLeast(0f), innerHeight),
                )

                val frameColor = if (activeTarget == TrimDragTarget.WINDOW) EDITOR_HANDLE_ACTIVE_COLOR else EDITOR_HANDLE_COLOR
                val leftColor =
                    if (activeTarget == TrimDragTarget.START || activeTarget == TrimDragTarget.WINDOW) {
                        EDITOR_HANDLE_ACTIVE_COLOR
                    } else {
                        EDITOR_HANDLE_COLOR
                    }
                val rightColor =
                    if (activeTarget == TrimDragTarget.END || activeTarget == TrimDragTarget.WINDOW) {
                        EDITOR_HANDLE_ACTIVE_COLOR
                    } else {
                        EDITOR_HANDLE_COLOR
                    }

                // Top and bottom rails connecting both handles.
                val selRailWidth = (selRight - selLeft + 2f).coerceAtLeast(0f)
                drawRect(color = frameColor, topLeft = Offset(selLeft - 1f, railTop), size = Size(selRailWidth, borderH))
                drawRect(color = frameColor, topLeft = Offset(selLeft - 1f, railBottom - borderH), size = Size(selRailWidth, borderH))

                // CapCut-style outer-rounded start & end bracket handles.
                val handleRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                val leftX = selLeft - handleW
                drawRoundRect(
                    color = leftColor,
                    topLeft = Offset(leftX, railTop),
                    size = Size(handleW, railHeight),
                    cornerRadius = handleRadius,
                )
                drawRect(color = leftColor, topLeft = Offset(leftX + handleW * 0.5f, railTop), size = Size(handleW * 0.5f, railHeight))

                drawRoundRect(
                    color = rightColor,
                    topLeft = Offset(selRight, railTop),
                    size = Size(handleW, railHeight),
                    cornerRadius = handleRadius,
                )
                drawRect(color = rightColor, topLeft = Offset(selRight, railTop), size = Size(handleW * 0.5f, railHeight))

                // Dark inner grip bars on each handle.
                val gripW = 3.dp.toPx()
                val gripH = 22.dp.toPx()
                val gripTop = railTop + (railHeight - gripH) * 0.5f
                val gripRadius = CornerRadius(gripW * 0.5f, gripW * 0.5f)
                drawRoundRect(
                    color = EDITOR_STUDIO_BG,
                    topLeft = Offset(leftX + (handleW - gripW) * 0.5f, gripTop),
                    size = Size(gripW, gripH),
                    cornerRadius = gripRadius,
                )
                drawRoundRect(
                    color = EDITOR_STUDIO_BG,
                    topLeft = Offset(selRight + (handleW - gripW) * 0.5f, gripTop),
                    size = Size(gripW, gripH),
                    cornerRadius = gripRadius,
                )

                // Live playhead bar with dark halo and top knob.
                val playheadW = if (activeTarget == TrimDragTarget.PLAYHEAD) 3.5.dp.toPx() else 2.5.dp.toPx()
                val haloW = playheadW + 2.5.dp.toPx()
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.55f),
                    topLeft = Offset(playheadX - haloW * 0.5f, 1.dp.toPx()),
                    size = Size(haloW, h - 2.dp.toPx()),
                    cornerRadius = CornerRadius(haloW * 0.5f, haloW * 0.5f),
                )
                drawRoundRect(
                    color = EDITOR_PLAYHEAD_COLOR,
                    topLeft = Offset(playheadX - playheadW * 0.5f, 2.dp.toPx()),
                    size = Size(playheadW, h - 4.dp.toPx()),
                    cornerRadius = CornerRadius(playheadW * 0.5f, playheadW * 0.5f),
                )
                val knobW = if (activeTarget == TrimDragTarget.PLAYHEAD) 12.dp.toPx() else 9.dp.toPx()
                val knobH = 6.dp.toPx()
                drawRoundRect(
                    color = EDITOR_PLAYHEAD_COLOR,
                    topLeft = Offset(playheadX - knobW * 0.5f, 0f),
                    size = Size(knobW, knobH),
                    cornerRadius = CornerRadius(knobH * 0.5f, knobH * 0.5f),
                )
            }
        }
    }
}

private fun snapTrimMs(
    rawMs: Float,
    durationMs: Long,
): Long = ((rawMs / HERO_TRIM_STEP_MS).roundToLong() * HERO_TRIM_STEP_MS).coerceIn(0L, durationMs)

private fun formatTrimPrecise(ms: Long): String {
    val totalTenths = (ms.coerceAtLeast(0L) + 50L) / 100L
    val tenths = totalTenths % 10L
    val totalSeconds = totalTenths / 10L
    val seconds = totalSeconds % 60L
    val minutes = totalSeconds / 60L
    val secStr = if (seconds < 10L) "0$seconds" else "$seconds"
    return "$minutes:$secStr.$tenths"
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

private fun extractInitialArtistVideos(
    page: ArtistPageResult?,
    allSongs: List<SongItem>,
): List<SongItem> {
    val fromVideoShelves =
        if (page == null) {
            emptyList()
        } else {
            page.videoSections
                .flatMap { title -> page.sections[title].orEmpty() }
                .filterIsInstance<SongItem>()
                .filter { it.id.isNotBlank() && !it.isPodcast && !it.isUploaded }
        }
    val fromOtherSections = allSongs.filter { it.isVideoSong && !it.isPodcast }
    return (fromVideoShelves + fromOtherSections).distinctBy { it.id }
}

private suspend fun fetchFullArtistVideoShelves(
    page: ArtistPageResult?,
    initialVideos: List<SongItem>,
): List<SongItem> {
    if (page == null) return initialVideos
    val repo = GlobalYouTubeRepository.instance
    val targets =
        page.videoSections
            .mapNotNull { title ->
                val (browseId, params) = page.sectionBrowseIds[title] ?: return@mapNotNull null
                val nonBlankBrowseId = browseId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                nonBlankBrowseId to params
            }.distinct()
    if (targets.isEmpty()) return initialVideos
    val expanded =
        coroutineScope {
            targets
                .map { (browseId, params) ->
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(HERO_PICK_MV_SHELF_TIMEOUT_MS) {
                            try {
                                val full = repo.getBrowseItems(browseId, params)
                                val raw =
                                    if (full.isNotEmpty()) {
                                        full
                                    } else {
                                        repo
                                            .getBrowsePageData(browseId, params, loadAllPages = true)
                                            .sections
                                            .flatMap { it.items }
                                    }
                                raw.filterIsInstance<SongItem>().filter { !it.isPodcast && !it.isUploaded }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }.orEmpty()
                    }
                }.awaitAll()
                .flatten()
        }
    return (expanded + initialVideos).distinctBy { it.id }
}

private suspend fun fetchArtistHeroMvSearchResults(artistName: String): List<SongItem> {
    val trimmed = artistName.trim()
    if (trimmed.isEmpty()) return emptyList()
    val queries =
        listOf(
            trimmed to HERO_PICK_MV_SEARCH_PAGES,
            "$trimmed feat" to HERO_PICK_MV_COLLAB_PAGES,
            "$trimmed official music video" to HERO_PICK_MV_COLLAB_PAGES,
        )
    return coroutineScope {
        queries
            .map { (query, pages) ->
                async(Dispatchers.IO) { fetchVideoSearchPages(query, pages) }
            }.awaitAll()
            .flatten()
            .distinctBy { it.id }
    }
}

private suspend fun fetchVideoSearchPages(
    query: String,
    maxPages: Int,
): List<SongItem> {
    val repo = GlobalYouTubeRepository.instance
    val collected = mutableListOf<SongItem>()
    val seenIds = mutableSetOf<String>()
    var continuation: String? = null
    var loadedPages = 0
    while (loadedPages < maxPages) {
        loadedPages++
        val page =
            withTimeoutOrNull(HERO_PICK_MV_SEARCH_TIMEOUT_MS) {
                try {
                    withContext(Dispatchers.IO) {
                        repo.searchFiltered(
                            query = query,
                            filter = SearchFilter.VIDEO,
                            continuation = continuation,
                            recordSearchHistory = false,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            } ?: break
        page.items
            .filterIsInstance<SongItem>()
            .forEach { song ->
                if (song.id.isNotBlank() && !song.isPodcast && !song.isUploaded && seenIds.add(song.id)) {
                    collected += song
                }
            }
        val next = page.continuation?.takeIf(String::isNotBlank) ?: break
        if (next == continuation) break
        continuation = next
    }
    return collected
}

private fun songMatchesClipFilter(
    song: SongItem,
    query: String,
): Boolean {
    if (song.title.contains(query, ignoreCase = true)) return true
    return song.artists.any { it.name.contains(query, ignoreCase = true) }
}

private fun normalizeHeroMvText(raw: String): String {
    val out = StringBuilder(raw.length)
    var lastWasSpace = true
    for (ch in raw.lowercase()) {
        if (ch.isLetterOrDigit()) {
            out.append(ch)
            lastWasSpace = false
        } else if (!lastWasSpace) {
            out.append(' ')
            lastWasSpace = true
        }
    }
    return out.toString().trim()
}

private fun containsHeroMvArtistTerm(
    haystackRaw: String,
    needleRaw: String,
): Boolean {
    val needle = normalizeHeroMvText(needleRaw)
    if (needle.isEmpty()) return false
    val haystack = normalizeHeroMvText(haystackRaw)
    if (haystack.isEmpty()) return false
    if (haystack == needle) return true
    val hasCjk = needle.any { it.code >= 0x2E80 }
    if (hasCjk) {
        return needle.length >= 2 && haystack.contains(needle)
    }
    var startIndex = haystack.indexOf(needle)
    while (startIndex >= 0) {
        val endIndex = startIndex + needle.length
        val leftOk = startIndex == 0 || !haystack[startIndex - 1].isLetterOrDigit()
        val rightOk = endIndex == haystack.length || !haystack[endIndex].isLetterOrDigit()
        if (leftOk && rightOk) return true
        startIndex = haystack.indexOf(needle, startIndex + 1)
    }
    return false
}

private val HERO_MV_FEAT_MARKERS = listOf("feat", "ft", "featuring")

/**
 * Matches videos belonging to [artistId] / [artistName], including collaborations where the artist
 * appears as a secondary/featured credit or in the video title (`feat.`, `ft.`, `with`).
 */
internal fun songMatchesArtistForHeroMv(
    song: SongItem,
    artistId: String,
    artistName: String,
): Boolean {
    if (artistId.isNotBlank() && song.artists.any { it.id == artistId }) return true
    if (artistName.isBlank()) return false
    if (song.artists.any { containsHeroMvArtistTerm(it.name, artistName) }) return true
    return containsHeroMvArtistTerm(song.title, artistName)
}

/**
 * Identifies videos where the target artist is featured (`feat.` / guest artist) on another
 * artist's release rather than the primary credited artist.
 */
internal fun isFeaturedCollabHeroMv(
    song: SongItem,
    artistId: String,
    artistName: String,
): Boolean {
    val first = song.artists.firstOrNull()
    val firstMatches =
        first != null &&
            (
                (artistId.isNotBlank() && first.id == artistId) ||
                    (artistName.isNotBlank() && containsHeroMvArtistTerm(first.name, artistName))
            )
    if (first != null && !firstMatches) {
        return songMatchesArtistForHeroMv(song, artistId, artistName)
    }
    val normTitle = normalizeHeroMvText(song.title)
    val normArtist = normalizeHeroMvText(artistName)
    if (normArtist.isEmpty()) return false
    for (marker in HERO_MV_FEAT_MARKERS) {
        val idx = normTitle.indexOf(" $marker ")
        if (idx >= 0) {
            val afterFeat = normTitle.substring(idx + marker.length + 2)
            if (containsHeroMvArtistTerm(afterFeat, artistName)) return true
        }
    }
    return false
}

/**
 * Merges the artist's own YouTube video shelves with video search results (for `feat.` collabs and
 * alternate versions). Deduplicates strictly by `videoId` ([SongItem.id]) — never by song title —
 * so every distinct version of a song stays selectable.
 */
internal fun mergeArtistHeroMvCandidates(
    ownShelfSongs: List<SongItem>,
    searchedSongs: List<SongItem>,
    artistId: String,
    artistName: String,
    savedMvSongId: String?,
    maxRows: Int = HERO_PICK_MV_ROWS,
): List<SongItem> {
    val ownIds = mutableSetOf<String>()
    val byId = linkedMapOf<String, SongItem>()
    for (song in ownShelfSongs) {
        if (song.id.isBlank() || song.isPodcast || song.isUploaded) continue
        ownIds += song.id
        if (song.id !in byId) byId[song.id] = song
    }
    for (song in searchedSongs) {
        if (song.id.isBlank() || song.isPodcast || song.isUploaded) continue
        if (!songMatchesArtistForHeroMv(song, artistId, artistName)) continue
        val existing = byId[song.id]
        if (existing == null) {
            byId[song.id] = song
        } else if (!existing.isOfficialMusicVideo && song.isOfficialMusicVideo) {
            byId[song.id] = song
        }
    }
    return byId.values
        .sortedWith(
            compareBy<SongItem>(
                { if (savedMvSongId != null && it.id == savedMvSongId) 0 else 1 },
                { if (it.isOfficialMusicVideo) 0 else 1 },
                {
                    val isOwn = it.id in ownIds && !isFeaturedCollabHeroMv(it, artistId, artistName)
                    val isPrimary = !isFeaturedCollabHeroMv(it, artistId, artistName)
                    when {
                        isOwn -> 0
                        isPrimary -> 1
                        else -> 2
                    }
                },
            ),
        ).take(maxRows)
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
