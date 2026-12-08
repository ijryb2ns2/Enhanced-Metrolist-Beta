@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.mobile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.api.PlaylistNotFoundException
import com.metrolist.shared.api.artwork.AnimatedArtworkService
import com.metrolist.shared.api.artwork.SpotifyCanvasResolver
import com.metrolist.shared.api.artwork.isTrustedCanvasVideoUrl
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
import com.metrolist.shared.ui.components.LoadingScreen
import com.metrolist.shared.ui.components.ModalBottomSheet
import com.metrolist.shared.ui.components.PlaylistOrderControls
import com.metrolist.shared.ui.components.PopupVisibility
import com.metrolist.shared.ui.components.SongSelectionControls
import com.metrolist.shared.ui.components.SongSwipeActions
import com.metrolist.shared.ui.components.images.AsyncImage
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform
import kotlin.time.TimeSource

private const val DETAIL_LOADING_SPINNER_DELAY_MS = 400L
private const val HERO_PREVIEW_FADE_MS = 250
private const val HERO_MV_PASS_FIRST_FRAME_TIMEOUT_MS = 10_000L
private const val HERO_MV_REFRESH_FIRST_FRAME_TIMEOUT_MS = 12_000L
private const val HERO_MV_REFRESH_RESOLVE_TIMEOUT_MS = 12_000L
private const val HERO_CANVAS_AUDIO_RESOLVE_TIMEOUT_MS = 18_000L
private const val HERO_CANVAS_AUDIO_READY_TIMEOUT_MS = 18_000L
private const val HERO_COVER_SPINNER_DELAY_MS = 600L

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

    // A cached page should open straight into the entrance animation; only a genuinely slow
    // fetch earns the spinner, and only after a short grace period.
    var slowLoadSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading, albumPage == null) {
        slowLoadSpinner = false
        if (isLoading && albumPage == null) {
            delay(DETAIL_LOADING_SPINNER_DELAY_MS)
            slowLoadSpinner = isLoading && albumPage == null
        }
    }

    when {
        isLoading && albumPage == null -> {
            if (slowLoadSpinner) {
                LoadingScreen(modifier.fillMaxSize())
            } else {
                Box(modifier.fillMaxSize())
            }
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
    val latestPage = rememberUpdatedState(page)
    LaunchedEffect(artistId, heroPreviewEnabled, heroPicksNow) {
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
        if (!heroPreviewEnabled) return@LaunchedEffect

        suspend fun pauseMainPlaybackForPreview(): Boolean {
            if (!playbackController.state.value.isPlaying) return false
            playbackController.togglePlayPause()
            withTimeoutOrNull(1_200L) {
                playbackController.state.first { !it.isPlaying }
            }
            return !playbackController.state.value.isPlaying
        }

        val artistName = artist?.title ?: fallbackTitle ?: return@LaunchedEffect
        val songs =
            withTimeoutOrNull(15_000) {
                var list: List<SongItem> = emptyList()
                while (list.isEmpty()) {
                    list =
                        latestPage.value
                            ?.sections
                            ?.values
                            ?.flatten()
                            ?.filterIsInstance<SongItem>()
                            ?.distinctBy { it.id }
                            .orEmpty()
                    if (list.isEmpty()) delay(300)
                }
                list
            } ?: return@LaunchedEffect
        val pick = heroPickFor(Settings.shared.artistHeroPicks, artistId)
        // An explicit MV row is authoritative: skip canvas probes immediately, and fetch metadata
        // if YouTube rotated the chosen MV off the artist page's initial top shelves.
        val pickedMv =
            pick
                ?.takeIf { it.kind != HeroPickKind.CANVAS }
                ?.let { picked ->
                    songs.firstOrNull { it.id == picked.songId && it.isVideoSong }
                        ?: if (picked.kind == HeroPickKind.MV) {
                            runCatching {
                                withTimeoutOrNull(5_000L) {
                                    withContext(Dispatchers.IO) {
                                        GlobalYouTubeRepository.instance.getSongMetadata(picked.songId)
                                    }
                                }
                            }.getOrNull()
                        } else {
                            null
                        }
                }
        val ordered = heroPreviewCanvasProbeSongs(songs, pick)
        var previewUrl: String? = null
        var previewSong: SongItem? = null
        for (song in ordered) {
            val spotifyUrl =
                try {
                    SpotifyCanvasResolver.resolve(
                        title = song.title,
                        artist = artistName,
                        album = song.album?.name,
                        durationMs = song.duration?.takeIf { it > 0 }?.times(1000L),
                        primaryArtist = song.artists.firstOrNull()?.name,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            val url =
                spotifyUrl
                    ?: try {
                        heroCanvasService
                            .fetchAnimatedCover(
                                title = song.title,
                                artist = artistName,
                                album = song.album?.name,
                                explicit = song.artworkExplicitness,
                                resolution = AnimatedCoverResolution.ORIGINAL,
                                ignoreSettingsGate = true,
                            )?.let { it.url.takeIf(String::isNotBlank) ?: it.tallUrl?.takeIf(String::isNotBlank) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
            if (url != null && (pick == null || pick.songId == song.id)) {
                previewUrl = url
                previewSong = song
                break
            }
        }
        if (previewUrl != null) {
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
        // No canvas (or the picked track has none): highlight the chorus of the chosen MV in a
        // standalone preview player. Nothing in the listening session changes: it only waits
        // (paused) once the first video frame actually lands, then resumes where it stopped.
        val mv =
            pickedMv
                ?: songs.firstOrNull { it.isOfficialMusicVideo }
                ?: songs.firstOrNull { it.isVideoSong }
        if (mv == null) return@LaunchedEffect
        val stream = resolveHeroPreviewStream(playbackController, mv) ?: return@LaunchedEffect
        val durationSec = mv.duration ?: 0L
        val durationMs = durationSec.takeIf { it > 0L }?.times(1000L)
        val trimmedPick = pick?.takeIf { it.songId == mv.id && it.hasTrimRange }
        val trimRange =
            if (trimmedPick != null && trimmedPick.startMs != null && trimmedPick.endMs != null) {
                val clampedEnd = durationMs?.let { trimmedPick.endMs.coerceAtMost(it) } ?: trimmedPick.endMs
                val clampedStart = trimmedPick.startMs.coerceIn(0L, (clampedEnd - 1_000L).coerceAtLeast(0L))
                if (clampedEnd > clampedStart) clampedStart to clampedEnd else null
            } else {
                null
            }
        val startMs = trimRange?.first ?: ((durationSec * 35 / 100).coerceIn(20, 75) * 1000L)
        val endMs = trimRange?.second
        val windowMs =
            if (trimRange != null) {
                // Allow buffering headroom; MobileHeroPreviewVideo emits onEnded when currentPositionMs hits endMs.
                (trimRange.second - trimRange.first).coerceAtLeast(1_000L) + 15_000L
            } else {
                Settings.shared.artistHeroMvSeconds.coerceIn(5, 20) * 1000L
            }
        // Begin header load + seek right when probe hits, before mounting any native video surface.
        prewarmHeroPreview(stream, startMs)
        var activeReadySignal = CompletableDeferred<Boolean>()
        val endSignal = CompletableDeferred<Unit>()
        heroMvUserDismissed = false
        heroMvPassExhausted = false
        heroPreviewStream = stream
        heroMvCoverUrl = mv.thumbnail
        heroMvStartMs = startMs
        heroMvEndMs = endMs
        heroMvReady = false
        heroMvAudioEnabled = false
        heroMvEnding = false
        heroMvReadySignal = activeReadySignal
        heroMvEndSignal = endSignal
        heroMvOverlayVisible = true
        heroMvActive = true
        try {
            // Give the candidate ladder room to step past throttled/403 direct URLs, then run one
            // automatic forceRefresh=true rescue pass via PO-token StreamResolver before giving up.
            var firstFrameLanded =
                withTimeoutOrNull(HERO_MV_PASS_FIRST_FRAME_TIMEOUT_MS) { activeReadySignal.await() } == true
            if (!firstFrameLanded && !heroMvUserDismissed) {
                val pass1Exhausted = heroMvPassExhausted
                val failedKeys = stream.allCandidates().map { it.candidateKey() }.toSet()
                activeReadySignal.complete(false)
                heroPreviewStream = null
                releasePrewarmedHeroPreview()
                val refreshed =
                    withTimeoutOrNull(HERO_MV_REFRESH_RESOLVE_TIMEOUT_MS) {
                        resolveHeroPreviewStream(playbackController, mv, forceRefresh = true)
                    }
                val retryStream =
                    refreshed?.let { base ->
                        base.withoutFailedCandidates(failedKeys) ?: base.takeUnless { pass1Exhausted }
                    }
                if (!heroMvUserDismissed && retryStream != null) {
                    heroMvPassExhausted = false
                    activeReadySignal = CompletableDeferred()
                    heroMvReadySignal = activeReadySignal
                    prewarmHeroPreview(retryStream, startMs)
                    heroPreviewStream = retryStream
                    firstFrameLanded =
                        withTimeoutOrNull(HERO_MV_REFRESH_FIRST_FRAME_TIMEOUT_MS) { activeReadySignal.await() } == true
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
            heroPreviewStream = null
            heroMvAudioEnabled = false
            releasePrewarmedHeroPreview()
            heroMvOverlayVisible = false
            delay(HERO_PREVIEW_FADE_MS + 30L)
        } finally {
            activeReadySignal.complete(false)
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
                    scope.launch {
                        val songs = fullArtistShelfQueue(item, sectionTitle, sections, page?.sectionBrowseIds.orEmpty())
                        playbackController.play(songs.first { it.id == item.id }, songs)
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
            val backdropUrl = artist?.banner ?: artist?.thumbnail ?: heroMvCoverUrl ?: heroCanvasCoverUrl
            val coverUrl =
                if (isMv) {
                    heroMvCoverUrl ?: artist?.thumbnail ?: artist?.banner
                } else {
                    heroCanvasCoverUrl ?: artist?.thumbnail ?: artist?.banner
                }
            val coverLayerAlpha = ((1f - videoAlpha) * overlayAlpha).coerceIn(0f, 1f)
            val canvasAudio = heroCanvasAudioStream
            val hasActiveAudio = if (isMv) heroMvAudioEnabled else heroCanvasAudioEnabled
            // Host in the root MobileApp overlay portal so the video extends edge-to-edge above
            // the tablet top pill navigation strip (removing the top white bar) and mini player.
            FullscreenOverlayPortal(overlayKey = "artist_hero_preview_$artistId") {
                // Never apply outer graphicsLayer alpha around a UIKitView: iOS native subviews
                // ignore parent Compose alpha while child cover layers inherit it, which left the
                // cover invisible and exposed the opaque black host surface while buffering.
                BoxWithConstraints(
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
                        val isVerticalCanvas = isTrustedCanvasVideoUrl(heroCanvasUrlNow)
                        val canvasFrameWidth =
                            heroCanvasFrameWidth(
                                containerWidth = maxWidth,
                                containerHeight = maxHeight,
                                isVerticalCanvas = isVerticalCanvas,
                            )
                        val isInsetVerticalCanvas = canvasFrameWidth < maxWidth
                        if (isInsetVerticalCanvas) {
                            // Vertical 9:16 Spotify Canvas loops are natively low-width mobile MP4s;
                            // flanking them with a warm blurred album backdrop on landscape tablets
                            // avoids stretching ~400px video 5-6x across the whole viewport.
                            BlurredArtworkBackground(
                                url = backdropUrl ?: coverUrl,
                                modifier = Modifier.fillMaxSize(),
                                blurRadiusPx = with(LocalDensity.current) { 72.dp.toPx() },
                                scrimAlpha = 0.24f,
                            )
                        }
                        if (heroCanvasUrlNow != null && !heroCanvasFailed && overlayAlpha >= 0.99f) {
                            // Call the mobile expect/actual directly: this page lives outside the player
                            // sheet subtree, where LocalPlayerPlatform is never provided.
                            val videoModifier =
                                if (isInsetVerticalCanvas) {
                                    Modifier
                                        .align(Alignment.Center)
                                        .width(canvasFrameWidth)
                                        .fillMaxHeight()
                                        .shadow(24.dp, clip = false)
                                } else {
                                    Modifier.fillMaxSize()
                                }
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
                                modifier = videoModifier,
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
                    // Drawn after the native video view so Compose composites it on top: before the
                    // first decoded frame arrives, only this cover + blurred artwork is visible (no
                    // black surface is mounted), then it fades out over ~250ms to reveal live video.
                    if (coverLayerAlpha > 0.005f) {
                        HeroPreviewCoverBackdrop(
                            backdropUrl = backdropUrl,
                            coverUrl = coverUrl,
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
 * Limits the horizontal stretch of vertical 9:16 Spotify Canvas loops on wide/landscape viewports
 * (such as iPad landscape) so ~400px mobile MP4s stay crisp instead of zooming 5-6x edge-to-edge.
 * Portrait viewports and square/landscape covers keep full viewport width.
 */
internal fun heroCanvasFrameWidth(
    containerWidth: Dp,
    containerHeight: Dp,
    isVerticalCanvas: Boolean,
): Dp {
    if (!isVerticalCanvas || containerWidth <= containerHeight || containerHeight <= 0.dp) {
        return containerWidth
    }
    return (containerHeight * HERO_VERTICAL_CANVAS_MAX_ASPECT).coerceAtMost(containerWidth)
}

private const val HERO_VERTICAL_CANVAS_MAX_ASPECT = 0.68f

@Composable
private fun HeroPreviewCoverBackdrop(
    backdropUrl: String?,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    val coverShape = RoundedCornerShape(24.dp)
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(HERO_COVER_SPINNER_DELAY_MS)
        showSpinner = true
    }
    val spinnerAlpha by
        animateFloatAsState(
            targetValue = if (showSpinner) 1f else 0f,
            animationSpec = tween(250),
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
            scrimAlpha = 0.45f,
        )
        if (coverUrl != null) {
            AsyncImage(
                url = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
                shape = coverShape,
                modifier =
                    Modifier
                        .padding(horizontal = 40.dp, vertical = 72.dp)
                        .widthIn(max = 320.dp)
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .shadow(24.dp, coverShape, clip = false),
            )
        }
        if (spinnerAlpha > 0.01f) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.72f),
                trackColor = Color.White.copy(alpha = 0.16f),
                strokeWidth = 2.5.dp,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 72.dp)
                        .size(24.dp)
                        .graphicsLayer { alpha = spinnerAlpha },
            )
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
    var isLoading by remember(playlistId) { mutableStateOf(true) }
    var loadError by remember(playlistId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(playlistId) { mutableIntStateOf(0) }
    val loader = remember(playlistId, reloadKey) { PlaylistPageLoader(GlobalYouTubeRepository.instance, playlistId) }
    val page by loader.page.collectAsState()
    var pageFailed by remember(loader) { mutableStateOf(false) }
    var editingPrepared by remember(loader) { mutableStateOf(false) }
    var cachedSections by remember(loader) { mutableStateOf<Map<String, List<YTItem>>?>(null) }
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
            if (playlistId.removePrefix("VL") == changedId) reloadKey++
        }
    }
    LaunchedEffect(playlistId, reloadKey) {
        isLoading = true
        loadError = null
        try {
            customThumbnail = withContext(Dispatchers.Default) { database.dao().findPlaylistEntity(playlistId)?.customThumbnailUrl }
            val started = TimeSource.Monotonic.markNow()
            cachedSections =
                withContext(Dispatchers.Default) {
                    if (PlaybackNetworkStateStore.current.connected) database.cachedRemotePlaylistSections(playlistId) else null
                }
            Logger.d("MobilePlaylist", "cached lookup ms=${started.elapsedNow().inWholeMilliseconds} hit=${cachedSections != null}")
            if (cachedSections != null) {
                isLoading = false
            } else {
                val fetchStarted = TimeSource.Monotonic.markNow()
                withContext(Dispatchers.Default) { loader.loadFirst() }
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

    // A cached playlist should open straight into the entrance animation; the spinner only
    // appears once a fetch proves genuinely slow, and reloads never blank the page.
    var slowLoadSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading, playlistData == null) {
        slowLoadSpinner = false
        if (isLoading && playlistData == null) {
            delay(DETAIL_LOADING_SPINNER_DELAY_MS)
            slowLoadSpinner = isLoading && playlistData == null
        }
    }

    when {
        isLoading && playlistData == null -> {
            if (slowLoadSpinner) {
                LoadingScreen(modifier.fillMaxSize())
            } else {
                Box(modifier.fillMaxSize())
            }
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
