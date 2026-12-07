@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.album_order_original
import com.metrolist.shared.generated.resources.search_no_results
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.PlaylistSongSort
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.SortDirection
import com.metrolist.shared.model.filterForPlaylistSearch
import com.metrolist.shared.model.indexOfPlaylistOccurrence
import com.metrolist.shared.model.sortedForPlaylist
import com.metrolist.shared.state.SongMetadataState
import com.metrolist.shared.ui.components.AlbumHeader
import com.metrolist.shared.ui.components.CollectionHeaderHorizontalPadding
import com.metrolist.shared.ui.components.CollectionHeaderNavigation
import com.metrolist.shared.ui.components.GroupedListItem
import com.metrolist.shared.ui.components.InlineSearchRow
import com.metrolist.shared.ui.components.LazyListScrollbar
import com.metrolist.shared.ui.components.OtherVersionItem
import com.metrolist.shared.ui.components.PlaylistHeaderActions
import com.metrolist.shared.ui.components.PlaylistOrderControls
import com.metrolist.shared.ui.components.SongListItem
import com.metrolist.shared.ui.components.mediumCollectionArtworkSize
import com.metrolist.shared.ui.components.rememberItemPlayback
import com.metrolist.shared.ui.menu.onSecondaryClick
import com.metrolist.shared.ui.navigation.AdaptiveWidthBreakpoint
import com.metrolist.shared.ui.navigation.ContentMaxWidth
import com.metrolist.shared.ui.navigation.NavigationBackHandler
import com.metrolist.shared.ui.navigation.widthBreakpoint
import com.metrolist.shared.ui.utils.DragScrollableColumn
import com.metrolist.shared.ui.utils.carouselScroll
import com.metrolist.shared.ui.utils.forLazyRow
import com.metrolist.shared.ui.utils.rememberGalleryFlingBehavior
import com.metrolist.shared.utils.isDesktop
import org.jetbrains.compose.resources.stringResource

private val AlbumSortOptions =
    setOf(
        PlaylistSongSort.ORIGINAL,
        PlaylistSongSort.TITLE,
        PlaylistSongSort.ARTIST,
        PlaylistSongSort.DURATION,
        PlaylistSongSort.LISTENING_TIME,
    )

data class AlbumContentText(
    val play: String,
    val shuffle: String,
    val songs: String,
    val otherVersions: String,
    val showMore: String,
    val showLess: String,
)

@Composable
fun AlbumContent(
    album: AlbumItem,
    songs: List<SongItem>,
    text: AlbumContentText,
    paginationContent: (@Composable () -> Unit)? = null,
    onPlayAll: (List<SongItem>) -> Unit,
    onShuffle: (List<SongItem>) -> Unit,
    onMoreOptions: (() -> Unit)? = null,
    isFavorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    onArtistClick: (String) -> Unit,
    onTrackClick: (SongItem, List<SongItem>, Int) -> Unit,
    onTrackMenuClick: (SongItem) -> Unit,
    onBackClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    topBarPadding: Dp = 0.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    selectionBottomPadding: Dp = contentPadding.calculateBottomPadding(),
    currentSongId: String? = null,
    isPlaying: Boolean = false,
    downloadedSongIds: Set<String> = emptySet(),
    description: String? = null,
    otherVersions: List<AlbumItem> = emptyList(),
    onAlbumClick: (String) -> Unit = {},
    onAlbumArtworkClick: ((String, String) -> Unit)? = null,
    header: @Composable (() -> Unit)? = null,
    trackContainer: @Composable (SongItem, @Composable () -> Unit) -> Unit = { _, content -> content() },
    searchQuery: String = "",
    onSearchQueryChange: ((String) -> Unit)? = null,
    searchAvailable: Boolean = true,
    sortAvailable: Boolean = true,
    onTrackLongClick: ((SongItem, List<SongItem>) -> Unit)? = null,
    selectionActive: Boolean = false,
    selectionControls: @Composable (() -> Unit)? = null,
    trackTrailingContent: @Composable ((SongItem, Int) -> Unit)? = null,
    isTrackSelected: (SongItem) -> Boolean = { false },
    onDownload: (() -> Unit)? = null,
) {
    val currentSongIdState = rememberUpdatedState(currentSongId)
    val isPlayingState = rememberUpdatedState(isPlaying)
    var sort by remember(album.id) { mutableStateOf(PlaylistSongSort.ORIGINAL) }
    var sortDirection by remember(album.id) { mutableStateOf(SortDirection.ASCENDING) }
    var isSearchOpen by remember(album.id, searchAvailable) {
        mutableStateOf(searchAvailable && searchQuery.isNotBlank())
    }
    var internalSearchQuery by remember(album.id) { mutableStateOf("") }
    val effectiveQuery =
        if (searchAvailable) {
            onSearchQueryChange?.let { searchQuery } ?: internalSearchQuery
        } else {
            ""
        }
    val searchListState = rememberLazyListState()
    val activeListState = if (effectiveQuery.isBlank()) listState else searchListState
    val updateQuery: (String) -> Unit = { newQuery ->
        if (onSearchQueryChange != null) {
            onSearchQueryChange(newQuery)
        } else {
            internalSearchQuery = newQuery
        }
    }
    val toggleSearch: () -> Unit = {
        isSearchOpen = !isSearchOpen
        if (!isSearchOpen) {
            updateQuery("")
        }
    }
    NavigationBackHandler(enabled = isSearchOpen, onBack = toggleSearch)
    val listeningTimes = SongMetadataState.listeningTimes(sort == PlaylistSongSort.LISTENING_TIME)
    val sortedSongs =
        remember(songs, sortAvailable, sort, sortDirection, listeningTimes) {
            if (sortAvailable) songs.sortedForPlaylist(sort, sortDirection, listeningTimes = listeningTimes) else songs
        }
    val songMetadataRevision by SongMetadataState.revision.collectAsState()
    val displayedSongs =
        remember(sortedSongs, effectiveQuery, songMetadataRevision) {
            sortedSongs.filterForPlaylistSearch(effectiveQuery)
        }
    val orderText =
        playlistOrderControlsText().let { base ->
            base.copy(
                sortLabels =
                    base.sortLabels.filterKeys { it in AlbumSortOptions } +
                        (PlaylistSongSort.ORIGINAL to stringResource(Res.string.album_order_original)),
            )
        }

    val showPlayback = displayedSongs.isNotEmpty()
    val overlayChrome = !isDesktop && onBackClick != null
    val effectiveTopInset =
        if (overlayChrome) {
            maxOf(topBarPadding, WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
        } else {
            0.dp
        }
    val headerIndex = if (header != null) 1 else 0
    val showCollapsedTitle by remember(album.id, activeListState, headerIndex, overlayChrome) {
        derivedStateOf {
            val visibleItem = activeListState.firstVisibleItemIndex
            visibleItem > headerIndex ||
                (visibleItem == headerIndex && activeListState.firstVisibleItemScrollOffset > if (overlayChrome) 120 else 48)
        }
    }

    val unfold = rememberCollectionUnfold(album.id)

    Box(modifier.fillMaxSize().padding(top = if (overlayChrome) 0.dp else topBarPadding)) {
        val showTitleInBar = showCollapsedTitle && !isSearchOpen && !selectionActive
        val trailingEndPadding =
            when {
                searchAvailable && onMoreOptions != null -> 112.dp
                searchAvailable || onMoreOptions != null -> 68.dp
                else -> 16.dp
            }
        CollectionHeaderNavigation(
            onBackClick = if (isSearchOpen) toggleSearch else onBackClick,
            onMoreOptions = onMoreOptions,
            onSearchClick = toggleSearch.takeIf { searchAvailable && !isSearchOpen },
            floatingEditorialChrome = true,
            chromeAutoHide = false,
            overlayChrome = overlayChrome,
            reserveTopSpace = overlayChrome && isSearchOpen,
            chromeScrimVisible = showTitleInBar,
            moreOverArtwork = false,
            topInset = effectiveTopInset,
            title = {
                Box(Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = showTitleInBar,
                        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    ) {
                        Text(
                            text = album.title,
                            modifier = Modifier.padding(start = 68.dp, end = trailingEndPadding),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            selectionControls = selectionControls.takeIf { selectionActive },
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val isWide = maxWidth.widthBreakpoint >= AdaptiveWidthBreakpoint.EXPANDED
                val isMedium = maxWidth.widthBreakpoint == AdaptiveWidthBreakpoint.MEDIUM
                val isCompact = !isWide && !isMedium
                val horizontalPadding =
                    when {
                        isWide -> 28.dp
                        isMedium -> 20.dp
                        else -> CollectionHeaderHorizontalPadding
                    }
                LaunchedEffect(effectiveQuery.isNotBlank()) {
                    if (effectiveQuery.isNotBlank()) {
                        searchListState.animateScrollToItem(listOfNotNull(header).size + 1)
                    }
                }
                LaunchedEffect(isSearchOpen, activeListState, displayedSongs.size) {
                    if (isSearchOpen) {
                        activeListState.animateScrollToItem(listOfNotNull(header).size + 1)
                    }
                }
                val mediumArtworkSize =
                    if (isDesktop && isMedium) {
                        mediumCollectionArtworkSize(
                            maxWidth,
                            maxHeight - contentPadding.calculateTopPadding() - contentPadding.calculateBottomPadding(),
                        )
                    } else {
                        188.dp
                    }
                val playbackActions: @Composable (() -> Unit)? =
                    if (showPlayback || onFavorite != null || onDownload != null) {
                        {
                            PlaylistHeaderActions(
                                onPlayAll = { onPlayAll(displayedSongs) },
                                onShuffle = { onShuffle(displayedSongs) },
                                playLabel = text.play,
                                shuffleLabel = text.shuffle,
                                buttonHeight = 44.dp,
                                cardStyle = false,
                                showPlayback = showPlayback,
                                isFavorite = isFavorite,
                                onFavorite = onFavorite,
                                onDownload = onDownload,
                                centered = isCompact,
                            )
                        }
                    } else {
                        null
                    }
                val listTopPadding =
                    maxOf(
                        contentPadding.calculateTopPadding(),
                        if (overlayChrome && !isSearchOpen) effectiveTopInset + 64.dp else 0.dp,
                    )
                val listContentPadding =
                    PaddingValues(
                        top = listTopPadding,
                        bottom = contentPadding.calculateBottomPadding(),
                    )
                Box(modifier = Modifier.fillMaxSize()) {
                    DragScrollableColumn(
                        state = activeListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = listContentPadding,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val controlsModifier = Modifier.padding(horizontal = horizontalPadding)
                        val itemModifier =
                            Modifier
                                .widthIn(max = ContentMaxWidth)
                                .fillMaxWidth()

                        if (header != null) {
                            item(key = "custom_header") {
                                Box(itemModifier.then(controlsModifier)) {
                                    header()
                                }
                            }
                        }

                        item(key = "header") {
                            Box(itemModifier) {
                                AlbumHeader(
                                    modifier = Modifier.onSecondaryClick(onMoreOptions),
                                    onArtworkPlaced = unfold.onArtworkPlaced,
                                    album = album,
                                    songs = songs,
                                    isWide = isWide,
                                    onArtistClick = onArtistClick,
                                    description = description,
                                    showMoreLabel = text.showMore,
                                    showLessLabel = text.showLess,
                                    isMedium = isMedium,
                                    mediumArtworkSize = mediumArtworkSize,
                                    editorial = true,
                                    actions = playbackActions,
                                )
                            }
                        }

                        if (sortAvailable || isSearchOpen) {
                            item(key = "order_controls") {
                                Box(itemModifier.then(controlsModifier).padding(bottom = 4.dp)) {
                                    InlineSearchRow(
                                        isSearchOpen = isSearchOpen,
                                        query = effectiveQuery,
                                        onQueryChange = updateQuery,
                                        onClose = toggleSearch,
                                        onSearchToggle = null,
                                    ) {
                                        if (sortAvailable) {
                                            PlaylistOrderControls(
                                                text = orderText,
                                                sort = sort,
                                                sortDirection = sortDirection,
                                                reorderMode = false,
                                                canReorder = false,
                                                onSortChange = { sort = it },
                                                onSortDirectionChange = { sortDirection = it },
                                                onReorderModeChange = {},
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (displayedSongs.isEmpty() && effectiveQuery.isNotBlank()) {
                            item(key = "search_no_results") {
                                Box(
                                    modifier = itemModifier.padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.search_no_results),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(displayedSongs, key = {
                                index,
                                song,
                                ->
                                "${song.id}_$index"
                            }, contentType = { _, _ -> "song" }) { index, song ->
                                val playback by rememberItemPlayback(song.id, currentSongIdState, isPlayingState)
                                trackContainer(song) {
                                    GroupedListItem(
                                        index = index,
                                        count = displayedSongs.size,
                                        modifier = itemModifier.padding(horizontal = horizontalPadding),
                                        isSelected = isTrackSelected(song),
                                        isCurrent = playback.isCurrent,
                                        flatDivider = true,
                                        dividerStartIndent = 48.dp,
                                    ) {
                                        SongListItem(
                                            song = song,
                                            index = index,
                                            isCurrent = playback.isCurrent,
                                            isPlaying = playback.isPlaying,
                                            isDownloaded = song.id in downloadedSongIds,
                                            onClick = { onTrackClick(song, sortedSongs, sortedSongs.indexOfPlaylistOccurrence(song)) },
                                            onShowMenu = { onTrackMenuClick(song) },
                                            onArtistClick = onArtistClick,
                                            onLongClick = onTrackLongClick?.let { { it(song, displayedSongs) } },
                                            trailingContent = trackTrailingContent?.let { { it(song, index) } },
                                            showThumbnail = false,
                                            showAlbum = false,
                                            clickableMetadata = isDesktop,
                                            flatStyle = true,
                                        )
                                    }
                                }
                            }
                        }

                        if (paginationContent != null) {
                            item(key = "pagination") { paginationContent() }
                        }
                        if (otherVersions.isNotEmpty() && effectiveQuery.isBlank()) {
                            item(key = "other_versions_title") {
                                Box(itemModifier) {
                                    Text(
                                        text = text.otherVersions,
                                        style = MaterialTheme.typography.titleLargeEmphasized,
                                        modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 16.dp),
                                    )
                                }
                            }

                            item(key = "other_versions_list") {
                                Box(itemModifier) {
                                    val otherRowState = rememberLazyListState()
                                    val otherRowFling = rememberGalleryFlingBehavior()
                                    LazyRow(
                                        state = otherRowState,
                                        flingBehavior = otherRowFling.forLazyRow(),
                                        contentPadding = PaddingValues(horizontal = horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        modifier =
                                            if (isDesktop) {
                                                Modifier.fillMaxWidth().carouselScroll(otherRowState, otherRowFling)
                                            } else {
                                                Modifier.fillMaxWidth()
                                            },
                                    ) {
                                        items(otherVersions, key = { it.id }, contentType = { "album" }) { other ->
                                            OtherVersionItem(
                                                album = other,
                                                sourceAlbumId = album.id,
                                                onClick = { token ->
                                                    onAlbumArtworkClick?.invoke(other.id, token) ?: onAlbumClick(other.id)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            // Keep the search row at the top even when results do not fill the viewport.
                            Spacer(if (isSearchOpen) Modifier.fillParentMaxHeight() else Modifier.height(32.dp))
                        }
                    }
                    LazyListScrollbar(
                        state = activeListState,
                        modifier = Modifier.align(Alignment.CenterEnd).padding(listContentPadding),
                    )
                }
            }
        }

        if (unfold.active) {
            CollectionUnfoldOverlay(
                thumbnail = album.thumbnail,
                artworkRect = unfold.artworkRectLocal,
                progress = unfold.progress,
                surfaceColor = MaterialTheme.colorScheme.surface,
                modifier = unfold.overlayModifier,
            )
        }
    }
}
