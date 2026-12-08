@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.mobile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.api.PlaylistNotFoundException
import com.metrolist.shared.api.artwork.AnimatedArtworkService
import com.metrolist.shared.api.artwork.SpotifyCanvasResolver
import com.metrolist.shared.api.playlistSongs
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.cacheRemotePlaylist
import com.metrolist.shared.db.cachedRemotePlaylistSections
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.error
import com.metrolist.shared.generated.resources.error_occurred
import com.metrolist.shared.generated.resources.more_options
import com.metrolist.shared.generated.resources.mute
import com.metrolist.shared.generated.resources.playlist_removed_from_youtube
import com.metrolist.shared.generated.resources.retry
import com.metrolist.shared.generated.resources.unable_to_load_podcast
import com.metrolist.shared.generated.resources.unable_to_update_podcast
import com.metrolist.shared.generated.resources.unmute
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.AlbumPage
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistPageResult
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_OMV
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.PlaylistSongSort
import com.metrolist.shared.model.PodcastPage
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.model.artworkExplicitness
import com.metrolist.shared.model.canEdit
import com.metrolist.shared.model.filterForPlaylistSearch
import com.metrolist.shared.model.indexOfPlaylistOccurrence
import com.metrolist.shared.model.isLive
import com.metrolist.shared.model.isOfficialMusicVideo
import com.metrolist.shared.model.isReordering
import com.metrolist.shared.model.isVideoShelf
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.model.playlistOccurrenceKey
import com.metrolist.shared.model.playlistSearchIndices
import com.metrolist.shared.model.sortedForPlaylist
import com.metrolist.shared.model.toSongItem
import com.metrolist.shared.model.withDownloadsPlayable
import com.metrolist.shared.playback.fullArtistShelfQueue
import com.metrolist.shared.playlist.PlaylistChanges
import com.metrolist.shared.playlist.addSongToStoredPlaylist
import com.metrolist.shared.playlist.moveSongInStoredPlaylist
import com.metrolist.shared.playlist.removeSongsFromStoredPlaylist
import com.metrolist.shared.settings.AnimatedCoverResolution
import com.metrolist.shared.settings.BlockedContent
import com.metrolist.shared.settings.HeroPickKind
import com.metrolist.shared.settings.SavedPlaylistSongSorting
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.settings.heroPickFor
import com.metrolist.shared.state.AlbumLikeState
import com.metrolist.shared.state.AlbumLikeToggleAlreadyInProgressException
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.PodcastLibrary
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.state.SongMetadataState
import com.metrolist.shared.state.setArtistSubscribed
import com.metrolist.shared.ui.components.AddSongSheetContent
import com.metrolist.shared.ui.components.BlurredArtworkBackground
import com.metrolist.shared.ui.components.CollectionPreviews
import com.metrolist.shared.ui.components.ContainedLoadingIndicator
import com.metrolist.shared.ui.components.ModalBottomSheet
import com.metrolist.shared.ui.components.PlaylistOrderControls
import com.metrolist.shared.ui.components.PopupVisibility
import com.metrolist.shared.ui.components.SongSelectionControls
import com.metrolist.shared.ui.components.SongSwipeActions
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.AdaptiveWidthBreakpoint
import com.metrolist.shared.ui.navigation.NavigationBackHandler
import com.metrolist.shared.ui.navigation.navigationPopupSource
import com.metrolist.shared.ui.navigation.widthBreakpoint
import com.metrolist.shared.ui.playback.PlaybackController
import com.metrolist.shared.ui.playback.listState
import com.metrolist.shared.ui.screens.AboutArtistContent
import com.metrolist.shared.ui.screens.AlbumContent
import com.metrolist.shared.ui.screens.ArtistScreen
import com.metrolist.shared.ui.screens.PlaylistContent
import com.metrolist.shared.ui.screens.PodcastContent
import com.metrolist.shared.ui.screens.albumContentText
import com.metrolist.shared.ui.screens.playlistContentText
import com.metrolist.shared.ui.screens.playlistOrderControlsText
import com.metrolist.shared.ui.selection.rememberSelectionState
import com.metrolist.shared.utils.Logger
import com.metrolist.shared.utils.ShareUrls
import com.metrolist.shared.viewmodels.AboutArtistViewModel
import com.metrolist.shared.viewmodels.ArtistSubscriptionState
import com.metrolist.shared.viewmodels.PlaylistPageLoader
import com.metrolist.shared.viewmodels.artistCatalogTitles
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val HERO_PREVIEW_FADE_MS = 100
private const val HERO_CANVAS_PROBE_TIMEOUT_MS = 2_600L
private const val HERO_CANVAS_PRIORITY_SETTLE_MS = 250L
private const val HERO_CANVAS_MAX_PARALLEL_PROBES = 3
private const val HERO_CANVAS_FIRST_FRAME_TIMEOUT_MS = 8_000L
private const val HERO_MV_DEFAULT_START_MS = 25_000L
private const val HERO_MV_PREWARM_CONCURRENCY = 3
private const val HERO_MV_SPECULATIVE_CONCURRENCY = 2
private const val HERO_MV_PREWARM_WAVE_MS = 2_800L
private const val HERO_MV_PREWARM_TOTAL_MS = 5_400L
private const val HERO_MV_REFRESH_PREWARM_WAVE_MS = 3_200L
private const val HERO_MV_REFRESH_PREWARM_TOTAL_MS = 6_000L
private const val HERO_MV_PASS_FIRST_FRAME_TIMEOUT_MS = 4_500L
private const val HERO_MV_REFRESH_RESOLVE_TIMEOUT_MS = 6_000L
private const val HERO_CANVAS_AUDIO_RESOLVE_TIMEOUT_MS = 18_000L
private const val HERO_CANVAS_AUDIO_READY_TIMEOUT_MS = 18_000L
private const val HERO_COVER_SPINNER_DELAY_MS = 1_400L

@Composable
internal fun MobileAlbumScreen(
    albumId: String,
    loader: MobileDetailLoader<AlbumPage>,
    fallbackTitle: String? = null,
    playbackController: PlaybackController,
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onMoreOptions: (AlbumItem) -> Unit,
    onSongMenu: (SongItem) -> Unit,
    onSwipeFeedback: (String) -> Unit,
    onDownload: (List<SongItem>) -> Unit,
    onAddToPlaylist: (List<SongItem>) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = 0.dp,
    bottomContentPadding: Dp = 0.dp,
    downloadedSongIds: Set<String> = emptySet(),
) {
    val isFavorite by remember(albumId) { AlbumLikeState.albumLiked(albumId) }.collectAsState(false)
    val favoriteErrorText = stringResource(Res.string.error_occurred)
    val selection = rememberSelectionState(albumId)
    val albumPage = loader.page
    val isLoading = loader.isLoading
    val playbackState by remember(playbackController) {
        playbackController.listState
    }.collectAsState(playbackController.state.value.listState())
    val errorText = stringResource(Res.string.error)

    val blockedVersion by BlockedContent.version.collectAsState()

    val loadError = errorText.takeIf { loader.failed }

    LaunchedEffect(loader.failed) {
        if (loader.failed && albumPage != null) onSwipeFeedback(errorText)
    }

    when {
        isLoading && albumPage == null -> {
            // Render the tapped album cover and metadata immediately on frame 0 with quiet track
            // placeholders instead of stalling behind a blank delay and rotating center spinner.
            val previewAlbum =
                remember(albumId, fallbackTitle) {
                    CollectionPreviews.album(albumId)
                        ?: AlbumItem(
                            id = albumId,
                            title = fallbackTitle.orEmpty(),
                            thumbnail = null,
                            artists = emptyList(),
                        )
                }
            AlbumContent(
                album = previewAlbum,
                songs = emptyList(),
                text = albumContentText(),
                paginationContent = { DetailTrackSkeletonRows(showArtwork = false) },
                onPlayAll = {},
                onShuffle = {},
                onArtistClick = onArtistClick,
                onAlbumClick = onAlbumClick,
                onTrackClick = { _, _, _ -> },
                onTrackMenuClick = {},
                onBackClick = onBack,
                searchAvailable = false,
                sortAvailable = false,
                topBarPadding = topContentPadding,
                contentPadding = PaddingValues(bottom = 88.dp + bottomContentPadding),
                modifier = modifier.fillMaxSize(),
            )
        }

        albumPage == null -> {
            Column(
                modifier = modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(loadError ?: errorText)
                Button(onClick = loader::load, modifier = Modifier.padding(top = 12.dp), shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.retry))
                }
            }
        }

        else -> {
            val loaded = albumPage
            val resolvedPage =
                remember(loaded, blockedVersion, downloadedSongIds) {
                    BlockedContent.filterAlbumPage(loaded).let {
                        it.copy(songs = it.songs.withDownloadsPlayable(downloadedSongIds))
                    }
                }
            val (page, occurrenceKeys) =
                remember(resolvedPage) {
                    val keys =
                        buildMap<String, MutableList<Pair<SongItem, String>>>(resolvedPage.songs.size) {
                            resolvedPage.songs.forEach { song ->
                                val bucket = getOrPut(song.id) { mutableListOf() }
                                bucket.add(song to song.playlistOccurrenceKey(bucket.size))
                            }
                        }
                    resolvedPage to keys
                }

            fun occurrenceKey(song: SongItem): String = occurrenceKeys[song.id]?.firstOrNull { it.first === song }?.second ?: song.id

            AlbumContent(
                header =
                    if (loader.failed) {
                        {
                            Button(onClick = loader::load, modifier = Modifier.padding(16.dp), shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(Res.string.retry))
                            }
                        }
                    } else {
                        null
                    },
                isTrackSelected = { selection.isSelected(occurrenceKey(it)) },
                trackContainer = { song, content -> SongSwipeActions(song, onSwipeFeedback, content = content) },
                album = page.album,
                songs = page.songs,
                text = albumContentText(),
                onPlayAll = { queue ->
                    playbackController.playQueue(queue)
                },
                onShuffle = { queue ->
                    playbackController.shuffleQueue(queue)
                },
                onMoreOptions = { onMoreOptions(page.album) },
                isFavorite = isFavorite,
                onFavorite = {
                    AlbumLikeState.toggleAlbumLike(page.album, page.songs) { result ->
                        if (result.exceptionOrNull() !is AlbumLikeToggleAlreadyInProgressException && result.isFailure) {
                            onSwipeFeedback(favoriteErrorText)
                        }
                    }
                },
                onArtistClick = onArtistClick,
                onAlbumClick = onAlbumClick,
                onTrackClick = { song, queue, index ->
                    if (selection.active) {
                        selection.toggle(occurrenceKey(song))
                    } else {
                        playbackController.playQueue(queue, index)
                    }
                },
                onTrackLongClick = { song, displayedSongs ->
                    selection.selectRange(occurrenceKey(song), displayedSongs.map(::occurrenceKey))
                },
                selectionActive = selection.active,
                selectionControls = {
                    val selectedSongs = page.songs.filter { selection.isSelected(occurrenceKey(it)) }
                    val allIds = page.songs.mapTo(mutableSetOf(), ::occurrenceKey)
                    SongSelectionControls(
                        selectedCount = selectedSongs.size,
                        selectedSongs = selectedSongs,
                        onPlay = { playbackController.playQueue(selectedSongs) },
                        onShuffle = {
                            playbackController.shuffleQueue(selectedSongs)
                        },
                        allSelected = selection.allSelected(allIds),
                        onDone = selection::exit,
                        onSelectAll = { selection.toggleAll(allIds) },
                        onPlayNext = { playbackController.playNext(selectedSongs) },
                        onAddToQueue = { playbackController.addToQueue(selectedSongs) },
                        onDownload = { onDownload(selectedSongs) },
                        onAddToPlaylist = { onAddToPlaylist(selectedSongs) },
                    )
                },
                trackTrailingContent = { song, _ ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selection.active) {
                            val key = occurrenceKey(song)
                            Checkbox(checked = selection.isSelected(key), onCheckedChange = { selection.toggle(key) })
                        } else {
                            IconButton(
                                modifier = Modifier.navigationPopupSource(),
                                onClick = { onSongMenu(song) },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    MetrolistIcons.Filled.MoreHoriz,
                                    stringResource(Res.string.more_options),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                onTrackMenuClick = onSongMenu,
                onBackClick = onBack,
                onDownload = if (page.songs.isNotEmpty()) ({ onDownload(page.songs) }) else null,
                currentSongId = playbackState.currentSongId,
                isPlaying = playbackState.isPlaying,
                description = page.description,
                otherVersions = page.otherVersions,
                topBarPadding = topContentPadding,
                contentPadding = PaddingValues(bottom = 88.dp + bottomContentPadding),
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun MobileArtistScreen(
    artistId: String,
    database: MusicDatabase,
    loader: MobileDetailLoader<ArtistPageResult>,
    subscription: ArtistSubscriptionState,
    fallbackTitle: String? = null,
    playbackController: PlaybackController,
    onBack: () -> Unit,
    onAbout: (ArtistItem, List<String>) -> Unit,
    onItemClick: (YTItem) -> Unit,
    onSongMenu: (YTItem) -> Unit,
    onError: (String) -> Unit,
    onBrowse: ((MobileBrowseDestination) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val playbackState by remember(playbackController) {
        playbackController.listState
    }.collectAsState(playbackController.state.value.listState())
    val artistPage = loader.page
    val isLoading = loader.isLoading
    var operationError by remember(loader) { mutableStateOf<String?>(null) }
    val errorText = stringResource(Res.string.error)

    val blockedVersion by BlockedContent.version.collectAsState()

    val loadError = operationError ?: errorText.takeIf { loader.failed }

    if (!isLoading && artistPage == null) {
        Column(
            modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(loadError ?: errorText)
            Button(onClick = loader::load, modifier = Modifier.padding(top = 12.dp), shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.retry))
            }
        }
        return
    }

    val page = remember(artistPage, blockedVersion) { artistPage?.let(BlockedContent::filterArtistPage) }
    val sections = page?.sections.orEmpty()
    val artist =
        remember(page, fallbackTitle) {
            (sections["header"]?.firstOrNull() as? ArtistItem)
                ?: page?.let {
                    ArtistItem(
                        id = artistId,
                        title = fallbackTitle.orEmpty(),
                        thumbnail = null,
                    )
                }
        }
    val allSongs =
        remember(sections) {
            sections.values
                .flatten()
                .filterIsInstance<SongItem>()
                .distinctBy { it.id }
        }

    // Artist hero highlight: loop the Spotify Canvas of one of the artist's top tracks inside the
    // hero picture. Artists without a canvas show nothing at all, and playback is never touched.
    val heroPreviewEnabled by Settings.shared::artistHeroVideoPreview
    val heroCanvasService =
        remember {
            KoinPlatform.getKoinOrNull()?.getOrNull<AnimatedArtworkService>()
                ?: AnimatedArtworkService(GlobalYouTube.client)
        }
    var heroCanvasUrl by remember(artistId) { mutableStateOf<String?>(null) }
    var heroCanvasCoverUrl by remember(artistId) { mutableStateOf<String?>(null) }
    var heroCanvasReady by remember(artistId) { mutableStateOf(false) }
    var heroCanvasFailed by remember(artistId) { mutableStateOf(false) }
    // The canvas owns the whole screen until the viewer closes it; the MV closes itself on its timer.
    var heroCanvasDismissed by remember(artistId) { mutableStateOf(false) }
    var heroCanvasClosing by remember(artistId) { mutableStateOf(false) }
    var heroCanvasOverlayVisible by remember(artistId) { mutableStateOf(false) }
    var heroCanvasAudioStream by remember(artistId) { mutableStateOf<HeroPreviewAudioStream?>(null) }
    var heroCanvasAudioStartMs by remember(artistId) { mutableLongStateOf(0L) }
    var heroCanvasAudioEnabled by remember(artistId) { mutableStateOf(false) }
    var heroCanvasAudioReadySignal by remember(artistId) { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var heroCanvasDismissSignal by remember(artistId) { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    var previewUserMuted by remember(artistId) { mutableStateOf(false) }
    var previewPausedMainSession by remember(artistId) { mutableStateOf(false) }
    val heroCanvasOverlayAlpha by
        animateFloatAsState(
            if (heroCanvasOverlayVisible) 1f else 0f,
            animationSpec = tween(HERO_PREVIEW_FADE_MS),
            label = "heroCanvasOverlayAlpha",
        )
    val heroCanvasVideoAlpha by
        animateFloatAsState(
            if (heroCanvasReady && !heroCanvasClosing && !heroCanvasDismissed) 1f else 0f,
            animationSpec = tween(HERO_PREVIEW_FADE_MS),
            label = "heroCanvasVideoAlpha",
        )
    var heroMvActive by remember(artistId) { mutableStateOf(false) }
    var heroMvOverlayVisible by remember(artistId) { mutableStateOf(false) }
    var heroMvEnding by remember(artistId) { mutableStateOf(false) }
    var heroMvReady by remember(artistId) { mutableStateOf(false) }
    var heroMvAudioEnabled by remember(artistId) { mutableStateOf(false) }
    // The preview owns its player: the session only waits (paused) while the clip runs, so the
    // song, queue, lyrics and progress bar never move during the audition.
    var heroPreviewStream by remember(artistId) { mutableStateOf<HeroPreviewStream?>(null) }
    var heroMvCoverUrl by remember(artistId) { mutableStateOf<String?>(null) }
    var heroMvStartMs by remember(artistId) { mutableLongStateOf(0L) }
    var heroMvEndMs by remember(artistId) { mutableStateOf<Long?>(null) }
    var heroMvReadySignal by remember(artistId) { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var heroMvEndSignal by remember(artistId) { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    var heroMvUserDismissed by remember(artistId) { mutableStateOf(false) }
    var heroMvPassExhausted by remember(artistId) { mutableStateOf(false) }
    val heroMvOverlayAlpha by
        animateFloatAsState(
            if (heroMvOverlayVisible) 1f else 0f,
            animationSpec = tween(HERO_PREVIEW_FADE_MS),
            label = "heroMvOverlayAlpha",
        )
    val heroMvVideoAlpha by
        animateFloatAsState(
            if (heroMvActive && !heroMvEnding && heroMvReady) 1f else 0f,
            animationSpec = tween(HERO_PREVIEW_FADE_MS),
            label = "heroMvVideoAlpha",
        )
    val dismissHeroMv: () -> Unit = {
        heroMvUserDismissed = true
        heroMvReadySignal?.complete(false)
        heroMvEndSignal?.complete(Unit)
    }
    val onHeroMvCandidatePassFailed: () -> Unit = {
        heroMvPassExhausted = true
        heroMvReadySignal?.complete(false)
        if (heroMvReady) {
            heroMvEndSignal?.complete(Unit)
        }
    }
    val dismissHeroCanvas: () -> Unit = {
        heroCanvasDismissed = true
        heroCanvasAudioReadySignal?.complete(false)
        heroCanvasDismissSignal?.complete(Unit)
    }
    val heroCanvasUrlNow = heroCanvasUrl
    // If the user resumes the main player externally (e.g. Lock Screen or Control Center) while a
    // preview is speaking, silence the preview immediately so two songs never overlap. Wait for
    // isPlaying to observe false first so stale frames right after pauseMainPlaybackForPreview
    // never falsely mute the preview as its audio activates.
    LaunchedEffect(playbackController, heroMvAudioEnabled, heroCanvasAudioEnabled) {
        if (!heroMvAudioEnabled && !heroCanvasAudioEnabled) return@LaunchedEffect
        playbackController.state.first { !it.isPlaying }
        playbackController.state.first { it.isPlaying }
        previewPausedMainSession = false
        heroMvAudioEnabled = false
        heroCanvasAudioEnabled = false
    }
    // Choosing a clip in Settings re-runs the preview even when this page is still on the back stack.
    val heroPicksNow by Settings.shared::artistHeroPicks
    var heroPreviewSuppressedByPlayback by remember(artistId, heroPicksNow) { mutableStateOf(false) }
    val cancelHeroPreviewForPlayback: () -> Unit = {
        previewPausedMainSession = false
        heroMvAudioEnabled = false
        heroCanvasAudioEnabled = false
        heroPreviewSuppressedByPlayback = true
        heroMvReadySignal?.complete(false)
        heroMvEndSignal?.complete(Unit)
        heroCanvasAudioReadySignal?.complete(false)
        heroCanvasDismissSignal?.complete(Unit)
    }
    val latestPage = rememberUpdatedState(page)
    LaunchedEffect(artistId, heroPreviewEnabled, heroPicksNow, heroPreviewSuppressedByPlayback) {
        heroCanvasAudioReadySignal?.complete(false)
        heroCanvasDismissSignal?.complete(Unit)
        heroCanvasAudioReadySignal = null
        heroCanvasDismissSignal = null
        heroCanvasUrl = null
        heroCanvasCoverUrl = null
        heroCanvasReady = false
        heroCanvasFailed = false
        heroCanvasDismissed = false
        heroCanvasClosing = false
        heroCanvasOverlayVisible = false
        heroCanvasAudioStream = null
        heroCanvasAudioEnabled = false
        previewUserMuted = false
        previewPausedMainSession = false
        heroMvReadySignal?.complete(false)
        heroMvEndSignal?.complete(Unit)
        heroMvReadySignal = null
        heroMvEndSignal = null
        heroMvUserDismissed = false
        heroMvPassExhausted = false
        heroMvActive = false
        heroMvOverlayVisible = false
        heroMvEnding = false
        heroMvReady = false
        heroMvAudioEnabled = false
        heroMvCoverUrl = null
        heroMvEndMs = null
        heroPreviewStream = null
        releasePrewarmedHeroPreview()
        if (!heroPreviewEnabled || heroPreviewSuppressedByPlayback) return@LaunchedEffect

        suspend fun pauseMainPlaybackForPreview(): Boolean {
            if (!playbackController.state.value.isPlaying) return false
            playbackController.togglePlayPause()
            withTimeoutOrNull(1_200L) {
                playbackController.state.first { !it.isPlaying }
            }
            return !playbackController.state.value.isPlaying
        }

        val pick = heroPickFor(Settings.shared.artistHeroPicks, artistId)

        fun resolveMvTiming(mvSong: SongItem): Triple<Long, Long?, Long> {
            val durationSec = mvSong.duration ?: 0L
            val durationMs = durationSec.takeIf { it > 0L }?.times(1000L)
            val trimmedPick = pick?.takeIf { it.songId == mvSong.id && it.hasTrimRange }
            val trimRange =
                if (trimmedPick != null && trimmedPick.startMs != null && trimmedPick.endMs != null) {
                    val clampedEnd = durationMs?.let { trimmedPick.endMs.coerceAtMost(it) } ?: trimmedPick.endMs
                    val clampedStart = trimmedPick.startMs.coerceIn(0L, (clampedEnd - 1_000L).coerceAtLeast(0L))
                    if (clampedEnd > clampedStart) clampedStart to clampedEnd else null
                } else {
                    null
                }
            val startMs =
                trimRange?.first
                    ?: if (durationSec > 0L) {
                        (durationSec * 35 / 100).coerceIn(20, 75) * 1000L
                    } else {
                        HERO_MV_DEFAULT_START_MS
                    }
            val endMs = trimRange?.second
            val windowMs =
                if (trimRange != null) {
                    // Allow buffering headroom; MobileHeroPreviewVideo emits onEnded when currentPositionMs hits endMs.
                    (trimRange.second - trimRange.first).coerceAtLeast(1_000L) + 15_000L
                } else {
                    Settings.shared.artistHeroMvSeconds.coerceIn(5, 20) * 1000L
                }
            return Triple(startMs, endMs, windowMs)
        }

        // An explicit MV pin already carries songId and any trim range: resolve and play straight
        // away on frame 0 without blocking on the artist browse call or an extra getSongMetadata hop.
        var candidateMv: SongItem? = null
        var resolvedMvStream: HeroPreviewStream? = null
        var prewarmedWinner: HeroPreviewStream? = null
        val speculativeFailedKeys = mutableSetOf<Pair<String, String?>>()
        if (pick?.kind == HeroPickKind.MV) {
            val loadedSongs =
                latestPage.value
                    ?.sections
                    ?.values
                    ?.flatten()
                    ?.filterIsInstance<SongItem>()
                    .orEmpty()
            val artistPreviewThumb =
                (latestPage.value?.sections?.get("header")?.firstOrNull() as? ArtistItem)?.thumbnail
                    ?: artist?.thumbnail
                    ?: CollectionPreviews.artist(artistId)?.thumbnail
            val pinnedSong =
                loadedSongs.firstOrNull { it.id == pick.songId }
                    ?: SongItem(
                        id = pick.songId,
                        title = artist?.title ?: fallbackTitle.orEmpty(),
                        thumbnail = artistPreviewThumb,
                        artists = emptyList(),
                        album = null,
                        musicVideoType = MUSIC_VIDEO_TYPE_OMV,
                    )
            candidateMv = pinnedSong
            resolvedMvStream =
                HeroPreviewSessionCache.getMvStream(pinnedSong.id)
                    ?: resolveHeroPreviewStream(playbackController, pinnedSong)?.also {
                        HeroPreviewSessionCache.putMvStream(pinnedSong.id, it)
                    }
        } else {
            val songs =
                withTimeoutOrNull(15_000) {
                    snapshotFlow {
                        latestPage.value
                            ?.sections
                            ?.values
                            ?.flatten()
                            ?.filterIsInstance<SongItem>()
                            ?.distinctBy { it.id }
                            .orEmpty()
                    }.first { it.isNotEmpty() }
                } ?: return@LaunchedEffect
            val artistName =
                (latestPage.value?.sections?.get("header")?.firstOrNull() as? ArtistItem)?.title
                    ?: artist?.title
                    ?: fallbackTitle
            val pickedMv =
                pick
                    ?.takeIf { it.kind != HeroPickKind.CANVAS }
                    ?.let { picked -> songs.firstOrNull { it.id == picked.songId && it.isVideoSong } }
            val autoMv =
                pickedMv
                    ?: songs.firstOrNull { it.isOfficialMusicVideo }
                    ?: songs.firstOrNull { it.isVideoSong }
            candidateMv = autoMv
            val ordered = heroPreviewCanvasProbeSongs(songs, pick, maxAutoProbes = HERO_CANVAS_MAX_PARALLEL_PROBES)
            val canvasCacheKey = HeroPreviewSessionCache.canvasKey(artistId, pick?.songId)
            val cachedCanvas = if (ordered.isNotEmpty()) HeroPreviewSessionCache.getCanvas(canvasCacheKey) else null
            // Speculatively resolve AND prewarm the MV in parallel with uncached Canvas probes so
            // an artist with no Canvas pops into video immediately once the probes miss.
            val speculativeMvDeferred =
                autoMv
                    ?.takeIf { pick?.kind != HeroPickKind.CANVAS && cachedCanvas?.second == null }
                    ?.let { mvSong ->
                        HeroPreviewSessionCache.getMvStream(mvSong.id)?.let { cached ->
                            CompletableDeferred(cached)
                        } ?: async {
                            resolveHeroPreviewStream(playbackController, mvSong)?.also {
                                HeroPreviewSessionCache.putMvStream(mvSong.id, it)
                            }
                        }
                    }
            val speculativePrewarmDeferred =
                if (autoMv != null && speculativeMvDeferred != null && cachedCanvas == null && ordered.isNotEmpty()) {
                    val mvDeferred = speculativeMvDeferred
                    val (autoStartMs, autoEndMs, _) = resolveMvTiming(autoMv)
                    async {
                        val mvStream = mvDeferred.await() ?: return@async null
                        prewarmRaceHeroPreview(
                            controller = playbackController,
                            candidates = mvStream.allCandidates(),
                            startMs = autoStartMs,
                            timeoutMs = HERO_MV_PREWARM_WAVE_MS,
                            accurateSeek = autoEndMs != null,
                            maxConcurrent = HERO_MV_SPECULATIVE_CONCURRENCY,
                            failedKeys = speculativeFailedKeys,
                        )
                    }
                } else {
                    null
                }
            var previewUrl: String? = cachedCanvas?.second?.url
            var previewSong: SongItem? = cachedCanvas?.second?.song
            if (cachedCanvas == null && ordered.isNotEmpty() && !artistName.isNullOrBlank()) {
                val canvasHit =
                    coroutineScope {
                        val channel = Channel<Pair<Int, HeroPreviewSessionCache.CanvasHit?>>(ordered.size)
                        val probeJobs =
                            ordered.mapIndexed { index, song ->
                                launch {
                                    val hit =
                                        coroutineScope {
                                            val spotifyDeferred =
                                                async {
                                                    try {
                                                        withTimeoutOrNull(HERO_CANVAS_PROBE_TIMEOUT_MS) {
                                                            SpotifyCanvasResolver.resolve(
                                                                title = song.title,
                                                                artist = artistName,
                                                                album = song.album?.name,
                                                                durationMs = song.duration?.takeIf { it > 0 }?.times(1000L),
                                                                primaryArtist = song.artists.firstOrNull()?.name,
                                                            )
                                                        }
                                                    } catch (e: CancellationException) {
                                                        throw e
                                                    } catch (_: Exception) {
                                                        null
                                                    }
                                                }
                                            val appleDeferred =
                                                async {
                                                    try {
                                                        withTimeoutOrNull(HERO_CANVAS_PROBE_TIMEOUT_MS) {
                                                            heroCanvasService
                                                                .fetchAnimatedCover(
                                                                    title = song.title,
                                                                    artist = artistName,
                                                                    album = song.album?.name,
                                                                    explicit = song.artworkExplicitness,
                                                                    resolution = AnimatedCoverResolution.ORIGINAL,
                                                                    ignoreSettingsGate = true,
                                                                )?.let {
                                                                    it.url.takeIf(String::isNotBlank)
                                                                        ?: it.tallUrl?.takeIf(String::isNotBlank)
                                                                }
                                                        }
                                                    } catch (e: CancellationException) {
                                                        throw e
                                                    } catch (_: Exception) {
                                                        null
                                                    }
                                                }
                                            val url =
                                                spotifyDeferred.await()?.also { appleDeferred.cancel() }
                                                    ?: appleDeferred.await()
                                            url?.takeIf { pick == null || pick.songId == song.id }?.let {
                                                HeroPreviewSessionCache.CanvasHit(url = it, song = song)
                                            }
                                        }
                                    channel.trySend(index to hit)
                                }
                            }
                        val done = BooleanArray(ordered.size)
                        var bestIndex = Int.MAX_VALUE
                        var bestHit: HeroPreviewSessionCache.CanvasHit? = null
                        var completed = 0
                        var firstHitAt: TimeMark? = null
                        try {
                            while (completed < ordered.size) {
                                val higherPending = bestHit != null && (0 until bestIndex).any { !done[it] }
                                if (bestHit != null && !higherPending) break
                                val waitMs =
                                    if (firstHitAt != null) {
                                        (HERO_CANVAS_PRIORITY_SETTLE_MS - firstHitAt.elapsedNow().inWholeMilliseconds)
                                            .coerceAtLeast(0L)
                                    } else {
                                        HERO_CANVAS_PROBE_TIMEOUT_MS + 150L
                                    }
                                if (firstHitAt != null && waitMs == 0L) break
                                val (idx, hit) = withTimeoutOrNull(waitMs) { channel.receive() } ?: break
                                completed++
                                done[idx] = true
                                if (hit != null && idx < bestIndex) {
                                    bestIndex = idx
                                    bestHit = hit
                                    if (firstHitAt == null) firstHitAt = TimeSource.Monotonic.markNow()
                                }
                            }
                        } finally {
                            probeJobs.forEach { it.cancel() }
                            channel.close()
                        }
                        bestHit
                    }
                HeroPreviewSessionCache.putCanvas(canvasCacheKey, canvasHit)
                previewUrl = canvasHit?.url
                previewSong = canvasHit?.song
            }
            if (previewUrl != null) {
                speculativePrewarmDeferred?.cancel()
                speculativeMvDeferred?.cancel()
                releasePrewarmedHeroPreview()
                // Canvas loops are video-only: show the visual loop immediately while resolving the
                // matching song's standalone audio stream in parallel, pausing the main listening
                // session only once the companion audio is actually ready so tracks never overlap.
                val dismissSignal = CompletableDeferred<Unit>()
                heroCanvasDismissSignal = dismissSignal
                heroCanvasUrl = previewUrl
                heroCanvasCoverUrl = previewSong?.thumbnail
                heroCanvasOverlayVisible = true
                val audioJob =
                    previewSong?.let { matchedSong ->
                        launch {
                            val durSec = matchedSong.duration ?: 0L
                            heroCanvasAudioStartMs =
                                if (durSec >= 25L) {
                                    (durSec * 35 / 100).coerceIn(15, 75) * 1000L
                                } else {
                                    0L
                                }
                            val failedAudioKeys = mutableSetOf<String>()
                            var audioReady = false
                            for (attempt in 0..1) {
                                if (dismissSignal.isCompleted || heroCanvasDismissed || heroCanvasFailed) break
                                val resolved =
                                    withTimeoutOrNull(HERO_CANVAS_AUDIO_RESOLVE_TIMEOUT_MS) {
                                        resolveHeroPreviewAudioStream(
                                            playbackController,
                                            matchedSong,
                                            forceRefresh = attempt > 0,
                                        )
                                    } ?: continue
                                val candidateStream =
                                    if (failedAudioKeys.isEmpty()) {
                                        resolved
                                    } else {
                                        resolved.withoutFailedCandidates(failedAudioKeys) ?: continue
                                    }
                                if (dismissSignal.isCompleted || heroCanvasDismissed || heroCanvasFailed) break
                                val attemptSignal = CompletableDeferred<Boolean>()
                                heroCanvasAudioReadySignal = attemptSignal
                                heroCanvasAudioStream = candidateStream
                                val ready =
                                    withTimeoutOrNull(HERO_CANVAS_AUDIO_READY_TIMEOUT_MS) {
                                        attemptSignal.await()
                                    } == true
                                if (ready) {
                                    audioReady = true
                                    break
                                }
                                attemptSignal.complete(false)
                                failedAudioKeys += candidateStream.allCandidates().map { it.candidateKey() }
                                heroCanvasAudioStream = null
                            }
                            if (!audioReady || dismissSignal.isCompleted || heroCanvasDismissed || heroCanvasFailed) {
                                heroCanvasAudioStream = null
                                return@launch
                            }
                            // Wait briefly for the looping Canvas visual frame so video and song audio arrive together.
                            withTimeoutOrNull(3_000L) {
                                snapshotFlow { heroCanvasReady || heroCanvasDismissed || heroCanvasFailed || dismissSignal.isCompleted }
                                    .first { it }
                            }
                            if (dismissSignal.isCompleted || heroCanvasDismissed || heroCanvasFailed) {
                                heroCanvasAudioStream = null
                                return@launch
                            }
                            val pausedMain = pauseMainPlaybackForPreview()
                            if (pausedMain) {
                                previewPausedMainSession = true
                            }
                            if (dismissSignal.isCompleted || heroCanvasDismissed || heroCanvasFailed ||
                                playbackController.state.value.isPlaying
                            ) {
                                heroCanvasAudioStream = null
                                return@launch
                            }
                            heroCanvasAudioEnabled = true
                        }
                    }
                val canvasTimeoutJob =
                    launch {
                        delay(HERO_CANVAS_FIRST_FRAME_TIMEOUT_MS)
                        if (!heroCanvasReady && !heroCanvasDismissed && !heroCanvasFailed) {
                            dismissSignal.complete(Unit)
                        }
                    }
                try {
                    dismissSignal.await()
                    heroCanvasAudioEnabled = false
                    if (heroCanvasReady && !heroCanvasFailed) {
                        heroCanvasClosing = true
                        delay(HERO_PREVIEW_FADE_MS + 30L)
                    }
                    heroCanvasUrl = null
                    heroCanvasAudioStream = null
                    heroCanvasOverlayVisible = false
                    delay(HERO_PREVIEW_FADE_MS + 30L)
                } finally {
                    canvasTimeoutJob.cancel()
                    audioJob?.cancel()
                    heroCanvasAudioReadySignal?.complete(false)
                    dismissSignal.complete(Unit)
                    heroCanvasAudioReadySignal = null
                    heroCanvasDismissSignal = null
                    heroCanvasAudioEnabled = false
                    heroCanvasAudioStream = null
                    heroCanvasUrl = null
                    heroCanvasCoverUrl = null
                    heroCanvasReady = false
                    heroCanvasFailed = false
                    heroCanvasDismissed = false
                    heroCanvasClosing = false
                    heroCanvasOverlayVisible = false
                    if (previewPausedMainSession && !playbackController.state.value.isPlaying) {
                        playbackController.togglePlayPause()
                    }
                    previewPausedMainSession = false
                }
                return@LaunchedEffect
            }
            resolvedMvStream = speculativeMvDeferred?.await()
            prewarmedWinner = speculativePrewarmDeferred?.await()
        }
        // No canvas (or explicit MV pin): highlight the chorus of the chosen MV in a standalone
        // preview player. Nothing in the listening session changes: it only pauses once frame 1
        // actually lands, then resumes where it stopped.
        val mv = candidateMv ?: return@LaunchedEffect
        val stream =
            resolvedMvStream
                ?: HeroPreviewSessionCache.getMvStream(mv.id)
                ?: resolveHeroPreviewStream(playbackController, mv)?.also {
                    HeroPreviewSessionCache.putMvStream(mv.id, it)
                }
                ?: run {
                    releasePrewarmedHeroPreview()
                    return@LaunchedEffect
                }
        val (startMs, endMs, windowMs) = resolveMvTiming(mv)

        suspend fun prewarmFirstReady(
            baseStream: HeroPreviewStream,
            waveTimeoutMs: Long,
            totalBudgetMs: Long,
            failedKeys: MutableSet<Pair<String, String?>>,
        ): HeroPreviewStream? {
            val all = baseStream.allCandidates()
            val startedAt = TimeSource.Monotonic.markNow()
            try {
                while (true) {
                    val remainingCandidates = all.filterNot { it.candidateKey() in failedKeys }
                    if (remainingCandidates.isEmpty()) return null
                    val budgetLeft = totalBudgetMs - startedAt.elapsedNow().inWholeMilliseconds
                    if (budgetLeft <= 0L) return null
                    val failedBefore = failedKeys.size
                    val winner =
                        prewarmRaceHeroPreview(
                            controller = playbackController,
                            candidates = remainingCandidates,
                            startMs = startMs,
                            timeoutMs = minOf(waveTimeoutMs, budgetLeft),
                            accurateSeek = endMs != null,
                            maxConcurrent = HERO_MV_PREWARM_CONCURRENCY,
                            failedKeys = failedKeys,
                        )
                    if (winner != null) {
                        val winnerKey = winner.candidateKey()
                        val fallbacks =
                            all.filter { it.candidateKey() != winnerKey && it.candidateKey() !in failedKeys }
                        val orderedStream = winner.copy(fallbacks = fallbacks)
                        // Promote the proven working candidate to slot 0 for subsequent visits.
                        HeroPreviewSessionCache.putMvStream(mv.id, orderedStream)
                        return orderedStream
                    }
                    if (failedKeys.size == failedBefore) return null
                }
            } catch (e: CancellationException) {
                releasePrewarmedHeroPreview()
                throw e
            }
        }

        val failedKeys = speculativeFailedKeys.toMutableSet()
        var activeReadySignal: CompletableDeferred<Boolean>? = null
        val endSignal = CompletableDeferred<Unit>()
        heroMvUserDismissed = false
        try {
            suspend fun tryPresentStream(candidateStream: HeroPreviewStream): Boolean {
                val readySignal = CompletableDeferred<Boolean>()
                activeReadySignal = readySignal
                heroMvPassExhausted = false
                heroPreviewStream = candidateStream
                heroMvCoverUrl = mv.thumbnail
                heroMvStartMs = startMs
                heroMvEndMs = endMs
                heroMvReady = false
                heroMvAudioEnabled = false
                heroMvEnding = false
                heroMvReadySignal = readySignal
                heroMvEndSignal = endSignal
                heroMvOverlayVisible = true
                heroMvActive = true
                val landed = withTimeoutOrNull(HERO_MV_PASS_FIRST_FRAME_TIMEOUT_MS) { readySignal.await() } == true
                if (!landed) {
                    readySignal.complete(false)
                    // Release the fullscreen overlay right away so a stalled stream or rescue
                    // refresh never traps the user on a spinning blurred screen.
                    heroPreviewStream = null
                    heroMvActive = false
                    heroMvOverlayVisible = false
                    releasePrewarmedHeroPreview()
                }
                return landed
            }

            // Race diverse candidates concurrently in the background while the user stays on the
            // live Artist page; only present the fullscreen overlay once a player is ready.
            var firstFrameLanded = false
            val pass1Prepared =
                prewarmedWinner?.let { winner ->
                    val winnerKey = winner.candidateKey()
                    val fallbacks =
                        stream.allCandidates().filter { it.candidateKey() != winnerKey && it.candidateKey() !in failedKeys }
                    winner.copy(fallbacks = fallbacks).also { HeroPreviewSessionCache.putMvStream(mv.id, it) }
                } ?: prewarmFirstReady(
                    baseStream = stream,
                    waveTimeoutMs = HERO_MV_PREWARM_WAVE_MS,
                    totalBudgetMs = HERO_MV_PREWARM_TOTAL_MS,
                    failedKeys = failedKeys,
                )
            if (pass1Prepared != null && !heroMvUserDismissed) {
                firstFrameLanded = tryPresentStream(pass1Prepared)
                if (!firstFrameLanded) {
                    failedKeys += pass1Prepared.allCandidates().map { it.candidateKey() }
                }
            }
            if (!firstFrameLanded && !heroMvUserDismissed) {
                val pass1Exhausted = heroMvPassExhausted || pass1Prepared == null
                failedKeys += stream.allCandidates().map { it.candidateKey() }
                releasePrewarmedHeroPreview()
                HeroPreviewSessionCache.invalidateMvStream(mv.id)
                val refreshed =
                    withTimeoutOrNull(HERO_MV_REFRESH_RESOLVE_TIMEOUT_MS) {
                        resolveHeroPreviewStream(playbackController, mv, forceRefresh = true)?.also {
                            HeroPreviewSessionCache.putMvStream(mv.id, it)
                        }
                    }
                val retryStream =
                    refreshed?.let { base ->
                        base.withoutFailedCandidates(failedKeys) ?: base.takeUnless { pass1Exhausted }
                    }
                if (!heroMvUserDismissed && retryStream != null) {
                    val pass2Failed = mutableSetOf<Pair<String, String?>>()
                    val pass2Prepared =
                        prewarmFirstReady(
                            baseStream = retryStream,
                            waveTimeoutMs = HERO_MV_REFRESH_PREWARM_WAVE_MS,
                            totalBudgetMs = HERO_MV_REFRESH_PREWARM_TOTAL_MS,
                            failedKeys = pass2Failed,
                        )
                    if (pass2Prepared != null && !heroMvUserDismissed) {
                        firstFrameLanded = tryPresentStream(pass2Prepared)
                    }
                }
            }
            if (firstFrameLanded && !heroMvUserDismissed) {
                if (pauseMainPlaybackForPreview()) {
                    previewPausedMainSession = true
                }
                heroMvAudioEnabled = !playbackController.state.value.isPlaying
                heroMvReady = true
                // Skip tap, end of trimmed clip, or a stream failure all end the playback window.
                withTimeoutOrNull(windowMs) { endSignal.await() }
                heroMvEnding = true
                delay(HERO_PREVIEW_FADE_MS + 30L)
            }
            // Drop the native surface while the opaque cover + blurred backdrop still masks it.
            val hadOverlay = heroMvOverlayVisible || heroMvActive
            heroPreviewStream = null
            heroMvAudioEnabled = false
            releasePrewarmedHeroPreview()
            heroMvOverlayVisible = false
            if (hadOverlay) delay(HERO_PREVIEW_FADE_MS + 30L)
        } finally {
            activeReadySignal?.complete(false)
            endSignal.complete(Unit)
            heroMvReadySignal = null
            heroMvEndSignal = null
            heroMvUserDismissed = false
            heroMvPassExhausted = false
            heroMvActive = false
            heroMvOverlayVisible = false
            heroMvEnding = false
            heroMvReady = false
            heroMvAudioEnabled = false
            heroMvCoverUrl = null
            heroMvEndMs = null
            heroPreviewStream = null
            releasePrewarmedHeroPreview()
            if (previewPausedMainSession && !playbackController.state.value.isPlaying) {
                playbackController.togglePlayPause()
            }
            previewPausedMainSession = false
        }
    }

    fun playArtistSongs(shuffle: Boolean) {
        cancelHeroPreviewForPlayback()
        scope.launch {
            val songs = GlobalYouTubeRepository.instance.getArtistSongs(artistId, page) { operationError = errorText }
            if (shuffle) {
                playbackController.shuffleQueue(songs, songsOnly = true)
            } else {
                songs.firstOrNull()?.let {
                    if (playbackController.state.value.isShuffled) playbackController.toggleShuffle()
                    playbackController.play(it, songs, songsOnly = true)
                }
            }
        }
    }

    val likedSongIds by SongLikeState.likedSongIdsForDisplay.collectAsState(
        remember {
            SongLikeState.likedSongsForDisplay.mapTo(hashSetOf()) { it.id }
        },
    )
    Box(Modifier.fillMaxSize()) {
        ArtistScreen(
            currentSongId = playbackState.currentSongId,
            isPlaying = playbackState.isPlaying,
            artist = artist,
            artistId = artistId,
            initialArtistName = fallbackTitle,
            sections = sections,
            sectionBrowseIds = page?.sectionBrowseIds.orEmpty(),
            isLoading = isLoading,
            errorMessage = loadError,
            onRefresh = {
                operationError = null
                loader.load()
            },
            onItemClick = { sectionTitle, item ->
                if (item is SongItem) {
                    cancelHeroPreviewForPlayback()
                    val loaded =
                        sections[sectionTitle]
                            ?.filterIsInstance<SongItem>()
                            ?.takeIf { songs -> songs.any { it.id == item.id } }
                            ?: listOf(item)
                    val browseIds = page?.sectionBrowseIds.orEmpty()
                    // Start playback immediately with the already-loaded shelf rows so tapping a
                    // song never blocks up to 3s on fetching the full VL... playlist first.
                    playbackController.play(loaded.first { it.id == item.id }, loaded)
                    if (browseIds[sectionTitle]?.first?.startsWith("VL") == true) {
                        val expectedGeneration = playbackController.playbackReplacementGeneration
                        scope.launch {
                            val full =
                                withContext(Dispatchers.IO) {
                                    fullArtistShelfQueue(item, sectionTitle, sections, browseIds)
                                }
                            val loadedIds = loaded.mapTo(hashSetOf()) { it.id }
                            val currentQueue = playbackController.state.value.queue
                            val sameLoadedShelf =
                                currentQueue.size == loaded.size &&
                                    currentQueue.count { it.id in loadedIds } >= (loaded.size - 1).coerceAtLeast(1)
                            val remaining = full.filter { it.id !in loadedIds }
                            if (sameLoadedShelf && remaining.isNotEmpty()) {
                                playbackController.addToQueueAtGeneration(expectedGeneration, remaining)
                            }
                        }
                    }
                } else {
                    onItemClick(item)
                }
            },
            onItemLongClick = onSongMenu,
            onSectionClick =
                onBrowse?.let { browse ->
                    { browseId, params, title ->
                        browse(MobileBrowseDestination(browseId, params, title, artistId))
                    }
                },
            isSubscribed = subscription.isSubscribed,
            subscribeSuccessCount = subscription.subscribeSuccessCount,
            showSubscribe = true,
            onSubscribeClick = {
                subscription.toggle(
                    scope,
                    request = {
                        database.setArtistSubscribed(
                            GlobalYouTubeRepository.instance,
                            artistId,
                            artist?.title ?: fallbackTitle.orEmpty(),
                            it,
                            artist?.thumbnail,
                        )
                    },
                    onError = { onError(errorText) },
                )
            },
            isSongLiked = { songId -> songId.isNotBlank() && songId in likedSongIds },
            onLikeSong = { SongLikeState.toggleLike(it) },
            onBackClick = onBack,
            onAboutClick = { artist?.let { onAbout(it, artistCatalogTitles(artistPage?.sections.orEmpty())) } },
            description = artist?.description,
            aboutImageUrl = artist?.banner ?: artist?.thumbnail,
            onMenuClick = {
                onSongMenu(artist ?: CollectionPreviews.artist(artistId) ?: ArtistItem(artistId, fallbackTitle.orEmpty(), null))
            },
            onPlayAllClick = { playArtistSongs(false) },
            onShuffleClick = { playArtistSongs(true) },
            onMixClick = {
                cancelHeroPreviewForPlayback()
                allSongs.firstOrNull { !it.isUnavailable }?.let { playbackController.startRadio(it) }
            },
            contentPadding = PaddingValues(bottom = 88.dp),
            modifier = modifier.fillMaxSize(),
        )
        val heroMvOverlay = heroMvActive || heroMvOverlayVisible || heroMvOverlayAlpha > 0.01f
        val heroCanvasOverlay =
            !heroMvOverlay &&
                (heroCanvasUrlNow != null || heroCanvasOverlayVisible || heroCanvasOverlayAlpha > 0.01f)
        val previewOverlayActive = heroMvOverlay || heroCanvasOverlay
        NavigationBackHandler(enabled = previewOverlayActive) {
            if (heroMvOverlay) dismissHeroMv() else dismissHeroCanvas()
        }
        if (previewOverlayActive) {
            val isMv = heroMvOverlay
            val overlayAlpha = if (isMv) heroMvOverlayAlpha else heroCanvasOverlayAlpha
            val videoAlpha = if (isMv) heroMvVideoAlpha else heroCanvasVideoAlpha
            val backdropUrl =
                artist?.banner
                    ?: artist?.thumbnail
                    ?: heroMvCoverUrl
                    ?: heroCanvasCoverUrl
                    ?: CollectionPreviews.artist(artistId)?.thumbnail
            val coverLayerAlpha = ((1f - videoAlpha) * overlayAlpha).coerceIn(0f, 1f)
            val canvasAudio = heroCanvasAudioStream
            val hasActiveAudio = if (isMv) heroMvAudioEnabled else heroCanvasAudioEnabled
            // Host in the root MobileApp overlay portal so the video extends edge-to-edge above
            // the tablet top pill navigation strip (removing the top white bar) and mini player.
            FullscreenOverlayPortal(overlayKey = "artist_hero_preview_$artistId") {
                // Never apply outer graphicsLayer alpha around a UIKitView: iOS native subviews
                // ignore parent Compose alpha while child cover layers inherit it, which left the
                // cover invisible and exposed the opaque black host surface while buffering.
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(interactionSource = null, indication = null) {
                            if (isMv) dismissHeroMv() else dismissHeroCanvas()
                        },
                ) {
                    if (isMv) {
                        val previewStream = heroPreviewStream
                        if (previewStream != null) {
                            MobileHeroPreviewVideo(
                                stream = previewStream,
                                startMs = heroMvStartMs,
                                playing = !heroMvEnding,
                                modifier = Modifier.fillMaxSize(),
                                onReadyChanged = { ready ->
                                    if (ready) heroMvReadySignal?.complete(true)
                                },
                                onFailed = onHeroMvCandidatePassFailed,
                                endMs = heroMvEndMs,
                                onEnded = dismissHeroMv,
                                audioEnabled = heroMvAudioEnabled && !previewUserMuted,
                                allowSurfaceMount = overlayAlpha >= 0.99f,
                            )
                        }
                    } else {
                        if (heroCanvasUrlNow != null && !heroCanvasFailed && overlayAlpha >= 0.99f) {
                            // Call the mobile expect/actual directly: this page lives outside the player
                            // sheet subtree, where LocalPlayerPlatform is never provided.
                            MobileAnimatedCoverVideo(
                                url = heroCanvasUrlNow,
                                headers = emptyMap(),
                                playing = !heroCanvasClosing && !heroCanvasDismissed,
                                onError = {
                                    heroCanvasFailed = true
                                    heroCanvasAudioReadySignal?.complete(false)
                                    heroCanvasDismissSignal?.complete(Unit)
                                },
                                onReadyChanged = { heroCanvasReady = it },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (canvasAudio != null && !heroCanvasFailed) {
                            MobileHeroPreviewAudio(
                                stream = canvasAudio,
                                startMs = heroCanvasAudioStartMs,
                                playing = !heroCanvasClosing && !heroCanvasDismissed,
                                audioEnabled = heroCanvasAudioEnabled && !previewUserMuted,
                                loop = true,
                                onReadyChanged = { ready ->
                                    if (ready) heroCanvasAudioReadySignal?.complete(true)
                                },
                                onFailed = {
                                    heroCanvasAudioReadySignal?.complete(false)
                                    heroCanvasAudioEnabled = false
                                    heroCanvasAudioStream = null
                                },
                            )
                        }
                    }
                    // Full-bleed blurred backdrop masks the native host while the very first video
                    // frame decodes (no centered square cover card), then dissolves in ~140ms.
                    if (coverLayerAlpha > 0.005f) {
                        HeroPreviewCoverBackdrop(
                            backdropUrl = backdropUrl,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = coverLayerAlpha },
                        )
                    }
                    // Subtle top scrim so the status bar edge and controls remain crisp over bright scenes.
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(96.dp)
                            .graphicsLayer { alpha = overlayAlpha }
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Black.copy(alpha = 0.36f), Color.Transparent),
                                ),
                            ),
                    )
                    Row(
                        Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(
                                WindowInsets.statusBars.union(
                                    WindowInsets.displayCutout.only(WindowInsetsSides.Top),
                                ),
                            ).padding(top = 10.dp, end = 14.dp)
                            .graphicsLayer { alpha = overlayAlpha },
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (hasActiveAudio) {
                            IconButton(
                                onClick = { previewUserMuted = !previewUserMuted },
                                modifier =
                                    Modifier
                                        .size(42.dp)
                                        .background(Color.Black.copy(alpha = 0.48f), CircleShape),
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector =
                                        if (previewUserMuted) {
                                            MetrolistIcons.AutoMirrored.Filled.VolumeOff
                                        } else {
                                            MetrolistIcons.AutoMirrored.Filled.VolumeUp
                                        },
                                    contentDescription =
                                        stringResource(if (previewUserMuted) Res.string.unmute else Res.string.mute),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (isMv) dismissHeroMv() else dismissHeroCanvas()
                            },
                            modifier =
                                Modifier
                                    .size(42.dp)
                                    .background(Color.Black.copy(alpha = 0.48f), CircleShape),
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.Default.Close,
                                contentDescription = stringResource(Res.string.close),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Always expands hero Canvas videos to fill the full viewport width edge-to-edge (including
 * landscape iPad), relying on aspect-fill playback rather than flanking pillarboxes.
 */
@Suppress("UNUSED_PARAMETER")
internal fun heroCanvasFrameWidth(
    containerWidth: Dp,
    containerHeight: Dp,
    isVerticalCanvas: Boolean,
): Dp = containerWidth

@Composable
private fun HeroPreviewCoverBackdrop(
    backdropUrl: String?,
    modifier: Modifier = Modifier,
) {
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(HERO_COVER_SPINNER_DELAY_MS)
        showSpinner = true
    }
    val spinnerAlpha by
        animateFloatAsState(
            targetValue = if (showSpinner) 1f else 0f,
            animationSpec = tween(220),
            label = "heroCoverSpinnerAlpha",
        )
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        BlurredArtworkBackground(
            url = backdropUrl,
            modifier = Modifier.fillMaxSize(),
            blurRadiusPx = with(LocalDensity.current) { 48.dp.toPx() },
            scrimAlpha = 0.40f,
        )
        if (spinnerAlpha > 0.01f) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.56f),
                trackColor = Color.White.copy(alpha = 0.14f),
                strokeWidth = 2.dp,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 56.dp)
                        .size(20.dp)
                        .graphicsLayer { alpha = spinnerAlpha },
            )
        }
    }
}

@Composable
private fun DetailTrackSkeletonRows(
    showArtwork: Boolean,
    modifier: Modifier = Modifier,
    count: Int = 7,
) {
    val barColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.58f)
    val subBarColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.36f)
    val titleFractions = remember { listOf(0.58f, 0.72f, 0.46f, 0.66f, 0.52f, 0.68f, 0.44f) }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        repeat(count) { index ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (showArtwork) {
                    Box(
                        modifier =
                            Modifier
                                .size(48.dp)
                                .background(barColor, RoundedCornerShape(8.dp)),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .width(20.dp)
                                .height(14.dp)
                                .background(subBarColor, RoundedCornerShape(4.dp)),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth(titleFractions[index % titleFractions.size])
                                .height(14.dp)
                                .background(barColor, RoundedCornerShape(6.dp)),
                    )
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth(0.32f)
                                .height(11.dp)
                                .background(subBarColor, RoundedCornerShape(5.dp)),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MobilePlaylistScreen(
    playlistId: String,
    database: MusicDatabase,
    fallbackTitle: String? = null,
    playbackController: PlaybackController,
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit,
    onMoreOptions: (PlaylistItem) -> Unit,
    onEdit: (PlaylistItem) -> Unit,
    onSongMenu: (SongItem) -> Unit,
    onDownload: (List<SongItem>) -> Unit,
    onAddToPlaylist: (List<SongItem>) -> Unit,
    onSwipeFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val editMutex = remember(playlistId) { Mutex() }
    val missingPlaylistText = stringResource(Res.string.playlist_removed_from_youtube)
    val initialCachedSections = remember(playlistId) { MobileDetailPageCache.playlist(playlistId) }
    var isLoading by remember(playlistId) { mutableStateOf(initialCachedSections == null) }
    var loadError by remember(playlistId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(playlistId) { mutableIntStateOf(0) }
    val loader = remember(playlistId, reloadKey) { PlaylistPageLoader(GlobalYouTubeRepository.instance, playlistId) }
    val page by loader.page.collectAsState()
    var pageFailed by remember(loader) { mutableStateOf(false) }
    var editingPrepared by remember(loader) { mutableStateOf(false) }
    var cachedSections by remember(loader) { mutableStateOf(MobileDetailPageCache.playlist(playlistId)) }
    var customThumbnail by remember(playlistId) { mutableStateOf<String?>(null) }
    var storedRemote by remember(loader) { mutableStateOf(false) }
    val playlistData = page?.sections ?: cachedSections
    val selection = rememberSelectionState(playlistId)
    var selectionQuery by remember(playlistId) { mutableStateOf("") }
    val playbackState by remember(playbackController) {
        playbackController.listState
    }.collectAsState(playbackController.state.value.listState())
    val errorText = stringResource(Res.string.error)
    val sorting =
        Settings.shared.playlistSongSorting(
            "playlist:$playlistId",
            Settings.shared.playlistSongSort,
            Settings.shared.playlistSongSortDirection,
        )
    var showAddSong by remember(playlistId) { mutableStateOf(false) }
    val reorder =
        remember(playlistId, reloadKey, database, scope) {
            MobilePlaylistReorder(
                scope,
                persist = {
                    mapping,
                    successor,
                    ->
                    editMutex.withLock {
                        moveSongInStoredPlaylist(
                            database,
                            GlobalYouTubeRepository.instance,
                            playlistId,
                            mapping,
                            successor,
                        )
                    }
                },
                reload = {
                    database
                        .dao()
                        .findPlaylistEntity(playlistId)
                        ?.let {
                            database.dao().playlistSongs(it.id).first().map { entry ->
                                entry.toSongItem() to
                                    entry.map
                            }
                        }.orEmpty()
                },
            )
        }

    val blockedVersion by BlockedContent.version.collectAsState()

    LaunchedEffect(playlistId) {
        PlaylistChanges.flow.collect { changedId ->
            if (playlistId.removePrefix("VL") == changedId) {
                MobileDetailPageCache.invalidatePlaylist(playlistId)
                reloadKey++
            }
        }
    }
    LaunchedEffect(playlistId, reloadKey) {
        if (cachedSections == null) isLoading = true
        loadError = null
        try {
            val started = TimeSource.Monotonic.markNow()
            val (entityThumb, dbCached) =
                withContext(Dispatchers.Default) {
                    coroutineScope {
                        val thumbDeferred = async { database.dao().findPlaylistEntity(playlistId)?.customThumbnailUrl }
                        val cacheDeferred =
                            async {
                                if (PlaybackNetworkStateStore.current.connected) database.cachedRemotePlaylistSections(playlistId) else null
                            }
                        thumbDeferred.await() to cacheDeferred.await()
                    }
                }
            customThumbnail = entityThumb
            if (dbCached != null) {
                cachedSections = dbCached
                MobileDetailPageCache.putPlaylist(playlistId, dbCached)
            }
            Logger.d("MobilePlaylist", "cached lookup ms=${started.elapsedNow().inWholeMilliseconds} hit=${dbCached != null}")
            if (cachedSections != null) {
                isLoading = false
            } else {
                val fetchStarted = TimeSource.Monotonic.markNow()
                withContext(Dispatchers.Default) { loader.loadFirst() }
                loader.page.value?.sections?.let { MobileDetailPageCache.putPlaylist(playlistId, it) }
                Logger.d(
                    "MobilePlaylist",
                    "first page ms=${fetchStarted.elapsedNow().inWholeMilliseconds} songs=${loader.page.value?.songs?.size}",
                )
                isLoading = false
                storedRemote = withContext(Dispatchers.Default) { database.dao().findPlaylistEntity(playlistId)?.browseId != null }
                if (storedRemote && loader.page.value?.hasMore == true) {
                    try {
                        val syncStarted = TimeSource.Monotonic.markNow()
                        val complete = withContext(Dispatchers.Default) { loader.complete() }
                        MobileDetailPageCache.putPlaylist(playlistId, complete.sections)
                        Logger.d(
                            "MobilePlaylist",
                            "initial sync ms=${syncStarted.elapsedNow().inWholeMilliseconds} songs=${complete.songs.size}",
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        pageFailed = true
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (error: Exception) {
            if (error is PlaylistNotFoundException) {
                cachedSections = null
                MobileDetailPageCache.invalidatePlaylist(playlistId)
                loadError = missingPlaylistText
            } else if (cachedSections == null) {
                loadError = errorText
            }
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(page, storedRemote) {
        val complete = page?.takeIf { storedRemote && !it.hasMore && !it.isOffline } ?: return@LaunchedEffect
        val header = complete.sections["header"]?.firstOrNull() as? PlaylistItem ?: return@LaunchedEffect
        try {
            editMutex.withLock {
                if (!editingPrepared) withContext(Dispatchers.Default) { database.cacheRemotePlaylist(playlistId, header, complete.songs) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("MobilePlaylist", "cache write failed", e)
        }
    }

    fun loadRemaining(action: (List<SongItem>) -> Unit = {}) {
        scope.launch {
            try {
                val complete =
                    reorder.entries.takeIf { it.isNotEmpty() }?.map { it.first }
                        ?: cachedSections?.playlistSongs()
                        ?: withContext(Dispatchers.Default) { loader.complete().songs }
                pageFailed = false
                action(BlockedContent.filterSongs(complete))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                pageFailed = true
            }
        }
    }

    LaunchedEffect(selectionQuery, loader) {
        if (selectionQuery.isNotBlank()) loadRemaining()
    }

    when {
        isLoading && playlistData == null -> {
            // Render the tapped playlist cover and metadata immediately on frame 0 with quiet
            // track placeholders instead of a blank screen followed by a rotating center spinner.
            val previewPlaylist =
                remember(playlistId, fallbackTitle, customThumbnail) {
                    val known =
                        CollectionPreviews.playlist(playlistId)
                            ?: PlaylistItem(
                                id = playlistId,
                                title = fallbackTitle.orEmpty(),
                                thumbnail = null,
                                author = null,
                            )
                    known.copy(customThumbnail = customThumbnail ?: known.customThumbnail)
                }
            PlaylistContent(
                playlist = previewPlaylist,
                songs = emptyList(),
                isLoading = false,
                text = playlistContentText(),
                onPlayAll = {},
                onShuffle = {},
                onTrackClick = { _, _ -> },
                onTrackMenuClick = { _, _ -> },
                onBackClick = onBack,
                searchEnabled = false,
                emptyContent = { DetailTrackSkeletonRows(showArtwork = true) },
                contentPadding = PaddingValues(bottom = 88.dp + bottomContentPadding),
                modifier = modifier.fillMaxSize(),
            )
        }

        loadError != null || playlistData == null -> {
            Column(
                modifier = modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(loadError ?: errorText)
                Button(onClick = { reloadKey++ }, modifier = Modifier.padding(top = 12.dp), shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.retry))
                }
            }
        }

        else -> {
            val data = playlistData
            val loadedSongs = remember(data) { data.playlistSongs() }
            val metadataRevision by SongMetadataState.revision.collectAsState()
            val listeningTimes = SongMetadataState.listeningTimes(sorting.sort == PlaylistSongSort.LISTENING_TIME)
            val sourceSongs = if (reorder.entries.isNotEmpty()) reorder.entries.map { it.first } else loadedSongs
            val canEdit =
                (data["header"]?.firstOrNull() as? PlaylistItem)?.canEdit == true &&
                    GlobalYouTubeRepository.instance.canManagePlaylists()
            val reorderMode = sorting.sort.isReordering(Settings.shared.playlistEditLock, canEdit && editingPrepared)
            val songs =
                remember(sourceSongs, blockedVersion, sorting, reorderMode, metadataRevision, listeningTimes) {
                    val visible = BlockedContent.filterSongs(sourceSongs)
                    if (reorderMode) {
                        visible
                    } else {
                        visible.sortedForPlaylist(
                            sorting.sort,
                            sorting.direction,
                            listeningTimes = listeningTimes,
                        )
                    }
                }
            val playlist =
                remember(data, fallbackTitle, songs, customThumbnail) {
                    val header =
                        (data["header"]?.firstOrNull() as? PlaylistItem)
                            ?: PlaylistItem(
                                id = playlistId,
                                title = fallbackTitle.orEmpty(),
                                thumbnail = songs.firstOrNull()?.thumbnail,
                                author = null,
                                songCount = "${songs.size}",
                            )
                    header.copy(customThumbnail = customThumbnail)
                }

            val bookmark = rememberPlaylistBookmark(playlist, database, scope) { onSwipeFeedback(errorText) }

            fun withEditablePlaylist(action: () -> Unit) {
                scope.launch {
                    try {
                        editMutex.withLock {
                            if (!editingPrepared) {
                                val complete = cachedSections?.playlistSongs() ?: loader.complete().songs
                                database.cacheRemotePlaylist(playlistId, playlist, complete)
                                val stored = checkNotNull(database.dao().findPlaylistEntity(playlistId))
                                reorder.update(
                                    database
                                        .dao()
                                        .playlistSongs(stored.id)
                                        .first()
                                        .map { it.toSongItem() to it.map },
                                )
                                editingPrepared = true
                            }
                            action()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        onSwipeFeedback(errorText)
                    }
                }
            }
            LaunchedEffect(playlistId, canEdit, Settings.shared.playlistEditLock, sorting.sort) {
                if (sorting.sort.isReordering(Settings.shared.playlistEditLock, canEdit)) withEditablePlaylist { }
            }
            PopupVisibility(visible = showAddSong) {
                ModalBottomSheet(onDismissRequest = { showAddSong = false }) {
                    AddSongSheetContent(
                        database = database,
                        isLocalPlaylist = playlist.isLocal,
                        existingSongIds = loadedSongs.mapTo(mutableSetOf()) { it.id },
                        onDismiss = { showAddSong = false },
                        onAddSong = { song, allowDuplicate ->
                            scope.launch {
                                editMutex.withLock {
                                    addSongToStoredPlaylist(database, GlobalYouTubeRepository.instance, playlistId, song, allowDuplicate)
                                        .onFailure { onSwipeFeedback(errorText) }
                                }
                            }
                        },
                    )
                }
            }
            val displayedSongs = remember(songs, selectionQuery, metadataRevision) { songs.filterForPlaylistSearch(selectionQuery) }

            fun key(song: SongItem) = song.playlistOccurrenceKey(songs.indexOfFirst { it === song }.coerceAtLeast(0))
            val displayedRows =
                remember(songs, displayedSongs) {
                    val visible = displayedSongs.toSet()
                    songs.mapIndexedNotNull { index, song ->
                        if (song in visible) song to song.playlistOccurrenceKey(index) else null
                    }
                }
            val selectedSongs =
                remember(displayedRows, selection.active, selection.selectedIds) {
                    if (selection.active) displayedRows.filter { selection.isSelected(it.second) }.map { it.first } else emptyList()
                }
            val displayedKeys = remember(displayedRows) { displayedRows.mapTo(mutableSetOf()) { it.second } }
            PlaylistContent(
                isTrackSelected = { selection.isSelected(key(it)) },
                trackContainer = {
                    song,
                    _,
                    content,
                    ->
                    SongSwipeActions(song, onSwipeFeedback, enabled = !reorderMode && !selection.active, content = content)
                },
                playlist = playlist,
                songs = displayedSongs,
                artworkSongs = loadedSongs,
                isFavorite = bookmark.isBookmarked,
                onFavorite = bookmark.toggle,
                onAddSong = if (canEdit) ({ withEditablePlaylist { showAddSong = true } }) else null,
                reorderMode = reorderMode,
                onReorder = { from, to ->
                    val moving = displayedSongs.getOrNull(from)?.playlistLocalMappingId
                    val target = displayedSongs.getOrNull(to)?.playlistLocalMappingId
                    if (moving != null &&
                        target != null
                    ) {
                        reorder.move(moving, target, selectedSongs.mapNotNullTo(mutableSetOf()) { it.playlistLocalMappingId })
                    }
                },
                onReorderFinished = { reorder.commit { onSwipeFeedback(errorText) } },
                orderControls = {
                    PlaylistOrderControls(
                        text = playlistOrderControlsText(),
                        sort = sorting.sort,
                        sortDirection = sorting.direction,
                        reorderMode = reorderMode,
                        canReorder = canEdit,
                        onSortChange = {
                            Settings.shared.setPlaylistSongSorting(
                                "playlist:$playlistId",
                                SavedPlaylistSongSorting(it, sorting.direction),
                            )
                        },
                        onSortDirectionChange = {
                            Settings.shared.setPlaylistSongSorting(
                                "playlist:$playlistId",
                                SavedPlaylistSongSorting(sorting.sort, it),
                            )
                        },
                        onReorderModeChange = { enabled ->
                            selectionQuery = ""
                            if (!enabled) {
                                Settings.shared.playlistEditLock = true
                            } else {
                                withEditablePlaylist { Settings.shared.playlistEditLock = false }
                            }
                        },
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                },
                durationSongs = page?.takeUnless { it.isOffline }?.songs ?: cachedSections?.playlistSongs().orEmpty(),
                hasMoreSongs = page?.hasMore == true,
                hiddenSongCount = loadedSongs.size - songs.size,
                // Unlike the visible rows, the artwork list already includes hidden tracks.
                loadedSongCount = loadedSongs.size,
                paginationContent = {
                    if (page?.hasMore == true) {
                        if (pageFailed) {
                            Button(
                                onClick = {
                                    pageFailed = false
                                    scope.launch {
                                        try {
                                            withContext(Dispatchers.Default) { loader.loadMore() }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            pageFailed = true
                                        }
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(Res.string.retry))
                            }
                        } else {
                            ContainedLoadingIndicator()
                            LaunchedEffect(page) {
                                try {
                                    withContext(Dispatchers.Default) { loader.loadMore() }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    pageFailed = true
                                }
                            }
                        }
                    }
                },
                searchQuery = selectionQuery,
                onSearchQueryChange = { selectionQuery = it },
                text = playlistContentText(),
                onPlayAll = {
                    loadRemaining { complete ->
                        val queue =
                            complete
                                .sortedForPlaylist(
                                    sorting.sort,
                                    sorting.direction,
                                    listeningTimes = listeningTimes,
                                ).filterForPlaylistSearch(selectionQuery)
                        queue.firstOrNull { !it.isUnavailable }?.let { playbackController.play(it, queue) }
                    }
                },
                onShuffle = {
                    loadRemaining { complete ->
                        playbackController.shuffleQueue(
                            complete
                                .sortedForPlaylist(
                                    sorting.sort,
                                    sorting.direction,
                                    listeningTimes = listeningTimes,
                                ).filterForPlaylistSearch(selectionQuery),
                        )
                    }
                },
                onMoreOptions = { onMoreOptions(playlist) },
                onEdit = if (canEdit) ({ onEdit(playlist) }) else null,
                onTrackClick = { song, index ->
                    if (selection.active) {
                        selection.toggle(displayedRows[index].second)
                    } else {
                        loadRemaining { complete ->
                            val queue =
                                if (reorderMode) {
                                    songs
                                } else {
                                    complete.sortedForPlaylist(
                                        sorting.sort,
                                        sorting.direction,
                                        listeningTimes = listeningTimes,
                                    )
                                }
                            val target = queue.indexOfPlaylistOccurrence(song)
                            if (target >= 0) playbackController.playQueue(queue, target)
                        }
                    }
                },
                onTrackLongClick = { song ->
                    if (!reorderMode) selection.selectRange(key(song), displayedRows.map { it.second })
                },
                selectionActive = selection.active,
                selectionControls = {
                    SongSelectionControls(
                        selectedCount = selectedSongs.size,
                        selectedSongs = selectedSongs,
                        onPlay = { selectedSongs.firstOrNull { !it.isUnavailable }?.let { playbackController.play(it, selectedSongs) } },
                        onShuffle = {
                            playbackController.shuffleQueue(selectedSongs)
                        },
                        allSelected = selection.allSelected(displayedKeys),
                        onDone = selection::exit,
                        onSelectAll = {
                            loadRemaining { complete ->
                                val ordered =
                                    if (reorderMode) {
                                        complete
                                    } else {
                                        complete.sortedForPlaylist(
                                            sorting.sort,
                                            sorting.direction,
                                            listeningTimes = listeningTimes,
                                        )
                                    }
                                selection.toggleAll(
                                    ordered.playlistSearchIndices(selectionQuery).mapTo(mutableSetOf()) { index ->
                                        ordered[index].playlistOccurrenceKey(index)
                                    },
                                )
                            }
                        },
                        onPlayNext = { playbackController.playNext(selectedSongs) },
                        onAddToQueue = { playbackController.addToQueue(selectedSongs) },
                        onDownload = { onDownload(selectedSongs) },
                        onAddToPlaylist = { onAddToPlaylist(selectedSongs) },
                        onRemove =
                            if (canEdit) {
                                {
                                    scope.launch {
                                        removeSongsFromStoredPlaylist(
                                            database,
                                            GlobalYouTubeRepository.instance,
                                            playlistId,
                                            selectedSongs,
                                        ).onSuccess {
                                            selection.exit()
                                            reloadKey++
                                        }.onFailure { loadError = if (it is PlaylistNotFoundException) missingPlaylistText else errorText }
                                    }
                                }
                            } else {
                                null
                            },
                    )
                },
                trackTrailingContent = { song, index ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selection.active) {
                            val occurrenceKey = displayedRows[index].second
                            Checkbox(checked = selection.isSelected(occurrenceKey), onCheckedChange = { selection.toggle(occurrenceKey) })
                        } else {
                            IconButton(
                                modifier = Modifier.navigationPopupSource(),
                                onClick = { onSongMenu(song) },
                                enabled = !reorderMode,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    MetrolistIcons.Filled.MoreHoriz,
                                    stringResource(Res.string.more_options),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                onTrackMenuClick = { song, _ -> onSongMenu(song) },
                onBackClick = onBack,
                onDownload = if (songs.isNotEmpty()) ({ onDownload(songs) }) else null,
                onArtistClick = onArtistClick,
                currentSongId = playbackState.currentSongId,
                currentQueueItemId = playbackState.originalQueueItemId,
                currentSongOccurrenceKey = playbackState.currentSongOccurrenceKey,
                isPlaying = playbackState.isPlaying,
                contentPadding = PaddingValues(bottom = 88.dp + bottomContentPadding),
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun MobilePodcastScreen(
    podcastId: String,
    fallbackTitle: String? = null,
    database: MusicDatabase,
    playbackController: PlaybackController,
    onBack: () -> Unit,
    onShare: (String) -> Unit = {},
    onSongMenu: (YTItem) -> Unit,
    onSaveError: (String) -> Unit,
    modifier: Modifier = Modifier,
    onChannelClick: (String) -> Unit = {},
    bottomContentPadding: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val errorText = stringResource(Res.string.unable_to_load_podcast)
    val podcastSaveError = stringResource(Res.string.unable_to_update_podcast)
    val episodeSaveError = stringResource(Res.string.error_occurred)
    val playbackState by remember(playbackController) {
        playbackController.listState
    }.collectAsState(playbackController.state.value.listState())
    var page by remember(podcastId) { mutableStateOf<PodcastPage?>(null) }
    var isLoading by remember(podcastId) { mutableStateOf(true) }
    var isSaving by remember(podcastId) { mutableStateOf(false) }
    var loadFailed by remember(podcastId) { mutableStateOf(false) }
    var reloadKey by remember(podcastId) { mutableIntStateOf(0) }

    val blockedVersion by BlockedContent.version.collectAsState()

    LaunchedEffect(podcastId, reloadKey) {
        isLoading = true
        loadFailed = false
        try {
            val loaded = GlobalYouTubeRepository.instance.getPodcast(podcastId, page?.takeIf { it.continuation != null })
            page = loaded
            loadFailed = loaded == null || loaded.continuation != null
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Logger.w("MobilePodcastScreen", "Podcast load failed: ${t::class.simpleName}")
            loadFailed = true
        } finally {
            isLoading = false
        }
    }

    val currentPage =
        remember(page, blockedVersion) {
            val blocked = BlockedContent.snapshot()
            page?.let { loaded ->
                loaded.copy(episodes = loaded.episodes.filterNot { blocked.isBlocked(it.toSongItem(loaded.podcast.title)) })
            }
        }
    PodcastContent(
        page = currentPage,
        isLoading = isLoading,
        isSaving = isSaving,
        error = errorText.takeIf { loadFailed },
        onBackClick = onBack,
        onChannelClick = onChannelClick,
        onRetry = { reloadKey++ },
        currentEpisodeId = playbackState.currentSongId,
        isPlaying = playbackState.isPlaying,
        onPlay = {
            currentPage?.let { loaded ->
                val songs = loaded.episodes.map { it.toSongItem(loaded.podcast.title) }
                if (songs.isNotEmpty()) playbackController.play(songs.first(), songs)
            }
        },
        onToggleSaved = {
            currentPage?.let { loaded ->
                scope.launch {
                    val saved = !loaded.saved
                    isSaving = true
                    try {
                        PodcastLibrary.setPodcastSaved(database, loaded.podcast, saved).getOrThrow()
                        page = page?.copy(saved = saved)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        onSaveError(podcastSaveError)
                    } finally {
                        isSaving = false
                    }
                }
            }
        },
        onPodcastMenuClick = {
            currentPage?.podcast?.let(onSongMenu)
        },
        onEpisodeClick = { episode ->
            currentPage?.let { loaded ->
                val index = loaded.episodes.indexOf(episode)
                val songs = loaded.episodes.map { it.toSongItem(loaded.podcast.title) }
                if (index >= 0) playbackController.playQueue(songs, index, loaded.podcast.title)
            }
        },
        onToggleEpisodeSaved = { episode ->
            scope.launch {
                try {
                    val updated = PodcastLibrary.setEpisodeSaved(database, episode, !episode.saved).getOrThrow()
                    page =
                        page?.let { latest ->
                            latest.copy(episodes = latest.episodes.map { if (it.id == updated.id) updated else it })
                        }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    onSaveError(episodeSaveError)
                }
            }
        },
        onPlayNext = { episode ->
            playbackController.playNext(listOf(episode.toSongItem(currentPage?.podcast?.title)))
        },
        onAddToQueue = { episode ->
            playbackController.addToQueue(listOf(episode.toSongItem(currentPage?.podcast?.title)))
        },
        onDownload = null,
        onShare = { episode ->
            onShare(ShareUrls.youtubeMusicSong(episode.id))
        },
        contentPadding = PaddingValues(bottom = 88.dp + bottomContentPadding),
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
internal fun MobileAboutArtistScreen(
    route: MobileRoute.AboutArtist,
    onBack: () -> Unit,
    bottomContentPadding: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val viewModel = remember(route.artist.id) { AboutArtistViewModel(route.artist.id, route.artist.title, scope) }
    val uiState by viewModel.uiState.collectAsState()
    LaunchedEffect(viewModel, Settings.shared.lastResolvedContentLanguage) {
        viewModel.load(route.catalogTitles)
    }
    AboutArtistContent(
        artistName = route.artist.title,
        info = route.artist,
        uiState = uiState,
        onBackClick = onBack,
        bottomContentPadding = bottomContentPadding,
    )
}
