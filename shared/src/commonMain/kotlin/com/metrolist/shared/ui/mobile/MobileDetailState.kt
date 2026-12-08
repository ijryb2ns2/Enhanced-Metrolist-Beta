package com.metrolist.shared.ui.mobile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.model.AlbumPage
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistPageResult
import com.metrolist.shared.model.HomeSection
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.resolveArtistSubscribed
import com.metrolist.shared.viewmodels.ArtistSubscriptionState
import com.metrolist.shared.viewmodels.BrowseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Short-TTL UI-thread session cache so recently visited albums, artists, and playlists open on frame 0. */
internal object MobileDetailPageCache {
    private const val CAPACITY = 24
    private val ttl = 5.minutes

    private class TimedEntry<T>(
        val value: T,
        val storedAt: TimeMark = TimeSource.Monotonic.markNow(),
    ) {
        fun isFresh(): Boolean = storedAt.elapsedNow() < ttl
    }

    private val albums = LinkedHashMap<String, TimedEntry<AlbumPage>>()
    private val artists = LinkedHashMap<String, TimedEntry<ArtistPageResult>>()
    private val playlists = LinkedHashMap<String, TimedEntry<Map<String, List<YTItem>>>>()

    private fun <T> getFresh(
        map: LinkedHashMap<String, TimedEntry<T>>,
        key: String,
    ): T? {
        val entry = map.remove(key) ?: return null
        if (!entry.isFresh()) return null
        map[key] = entry
        return entry.value
    }

    private fun <T> putLru(
        map: LinkedHashMap<String, TimedEntry<T>>,
        key: String,
        value: T,
    ) {
        map.remove(key)
        map[key] = TimedEntry(value)
        if (map.size > CAPACITY) map.remove(map.keys.first())
    }

    fun album(id: String): AlbumPage? = getFresh(albums, id)

    fun putAlbum(
        id: String,
        page: AlbumPage,
    ) {
        if (page.songs.isNotEmpty()) putLru(albums, id, page)
    }

    fun artist(id: String): ArtistPageResult? = getFresh(artists, id)

    fun putArtist(
        id: String,
        page: ArtistPageResult,
    ) {
        if (page.sections.isNotEmpty()) putLru(artists, id, page)
    }

    fun playlist(id: String): Map<String, List<YTItem>>? = getFresh(playlists, id.removePrefix("VL"))

    fun putPlaylist(
        id: String,
        sections: Map<String, List<YTItem>>,
    ) {
        if (sections.isNotEmpty()) putLru(playlists, id.removePrefix("VL"), sections)
    }

    fun invalidatePlaylist(id: String) {
        playlists.remove(id.removePrefix("VL"))
    }
}

internal class MobileRouteEntry(
    route: MobileRoute,
) {
    var route by mutableStateOf(route)
}

internal class MobileDetailStateStore(
    private val scope: CoroutineScope,
    private val repository: YouTubeRepository = GlobalYouTubeRepository.instance,
) {
    private val entries = mutableMapOf<MobileRouteEntry, MobileDetailState>()
    private val compositions = mutableMapOf<MobileRouteEntry, Int>()
    private var liveEntries = emptySet<MobileRouteEntry>()

    fun entry(key: MobileRouteEntry): MobileDetailState = entries.getOrPut(key) { MobileDetailState(scope, repository) }

    fun retain(keys: List<MobileRouteEntry>) {
        liveEntries = keys.toSet()
        discardAbandoned()
    }

    fun attach(key: MobileRouteEntry) {
        compositions[key] = (compositions[key] ?: 0) + 1
    }

    fun detach(key: MobileRouteEntry) {
        val remaining = (compositions[key] ?: 1) - 1
        if (remaining == 0) compositions.remove(key) else compositions[key] = remaining
        discardAbandoned()
    }

    private fun discardAbandoned() {
        entries.keys.filterNot { it in liveEntries || it in compositions }.forEach { entries.remove(it)?.close() }
    }

    fun close() {
        entries.values.forEach { it.close() }
        entries.clear()
        compositions.clear()
    }
}

internal class MobileDetailState(
    parentScope: CoroutineScope,
    private val repository: YouTubeRepository,
) {
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    val subscription = ArtistSubscriptionState()
    private var albumLoader: MobileDetailLoader<AlbumPage>? = null
    private var artistLoader: MobileDetailLoader<ArtistPageResult>? = null
    private var browseLoader: BrowseViewModel? = null

    fun album(id: String): MobileDetailLoader<AlbumPage> =
        albumLoader ?: MobileDetailLoader(
            scope = scope,
            initialPage = MobileDetailPageCache.album(id),
        ) {
            repository.getAlbumPages(id).onEach { loaded ->
                MobileDetailPageCache.putAlbum(id, loaded)
            }
        }.also { albumLoader = it }

    fun artist(
        id: String,
        database: MusicDatabase,
    ): MobileDetailLoader<ArtistPageResult> =
        artistLoader ?: MobileDetailLoader(
            scope = scope,
            initialPage = MobileDetailPageCache.artist(id),
        ) {
            flow {
                val revision = subscription.revision
                val page = repository.getArtist(id)
                check(page.sections.isNotEmpty()) { "Artist load failed" }
                MobileDetailPageCache.putArtist(id, page)
                emit(page)
                val subscribed =
                    database.resolveArtistSubscribed(
                        repository,
                        id,
                        (page.sections["header"]?.firstOrNull() as? ArtistItem)?.isSubscribed == true,
                    )
                subscription.applyBrowse(subscribed, revision)
            }
        }.also { artistLoader = it }

    fun browse(destination: MobileBrowseDestination): BrowseViewModel =
        browseLoader ?: BrowseViewModel(
            destination.id,
            destination.params,
            destination.title,
            scope,
            repository,
            artistId = destination.artistId,
        ).also { browseLoader = it }

    fun shelf(section: HomeSection): BrowseViewModel =
        browseLoader ?: BrowseViewModel(
            section.browseId,
            section.params,
            section.title,
            scope,
            repository,
            initialSection = section,
        ).also { browseLoader = it }

    fun close() = scope.cancel()
}

internal class MobileDetailLoader<T>(
    private val scope: CoroutineScope,
    initialPage: T? = null,
    private val fetch: () -> Flow<T>,
) {
    var page by mutableStateOf<T?>(initialPage)
        private set
    var isLoading by mutableStateOf(initialPage == null)
        private set
    var failed by mutableStateOf(false)
        private set
    private var job: Job? = null
    private var generation = 0L

    init {
        load()
    }

    fun load() {
        val requestGeneration = ++generation
        job?.cancel()
        isLoading = page == null
        failed = false
        job =
            scope.launch {
                try {
                    fetch().collect { loaded ->
                        if (generation == requestGeneration) {
                            page = loaded
                            isLoading = false
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    if (generation == requestGeneration) failed = true
                } finally {
                    if (generation == requestGeneration) isLoading = false
                }
            }
    }
}
