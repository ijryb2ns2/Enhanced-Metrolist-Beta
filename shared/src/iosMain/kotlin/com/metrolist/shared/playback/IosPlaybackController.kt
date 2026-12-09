package com.metrolist.shared.playback

import androidx.compose.runtime.snapshotFlow
import com.metrolist.innertubex.bodyAsJsonObjectLimited
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.api.musicvideo.CounterpartPositionMap
import com.metrolist.shared.api.musicvideo.MusicTrackResult
import com.metrolist.shared.api.musicvideo.MusicVideoResolver
import com.metrolist.shared.api.musicvideo.MusicVideoResult
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.Event
import com.metrolist.shared.db.entities.RelatedSongMap
import com.metrolist.shared.db.upsertHistorySong
import com.metrolist.shared.db.withDatabaseTransaction
import com.metrolist.shared.deviceconnect.DcLocalPlaybackState
import com.metrolist.shared.deviceconnect.DcPlaybackAction
import com.metrolist.shared.deviceconnect.DcPlaybackCommand
import com.metrolist.shared.deviceconnect.DcPlaybackSnapshot
import com.metrolist.shared.deviceconnect.DcRepeatMode
import com.metrolist.shared.deviceconnect.DcScrobbleSession
import com.metrolist.shared.deviceconnect.DeviceConnectPlaybackPort
import com.metrolist.shared.deviceconnect.DeviceConnectRemote
import com.metrolist.shared.deviceconnect.forDeviceConnect
import com.metrolist.shared.deviceconnect.sameDcQueue
import com.metrolist.shared.listentogether.ListenTogetherManager
import com.metrolist.shared.listentogether.listenTogetherControls
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_OMV
import com.metrolist.shared.model.RadioQueueChip
import com.metrolist.shared.model.RadioQueuePage
import com.metrolist.shared.model.RadioRecommendationHistory
import com.metrolist.shared.model.RepeatMode
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.buildRadioQueueRecommendations
import com.metrolist.shared.model.canSwitchToMusicVideo
import com.metrolist.shared.model.isLive
import com.metrolist.shared.model.isNonMusicalVideo
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.model.selectRadioQueueChip
import com.metrolist.shared.playback.QUEUE_SOURCE_AUTO_MIX
import com.metrolist.shared.playback.sponsorblock.SponsorBlockClient
import com.metrolist.shared.playback.sponsorblock.canSkipMusicOfftopicSegments
import com.metrolist.shared.playback.sponsorblock.observeSponsorBlockSkipping
import com.metrolist.shared.scrobble.ScrobbleManager
import com.metrolist.shared.settings.ResumeOnOpenMode
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.PodcastLibrary
import com.metrolist.shared.state.PodcastPlaybackProgress
import com.metrolist.shared.storage.IosAudioDownloadManager
import com.metrolist.shared.storage.IosPlaybackCapture
import com.metrolist.shared.ui.mobile.HeroPreviewAudioStream
import com.metrolist.shared.ui.mobile.HeroPreviewStream
import com.metrolist.shared.ui.playback.PlaybackController
import com.metrolist.shared.ui.playback.PlaybackError
import com.metrolist.shared.ui.playback.PlaybackUiState
import com.metrolist.shared.ui.playback.isQualifiedLocalPlay
import com.metrolist.shared.utils.Logger
import com.metrolist.shared.utils.normalizePlaybackTempo
import com.metrolist.shared.youtube.extraction.models.toContentHints
import com.metrolist.shared.youtube.playback.PlaybackEventKind
import com.metrolist.shared.youtube.playback.PlaybackEventLog
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import com.metrolist.shared.youtube.playback.PlaybackResource
import com.metrolist.shared.youtube.playback.StreamResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillTerminateNotification
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import platform.UIKit.UIDevice
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val RELATED_SONGS_LIMIT = 20
private const val SUGGESTION_PREPARE_LEAD_MS = 10_000L

private class PromotedSuggestion(
    val playbackInstanceId: Long,
    val queueIdentity: Any?,
    val entryKey: Long,
    val song: SongItem,
) {
    var restoreToSuggestions: Boolean = true
}

// AVFoundation plays Opus-in-MP4 only from iOS 17; iOS 16 decodes the remuxed asset as silence.
private val iosOpusRemuxSupported: Boolean =
    (
        UIDevice.currentDevice.systemVersion
            .substringBefore('.')
            .toIntOrNull() ?: 0
    ) >= 17

private const val MUSIC_VIDEO_PREWARM_TTL_MS = 25L * 60L * 1000L

internal class IosPlaybackController(
    private val player: MusicPlayer,
    private val resolver: StreamResolver,
    private val database: MusicDatabase,
    private val scope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val audioStorage: IosAudioDownloadManager? = null,
    private val persistenceDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val musicVideoResolver: MusicVideoResolver = MusicVideoResolver(),
    private val videoSongLookup: (suspend (String) -> SongItem?)? = null,
    private val videoPlaybackDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val repository: () -> YouTubeRepository = { GlobalYouTubeRepository.instance },
) : PlaybackController {
    override val supportsVideoPlayback = true
    override val supportsCasting = false
    override val autoMixPreviewProgress: StateFlow<Float?> get() = player.autoMixPreviewProgress
    override val isAutoMixTransitioning: StateFlow<Boolean> get() = player.autoMixTransitioning
    override val autoMixWindow: StateFlow<AutoMixWindow?> get() = player.autoMixWindow
    override val autoMixIncomingClock: StateFlow<AutoMixIncomingClock?> get() = player.autoMixIncomingClock
    private val _autoMixPreviewLoading = MutableStateFlow(false)
    override val autoMixPreviewLoading: StateFlow<Boolean> get() = _autoMixPreviewLoading
    private val _videoModeError = MutableStateFlow<String?>(null)
    override val videoModeError: StateFlow<String?> get() = _videoModeError
    private var autoMixPreviewJob: Job? = null
    private var autoMixPreviewGeneration = 0L

    private fun transitionLeadMs(): Long {
        val crossfadeMs = if (Settings.shared.crossfadeEnabled) (Settings.shared.crossfadeDuration * 1000f).toLong() else 0L
        val autoMixMs = if (Settings.shared.autoMixEnabled) 35_000L else 0L
        return maxOf(crossfadeMs, autoMixMs) + SUGGESTION_PREPARE_LEAD_MS
    }

    override fun previewAutoMixTransition(config: AutoMixTransitionConfig) {
        autoMixPreviewJob?.cancel()
        val previewGen = ++autoMixPreviewGeneration
        autoMixPreviewJob =
            scope.launch {
                val outgoingSong = player.currentSong.value ?: return@launch
                val outgoingIndex = player.currentMediaItemIndex.value
                val queue = player.songQueue.value
                val nextIndex = outgoingIndex + 1
                var nextSong =
                    queue.getOrNull(nextIndex)
                        ?: if (repeatMode.value == RepeatMode.ALL && queue.size > 1) queue.firstOrNull() else null
                var targetQueueIndex = if (nextIndex <= queue.lastIndex) nextIndex else 0

                if (nextSong == null) {
                    val suggested = suggestedTracks.value.firstOrNull() ?: return@launch
                    val playbackInstanceId = player.playbackInstance.value?.first ?: return@launch
                    suggestedTracks.value = suggestedTracks.value.filterNot { it.id == suggested.id }
                    targetQueueIndex = outgoingIndex + 1
                    editQueue {
                        addToQueue(listOf(suggested), false)
                        val promotedQueue = snapshot()
                        promotedSuggestion =
                            promotedQueue.displayedEntryKeys?.getOrNull(targetQueueIndex)?.let { key ->
                                PromotedSuggestion(playbackInstanceId, promotedQueue.undoIdentity, key, suggested)
                            }
                    }
                    nextSong = suggested
                }

                if (nextSong.id == outgoingSong.id) return@launch

                _autoMixPreviewLoading.value = true
                try {
                    if (!player.isPreparedPlaybackReady(nextSong.id)) {
                        val resource = resolveAudioResource(nextSong)
                        currentCoroutineContext().ensureActive()
                        if (previewGen != autoMixPreviewGeneration || player.currentSong.value?.id != outgoingSong.id) {
                            return@launch
                        }
                        player.prepareNext(nextSong, resource, targetQueueIndex)
                        var waitedMs = 0L
                        while (!player.isPreparedPlaybackReady(nextSong.id) && waitedMs < 6_000L) {
                            delay(50L)
                            waitedMs += 50L
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (previewGen == autoMixPreviewGeneration &&
                        player.currentSong.value?.id == outgoingSong.id &&
                        player.isPreparedPlaybackReady(nextSong.id)
                    ) {
                        player.startAutoMixPreview(config)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                } finally {
                    if (previewGen == autoMixPreviewGeneration) {
                        _autoMixPreviewLoading.value = false
                    }
                }
            }
    }

    override fun stopAutoMixPreview() {
        autoMixPreviewGeneration++
        autoMixPreviewJob?.cancel()
        autoMixPreviewJob = null
        _autoMixPreviewLoading.value = false
        player.stopAutoMixPreview()
    }

    override val canSkipNext: Boolean
        get() = !guestLocked && state.value.canSkipNext(allowSuggestions = !isFiniteQueue || canAutoLoadMore)
    override val canSkipPrevious: Boolean
        get() = !guestLocked && state.value.canSkipPrevious

    private var listenTogether: ListenTogetherManager? = null
    private val wrappedSharedPlayback = MutableStateFlow(false)
    override val wrappedSoundtrackAllowed = wrappedSharedPlayback.map { !it }
    override val playbackCommandGeneration: Long get() = player.playbackCommands.value
    override val playbackCommands = player.playbackCommands
    internal val guestLocked: Boolean get() = listenTogether?.isGuestPlaybackLocked == true
    private val inListenTogether: Boolean get() = listenTogether?.isInRoom?.value == true

    internal fun bindListenTogether(manager: ListenTogetherManager) {
        listenTogether = manager
        player.isListenTogetherGuest = { manager.isGuestPlaybackLocked }
        player.isListenTogetherActive = { manager.isInRoom.value }
        scope.launch {
            combine(manager.isInRoom, manager.roomRequestPending, manager.persistedRoomSession) { active, pending, persisted ->
                active || pending || persisted
            }.collect { wrappedSharedPlayback.value = it }
        }
        scope.launch {
            combine(manager.role, manager.isInRoom) { _, active -> active }.collect { active ->
                if (active) {
                    preResolveJob?.cancel()
                    preResolveKey = null
                    player.cancelCrossfadeTransition()
                    revokePromotedSuggestion()
                    sleepTimerController.cancel()
                } else if (pendingPlayback.value == null && player.loadError.value == null) {
                    playbackError.value = null
                }
                player.updateRemotePlaybackLock()
                player.updateRemoteSkipAvailability(!guestLocked && canSkipNext, !guestLocked && canSkipPrevious)
            }
        }
        scope.launch {
            combine(manager.role, manager.isInRoom, snapshotFlow { Settings.shared.listenTogetherEnabled }) { role, active, enabled ->
                listenTogetherControls(enabled, role, active).playbackLocked
            }.distinctUntilChanged().collect { locked ->
                if (locked && (isVideoModeActive.value || isVideoResolving.value || videoModeJob?.isActive == true)) {
                    videoModeRequestId++
                    videoModeJob?.cancel()
                    clearVideoMode(preservePrewarm = false, restoreAudio = true)
                }
            }
        }
    }

    private val scrobbleManager = ScrobbleManager(scope)
    private val podcastProgress =
        PodcastPlaybackProgress(
            CoroutineScope(scope.coroutineContext + persistenceDispatcher),
            save = { song, position, duration, metadata ->
                PodcastLibrary.updatePlaybackPosition(database, song, position, duration, metadata)
            },
            onError = { Logger.e("IosPlaybackController", "Failed to persist podcast progress", it) },
        )

    private val persistenceJson =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val checkpointPersistence =
        QueueCheckpointPersistence(
            writeQueue = { Settings.shared.persistentPlaybackState = it },
            writePosition = { Settings.shared.persistentPlaybackPosition = it },
        )

    private data class CheckpointWrite(
        val state: QueuePlaybackState?,
        val completion: CompletableDeferred<Unit>,
    )

    private val checkpointRequests = Channel<CheckpointWrite>(Channel.UNLIMITED)
    private val checkpointWriter =
        scope.launch(persistenceDispatcher) {
            suspend fun persistBatch(first: CheckpointWrite) {
                var latest = first
                val completions = mutableListOf(first.completion)
                while (true) {
                    val next = checkpointRequests.tryReceive().getOrNull() ?: break
                    latest = next
                    completions += next.completion
                }
                try {
                    checkpointPersistence.persist(latest.state)
                    completions.forEach { it.complete(Unit) }
                } catch (error: Exception) {
                    completions.forEach { it.completeExceptionally(error) }
                    logIosPlaybackError("Playback checkpoint failed", error)
                    Logger.w("IosPlaybackController", "Playback checkpoint failed type=${error::class.simpleName}")
                }
            }
            try {
                for (write in checkpointRequests) persistBatch(write)
            } finally {
                checkpointRequests.close()
                withContext(NonCancellable) {
                    checkpointRequests.tryReceive().getOrNull()?.let { persistBatch(it) }
                }
            }
        }

    private fun submitCheckpoint(state: QueuePlaybackState?): CompletableDeferred<Unit> {
        val completion = CompletableDeferred<Unit>()
        if (checkpointRequests.trySend(CheckpointWrite(state, completion)).isFailure) completion.cancel()
        return completion
    }

    private data class PendingPlayback(
        val generation: Long,
        val song: SongItem,
        val queueSnapshot: MusicQueueSnapshot,
        val startPositionMs: Long,
        val isLoading: Boolean = true,
        val startPlaying: Boolean = true,
    ) {
        val queue: List<SongItem>
            get() = queueSnapshot.displayedItems
        val index: Int
            get() = queueSnapshot.currentIndex
    }

    private val baseState =
        combine(
            player.currentSong,
            player.isPlaying,
            player.currentPosition,
            player.duration,
            player.songQueue,
        ) { song, isPlaying, position, duration, queue ->
            PlaybackUiState(song, isPlaying, position, duration, queue)
        }.combine(player.bufferedPosition) { state, buffered ->
            state.copy(bufferedPositionMs = buffered)
        }.combine(player.currentPlaybackResource) { state, resource ->
            val tapAvailable = canUseIosAudioProcessingTap(resource, resource?.url.orEmpty())
            state.copy(
                isAudioProcessingAvailable = tapAvailable,
                isVocalControlAvailable = tapAvailable,
                playbackResource = resource,
            )
        }.combine(player.playbackSpeed) { state, speed ->
            state.copy(playbackSpeed = speed)
        }.combine(player.playbackPitch) { state, pitch ->
            state.copy(playbackPitch = pitch)
        }.combine(player.isPitchProcessingAvailable) { state, available ->
            state.copy(isPitchProcessingAvailable = available)
        }.combine(player.vocalLevel) { state, vocal ->
            state.copy(vocalLevel = vocal)
        }.combine(player.isWaitingToPlay) { state, waiting ->
            state.copy(isLoading = waiting && state.isPlaying)
        }
    private val pendingPlayback = MutableStateFlow<PendingPlayback?>(null)
    private val activeSong: SongItem?
        get() = pendingPlayback.value?.song ?: player.currentSong.value
    private val activeQueue: List<SongItem>
        get() = pendingPlayback.value?.queue ?: player.songQueue.value
    private val activeIndex: Int
        get() = pendingPlayback.value?.index ?: player.currentMediaItemIndex.value
    private val failureSkipBudget = PlaybackFailureSkipBudget()
    private val playbackError = MutableStateFlow<PlaybackError?>(null)
    private val canApplyListenTogetherPlayback: Boolean
        get() {
            if (!guestLocked) return true
            val roomTrackId =
                listenTogether
                    ?.roomState
                    ?.value
                    ?.currentTrack
                    ?.id ?: return false
            val pending = pendingPlayback.value
            if (pending != null) return pending.isLoading && pending.song.id == roomTrackId
            return player.currentSong.value?.id == roomTrackId &&
                player.currentPlaybackResource.value?.videoId == roomTrackId &&
                playbackError.value == null && player.loadError.value == null
        }
    private val isShuffled = MutableStateFlow(player.isShuffleEnabled)
    private val repeatMode = MutableStateFlow(RepeatMode.OFF)
    private val externalControllerPlayback = MutableStateFlow<DcLocalPlaybackState?>(null)
    override val playbackVolume: StateFlow<Float> =
        combine(player.volume, externalControllerPlayback) { localVolume, remote -> remote?.volume ?: localVolume }
            .stateIn(scope, SharingStarted.Eagerly, player.volume.value)
    private var deviceConnectRemote: DeviceConnectRemote? = null
    private var deviceConnectRecommendationsLocked = false
    private var deviceConnectApplyGeneration = 0L
    private var appliedDeviceConnectSessionId: String? = null
    private var appliedDeviceConnectTrackRevision: Long? = null

    @Volatile private var explicitDeviceConnectRadioRequestGeneration = 0L
    private var appliedExplicitDeviceConnectRadioRequestGeneration = 0L
    private val queueTitle = MutableStateFlow<String?>(null)
    private val queueChips = MutableStateFlow<List<RadioQueueChip>>(emptyList())
    private val isQueueLoading = MutableStateFlow(false)
    private val suggestedTracks = MutableStateFlow<List<SongItem>>(emptyList())
    private val videoPlaybackResource = MutableStateFlow<PlaybackResource?>(null)
    private val videoPositionMap = MutableStateFlow<CounterpartPositionMap?>(null)
    private val isVideoModeActive = MutableStateFlow(false)
    private val isUsingVideoAudioTrack = MutableStateFlow(false)
    private val isVideoResolving = MutableStateFlow(false)
    private var videoModeJob: Job? = null
    private var videoAudioRestoreJob: Job? = null
    private var videoModeRequestId = 0L
    private var videoModeSongId: String? = null
    private val failedVideoResourceIds = mutableSetOf<String>()
    private val videoFallbackCandidates = ArrayDeque<PlaybackResource>()
    private var videoFallbackSongId: String? = null
    private var deferredVideoModeSongId: String? = null
    private var videoSurfacePlayer: IosMusicVideoSurfacePlayer? = null
    private var videoSurfaceUrl: String? = null
    private var videoSurfaceHeaders: Map<String, String>? = null

    private data class OriginalAudioBackup(
        val songId: String,
        val resource: PlaybackResource,
        val positionMap: CounterpartPositionMap?,
    )

    private var originalAudioBackup: OriginalAudioBackup? = null

    private data class PrewarmedMusicVideo(
        val songId: String,
        val candidates: List<PlaybackResource>,
        val positionMap: CounterpartPositionMap?,
        val createdAtMs: Long,
    )

    private var prewarmedVideo: PrewarmedMusicVideo? = null
    private var videoPrewarmJob: Job? = null
    private var videoPrewarmSongId: String? = null
    private var videoPrewarmDeferred: CompletableDeferred<PrewarmedMusicVideo?>? = null

    private val coreState =
        combine(baseState, player.currentMediaItemIndex, pendingPlayback, playbackError) { base, index, pending, error ->
            base.copy(
                currentSong = pending?.song ?: base.currentSong,
                isPlaying = base.isPlaying && pending == null,
                positionMs = pending?.startPositionMs ?: base.positionMs,
                bufferedPositionMs = if (pending != null) 0L else base.bufferedPositionMs,
                durationMs = if (pending != null) (pending.song.duration?.times(1000L) ?: 0L) else base.durationMs,
                queue = pending?.queue ?: base.queue,
                currentQueueIndex = pending?.index ?: index,
                isLoading = pending?.isLoading == true || (pending == null && base.isLoading),
                error = error,
            )
        }

    private val extendedState =
        combine(coreState, queueTitle, queueChips, isQueueLoading, suggestedTracks) { base, title, chips, loading, suggested ->
            base.copy(queueTitle = title, queueChips = chips, isQueueLoading = loading, suggestedTracks = suggested)
        }.combine(videoPlaybackResource) { state, resource -> state.copy(videoPlaybackResource = resource) }
            .combine(videoPositionMap) { state, positionMap -> state.copy(videoPositionMap = positionMap) }
            .combine(isVideoModeActive) { state, active -> state.copy(isVideoModeActive = active) }
            .combine(isUsingVideoAudioTrack) { state, usingVideoAudio ->
                state.copy(retimeLyricsOnVideoMode = usingVideoAudio)
            }.combine(isVideoResolving) { state, resolving -> state.copy(isVideoResolving = resolving) }

    private val sleepTimerPlayer =
        object : SleepTimerPlayer {
            override val isAvailable: Boolean
                get() = player.currentSong.value != null
            override val currentPositionMs: Long
                get() = player.currentPositionMs()
            override val durationMs: Long
                get() = player.duration.value
            override val playbackProgress = player.sleepTimerProgress
            override var pauseAtEndOfMediaItems: Boolean = false

            override fun pause() {
                player.pause()
            }

            override fun cancelCrossfadeTransition() {
                preResolveJob?.cancel()
                preResolveKey = null
                player.cancelCrossfadeTransition()
                revokePromotedSuggestion()
            }

            override fun setSleepTimerGain(gain: Float) {
                player.setSleepTimerGain(gain)
            }
        }

    private val sleepTimerController = SleepTimerController(scope, sleepTimerPlayer)

    override val state: StateFlow<PlaybackUiState> =
        combine(
            extendedState,
            isShuffled,
            repeatMode,
            sleepTimerController.state,
            externalControllerPlayback,
        ) { base, shuffled, repeat, sleepState, controllerPlayback ->
            val localState =
                base.copy(
                    isShuffled = shuffled,
                    repeatMode = repeat,
                    sleepTimerState = sleepState,
                )
            controllerPlayback?.let { remote ->
                val remoteSong = remote.queue.displayedItems.getOrNull(remote.queue.currentIndex)
                localState.copy(
                    currentSong = remoteSong,
                    isPlaying = remote.playing,
                    positionMs = remote.positionMs,
                    durationMs = remote.durationMs,
                    queue = remote.queue.displayedItems,
                    currentQueueIndex = remote.queue.currentIndex,
                    isShuffled = remote.queue.isShuffled,
                    repeatMode = remote.repeatMode.toIosRepeatMode(),
                    isLoading = remoteSong != null && !remote.ready,
                    error = null,
                    queueTitle = remote.title,
                    suggestedTracks = emptyList(),
                    playbackSpeed = remote.speed,
                    playbackPitch = remote.pitch ?: localState.playbackPitch,
                    playbackResource = null,
                    videoPlaybackResource = null,
                    isVideoModeActive = false,
                    isVideoResolving = false,
                )
            } ?: localState
        }.stateIn(scope, SharingStarted.Eagerly, PlaybackUiState())

    private var resolveJob: Job? = null
    private val audioRecovery = IosAudioRecovery()

    override fun currentPositionMs(): Long =
        externalControllerPlayback.value?.positionMs ?: pendingPlayback.value?.startPositionMs ?: player.currentPositionMs()

    internal fun bindDeviceConnect(remote: DeviceConnectRemote): DeviceConnectPlaybackPort {
        deviceConnectPlaybackPort.revive()
        deviceConnectRemote = remote
        return deviceConnectPlaybackPort
    }

    internal fun unbindDeviceConnect(remote: DeviceConnectRemote) {
        if (deviceConnectRemote !== remote) return
        val wasFollowing = remote.isFollowing
        deviceConnectApplyGeneration++
        deviceConnectPlaybackPort.release()
        deviceConnectRemote = null
        externalControllerPlayback.value = null
        deviceConnectRecommendationsLocked = false
        if (wasFollowing) player.pause()
        player.setAudioOutputEnabled(true)
        player.setExternalReportingEnabled(true)
        scrobbleManager.setReportingEnabled(true, player.currentSong.value, player.isPlaying.value)
    }

    private fun currentDeviceConnectQueue(): MusicQueueSnapshot =
        (externalControllerPlayback.value?.queue ?: pendingPlayback.value?.queueSnapshot ?: player.queueSnapshot()).forDeviceConnect()

    private fun interceptDeviceConnect(
        command: DcPlaybackCommand,
        expectedQueue: MusicQueueSnapshot = currentDeviceConnectQueue(),
    ): Boolean = deviceConnectRemote?.intercept(command, expectedQueue = expectedQueue) == true

    private val deviceConnectPlaybackPort =
        object : DeviceConnectPlaybackPort {
            @Volatile private var released = false

            fun release() {
                released = true
            }

            fun revive() {
                released = false
            }

            override fun onExplicitRadioRequest() {
                explicitDeviceConnectRadioRequestGeneration++
            }

            override val canStartDefaultPlayback: Boolean
                get() = !inListenTogether && !guestLocked

            override suspend fun snapshot(): DcLocalPlaybackState =
                withContext(Dispatchers.Main) {
                    check(!released)
                    externalControllerPlayback.value?.let { return@withContext it.copy(positionMs = it.positionMs.coerceAtLeast(0L)) }
                    val pending = pendingPlayback.value
                    val song = pending?.song ?: player.currentSong.value
                    val queue = pending?.queueSnapshot ?: player.queueSnapshot()
                    DcLocalPlaybackState(
                        queue = queue.forDeviceConnect(),
                        title = queueTitle.value,
                        repeatMode = repeatMode.value.toDeviceConnectRepeatMode(),
                        playing = pending?.startPlaying ?: player.wantsPlayback,
                        positionMs = (pending?.startPositionMs ?: player.currentPositionMs()).coerceAtLeast(0L),
                        durationMs =
                            pending?.song?.duration?.times(1_000L)
                                ?: player.duration.value,
                        speed = player.playbackSpeed(),
                        pitch = player.playbackPitch.value,
                        ready =
                            song != null && pending == null && player.currentPlaybackResource.value != null &&
                                player.loadError.value == null && player.currentSong.value?.id == song.id,
                        finite = isFiniteQueue,
                        scrobbleSession = scrobbleManager.session(),
                        volume = player.volume.value,
                        explicitRadioQueue = radioExplicitFeed,
                        recommendationsLocked = deviceConnectRecommendationsLocked,
                    )
                }

            override suspend fun apply(
                snapshot: DcPlaybackSnapshot,
                positionMs: Long,
                shouldCommit: () -> Boolean,
            ) = withContext(Dispatchers.Main) {
                if (released || !shouldCommit() || guestLocked) return@withContext
                val desired = snapshot.playback
                val desiredQueue = desired.queue
                val song = desiredQueue.displayedItems.getOrNull(desiredQueue.currentIndex)
                if (song != null && (song.isLocal || song.id.startsWith("local_"))) {
                    throw IllegalStateException("Device Connect cannot play a local-only iOS track")
                }
                val previousQueue = player.queueSnapshot()
                val queueChanged = !sameDcQueue(previousQueue.forDeviceConnect(), desiredQueue)
                val currentIndexChanged = previousQueue.currentIndex != desiredQueue.currentIndex
                val currentResourceId = player.currentPlaybackResource.value?.let { it.musicVideoId ?: it.videoId }
                val trackChanged =
                    song == null || currentResourceId == null || currentResourceId != song.id ||
                        player.currentSong.value?.id != song.id ||
                        (
                            appliedDeviceConnectSessionId == snapshot.sessionId &&
                                appliedDeviceConnectTrackRevision != snapshot.trackRevision
                        ) ||
                        (appliedDeviceConnectSessionId == null && !queueChanged && currentIndexChanged)
                val explicitRadioRequestGeneration = explicitDeviceConnectRadioRequestGeneration
                val wasExplicitRadioRequest =
                    explicitRadioRequestGeneration != appliedExplicitDeviceConnectRadioRequestGeneration
                val seedId = desiredQueue.originalItems.firstOrNull()?.id
                val resetRadioState =
                    appliedDeviceConnectSessionId != snapshot.sessionId ||
                        desired.finite != isFiniteQueue || seedId != currentRadioSeedId ||
                        desired.explicitRadioQueue != radioExplicitFeed ||
                        desired.recommendationsLocked != deviceConnectRecommendationsLocked || wasExplicitRadioRequest
                val startedAt = TimeSource.Monotonic.markNow()

                fun targetPosition(): Long {
                    val elapsed =
                        if (desired.playing) {
                            (startedAt.elapsedNow().inWholeMilliseconds * desired.speed).toLong().coerceAtLeast(0L)
                        } else {
                            0L
                        }
                    val target = (positionMs + elapsed).coerceAtLeast(0L)
                    return desired.durationMs.takeIf { it > 0L }?.let(target::coerceAtMost) ?: target
                }

                deviceConnectApplyGeneration++
                val applyGeneration = deviceConnectApplyGeneration
                externalControllerPlayback.value = null
                if (resetRadioState) {
                    radioJob?.cancel()
                    radioJob = null
                    radioContinuation = null
                    currentRadioPlaylistId = null
                    currentRadioParams = null
                    deferredRadioBootstrap = false
                    queueChips.value = emptyList()
                    suggestedTracks.value = emptyList()
                    isQueueLoading.value = false
                    currentRadioSeedId = seedId
                }
                deviceConnectRecommendationsLocked = desired.recommendationsLocked
                radioExplicitFeed = desired.explicitRadioQueue
                isFiniteQueue = desired.finite
                isShuffled.value = desiredQueue.isShuffled
                repeatMode.value = desired.repeatMode.toIosRepeatMode()
                queueTitle.value = desired.title
                if (trackChanged || queueChanged || resetRadioState) {
                    preResolveJob?.cancel()
                    preResolveKey = null
                    player.cancelCrossfadeTransition()
                    promotedSuggestion = null
                }
                Settings.shared.playbackSpeed = desired.speed
                player.setPlaybackSpeed(desired.speed)
                desired.pitch?.let {
                    Settings.shared.playbackPitch = it
                    player.setPlaybackPitch(it)
                }

                if (song == null) {
                    ++requestGeneration
                    resolveJob?.cancel()
                    pendingPlayback.value = null
                    player.restoreQueue(desiredQueue)
                    player.stop()
                    queueTitle.value = null
                    savePlaybackState()
                    appliedDeviceConnectSessionId = snapshot.sessionId
                    appliedDeviceConnectTrackRevision = snapshot.trackRevision
                    return@withContext
                }

                if (trackChanged) {
                    val requested =
                        requestPlayback(
                            requestedSong = song,
                            queue = desiredQueue.displayedItems,
                            index = desiredQueue.currentIndex,
                            startPositionMs = positionMs,
                            startPlaying = desired.playing,
                            preserveShuffle = false,
                            queueSnapshotOverride = desiredQueue,
                        ) ?: throw IllegalStateException("Device Connect queue has no playable current track")
                    val requestGeneration = requestGeneration
                    val job = resolveJob
                    job?.join()
                    if (released || applyGeneration != deviceConnectApplyGeneration || !shouldCommit()) return@withContext
                    if (requestGeneration != this@IosPlaybackController.requestGeneration ||
                        pendingPlayback.value != null || player.loadError.value != null ||
                        player.currentSong.value?.id != requested.id || player.currentPlaybackResource.value == null
                    ) {
                        throw IllegalStateException("iOS could not load the Device Connect track")
                    }
                    player.restoreQueue(desiredQueue)
                } else if (queueChanged || currentIndexChanged) {
                    player.restoreQueue(desiredQueue)
                }

                if (released || applyGeneration != deviceConnectApplyGeneration || !shouldCommit()) return@withContext
                val target = targetPosition()
                if (kotlin.math.abs(player.currentPositionMs() - target) > 150L) player.seekTo(target)
                if (desired.playing) player.resume() else player.pause()
                appliedDeviceConnectSessionId = snapshot.sessionId
                appliedDeviceConnectTrackRevision = snapshot.trackRevision
                player.setExternalReportingEnabled(true)
                scrobbleManager.setReportingEnabled(
                    enabled = true,
                    song = song,
                    playing = desired.playing,
                    session = desired.scrobbleSession,
                )
                if (
                    resetRadioState && !desired.finite && !desired.recommendationsLocked &&
                    (wasExplicitRadioRequest || desired.explicitRadioQueue || song.startsRadio)
                ) {
                    bootstrapRecommendations(song.id)
                    radioExplicitFeed = desired.explicitRadioQueue
                }
                appliedExplicitDeviceConnectRadioRequestGeneration = explicitRadioRequestGeneration
                savePlaybackState()
            }

            override suspend fun setControllerPlayback(
                playback: DcLocalPlaybackState?,
                provisional: Boolean,
            ) = withContext(Dispatchers.Main) {
                if (released) return@withContext
                val previous = externalControllerPlayback.value
                if (playback != null) {
                    if (deviceConnectRemote?.isFollowing == true) player.pause()
                    if (previous == null) {
                        takeListeningRecord(listeningSession)?.let(::recordListeningPlay)
                        takeListeningRecord(crossfadeOutgoingListeningSession)?.let(::recordListeningPlay)
                        listeningSession = null
                        crossfadeOutgoingListeningSession = null
                        crossfadeScrobbleSnapshot = null
                        preResolveJob?.cancel()
                        preResolveKey = null
                        player.cancelCrossfadeTransition()
                    }
                    val song = playback.queue.displayedItems.getOrNull(playback.queue.currentIndex)
                    deviceConnectRecommendationsLocked = playback.recommendationsLocked
                    isShuffled.value = playback.queue.isShuffled
                    repeatMode.value = playback.repeatMode.toIosRepeatMode()
                    queueTitle.value = playback.title
                    externalControllerPlayback.value = playback
                    scrobbleManager.setReportingEnabled(false, song, playback.playing, playback.scrobbleSession)
                } else {
                    externalControllerPlayback.value = null
                    deviceConnectRecommendationsLocked = false
                    if (previous != null) {
                        repeatMode.value = RepeatMode.OFF
                        queueTitle.value = null
                    }
                }
            }

            override suspend fun setPlaying(playing: Boolean) =
                withContext(Dispatchers.Main) {
                    if (released) return@withContext
                    if (playing) player.resume() else player.pause()
                }

            override suspend fun seekTo(positionMs: Long) =
                withContext(Dispatchers.Main) {
                    if (!released) player.seekTo(positionMs.coerceAtLeast(0L))
                }

            override suspend fun setSpeed(speed: Float) =
                withContext(Dispatchers.Main) {
                    if (!released) {
                        Settings.shared.playbackSpeed = speed
                        player.setPlaybackSpeed(speed)
                    }
                }

            override suspend fun setVolume(volume: Float) =
                withContext(Dispatchers.Main) {
                    if (!released) {
                        Settings.shared.volume = volume.coerceIn(0f, 1f)
                        player.setVolume((Settings.shared.volume * 100f).toInt())
                    }
                }

            override suspend fun setAudioOutputEnabled(enabled: Boolean) =
                withContext(Dispatchers.Main) {
                    if (!released) player.setAudioOutputEnabled(enabled)
                }

            override suspend fun extendQueue(shouldCommit: () -> Boolean): DcLocalPlaybackState? =
                withContext(Dispatchers.Main) {
                    if (released || !shouldCommit() || externalControllerPlayback.value != null || isFiniteQueue ||
                        deviceConnectRecommendationsLocked
                    ) {
                        return@withContext null
                    }
                    radioJob?.join()
                    if (released || !shouldCommit()) return@withContext null
                    val additions = suggestedTracks.value
                    if (additions.isEmpty()) return@withContext null
                    editQueue { addToQueue(additions, preventDuplicates = false) }
                    suggestedTracks.value = emptyList()
                    if (!released && shouldCommit()) snapshot() else null
                }

            override suspend fun acknowledge(snapshot: DcPlaybackSnapshot) =
                withContext(Dispatchers.Main) {
                    if (!released && player.currentPlaybackResource.value != null && player.loadError.value == null) {
                        appliedDeviceConnectSessionId = snapshot.sessionId
                        appliedDeviceConnectTrackRevision = snapshot.trackRevision
                    }
                }

            override fun setExternalReportingEnabled(
                enabled: Boolean,
                session: DcScrobbleSession?,
            ) {
                scope.launch(Dispatchers.Main) {
                    if (released) return@launch
                    val song =
                        externalControllerPlayback.value?.queue?.displayedItems?.getOrNull(
                            externalControllerPlayback.value?.queue?.currentIndex ?: -1,
                        )
                            ?: player.currentSong.value
                    player.setExternalReportingEnabled(enabled)
                    scrobbleManager.setReportingEnabled(enabled, song, player.isPlaying.value, session)
                }
            }
        }

    private var audioQualityReloadJob: Job? = null
    private var preResolveJob: Job? = null
    private val recommendationHistory = RadioRecommendationHistory()
    private var radioJob: Job? = null
    private var radioContinuation: String? = null
    private var radioContinuationClassic: Boolean = Settings.shared.classicRecommendations
    private var radioExplicitFeed = false
    private var deferredRadioBootstrap = false
    private var currentRadioSeedId: String? = null
    private var currentRadioPlaylistId: String? = null
    private var currentRadioParams: String? = null
    private var isFiniteQueue = false
    private var recommendationsSongsOnly = false
    private val canAutoLoadMore: Boolean
        get() =
            Settings.shared.autoLoadMore &&
                deviceConnectRemote?.isFollowing != true && externalControllerPlayback.value == null &&
                !deviceConnectRecommendationsLocked &&
                repeatMode.value != RepeatMode.ONE &&
                !(repeatMode.value == RepeatMode.ALL && Settings.shared.disableLoadMoreWhenRepeatAll)
    private var preResolveKey: String? = null
    private var skippedAutoMixCandidateKey: String? = null
    private var preResolveFailureKey: String? = null
    private var preResolveFailureCount = 0
    private var radioChipRequestId = 0L
    private val isRefreshingRadioSuggestions = MutableStateFlow(false)
    private val preResolveRevision = MutableStateFlow(0L)
    private var promotedSuggestion: PromotedSuggestion? = null
    private var requestGeneration = 0L

    private fun triggerPreResolveRefresh() {
        preResolveRevision.value += 1L
    }

    private data class PreResolvePlaybackSnapshot(
        val instanceId: Long?,
        val positionMs: Long,
        val durationMs: Long,
        val queue: List<SongItem>,
        val currentIndex: Int,
        val isBuffering: Boolean = false,
    )

    private data class PreResolvePolicySnapshot(
        val suggestedTracks: List<SongItem>,
        val repeatMode: RepeatMode,
        val isRefreshingSuggestions: Boolean,
        val hasPendingPlayback: Boolean,
        val revision: Long,
    )

    private data class ListeningSession(
        var instanceId: Long,
        var song: SongItem,
        val clock: ListeningHistoryClock,
    )

    private data class CrossfadeScrobbleSnapshot(
        val song: SongItem,
        val session: DcScrobbleSession?,
        val startedAt: TimeMark,
    )

    private data class DeviceConnectQueueUndo(
        val removals: List<QueueRemoval>,
        val before: MusicQueueSnapshot,
        val after: MusicQueueSnapshot,
        val sessionId: String?,
        val queueRevision: Long?,
    ) {
        fun isCurrent(
            queue: MusicQueueSnapshot,
            currentSessionId: String?,
            currentQueueRevision: Long?,
        ): Boolean =
            sessionId == currentSessionId && after.currentIndex == queue.currentIndex &&
                if (sessionId == null) after == queue else queueRevision == currentQueueRevision

        fun originalRemovalIndices(): Set<Int> {
            val remaining = before.displayedItems.indices.toMutableList()
            return buildSet {
                removals.forEach { removal ->
                    removal.items.sortedByDescending { it.index }.forEach { add(remaining.removeAt(it.index)) }
                }
            }
        }

        fun append(
            removal: QueueRemoval,
            before: MusicQueueSnapshot,
            after: MusicQueueSnapshot,
            currentSessionId: String?,
            currentQueueRevision: Long?,
        ): DeviceConnectQueueUndo =
            if (isCurrent(before, currentSessionId, currentQueueRevision)) {
                copy(removals = removals + removal, after = after, queueRevision = currentQueueRevision?.plus(1L))
            } else {
                DeviceConnectQueueUndo(
                    listOf(removal),
                    before,
                    after,
                    currentSessionId,
                    currentQueueRevision?.plus(1L),
                )
            }
    }

    private var deviceConnectQueueUndo: DeviceConnectQueueUndo? = null
    private var listeningSession: ListeningSession? = null
    private var crossfadeOutgoingListeningSession: ListeningSession? = null
    private var crossfadeScrobbleSnapshot: CrossfadeScrobbleSnapshot? = null
    private var queuedContinuePlayback: Job? = null

    init {
        player.playbackCache = audioStorage?.playbackCache
        player.onRemotePlay = {
            val deviceRemote = deviceConnectRemote
            if (deviceRemote?.intercept(DcPlaybackCommand(DcPlaybackAction.PLAY), expectedQueue = currentDeviceConnectQueue()) == true) {
                true
            } else {
                Settings.shared.pendingContinuePlayback = false
                val pending = pendingPlayback.value
                if (pending != null && pending.isLoading) {
                    if (!pending.startPlaying) {
                        pendingPlayback.value = pending.copy(startPlaying = true)
                        savePlaybackState()
                    }
                    true
                } else if (queuedContinuePlayback?.isActive == true) {
                    true
                } else if (pending != null || (player.currentPlaybackResource.value == null && activeSong != null)) {
                    togglePlayPause()
                    true
                } else {
                    false
                }
            }
        }
        player.onRemotePause = {
            val deviceRemote = deviceConnectRemote
            if (deviceRemote?.intercept(DcPlaybackCommand(DcPlaybackAction.PAUSE), expectedQueue = currentDeviceConnectQueue()) == true) {
                true
            } else {
                val cancelledQueued = queuedContinuePlayback?.isActive == true
                queuedContinuePlayback?.cancel()
                queuedContinuePlayback = null
                val pending = pendingPlayback.value?.takeIf { it.startPlaying }
                if (pending != null) pendingPlayback.value = pending.copy(startPlaying = false)
                val handled = cancelledQueued || pending != null
                if (handled) savePlaybackState()
                handled
            }
        }
        player.onRemoteToggle = {
            val action =
                if (externalControllerPlayback.value?.playing ?: player.isPlaying.value) {
                    DcPlaybackAction.PAUSE
                } else {
                    DcPlaybackAction.PLAY
                }
            deviceConnectRemote?.intercept(DcPlaybackCommand(action), expectedQueue = currentDeviceConnectQueue()) == true
        }
        player.onRemoteSkip = { next ->
            deviceConnectRemote?.intercept(
                DcPlaybackCommand(if (next) DcPlaybackAction.NEXT else DcPlaybackAction.PREVIOUS),
                expectedQueue = currentDeviceConnectQueue(),
            ) == true
        }
        restorePersistedPlayback()
        scope.launch {
            merge(
                player.currentSong.map { true },
                player.currentMediaItemIndex.map { true },
                player.songQueue.map { false },
                player.isPlaying.map { false },
                player.duration.map { false },
                player.currentPlaybackResource.map { false },
                player.playbackSpeed.map { false },
                player.playbackPitch.map { false },
                player.volume.map { false },
                pendingPlayback.map { true },
                repeatMode.map { false },
                isShuffled.map { false },
                queueTitle.map { false },
            ).collect { trackChanged ->
                deviceConnectRemote?.localStateChanged(trackChanged)
            }
        }
        scope.launch {
            player.isPlaying.collect { playing ->
                if (playing) Settings.shared.pendingContinuePlayback = false
            }
        }
        scope.launch {
            snapshotFlow { Settings.shared.pendingContinuePlayback }
                .distinctUntilChanged()
                .drop(1)
                .collect { pending ->
                    if (!pending) savePlaybackState()
                }
        }
        scope.launch {
            snapshotFlow { Settings.shared.musicVideoPlaybackEnabled }.distinctUntilChanged().collect { enabled ->
                if (!enabled) {
                    videoModeRequestId++
                    videoModeJob?.cancel()
                    clearVideoMode(preservePrewarm = false, restoreAudio = true)
                }
            }
        }
        scope.launch {
            var observedSongId = player.currentSong.value?.id
            player.currentSong.value?.let { startMusicVideoPrewarm(it) }
            player.currentSong.collect { song ->
                val songId = song?.id
                if (songId != observedSongId) {
                    observedSongId = songId
                    if (songId == deferredVideoModeSongId || songId == videoModeSongId) {
                        if (song != null) startMusicVideoPrewarm(song, immediate = true)
                        return@collect
                    }
                    deferredVideoModeSongId = null
                    videoModeRequestId++
                    videoModeJob?.cancel()
                    clearVideoMode(preservePrewarm = false)
                    if (song != null) startMusicVideoPrewarm(song)
                }
            }
        }
        scope.launch {
            sleepTimerController.state.collect { timer ->
                player.setStopAfterSongFade(timer.stopAfterCurrentSong && timer.fadeOut)
            }
        }
        scope.launch {
            val center = NSNotificationCenter.defaultCenter
            val observer =
                center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, NSOperationQueue.mainQueue) {
                    var task = UIBackgroundTaskInvalid

                    fun finish() {
                        if (task != UIBackgroundTaskInvalid) {
                            UIApplication.sharedApplication.endBackgroundTask(task)
                            task = UIBackgroundTaskInvalid
                        }
                    }
                    task = UIApplication.sharedApplication.beginBackgroundTaskWithName("MetrolistPlaybackCheckpoint") { finish() }
                    val checkpoint = savePlaybackState()
                    val podcastWrite = podcastProgress.flush()
                    scope.launch {
                        try {
                            checkpoint.await()
                            podcastWrite?.join()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                        } finally {
                            finish()
                        }
                    }
                }
            val terminationObserver =
                center.addObserverForName(UIApplicationWillTerminateNotification, null, NSOperationQueue.mainQueue) {
                    val checkpoint = savePlaybackState()
                    val podcastWrite = podcastProgress.flush()
                    runBlocking {
                        runCatching { checkpoint.await() }
                        podcastWrite?.join()
                    }
                }
            try {
                awaitCancellation()
            } finally {
                center.removeObserver(observer)
                center.removeObserver(terminationObserver)
            }
        }
        scope.launch {
            TokenlessStreamRenewal.observe(
                player.currentPlaybackResource,
                player.currentPosition,
                isActive = { player.isPlaying.value && pendingPlayback.value == null && !player.isCrossfadeReportingActive.value },
            ) { resource ->
                val song = player.currentSong.value ?: return@observe false
                val instance = player.playbackInstance.value?.first
                val generation = requestGeneration
                val isCurrent = {
                    requestGeneration == generation && player.playbackInstance.value?.first == instance &&
                        player.currentPlaybackResource.value === resource && !player.isCrossfadeReportingActive.value
                }
                TokenlessStreamRenewal.renew(
                    resource,
                    player::currentPositionMs,
                    isCurrent = isCurrent,
                    resolve = { excluded ->
                        resolveIosAudioResource(
                            iosPlaybackAudioQuality(Settings.shared.audioQuality),
                            refresh = true,
                            forceAac = audioRecovery.forceAac(song.id),
                            allowOpusRemux = iosOpusRemuxSupported,
                        ) { quality, _, allowHls ->
                            resolver.resolveRemote(
                                song.id,
                                song
                                    .toContentHints(wantVideo = false)
                                    .withIosAudioCapabilities(allowHls)
                                    .copy(playbackClientOverrideId = null),
                                quality,
                                song,
                                refresh = true,
                                excludedProfiles = excluded + audioRecovery.excludedProfiles(song.id),
                            )
                        }
                    },
                    replace = { fresh -> player.replacePlaybackResourceInBackground(song, fresh, isCurrent) },
                )
            }
        }
        scope.launch {
            var lastAudioQuality = Settings.shared.audioQuality
            snapshotFlow { Settings.shared.audioQuality }.distinctUntilChanged().collect { quality ->
                if (quality == lastAudioQuality) return@collect
                lastAudioQuality = quality
                preResolveJob?.cancel()
                preResolveKey = null
                audioQualityReloadJob?.cancel()
                player.cancelCrossfadeTransition()
                val pending = pendingPlayback.value
                if (pending != null) {
                    requestPlayback(pending.song, pending.queue, pending.index, pending.startPositionMs)
                    return@collect
                }
                val song = player.currentSong.value ?: return@collect
                if (player.currentPlaybackResource.value == null || player.currentPlaybackResource.value?.clientName == "local" ||
                    player.loadError.value != null
                ) {
                    return@collect
                }
                val playbackInstanceId = player.playbackInstance.value?.first ?: return@collect
                audioQualityReloadJob =
                    scope.launch {
                        try {
                            val resource = resolveAudioResource(song)
                            currentCoroutineContext().ensureActive()
                            if (player.playbackInstance.value?.first != playbackInstanceId || player.currentSong.value?.id != song.id) {
                                return@launch
                            }
                            player.replacePlaybackResource(song, resource)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            logIosPlaybackError("Audio quality update failed for ${song.id}", error)
                            Logger.w("IosPlaybackController", "Audio quality update failed id=${song.id} type=${error::class.simpleName}")
                        }
                    }
            }
        }
        scope.launch {
            combine(player.isPlaying, player.currentSong, player.isCrossfadeReportingActive) { playing, song, overlapping ->
                Triple(playing, song, overlapping)
            }.collectLatest { (playing, song, overlapping) ->
                if (!overlapping && crossfadeScrobbleSnapshot == null) scrobbleManager.onPlayerStateChanged(playing, song)
            }
        }
        scope.launch {
            combine(player.currentSong, player.currentPosition, player.isPlaying) { _, _, _ -> Unit }
                .collect { updatePodcastProgress() }
        }
        scope.launch {
            observePlaybackCheckpoints(player.isPlaying, snapshotFlow { Settings.shared.persistentQueue }) {
                try {
                    savePlaybackState().await()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                }
            }
        }
        scope.launch {
            combine(player.isPlaying, player.currentPosition) { playing, position -> position.takeUnless { playing } }
                .distinctUntilChanged()
                .collect { position -> if (position != null) savePlaybackState() }
        }
        scope.launch {
            combine(
                player.songQueue,
                player.currentMediaItemIndex,
                repeatMode,
                pendingPlayback,
                snapshotFlow { Settings.shared.persistentQueue },
            ) { _, _, _, _, _ ->
                savePlaybackState()
            }.collect()
        }
        scope.launch {
            player.queuePlaybackRequests.collect { request ->
                val queue = player.songQueue.value
                val index =
                    player.currentMediaItemIndex.value.takeIf { queue.getOrNull(it) == request.song }
                        ?: queue.indexOfFirst { it === request.song }.takeIf { it >= 0 } ?: queue.indexOf(request.song)
                val resumePositionMs =
                    if ((player.currentPlaybackResource.value == null || player.loadError.value != null) &&
                        player.currentSong.value == request.song
                    ) {
                        player.currentPositionMs()
                    } else {
                        null
                    }
                requestPlayback(request.song, queue, index.coerceAtLeast(0), resumePositionMs)
            }
        }
        scope.launch {
            snapshotFlow { Settings.shared.pauseListenHistory }.collect(::updateListeningHistoryPrivacy)
        }
        scope.launch {
            combine(player.playbackInstance, player.isPlaying, player.isCrossfadeReportingActive) { instance, playing, overlapping ->
                Triple(instance, playing, overlapping)
            }.collect { (instance, playing, overlapping) ->
                if (!overlapping && crossfadeOutgoingListeningSession == null) {
                    updateListeningPlayback(instance, playing)
                } else {
                    listeningSession?.clock?.update(playing, Settings.shared.pauseListenHistory)
                    crossfadeOutgoingListeningSession?.clock?.update(playing, Settings.shared.pauseListenHistory)
                }
            }
        }
        scope.launch {
            player.playbackOverlapEvents.collect(::handlePlaybackOverlapEvent)
        }
        scope.launch {
            snapshotFlow { Settings.shared.skipSilence }.distinctUntilChanged().collect { enabled ->
                if (enabled) {
                    val song = player.currentSong.value ?: return@collect
                    try {
                        audioStorage?.getCachedPlaybackResource(song, allowOpusRemux = iosOpusRemuxSupported)?.let {
                            player.analyzeSilenceFromCache(song, it)
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        logIosPlaybackError("Cached audio lookup failed for ${song.id}", error)
                        Logger.w("IosPlaybackController", "Cached audio lookup failed id=${song.id} type=${error::class.simpleName}")
                    }
                }
            }
        }
        val completedPlaybackTargets = mutableMapOf<Long, Pair<SongItem, PlaybackResource>>()
        val completedPlaybackTargetsLock = Mutex()

        fun rememberPlaybackTarget(
            instance: Pair<Long, SongItem>,
            resource: PlaybackResource,
        ) {
            completedPlaybackTargets[instance.first] = instance.second to resource
            while (completedPlaybackTargets.size > 8) completedPlaybackTargets.remove(completedPlaybackTargets.keys.first())
        }
        scope.launch {
            combine(player.playbackInstance, player.currentPlaybackResource) { instance, resource ->
                if (instance != null && resource != null && resource.videoId == instance.second.id) {
                    instance to resource
                } else {
                    null
                }
            }.collect { target ->
                target ?: return@collect
                completedPlaybackTargetsLock.withLock { rememberPlaybackTarget(target.first, target.second) }
            }
        }
        scope.launch {
            var outgoingTarget: Pair<Long, SongItem>? = null
            combine(player.crossfadeCacheInstance, player.isCrossfadeReportingActive) { outgoing, active ->
                outgoing to active
            }.collect { (outgoing, active) ->
                if (outgoing != null) {
                    outgoingTarget = outgoing
                } else if (!active) {
                    val finished = outgoingTarget ?: return@collect
                    outgoingTarget = null
                    if (player.playbackInstance.value?.first == finished.first) return@collect
                    val target =
                        completedPlaybackTargetsLock.withLock { completedPlaybackTargets.remove(finished.first) }
                            ?: return@collect
                    scope.launch { cachePlaybackAudio(target.first, target.second) }
                }
            }
        }
        scope.launch {
            player.completedPlaybackInstances.collect { completedInstanceId ->
                val target =
                    completedPlaybackTargetsLock.withLock { completedPlaybackTargets.remove(completedInstanceId) }
                        ?: return@collect
                scope.launch { cachePlaybackAudio(target.first, target.second) }
            }
        }
        scope.launch {
            player.onEOF.collect { endedInstanceId ->
                val target =
                    completedPlaybackTargetsLock.withLock { completedPlaybackTargets.remove(endedInstanceId) }
                        ?: return@collect
                scope.launch { cachePlaybackAudio(target.first, target.second) }
            }
        }
        scope.launch {
            player.preparedPlaybackFailures.collect { failedSongId ->
                val currentKey = preResolveKey ?: return@collect
                if (!currentKey.endsWith(":$failedSongId")) return@collect
                val attempt =
                    if (preResolveFailureKey == currentKey) {
                        preResolveFailureCount + 1
                    } else {
                        preResolveFailureKey = currentKey
                        1
                    }
                preResolveFailureCount = attempt
                val retryDelayMs = preResolveRetryDelayMs(attempt) ?: return@collect
                delay(retryDelayMs)
                if (preResolveKey == currentKey) {
                    preResolveKey = null
                    triggerPreResolveRefresh()
                }
            }
        }
        scope.launch {
            var preResolveInstance: Long? = null
            val basePlaybackSignals =
                combine(
                    player.playbackInstance,
                    player.currentPosition,
                    player.duration,
                    player.songQueue,
                    player.currentMediaItemIndex,
                ) { instance, pos, dur, queue, currentIndex ->
                    PreResolvePlaybackSnapshot(instance?.first, pos, dur, queue, currentIndex)
                }
            val playbackSignals =
                combine(basePlaybackSignals, player.isWaitingToPlay) { snapshot, waiting ->
                    snapshot.copy(isBuffering = waiting)
                }
            val policySignals =
                combine(
                    suggestedTracks,
                    repeatMode,
                    isRefreshingRadioSuggestions,
                    pendingPlayback,
                    preResolveRevision,
                ) { suggested, mode, refreshingSuggestions, pending, revision ->
                    PreResolvePolicySnapshot(suggested, mode, refreshingSuggestions, pending != null, revision)
                }
            val transitionSettings =
                snapshotFlow {
                    Settings.shared.autoMixEnabled to Settings.shared.crossfadeEnabled
                }.distinctUntilChanged()
            combine(playbackSignals, policySignals, transitionSettings) { playback, policy, settings ->
                Triple(playback, policy, settings)
            }.collect { (playback, policy, settings) ->
                val instance = playback.instanceId
                val pos = playback.positionMs
                val dur = playback.durationMs
                val queue = playback.queue
                val outgoingIndex = playback.currentIndex
                val (autoMixEnabled, crossfadeEnabled) = settings
                // The incoming song's instance is published while the outgoing one is still current.
                // Clear the key so a cancelled fade can prepare the next track again.
                if (player.isCrossfadeReportingActive.value) {
                    preResolveKey = null
                    return@collect
                }
                if (preResolveInstance != instance) {
                    preResolveJob?.cancel()
                    preResolveKey = null
                    skippedAutoMixCandidateKey = null
                    preResolveFailureKey = null
                    preResolveFailureCount = 0
                    preResolveInstance = instance
                }
                val canPrepareTransitions =
                    !policy.hasPendingPlayback &&
                        !guestLocked &&
                        externalControllerPlayback.value == null &&
                        deviceConnectRemote?.isFollowing != true &&
                        !inListenTogether &&
                        !sleepTimerController.isStopAfterCurrentSong &&
                        policy.repeatMode != RepeatMode.ONE &&
                        dur > 0L &&
                        outgoingIndex in queue.indices
                if (!canPrepareTransitions) {
                    player.setUpcomingAutoMixCandidate(null)
                    return@collect
                }
                val nextIndex = outgoingIndex + 1
                val nextQueuedSong =
                    queue.getOrNull(nextIndex) ?: if (policy.repeatMode == RepeatMode.ALL) queue.firstOrNull() else null
                val nextSong =
                    nextQueuedSong ?: policy.suggestedTracks.firstOrNull().takeIf {
                        !policy.isRefreshingSuggestions && (!isFiniteQueue || canAutoLoadMore)
                    }
                val nextQueueIndex =
                    if (nextQueuedSong == null) {
                        nextIndex
                    } else if (nextIndex <= queue.lastIndex) {
                        nextIndex
                    } else {
                        0
                    }
                val eligibleNextSong =
                    nextSong?.takeIf { nextQueuedSong == null || nextQueueIndex != outgoingIndex }
                val nextSongKey =
                    if (instance != null && eligibleNextSong != null) {
                        "$instance:$outgoingIndex:$nextQueueIndex:${eligibleNextSong.id}"
                    } else {
                        null
                    }
                val isSkippedPodcastCandidate = nextSongKey != null && nextSongKey == skippedAutoMixCandidateKey
                player.setUpcomingAutoMixCandidate(
                    eligibleNextSong?.takeIf { autoMixEnabled && !isSkippedPodcastCandidate },
                )

                val shouldPreResolve =
                    shouldStartPreResolvingNextTrack(
                        positionMs = pos,
                        durationMs = dur,
                        autoMixEnabled = autoMixEnabled,
                        crossfadeEnabled = crossfadeEnabled,
                        isBuffering = playback.isBuffering,
                    )
                if (!shouldPreResolve || eligibleNextSong == null) return@collect

                val playbackInstanceId = instance ?: return@collect
                if (nextSongKey == null) return@collect
                if (nextSongKey == preResolveKey) {
                    val preparedMissing =
                        (autoMixEnabled || crossfadeEnabled) &&
                            preResolveJob?.isActive != true &&
                            preResolveFailureKey != nextSongKey &&
                            !player.hasPreparedPlayback(eligibleNextSong.id)
                    if (!preparedMissing) return@collect
                    preResolveKey = null
                }

                preResolveKey = nextSongKey
                preResolveJob?.cancel()
                preResolveJob =
                    scope.launch {
                        val expectedCurrentSongId =
                            player.currentSong.value?.id ?: run {
                                if (preResolveKey == nextSongKey) preResolveKey = null
                                return@launch
                            }
                        val expectedIndex = player.currentMediaItemIndex.value
                        var preparedQueueIndex = nextQueueIndex
                        var activeKey = nextSongKey
                        var resolvedNextSong = eligibleNextSong
                        var preparedSucceeded = false
                        try {
                            val swappedSong = resolvePreferredAudioTrack(eligibleNextSong)
                            currentCoroutineContext().ensureActive()
                            if (swappedSong.id != eligibleNextSong.id) {
                                resolvedNextSong = swappedSong
                                if (nextQueuedSong != null) {
                                    if (player.playbackInstance.value?.first != playbackInstanceId ||
                                        player.currentSong.value?.id != expectedCurrentSongId ||
                                        player.currentMediaItemIndex.value != expectedIndex ||
                                        player.songQueue.value
                                            .getOrNull(preparedQueueIndex)
                                            ?.id != eligibleNextSong.id
                                    ) {
                                        if (preResolveKey == activeKey) preResolveKey = null
                                        return@launch
                                    }
                                    val swappedKey =
                                        "$playbackInstanceId:$expectedIndex:$preparedQueueIndex:${resolvedNextSong.id}"
                                    preResolveKey = swappedKey
                                    activeKey = swappedKey
                                    val replaced =
                                        editQueue { replaceAt(preparedQueueIndex, eligibleNextSong.id, resolvedNextSong) }
                                    if (replaced == null) {
                                        if (preResolveKey == activeKey) preResolveKey = null
                                        return@launch
                                    }
                                }
                                player.setUpcomingAutoMixCandidate(resolvedNextSong.takeIf { Settings.shared.autoMixEnabled })
                            }
                            var resource = resolveAudioResource(resolvedNextSong)
                            currentCoroutineContext().ensureActive()
                            if (resolvedNextSong.isPodcast && PodcastLibrary.resumePosition(
                                    database,
                                    resolvedNextSong,
                                    durationMs = resource.durationSeconds?.times(1000L) ?: 0L,
                                ) > 0L
                            ) {
                                skippedAutoMixCandidateKey = activeKey
                                player.setUpcomingAutoMixCandidate(null)
                                return@launch
                            }
                            if (nextQueuedSong == null) {
                                if (!shouldPromoteSuggestionImmediately(Settings.shared.autoMixEnabled)) {
                                    // Plain crossfade promotes just before the fade window so an unplayed
                                    // recommendation stays in Autoplay until needed.
                                    val currentDur = player.duration.value
                                    val currentPos = player.currentPosition.value
                                    val alreadyInWindow =
                                        (Settings.shared.crossfadeEnabled || Settings.shared.autoMixEnabled) &&
                                            currentDur > 0L && currentDur - currentPos <= transitionLeadMs()
                                    if (!alreadyInWindow) {
                                        combine(player.currentPosition, player.duration) { position, duration ->
                                            val leadMs = transitionLeadMs()
                                            Settings.shared.autoMixEnabled ||
                                                (
                                                    Settings.shared.crossfadeEnabled &&
                                                        duration > 0L && duration - position <= leadMs
                                                )
                                        }.first { it }
                                        // Waiting can outlive a signed URL; the resolver reuses only fresh cache entries.
                                        resource = resolveAudioResource(resolvedNextSong)
                                        currentCoroutineContext().ensureActive()
                                    }
                                }
                                if (guestLocked || pendingPlayback.value != null || inListenTogether ||
                                    isRefreshingRadioSuggestions.value ||
                                    sleepTimerController.isStopAfterCurrentSong ||
                                    (!Settings.shared.crossfadeEnabled && !Settings.shared.autoMixEnabled) ||
                                    repeatMode.value != RepeatMode.OFF ||
                                    (isFiniteQueue && !canAutoLoadMore) ||
                                    player.playbackInstance.value?.first != playbackInstanceId ||
                                    player.currentSong.value?.id != expectedCurrentSongId ||
                                    player.currentMediaItemIndex.value != expectedIndex ||
                                    expectedIndex != player.songQueue.value.lastIndex ||
                                    suggestedTracks.value.firstOrNull()?.id != eligibleNextSong.id
                                ) {
                                    if (preResolveKey == activeKey) preResolveKey = null
                                    return@launch
                                }
                                preparedQueueIndex = expectedIndex + 1
                                val promotedKey = "$playbackInstanceId:$expectedIndex:$preparedQueueIndex:${resolvedNextSong.id}"
                                preResolveKey = promotedKey
                                activeKey = promotedKey
                                suggestedTracks.value =
                                    suggestedTracks.value.filterNot {
                                        it.id == eligibleNextSong.id || it.id == resolvedNextSong.id
                                    }
                                editQueue {
                                    addToQueue(listOf(resolvedNextSong), false)
                                    val promotedQueue = snapshot()
                                    promotedSuggestion =
                                        promotedQueue.displayedEntryKeys?.getOrNull(preparedQueueIndex)?.let { key ->
                                            PromotedSuggestion(
                                                playbackInstanceId,
                                                promotedQueue.undoIdentity,
                                                key,
                                                resolvedNextSong,
                                            )
                                        }
                                }
                            }
                            val wrapsQueue = preparedQueueIndex == 0 && expectedIndex == player.songQueue.value.lastIndex
                            if (player.playbackInstance.value?.first == playbackInstanceId &&
                                player.currentSong.value?.id == expectedCurrentSongId &&
                                player.currentMediaItemIndex.value == expectedIndex &&
                                player.songQueue.value
                                    .getOrNull(preparedQueueIndex)
                                    ?.id == resolvedNextSong.id &&
                                repeatMode.value != RepeatMode.ONE &&
                                (!wrapsQueue || repeatMode.value == RepeatMode.ALL)
                            ) {
                                if (!player.prepareNext(resolvedNextSong, resource, preparedQueueIndex)) {
                                    throw IllegalStateException("Prepared playback unavailable for ${resolvedNextSong.id}")
                                }
                                preparedSucceeded = true
                                preResolveFailureKey = null
                                preResolveFailureCount = 0
                            } else if (preResolveKey == activeKey) {
                                preResolveKey = null
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            val attempt =
                                if (preResolveFailureKey == activeKey) {
                                    preResolveFailureCount + 1
                                } else {
                                    preResolveFailureKey = activeKey
                                    1
                                }
                            preResolveFailureCount = attempt
                            val retryDelayMs = preResolveRetryDelayMs(attempt)
                            if (retryDelayMs != null) {
                                delay(retryDelayMs)
                                if (preResolveKey == activeKey) {
                                    preResolveKey = null
                                    triggerPreResolveRefresh()
                                }
                            }
                        }
                        if (preparedSucceeded &&
                            Settings.shared.sponsorBlockMusicOfftopicEnabled &&
                            (resolvedNextSong.isVideoSong || resolvedNextSong.musicVideoType.isNullOrBlank()) &&
                            canSkipMusicOfftopicSegments(resolvedNextSong, enabled = true)
                        ) {
                            runCatching {
                                SponsorBlockClient.shared.segments(
                                    resolvedNextSong,
                                    podcastsEnabled = false,
                                    musicOfftopicEnabled = true,
                                )
                            }.onFailure { error -> if (error is CancellationException) throw error }
                        }
                        if (preparedSucceeded && Settings.shared.autoMixEnabled) {
                            // Quietly warm the +2 stream URL cache so the next AutoMix transition prepares instantaneously.
                            delay(AUTOMIX_LOOKAHEAD_WARM_DELAY_MS)
                            currentCoroutineContext().ensureActive()
                            val liveQueue = player.songQueue.value
                            val liveIndex = player.currentMediaItemIndex.value
                            if (player.playbackInstance.value?.first == playbackInstanceId &&
                                player.currentSong.value?.id == expectedCurrentSongId &&
                                liveIndex == expectedIndex &&
                                !isRefreshingRadioSuggestions.value &&
                                !sleepTimerController.isStopAfterCurrentSong &&
                                !inListenTogether &&
                                repeatMode.value != RepeatMode.ONE
                            ) {
                                val afterNextIndex = preparedQueueIndex + 1
                                val lookaheadSong =
                                    liveQueue.getOrNull(afterNextIndex)
                                        ?: if (repeatMode.value == RepeatMode.ALL && liveQueue.size > 1) {
                                            liveQueue.firstOrNull()?.takeIf { afterNextIndex > liveQueue.lastIndex }
                                        } else if (repeatMode.value == RepeatMode.OFF && (!isFiniteQueue || canAutoLoadMore)) {
                                            suggestedTracks.value.firstOrNull()
                                        } else {
                                            null
                                        }
                                if (lookaheadSong != null &&
                                    lookaheadSong.id != resolvedNextSong.id &&
                                    lookaheadSong.id != expectedCurrentSongId &&
                                    !lookaheadSong.isPodcast &&
                                    !lookaheadSong.isUnavailable
                                ) {
                                    runCatching { resolveAudioResource(lookaheadSong) }
                                        .onFailure { error -> if (error is CancellationException) throw error }
                                }
                            }
                        }
                    }
            }
        }
        scope.launch {
            combine(
                snapshotFlow {
                    listOf(
                        Settings.shared.autoLoadMore,
                        Settings.shared.disableLoadMoreWhenRepeatAll,
                        Settings.shared.crossfadeEnabled,
                        Settings.shared.autoMixEnabled,
                    )
                },
                repeatMode,
                player.isCrossfadeReportingActive,
            ) { _, mode, overlapping ->
                val transitionsAllowed = Settings.shared.crossfadeEnabled || Settings.shared.autoMixEnabled
                (!transitionsAllowed || mode != RepeatMode.OFF || (isFiniteQueue && !canAutoLoadMore)) to overlapping
            }.distinctUntilChanged()
                .collect { (disallowed, overlapping) ->
                    if (disallowed) {
                        if (!overlapping) revokePromotedSuggestion()
                    } else {
                        preResolveJob?.cancel()
                        preResolveKey = null
                        triggerPreResolveRefresh()
                    }
                }
        }
        scope.launch {
            combine(
                player.playbackInstance,
                player.currentPosition,
                player.duration,
                snapshotFlow { Settings.shared.autoMixEnabled }.distinctUntilChanged(),
            ) { instance, position, duration, autoMixEnabled ->
                Pair(instance?.first to autoMixEnabled, position to duration)
            }.collect { (instanceAndAutoMix, posAndDur) ->
                val (instance, autoMixEnabled) = instanceAndAutoMix
                val (position, duration) = posAndDur
                val promoted = promotedSuggestion ?: return@collect
                val leadMs = transitionLeadMs()
                // Keep promoted AutoMix suggestions warm across the full track and backward seeks;
                // plain crossfade still demotes once outside the preparation window.
                val shouldRevoke =
                    shouldRevokePromotedSuggestion(
                        currentInstanceId = instance,
                        promotedInstanceId = promoted.playbackInstanceId,
                        positionMs = position,
                        durationMs = duration,
                        leadMs = leadMs,
                        extraGraceMs = SUGGESTION_PREPARE_LEAD_MS,
                        autoMixEnabled = autoMixEnabled,
                    )
                if (shouldRevoke &&
                    pendingPlayback.value == null &&
                    !player.isCrossfadeReportingActive.value &&
                    player.autoMixPreviewProgress.value == null &&
                    !_autoMixPreviewLoading.value
                ) {
                    revokePromotedSuggestion()
                    preResolveJob?.cancel()
                    preResolveKey = null
                    triggerPreResolveRefresh()
                }
            }
        }
        scope.launch {
            combine(player.currentMediaItemIndex, pendingPlayback) { _, pending -> pending?.queueSnapshot ?: player.queueSnapshot() }
                .collect { queue ->
                    val promoted = promotedSuggestion ?: return@collect
                    if (queue.undoIdentity === promoted.queueIdentity &&
                        queue.displayedEntryKeys?.getOrNull(queue.currentIndex) == promoted.entryKey
                    ) {
                        promotedSuggestion = null
                    }
                }
        }
        scope.launch {
            repeatMode.collect { mode ->
                val index = player.currentMediaItemIndex.value
                val lastIndex = player.songQueue.value.lastIndex
                if (mode == RepeatMode.ONE || (mode == RepeatMode.OFF && index == lastIndex)) {
                    preResolveJob?.cancel()
                    preResolveKey = null
                    player.cancelCrossfadeTransition()
                    triggerPreResolveRefresh()
                }
            }
        }
        scope.launch {
            snapshotFlow { Settings.shared.preferAudioOverVideoTrack }
                .distinctUntilChanged()
                .drop(1)
                .collect { enabled ->
                    if (enabled && !player.isCrossfadeReportingActive.value) {
                        preResolveJob?.cancel()
                        preResolveKey = null
                        triggerPreResolveRefresh()
                    }
                }
        }
        scope.launch {
            observeSponsorBlockSkipping(
                currentSong = player.currentSong,
                currentPosition = player.currentPosition,
                duration = player.duration,
                isPlaying = player.isPlaying,
                enabled = snapshotFlow { Settings.shared.sponsorBlockEnabled }.distinctUntilChanged(),
                musicOfftopicEnabled = snapshotFlow { Settings.shared.sponsorBlockMusicOfftopicEnabled }.distinctUntilChanged(),
                canSeek = {
                    (Settings.shared.sponsorBlockEnabled || Settings.shared.sponsorBlockMusicOfftopicEnabled) &&
                        pendingPlayback.value == null &&
                        !shouldBlockSponsorBlockForAutoMix(
                            isCrossfadeReportingActive = player.isCrossfadeReportingActive.value,
                            isAutoMixTransitioning = player.autoMixTransitioning.value,
                            isAutoMixPreviewActive = player.autoMixPreviewProgress.value != null,
                            isAutoMixPreviewLoading = _autoMixPreviewLoading.value,
                            autoMixEnabled = Settings.shared.autoMixEnabled,
                            positionMs = player.currentPositionMs(),
                            autoMixWindowStartMs = player.autoMixWindow.value?.startMs,
                        ) &&
                        !guestLocked &&
                        deviceConnectRemote?.isFollowing != true &&
                        externalControllerPlayback.value == null
                },
                seekTo = { position -> player.seekTo(position) },
                onSkipped = {},
            )
        }
        scope.launch {
            combine(state, snapshotFlow { Settings.shared.autoLoadMore to Settings.shared.disableLoadMoreWhenRepeatAll }) { _, _ ->
                (!guestLocked && canSkipNext) to (!guestLocked && canSkipPrevious)
            }.distinctUntilChanged().collect { (next, previous) ->
                player.updateRemoteSkipAvailability(next, previous)
            }
        }
        scope.launch {
            player.transitionRequests.collect { song ->
                scrobbleManager.onPlaybackInstanceStart(song)
                savePlaybackState()
            }
        }
        scope.launch {
            player.nextTrackRequests.collect { if (!guestLocked) skipToNextFromListenTogether() }
        }
        scope.launch {
            player.previousTrackRequests.collect { if (!guestLocked) skipToPreviousFromListenTogether() }
        }
        scope.launch {
            player.seekRequests.collect { (position, relative) ->
                val base = if (relative) pendingPlayback.value?.startPositionMs ?: player.currentPositionMs() else 0L
                seekTo(base + position.coerceIn(-base, Long.MAX_VALUE - base))
            }
        }
        scope.launch {
            player.onEOF.collect { endedPlaybackInstanceId ->
                if (!player.consumePendingEof(endedPlaybackInstanceId)) return@collect
                savePlaybackState()
                if (guestLocked) return@collect
                if (sleepTimerController.isStopAfterCurrentSong) {
                    sleepTimerController.onEndOfMediaItem()
                    return@collect
                }
                deviceConnectRemote?.takeIf { it.isActive }?.let { remote ->
                    remote.playbackEnded()
                    return@collect
                }
                if (pendingPlayback.value != null) return@collect
                if (repeatMode.value == RepeatMode.ONE) {
                    activeSong?.let { requestPlayback(it, activeQueue, activeIndex, startPlaying = true) }
                } else {
                    if (activeIndex == activeQueue.lastIndex && repeatMode.value != RepeatMode.ALL && canAutoLoadMore &&
                        suggestedTracks.value.isEmpty()
                    ) {
                        val generation = requestGeneration
                        val song = player.currentSong.value
                        val index = player.currentMediaItemIndex.value

                        fun completionIsCurrent(): Boolean =
                            generation == requestGeneration && pendingPlayback.value == null && player.playbackInstance.value == null &&
                                player.currentSong.value == song && player.currentMediaItemIndex.value == index

                        radioJob?.join()
                        if (!completionIsCurrent()) return@collect
                        if (suggestedTracks.value.isEmpty() && canAutoLoadMore) {
                            currentRadioSeedId?.let { seedId ->
                                if (radioContinuation != null) {
                                    continueRadioIfNeeded(seedId)
                                } else {
                                    bootstrapRecommendations(seedId, currentRadioPlaylistId, currentRadioParams)
                                }
                                radioJob?.join()
                            }
                        }
                        if (!completionIsCurrent()) return@collect
                    }
                    skipToNextFromListenTogether(startPlaying = true)
                }
            }
        }
        scope.launch {
            combine(
                player.currentMediaItemIndex,
                player.songQueue,
                repeatMode,
                snapshotFlow { Settings.shared.autoLoadMore to Settings.shared.disableLoadMoreWhenRepeatAll },
            ) { idx, q, _, _ -> idx to q }.collect { (idx, q) ->
                if (deferredRadioBootstrap && canAutoLoadMore && radioJob?.isActive != true) {
                    currentRadioSeedId?.let { seedId ->
                        bootstrapRecommendations(seedId, currentRadioPlaylistId, currentRadioParams)
                    }
                }
                if (q.isNotEmpty() && idx >= q.size - 3) {
                    currentRadioSeedId?.let { seedId ->
                        continueRadioIfNeeded(seedId)
                    }
                }
            }
        }
        scope.launch {
            player.sabrPreparationFailures.collect { failure ->
                reportAudioCaptureFailure(failure)
                val song = player.currentSong.value ?: return@collect
                if (song.id != failure.resource.videoId || pendingPlayback.value != null) return@collect
                audioRecovery.select(song.id)
                if (!audioRecovery.retry(failure)) return@collect
                val instance = player.playbackInstance.value?.first
                val current = player.currentPlaybackResource.value
                audioQualityReloadJob?.cancel()
                audioQualityReloadJob =
                    scope.launch {
                        try {
                            val fresh =
                                resolveAudioResource(
                                    song,
                                    skipCachedAudio = true,
                                    refresh = failure.category == PlaybackFailureCategory.URL_EXPIRED,
                                )
                            player.replacePlaybackResourceInBackground(song, fresh) {
                                player.playbackInstance.value?.first == instance && player.currentPlaybackResource.value === current &&
                                    pendingPlayback.value == null
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            Logger.w("IosPlaybackController", "SABR preparation recovery failed")
                        }
                    }
            }
        }
        scope.launch {
            player.currentPosition.collect { position ->
                if (player.isPlaying.value) failureSkipBudget.observeProgress(requestGeneration, position)
            }
        }
        scope.launch {
            player.loadError.collect { error ->
                if (error == null) return@collect
                yield()
                if (player.loadError.value == null) return@collect
                val failure = player.audioCaptureFailure
                val pending = pendingPlayback.value
                if (pending?.isLoading == true) return@collect
                val song = pending?.song ?: player.currentSong.value
                if (failure != null && song != null && song.id == failure.resource.videoId &&
                    player.currentPlaybackResource.value === failure.resource && audioRecovery.also { it.select(song.id) }.retry(failure)
                ) {
                    requestPlayback(
                        song,
                        pending?.queue ?: player.songQueue.value,
                        pending?.index ?: player.currentMediaItemIndex.value,
                        pending?.startPositionMs ?: player.currentPositionMs(),
                        startPlaying = pending?.startPlaying ?: failure.startPlaying,
                    )
                } else {
                    handleTerminalPlaybackFailure(
                        pending?.startPlaying ?: player.failedPlaybackWanted,
                        failure?.category ?: player.failedPlaybackCategory,
                    )
                }
            }
        }
    }

    private fun handleTerminalPlaybackFailure(
        wantedPlayback: Boolean,
        category: PlaybackFailureCategory,
    ) {
        val advance =
            !guestLocked &&
                shouldSkipAfterPlaybackFailure(
                    Settings.shared.autoSkipNextOnError,
                    wantedPlayback,
                    PlaybackNetworkStateStore.current.connected,
                    repeatMode.value == RepeatMode.ONE,
                    category,
                ) && failureSkipBudget.tryAdvance(requestGeneration)
        val generation = requestGeneration
        player.pause()
        pendingPlayback.value = pendingPlayback.value?.copy(isLoading = false, startPlaying = false)
        playbackError.value = PlaybackError.STREAM_UNAVAILABLE
        if (advance) {
            scope.launch {
                if (generation == requestGeneration) skipToNextFromListenTogether(startPlaying = true)
            }
        }
    }

    suspend fun resolveAndPlayVideo(videoId: String): Boolean {
        if (guestLocked) return false
        val generation = requestGeneration
        val song = repository().getSongMetadata(videoId)
        currentCoroutineContext().ensureActive()
        if (generation != requestGeneration) throw CancellationException()
        if (song == null) return false
        play(song)
        return true
    }

    private fun localSongChangeStartsPlayback(): Boolean =
        shouldPlayAfterSongChange(
            keepPaused = Settings.shared.keepPausedOnSongChange,
            hasCurrentSong = activeSong != null,
            playbackRequested = pendingPlayback.value?.startPlaying ?: player.wantsPlayback,
        )

    override fun play(
        song: SongItem,
        queue: List<SongItem>,
        songsOnly: Boolean,
    ) {
        val songs = queue.ifEmpty { listOf(song) }
        val index = songs.indexOfFirst { it === song }.takeIf { it >= 0 } ?: songs.indexOf(song).coerceAtLeast(0)
        play(song, if (song.startsRadio) queue else songs, songsOnly, index)
    }

    // Podcast episodes and local files have no YouTube radio, so they stay a finite single-item queue.
    private val SongItem.startsRadio: Boolean get() = !isPodcast && !isLocal && !id.startsWith("local_")

    private fun effectiveRecommendationsSongsOnly(
        seed: SongItem?,
        explicitSongsOnly: Boolean,
    ): Boolean =
        explicitSongsOnly ||
            (Settings.shared.audioQueueExcludeVideos && seed != null && !seed.isVideoSong && !seed.isPodcast)

    private fun play(
        song: SongItem,
        queue: List<SongItem>,
        songsOnly: Boolean,
        index: Int,
        shuffle: Boolean = false,
    ) {
        if (guestLocked) return
        val songs = queue.ifEmpty { listOf(song) }
        if (songs.none { !it.isUnavailable }) return
        val selectedIndex = index.coerceIn(0, songs.lastIndex)
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(
                    action = DcPlaybackAction.REPLACE_QUEUE,
                    songs = songs,
                    index = selectedIndex,
                    title = queueTitle.value,
                    finite = queue.isNotEmpty(),
                    explicitRadioQueue = queue.isEmpty() && song.startsRadio,
                    startPlaying = localSongChangeStartsPlayback(),
                    recommendationsLocked = deviceConnectRecommendationsLocked,
                ),
            )
        ) {
            return
        }
        clearRadioState()
        recommendationsSongsOnly = effectiveRecommendationsSongsOnly(song, songsOnly)
        isFiniteQueue = queue.isNotEmpty()
        val selectedSong = requestPlayback(song, songs, index, startPlaying = localSongChangeStartsPlayback(), shuffle = shuffle) ?: return
        if (queue.size <= 1 && selectedSong.startsRadio) bootstrapRecommendations(selectedSong.id)
    }

    override fun playQueue(
        songs: List<SongItem>,
        startIndex: Int,
        queueTitle: String?,
    ) {
        if (guestLocked) return
        if (songs.none { !it.isUnavailable }) return
        val adjustedIndex = startIndex.coerceIn(0, songs.lastIndex.coerceAtLeast(0))
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(
                    action = DcPlaybackAction.REPLACE_QUEUE,
                    songs = songs,
                    index = adjustedIndex,
                    title = queueTitle,
                    finite = true,
                    repeatMode = repeatMode.value.toDeviceConnectRepeatMode(),
                    startPlaying = localSongChangeStartsPlayback(),
                ),
            )
        ) {
            return
        }
        val seed = songs.getOrNull(adjustedIndex) ?: return
        play(seed, songs, songsOnly = false, index = adjustedIndex)
        this.queueTitle.value = queueTitle
        if (songs.size > 1) activeSong?.let { bootstrapRecommendations(it.id) }
    }

    override fun shuffleQueue(
        songs: List<SongItem>,
        queueTitle: String?,
        songsOnly: Boolean,
    ) {
        if (guestLocked) return
        val playable = songs.filterNot { it.isUnavailable }
        val index = playable.indices.randomOrNull() ?: return
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(
                    action = DcPlaybackAction.REPLACE_QUEUE,
                    songs = playable,
                    index = index,
                    enabled = true,
                    title = queueTitle,
                    finite = true,
                    startPlaying = localSongChangeStartsPlayback(),
                ),
            )
        ) {
            return
        }
        play(playable[index], playable, songsOnly, index, shuffle = true)
        this.queueTitle.value = queueTitle
        if (playable.size > 1) activeSong?.let { bootstrapRecommendations(it.id) }
    }

    override fun togglePlayPause() {
        if (guestLocked) return
        val currentlyPlaying = externalControllerPlayback.value?.playing ?: player.isPlaying.value
        if (interceptDeviceConnect(DcPlaybackCommand(if (currentlyPlaying) DcPlaybackAction.PAUSE else DcPlaybackAction.PLAY))) return
        if (pendingPlayback.value?.isLoading == true) return
        val snapshot = state.value
        if (snapshot.error == null && player.isPlaying.value) {
            player.pause()
        } else if (snapshot.error == null && player.currentPlaybackResource.value != null && player.loadError.value == null) {
            player.resume()
        } else {
            val current = activeSong ?: snapshot.currentSong
            current?.let {
                requestPlayback(
                    it,
                    activeQueue,
                    activeIndex.coerceAtLeast(0),
                    pendingPlayback.value?.startPositionMs ?: player.currentPositionMs(),
                )
            }
        }
    }

    override fun toggleVideoMode() = setVideoMode(!isVideoModeActive.value)

    internal fun currentLivePositionMs(): Long = pendingPlayback.value?.startPositionMs ?: player.currentPositionMs()

    internal fun musicVideoSurfacePlayer(
        url: String,
        headers: Map<String, String>,
    ): IosMusicVideoSurfacePlayer {
        if (videoSurfaceUrl != url || videoSurfaceHeaders != headers) {
            releaseMusicVideoSurfacePlayer()
            videoSurfaceUrl = url
            videoSurfaceHeaders = headers.toMap()
            videoSurfacePlayer = IosMusicVideoSurfacePlayer(url, headers)
        }
        return checkNotNull(videoSurfacePlayer)
    }

    private fun prewarmedVideoIfFresh(songId: String): PrewarmedMusicVideo? {
        val cached = prewarmedVideo ?: return null
        if (cached.songId != songId) return null
        val ageMs = Clock.System.now().toEpochMilliseconds() - cached.createdAtMs
        if (ageMs > MUSIC_VIDEO_PREWARM_TTL_MS) return null
        return cached
    }

    internal fun acquireHeroAudioCapture(resource: PlaybackResource): IosPlaybackCapture? = audioStorage?.playbackCache?.acquire(resource)

    internal fun releaseHeroAudioCapture(capture: IosPlaybackCapture?) {
        audioStorage?.playbackCache?.release(capture)
    }

    /**
     * Resolves the best available audio-bearing stream for the artist page preview. The preview
     * plays in its own player, so the listening session keeps its song, queue, lyrics and progress
     * untouched.
     */
    suspend fun resolveHeroPreviewStream(
        song: SongItem,
        forceRefresh: Boolean = false,
    ): HeroPreviewStream? {
        val videoSong = if (song.isVideoSong) song else song.copy(musicVideoType = MUSIC_VIDEO_TYPE_OMV)
        if (forceRefresh) {
            failedVideoResourceIds += videoSong.id
        }
        val visitorData =
            if (forceRefresh) {
                runCatching { withTimeoutOrNull(900L) { GlobalYouTube.innerTube.fetchFreshVisitorData() } }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: GlobalYouTube.innerTube.visitorData?.takeIf { it.isNotBlank() }
            } else {
                GlobalYouTube.innerTube.visitorData?.takeIf { it.isNotBlank() }
                    ?: runCatching { withTimeoutOrNull(1_000L) { GlobalYouTube.innerTube.fetchFreshVisitorData() } }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
            }

        // Probe direct clients AND full PO-token StreamResolver IN PARALLEL from t=0 so official
        // Vevo/major-label MVs that lack tokenless HD MP4 never pay a serial 2s + 6.5s waterfall.
        // When a direct non-HLS HD A/V stream lands first, settle briefly and cancel StreamResolver.
        val directClients =
            listOf(
                YouTubeClient.VISIONOS_0_1,
                YouTubeClient.IOS_PRODUCER,
                YouTubeClient.ANDROID_VR_1_43_32,
                YouTubeClient.VISIONOS,
                YouTubeClient.IPADOS,
                YouTubeClient.IOS,
            )
        val clientPriority = directClients.withIndex().associate { (index, client) -> client.clientName to index }
        val (directVariants, resolverCandidates) =
            withContext(videoPlaybackDispatcher) {
                coroutineScope {
                    val resolverDeferred =
                        async {
                            resolveHeroStreamResolverCandidates(videoSong, forceRefresh = forceRefresh)
                        }
                    val channel = Channel<List<RankedHeroCandidate>>(directClients.size)
                    val jobs =
                        directClients.map { client ->
                            launch {
                                val found =
                                    try {
                                        withTimeoutOrNull(1_800L) {
                                            resolveDirectClientVideoVariants(client, videoSong.id, visitorData)
                                        }.orEmpty()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        emptyList()
                                    }
                                channel.trySend(found)
                            }
                        }
                    val collected = mutableListOf<RankedHeroCandidate>()
                    var completed = 0
                    var hdHitAt: TimeMark? = null
                    try {
                        while (completed < directClients.size) {
                            val waitMs =
                                hdHitAt?.let { (180L - it.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L) }
                                    ?: 1_800L
                            if (hdHitAt != null && waitMs == 0L) break
                            val batch = withTimeoutOrNull(waitMs) { channel.receive() } ?: break
                            completed++
                            collected += batch
                            // Do not let untokenized HLS (hardcoded 1080p) cut off MP4 clients or skip
                            // PO-token resolution: iOS HLS segments often return HTTP 403 on official MVs.
                            if (hdHitAt == null && batch.any { it.hasAudio && !it.isHls && it.height >= HERO_HD_MIN_HEIGHT }) {
                                hdHitAt = TimeSource.Monotonic.markNow()
                            }
                        }
                    } finally {
                        jobs.forEach { it.cancel() }
                        channel.close()
                    }
                    val hasDirectHdAv = collected.any { it.hasAudio && !it.isHls && it.height >= HERO_HD_MIN_HEIGHT }
                    val hasAnyDirectAv = collected.any { it.hasAudio }
                    val resolvedList =
                        try {
                            when {
                                !forceRefresh && hasDirectHdAv -> {
                                    if (resolverDeferred.isCompleted && !resolverDeferred.isCancelled) {
                                        runCatching { resolverDeferred.await() }.getOrDefault(emptyList())
                                    } else {
                                        resolverDeferred.cancel()
                                        emptyList()
                                    }
                                }

                                forceRefresh -> {
                                    withTimeoutOrNull(4_500L) { resolverDeferred.await() }.orEmpty()
                                }

                                hasAnyDirectAv -> {
                                    // Direct clients already returned HLS or SD progressive; allow only
                                    // a bounded extra wait for PO-token HD before starting playback.
                                    withTimeoutOrNull(1_600L) { resolverDeferred.await() }.orEmpty()
                                }

                                else -> {
                                    withTimeoutOrNull(4_500L) { resolverDeferred.await() }.orEmpty()
                                }
                            }
                        } finally {
                            if (resolverDeferred.isActive) resolverDeferred.cancel()
                        }
                    collected to resolvedList
                }
            }

        val rankedDirect =
            directVariants.sortedWith(
                compareBy<RankedHeroCandidate> { it.tier }
                    .thenByDescending { it.height }
                    .thenByDescending { it.isProgressive }
                    .thenByDescending { it.bitrate }
                    .thenBy { clientPriority[it.clientName] ?: Int.MAX_VALUE },
            )

        val ordered = mutableListOf<HeroPreviewStream>()
        val seen = mutableSetOf<Pair<String, String?>>()

        fun addStream(candidate: HeroPreviewStream) {
            if (!candidate.url.startsWith("http", ignoreCase = true)) return
            if (seen.add(candidate.url to candidate.audioUrl)) {
                ordered += candidate
            }
        }

        // On forceRefresh (automatic rescue or Retry after direct playback failed), prioritize fresh
        // PO-token/cipher StreamResolver candidates first, then HD direct MP4, then HLS/SD backups.
        if (forceRefresh) {
            resolverCandidates.filterNot { it.label.endsWith("_VIDEO_ONLY") }.forEach(::addStream)
            rankedDirect.filter { it.hasAudio && !it.isHls && it.height >= HERO_HD_MIN_HEIGHT }.forEach { addStream(it.stream) }
            rankedDirect.filter { it.hasAudio && it.isHls }.forEach { addStream(it.stream) }
            rankedDirect.filter { it.hasAudio && !it.isHls && it.height < HERO_HD_MIN_HEIGHT }.forEach { addStream(it.stream) }
            resolverCandidates.forEach(::addStream)
            rankedDirect.filter { !it.hasAudio }.forEach { addStream(it.stream) }
        } else {
            rankedDirect.filter { it.hasAudio && !it.isHls && it.height >= HERO_HD_MIN_HEIGHT }.forEach { addStream(it.stream) }
            resolverCandidates.filterNot { it.label.endsWith("_VIDEO_ONLY") }.forEach(::addStream)
            rankedDirect.filter { it.hasAudio && it.isHls }.forEach { addStream(it.stream) }
            rankedDirect.filter { it.hasAudio && !it.isHls && it.height < HERO_HD_MIN_HEIGHT }.forEach { addStream(it.stream) }
            resolverCandidates.forEach(::addStream)
            rankedDirect.filter { !it.hasAudio }.forEach { addStream(it.stream) }
        }

        val primary = ordered.firstOrNull() ?: return null
        Logger.d(
            "IosPlaybackController",
            "Resolved ${ordered.size} hero preview candidate(s) for ${videoSong.id} (primary=${primary.label}, refresh=$forceRefresh)",
        )
        return primary.copy(fallbacks = ordered.drop(1))
    }

    private data class RankedHeroCandidate(
        val tier: Int,
        val height: Int,
        val bitrate: Int = 0,
        val clientName: String,
        val hasAudio: Boolean,
        val isProgressive: Boolean,
        val isHls: Boolean = false,
        val stream: HeroPreviewStream,
    )

    private suspend fun resolveDirectClientVideoVariants(
        client: YouTubeClient,
        videoId: String,
        visitorData: String?,
    ): List<RankedHeroCandidate> =
        runCatching {
            val response =
                GlobalYouTube.innerTube
                    .player(client, videoId, requestVisitorData = visitorData)
                    .bodyAsJsonObjectLimited(4 * 1024 * 1024)
            val playabilityStatus =
                response["playabilityStatus"]
                    ?.jsonObject
                    ?.get("status")
                    ?.jsonPrimitive
                    ?.contentOrNull
            if (playabilityStatus != null && !playabilityStatus.equals("OK", ignoreCase = true)) {
                return@runCatching emptyList()
            }
            val streamingData = response["streamingData"]?.jsonObject ?: return@runCatching emptyList()
            val headers =
                buildMap {
                    put("User-Agent", client.userAgent)
                    if (client.clientName.startsWith("WEB", ignoreCase = true)) {
                        put("Origin", "https://music.youtube.com")
                        put("Referer", "https://music.youtube.com/")
                    }
                }
            val results = mutableListOf<RankedHeroCandidate>()

            // 1. Muxed progressive H.264 MP4 (formats array: e.g. itag 22 720p or tokenless itag 18 360p)
            var bestProgUrl: String? = null
            var bestProgHeight = 0
            var bestProgBitrate = -1
            streamingData["formats"]?.jsonArray?.forEach { entry ->
                val obj = entry as? JsonObject ?: return@forEach
                val fmtUrl =
                    obj["url"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: return@forEach
                val mime = obj["mimeType"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                if (!mime.startsWith("video/mp4")) return@forEach
                if (mime.contains("av01") || mime.contains("vp09") || mime.contains("vp9")) return@forEach
                val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 360
                val bitrate =
                    obj["bitrate"]?.jsonPrimitive?.intOrNull
                        ?: obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                        ?: 0
                val preferThis =
                    bestProgUrl == null ||
                        (bestProgHeight > 1080 && height <= 1080) ||
                        height in (bestProgHeight + 1)..1080 ||
                        (height == bestProgHeight && bitrate > bestProgBitrate)
                if (preferThis) {
                    bestProgUrl = fmtUrl
                    bestProgHeight = height
                    bestProgBitrate = bitrate
                }
            }
            bestProgUrl?.let { progUrl ->
                val progTier =
                    when {
                        bestProgHeight >= HERO_FULL_HD_HEIGHT -> 0
                        bestProgHeight >= HERO_HD_MIN_HEIGHT -> 1
                        else -> 3
                    }
                results +=
                    RankedHeroCandidate(
                        tier = progTier,
                        height = bestProgHeight,
                        bitrate = bestProgBitrate.coerceAtLeast(0),
                        clientName = client.clientName,
                        hasAudio = true,
                        isProgressive = true,
                        stream = HeroPreviewStream(progUrl, headers, label = "${client.clientName}_PROG_${bestProgHeight}p"),
                    )
            }

            // 2. Adaptive H.264 video/mp4 (up to 1080p) + highest-bitrate adaptive AAC audio/mp4
            var bestVideoUrl: String? = null
            var bestVideoHeight = 0
            var bestVideoBitrate = -1
            var bestAudioUrl: String? = null
            var bestAudioBitrate = -1
            streamingData["adaptiveFormats"]?.jsonArray?.forEach { entry ->
                val obj = entry as? JsonObject ?: return@forEach
                val fmtUrl =
                    obj["url"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: return@forEach
                val mime = obj["mimeType"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                if (mime.startsWith("video/mp4")) {
                    if (mime.contains("av01") || mime.contains("vp09") || mime.contains("vp9")) return@forEach
                    val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
                    val bitrate =
                        obj["bitrate"]?.jsonPrimitive?.intOrNull
                            ?: obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                            ?: 0
                    val preferThis =
                        height > 0 &&
                            (
                                bestVideoUrl == null ||
                                    (bestVideoHeight > 1080 && height <= 1080) ||
                                    height in (bestVideoHeight + 1)..1080 ||
                                    (height == bestVideoHeight && bitrate > bestVideoBitrate)
                            )
                    if (preferThis) {
                        bestVideoUrl = fmtUrl
                        bestVideoHeight = height
                        bestVideoBitrate = bitrate
                    }
                } else if (mime.startsWith("audio/mp4")) {
                    if (mime.contains("opus") || mime.contains("ec-3") || mime.contains("ac-3")) return@forEach
                    val bitrate =
                        obj["bitrate"]?.jsonPrimitive?.intOrNull
                            ?: obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                            ?: 0
                    if (bestAudioUrl == null || bitrate > bestAudioBitrate) {
                        bestAudioUrl = fmtUrl
                        bestAudioBitrate = bitrate
                    }
                }
            }
            val adaptiveVideo = bestVideoUrl
            if (adaptiveVideo != null) {
                val adaptiveAudio = bestAudioUrl
                if (adaptiveAudio != null) {
                    val adaptiveTier =
                        when {
                            bestVideoHeight >= HERO_FULL_HD_HEIGHT -> 0
                            bestVideoHeight >= HERO_HD_MIN_HEIGHT -> 1
                            else -> 3
                        }
                    results +=
                        RankedHeroCandidate(
                            tier = adaptiveTier,
                            height = bestVideoHeight,
                            bitrate = bestVideoBitrate.coerceAtLeast(0),
                            clientName = client.clientName,
                            hasAudio = true,
                            isProgressive = false,
                            stream =
                                HeroPreviewStream(
                                    url = adaptiveVideo,
                                    headers = headers,
                                    audioUrl = adaptiveAudio,
                                    label = "${client.clientName}_ADAPT_${bestVideoHeight}p",
                                ),
                        )
                } else {
                    results +=
                        RankedHeroCandidate(
                            tier = 4,
                            height = bestVideoHeight,
                            bitrate = bestVideoBitrate.coerceAtLeast(0),
                            clientName = client.clientName,
                            hasAudio = false,
                            isProgressive = false,
                            stream =
                                HeroPreviewStream(
                                    url = adaptiveVideo,
                                    headers = headers,
                                    label = "${client.clientName}_VIDEO_ONLY_${bestVideoHeight}p",
                                ),
                        )
                }
            }

            // 3. Native Apple HLS manifest (muxed A/V; tried after adaptive MP4 because untokenized
            // iOS HLS segments frequently return HTTP 403 on Vevo/major-label official videos)
            val hlsUrl =
                streamingData["hlsManifestUrl"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf { it.startsWith("http", ignoreCase = true) }
            if (hlsUrl != null) {
                results +=
                    RankedHeroCandidate(
                        tier = 2,
                        height = 1080,
                        clientName = client.clientName,
                        hasAudio = true,
                        isProgressive = false,
                        isHls = true,
                        stream = HeroPreviewStream(hlsUrl, headers, label = "${client.clientName}_HLS"),
                    )
            }

            results
        }.getOrDefault(emptyList())

    private suspend fun resolveHeroStreamResolverCandidates(
        videoSong: SongItem,
        forceRefresh: Boolean,
    ): List<HeroPreviewStream> =
        withContext(videoPlaybackDispatcher) {
            val resolved = mutableListOf<HeroPreviewStream>()

            val canCaptureAudio = audioStorage?.playbackCache != null

            fun appendResource(resource: PlaybackResource?) {
                val normalized = normalizeIosPlayableVideoResource(resource) ?: return
                val videoUrl = normalized.videoUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return
                val label = "${normalized.clientName}_${normalized.profileId}"
                if (normalized.hasMuxedAudioTrack()) {
                    resolved += HeroPreviewStream(videoUrl, normalized.headers, label = label)
                    return
                }
                val audioMime = normalized.mimeType.orEmpty().lowercase()
                val audioCodecs = normalized.codecs.orEmpty().lowercase()
                val directAudioOk =
                    !normalized.requiresIosAudioCapture &&
                        normalized.url.startsWith("http", ignoreCase = true) &&
                        normalized.url != videoUrl &&
                        !audioMime.contains("webm") &&
                        (!audioCodecs.contains("opus") || iosOpusRemuxSupported)
                val rangeAacCaptureOk =
                    canCaptureAudio &&
                        normalized.requiresIosAudioCapture &&
                        !normalized.isSabr &&
                        !normalized.isWebmOpus() &&
                        normalized.url.startsWith("http", ignoreCase = true) &&
                        normalized.url != videoUrl
                val slowCaptureOk =
                    canCaptureAudio &&
                        normalized.requiresIosAudioCapture &&
                        (!normalized.isWebmOpus() || iosOpusRemuxSupported) &&
                        (normalized.isSabr || (normalized.url.startsWith("http", ignoreCase = true) && normalized.url != videoUrl))
                when {
                    directAudioOk -> {
                        resolved += HeroPreviewStream(videoUrl, normalized.headers, audioUrl = normalized.url, label = label)
                    }

                    rangeAacCaptureOk -> {
                        resolved +=
                            HeroPreviewStream(
                                url = videoUrl,
                                headers = normalized.headers,
                                audioUrl = normalized.url,
                                label = "${label}_RANGE",
                                audioResource = normalized,
                            )
                    }

                    slowCaptureOk -> {
                        val audioKey = normalized.url.ifBlank { "sabr://${normalized.videoId}/${normalized.profileId}" }
                        resolved +=
                            HeroPreviewStream(
                                url = videoUrl,
                                headers = normalized.headers,
                                audioUrl = audioKey,
                                label = "${label}_CAPTURE",
                                audioResource = normalized,
                            )
                    }

                    else -> {
                        // Still allow silent video framing if companion audio cannot be captured.
                        resolved += HeroPreviewStream(videoUrl, normalized.headers, label = "${label}_VIDEO_ONLY")
                    }
                }
            }

            val directHints =
                videoSong
                    .toContentHints(wantVideo = true)
                    .withIosAudioCapabilities(
                        allowHls = true,
                        allowSabr = false,
                        allowBoundedRange = canCaptureAudio,
                    ).withStreamCapabilities(allowProgressive = true)
            val producerHints =
                videoSong
                    .toContentHints(wantVideo = true)
                    .copy(playbackClientOverrideId = "IOS_PRODUCER")
                    .withIosAudioCapabilities(
                        allowHls = false,
                        allowSabr = false,
                        allowBoundedRange = canCaptureAudio,
                    ).withStreamCapabilities(allowProgressive = true)
            val (primary, producer) =
                coroutineScope {
                    val channel = Channel<Pair<Int, PlaybackResource?>>(2)
                    val primaryJob =
                        launch {
                            val result =
                                try {
                                    withTimeoutOrNull(5_000L) {
                                        if (forceRefresh || videoSong.id in failedVideoResourceIds) {
                                            resolver.refresh(videoSong.id, directHints, AudioQuality.MP4, videoSong)
                                        } else {
                                            resolver.resolve(videoSong.id, directHints, AudioQuality.MP4, videoSong)
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            channel.trySend(0 to result)
                        }
                    val producerJob =
                        launch {
                            val result =
                                try {
                                    withTimeoutOrNull(4_000L) {
                                        if (forceRefresh) {
                                            resolver.refresh(videoSong.id, producerHints, AudioQuality.MP4, videoSong)
                                        } else {
                                            resolver.resolve(videoSong.id, producerHints, AudioQuality.MP4, videoSong)
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            channel.trySend(1 to result)
                        }
                    var primaryRes: PlaybackResource? = null
                    var producerRes: PlaybackResource? = null
                    var completed = 0
                    var hitAt: TimeMark? = null
                    try {
                        while (completed < 2) {
                            val waitMs =
                                hitAt?.let { (350L - it.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L) }
                                    ?: 5_000L
                            if (hitAt != null && waitMs == 0L) break
                            val (slot, res) = withTimeoutOrNull(waitMs) { channel.receive() } ?: break
                            completed++
                            if (slot == 0) primaryRes = res else producerRes = res
                            if (hitAt == null && normalizeIosPlayableVideoResource(res) != null) {
                                hitAt = TimeSource.Monotonic.markNow()
                            }
                        }
                    } finally {
                        primaryJob.cancel()
                        producerJob.cancel()
                        channel.close()
                    }
                    primaryRes to producerRes
                }
            appendResource(primary)
            appendResource(producer)
            resolved
        }

    /**
     * Resolves an ordered fallback ladder of AVPlayer-playable audio streams for silent Canvas
     * previews: local cached file first (preserving Opus-MP4 caches), then PO-token StreamResolver
     * AAC/HLS (including bounded-range streams via [IosPlaybackCache]) raced in parallel with fast
     * direct-client AAC/progressive/HLS variants, and finally full [resolveAudioResource] parity
     * (SABR / Opus-to-MP4 remux via [IosPlaybackCache]) so Canvas audio matches main playback.
     */
    suspend fun resolveHeroPreviewAudioStream(
        song: SongItem,
        forceRefresh: Boolean = false,
    ): HeroPreviewAudioStream? {
        if (!forceRefresh) {
            val cached =
                try {
                    audioStorage?.getCachedPlaybackResource(song, allowOpusRemux = iosOpusRemuxSupported)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
            if (cached != null && !cached.requiresIosAudioCapture && cached.url.isNotBlank()) {
                return HeroPreviewAudioStream(url = cached.url, headers = cached.headers, label = "LOCAL_CACHE")
            }
        }
        val canCaptureAudio = audioStorage?.playbackCache != null
        val visitorData =
            if (forceRefresh) {
                runCatching { withTimeoutOrNull(2_000L) { GlobalYouTube.innerTube.fetchFreshVisitorData() } }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: GlobalYouTube.innerTube.visitorData?.takeIf { it.isNotBlank() }
            } else {
                GlobalYouTube.innerTube.visitorData?.takeIf { it.isNotBlank() }
                    ?: runCatching { withTimeoutOrNull(2_000L) { GlobalYouTube.innerTube.fetchFreshVisitorData() } }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
            }
        val directClients =
            listOf(
                YouTubeClient.VISIONOS_0_1,
                YouTubeClient.IOS_PRODUCER,
                YouTubeClient.ANDROID_VR_1_43_32,
                YouTubeClient.VISIONOS,
                YouTubeClient.IPADOS,
                YouTubeClient.IOS,
            )
        val clientPriority = directClients.withIndex().associate { (index, client) -> client.clientName to index }

        val (resolverAac, directAudio) =
            withContext(videoPlaybackDispatcher) {
                coroutineScope {
                    val aacDeferred =
                        async {
                            try {
                                withTimeoutOrNull(7_500L) {
                                    resolveIosAudioResource(
                                        quality = AudioQuality.MP4,
                                        refresh = forceRefresh,
                                        forceAac = true,
                                        allowOpusRemux = false,
                                    ) { requestedQuality, isRefresh, allowHls ->
                                        val hints =
                                            song.toContentHints(wantVideo = false).withIosAudioCapabilities(
                                                allowHls = allowHls,
                                                allowSabr = false,
                                                allowBoundedRange = canCaptureAudio,
                                            )
                                        if (!isRefresh) {
                                            resolver.resolve(song.id, hints, requestedQuality, song)
                                        } else {
                                            resolver.resolveRemote(song.id, hints, requestedQuality, song, refresh = true)
                                        }
                                    }
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                null
                            }
                        }
                    val directDeferred =
                        async {
                            coroutineScope {
                                val channel = Channel<List<RankedHeroAudioCandidate>>(directClients.size)
                                val jobs =
                                    directClients.map { client ->
                                        launch {
                                            val found =
                                                try {
                                                    withTimeoutOrNull(2_500L) {
                                                        resolveDirectClientAudioVariants(client, song.id, visitorData)
                                                    }.orEmpty()
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (_: Exception) {
                                                    emptyList()
                                                }
                                            channel.trySend(found)
                                        }
                                    }
                                val collected = mutableListOf<RankedHeroAudioCandidate>()
                                var completed = 0
                                var aacHitAt: TimeMark? = null
                                try {
                                    while (completed < directClients.size) {
                                        val waitMs =
                                            aacHitAt?.let { (250L - it.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L) }
                                                ?: 2_500L
                                        if (aacHitAt != null && waitMs == 0L) break
                                        val batch = withTimeoutOrNull(waitMs) { channel.receive() } ?: break
                                        completed++
                                        collected += batch
                                        if (aacHitAt == null && batch.any { it.tier == 0 }) {
                                            aacHitAt = TimeSource.Monotonic.markNow()
                                        }
                                    }
                                } finally {
                                    jobs.forEach { it.cancel() }
                                    channel.close()
                                }
                                collected
                            }
                        }
                    aacDeferred.await() to directDeferred.await()
                }
            }

        val fullFallback: PlaybackResource? =
            if (canCaptureAudio && (resolverAac == null || forceRefresh)) {
                try {
                    withContext(videoPlaybackDispatcher) {
                        withTimeoutOrNull(9_000L) {
                            resolveAudioResource(song, skipCachedAudio = forceRefresh, refresh = forceRefresh)
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

        val rankedDirect =
            directAudio.sortedWith(
                compareBy<RankedHeroAudioCandidate> { it.tier }
                    .thenByDescending { it.bitrate }
                    .thenBy { clientPriority[it.clientName] ?: Int.MAX_VALUE },
            )

        val ordered = mutableListOf<HeroPreviewAudioStream>()
        val seen = mutableSetOf<String>()

        fun addAudio(candidate: HeroPreviewAudioStream) {
            val key = candidate.candidateKey()
            if (key.isBlank()) return
            if (seen.add(key)) ordered += candidate
        }

        fun PlaybackResource.toHeroAudioCandidate(suffix: String = ""): HeroPreviewAudioStream? {
            if (requiresIosAudioCapture) {
                if (!canCaptureAudio) return null
                if (isWebmOpus() && !iosOpusRemuxSupported) return null
                val candidateUrl = url.ifBlank { networkUrl.orEmpty() }
                if (!isSabr && !candidateUrl.startsWith("http", ignoreCase = true)) return null
                return HeroPreviewAudioStream(
                    url = candidateUrl.ifBlank { "sabr://$videoId/$profileId" },
                    headers = headers,
                    label = "${clientName}_${profileId}$suffix",
                    resource = this,
                )
            }
            if (url.isBlank()) return null
            return HeroPreviewAudioStream(
                url = url,
                headers = headers,
                label = "${clientName}_${profileId}$suffix",
            )
        }

        val aacCandidate = resolverAac?.toHeroAudioCandidate()
        val fullCandidate = fullFallback?.toHeroAudioCandidate(suffix = "_FULL")
        if (aacCandidate != null && aacCandidate.resource == null) addAudio(aacCandidate)
        if (aacCandidate != null && aacCandidate.resource != null) addAudio(aacCandidate)
        if (forceRefresh && fullCandidate != null) addAudio(fullCandidate)
        rankedDirect.forEach { addAudio(it.stream) }
        if (!forceRefresh && fullCandidate != null) addAudio(fullCandidate)

        val primary = ordered.firstOrNull() ?: return null
        Logger.d(
            "IosPlaybackController",
            "Resolved ${ordered.size} hero canvas audio candidate(s) for ${song.id} " +
                "(primary=${primary.label}, refresh=$forceRefresh)",
        )
        return primary.copy(fallbacks = ordered.drop(1))
    }

    private data class RankedHeroAudioCandidate(
        val tier: Int,
        val bitrate: Int,
        val clientName: String,
        val stream: HeroPreviewAudioStream,
    )

    private suspend fun resolveDirectClientAudioVariants(
        client: YouTubeClient,
        videoId: String,
        visitorData: String?,
    ): List<RankedHeroAudioCandidate> =
        runCatching {
            val response =
                GlobalYouTube.innerTube
                    .player(client, videoId, requestVisitorData = visitorData)
                    .bodyAsJsonObjectLimited(4 * 1024 * 1024)
            val playabilityStatus =
                response["playabilityStatus"]
                    ?.jsonObject
                    ?.get("status")
                    ?.jsonPrimitive
                    ?.contentOrNull
            if (playabilityStatus != null && !playabilityStatus.equals("OK", ignoreCase = true)) {
                return@runCatching emptyList()
            }
            val streamingData = response["streamingData"]?.jsonObject ?: return@runCatching emptyList()
            val headers =
                buildMap {
                    put("User-Agent", client.userAgent)
                    if (client.clientName.startsWith("WEB", ignoreCase = true)) {
                        put("Origin", "https://music.youtube.com")
                        put("Referer", "https://music.youtube.com/")
                    }
                }
            val results = mutableListOf<RankedHeroAudioCandidate>()

            // 1. Direct adaptive AAC audio/mp4 (smallest download, instant seek, zero video decode overhead)
            var bestAudioUrl: String? = null
            var bestAudioBitrate = -1
            streamingData["adaptiveFormats"]?.jsonArray?.forEach { entry ->
                val obj = entry as? JsonObject ?: return@forEach
                val fmtUrl =
                    obj["url"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: return@forEach
                val mime = obj["mimeType"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                if (!mime.startsWith("audio/mp4")) return@forEach
                if (mime.contains("opus") || mime.contains("ec-3") || mime.contains("ac-3")) return@forEach
                val bitrate =
                    obj["bitrate"]?.jsonPrimitive?.intOrNull
                        ?: obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                        ?: 0
                if (bestAudioUrl == null || bitrate > bestAudioBitrate) {
                    bestAudioUrl = fmtUrl
                    bestAudioBitrate = bitrate
                }
            }
            bestAudioUrl?.let { audioUrl ->
                results +=
                    RankedHeroAudioCandidate(
                        tier = 0,
                        bitrate = bestAudioBitrate.coerceAtLeast(0),
                        clientName = client.clientName,
                        stream = HeroPreviewAudioStream(audioUrl, headers, label = "${client.clientName}_AAC"),
                    )
            }

            // 2. Tokenless muxed progressive MP4 (AVPlayer extracts the AAC audio track cleanly)
            var bestProgUrl: String? = null
            var bestProgBitrate = Int.MAX_VALUE
            streamingData["formats"]?.jsonArray?.forEach { entry ->
                val obj = entry as? JsonObject ?: return@forEach
                val fmtUrl =
                    obj["url"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: return@forEach
                val mime = obj["mimeType"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                if (!mime.startsWith("video/mp4")) return@forEach
                if (mime.contains("av01") || mime.contains("vp09") || mime.contains("vp9")) return@forEach
                val bitrate =
                    obj["bitrate"]?.jsonPrimitive?.intOrNull
                        ?: obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                        ?: 0
                if (bestProgUrl == null || (bitrate in 1 until bestProgBitrate)) {
                    bestProgUrl = fmtUrl
                    bestProgBitrate = bitrate
                }
            }
            bestProgUrl?.let { progUrl ->
                results +=
                    RankedHeroAudioCandidate(
                        tier = 1,
                        bitrate = if (bestProgBitrate == Int.MAX_VALUE) 0 else bestProgBitrate,
                        clientName = client.clientName,
                        stream = HeroPreviewAudioStream(progUrl, headers, label = "${client.clientName}_PROG_AUDIO"),
                    )
            }

            // 3. Native HLS manifest fallback
            val hlsUrl =
                streamingData["hlsManifestUrl"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf { it.startsWith("http", ignoreCase = true) }
            if (hlsUrl != null) {
                results +=
                    RankedHeroAudioCandidate(
                        tier = 2,
                        bitrate = 0,
                        clientName = client.clientName,
                        stream = HeroPreviewAudioStream(hlsUrl, headers, label = "${client.clientName}_HLS_AUDIO"),
                    )
            }

            results
        }.getOrDefault(emptyList())

    private fun PlaybackResource.isHlsStream(): Boolean {
        val video = videoUrl.orEmpty()
        val mime = mimeType.orEmpty().lowercase()
        val videoMime = videoMimeType.orEmpty().lowercase()
        return mime.contains("mpegurl") ||
            videoMime.contains("mpegurl") ||
            video.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
    }

    private fun PlaybackResource.hasMuxedAudioTrack(): Boolean {
        val video = videoUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return false
        if (isHlsStream()) return true
        if (url != video) return false
        return profileId.endsWith("_PROGRESSIVE") || mimeType.orEmpty().startsWith("video/", ignoreCase = true)
    }

    private suspend fun resolveMusicVideoBundle(song: SongItem): PrewarmedMusicVideo? {
        val resolvedVideo =
            if (song.isVideoSong || song.isPodcast) {
                MusicVideoResult.Found(song.id)
            } else {
                withContext(videoPlaybackDispatcher) { musicVideoResolver.resolveMusicVideo(song) } as? MusicVideoResult.Found
            }
        val targetVideoId = resolvedVideo?.videoId ?: song.id
        val videoSong =
            if (targetVideoId == song.id) {
                if (song.isVideoSong) song else song.copy(musicVideoType = MUSIC_VIDEO_TYPE_OMV)
            } else {
                val fetched =
                    withContext(videoPlaybackDispatcher) {
                        videoSongLookup?.invoke(targetVideoId)
                            ?: repository().getSongMetadata(targetVideoId)
                    }
                val base = fetched ?: song.copy(id = targetVideoId, endpointParams = null)
                if (base.isVideoSong) base else base.copy(musicVideoType = MUSIC_VIDEO_TYPE_OMV)
            }

        var candidates = withContext(videoPlaybackDispatcher) { resolveIosVideoCandidates(videoSong) }
        var usedOriginalSongFallback = false
        if (candidates.isEmpty() && videoSong.id != song.id) {
            val fallbackSong = if (song.isVideoSong) song else song.copy(musicVideoType = MUSIC_VIDEO_TYPE_OMV)
            candidates = withContext(videoPlaybackDispatcher) { resolveIosVideoCandidates(fallbackSong) }
            usedOriginalSongFallback = candidates.isNotEmpty()
        }
        val primary = candidates.firstOrNull()
        if (primary == null || !primary.hasDirectVideo) return null
        val positionMap =
            if (usedOriginalSongFallback) {
                null
            } else {
                resolvedVideo?.positionMap ?: primary.musicVideoPositionMap
            }
        val counterpartVideoId = if (usedOriginalSongFallback) null else videoSong.id.takeIf { it != song.id }
        val normalizedCandidates =
            candidates.map { candidate ->
                candidate.copy(
                    videoId = song.id,
                    musicVideoId = counterpartVideoId,
                    musicVideoPositionMap = positionMap,
                )
            }
        return PrewarmedMusicVideo(
            songId = song.id,
            candidates = normalizedCandidates,
            positionMap = positionMap,
            createdAtMs = Clock.System.now().toEpochMilliseconds(),
        )
    }

    private fun startMusicVideoPrewarm(
        song: SongItem,
        immediate: Boolean = false,
    ) {
        if (!Settings.shared.musicVideoPlaybackEnabled || guestLocked) return
        if (song.isLocal || song.isUploaded || song.id.startsWith("local_")) return
        if (prewarmedVideoIfFresh(song.id) != null) return
        if (videoPrewarmSongId == song.id && videoPrewarmJob?.isActive == true && (!immediate || videoPrewarmDeferred != null)) return
        videoPrewarmJob?.cancel()
        videoPrewarmDeferred?.cancel()
        videoPrewarmDeferred = null
        videoPrewarmSongId = song.id
        videoPrewarmJob =
            scope.launch {
                if (!immediate) {
                    // Let the primary audio stream settle first so speculative MV extraction and
                    // muted video AVPlayer buffering don't compete with initial audio playback.
                    delay(IOS_MV_PREWARM_SETTLE_DELAY_MS)
                    if (player.currentSong.value?.id != song.id) return@launch
                    if (player.isWaitingToPlay.value) {
                        withTimeoutOrNull(4_000L) { player.isWaitingToPlay.first { !it } }
                        if (player.currentSong.value?.id != song.id) return@launch
                    }
                }
                val deferred = CompletableDeferred<PrewarmedMusicVideo?>()
                videoPrewarmDeferred = deferred
                try {
                    val bundle = resolveMusicVideoBundle(song)
                    if (player.currentSong.value?.id == song.id && bundle != null) {
                        prewarmedVideo = bundle
                        // Pre-buffer AVPlayerItem (muted & paused) so tapping the Video button
                        // enters video mode instantly with Frame 1 already decoded.
                        val primary = bundle.candidates.firstOrNull()
                        val primaryUrl = primary?.videoUrl
                        if (primaryUrl != null && !isVideoModeActive.value) {
                            val surface = musicVideoSurfacePlayer(primaryUrl, primary.headers)
                            val pos = currentLivePositionMs()
                            val mappedPos = bundle.positionMap?.mapPosition(pos) ?: pos
                            surface.prewarmAt(mappedPos)
                        }
                    }
                    deferred.complete(bundle)
                } catch (e: CancellationException) {
                    deferred.cancel(e)
                    throw e
                } catch (e: Exception) {
                    Logger.d("IosPlaybackController", "Background MV prewarm skipped id=${song.id}: ${e::class.simpleName}")
                    deferred.complete(null)
                }
            }
    }

    private suspend fun applyResolvedMusicVideoBundle(
        song: SongItem,
        bundle: PrewarmedMusicVideo,
        requestId: Long,
    ) {
        val primary = bundle.candidates.firstOrNull()
        if (primary == null || !primary.hasDirectVideo) {
            _videoModeError.value = "NO_VIDEO"
            return
        }
        videoAudioRestoreJob?.cancel()
        videoAudioRestoreJob = null
        videoFallbackCandidates.clear()
        videoFallbackSongId = song.id
        bundle.candidates.drop(1).forEach { videoFallbackCandidates.addLast(it) }

        val needsCounterpartAudioSwitch =
            primary.musicVideoId != null &&
                player.currentPlaybackResource.value?.musicVideoId != primary.musicVideoId

        if (needsCounterpartAudioSwitch) {
            val currentAudio = player.currentPlaybackResource.value
            if (originalAudioBackup?.songId != song.id && currentAudio != null && currentAudio.musicVideoId == null) {
                originalAudioBackup = OriginalAudioBackup(song.id, currentAudio, bundle.positionMap)
            }
            var activeCandidate: PlaybackResource? = null
            val attempts = listOf(primary) + bundle.candidates.drop(1)
            for (candidate in attempts) {
                if (requestId != videoModeRequestId || player.currentSong.value?.id != song.id) return
                val switched = switchToMusicVideoAudio(song, candidate, bundle.positionMap, requestId)
                if (switched) {
                    activeCandidate = candidate
                    videoFallbackCandidates.clear()
                    val idx = attempts.indexOf(candidate)
                    attempts.drop(idx + 1).forEach { videoFallbackCandidates.addLast(it) }
                    break
                }
            }
            if (requestId != videoModeRequestId || player.currentSong.value?.id != song.id) return
            val selected = activeCandidate
            if (selected == null) {
                if (originalAudioBackup?.songId == song.id) originalAudioBackup = null
                _videoModeError.value = "NO_VIDEO"
                return
            }
            isUsingVideoAudioTrack.value = true
            videoPositionMap.value = bundle.positionMap
            videoPlaybackResource.value = selected
            failedVideoResourceIds -= (selected.musicVideoId ?: selected.videoId)
            _videoModeError.value = null
            isVideoResolving.value = false
            isVideoModeActive.value = true
            return
        }

        // Track is already a music video (or counterpart audio is already loaded).
        isUsingVideoAudioTrack.value = true
        videoPositionMap.value = bundle.positionMap
        videoPlaybackResource.value = primary
        failedVideoResourceIds -= (primary.musicVideoId ?: primary.videoId)
        _videoModeError.value = null
        isVideoResolving.value = false
        isVideoModeActive.value = true
    }

    private suspend fun switchToMusicVideoAudio(
        song: SongItem,
        candidate: PlaybackResource,
        positionMap: CounterpartPositionMap?,
        requestId: Long,
    ): Boolean {
        val switchedInBg =
            player.replacePlaybackResourceInBackground(
                song = song,
                resource = candidate,
                shouldCommit = { requestId == videoModeRequestId && player.currentSong.value?.id == song.id },
                mapPosition = { studioPos -> positionMap?.mapPosition(studioPos) ?: studioPos },
                preferResourceDuration = true,
                leadMs = 450L,
            )
        if (switchedInBg) return true
        if (requestId != videoModeRequestId || player.currentSong.value?.id != song.id) return false
        val currentStudioPos = player.currentPositionMs()
        val mappedMvPos = positionMap?.mapPosition(currentStudioPos) ?: currentStudioPos
        return player.replacePlaybackResourceAt(
            song = song,
            resource = candidate,
            positionMs = mappedMvPos,
            preferResourceDuration = true,
        )
    }

    private fun restoreOriginalAudioAfterVideoMode() {
        val backup = originalAudioBackup ?: return
        val song =
            player.currentSong.value?.takeIf { it.id == backup.songId } ?: run {
                originalAudioBackup = null
                return
            }
        originalAudioBackup = null
        videoAudioRestoreJob?.cancel()
        videoAudioRestoreJob =
            scope.launch {
                val restoredInBg =
                    player.replacePlaybackResourceInBackground(
                        song = song,
                        resource = backup.resource,
                        shouldCommit = { !isVideoModeActive.value && player.currentSong.value?.id == backup.songId },
                        mapPosition = { mvPos -> backup.positionMap?.reversed()?.mapPosition(mvPos) ?: mvPos },
                        preferResourceDuration = false,
                        leadMs = 450L,
                    )
                if (!restoredInBg && !isVideoModeActive.value && player.currentSong.value?.id == backup.songId) {
                    val mvPos = player.currentPositionMs()
                    val mappedStudioPos = backup.positionMap?.reversed()?.mapPosition(mvPos) ?: mvPos
                    player.replacePlaybackResourceAt(
                        song = song,
                        resource = backup.resource,
                        positionMs = mappedStudioPos,
                        preferResourceDuration = false,
                    )
                }
            }
    }

    private fun normalizeIosPlayableVideoResource(resource: PlaybackResource?): PlaybackResource? {
        if (resource == null) return null
        val mime = resource.videoMimeType.orEmpty().lowercase()
        val codecs = resource.videoCodecs.orEmpty().lowercase()
        val isUnsupportedWebm = mime.contains("webm") || codecs.contains("vp9") || codecs.contains("vp09") || codecs.contains("av01")
        val audioMime = resource.mimeType.orEmpty().lowercase()
        val hasPlayableAudio =
            resource.url.startsWith("http", ignoreCase = true) &&
                (
                    resource.url != resource.videoUrl ||
                        resource.isMuxedProgressive ||
                        audioMime.contains("mpegurl") ||
                        resource.profileId.endsWith("_PROGRESSIVE")
                )
        if (resource.hasDirectVideo && !isUnsupportedWebm && hasPlayableAudio) {
            return resource
        }
        val muxedFallbackUrl =
            resource.url.takeIf {
                it.startsWith("http", ignoreCase = true) &&
                    (
                        resource.isMuxedProgressive ||
                            audioMime.contains("mpegurl") ||
                            (audioMime.startsWith("video/mp4") && resource.profileId.endsWith("_PROGRESSIVE"))
                    )
            }
        return muxedFallbackUrl?.let { resource.copy(videoUrl = it) }
    }

    private suspend fun resolveDirectClientVideo(
        client: YouTubeClient,
        videoId: String,
        visitorData: String?,
        requireMuxed: Boolean = false,
    ): PlaybackResource? =
        runCatching {
            val response =
                GlobalYouTube.innerTube
                    .player(client, videoId, requestVisitorData = visitorData)
                    .bodyAsJsonObjectLimited(4 * 1024 * 1024)
            val playabilityStatus =
                response["playabilityStatus"]
                    ?.jsonObject
                    ?.get("status")
                    ?.jsonPrimitive
                    ?.contentOrNull
            if (playabilityStatus != null && !playabilityStatus.equals("OK", ignoreCase = true)) {
                return@runCatching null
            }
            val streamingData = response["streamingData"]?.jsonObject ?: return@runCatching null
            val durationSeconds =
                response["videoDetails"]
                    ?.jsonObject
                    ?.get("lengthSeconds")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.toLongOrNull()
            val headers =
                buildMap {
                    put("User-Agent", client.userAgent)
                    if (client.clientName.startsWith("WEB", ignoreCase = true)) {
                        put("Origin", "https://music.youtube.com")
                        put("Referer", "https://music.youtube.com/")
                    }
                }

            // 1. Prefer adaptive H.264 MP4 up to 1080p paired with the MV's own adaptive AAC audio/mp4
            // (both from the exact same mvVideoId -> guaranteed 100% lip-sync & full EQ/VocalControl tap).
            // Standalone previews pass requireMuxed = true to pick self-contained HLS / progressive streams.
            if (!requireMuxed) {
                var bestAdaptiveVideoUrl: String? = null
                var bestAdaptiveHeight = 0
                var bestAdaptiveWidth: Int? = null
                var bestAdaptiveAudioUrl: String? = null
                var bestAdaptiveAudioBitrate = -1
                streamingData["adaptiveFormats"]?.jsonArray?.forEach { entry ->
                    val obj = entry as? JsonObject ?: return@forEach
                    val fmtUrl =
                        obj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http", ignoreCase = true) }
                            ?: return@forEach
                    val mimeType =
                        obj["mimeType"]
                            ?.jsonPrimitive
                            ?.contentOrNull
                            ?.lowercase()
                            .orEmpty()
                    if (mimeType.startsWith("video/mp4")) {
                        if (mimeType.contains("av01") || mimeType.contains("vp09") || mimeType.contains("vp9")) return@forEach
                        val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
                        val width = obj["width"]?.jsonPrimitive?.intOrNull
                        if (height in (bestAdaptiveHeight + 1)..1080 || (bestAdaptiveVideoUrl == null && height > 0)) {
                            bestAdaptiveVideoUrl = fmtUrl
                            bestAdaptiveHeight = height
                            bestAdaptiveWidth = width
                        }
                    } else if (mimeType.startsWith("audio/mp4")) {
                        val bitrate =
                            obj["bitrate"]?.jsonPrimitive?.intOrNull
                                ?: obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                                ?: 0
                        if (bestAdaptiveAudioUrl == null || bitrate > bestAdaptiveAudioBitrate) {
                            bestAdaptiveAudioUrl = fmtUrl
                            bestAdaptiveAudioBitrate = bitrate
                        }
                    }
                }
                val adaptiveVideoUrl = bestAdaptiveVideoUrl
                val adaptiveAudioUrl = bestAdaptiveAudioUrl
                if (adaptiveVideoUrl != null && adaptiveAudioUrl != null) {
                    return@runCatching PlaybackResource(
                        videoId = videoId,
                        url = adaptiveAudioUrl,
                        videoUrl = adaptiveVideoUrl,
                        headers = headers,
                        loudnessDb = null,
                        expiresAt = null,
                        mimeType = "audio/mp4",
                        videoMimeType = "video/mp4",
                        videoCodecs = "avc1",
                        videoWidth = bestAdaptiveWidth,
                        videoHeight = bestAdaptiveHeight.takeIf { it > 0 },
                        clientName = client.clientName,
                        profileId = "${client.clientName}_MP4_DIRECT",
                        durationSeconds = durationSeconds,
                        requireBoundedRange = false,
                    )
                }
            }

            // 2. Native Apple HLS manifest if returned (muxed MV audio + video)
            val hlsUrl = streamingData["hlsManifestUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http", ignoreCase = true) }
            if (hlsUrl != null) {
                return@runCatching PlaybackResource(
                    videoId = videoId,
                    url = hlsUrl,
                    videoUrl = hlsUrl,
                    headers = headers,
                    loudnessDb = null,
                    expiresAt = null,
                    mimeType = "application/x-mpegURL",
                    videoMimeType = "application/x-mpegURL",
                    clientName = client.clientName,
                    profileId = "${client.clientName}_HLS_DIRECT",
                    durationSeconds = durationSeconds,
                    requireBoundedRange = false,
                )
            }

            // 3. Muxed progressive H.264 MP4 (e.g., itag 18 / 22 — contains both MV audio & video)
            var bestProgressiveUrl: String? = null
            var bestProgressiveHeight = 0
            var bestProgressiveWidth: Int? = null
            streamingData["formats"]?.jsonArray?.forEach { entry ->
                val obj = entry as? JsonObject ?: return@forEach
                val fmtUrl = obj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return@forEach
                val mimeType =
                    obj["mimeType"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?.lowercase()
                        .orEmpty()
                if (!mimeType.startsWith("video/mp4")) return@forEach
                if (mimeType.contains("av01") || mimeType.contains("vp09") || mimeType.contains("vp9")) return@forEach
                val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 360
                val width = obj["width"]?.jsonPrimitive?.intOrNull
                if (height in (bestProgressiveHeight + 1)..1080 || bestProgressiveUrl == null) {
                    bestProgressiveUrl = fmtUrl
                    bestProgressiveHeight = height
                    bestProgressiveWidth = width
                }
            }
            bestProgressiveUrl?.let { progUrl ->
                PlaybackResource(
                    videoId = videoId,
                    url = progUrl,
                    videoUrl = progUrl,
                    headers = headers,
                    loudnessDb = null,
                    expiresAt = null,
                    mimeType = "video/mp4",
                    videoMimeType = "video/mp4",
                    videoCodecs = "avc1",
                    videoWidth = bestProgressiveWidth,
                    videoHeight = bestProgressiveHeight.takeIf { it > 0 },
                    clientName = client.clientName,
                    profileId = "${client.clientName}_PROGRESSIVE",
                    durationSeconds = durationSeconds,
                    requireBoundedRange = false,
                )
            }
        }.getOrNull()

    private suspend fun resolveIosVideoCandidates(videoSong: SongItem): List<PlaybackResource> {
        val candidates = mutableListOf<PlaybackResource>()
        val seenUrls = mutableSetOf<String>()

        fun addCandidate(resource: PlaybackResource?) {
            val normalized = normalizeIosPlayableVideoResource(resource) ?: return
            val videoUrl = normalized.videoUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return
            if (seenUrls.add(videoUrl)) {
                candidates += normalized
            }
        }

        val visitorData =
            GlobalYouTube.innerTube.visitorData?.takeIf { it.isNotBlank() }
                ?: runCatching { GlobalYouTube.innerTube.fetchFreshVisitorData() }.getOrNull()?.takeIf { it.isNotBlank() }

        // Tier 1: Race the fastest tokenless Apple/progressive H.264 clients IN PARALLEL
        // (VISIONOS_0_1 gives HD H.264 MP4; IOS_PRODUCER gives guaranteed tokenless itag 18 H.264 MP4;
        // ANDROID_VR_1_43_32 provides a fast HD backup) — cuts cold resolution from 3-5s to ~400ms.
        val parallelPrimaryClients =
            listOf(
                YouTubeClient.VISIONOS_0_1,
                YouTubeClient.IOS_PRODUCER,
                YouTubeClient.ANDROID_VR_1_43_32,
            )
        val primaryResults =
            coroutineScope {
                parallelPrimaryClients
                    .map { client ->
                        async { client to resolveDirectClientVideo(client, videoSong.id, visitorData) }
                    }.awaitAll()
            }
        var hasHdDirect = false
        for ((_, res) in primaryResults) {
            if (res != null) {
                addCandidate(res)
                if ((res.videoHeight ?: 0) >= 720 || res.videoMimeType.orEmpty().contains("mpegurl", ignoreCase = true)) {
                    hasHdDirect = true
                }
            }
        }
        // Only probe secondary Apple clients if the fast parallel tier found no HD direct stream.
        if (!hasHdDirect) {
            val secondaryClients =
                listOf(
                    YouTubeClient.VISIONOS,
                    YouTubeClient.IPADOS,
                    YouTubeClient.IOS,
                )
            val secondaryResults =
                coroutineScope {
                    secondaryClients
                        .map { client ->
                            async { resolveDirectClientVideo(client, videoSong.id, visitorData) }
                        }.awaitAll()
                }
            for (res in secondaryResults) {
                if (res != null) {
                    addCandidate(res)
                    if ((res.videoHeight ?: 0) >= 720 || res.videoMimeType.orEmpty().contains("mpegurl", ignoreCase = true)) {
                        hasHdDirect = true
                    }
                }
            }
        }

        // Tier 2: Full StreamResolver (WEB_REMIX / WEB_CREATOR / TVHTML5 / IOS_PRODUCER with cipher & PoToken)
        if (!hasHdDirect) {
            val hints =
                videoSong
                    .toContentHints(wantVideo = true)
                    .withIosAudioCapabilities(
                        allowHls = true,
                        allowSabr = false,
                        allowBoundedRange = true,
                    ).withStreamCapabilities(allowProgressive = true)
            val refreshFailedResource = videoSong.id in failedVideoResourceIds
            val resolvedResource =
                runCatching {
                    if (refreshFailedResource) {
                        resolver.refresh(videoSong.id, hints, AudioQuality.MP4, videoSong)
                    } else {
                        resolver.resolve(videoSong.id, hints, AudioQuality.MP4, videoSong)
                    }
                }.getOrNull()
            val normalized = normalizeIosPlayableVideoResource(resolvedResource)
            if (normalized != null) {
                // Prefer HD StreamResolver candidate ahead of 360p progressive fallback
                val videoUrl = normalized.videoUrl
                if (videoUrl != null && seenUrls.add(videoUrl)) {
                    if ((normalized.videoHeight ?: 0) >= 720 || normalized.videoMimeType.orEmpty().contains("mpegurl", ignoreCase = true)) {
                        candidates.add(0, normalized)
                    } else {
                        candidates.add(normalized)
                    }
                }
            }
        }

        // Tier 3: Explicit IOS_PRODUCER override through StreamResolver if still empty
        if (candidates.isEmpty()) {
            val producerHints =
                videoSong
                    .toContentHints(wantVideo = true)
                    .copy(playbackClientOverrideId = "IOS_PRODUCER")
                    .withIosAudioCapabilities(
                        allowHls = false,
                        allowSabr = false,
                        allowBoundedRange = true,
                    ).withStreamCapabilities(allowProgressive = true)
            val producerResource =
                runCatching {
                    resolver.resolve(videoSong.id, producerHints, AudioQuality.MP4, videoSong)
                }.getOrNull()
            addCandidate(producerResource)
        }

        return candidates
    }

    override fun setVideoMode(wantVideo: Boolean) {
        if (deviceConnectRemote?.isActive == true) return
        videoModeRequestId++
        val requestId = videoModeRequestId
        videoModeJob?.cancel()
        val pendingSong = pendingPlayback.value?.song
        if (pendingSong != null) {
            deferredVideoModeSongId =
                pendingSong.id.takeIf { wantVideo && Settings.shared.musicVideoPlaybackEnabled && !guestLocked }
            clearVideoMode()
            return
        }
        if (!wantVideo || !Settings.shared.musicVideoPlaybackEnabled || guestLocked) {
            deferredVideoModeSongId = null
            clearVideoMode(
                preservePrewarm = !wantVideo && Settings.shared.musicVideoPlaybackEnabled && !guestLocked,
                restoreAudio = true,
            )
            return
        }
        val song = player.currentSong.value
        if (song == null || song.isLocal || song.isUploaded || song.id.startsWith("local_")) {
            deferredVideoModeSongId = null
            clearVideoMode(preservePrewarm = false)
            _videoModeError.value = "NO_VIDEO"
            return
        }
        deferredVideoModeSongId = null
        videoModeSongId = song.id
        _videoModeError.value = null

        val cached = prewarmedVideoIfFresh(song.id)
        videoFallbackCandidates.clear()
        videoFallbackSongId = song.id
        isVideoResolving.value = true
        val inFlightPrewarm = videoPrewarmDeferred?.takeIf { videoPrewarmSongId == song.id && !it.isCancelled }
        if (cached == null && inFlightPrewarm == null && videoPrewarmSongId == song.id) {
            // Cancel a sleeping prewarm so an explicit switch to video mode resolves immediately without duplicating work.
            videoPrewarmJob?.cancel()
            videoPrewarmJob = null
            videoPrewarmSongId = null
        }
        videoModeJob =
            scope.launch {
                try {
                    val bundle =
                        cached
                            ?: if (inFlightPrewarm != null) {
                                inFlightPrewarm.await() ?: resolveMusicVideoBundle(song)
                            } else {
                                resolveMusicVideoBundle(song)
                            }
                    if (requestId != videoModeRequestId || player.currentSong.value?.id != song.id) return@launch
                    if (bundle == null || bundle.candidates.firstOrNull()?.hasDirectVideo != true) {
                        failedVideoResourceIds += song.id
                        _videoModeError.value = "NO_VIDEO"
                        return@launch
                    }
                    prewarmedVideo = bundle
                    applyResolvedMusicVideoBundle(song, bundle, requestId)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Logger.w("IosPlaybackController", "Video resolution failed id=${song.id} type=${error::class.simpleName}")
                    if (requestId == videoModeRequestId) _videoModeError.value = "NO_VIDEO"
                } finally {
                    if (requestId == videoModeRequestId) isVideoResolving.value = false
                }
            }
    }

    private fun clearVideoMode(
        preservePrewarm: Boolean = false,
        restoreAudio: Boolean = false,
    ) {
        isVideoResolving.value = false
        isVideoModeActive.value = false
        isUsingVideoAudioTrack.value = false
        _videoModeError.value = null
        videoPlaybackResource.value = null
        videoPositionMap.value = null
        videoModeSongId = null
        videoFallbackCandidates.clear()
        videoFallbackSongId = null
        if (restoreAudio) {
            restoreOriginalAudioAfterVideoMode()
        } else {
            videoAudioRestoreJob?.cancel()
            videoAudioRestoreJob = null
            originalAudioBackup = null
        }
        if (!preservePrewarm) {
            videoPrewarmJob?.cancel()
            videoPrewarmJob = null
            videoPrewarmDeferred?.cancel()
            videoPrewarmDeferred = null
            videoPrewarmSongId = null
            prewarmedVideo = null
            releaseMusicVideoSurfacePlayer()
        } else {
            videoSurfacePlayer?.setForeground(false)
        }
    }

    internal fun releaseMusicVideoSurfacePlayer() {
        videoSurfacePlayer?.close()
        videoSurfacePlayer = null
        videoSurfaceUrl = null
        videoSurfaceHeaders = null
    }

    override fun reportVideoPlaybackFailure() {
        val currentSong = player.currentSong.value
        val currentSongId = currentSong?.id
        if (currentSong != null && currentSongId != null && videoFallbackSongId == currentSongId && videoFallbackCandidates.isNotEmpty()) {
            val nextCandidate = videoFallbackCandidates.removeFirst()
            Logger.w(
                "IosPlaybackController",
                "Video stream failed, switching to fallback client=${nextCandidate.clientName} profile=${nextCandidate.profileId}",
            )
            releaseMusicVideoSurfacePlayer()
            videoPlaybackResource.value = nextCandidate
            _videoModeError.value = null
            isVideoModeActive.value = true
            return
        }
        videoPlaybackResource.value?.let { res -> failedVideoResourceIds += (res.musicVideoId ?: res.videoId) }
        videoModeRequestId++
        videoModeJob?.cancel()
        clearVideoMode(preservePrewarm = false, restoreAudio = true)
        _videoModeError.value = "NO_VIDEO"
    }

    override fun seekTo(positionMs: Long) {
        if (guestLocked) return
        val external = externalControllerPlayback.value
        if (external == null && (activeSong?.isLive == true || player.currentPlaybackResource.value?.isLive == true)) return
        val target =
            positionMs.coerceIn(
                0L,
                external?.durationMs?.takeIf { it > 0L } ?: player.duration.value.takeIf { it > 0L } ?: Long.MAX_VALUE,
            )
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.SEEK, positionMs = target))) return
        seekFromListenTogether(target)
        listenTogether?.sendSeek(pendingPlayback.value?.startPositionMs ?: player.currentPositionMs())
    }

    override fun setVolume(volume: Float) {
        val normalized = volume.coerceIn(0f, 1f)
        if (
            !inListenTogether &&
            interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.VOLUME, volume = normalized))
        ) {
            return
        }
        Settings.shared.volume = normalized
        player.setVolume((normalized * 100f).toInt())
    }

    internal fun seekFromListenTogether(positionMs: Long) {
        if (!canApplyListenTogetherPlayback) return
        val pending = pendingPlayback.value
        val duration = if (pending != null) pending.song.duration?.times(1000L) else player.duration.value
        val target = positionMs.coerceIn(0L, duration?.takeIf { it > 0L } ?: Long.MAX_VALUE)
        if (pending != null) {
            pendingPlayback.value = pending.copy(startPositionMs = target)
        } else {
            player.seekTo(target)
        }
        savePlaybackState()
    }

    override fun skipToNext() {
        if (guestLocked) return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.NEXT))) return
        skipToNextFromListenTogether(startPlaying = localSongChangeStartsPlayback())
    }

    internal fun skipToNextFromListenTogether(startPlaying: Boolean = pendingPlayback.value?.startPlaying ?: player.isPlaying.value) {
        if (deviceConnectRemote?.isFollowing == true || !canApplyListenTogetherPlayback) return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.NEXT, startPlaying = startPlaying))) return
        val queue = activeQueue
        val index = activeIndex + 1
        val nextSong =
            queue.getOrNull(index)
                ?: if (repeatMode.value == RepeatMode.ALL) queue.firstOrNull() else null
        val nextIndex = if (index <= queue.lastIndex) index else 0
        if (nextSong != null) {
            requestPlayback(nextSong, queue, nextIndex, startPlaying = startPlaying)
        } else if (!isFiniteQueue || canAutoLoadMore) {
            suggestedTracks.value.firstOrNull()?.let { playSuggestedTrack(it, startPlaying) }
        }
    }

    override fun skipToPrevious() {
        if (guestLocked) return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.PREVIOUS))) return
        if ((externalControllerPlayback.value?.positionMs ?: pendingPlayback.value?.startPositionMs ?: player.currentPositionMs()) >
            3000L
        ) {
            seekTo(0L)
        } else {
            skipToPreviousFromListenTogether(startPlaying = localSongChangeStartsPlayback())
        }
    }

    internal fun skipToPreviousFromListenTogether(startPlaying: Boolean = pendingPlayback.value?.startPlaying ?: player.isPlaying.value) {
        if (deviceConnectRemote?.isFollowing == true || !canApplyListenTogetherPlayback) return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.PREVIOUS, startPlaying = startPlaying))) return
        if ((pendingPlayback.value?.startPositionMs ?: player.currentPositionMs()) > 3000L) {
            seekFromListenTogether(0L)
            return
        }
        val queue = activeQueue
        val index = activeIndex - 1
        val prevSong =
            queue.getOrNull(index)
                ?: if (repeatMode.value == RepeatMode.ALL) queue.lastOrNull() else null
        val prevIndex = if (index >= 0) index else queue.lastIndex
        prevSong?.let {
            requestPlayback(it, queue, prevIndex, startPlaying = startPlaying)
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        if (inListenTogether) return
        val normalized = normalizePlaybackTempo(speed) ?: return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.SPEED, speed = normalized))) return
        val linkPitch = Settings.shared.varispeed
        Settings.shared.playbackSpeed = normalized
        if (linkPitch) Settings.shared.playbackPitch = normalized
        player.setPlaybackSpeed(normalized, linkPitch = linkPitch)
    }

    override fun setPlaybackPitch(pitch: Float) {
        val normalized = normalizePlaybackTempo(pitch) ?: return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.PITCH, pitch = normalized))) return
        Settings.shared.playbackPitch = normalized
        player.setPlaybackPitch(normalized)
    }

    override fun setVocalLevel(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        VocalControlStore.setVocalLevel(clamped)
        player.setVocalLevel(clamped)
    }

    override fun startRadio(song: SongItem) {
        if (guestLocked) return
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(
                    action = DcPlaybackAction.REPLACE_QUEUE,
                    songs = listOf(song),
                    index = 0,
                    finite = false,
                    explicitRadioQueue = true,
                    recommendationsLocked = false,
                    startPlaying = true,
                ),
            )
        ) {
            return
        }
        val current = player.currentSong.value
        if (pendingPlayback.value != null || current?.id != song.id || player.currentPlaybackResource.value == null ||
            player.loadError.value != null
        ) {
            play(song, emptyList())
            return
        }
        preResolveJob?.cancel()
        preResolveKey = null
        player.cancelCrossfadeTransition()
        clearRadioState()
        recommendationsSongsOnly = effectiveRecommendationsSongsOnly(song, explicitSongsOnly = false)
        editQueue { syncQueue(listOf(current), 0, Settings.shared.persistentShuffleAcrossQueues, Settings.shared.useLegacyShuffle) }
        bootstrapRecommendations(song.id)
    }

    override fun selectQueueChip(chipId: String) {
        if (guestLocked || deviceConnectRemote?.isFollowing == true) return
        val chip = queueChips.value.firstOrNull { it.id == chipId } ?: return
        if (chip.isSelected) return
        val seedId = currentRadioSeedId ?: player.currentSong.value?.id ?: state.value.currentSong?.id ?: return
        bootstrapRecommendations(
            seedSongId = seedId,
            playlistId = chip.playlistId,
            params = chip.params,
            selectedChipId = chip.id,
        )
    }

    private fun <T> editQueue(edit: MusicQueue.() -> T): T {
        val pending = pendingPlayback.value
        val result =
            if (pending == null) {
                player.editQueue(edit).also { isShuffled.value = player.isShuffleEnabled }
            } else {
                val queue = MusicQueue().apply { restore(pending.queueSnapshot) }
                queue.edit().also {
                    pendingPlayback.value = pending.copy(queueSnapshot = queue.snapshot())
                    isShuffled.value = queue.isShuffled
                }
            }
        savePlaybackState()
        return result
    }

    override fun playNext(songs: List<SongItem>) {
        if (guestLocked || songs.isEmpty()) return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.PLAY_NEXT, songs = songs))) return
        if (!player.isCrossfadeReportingActive.value) revokePromotedSuggestion(restoreToSuggestions = true)
        editQueue { playNext(songs, Settings.shared.preventDuplicateTracksInQueue) }
        selectIdleQueue()
    }

    override fun addToQueue(songs: List<SongItem>) {
        if (guestLocked || songs.isEmpty()) return
        if (interceptDeviceConnect(DcPlaybackCommand(DcPlaybackAction.ADD, songs = songs))) return
        if (!player.isCrossfadeReportingActive.value) revokePromotedSuggestion(restoreToSuggestions = true)
        editQueue { addToQueue(songs, Settings.shared.preventDuplicateTracksInQueue) }
        selectIdleQueue()
    }

    private fun selectIdleQueue() {
        if (pendingPlayback.value != null || player.currentSong.value != null) return
        val queue = player.songQueue.value
        val first = queue.firstOrNull() ?: return
        requestPlayback(first, queue, 0, startPlaying = false)
    }

    internal fun addToQueueFromListenTogether(song: SongItem) {
        if (canApplyListenTogetherPlayback) editQueue { addToQueue(listOf(song), false) }
    }

    internal fun setQueueTitleFromListenTogether(title: String?) {
        if (!canApplyListenTogetherPlayback) return
        queueTitle.value = title
        savePlaybackState()
    }

    internal fun replaceUpcomingFromListenTogether(songs: List<SongItem>) {
        if (canApplyListenTogetherPlayback) editQueue { replaceUpcomingQueue(songs) }
    }

    internal fun setPlayingFromListenTogether(playing: Boolean) {
        val pending = pendingPlayback.value
        if (pending != null) {
            if (canApplyListenTogetherPlayback) pendingPlayback.value = pending.copy(startPlaying = playing)
        } else if (playing && canApplyListenTogetherPlayback && playbackError.value == null && player.loadError.value == null) {
            player.resume()
        } else {
            player.pause()
        }
    }

    internal suspend fun playQueueFromListenTogether(
        songs: List<SongItem>,
        startIndex: Int,
        title: String?,
    ) {
        val song = songs.getOrNull(startIndex) ?: return
        requestPlayback(song, songs, startIndex, startPositionMs = 0L, startPlaying = false, preserveShuffle = false) ?: return
        val job = resolveJob
        job?.invokeOnCompletion { error ->
            if (error == null && resolveJob === job) {
                if (pendingPlayback.value != null) {
                    discardPendingPlayback()
                } else {
                    clearRadioState()
                    isFiniteQueue = true
                    queueTitle.value = title
                    savePlaybackState()
                }
            }
        }
        try {
            job?.join()
        } catch (error: CancellationException) {
            if (resolveJob === job && pendingPlayback.value != null) {
                ++requestGeneration
                job?.cancel()
                if (player.loadError.value == null) playbackError.value = null
                discardPendingPlayback()
            }
            throw error
        }
    }

    private fun discardPendingPlayback() {
        deferredVideoModeSongId = null
        pendingPlayback.value = null
        isShuffled.value = player.isShuffleEnabled
        player.cancelQueueTransition()
        player.pause()
        savePlaybackState()
    }

    private fun revokePromotedSuggestion(restoreToSuggestions: Boolean = true) {
        val promoted = promotedSuggestion ?: return
        if (!restoreToSuggestions) promoted.restoreToSuggestions = false
        val pending = pendingPlayback.value
        val queue = pending?.queueSnapshot ?: player.queueSnapshot()
        val index = queue.displayedEntryKeys?.indexOf(promoted.entryKey) ?: -1
        // Keep ownership while a fade can still be canceled back to the outgoing track.
        if (pending == null && queue.undoIdentity === promoted.queueIdentity &&
            index == queue.currentIndex + 1 && player.isCrossfadeReportingActive.value
        ) {
            return
        }
        promotedSuggestion = null
        if (guestLocked) return
        // A replaced queue, a consumed entry or the selected item is not an unused promotion.
        if (queue.undoIdentity !== promoted.queueIdentity || index <= queue.currentIndex ||
            queue.displayedItems.getOrNull(index)?.id != promoted.song.id
        ) {
            return
        }
        // The player discards preparation whose queue entry disappears; other entries keep theirs.
        editQueue { removeAt(setOf(index)) }
        if (promoted.restoreToSuggestions) {
            suggestedTracks.value = listOf(promoted.song) + suggestedTracks.value.filterNot { it.id == promoted.song.id }
        }
    }

    override fun playQueueIndex(index: Int) {
        if (guestLocked) return
        val deviceQueue = currentDeviceConnectQueue()
        val startPlaying = localSongChangeStartsPlayback()
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(DcPlaybackAction.SELECT, index = index, startPlaying = startPlaying),
                expectedQueue = deviceQueue,
            )
        ) {
            return
        }
        val queue = activeQueue
        queue.getOrNull(index)?.let { requestPlayback(it, queue, index, startPlaying = startPlaying) }
    }

    override fun playSuggestedTrack(song: SongItem) = playSuggestedTrack(song, startPlaying = localSongChangeStartsPlayback())

    private fun playSuggestedTrack(
        song: SongItem,
        startPlaying: Boolean,
    ) {
        if (guestLocked) return
        if (suggestedTracks.value.none { it.id == song.id }) return
        val expectedQueue = currentDeviceConnectQueue()
        val queue = expectedQueue.displayedItems
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(
                    action = DcPlaybackAction.REPLACE_QUEUE,
                    songs = queue + song,
                    index = queue.size,
                    title = queueTitle.value,
                    finite = isFiniteQueue,
                    explicitRadioQueue = radioExplicitFeed,
                    startPlaying = startPlaying,
                    recommendationsLocked = deviceConnectRecommendationsLocked,
                ),
                expectedQueue = expectedQueue,
            )
        ) {
            suggestedTracks.value = suggestedTracks.value.filterNot { it.id == song.id }
            return
        }
        if (!player.isCrossfadeReportingActive.value) revokePromotedSuggestion(restoreToSuggestions = true)
        val active = activeQueue
        suggestedTracks.value = suggestedTracks.value.filterNot { it.id == song.id }
        requestPlayback(song, active + song, active.size, startPlaying = startPlaying)
    }

    override fun removeQueueItem(index: Int) {
        removeQueueItems(setOf(index))
    }

    override fun removeQueueItems(indices: Set<Int>): QueueRemoval? {
        if (guestLocked || indices.isEmpty()) return null
        val expectedQueue = currentDeviceConnectQueue()
        val preview = MusicQueue().apply { restore(expectedQueue) }
        val removal = preview.removeAt(indices) ?: return null
        val validIndices = removal.items.mapTo(mutableSetOf()) { it.index }
        val remote = deviceConnectRemote
        val sessionId = remote?.state?.value?.sessionId
        val queueRevision = remote?.queueRevision
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(DcPlaybackAction.REMOVE, indices = validIndices),
                expectedQueue = expectedQueue,
            )
        ) {
            val after = preview.snapshot()
            val previous = deviceConnectQueueUndo
            deviceConnectQueueUndo =
                if (previous == null) {
                    DeviceConnectQueueUndo(listOf(removal), expectedQueue, after, sessionId, queueRevision?.plus(1L))
                } else {
                    previous.append(removal, expectedQueue, after, sessionId, queueRevision)
                }
            return removal
        }
        return editQueue { removeAt(validIndices) }
    }

    override fun restoreQueueItems(removals: List<QueueRemoval>) {
        if (guestLocked || removals.isEmpty()) return
        val undo = deviceConnectQueueUndo
        deviceConnectQueueUndo = null
        if (undo != null && undo.removals == removals) {
            val remote = deviceConnectRemote
            val currentQueue = currentDeviceConnectQueue()
            if (!undo.isCurrent(currentQueue, remote?.state?.value?.sessionId, remote?.queueRevision)) {
                remote?.reportError(com.metrolist.shared.deviceconnect.DcSyncError.STALE_QUEUE)
                return
            }
            if (
                remote?.intercept(
                    DcPlaybackCommand(
                        DcPlaybackAction.RESTORE_QUEUE,
                        queue = undo.before,
                        indices = undo.originalRemovalIndices(),
                    ),
                    expectedQueueRevision = undo.queueRevision,
                    expectedSessionId = undo.sessionId,
                    expectedQueue = currentQueue,
                ) == true
            ) {
                return
            }
        }
        if (deviceConnectRemote?.isFollowing == true) return
        editQueue { restore(removals) }
    }

    override fun moveQueueItem(
        from: Int,
        to: Int,
    ) {
        if (guestLocked) return
        val expectedQueue = currentDeviceConnectQueue()
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(DcPlaybackAction.MOVE, index = from, toIndex = to),
                expectedQueue = expectedQueue,
            )
        ) {
            return
        }
        editQueue { move(from, to) }
    }

    override fun reorderQueue(order: List<Int>): Boolean {
        if (guestLocked) return false
        val expectedQueue = currentDeviceConnectQueue()
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(DcPlaybackAction.REORDER, order = order),
                expectedQueue = expectedQueue,
            )
        ) {
            return true
        }
        editQueue { reorder(order) }
        return true
    }

    override fun toggleShuffle() {
        if (guestLocked) return
        val expectedQueue = currentDeviceConnectQueue()
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(DcPlaybackAction.SHUFFLE, enabled = !expectedQueue.isShuffled),
                expectedQueue = expectedQueue,
            )
        ) {
            return
        }
        if (!player.isCrossfadeReportingActive.value) revokePromotedSuggestion(restoreToSuggestions = true)
        editQueue { toggleShuffle(legacyShuffle = Settings.shared.useLegacyShuffle) }
    }

    override fun toggleRepeat() {
        if (guestLocked) return
        val newMode =
            when (repeatMode.value) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
        if (
            interceptDeviceConnect(
                DcPlaybackCommand(DcPlaybackAction.REPEAT, repeatMode = newMode.toDeviceConnectRepeatMode()),
            )
        ) {
            return
        }
        repeatMode.value = newMode
    }

    override fun startSleepTimer(
        durationMs: Long,
        fadeOut: Boolean,
        finishCurrentSong: Boolean,
    ) {
        if (guestLocked) return
        sleepTimerController.start(durationMs, fadeOut, finishCurrentSong)
    }

    override fun stopSleepTimerAfterCurrentSong(fadeOut: Boolean) {
        if (guestLocked) return
        sleepTimerController.stopAfterCurrentSong(fadeOut)
        triggerPreResolveRefresh()
    }

    override fun cancelSleepTimer() {
        sleepTimerController.cancel()
        triggerPreResolveRefresh()
    }

    private fun clearRadioState() {
        radioChipRequestId++
        isRefreshingRadioSuggestions.value = false
        radioJob?.cancel()
        radioJob = null
        currentRadioSeedId = null
        currentRadioPlaylistId = null
        currentRadioParams = null
        isFiniteQueue = false
        radioContinuation = null
        deferredRadioBootstrap = false
        queueTitle.value = null
        queueChips.value = emptyList()
        suggestedTracks.value = emptyList()
        isQueueLoading.value = false
    }

    private fun bootstrapRecommendations(
        seedSongId: String,
        playlistId: String? = null,
        params: String? = null,
        selectedChipId: String? = null,
    ) {
        if (deviceConnectRemote?.isFollowing == true || externalControllerPlayback.value != null ||
            deviceConnectRecommendationsLocked
        ) {
            return
        }
        val chipRequestId = ++radioChipRequestId
        isRefreshingRadioSuggestions.value = selectedChipId != null
        radioJob?.cancel()
        val upcomingIsSuggestion =
            promotedSuggestion != null || player.currentMediaItemIndex.value >= player.songQueue.value.lastIndex
        if (upcomingIsSuggestion) {
            // Cancel any prepared/active AutoMix handoff to an old suggestion first so revocation cannot
            // be skipped while a crossfade is already reporting active.
            preResolveJob?.cancel()
            preResolveKey = null
            preResolveFailureKey = null
            preResolveFailureCount = 0
            player.cancelCrossfadeTransition()
            player.setUpcomingAutoMixCandidate(null)
        }
        revokePromotedSuggestion(restoreToSuggestions = selectedChipId != null)
        // Classic starts with the video id alone; explicit chip choices keep their playlist.
        val requestClassic = Settings.shared.classicRecommendations
        val explicitFeed = selectedChipId != null || params != null || (playlistId != null && playlistId != "RDAMVM$seedSongId")
        radioExplicitFeed = explicitFeed
        val requestPlaylistId = playlistId ?: if (requestClassic) null else "RDAMVM$seedSongId"
        if (selectedChipId == null) {
            currentRadioSeedId = seedSongId
            currentRadioPlaylistId = requestPlaylistId
            currentRadioParams = params
            radioContinuation = null
            suggestedTracks.value = emptyList()
            deferredRadioBootstrap = isFiniteQueue && !canAutoLoadMore
            if (deferredRadioBootstrap) {
                isQueueLoading.value = false
                return
            }
        }
        radioJob =
            scope.launch {
                isQueueLoading.value = true
                try {
                    val page =
                        loadRadioRecommendations(
                            if (requestPlaylistId == null && !explicitFeed) {
                                repository().startRadioQueue(seedSongId, classic = requestClassic)
                            } else {
                                repository().startRadioQueue(
                                    videoId = seedSongId,
                                    playlistId = requestPlaylistId,
                                    params = params,
                                )
                            },
                            seedSongId,
                            isBootstrap = true,
                            requestClassic = requestClassic,
                            finiteQueue = selectedChipId == null && isFiniteQueue,
                        ) ?: return@launch
                    currentRadioSeedId = seedSongId
                    currentRadioPlaylistId = requestPlaylistId
                    currentRadioParams = params
                    if (selectedChipId != null) isFiniteQueue = false
                    deferredRadioBootstrap = false
                    val postFetchUpcomingIsSuggestion =
                        promotedSuggestion != null || player.currentMediaItemIndex.value >= player.songQueue.value.lastIndex
                    if (postFetchUpcomingIsSuggestion) {
                        player.cancelCrossfadeTransition()
                        preResolveJob?.cancel()
                        preResolveKey = null
                        preResolveFailureKey = null
                        preResolveFailureCount = 0
                    }
                    revokePromotedSuggestion(restoreToSuggestions = false)
                    suggestedTracks.value = page.songs
                    recommendationHistory.remember(page.songs)
                    radioContinuation = page.continuation
                    radioContinuationClassic = requestClassic
                    val chips =
                        if (selectedChipId != null) {
                            page.chips.ifEmpty { queueChips.value }.selectRadioQueueChip(selectedChipId)
                        } else {
                            page.chips
                        }
                    queueChips.value = chips
                    if (selectedChipId != null && radioChipRequestId == chipRequestId) {
                        isRefreshingRadioSuggestions.value = false
                    }
                    triggerPreResolveRefresh()
                    savePlaybackState()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logIosPlaybackError("Failed to load radio recommendations", e)
                    Logger.w("IosPlaybackController", "Failed to load radio recommendations type=${e::class.simpleName}")
                } finally {
                    if (selectedChipId != null && radioChipRequestId == chipRequestId && isRefreshingRadioSuggestions.value) {
                        isRefreshingRadioSuggestions.value = false
                        triggerPreResolveRefresh()
                    }
                    if (currentCoroutineContext().isActive) isQueueLoading.value = false
                }
            }
    }

    private fun continueRadioIfNeeded(seedSongId: String) {
        if (!canAutoLoadMore) return
        // Continuations belong to the recommendations mode that fetched them; a
        // mode change starts a fresh radio instead of reusing the old feed.
        if (!radioExplicitFeed && radioContinuationClassic != Settings.shared.classicRecommendations) {
            radioContinuation = null
            bootstrapRecommendations(seedSongId)
            return
        }
        val continuation = radioContinuation ?: return
        if (radioJob?.isActive == true) return
        val requestClassic = Settings.shared.classicRecommendations
        radioJob =
            scope.launch {
                isQueueLoading.value = true
                try {
                    val page =
                        loadRadioRecommendations(
                            repository().continueRadioQueue(continuation),
                            seedSongId,
                            isBootstrap = false,
                            requestClassic = requestClassic,
                        )
                            ?: return@launch
                    suggestedTracks.value += page.songs
                    recommendationHistory.remember(page.songs)
                    radioContinuation = page.continuation
                    radioContinuationClassic = requestClassic
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logIosPlaybackError("Failed to continue radio queue", e)
                    Logger.w("IosPlaybackController", "Failed to continue radio queue type=${e::class.simpleName}")
                } finally {
                    if (currentCoroutineContext().isActive) isQueueLoading.value = false
                }
            }
    }

    private suspend fun loadRadioRecommendations(
        firstPage: RadioQueuePage,
        seedSongId: String,
        isBootstrap: Boolean,
        finiteQueue: Boolean = isFiniteQueue,
        requestClassic: Boolean,
    ): RadioQueuePage? =
        recommendationHistory.select(
            firstPage = firstPage,
            classic = requestClassic,
            isCurrent = {
                val allowed =
                    (radioExplicitFeed || requestClassic == Settings.shared.classicRecommendations) &&
                        (canAutoLoadMore || (isBootstrap && !finiteQueue))
                if (!allowed && isBootstrap) deferredRadioBootstrap = true
                allowed
            },
            filter = { songs ->
                val retainedSuggestions = if (isBootstrap) emptyList() else suggestedTracks.value
                val excludedIds =
                    (player.songQueue.value + activeQueue + retainedSuggestions).mapTo(mutableSetOf()) { it.id } +
                        setOfNotNull(seedSongId, player.currentSong.value?.id, pendingPlayback.value?.song?.id)
                val activeSeed =
                    pendingPlayback.value?.song
                        ?: player.currentSong.value
                        ?: activeQueue.firstOrNull { it.id == seedSongId }
                val songsOnly = effectiveRecommendationsSongsOnly(activeSeed, recommendationsSongsOnly)
                buildRadioQueueRecommendations(
                    songs,
                    excludedIds,
                    QUEUE_SOURCE_AUTO_MIX,
                    { false },
                    songsOnly = songsOnly,
                )
            },
            loadMore = { repository().continueRadioQueue(it) },
        )

    private fun newListeningSession(
        instanceId: Long,
        song: SongItem,
        playing: Boolean = false,
    ): ListeningSession {
        val origin = timeSource.markNow()
        val clock = ListeningHistoryClock { origin.elapsedNow().inWholeMilliseconds }
        clock.update(playing, Settings.shared.pauseListenHistory)
        return ListeningSession(instanceId, song, clock)
    }

    internal fun updateListeningHistoryPrivacy(paused: Boolean) {
        listeningSession?.clock?.setHistoryPaused(paused)
        crossfadeOutgoingListeningSession?.clock?.setHistoryPaused(paused)
    }

    internal fun updateListeningPlayback(
        instance: Pair<Long, SongItem>?,
        playing: Boolean,
    ) {
        if (deviceConnectRemote?.isFollowing == true || externalControllerPlayback.value != null) {
            takeListeningRecord(listeningSession)?.let(::recordListeningPlay)
            listeningSession = null
            return
        }
        val current = listeningSession
        val record = if (instance?.first != current?.instanceId) takeListeningRecord(current) else null
        if (instance?.first != current?.instanceId) {
            listeningSession = instance?.let { newListeningSession(it.first, it.second) }
        } else if (instance != null) {
            current?.song = instance.second
        }
        listeningSession?.clock?.update(playing, Settings.shared.pauseListenHistory)
        record?.let(::recordListeningPlay)
    }

    internal fun handlePlaybackOverlapEvent(event: IosPlaybackOverlapEvent) {
        when (event) {
            is IosPlaybackOverlapEvent.Started -> {
                updateListeningPlayback(event.outgoing, playing = true)
                crossfadeOutgoingListeningSession = listeningSession
                listeningSession = newListeningSession(event.incoming.first, event.incoming.second, playing = true)
                if (scrobbleManager.session()?.songId != event.outgoing.second.id) {
                    scrobbleManager.onPlayerStateChanged(isPlaying = true, song = event.outgoing.second)
                }
                crossfadeScrobbleSnapshot =
                    CrossfadeScrobbleSnapshot(
                        song = event.outgoing.second,
                        session = scrobbleManager.pauseAndGetSession(),
                        startedAt = timeSource.markNow(),
                    )
                scrobbleManager.onPlaybackInstanceStart(event.incoming.second)
            }

            is IosPlaybackOverlapEvent.Finished -> {
                takeListeningRecord(crossfadeOutgoingListeningSession)?.let(::recordListeningPlay)
                crossfadeOutgoingListeningSession = null
                crossfadeScrobbleSnapshot?.let { snapshot ->
                    snapshot.session?.let { session ->
                        val overlapMs =
                            snapshot.startedAt
                                .elapsedNow()
                                .inWholeMilliseconds
                                .coerceAtLeast(0L)
                        scrobbleManager.scrobbleSessionIfThresholdReached(
                            snapshot.song,
                            session.copy(accumulatedPlayedMs = session.accumulatedPlayedMs + overlapMs),
                        )
                    }
                }
                crossfadeScrobbleSnapshot = null
            }

            is IosPlaybackOverlapEvent.Cancelled -> {
                takeListeningRecord(listeningSession)?.let(::recordListeningPlay)
                listeningSession =
                    crossfadeOutgoingListeningSession?.apply {
                        instanceId = event.resumed.first
                        song = event.resumed.second
                    }
                if (!player.isPlaying.value) listeningSession?.let(::accumulatePlayTime)
                crossfadeOutgoingListeningSession = null
                crossfadeScrobbleSnapshot?.let { snapshot ->
                    val overlapMs =
                        snapshot.startedAt
                            .elapsedNow()
                            .inWholeMilliseconds
                            .coerceAtLeast(0L)
                    val session = snapshot.session
                    if (session != null) {
                        scrobbleManager.resumePlaybackSession(
                            snapshot.song,
                            session.copy(accumulatedPlayedMs = session.accumulatedPlayedMs + overlapMs),
                            playing = player.isPlaying.value,
                        )
                    } else {
                        scrobbleManager.onPlayerStateChanged(isPlaying = player.isPlaying.value, song = event.resumed.second)
                    }
                }
                crossfadeScrobbleSnapshot = null
            }
        }
    }

    private fun accumulatePlayTime(session: ListeningSession) {
        session.clock.update(playing = false, historyPaused = Settings.shared.pauseListenHistory)
    }

    private fun takeListeningRecord(session: ListeningSession?): Pair<SongItem, Long>? {
        session ?: return null
        accumulatePlayTime(session)
        return (session.song to session.clock.elapsedMs()).also { session.clock.reset() }
    }

    private fun recordListeningPlay(record: Pair<SongItem, Long>) {
        scope.launch { recordQualifiedPlay(record) }
    }

    private suspend fun recordQualifiedPlay(record: Pair<SongItem, Long>?) {
        val (song, playTimeMs) = record ?: return
        if (!isQualifiedLocalPlay(playTimeMs, Settings.shared.historyDuration, Settings.shared.pauseListenHistory)) return
        try {
            database.withDatabaseTransaction {
                val dao = database.dao()
                dao.upsertHistorySong(song)
                dao.incrementTotalPlayTime(song.id, playTimeMs)
                dao.insert(
                    Event(
                        songId = song.id,
                        timestamp = Clock.System.now().toLocalDateTime(TimeZone.UTC),
                        playTime = playTimeMs,
                        source = "LOCAL",
                    ),
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logIosPlaybackError("Failed to record local play for ${song.id}", error)
            Logger.w("IosPlaybackController", "Failed to record local play id=${song.id}")
        }
        if (Settings.shared.useLocalHomeRecommendations) recordRelatedSongs(song.id)
    }

    /** Stores the songs YouTube relates to [songId] for history-based Quick picks. */
    private suspend fun recordRelatedSongs(songId: String) {
        // Local files have no YouTube watch id, so their relations cannot be fetched.
        if (songId.startsWith("local_")) return
        try {
            val dao = database.dao()
            if (dao.hasRelatedSongs(songId)) return
            val related =
                repository()
                    .startRadio(songId)
                    .filter { it.id.isNotBlank() && it.id != songId && !it.isNonMusicalVideo && !it.isPodcast }
                    .distinctBy { it.id }
                    .take(RELATED_SONGS_LIMIT)
            if (related.isEmpty()) return
            database.withDatabaseTransaction {
                // Recheck inside the transaction: overlapping qualified plays of the
                // same seed could both pass the check above before either write.
                if (dao.hasRelatedSongs(songId)) return@withDatabaseTransaction
                related.forEach { relatedSong ->
                    dao.upsertHistorySong(relatedSong)
                    dao.insert(RelatedSongMap(songId = songId, relatedSongId = relatedSong.id))
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logIosPlaybackError("Failed to record related songs for $songId", error)
            Logger.w("IosPlaybackController", "Failed to record related songs id=$songId")
        }
    }

    private fun requestPlayback(
        requestedSong: SongItem,
        queue: List<SongItem>,
        index: Int,
        startPositionMs: Long? = null,
        startPlaying: Boolean = true,
        preserveShuffle: Boolean = true,
        shuffle: Boolean = false,
        queueSnapshotOverride: MusicQueueSnapshot? = null,
    ): SongItem? {
        val pendingQueue =
            if (queueSnapshotOverride != null) {
                MusicQueue().apply { restore(queueSnapshotOverride) }
            } else {
                MusicQueue().apply {
                    restore(pendingPlayback.value?.queueSnapshot ?: player.queueSnapshot())
                    val songs = queue.ifEmpty { listOf(requestedSong) }
                    if (shuffle) {
                        setQueue(songs, index)
                        toggleShuffle(preserveHistory = false, legacyShuffle = Settings.shared.useLegacyShuffle)
                    } else if (preserveShuffle) {
                        syncQueue(songs, index, Settings.shared.persistentShuffleAcrossQueues, Settings.shared.useLegacyShuffle)
                    } else {
                        setQueue(songs, index)
                    }
                }
            }
        val song = pendingQueue.currentItem() ?: return null
        audioRecovery.select(song.id)
        if (song.id != player.currentSong.value?.id && deferredVideoModeSongId != song.id) {
            deferredVideoModeSongId = null
            videoModeRequestId++
            videoModeJob?.cancel()
            clearVideoMode()
        }
        Settings.shared.pendingContinuePlayback = false
        queuedContinuePlayback?.cancel()
        queuedContinuePlayback = null
        resolveJob?.cancel()
        audioQualityReloadJob?.cancel()
        preResolveJob?.cancel()
        preResolveKey = null
        val generation = ++requestGeneration
        val initialPosition = startPositionMs ?: 0L
        val podcastWrite = flushPodcastProgress()
        val previousSong = player.currentSong.value
        val failedResource = player.currentPlaybackResource.value.takeIf { player.loadError.value != null }
        val failedCaptureResource = player.audioCaptureFailure?.resource
        val refreshExpiredUrl =
            failedResource === failedCaptureResource && player.audioCaptureFailure?.category == PlaybackFailureCategory.URL_EXPIRED
        player.suspendForQueueTransition(song.id)
        pendingPlayback.value =
            PendingPlayback(generation, song, pendingQueue.snapshot(), initialPosition, startPlaying = startPlaying)
        isShuffled.value = pendingQueue.isShuffled
        playbackError.value = null
        resolveJob =
            scope.launch {
                var bgTaskId: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid
                try {
                    bgTaskId =
                        UIApplication.sharedApplication.beginBackgroundTaskWithName("MetrolistPlaybackResolution") {
                            if (bgTaskId != UIBackgroundTaskInvalid) {
                                UIApplication.sharedApplication.endBackgroundTask(bgTaskId)
                                bgTaskId = UIBackgroundTaskInvalid
                            }
                        }
                    podcastWrite?.join()
                    val resumePosition = PodcastLibrary.resumePosition(database, song, startPositionMs ?: 0L.takeIf { guestLocked })
                    currentCoroutineContext().ensureActive()
                    if (generation != requestGeneration) return@launch
                    pendingPlayback.value =
                        pendingPlayback.value?.let { pending ->
                            if (pending.startPositionMs == initialPosition) {
                                pending.copy(startPositionMs = resumePosition)
                            } else {
                                pending
                            }
                        }
                    val failedCachedVideoId = failedResource?.takeIf { it.clientName == "local" }?.videoId
                    if (failedCachedVideoId != null) {
                        try {
                            audioStorage?.invalidateCachedAudio(failedCachedVideoId, requireNotNull(failedResource).url)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            logIosPlaybackError("Cached audio invalidation failed for ${song.id}", error)
                            Logger.w(
                                "IosPlaybackController",
                                "Cached audio invalidation failed id=${song.id} type=${error::class.simpleName}",
                            )
                        }
                    } else {
                        failedResource
                            ?.takeUnless {
                                it === failedCaptureResource && player.audioCaptureFailure?.shouldExcludeProfile != true
                            }?.let { failed ->
                                resolver.reportPlaybackFailure(
                                    videoId = failed.videoId,
                                    clientName = failed.clientName,
                                    responseCode =
                                        player.audioCaptureFailure
                                            ?.takeIf { it.resource === failed }
                                            ?.cause
                                            ?.findPlaybackHttpStatusCode(),
                                    profileId = failed.profileId,
                                    hints =
                                        (previousSong?.toContentHints(wantVideo = false) ?: ContentHints())
                                            .withIosAudioCapabilities(allowHls = !failed.isDirectFile && !failed.isSabr),
                                    category =
                                        player.audioCaptureFailure?.takeIf { it.resource === failed }?.category
                                            ?: PlaybackFailureCategory.UNKNOWN,
                                )
                            }
                    }
                    var activeSong = song

                    fun promoteSwappedSong(target: SongItem) {
                        activeSong = target
                        audioRecovery.select(activeSong.id)
                        pendingPlayback.value =
                            pendingPlayback.value?.takeIf { it.generation == generation }?.let { pending ->
                                val updatedQueue =
                                    MusicQueue().apply {
                                        restore(pending.queueSnapshot)
                                        replaceCurrent(activeSong)
                                    }
                                pending.copy(song = activeSong, queueSnapshot = updatedQueue.snapshot())
                            }
                    }

                    val effectiveStartPositionMs = startPositionMs ?: resumePosition.takeIf { it > 0L }
                    val canReusePrepared =
                        failedCachedVideoId != song.id &&
                            !refreshExpiredUrl &&
                            audioRecovery.excludedProfiles(song.id).isEmpty()
                    val preparedResource =
                        if (canReusePrepared) player.preparedPlaybackResource(song.id) else null
                    var resource =
                        if (preparedResource != null) {
                            preparedResource
                        } else {
                            val canAutoSwitch =
                                shouldAutoSwitchVideoToAudio(
                                    song = song,
                                    preferAudioOverVideo = Settings.shared.preferAudioOverVideoTrack,
                                    isVideoModeActive = isVideoModeActive.value,
                                    isVideoModeTarget = deferredVideoModeSongId == song.id || videoModeSongId == song.id,
                                    guestLocked = guestLocked,
                                    inListenTogether = inListenTogether,
                                    isRemoteFollowing =
                                        deviceConnectRemote?.isFollowing == true ||
                                            externalControllerPlayback.value != null,
                                    startPositionMs = effectiveStartPositionMs,
                                )
                            if (!canAutoSwitch) {
                                resolveAudioResource(
                                    activeSong,
                                    skipCachedAudio = failedCachedVideoId == activeSong.id,
                                    refresh = refreshExpiredUrl,
                                )
                            } else {
                                coroutineScope {
                                    val swapDeferred =
                                        async {
                                            resolvePreferredAudioTrack(
                                                song,
                                                startPositionMs = effectiveStartPositionMs,
                                            )
                                        }
                                    val quickSwap =
                                        withTimeoutOrNull(AUTO_AUDIO_SWITCH_PARALLEL_DELAY_MS) {
                                            swapDeferred.await()
                                        }
                                    if (quickSwap != null) {
                                        currentCoroutineContext().ensureActive()
                                        if (generation != requestGeneration) throw CancellationException("Superseded playback request")
                                        if (quickSwap.id != song.id &&
                                            !isVideoModeActive.value &&
                                            deferredVideoModeSongId != song.id &&
                                            videoModeSongId != song.id
                                        ) {
                                            promoteSwappedSong(quickSwap)
                                        }
                                        resolveAudioResource(
                                            activeSong,
                                            skipCachedAudio = failedCachedVideoId == activeSong.id,
                                            refresh = refreshExpiredUrl,
                                        )
                                    } else {
                                        // Start resolving the original track in parallel once counterpart lookup
                                        // exceeds a short head start, avoiding a serial up-to-2.5s stall on videos
                                        // without an official audio counterpart.
                                        val originalResourceDeferred =
                                            async {
                                                runCatching {
                                                    resolveAudioResource(
                                                        song,
                                                        skipCachedAudio = failedCachedVideoId == song.id,
                                                        refresh = refreshExpiredUrl,
                                                    )
                                                }.onFailure { error ->
                                                    if (error is CancellationException) throw error
                                                }
                                            }
                                        val swappedSong = swapDeferred.await()
                                        currentCoroutineContext().ensureActive()
                                        if (generation != requestGeneration) throw CancellationException("Superseded playback request")
                                        if (swappedSong.id != song.id &&
                                            !isVideoModeActive.value &&
                                            deferredVideoModeSongId != song.id &&
                                            videoModeSongId != song.id
                                        ) {
                                            originalResourceDeferred.cancel()
                                            promoteSwappedSong(swappedSong)
                                            resolveAudioResource(
                                                activeSong,
                                                skipCachedAudio = failedCachedVideoId == activeSong.id,
                                                refresh = refreshExpiredUrl,
                                            )
                                        } else {
                                            originalResourceDeferred.await().getOrThrow()
                                        }
                                    }
                                }
                            }
                        }
                    currentCoroutineContext().ensureActive()
                    if (generation != requestGeneration) return@launch
                    if (activeSong.isPodcast && activeSong.duration == null &&
                        pendingPlayback.value?.startPositionMs == resumePosition &&
                        startPositionMs == null && !guestLocked
                    ) {
                        val position =
                            PodcastLibrary.resumePosition(
                                database,
                                activeSong,
                                durationMs =
                                    resource.durationSeconds?.times(1000L) ?: 0L,
                            )
                        currentCoroutineContext().ensureActive()
                        if (generation != requestGeneration) return@launch
                        pendingPlayback.value = pendingPlayback.value?.copy(startPositionMs = position)
                    }
                    var pending = pendingPlayback.value?.takeIf { it.generation == generation } ?: return@launch
                    player.play(activeSong, resource, startPlaying = pending.startPlaying, startPositionMs = pending.startPositionMs)
                    while (player.loadError.value != null) {
                        val failure = player.audioCaptureFailure?.takeIf { it.resource === resource } ?: break
                        if (!audioRecovery.retry(failure)) break
                        if (failure.shouldExcludeProfile) reportAudioCaptureFailure(failure)
                        resource =
                            resolveAudioResource(
                                activeSong,
                                skipCachedAudio = true,
                                refresh = failure.category == PlaybackFailureCategory.URL_EXPIRED,
                            )
                        currentCoroutineContext().ensureActive()
                        if (generation != requestGeneration) return@launch
                        pending = pendingPlayback.value?.takeIf { it.generation == generation } ?: return@launch
                        player.play(activeSong, resource, startPlaying = pending.startPlaying, startPositionMs = pending.startPositionMs)
                    }
                    check(player.loadError.value == null) { "iOS player rejected playback resource" }
                    player.editQueue { restore(pending.queueSnapshot) }
                    pendingPlayback.value = null
                    if (deferredVideoModeSongId == song.id || deferredVideoModeSongId == activeSong.id) {
                        deferredVideoModeSongId = null
                        setVideoMode(true)
                    }
                    if (previousSong?.id == activeSong.id) scrobbleManager.onPlaybackInstanceStart(activeSong)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (generation != requestGeneration) return@launch
                    if (deferredVideoModeSongId == song.id) deferredVideoModeSongId = null
                    logIosPlaybackError("Playback resolution failed for ${song.id}", error)
                    handleTerminalPlaybackFailure(
                        pendingPlayback.value?.startPlaying == true,
                        player.audioCaptureFailure?.category
                            ?: if (player.loadError.value !=
                                null
                            ) {
                                player.failedPlaybackCategory
                            } else {
                                PlaybackFailureClassifier.fromThrowable(error)
                            },
                    )
                    previousSong?.let { previous ->
                        val currentQueue = player.songQueue.value
                        val previousIndex =
                            currentQueue.indexOfFirst { it === previous }.takeIf { it >= 0 }
                                ?: currentQueue.indexOf(previous)
                        if (previousIndex >= 0) player.syncQueue(currentQueue, previousIndex)
                    }
                    Logger.w("IosPlaybackController", "Playback resolution failed id=${song.id} type=${error::class.simpleName}")
                } finally {
                    if (bgTaskId != UIBackgroundTaskInvalid) {
                        UIApplication.sharedApplication.endBackgroundTask(bgTaskId)
                        bgTaskId = UIBackgroundTaskInvalid
                    }
                }
            }
        return song
    }

    private suspend fun cachePlaybackAudio(
        song: SongItem,
        resource: PlaybackResource,
    ) {
        if (!resource.url.startsWith("https://", ignoreCase = true)) return
        try {
            val storage = audioStorage ?: return
            storage.cacheSong(song, resource)
            if (Settings.shared.skipSilence) {
                storage.getCachedPlaybackResource(song, allowOpusRemux = iosOpusRemuxSupported)?.let {
                    player.analyzeSilenceFromCache(song, it)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logIosPlaybackError("Audio cache failed for ${song.id}", error)
            Logger.w("IosPlaybackController", "Audio cache failed id=${song.id} type=${error::class.simpleName}")
        }
    }

    private suspend fun reportAudioCaptureFailure(failure: IosAudioCaptureFailure) {
        if (!failure.shouldExcludeProfile) return
        val resource = failure.resource
        val song = player.songQueue.value.firstOrNull { it.id == resource.videoId }
        resolver.reportPlaybackFailure(
            resource.videoId,
            resource.clientName,
            failure.cause?.findPlaybackHttpStatusCode(),
            resource.profileId,
            hints = (song?.toContentHints(wantVideo = false) ?: ContentHints()).withIosAudioCapabilities(),
            category = failure.category,
        )
    }

    private suspend fun resolvePreferredAudioTrack(
        song: SongItem,
        startPositionMs: Long? = null,
    ): SongItem {
        val eligible =
            shouldAutoSwitchVideoToAudio(
                song = song,
                preferAudioOverVideo = Settings.shared.preferAudioOverVideoTrack,
                isVideoModeActive = isVideoModeActive.value,
                isVideoModeTarget = deferredVideoModeSongId == song.id || videoModeSongId == song.id,
                guestLocked = guestLocked,
                inListenTogether = inListenTogether,
                isRemoteFollowing = deviceConnectRemote?.isFollowing == true || externalControllerPlayback.value != null,
                startPositionMs = startPositionMs,
            )
        if (!eligible) return song
        val downloaded =
            runCatching { audioStorage?.isDownloaded(song.id) == true }
                .onFailure { error -> if (error is CancellationException) throw error }
                .getOrDefault(false)
        if (downloaded) return song
        val result =
            try {
                withTimeoutOrNull(AUTO_AUDIO_SWITCH_TIMEOUT_MS) {
                    musicVideoResolver.resolveMusicTrack(song)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        val track = (result as? MusicTrackResult.Found)?.song ?: return song
        if (track.isUnavailable || track.isVideoSong || track.id == song.id) return song
        return track.withAudioSwitchContextFrom(song)
    }

    private suspend fun resolveAudioResource(
        song: SongItem,
        skipCachedAudio: Boolean = false,
        refresh: Boolean = false,
    ): PlaybackResource {
        val excludedProfiles = audioRecovery.excludedProfiles(song.id)
        if (!skipCachedAudio && !refresh && excludedProfiles.isEmpty()) {
            try {
                audioStorage?.getCachedPlaybackResource(song, allowOpusRemux = iosOpusRemuxSupported)?.let { return it }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logIosPlaybackError("Cached audio lookup failed for ${song.id}", error)
                Logger.w("IosPlaybackController", "Cached audio lookup failed id=${song.id} type=${error::class.simpleName}")
            }
        }
        val quality = iosPlaybackAudioQuality(Settings.shared.audioQuality)
        return resolveIosAudioResource(
            quality,
            refresh = refresh,
            forceAac = audioRecovery.forceAac(song.id),
            allowOpusRemux = iosOpusRemuxSupported,
        ) { requestedQuality, isRefresh, allowHls ->
            val hints =
                song.toContentHints(wantVideo = false).withIosAudioCapabilities(allowHls)
            if (excludedProfiles.isEmpty() && !isRefresh) {
                resolver.resolve(song.id, hints, requestedQuality, song)
            } else {
                resolver.resolveRemote(
                    song.id,
                    if (excludedProfiles.isEmpty()) hints else hints.copy(playbackClientOverrideId = null),
                    requestedQuality,
                    song,
                    refresh = true,
                    excludedProfiles = excludedProfiles,
                )
            }
        }
    }

    private fun updatePodcastProgress() {
        if (pendingPlayback.value != null || player.playbackInstance.value == null) return
        podcastProgress.update(player.currentSong.value, player.currentPositionMs(), player.duration.value, player.isPlaying.value)
    }

    private fun flushPodcastProgress(): Job? {
        updatePodcastProgress()
        return podcastProgress.flush()
    }

    private fun savePlaybackState(): CompletableDeferred<Unit> {
        flushPodcastProgress()
        if (!Settings.shared.persistentQueue) {
            return submitCheckpoint(null)
        }
        val pending = pendingPlayback.value
        val queue = queueForPersistence(pending?.queueSnapshot ?: player.queueSnapshot())
        if (queue.displayedItems.isEmpty()) {
            return submitCheckpoint(null)
        }
        val state =
            QueuePlaybackState(
                queue =
                    queue.copy(
                        currentIndex = queue.currentIndex.coerceIn(queue.displayedItems.indices),
                        recommendationsSongsOnly = recommendationsSongsOnly,
                    ),
                positionMs = pending?.startPositionMs ?: player.currentPositionMs(),
                repeatMode = repeatMode.value,
                queueTitle = queueTitle.value,
                radioSeedSongId = currentRadioSeedId,
                radioPlaylistId = currentRadioPlaylistId,
                radioParams = currentRadioParams,
                radioQueueFinite = isFiniteQueue,
                wasPlaying = pending?.startPlaying ?: (player.isPlaying.value || Settings.shared.pendingContinuePlayback),
            )
        return submitCheckpoint(state)
    }

    private fun queueForPersistence(queue: MusicQueueSnapshot): MusicQueueSnapshot {
        val promoted = promotedSuggestion ?: return queue
        if (queue.undoIdentity == null || queue.undoIdentity !== promoted.queueIdentity ||
            player.playbackInstance.value?.first != promoted.playbackInstanceId || player.isCrossfadeReportingActive.value
        ) {
            return queue
        }
        val keys = queue.displayedEntryKeys ?: return queue
        val index = keys.indexOf(promoted.entryKey)
        if (keys.size != queue.displayedItems.size || queue.currentIndex !in queue.displayedItems.indices ||
            index <= queue.currentIndex || queue.displayedItems.getOrNull(index)?.id != promoted.song.id
        ) {
            return queue
        }
        val originalIndices = queue.originalIndices
        if (originalIndices.size != queue.displayedItems.size || queue.originalItems.size != queue.displayedItems.size ||
            originalIndices.toSet().size != queue.originalItems.size ||
            originalIndices.indices.any { queue.originalItems.getOrNull(originalIndices[it]) != queue.displayedItems[it] }
        ) {
            return queue
        }
        val originalIndex = originalIndices[index]
        // Checkpoints omit only the unused owned occurrence, leaving the live queue and explicit duplicates intact.
        return queue
            .copy(
                displayedItems = queue.displayedItems.filterIndexed { entryIndex, _ -> entryIndex != index },
                originalItems = queue.originalItems.filterIndexed { entryIndex, _ -> entryIndex != originalIndex },
                originalIndices =
                    originalIndices.filterIndexed { entryIndex, _ -> entryIndex != index }.map {
                        if (it > originalIndex) it - 1 else it
                    },
            ).also {
                it.undoIdentity = queue.undoIdentity
                it.displayedEntryKeys = keys.filterIndexed { entryIndex, _ -> entryIndex != index }
            }
    }

    private fun restorePersistedPlayback() {
        Settings.shared.pendingContinuePlayback = false
        if (!Settings.shared.persistentQueue) return
        val raw = Settings.shared.persistentPlaybackState
        if (raw.isBlank()) return
        try {
            val jsonElement = persistenceJson.parseToJsonElement(raw).jsonObject
            var queueSnapshot: MusicQueueSnapshot
            var posMs: Long
            var repMode: RepeatMode
            val qTitle: String? = jsonElement["queueTitle"]?.jsonPrimitive?.contentOrNull
            val radioSeed: String? =
                (jsonElement["radioSeedSongId"] ?: jsonElement["radioQueueSeedSongId"])?.jsonPrimitive?.contentOrNull
            val radioPlaylist: String? =
                (jsonElement["radioPlaylistId"] ?: jsonElement["radioQueuePlaylistId"])?.jsonPrimitive?.contentOrNull
            val radioParams: String? =
                (jsonElement["radioParams"] ?: jsonElement["radioQueueParams"])?.jsonPrimitive?.contentOrNull

            when {
                jsonElement.containsKey("queue") && jsonElement["queue"] is JsonArray -> {
                    val songs =
                        persistenceJson.decodeFromJsonElement(
                            ListSerializer(SongItem.serializer()),
                            jsonElement.getValue("queue"),
                        )
                    val currentIndex = jsonElement["currentIndex"]?.jsonPrimitive?.intOrNull ?: 0
                    posMs = jsonElement["positionMs"]?.jsonPrimitive?.longOrNull ?: 0L
                    repMode =
                        jsonElement["repeatMode"]?.jsonPrimitive?.contentOrNull?.let { name ->
                            runCatching { RepeatMode.valueOf(name) }.getOrNull()
                        } ?: RepeatMode.OFF
                    queueSnapshot =
                        MusicQueueSnapshot(
                            songs,
                            songs,
                            currentIndex,
                            isShuffled = jsonElement["isShuffled"]?.jsonPrimitive?.booleanOrNull ?: false,
                        )
                }

                jsonElement.containsKey("queueSongs") -> {
                    val songs =
                        persistenceJson.decodeFromJsonElement(
                            ListSerializer(SongItem.serializer()),
                            jsonElement.getValue("queueSongs"),
                        )
                    val currentIndex = jsonElement["currentMediaItemIndex"]?.jsonPrimitive?.intOrNull ?: 0
                    posMs = jsonElement["currentPosition"]?.jsonPrimitive?.longOrNull ?: 0L
                    val repeatInt = jsonElement["repeatMode"]?.jsonPrimitive?.intOrNull ?: 0
                    repMode =
                        when (repeatInt) {
                            1 -> RepeatMode.ONE
                            2 -> RepeatMode.ALL
                            else -> RepeatMode.OFF
                        }
                    queueSnapshot =
                        MusicQueueSnapshot(
                            songs,
                            songs,
                            currentIndex,
                            isShuffled = jsonElement["shuffleModeEnabled"]?.jsonPrimitive?.booleanOrNull ?: false,
                        )
                }

                jsonElement.containsKey("queue") && jsonElement["queue"] is JsonObject -> {
                    queueSnapshot = persistenceJson.decodeFromJsonElement(StoredQueueSnapshotSerializer, jsonElement.getValue("queue"))
                    posMs = jsonElement["positionMs"]?.jsonPrimitive?.longOrNull ?: 0L
                    repMode =
                        jsonElement["repeatMode"]?.jsonPrimitive?.contentOrNull?.let { name ->
                            runCatching { RepeatMode.valueOf(name) }.getOrNull()
                        } ?: RepeatMode.OFF
                }

                else -> {
                    return
                }
            }

            val revision = jsonElement["revision"]?.jsonPrimitive?.contentOrNull
            var wasPlaying =
                jsonElement["wasPlaying"]?.jsonPrimitive?.booleanOrNull
                    ?: jsonElement["playWhenReady"]?.jsonPrimitive?.booleanOrNull
                    ?: false
            val rawCheckpoint = Settings.shared.persistentPlaybackPosition
            val checkpoint =
                runCatching {
                    persistenceJson.decodeFromString(QueuePositionCheckpoint.serializer(), rawCheckpoint)
                }.getOrNull()?.takeIf { it.revision == revision && it.currentIndex in queueSnapshot.displayedItems.indices }
            if (checkpoint != null) {
                queueSnapshot = queueSnapshot.copy(currentIndex = checkpoint.currentIndex)
                posMs = checkpoint.positionMs
                repMode = checkpoint.repeatMode
                wasPlaying = checkpoint.wasPlaying
            } else if (rawCheckpoint.isNotBlank()) {
                runCatching { persistenceJson.parseToJsonElement(rawCheckpoint).jsonObject }.getOrNull()?.let { androidCheckpoint ->
                    val checkpointRevision = androidCheckpoint["revision"]?.jsonPrimitive?.contentOrNull
                    val checkpointIndex = androidCheckpoint["currentIndex"]?.jsonPrimitive?.intOrNull
                    if (
                        checkpointRevision != null &&
                        checkpointRevision == revision &&
                        checkpointIndex != null &&
                        checkpointIndex in queueSnapshot.displayedItems.indices
                    ) {
                        queueSnapshot = queueSnapshot.copy(currentIndex = checkpointIndex)
                        androidCheckpoint["positionMs"]?.jsonPrimitive?.longOrNull?.let { posMs = it }
                        androidCheckpoint["repeatMode"]?.jsonPrimitive?.intOrNull?.let { repeatInt ->
                            repMode =
                                when (repeatInt) {
                                    1 -> RepeatMode.ONE
                                    2 -> RepeatMode.ALL
                                    else -> RepeatMode.OFF
                                }
                        }
                        androidCheckpoint["playWhenReady"]?.jsonPrimitive?.booleanOrNull?.let { wasPlaying = it }
                    }
                }
            }
            if (queueSnapshot.displayedItems.isEmpty() || queueSnapshot.currentIndex !in queueSnapshot.displayedItems.indices) return
            recommendationsSongsOnly = queueSnapshot.recommendationsSongsOnly
            currentRadioSeedId = radioSeed
            currentRadioPlaylistId = radioPlaylist
            this.currentRadioParams = radioParams
            isFiniteQueue = jsonElement["radioQueueFinite"]?.jsonPrimitive?.booleanOrNull ?: (queueSnapshot.displayedItems.size > 1)
            queueTitle.value = qTitle
            val rememberModes = Settings.shared.rememberShuffleAndRepeat
            repeatMode.value = if (rememberModes) repMode else RepeatMode.OFF
            player.restoreQueue(queueSnapshot.forRestore(rememberModes))
            isShuffled.value = player.isShuffleEnabled
            if (posMs > 0L) {
                player.seekTo(posMs)
            }
            val resumeMode = Settings.shared.resumeOnOpenMode
            Settings.shared.pendingContinuePlayback = resumeMode == ResumeOnOpenMode.ASK && wasPlaying
            if (resumeMode == ResumeOnOpenMode.CONTINUE && wasPlaying) {
                queuedContinuePlayback =
                    scope.launch {
                        queuedContinuePlayback = null
                        togglePlayPause()
                    }
            }
            if (radioSeed != null) {
                bootstrapRecommendations(
                    seedSongId = radioSeed,
                    playlistId = radioPlaylist,
                    params = radioParams,
                )
            }
        } catch (e: Exception) {
            logIosPlaybackError("Failed to restore persisted playback", e)
            Logger.w("IosPlaybackController", "Failed to restore persisted playback type=${e::class.simpleName}")
        }
    }
}

private const val HERO_HD_MIN_HEIGHT = 720
private const val HERO_FULL_HD_HEIGHT = 1080


private fun DcRepeatMode.toIosRepeatMode(): RepeatMode =
    when (this) {
        DcRepeatMode.OFF -> RepeatMode.OFF
        DcRepeatMode.ALL -> RepeatMode.ALL
        DcRepeatMode.ONE -> RepeatMode.ONE
    }

private fun RepeatMode.toDeviceConnectRepeatMode(): DcRepeatMode =
    when (this) {
        RepeatMode.OFF -> DcRepeatMode.OFF
        RepeatMode.ALL -> DcRepeatMode.ALL
        RepeatMode.ONE -> DcRepeatMode.ONE
    }

private fun logIosPlaybackError(
    message: String,
    error: Throwable,
) {
    PlaybackEventLog.error(PlaybackEventKind.OTHER, "IosPlaybackController", message, error)
}
