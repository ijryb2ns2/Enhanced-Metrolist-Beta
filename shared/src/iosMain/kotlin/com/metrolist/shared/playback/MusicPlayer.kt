package com.metrolist.shared.playback

import androidx.compose.runtime.snapshotFlow
import coil3.BitmapImage
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.size.Size
import com.metrolist.shared.api.artwork.AnimatedArtworkService
import com.metrolist.shared.api.artwork.CanvasContentSource
import com.metrolist.shared.api.artwork.SpotifyCanvasResolver
import com.metrolist.shared.api.artwork.isEnabled
import com.metrolist.shared.listentogether.PlaybackReadiness
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.artworkExplicitness
import com.metrolist.shared.settings.AnimatedCoverResolution
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.storage.IosPlaybackCache
import com.metrolist.shared.storage.IosPlaybackCapture
import com.metrolist.shared.ui.playback.preferredPlaybackDurationMs
import com.metrolist.shared.utils.Logger
import com.metrolist.shared.utils.normalizePlaybackTempo
import com.metrolist.shared.youtube.playback.PlaybackEventKind
import com.metrolist.shared.youtube.playback.PlaybackEventLog
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import com.metrolist.shared.youtube.playback.PlaybackResource
import com.metrolist.shared.youtube.playback.withFreshClientPlaybackNonce
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.ByteString.Companion.encodeUtf8
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionOptionKey
import platform.AVFAudio.AVAudioSessionInterruptionOptionShouldResume
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeEnded
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionPortDescription
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioSessionRouteChangeReasonOldDeviceUnavailable
import platform.AVFAudio.IOBufferDuration
import platform.AVFAudio.currentRoute
import platform.AVFAudio.outputVolume
import platform.AVFAudio.sampleRate
import platform.AVFAudio.setActive
import platform.AVFoundation.AVAsset
import platform.AVFoundation.AVAudioTimePitchAlgorithmSpectral
import platform.AVFoundation.AVAudioTimePitchAlgorithmVarispeed
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeErrorKey
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemNewAccessLogEntryNotification
import platform.AVFoundation.AVPlayerItemNewErrorLogEntryNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerItemTimeJumpedNotification
import platform.AVFoundation.AVPlayerTimeControlStatusPaused
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.CMTimeRangeValue
import platform.AVFoundation.addPeriodicTimeObserverForInterval
import platform.AVFoundation.audioTimePitchAlgorithm
import platform.AVFoundation.automaticallyWaitsToMinimizeStalling
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.error
import platform.AVFoundation.loadedTimeRanges
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.preferredForwardBufferDuration
import platform.AVFoundation.prerollAtRate
import platform.AVFoundation.rate
import platform.AVFoundation.removeTimeObserver
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.status
import platform.AVFoundation.timeControlStatus
import platform.AVFoundation.volume
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.CoreMedia.CMTimeRangeGetEnd
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorFileDoesNotExist
import platform.Foundation.NSURLErrorNoPermissionsToReadFile
import platform.Foundation.NSURLErrorTimedOut
import platform.Foundation.NSUnderlyingErrorKey
import platform.Foundation.NSValue
import platform.Foundation.create
import platform.MediaPlayer.MPChangePlaybackPositionCommandEvent
import platform.MediaPlayer.MPMediaItemArtwork
import platform.MediaPlayer.MPMediaItemPropertyAlbumTitle
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyArtwork
import platform.MediaPlayer.MPMediaItemPropertyPlaybackDuration
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyElapsedPlaybackTime
import platform.MediaPlayer.MPNowPlayingInfoPropertyMediaType
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackQueueCount
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackQueueIndex
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommand
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandHandlerStatusCommandFailed
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess
import platform.UIKit.UIImage
import platform.darwin.NSObjectProtocol
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.TimeSource

internal sealed interface IosPlaybackOverlapEvent {
    val outgoing: Pair<Long, SongItem>
    val incoming: Pair<Long, SongItem>

    data class Started(
        override val outgoing: Pair<Long, SongItem>,
        override val incoming: Pair<Long, SongItem>,
    ) : IosPlaybackOverlapEvent

    data class Finished(
        override val outgoing: Pair<Long, SongItem>,
        override val incoming: Pair<Long, SongItem>,
    ) : IosPlaybackOverlapEvent

    data class Cancelled(
        override val outgoing: Pair<Long, SongItem>,
        override val incoming: Pair<Long, SongItem>,
        val resumed: Pair<Long, SongItem>,
    ) : IosPlaybackOverlapEvent
}

private const val AUTOMIX_PREVIEW_LEAD_IN_MS = 1_500L
private const val AUTOMIX_PREVIEW_LEAD_OUT_MS = 1_500L
private const val AUTOMIX_PREVIEW_ZONE_LEFT = 0.14f
private const val AUTOMIX_MIN_OUTGOING_MS = 20_000L
private const val AUTOMIX_PREVIEW_ZONE_RIGHT = 0.86f
private const val AUTOMIX_INCOMING_BUFFER_DURATION_SEC = 12.0
private const val AUTOMIX_CUE_TOLERANCE_MS = 120L
private const val AUTOMIX_PREVIEW_TICK_MS = 33L
private const val AUTOMIX_PREVIEW_SEEK_TIMEOUT_MS = 4_000L
private const val AUTOMIX_PREVIEW_BUFFER_WAIT_MS = 1_200L
private const val AUTOMIX_PREVIEW_MIN_BUFFER_AHEAD_MS = 1_500L

@OptIn(ExperimentalForeignApi::class)
class MusicPlayer internal constructor(
    initialPlayer: AVPlayer? = null,
    private val activateAudioSession: () -> Unit = { AVAudioSession.sharedInstance().setActive(true, error = null) },
    private val outputVolume: () -> Float,
    private val animatedArtworkService: AnimatedArtworkService = AnimatedArtworkService(GlobalYouTube.client),
) {
    constructor(
        animatedArtworkService: AnimatedArtworkService = AnimatedArtworkService(GlobalYouTube.client),
    ) : this(
        outputVolume = { AVAudioSession.sharedInstance().outputVolume },
        animatedArtworkService = animatedArtworkService,
    )

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var playbackReporter = YouTubePlaybackReporter(scope, GlobalYouTubeRepository.instance)

    private var player: AVPlayer = initialPlayer ?: newPlayer()
    internal var playbackCache: IosPlaybackCache? = null
    internal var onRemotePlay: (() -> Boolean)? = null
    internal var onRemotePause: (() -> Boolean)? = null
    internal var onRemoteToggle: (() -> Boolean)? = null
    internal var onRemoteSkip: ((next: Boolean) -> Boolean)? = null
    private var audioOutputEnabled = true
    internal val sabrPreparationFailures = MutableSharedFlow<IosAudioCaptureFailure>(extraBufferCapacity = 8)
    private val playbackCommandEvents = MutableStateFlow(0L)
    internal val playbackCommands = playbackCommandEvents.asStateFlow()
    internal var audioCaptureFailure: IosAudioCaptureFailure? = null
        private set
    private var playbackCapture: IosPlaybackCapture? = null
        set(value) {
            if (field !== value) playbackCache?.release(field)
            field = value
        }
    private var preparedPlayback: PreparedPlayback? = null
    private var crossfadeStartMs: Long? = null
    private var crossfadeEndMs: Long? = null
    private var crossfadeAwaitingIncoming = false
    private var crossfadeIncomingStallMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var crossfadeOutgoingInstance: Pair<Long, SongItem>? = null
    private var crossfadeIncomingInstance: Pair<Long, SongItem>? = null
    private var crossfadePlaybackReporter: YouTubePlaybackReporter? = null
    private val crossfadeReportingActiveFlow = MutableStateFlow(false)
    internal val isCrossfadeReportingActive: StateFlow<Boolean> = crossfadeReportingActiveFlow.asStateFlow()
    private val crossfadeCacheInstanceFlow = MutableStateFlow<Pair<Long, SongItem>?>(null)
    internal val crossfadeCacheInstance: StateFlow<Pair<Long, SongItem>?> = crossfadeCacheInstanceFlow.asStateFlow()
    private val crossfadeReportingEvents = MutableSharedFlow<IosPlaybackOverlapEvent>(extraBufferCapacity = 8)
    internal val playbackOverlapEvents: SharedFlow<IosPlaybackOverlapEvent> = crossfadeReportingEvents.asSharedFlow()
    private val completedPlaybackInstanceEvents = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    internal val completedPlaybackInstances: SharedFlow<Long> = completedPlaybackInstanceEvents.asSharedFlow()
    private var primaryTapTimeoutJob: Job? = null
    private var currentAutoMixAnalysisJob: Job? = null
    private var preparedAutoMixAnalysisJob: Job? = null
    private var silenceAnalysisJob: Job? = null
    private var silenceMapSongId: String? = null
    private var silenceMapPlaybackInstanceId: Long? = null
    private var silenceIntervals: List<SilenceInterval> = emptyList()
    private var lastSilenceSkipEndMs = 0L
    private var nextPlaybackInstanceId = 0L
    private var playbackInstanceId = 0L
    private val sampleChanges = Channel<Unit>(Channel.CONFLATED)
    private var playbackObservation: IosPlaybackObservation? = null
    private var loadedRangesDirty = true
    private var loadedRanges = emptyList<Pair<Long, Long>>()
    private var uiObserving = false
    private var isPositionSeekPending = false
    private var positionSeekPendingMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var reloadSeekPendingMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var volumeObservation: IosKeyValueObservation? = null
    private var stopAfterSongFade = false
    internal val sleepTimerProgress = MutableSharedFlow<Pair<Long, Long>>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private fun beginPositionSeek() {
        isPositionSeekPending = true
        positionSeekPendingMark = TimeSource.Monotonic.markNow()
    }

    private fun clearPositionSeek() {
        isPositionSeekPending = false
        positionSeekPendingMark = null
    }

    private fun beginReloadSeek() {
        isResourceReloadSeekPending = true
        reloadSeekPendingMark = TimeSource.Monotonic.markNow()
    }

    private fun clearReloadSeek() {
        isResourceReloadSeekPending = false
        reloadSeekPendingMark = null
    }

    private fun expireStalePendingSeeks() {
        val posMark = positionSeekPendingMark
        if (isPositionSeekPending && posMark != null && isPendingSeekTimedOut(posMark.elapsedNow().inWholeMilliseconds)) {
            Logger.w("IosMusicPlayer", "Cleared stale pending position seek after timeout")
            clearPositionSeek()
        }
        val reloadMark = reloadSeekPendingMark
        if (isResourceReloadSeekPending && reloadMark != null && isPendingSeekTimedOut(reloadMark.elapsedNow().inWholeMilliseconds)) {
            Logger.w("IosMusicPlayer", "Cleared stale pending reload seek after timeout")
            clearReloadSeek()
        }
    }

    internal fun setUiObserving(observing: Boolean) {
        uiObserving = observing
        sampleChanges.trySend(Unit)
    }

    internal fun setStopAfterSongFade(enabled: Boolean) {
        if (stopAfterSongFade == enabled) return
        stopAfterSongFade = enabled
        sampleChanges.trySend(Unit)
    }

    internal fun currentPositionMs(): Long {
        val raw =
            if (isAutoMixPreviewActive) {
                previewReturnPositionMs ?: _currentPosition.value
            } else {
                nativePositionMs()
            }
        return raw.coerceAtMost(_duration.value.takeIf { it > 0L } ?: Long.MAX_VALUE)
    }

    private fun nativePositionMs(): Long {
        expireStalePendingSeeks()
        if (isResourceReloadSeekPending || isPositionSeekPending || player.currentItem == null) {
            return _currentPosition.value
        }
        val seconds = CMTimeGetSeconds(player.currentTime())
        return if (seconds.isFinite() && seconds >= 0.0) {
            (seconds * 1000).roundToLong()
        } else {
            _currentPosition.value
        }
    }

    internal var failedPlaybackCategory = PlaybackFailureCategory.UNKNOWN
        private set
    internal var failedPlaybackWanted = false
        private set

    internal var wantsPlayback = false
        private set(value) {
            field = value
            sampleChanges.trySend(Unit)
        }
    private var wasPlayingBeforeInterruption = false
    private var pendingInterruptionRecovery = false
    private val pauseOnMute = PauseOnMuteController()
    private val itemStateObserverTokens = mutableListOf<NSObjectProtocol>()
    private var endObserverToken: NSObjectProtocol? = null
    private var failObserverToken: NSObjectProtocol? = null
    private var interruptionObserverToken: NSObjectProtocol? = null
    private var routeChangeObserverToken: NSObjectProtocol? = null
    private val remoteTargets = mutableListOf<Pair<MPRemoteCommand, Any>>()
    private var publishedDurationMs = -1L
    private var metadataDurationSeconds: Long? = null
    private var artworkJob: Job? = null
    private var animatedArtworkJob: Job? = null
    private var hasActiveNowPlayingSession = false
    private var nowPlayingArtwork: MPMediaItemArtwork? = null
    private var nowPlayingArtworkImage: UIImage? = null
    private var nowPlayingAnimatedArtwork: Map<String, Any> = emptyMap()
    private var activeAnimatedArtworkIds: Set<String> = emptySet()
    private var animatedArtworkAlbumId: String? = null
    private var animatedArtworkSongId: String? = null
    private var animatedArtworkSourceKind: CanvasContentSource? = null
    private var animatedArtworkSettingsKey: List<Any>? = null
    private var didEmitEof = false
    private var pendingEofPlaybackInstanceId: Long? = null
    private var isQueueTransitionPending = false
    private var resourceReloadGeneration = 0L
    private var isResourceReloadSeekPending = false
    private var audioProcessingReady = true
    private var audioTapInstalled = false
    private var audioTapGain = MutableStateFlow(1f)
    private var audioTapAutoMixDsp = MutableStateFlow(AutoMixDeckDspState.BYPASS)
    private val _autoMixIncomingClock = MutableStateFlow<AutoMixIncomingClock?>(null)
    internal val autoMixIncomingClock: StateFlow<AutoMixIncomingClock?> = _autoMixIncomingClock.asStateFlow()
    private val _autoMixTransitioning = MutableStateFlow(false)
    internal val autoMixTransitioning: StateFlow<Boolean> = _autoMixTransitioning.asStateFlow()

    // Published while a plan exists so the UI can mark the mix zone on the progress bar.
    private val _autoMixWindow = MutableStateFlow<AutoMixWindow?>(null)
    val autoMixWindow: StateFlow<AutoMixWindow?> = _autoMixWindow.asStateFlow()
    private var upcomingAutoMixCandidate: SongItem? = null
    private var activeAutoMixPlan: AutoMixPlan? = null
        set(value) {
            field = value
            if (value == null) _autoMixIncomingClock.value = null
            _autoMixTransitioning.value =
                shouldExposeAutoMixTransitioning(hasActivePlan = value != null, isPreviewActive = isAutoMixPreviewActive)
        }
    private var lastOutgoingRateUpdateMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var lastIncomingRateUpdateMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var cachedAutoMixPlanKey: String? = null
    private var cachedAutoMixPlan: AutoMixPlan? = null
    private var previewAutoMixConfig: AutoMixTransitionConfig? = null
    private var previewPlan: AutoMixPlan? = null
    private var previewLeadInMs: Long = 0L
    private var previewLeadOutStartIncomingMs: Long? = null
    private var previewIncomingCued = false
    private var isAutoMixPreviewActive = false
    private var previewReturnPositionMs: Long? = null
    private var previewWasPlaying = false
    private var previewTickerJob: Job? = null
    private var previewFinishJob: Job? = null
    private var previewSeekTimeoutJob: Job? = null
    private var previewBufferWaitJob: Job? = null
    private val _autoMixPreviewProgress = MutableStateFlow<Float?>(null)
    internal val autoMixPreviewProgress: StateFlow<Float?> = _autoMixPreviewProgress.asStateFlow()
    private val activePitchAvailability = MutableStateFlow(MutableStateFlow(false))

    @OptIn(ExperimentalCoroutinesApi::class)
    val isPitchProcessingAvailable: StateFlow<Boolean> =
        activePitchAvailability
            .flatMapLatest {
                it
            }.stateIn(scope, SharingStarted.Eagerly, false)

    private data class PreparedPlayback(
        val song: SongItem,
        var resource: PlaybackResource,
        val player: AVPlayer,
        val item: AVPlayerItem,
        val asset: AVAsset,
        val queueIndex: Int,
        val capture: IosPlaybackCapture? = null,
        var audioProcessingReady: Boolean = true,
        var audioTapInstalled: Boolean = false,
        val audioTapGain: MutableStateFlow<Float> = MutableStateFlow(1f),
        val audioTapAutoMixDsp: MutableStateFlow<AutoMixDeckDspState> = MutableStateFlow(AutoMixDeckDspState.BYPASS),
        val pitchAvailability: MutableStateFlow<Boolean> = MutableStateFlow(canUseIosAudioProcessingTap(resource, resource.url)),
        var observations: List<IosKeyValueObservation> = emptyList(),
        var positionObserver: Any? = null,
        var preCuedStartMs: Long? = null,
        var preCueInFlightMs: Long? = null,
        var preCueStartedMark: TimeSource.Monotonic.ValueTimeMark? = null,
        var preCueFailedAttempts: Int = 0,
        var launchCueInFlight: Boolean = false,
        var mixWindowEnteredMark: TimeSource.Monotonic.ValueTimeMark? = null,
        var tapTimeoutJob: Job? = null,
    ) {
        fun closeObservations() {
            tapTimeoutJob?.cancel()
            tapTimeoutJob = null
            observations.forEach { it.close() }
            observations = emptyList()
            positionObserver?.let(player::removeTimeObserver)
            positionObserver = null
        }
    }

    private data class ResourceReloadFallback(
        val item: AVPlayerItem,
        val resource: PlaybackResource?,
        val metadataDurationSeconds: Long?,
        val durationMs: Long,
        val audioTapInstalled: Boolean,
        val audioTapGain: MutableStateFlow<Float>,
        val audioTapAutoMixDsp: MutableStateFlow<AutoMixDeckDspState>,
        val pitchAvailability: MutableStateFlow<Boolean>,
        val capture: IosPlaybackCapture?,
    )

    private var resourceReloadFallback: ResourceReloadFallback? = null
        set(value) {
            if (field !== value) playbackCache?.release(field?.capture)
            field = value
        }

    private val _currentSong = MutableStateFlow<SongItem?>(null)
    val currentSong: StateFlow<SongItem?> = _currentSong.asStateFlow()
    private val playbackInstanceFlow = MutableStateFlow<Pair<Long, SongItem>?>(null)
    internal val playbackInstance: StateFlow<Pair<Long, SongItem>?> = playbackInstanceFlow.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    private val _isWaitingToPlay = MutableStateFlow(false)
    val isWaitingToPlay: StateFlow<Boolean> = _isWaitingToPlay.asStateFlow()

    private val _volume = MutableStateFlow(1f)
    val volume: StateFlow<Float> = _volume.asStateFlow()
    private var sleepTimerGain: Float = 1f

    fun setSleepTimerGain(gain: Float) {
        sleepTimerGain = gain.coerceIn(0f, 1f)
        applyPlaybackVolume()
    }

    private val _playbackSpeed = MutableStateFlow(normalizePlaybackTempo(Settings.shared.playbackSpeed) ?: 1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()
    private val _playbackPitch = MutableStateFlow(normalizePlaybackTempo(Settings.shared.playbackPitch) ?: 1f)
    val playbackPitch: StateFlow<Float> = _playbackPitch.asStateFlow()
    private val _effectiveTapPitch = MutableStateFlow(computeEffectiveTapPitch(_playbackSpeed.value, _playbackPitch.value))
    private val effectiveTapPitch: StateFlow<Float> = _effectiveTapPitch.asStateFlow()
    val vocalLevel: StateFlow<Float> get() = VocalControlStore.vocalLevel

    private fun isNativeVarispeed(
        speed: Float = _playbackSpeed.value,
        pitch: Float = _playbackPitch.value,
    ): Boolean = abs(speed - pitch) <= 0.005f

    private fun computeEffectiveTapPitch(
        speed: Float,
        pitch: Float,
    ): Float = if (isNativeVarispeed(speed, pitch)) 1f else pitch

    private fun preferredTimePitchAlgorithm(
        speed: Float = _playbackSpeed.value,
        pitch: Float = _playbackPitch.value,
    ) = if (isNativeVarispeed(speed, pitch)) {
        AVAudioTimePitchAlgorithmVarispeed
    } else {
        AVAudioTimePitchAlgorithmSpectral
    }

    private fun syncAudioTimePitchMode() {
        val speed = _playbackSpeed.value
        val pitch = _playbackPitch.value
        val algorithm = preferredTimePitchAlgorithm(speed, pitch)
        _effectiveTapPitch.value = computeEffectiveTapPitch(speed, pitch)
        player.currentItem?.let { item ->
            if (item.audioTimePitchAlgorithm != algorithm) item.audioTimePitchAlgorithm = algorithm
        }
        preparedPlayback?.item?.let { item ->
            if (item.audioTimePitchAlgorithm != algorithm) item.audioTimePitchAlgorithm = algorithm
        }
        if (_isPlaying.value && !isResourceReloadSeekPending) {
            player.rate = speed
        }
        if (crossfadeStartMs != null) {
            preparedPlayback?.player?.rate = speed
        }
    }

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _bufferedPosition = MutableStateFlow(0L)
    val bufferedPosition: StateFlow<Long> = _bufferedPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _currentPlaybackResource = MutableStateFlow<PlaybackResource?>(null)
    val currentPlaybackResource: StateFlow<PlaybackResource?> = _currentPlaybackResource.asStateFlow()

    private val transitionRequestsFlow = MutableSharedFlow<SongItem>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val transitionRequests: SharedFlow<SongItem> = transitionRequestsFlow.asSharedFlow()

    private val preparedPlaybackFailuresFlow =
        MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val preparedPlaybackFailures: SharedFlow<String> = preparedPlaybackFailuresFlow.asSharedFlow()

    private val _queuePlaybackRequests =
        MutableSharedFlow<QueuePlaybackRequest>(
            replay = 0,
            extraBufferCapacity = 64,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    val queuePlaybackRequests: SharedFlow<QueuePlaybackRequest> = _queuePlaybackRequests.asSharedFlow()

    private val nextTrackRequestFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val nextTrackRequests: SharedFlow<Unit> = nextTrackRequestFlow.asSharedFlow()
    private val previousTrackRequestFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val previousTrackRequests: SharedFlow<Unit> = previousTrackRequestFlow.asSharedFlow()
    private val seekRequestFlow =
        MutableSharedFlow<Pair<Long, Boolean>>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val seekRequests: SharedFlow<Pair<Long, Boolean>> = seekRequestFlow.asSharedFlow()

    private var _latestQueuePlaybackRequestId: Long = 0L
    val latestQueuePlaybackRequestId: Long
        get() = _latestQueuePlaybackRequestId

    private val _onEOF =
        MutableSharedFlow<Long>(
            replay = 0,
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    val onEOF: SharedFlow<Long> = _onEOF.asSharedFlow()

    internal var isListenTogetherGuest: () -> Boolean = { false }
    internal var isListenTogetherActive: () -> Boolean = { false }
    private val readinessFlow = MutableStateFlow(PlaybackReadiness.IDLE)
    internal val readiness: StateFlow<PlaybackReadiness> = readinessFlow.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val queue = MusicQueue()
    val songQueue: StateFlow<List<SongItem>> = queue.songs
    val currentMediaItemIndex: StateFlow<Int> = queue.currentIndex

    var videoEnabled: Boolean = false
    var videoFrameListener: ((Any) -> Unit)? = null

    val isShuffleEnabled: Boolean
        get() = queue.isShuffled

    init {
        configureAudioSession(activate = false)
        observeAudioSessionNotifications()
        configureRemoteCommands()

        scope.launch {
            snapshotFlow { Settings.shared.audioNormalization to Settings.shared.loudnessLevel }.distinctUntilChanged().collect {
                applyPlaybackVolume()
            }
        }
        scope.launch {
            snapshotFlow {
                listOf(
                    Settings.shared.crossfadeEnabled,
                    Settings.shared.crossfadeDuration,
                    Settings.shared.crossfadeGapless,
                    Settings.shared.autoMixEnabled,
                    Settings.shared.autoMixPreset,
                    Settings.shared.autoMixBars,
                    Settings.shared.autoMixVolumeCurve,
                    Settings.shared.autoMixEqMode,
                    Settings.shared.autoMixEffect,
                    Settings.shared.autoMixOverridesJson,
                )
            }.distinctUntilChanged()
                .collect {
                    if (!Settings.shared.crossfadeEnabled && !Settings.shared.autoMixEnabled && !isAutoMixPreviewActive) {
                        cancelActiveCrossfade()
                    }
                    invalidateAutoMixPlanCache()
                    sampleChanges.trySend(Unit)
                }
        }
        scope.launch {
            combine(
                snapshotFlow { Settings.shared.pauseOnMute },
                _isPlaying,
                pauseOnMute.isPausedByMute,
            ) { enabled, playing, pausedByMute ->
                enabled to (playing || pausedByMute)
            }.distinctUntilChanged().collectLatest { (enabled, active) ->
                if (!enabled) {
                    pauseOnMute.reset()
                } else if (active) {
                    val observation =
                        IosKeyValueObservation(AVAudioSession.sharedInstance(), listOf("outputVolume"), scope) {
                            outputVolumeChanged()
                        }
                    volumeObservation = observation
                    try {
                        pauseOnMute.reset(muted = outputVolume() <= 0f)
                        awaitCancellation()
                    } finally {
                        observation.close()
                        if (volumeObservation === observation) volumeObservation = null
                    }
                }
            }
        }
        scope.launch {
            snapshotFlow { Settings.shared.skipSilence }.distinctUntilChanged().collect { enabled ->
                if (enabled) {
                    val song = _currentSong.value
                    val resource = _currentPlaybackResource.value
                    if (song != null && resource != null) startSilenceAnalysis(song, resource)
                } else {
                    silenceAnalysisJob?.cancel()
                    silenceAnalysisJob = null
                    silenceMapSongId = null
                    silenceMapPlaybackInstanceId = null
                    silenceIntervals = emptyList()
                }
                sampleChanges.trySend(Unit)
            }
        }
        scope.launch {
            combine(songQueue, currentMediaItemIndex) { _, _ -> Unit }.collect { sampleChanges.trySend(Unit) }
        }
        scope.launch {
            var initialized = false
            combine(
                snapshotFlow { nowPlayingAnimatedArtworkSettingsKey() },
                PlaybackNetworkStateStore.state,
            ) { key, network -> key to Settings.shared.isAnimatedArtworkAllowedOnNetwork(network) }
                .distinctUntilChanged()
                .collect { (_, allowed) ->
                    if (!initialized) {
                        initialized = true
                        return@collect
                    }
                    if (!hasActiveNowPlayingSession) return@collect
                    val song = _currentSong.value ?: return@collect
                    if (!allowed || !isNowPlayingArtworkSourceEnabled()) {
                        clearNowPlayingAnimatedArtwork(updateInfo = true)
                    } else {
                        loadNowPlayingAnimatedArtwork(song, forceReload = true)
                    }
                }
        }
        scope.launch {
            var lastPublishedRendering: Boolean? = null
            for (signal in sampleChanges) {
                if (_currentSong.value == null) continue
                val activePlayer = player
                val isRendering = activePlayer.timeControlStatus == AVPlayerTimeControlStatusPlaying
                _isWaitingToPlay.value = activePlayer.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
                val rawCurrentSec = CMTimeGetSeconds(activePlayer.currentTime())
                val currentSec = if (rawCurrentSec.isFinite() && rawCurrentSec >= 0.0) rawCurrentSec else null
                val currentItem = activePlayer.currentItem
                if (currentItem != null) {
                    if (currentItem.status == AVPlayerItemStatusFailed) {
                        handlePlaybackFailed()
                    } else {
                        readinessFlow.value =
                            if (currentItem.status ==
                                AVPlayerItemStatusReadyToPlay
                            ) {
                                PlaybackReadiness.READY
                            } else {
                                PlaybackReadiness.BUFFERING
                            }
                        if (currentItem.status == AVPlayerItemStatusReadyToPlay && isRendering) resourceReloadFallback = null
                        val durSec = CMTimeGetSeconds(currentItem.duration)
                        val actualDurMs = if (durSec.isFinite() && durSec > 0) (durSec * 1000).toLong() else 0L
                        val durationMs = updatePlaybackDuration(actualDurMs)
                        val nativeEndMs = correctedNativeDurationMs(durationMs, actualDurMs)
                        val currentMs = currentSec?.let { (it * 1000).roundToLong() } ?: 0L
                        if (loadedRangesDirty) {
                            loadedRangesDirty = false
                            loadedRanges =
                                currentItem.loadedTimeRanges.mapNotNull { value ->
                                    val range = (value as? NSValue)?.CMTimeRangeValue ?: return@mapNotNull null
                                    val start = range.useContents { CMTimeGetSeconds(start.readValue()) }
                                    val end = CMTimeGetSeconds(CMTimeRangeGetEnd(range))
                                    if (start.isFinite() && end.isFinite() && start >= 0.0 && end >= start) {
                                        (start * 1000).toLong() to (end * 1000).toLong()
                                    } else {
                                        null
                                    }
                                }
                        }
                        if (!isAutoMixPreviewActive) {
                            _bufferedPosition.value = loadedPlaybackBufferEndMs(currentMs, durationMs, loadedRanges)
                        }
                        expireStalePendingSeeks()
                        if (currentSec != null && !isResourceReloadSeekPending && !isPositionSeekPending) {
                            // The dual-deck AutoMix audition is pure listening: the visible position,
                            // lyrics, progress bar and play history stay frozen where the user left
                            // them, while the preview ticker drives its own waveform clock.
                            if (!isAutoMixPreviewActive) {
                                _currentPosition.value = currentMs.coerceAtMost(_duration.value.takeIf { it > 0L } ?: Long.MAX_VALUE)
                                skipDetectedSilence(currentMs)
                                if (!isPositionSeekPending) updatePreparedPlayback(currentMs, nativeEndMs.takeIf { it > 0L } ?: durationMs)
                            }
                            if (player == activePlayer && nativeEndMs != actualDurMs && currentMs >= nativeEndMs) {
                                notifyPlaybackEnded()
                            }
                        }
                    }
                }

                val currentlyRendering =
                    if (player == activePlayer) isRendering else player.timeControlStatus == AVPlayerTimeControlStatusPlaying
                if (lastPublishedRendering != currentlyRendering) {
                    lastPublishedRendering = currentlyRendering
                    if (wantsPlayback || !currentlyRendering) updateNowPlayingInfo()
                }

                val overlap = crossfadeIncomingInstance?.takeIf { crossfadeReportingActiveFlow.value }
                val overlapPlayer = preparedPlayback?.takeIf { overlap != null }?.player
                val overlapPositionSeconds = overlapPlayer?.let { CMTimeGetSeconds(it.currentTime()) }
                if (overlap != null && overlapPlayer != null) {
                    playbackReporter.onPlaybackSample(
                        playbackInstanceId = requireNotNull(crossfadeOutgoingInstance).first,
                        resource = _currentPlaybackResource.value,
                        positionMs = _currentPosition.value,
                        isRendering = currentlyRendering,
                        wantsPlayback = wantsPlayback,
                        playbackSpeed = _playbackSpeed.value,
                    )
                    requireNotNull(crossfadePlaybackReporter).onPlaybackSample(
                        playbackInstanceId = overlap.first,
                        resource = preparedPlayback?.resource,
                        positionMs =
                            overlapPositionSeconds
                                ?.takeIf { it.isFinite() && it >= 0.0 }
                                ?.let { (it * 1000).toLong() }
                                ?: 0L,
                        isRendering = overlapPlayer.timeControlStatus == AVPlayerTimeControlStatusPlaying,
                        wantsPlayback = wantsPlayback,
                        playbackSpeed = _playbackSpeed.value,
                    )
                } else {
                    playbackReporter.onPlaybackSample(
                        playbackInstanceId = playbackInstanceId,
                        resource = _currentPlaybackResource.value,
                        positionMs = _currentPosition.value,
                        isRendering = currentlyRendering,
                        wantsPlayback = wantsPlayback,
                        playbackSpeed = _playbackSpeed.value,
                    )
                }
                sleepTimerProgress.tryEmit(_currentPosition.value to _duration.value)
                updatePlaybackObservation()
            }
        }
    }

    private fun newPlayer(): AVPlayer =
        AVPlayer().apply {
            automaticallyWaitsToMinimizeStalling = true
        }

    internal fun updatePlaybackDuration(nativeDurationMs: Long): Long {
        val durationMs = preferredPlaybackDurationMs(metadataDurationSeconds, nativeDurationMs)
        if (durationMs <= 0L) return durationMs
        _duration.value = durationMs
        if (publishedDurationMs != durationMs) updateNowPlayingInfo()
        if (metadataDurationSeconds == null && nativeDurationMs > 0L && !isQueueTransitionPending &&
            queue.currentItem()?.id == _currentSong.value?.id
        ) {
            queue.updateCurrentDuration((durationMs + 999L) / 1000L)?.let { updatedSong ->
                _currentSong.value = updatedSong
                playbackInstanceFlow.value =
                    playbackInstanceFlow.value?.let { instance ->
                        if (instance.second.id == updatedSong.id) instance.first to updatedSong else instance
                    }
            }
        }
        return durationMs
    }

    private fun configureAudioSession(activate: Boolean = true) {
        runCatching {
            val session = AVAudioSession.sharedInstance()
            // Reapplying the category to an active session can reconfigure the audio route on resume.
            if (session.category != AVAudioSessionCategoryPlayback) {
                session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            }
            if (activate) {
                activateAudioSession()
                logAudioSession("iOS audio session activated")
            }
        }
    }

    private fun logAudioSession(
        message: String,
        reason: String? = null,
    ) {
        val session = AVAudioSession.sharedInstance()
        PlaybackEventLog.info(
            PlaybackEventKind.PLAYER,
            message,
            details =
                buildMap {
                    put("category", session.category.orEmpty())
                    put("mode", session.mode.orEmpty())
                    put("categoryOptions", session.categoryOptions.toString())
                    put(
                        "outputPorts",
                        session.currentRoute.outputs
                            .filterIsInstance<AVAudioSessionPortDescription>()
                            .joinToString(",") { it.portType.orEmpty() },
                    )
                    put(
                        "inputPorts",
                        session.currentRoute.inputs
                            .filterIsInstance<AVAudioSessionPortDescription>()
                            .joinToString(",") { it.portType.orEmpty() },
                    )
                    put("sessionSampleRate", session.sampleRate.toString())
                    put("ioBufferDuration", session.IOBufferDuration.toString())
                    reason?.let { put("routeChangeReason", it) }
                },
        )
    }

    private fun observeAudioSessionNotifications() {
        val center = NSNotificationCenter.defaultCenter
        interruptionObserverToken =
            center.addObserverForName(
                name = AVAudioSessionInterruptionNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue,
            ) { notification ->
                val userInfo = notification?.userInfo ?: return@addObserverForName
                val typeNumber = userInfo[AVAudioSessionInterruptionTypeKey] as? NSNumber ?: return@addObserverForName
                if (typeNumber.unsignedLongValue == AVAudioSessionInterruptionTypeBegan) {
                    val pausedPending = onRemotePause?.invoke() == true
                    if (wantsPlayback) {
                        pause()
                        wasPlayingBeforeInterruption = true
                    } else if (pausedPending) {
                        wasPlayingBeforeInterruption = true
                        pendingInterruptionRecovery = true
                    }
                } else if (typeNumber.unsignedLongValue == AVAudioSessionInterruptionTypeEnded) {
                    val optionsNumber = userInfo[AVAudioSessionInterruptionOptionKey] as? NSNumber
                    val options = optionsNumber?.unsignedLongValue ?: 0UL
                    val shouldResume = (options and AVAudioSessionInterruptionOptionShouldResume) != 0UL
                    if (wasPlayingBeforeInterruption) {
                        wasPlayingBeforeInterruption = false
                        pendingInterruptionRecovery = false
                        if (shouldResume && onRemotePlay?.invoke() != true) {
                            resume()
                        }
                    }
                }
            }

        routeChangeObserverToken =
            center.addObserverForName(
                name = AVAudioSessionRouteChangeNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue,
            ) { notification ->
                val userInfo = notification?.userInfo ?: return@addObserverForName
                val reasonNumber = userInfo[AVAudioSessionRouteChangeReasonKey] as? NSNumber ?: return@addObserverForName
                logAudioSession("iOS audio route changed", reasonNumber.unsignedLongValue.toString())
                if (reasonNumber.unsignedLongValue == AVAudioSessionRouteChangeReasonOldDeviceUnavailable) {
                    wasPlayingBeforeInterruption = false
                    pendingInterruptionRecovery = false
                    onRemotePause?.invoke()
                    if (wantsPlayback) {
                        pause()
                    }
                }
            }
    }

    fun play(
        song: SongItem,
        url: String,
    ) {
        play(song, url, emptyMap(), resource = null)
    }

    private fun play(
        song: SongItem,
        url: String,
        headers: Map<String, String>,
        resource: PlaybackResource?,
        preservePlaybackInstance: Boolean = false,
        startPlaying: Boolean = true,
        startPositionMs: Long = 0L,
        explicitPositionMs: Long? = null,
        preferResourceDuration: Boolean = false,
    ): Boolean {
        pauseOnMute.cancelResume()
        val wasPlaying = wantsPlayback
        val positionMs =
            explicitPositionMs?.coerceAtLeast(0L)
                ?: if (preservePlaybackInstance) currentPositionMs() else startPositionMs.coerceAtLeast(0L)
        if (!preservePlaybackInstance) _loadError.value = null

        val nsUrl =
            NSURL.URLWithString(url) ?: run {
                if (!preservePlaybackInstance) _loadError.value = "invalid-playback-url"
                return false
            }
        if (preservePlaybackInstance) _loadError.value = null
        audioCaptureFailure = null
        val reusablePrepared =
            preparedPlayback?.takeIf {
                !preservePlaybackInstance && it.song.id == song.id && it.resource.url == url &&
                    it.resource.headers == headers
            }

        if (!preservePlaybackInstance) {
            clearAutoMixPreviewState()
            currentAutoMixAnalysisJob?.cancel()
            currentAutoMixAnalysisJob = null
            silenceAnalysisJob?.cancel()
            silenceAnalysisJob = null
            silenceMapSongId = null
            silenceMapPlaybackInstanceId = null
            silenceIntervals = emptyList()
            resourceReloadGeneration++
            clearReloadSeek()
            clearPositionSeek()
            resourceReloadFallback = null
            if (reusablePrepared != null) {
                reusablePrepared.closeObservations()
                reusablePrepared.player.pause()
                preparedPlayback = null
                crossfadeStartMs = null
                crossfadeEndMs = null
                crossfadeAwaitingIncoming = false
                crossfadeIncomingStallMark = null
            } else {
                cancelPreparedPlayback()
            }
            upcomingAutoMixCandidate = null
            invalidateAutoMixPlanCache()
            _autoMixWindow.value = null
            finishPlaybackReporting()
            cleanupItemObservers()
            playbackInstanceId = ++nextPlaybackInstanceId
            playbackInstanceFlow.value = playbackInstanceId to song
            _currentPosition.value = positionMs
        } else {
            if (resourceReloadFallback == null) {
                player.currentItem?.let { previousItem ->
                    resourceReloadFallback =
                        ResourceReloadFallback(
                            item = previousItem,
                            resource = _currentPlaybackResource.value,
                            metadataDurationSeconds = metadataDurationSeconds,
                            durationMs = _duration.value,
                            audioTapInstalled = audioTapInstalled,
                            audioTapGain = audioTapGain,
                            audioTapAutoMixDsp = audioTapAutoMixDsp,
                            pitchAvailability = activePitchAvailability.value,
                            capture = playbackCapture?.also { it.users++ },
                        )
                }
            }
            cleanupItemObservers()
            clearReloadSeek()
            clearPositionSeek()
        }
        readinessFlow.value = PlaybackReadiness.BUFFERING
        _currentPlaybackResource.value = resource
        _currentSong.value = song
        metadataDurationSeconds =
            if (preferResourceDuration) {
                resource?.durationSeconds?.takeIf { it > 0L } ?: song.duration?.takeIf { it > 0L }
            } else {
                song.duration?.takeIf { it > 0L } ?: resource?.durationSeconds?.takeIf { it > 0L }
            }
        _duration.value = preferredPlaybackDurationMs(metadataDurationSeconds, nativeDurationMs = 0L)
        _bufferedPosition.value = 0L
        publishedDurationMs = -1L
        didEmitEof = false
        pendingEofPlaybackInstanceId = null
        if (!preservePlaybackInstance) {
            if (!(pendingInterruptionRecovery && !startPlaying && isQueueTransitionPending)) {
                pendingInterruptionRecovery = false
                wasPlayingBeforeInterruption = false
            }
            loadNowPlayingArtwork(song)
        }

        val capture = if (reusablePrepared != null) reusablePrepared.capture else resource?.let { playbackCache?.acquire(it) }
        if (resource != null && resource.requiresIosAudioCapture && capture == null) {
            audioCaptureFailure = IosAudioCaptureFailure(resource, if (preservePlaybackInstance) wasPlaying else startPlaying)
            val fallback = resourceReloadFallback
            if (preservePlaybackInstance && fallback != null) {
                if (resource.isSabr) sabrPreparationFailures.tryEmit(checkNotNull(audioCaptureFailure))
                restoreReloadFallback(fallback)
            } else {
                _loadError.value = "unsupported-audio-representation"
            }
            return false
        }
        val asset =
            reusablePrepared?.asset ?: capture?.asset ?: AVURLAsset(
                uRL = nsUrl,
                options = headers.takeIf { it.isNotEmpty() }?.let { mapOf("AVURLAssetHTTPHeaderFieldsKey" to it) },
            )
        val playerItem = reusablePrepared?.item ?: AVPlayerItem(asset = asset)
        playerItem.audioTimePitchAlgorithm = preferredTimePitchAlgorithm()
        if (reusablePrepared != null) {
            val previousPlayer = player
            previousPlayer.pause()
            previousPlayer.replaceCurrentItemWithPlayerItem(null)
            player = reusablePrepared.player
            player.automaticallyWaitsToMinimizeStalling = true
            playerItem.preferredForwardBufferDuration = 0.0
            preparedPlayback = null
            if (positionMs <= 0L) {
                val generation = resourceReloadGeneration
                beginPositionSeek()
                player.seekToTime(
                    CMTimeMakeWithSeconds(0.0, 600),
                    toleranceBefore = CMTimeMakeWithSeconds(0.0, 600),
                    toleranceAfter = CMTimeMakeWithSeconds(0.0, 600),
                ) {
                    scope.launch(Dispatchers.Main.immediate) {
                        if (generation == resourceReloadGeneration) {
                            clearPositionSeek()
                            sampleChanges.trySend(Unit)
                        }
                    }
                }
            }
        } else {
            player.replaceCurrentItemWithPlayerItem(playerItem)
        }
        if (playbackCapture === capture) playbackCache?.release(capture) else playbackCapture = capture
        audioTapInstalled = reusablePrepared?.audioTapInstalled ?: false
        audioTapGain = reusablePrepared?.audioTapGain ?: MutableStateFlow(1f)
        audioTapAutoMixDsp = reusablePrepared?.audioTapAutoMixDsp ?: MutableStateFlow(AutoMixDeckDspState.BYPASS)
        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        activeAutoMixPlan = null
        activePitchAvailability.value = reusablePrepared?.pitchAvailability ?: MutableStateFlow(canUseIosAudioProcessingTap(resource, url))
        audioProcessingReady = reusablePrepared?.audioProcessingReady ?: !canUseIosAudioProcessingTap(resource, url)
        primaryTapTimeoutJob?.cancel()
        primaryTapTimeoutJob = null
        if (reusablePrepared == null && !audioProcessingReady) {
            installIosAudioProcessingTap(
                scope,
                asset,
                playerItem,
                audioTapGain,
                effectiveTapPitch,
                activePitchAvailability.value,
                audioTapAutoMixDsp,
                vocalLevel,
            ) { installed ->
                scope.launch(Dispatchers.Main.immediate) {
                    // currentItem may return a different Kotlin wrapper, so compare the native items.
                    if (player.currentItem != playerItem) return@launch
                    primaryTapTimeoutJob?.cancel()
                    primaryTapTimeoutJob = null
                    audioTapInstalled = installed
                    audioProcessingReady = true
                    applyPlaybackVolume()
                    if (wantsPlayback && !isResourceReloadSeekPending) {
                        configureAudioSession()
                        player.play()
                        if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
                    }
                }
            }
            primaryTapTimeoutJob =
                scope.launch {
                    delay(AUTOMIX_PRIMARY_TAP_TIMEOUT_MS)
                    if (player.currentItem != playerItem || audioProcessingReady) return@launch
                    Logger.w("MusicPlayer", "Primary audio tap install timed out; resuming playback without waiting id=${song.id}")
                    audioProcessingReady = true
                    applyPlaybackVolume()
                    if (wantsPlayback && !isResourceReloadSeekPending) {
                        configureAudioSession()
                        player.play()
                        if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
                    }
                }
        }
        observePlayerItem(playerItem)
        resource?.let {
            startSilenceAnalysis(song, it)
            startAutoMixAnalysisIfLocal(song, it)
        }
        if (preservePlaybackInstance) {
            playbackReporter.onPlaybackRecovered(
                previousPlaybackInstanceId = playbackInstanceId,
                playbackInstanceId = playbackInstanceId,
                positionMs = positionMs,
                format = resource?.itag,
            )
        }
        if (!preservePlaybackInstance) {
            isQueueTransitionPending = false
            pendingInterruptionRecovery = false
        }
        applyPlaybackVolume()
        if (!preservePlaybackInstance) {
            wantsPlayback = startPlaying
            _isPlaying.value = startPlaying
        }
        if (preservePlaybackInstance || positionMs > 0L) {
            val generation = ++resourceReloadGeneration
            val instanceId = playbackInstanceId
            clearPositionSeek()
            if (positionMs > 0L) {
                beginReloadSeek()
                player.pause()
                val targetTime = CMTimeMakeWithSeconds(positionMs.toDouble() / 1000.0, 600)
                val zeroCMTime = CMTimeMakeWithSeconds(0.0, 600)
                player.seekToTime(targetTime, toleranceBefore = zeroCMTime, toleranceAfter = zeroCMTime) {
                    scope.launch(Dispatchers.Main.immediate) {
                        if (generation == resourceReloadGeneration) {
                            clearReloadSeek()
                            sampleChanges.trySend(Unit)
                            if (wantsPlayback && playbackInstanceId == instanceId && audioProcessingReady) {
                                configureAudioSession()
                                player.play()
                                if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
                            }
                        }
                    }
                }
            } else if (wasPlaying && audioProcessingReady) {
                configureAudioSession()
                player.play()
                if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
            } else {
                player.pause()
            }
            _currentPosition.value = positionMs
        } else {
            if (startPlaying && audioProcessingReady) {
                configureAudioSession()
                player.play()
                if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
            } else {
                player.pause()
            }
            wantsPlayback = startPlaying
            _isPlaying.value = startPlaying
        }
        updateNowPlayingInfo()
        return true
    }

    internal fun replacePlaybackResource(
        song: SongItem,
        resource: PlaybackResource,
    ): Boolean {
        if (_currentSong.value?.id != song.id || playbackInstanceId == 0L) return false
        cancelActiveCrossfade()
        return play(song, resource.url, resource.headers, resource, preservePlaybackInstance = true)
    }

    internal fun replacePlaybackResourceAt(
        song: SongItem,
        resource: PlaybackResource,
        positionMs: Long,
        preferResourceDuration: Boolean = false,
    ): Boolean {
        if (_currentSong.value?.id != song.id || playbackInstanceId == 0L) return false
        cancelActiveCrossfade()
        return play(
            song,
            resource.url,
            resource.headers,
            resource,
            preservePlaybackInstance = true,
            explicitPositionMs = positionMs,
            preferResourceDuration = preferResourceDuration,
        )
    }

    internal suspend fun replacePlaybackResourceInBackground(
        song: SongItem,
        resource: PlaybackResource,
        shouldCommit: () -> Boolean,
    ): Boolean =
        replacePlaybackResourceInBackground(
            song = song,
            resource = resource,
            mapPosition = { it },
            preferResourceDuration = false,
            leadMs = 1_000L,
            shouldCommit = shouldCommit,
        )

    internal suspend fun replacePlaybackResourceInBackground(
        song: SongItem,
        resource: PlaybackResource,
        mapPosition: (Long) -> Long,
        preferResourceDuration: Boolean,
        leadMs: Long,
        shouldCommit: () -> Boolean,
    ): Boolean =
        withContext(Dispatchers.Main.immediate) {
            if (!shouldCommit() || _currentSong.value?.id != song.id) return@withContext false
            val source = player
            val instance = playbackInstanceId
            val prepared = createPreparedPlayback(song, resource, queue.currentIndex.value) ?: return@withContext false
            var committed = false

            fun isCurrent() = shouldCommit() && player === source && playbackInstanceId == instance
            try {
                withTimeoutOrNull(if (resource.isSabr) IOS_SABR_PREPARATION_TIMEOUT_MS else 5_000L) {
                    while (isCurrent() && (prepared.item.status != AVPlayerItemStatusReadyToPlay || !prepared.audioProcessingReady)) {
                        if (prepared.item.status == AVPlayerItemStatusFailed) {
                            return@withTimeoutOrNull false
                        }
                        delay(20L)
                    }
                    var stalled = false

                    fun advancing() = wantsPlayback && !stalled
                    while (isCurrent()) {
                        val playing = advancing()
                        val handoffSourceMs = currentPositionMs() + if (playing) leadMs else 0L
                        val targetMs = mapPosition(handoffSourceMs).coerceAtLeast(0L)
                        val sought =
                            suspendCancellableCoroutine<Boolean> { continuation ->
                                val time = CMTimeMakeWithSeconds(targetMs.toDouble() / 1000.0, 600)
                                val zero = CMTimeMakeWithSeconds(0.0, 600)
                                prepared.player.seekToTime(time, toleranceBefore = zero, toleranceAfter = zero) { finished ->
                                    if (continuation.isActive) continuation.resume(finished)
                                }
                            }
                        if (!sought || !isCurrent()) return@withTimeoutOrNull false
                        if (playing) {
                            val ready =
                                suspendCancellableCoroutine<Boolean> { continuation ->
                                    prepared.player.prerollAtRate(_playbackSpeed.value) { finished ->
                                        if (continuation.isActive) continuation.resume(finished)
                                    }
                                }
                            if (!ready && prepared.item.status == AVPlayerItemStatusFailed) return@withTimeoutOrNull false
                        }
                        var lastPositionMs = currentPositionMs()
                        var lastProgress = TimeSource.Monotonic.markNow()
                        while (isCurrent() && playing == advancing() && playing && lastPositionMs < handoffSourceMs - 20L) {
                            delay(10L)
                            val positionMs = currentPositionMs()
                            if (positionMs != lastPositionMs) {
                                lastPositionMs = positionMs
                                lastProgress = TimeSource.Monotonic.markNow()
                            } else if (lastProgress.elapsedNow() >= WARM_REPLACEMENT_STALL) {
                                stalled = true
                            }
                        }
                        if (!isCurrent()) return@withTimeoutOrNull false
                        if (playing != advancing() || (playing && abs(currentPositionMs() - handoffSourceMs) > 120L)) continue

                        cancelPreparedPlayback()
                        cleanupItemObservers()
                        prepared.closeObservations()
                        source.pause()
                        player = prepared.player
                        if (playbackCapture ===
                            prepared.capture
                        ) {
                            playbackCache?.release(prepared.capture)
                        } else {
                            playbackCapture = prepared.capture
                        }
                        audioProcessingReady = prepared.audioProcessingReady
                        audioTapInstalled = prepared.audioTapInstalled
                        audioTapGain = prepared.audioTapGain
                        audioTapAutoMixDsp = prepared.audioTapAutoMixDsp
                        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
                        activeAutoMixPlan = null
                        activePitchAvailability.value = prepared.pitchAvailability
                        resourceReloadGeneration++
                        clearReloadSeek()
                        clearPositionSeek()
                        resourceReloadFallback = null
                        _currentPosition.value = targetMs
                        _currentPlaybackResource.value = resource
                        _loadError.value = null
                        metadataDurationSeconds =
                            if (preferResourceDuration) {
                                resource.durationSeconds?.takeIf { it > 0L } ?: song.duration?.takeIf { it > 0L }
                            } else {
                                song.duration?.takeIf { it > 0L } ?: resource.durationSeconds?.takeIf { it > 0L }
                            }
                        val itemDurationSec = CMTimeGetSeconds(prepared.item.duration)
                        val nativeDurationMs =
                            if (itemDurationSec.isFinite() && itemDurationSec > 0.0) {
                                (itemDurationSec * 1000.0).toLong()
                            } else {
                                0L
                            }
                        _duration.value = preferredPlaybackDurationMs(metadataDurationSeconds, nativeDurationMs)
                        publishedDurationMs = -1L
                        observePlayerItem(prepared.item)
                        playbackReporter.onPlaybackRecovered(instance, instance, targetMs, format = resource.itag)
                        applyPlaybackVolume()
                        if (wantsPlayback) {
                            player.play()
                            if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
                        }
                        source.replaceCurrentItemWithPlayerItem(null)
                        committed = true
                        updateNowPlayingInfo()
                        return@withTimeoutOrNull true
                    }
                    false
                } ?: false
            } finally {
                if (!committed) {
                    if (resource.isSabr && isCurrent() && currentCoroutineContext().isActive) {
                        sabrPreparationFailures.tryEmit(IosAudioCaptureFailure(resource, wantsPlayback, prepared.capture?.failure))
                    }
                    prepared.closeObservations()
                    prepared.player.pause()
                    prepared.player.replaceCurrentItemWithPlayerItem(null)
                    playbackCache?.release(prepared.capture)
                }
            }
        }

    fun play(
        song: SongItem,
        resource: PlaybackResource,
        startPlaying: Boolean = true,
        startPositionMs: Long = 0L,
    ) {
        play(song, resource.url, resource.headers, resource, startPlaying = startPlaying, startPositionMs = startPositionMs)
    }

    fun pause() {
        playbackCommandEvents.update { it + 1 }
        failedPlaybackWanted = false
        _currentPosition.value = currentPositionMs()
        pauseOnMute.cancelResume()
        wasPlayingBeforeInterruption = false
        pendingInterruptionRecovery = false
        clearAutoMixPreviewState()
        cancelActiveCrossfade()
        player.pause()
        wantsPlayback = false
        _isPlaying.value = false
        playbackReporter.onPlaybackSample(
            playbackInstanceId = playbackInstanceId,
            resource = _currentPlaybackResource.value,
            positionMs = _currentPosition.value,
            isRendering = false,
            wantsPlayback = false,
            playbackSpeed = _playbackSpeed.value,
        )
        updateNowPlayingInfo()
    }

    internal fun suspendForQueueTransition(nextVideoId: String? = null) {
        if (preparedPlayback?.song?.id != nextVideoId) cancelPreparedPlayback()
        if (_currentSong.value?.id != nextVideoId) {
            upcomingAutoMixCandidate = null
            invalidateAutoMixPlanCache()
            _autoMixWindow.value = null
            resourceReloadFallback = null
            if (_currentPlaybackResource.value?.isSabr == true) playbackCapture = null
        }
        pendingEofPlaybackInstanceId = null
        isQueueTransitionPending = true
        pause()
    }

    internal fun cancelQueueTransition() {
        isQueueTransitionPending = false
        pendingInterruptionRecovery = false
    }

    fun resume() {
        playbackCommandEvents.update { it + 1 }
        pauseOnMute.cancelResume()
        if (isQueueTransitionPending) return
        wasPlayingBeforeInterruption = false
        pendingInterruptionRecovery = false
        if (_currentPlaybackResource.value == null || _loadError.value != null) {
            _currentSong.value?.let { emitQueuePlayback(it) }
            return
        }
        if (isResourceReloadSeekPending || !audioProcessingReady) {
            wantsPlayback = true
            _isPlaying.value = true
            updateNowPlayingInfo()
            return
        }
        configureAudioSession()
        player.play()
        if (_playbackSpeed.value != 1f) {
            player.rate = _playbackSpeed.value
        }
        wantsPlayback = true
        _isPlaying.value = true
        updateNowPlayingInfo()
    }

    internal fun outputVolumeChanged() {
        if (Settings.shared.pauseOnMute && (_isPlaying.value || pauseOnMute.isPausedByMute.value)) {
            pauseOnMute.onVolumeChanged(
                muted = outputVolume() <= 0f,
                enabled = Settings.shared.pauseOnMute,
                playing = _isPlaying.value,
                pause = ::pause,
                resume = ::resume,
            )
        }
    }

    fun stop() {
        pendingEofPlaybackInstanceId = null
        didEmitEof = false
        pauseOnMute.cancelResume()
        readinessFlow.value = PlaybackReadiness.IDLE
        isQueueTransitionPending = false
        wasPlayingBeforeInterruption = false
        pendingInterruptionRecovery = false
        cancelPreparedPlayback()
        upcomingAutoMixCandidate = null
        _autoMixWindow.value = null
        silenceAnalysisJob?.cancel()
        silenceAnalysisJob = null
        silenceMapSongId = null
        silenceMapPlaybackInstanceId = null
        silenceIntervals = emptyList()
        resourceReloadGeneration++
        clearReloadSeek()
        clearPositionSeek()
        resourceReloadFallback = null
        finishPlaybackReporting()
        cleanupItemObservers()
        player.replaceCurrentItemWithPlayerItem(null)
        playbackCapture = null
        _currentPlaybackResource.value = null
        player.pause()
        wantsPlayback = false
        _isPlaying.value = false
        _currentPosition.value = 0L
        hasActiveNowPlayingSession = false
        artworkJob?.cancel()
        artworkJob = null
        nowPlayingArtwork = null
        nowPlayingArtworkImage = null
        clearNowPlayingAnimatedArtwork(updateInfo = false)
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
    }

    fun seekTo(position: Long) {
        playbackCommandEvents.update { it + 1 }
        _currentPosition.value = currentPositionMs()
        clearAutoMixPreviewState()
        sampleChanges.trySend(Unit)
        cancelActiveCrossfade()
        lastSilenceSkipEndMs = 0L
        val resumeAfterReloadSeek = isResourceReloadSeekPending && wantsPlayback
        val seekGeneration = ++resourceReloadGeneration
        val seekPlaybackInstanceId = playbackInstanceId
        clearReloadSeek()
        didEmitEof = false
        pendingEofPlaybackInstanceId = null
        playbackReporter.onSeek(
            playbackInstanceId = playbackInstanceId,
            fromPositionMs = _currentPosition.value,
            toPositionMs = position,
            continuePlaying = wantsPlayback,
        )
        beginPositionSeek()
        val seconds = position.toDouble() / 1000.0
        val targetTime = CMTimeMakeWithSeconds(seconds, 600)
        val zeroCMTime = CMTimeMakeWithSeconds(0.0, 600)
        player.seekToTime(
            targetTime,
            toleranceBefore = zeroCMTime,
            toleranceAfter = zeroCMTime,
        ) { _ ->
            scope.launch(Dispatchers.Main.immediate) {
                if (seekGeneration == resourceReloadGeneration && seekPlaybackInstanceId == playbackInstanceId) {
                    clearPositionSeek()
                    sampleChanges.trySend(Unit)
                    if (resumeAfterReloadSeek && wantsPlayback) {
                        configureAudioSession()
                        player.play()
                    }
                    if (wantsPlayback && _playbackSpeed.value != 1f) {
                        player.rate = _playbackSpeed.value
                    }
                }
            }
        }
        _currentPosition.value = position
        updateNowPlayingInfo()
    }

    fun setVolume(level: Int) {
        _volume.value = level.coerceIn(0, 100).toFloat() / 100f
        applyPlaybackVolume()
    }

    internal fun setAudioOutputEnabled(enabled: Boolean) {
        if (audioOutputEnabled == enabled) return
        audioOutputEnabled = enabled
        applyPlaybackVolume()
    }

    internal fun setExternalReportingEnabled(enabled: Boolean) {
        playbackReporter.setReportingEnabled(enabled)
    }

    private fun applyPlaybackVolume(positionMs: Long = nativePositionMs()) {
        val normalizationEnabled = Settings.shared.audioNormalization
        val level = Settings.shared.loudnessLevel
        val resource = _currentPlaybackResource.value
        val nextResource = preparedPlayback?.resource
        val currentNormalizationGain =
            playbackNormalizationGain(resource?.loudnessDb, normalizationEnabled, level, resource?.perceptualLoudnessDb)
        val nextNormalizationGain =
            playbackNormalizationGain(nextResource?.loudnessDb, normalizationEnabled, level, nextResource?.perceptualLoudnessDb)
        audioTapGain.value = currentNormalizationGain.coerceAtLeast(1f)
        preparedPlayback?.audioTapGain?.value = nextNormalizationGain.coerceAtLeast(1f)
        val startMark = crossfadeStartMs
        val endMark = crossfadeEndMs
        val progress =
            if (startMark != null && endMark != null) {
                playbackCrossfadeProgress(startMark, endMark, positionMs)
            } else {
                0f
            }
        val activePlan =
            activeAutoMixPlan?.takeIf {
                startMark != null && (Settings.shared.autoMixEnabled || isAutoMixPreviewActive)
            }
        val (outgoingGain, incomingGain) =
            if (activePlan != null) {
                val frame = evaluateAutoMixFrame(progress, activePlan)
                audioTapAutoMixDsp.value = frame.outgoingDsp
                preparedPlayback?.audioTapAutoMixDsp?.value = frame.incomingDsp
                if (wantsPlayback) {
                    val baseSpeed = _playbackSpeed.value
                    val targetOutRate = baseSpeed * frame.outgoingRateMultiplier
                    if (player.timeControlStatus == AVPlayerTimeControlStatusPlaying &&
                        shouldUpdateAutoMixPlayerRate(
                            currentRate = player.rate,
                            targetRate = targetOutRate,
                            elapsedSinceLastUpdateMs = lastOutgoingRateUpdateMark?.elapsedNow()?.inWholeMilliseconds,
                        )
                    ) {
                        player.rate = targetOutRate
                        lastOutgoingRateUpdateMark = TimeSource.Monotonic.markNow()
                    }
                    val targetInRate = baseSpeed * frame.incomingRateMultiplier
                    preparedPlayback?.player?.let { nextPlayer ->
                        if (nextPlayer.timeControlStatus == AVPlayerTimeControlStatusPlaying &&
                            shouldUpdateAutoMixPlayerRate(
                                currentRate = nextPlayer.rate,
                                targetRate = targetInRate,
                                elapsedSinceLastUpdateMs = lastIncomingRateUpdateMark?.elapsedNow()?.inWholeMilliseconds,
                            )
                        ) {
                            nextPlayer.rate = targetInRate
                            lastIncomingRateUpdateMark = TimeSource.Monotonic.markNow()
                        }
                    }
                }
                frame.outgoingGain to frame.incomingGain
            } else {
                audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
                preparedPlayback?.audioTapAutoMixDsp?.value = AutoMixDeckDspState.BYPASS
                lastOutgoingRateUpdateMark = null
                lastIncomingRateUpdateMark = null
                playbackCrossfadeGains(progress)
            }
        player.volume =
            playbackOutputGain(
                if (audioOutputEnabled) _volume.value else 0f,
                sleepTimerGain,
                outgoingGain,
                if (audioTapInstalled) currentNormalizationGain.coerceAtMost(1f) else currentNormalizationGain,
            )
        val incomingNormalizationGain =
            if (preparedPlayback?.audioTapInstalled ==
                true
            ) {
                nextNormalizationGain.coerceAtMost(1f)
            } else {
                nextNormalizationGain
            }
        preparedPlayback?.player?.volume =
            playbackOutputGain(
                if (audioOutputEnabled) _volume.value else 0f,
                sleepTimerGain,
                incomingGain,
                incomingNormalizationGain,
            )
    }

    private fun isNextQueueIndex(index: Int): Boolean {
        val currentIndex = queue.currentIndex.value
        return index == currentIndex + 1 || (index == 0 && currentIndex == queue.songs.value.lastIndex)
    }

    internal fun prepareNext(
        song: SongItem,
        resource: PlaybackResource,
        queueIndex: Int,
    ): Boolean {
        if (isListenTogetherActive()) return false
        if (queue.songs.value
                .getOrNull(queueIndex)
                ?.id != song.id || !isNextQueueIndex(queueIndex)
        ) {
            return false
        }
        preparedPlayback?.takeIf { it.song.id == song.id && it.queueIndex == queueIndex }?.let { prepared ->
            // A re-resolved stream gets a fresh URL; replacing the incoming player mid-crossfade cuts the transition.
            if (prepared.resource.url == resource.url || crossfadeStartMs != null || crossfadeAwaitingIncoming) return true
        }
        cancelPreparedPlayback()
        val created = createPreparedPlayback(song, resource, queueIndex)
        preparedPlayback = created
        return created != null
    }

    internal fun hasPreparedPlayback(songId: String): Boolean =
        preparedPlayback?.let { it.song.id == songId && it.item.status != AVPlayerItemStatusFailed } == true

    private fun createPreparedPlayback(
        song: SongItem,
        resource: PlaybackResource,
        queueIndex: Int,
    ): PreparedPlayback? {
        val url = NSURL.URLWithString(resource.url) ?: return null
        val capture = playbackCache?.acquire(resource)
        if (resource.requiresIosAudioCapture && capture == null) {
            if (resource.isSabr) sabrPreparationFailures.tryEmit(IosAudioCaptureFailure(resource, wantsPlayback))
            return null
        }
        val asset =
            capture?.asset ?: AVURLAsset(
                uRL = url,
                options =
                    resource.headers.takeIf { it.isNotEmpty() }?.let {
                        mapOf("AVURLAssetHTTPHeaderFieldsKey" to it)
                    },
            )
        val item = AVPlayerItem(asset = asset)
        item.audioTimePitchAlgorithm = preferredTimePitchAlgorithm()
        item.preferredForwardBufferDuration = AUTOMIX_INCOMING_BUFFER_DURATION_SEC
        val nextPlayer =
            newPlayer().apply {
                replaceCurrentItemWithPlayerItem(item)
                automaticallyWaitsToMinimizeStalling = false
                volume = 0f
            }
        val prepared =
            PreparedPlayback(
                song,
                resource,
                nextPlayer,
                item,
                asset,
                queueIndex,
                capture = capture,
                audioProcessingReady = !canUseIosAudioProcessingTap(resource, resource.url),
            )
        prepared.observations =
            listOf(
                IosKeyValueObservation(nextPlayer, listOf("timeControlStatus", "rate"), scope) { sampleChanges.trySend(Unit) },
                IosKeyValueObservation(item, listOf("status", "duration", "loadedTimeRanges"), scope) { keyPath ->
                    if (preparedPlayback === prepared && (keyPath != "loadedTimeRanges" || crossfadeStartMs == null)) {
                        sampleChanges.trySend(Unit)
                    }
                },
            )
        prepared.positionObserver =
            nextPlayer.addPeriodicTimeObserverForInterval(CMTimeMakeWithSeconds(1.0, 1000), null) {
                if (preparedPlayback === prepared && crossfadeReportingActiveFlow.value) sampleChanges.trySend(Unit)
            }
        sampleChanges.trySend(Unit)
        startAutoMixAnalysisIfLocal(song, resource, isPrepared = true)
        if (!prepared.audioProcessingReady) {
            var tapCallbackDelivered = false
            prepared.tapTimeoutJob =
                scope.launch(Dispatchers.Main.immediate) {
                    delay(AUTOMIX_TAP_READY_TIMEOUT_MS)
                    if (!tapCallbackDelivered && preparedPlayback === prepared && !prepared.audioProcessingReady) {
                        // Fall back to volume-only crossfade rather than blocking AutoMix indefinitely
                        // if AVFoundation's async audio track load stalls on a slow remote asset.
                        prepared.audioProcessingReady = true
                        sampleChanges.trySend(Unit)
                    }
                }
            installIosAudioProcessingTap(
                scope,
                asset,
                item,
                prepared.audioTapGain,
                effectiveTapPitch,
                prepared.pitchAvailability,
                prepared.audioTapAutoMixDsp,
                vocalLevel,
            ) { installed ->
                scope.launch(Dispatchers.Main.immediate) {
                    tapCallbackDelivered = true
                    prepared.tapTimeoutJob?.cancel()
                    prepared.tapTimeoutJob = null
                    prepared.audioTapInstalled = installed
                    prepared.audioProcessingReady = true
                    applyPlaybackVolume()
                    if (preparedPlayback === prepared) {
                        sampleChanges.trySend(Unit)
                    }
                    if (player.currentItem == item) {
                        audioTapInstalled = installed
                        audioProcessingReady = true
                        applyPlaybackVolume()
                        if (wantsPlayback && !isResourceReloadSeekPending) {
                            configureAudioSession()
                            player.play()
                            if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
                        }
                    }
                }
            }
        }
        return prepared
    }

    internal fun cancelCrossfadeTransition() {
        cancelPreparedPlayback()
    }

    private fun beginCrossfadeReporting(prepared: PreparedPlayback) {
        if (crossfadeReportingActiveFlow.value) return
        val outgoingSong = _currentSong.value ?: return
        val outgoing =
            playbackInstanceFlow.value?.takeIf { it.first == playbackInstanceId }
                ?: (playbackInstanceId to outgoingSong)
        val incoming = ++nextPlaybackInstanceId to prepared.song
        crossfadeOutgoingInstance = outgoing
        crossfadeIncomingInstance = incoming
        crossfadeCacheInstanceFlow.value = outgoing
        crossfadePlaybackReporter = YouTubePlaybackReporter(scope, GlobalYouTubeRepository.instance)
        playbackInstanceId = incoming.first
        crossfadeReportingActiveFlow.value = true
        crossfadeReportingEvents.tryEmit(IosPlaybackOverlapEvent.Started(outgoing, incoming))
        playbackInstanceFlow.value = incoming
        sampleChanges.trySend(Unit)
    }

    private fun cancelCrossfadeReporting(prepared: PreparedPlayback) {
        val incoming = crossfadeIncomingInstance ?: return
        val outgoing = crossfadeOutgoingInstance ?: return
        val seconds = CMTimeGetSeconds(prepared.player.currentTime())
        val positionMs = if (seconds.isFinite() && seconds >= 0.0) (seconds * 1000).toLong() else 0L
        crossfadePlaybackReporter?.onPlaybackStopped(incoming.first, positionMs)
        prepared.resource = prepared.resource.withFreshClientPlaybackNonce()
        prepared.capture?.bind(prepared.resource)
        crossfadePlaybackReporter = null
        val resumed = outgoing
        playbackInstanceId = resumed.first
        crossfadeOutgoingInstance = null
        crossfadeIncomingInstance = null
        crossfadeReportingEvents.tryEmit(IosPlaybackOverlapEvent.Cancelled(outgoing, incoming, resumed))
        playbackInstanceFlow.value = resumed
        crossfadeReportingActiveFlow.value = false
        crossfadeCacheInstanceFlow.value = null
    }

    private fun cancelActiveCrossfade() {
        val prepared = preparedPlayback ?: return
        if (crossfadeStartMs == null && !crossfadeAwaitingIncoming) return
        cancelCrossfadeReporting(prepared)
        prepared.player.pause()
        prepared.player.seekToTime(
            CMTimeMakeWithSeconds(0.0, 600),
            toleranceBefore = CMTimeMakeWithSeconds(0.0, 600),
            toleranceAfter = CMTimeMakeWithSeconds(0.0, 600),
        )
        crossfadeStartMs = null
        crossfadeEndMs = null
        crossfadeAwaitingIncoming = false
        crossfadeIncomingStallMark = null
        prepared.preCuedStartMs = null
        prepared.preCueInFlightMs = null
        prepared.preCueStartedMark = null
        prepared.mixWindowEnteredMark = null
        prepared.launchCueInFlight = false
        activeAutoMixPlan = null
        lastOutgoingRateUpdateMark = null
        lastIncomingRateUpdateMark = null
        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        prepared.audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        // Restore outgoing deck speed in case a QUICK_CUT vinyl slowdown was interrupted mid-fade.
        if (wantsPlayback && player.timeControlStatus == AVPlayerTimeControlStatusPlaying &&
            abs(player.rate - _playbackSpeed.value) > 0.005f
        ) {
            player.rate = _playbackSpeed.value
        }
        applyPlaybackVolume()
        sampleChanges.trySend(Unit)
    }

    internal fun preparedPlaybackResource(songId: String): PlaybackResource? =
        preparedPlayback
            ?.takeIf { it.song.id == songId && it.item.status != AVPlayerItemStatusFailed }
            ?.resource

    private fun cancelPreparedPlayback() {
        preparedAutoMixAnalysisJob?.cancel()
        preparedAutoMixAnalysisJob = null
        preparedPlayback?.let { prepared ->
            prepared.closeObservations()
            cancelCrossfadeReporting(prepared)
            prepared.player.pause()
            prepared.player.replaceCurrentItemWithPlayerItem(null)
            playbackCache?.release(prepared.capture)
        }
        preparedPlayback = null
        crossfadeStartMs = null
        crossfadeEndMs = null
        crossfadeAwaitingIncoming = false
        crossfadeIncomingStallMark = null
        activeAutoMixPlan = null
        invalidateAutoMixPlanCache()
        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        applyPlaybackVolume()
        sampleChanges.trySend(Unit)
    }

    private fun itemLoadedRangesMs(item: AVPlayerItem): List<Pair<Long, Long>> =
        item.loadedTimeRanges.mapNotNull { value ->
            val range = (value as? NSValue)?.CMTimeRangeValue ?: return@mapNotNull null
            val start = range.useContents { CMTimeGetSeconds(start.readValue()) }
            val end = CMTimeGetSeconds(CMTimeRangeGetEnd(range))
            if (start.isFinite() && end.isFinite() && start >= 0.0 && end >= start) {
                (start * 1000.0).toLong() to (end * 1000.0).toLong()
            } else {
                null
            }
        }

    private fun isLocalPreparedPlayback(prepared: PreparedPlayback): Boolean =
        prepared.resource.clientName == "local" || prepared.resource.url.startsWith("file://")

    private fun isPreparedCuedNear(
        prepared: PreparedPlayback,
        targetMs: Long,
    ): Boolean {
        if (targetMs <= 0L) return true
        if (prepared.preCuedStartMs != targetMs) return false
        val currentSec = CMTimeGetSeconds(prepared.player.currentTime())
        if (!currentSec.isFinite() || currentSec < 0.0) return false
        return abs((currentSec * 1000.0).roundToLong() - targetMs) <= AUTOMIX_CUE_TOLERANCE_MS
    }

    private fun preCuePreparedPlaybackIfNeeded(
        prepared: PreparedPlayback,
        incomingStartMs: Long,
    ) {
        if (incomingStartMs <= 0L) return
        if (prepared.preCuedStartMs == incomingStartMs || prepared.preCueInFlightMs == incomingStartMs) return
        if (prepared.preCueFailedAttempts >= 2) return
        prepared.preCueInFlightMs = incomingStartMs
        prepared.preCueStartedMark = TimeSource.Monotonic.markNow()
        val cueTime = CMTimeMakeWithSeconds(incomingStartMs.toDouble() / 1000.0, 600)
        // Use a tiny keyframe tolerance for remote streams so AVPlayer doesn't repeatedly abort
        // sample-exact seeks and flush Deck B's forward buffer before AutoMix begins.
        val toleranceSec = if (isLocalPreparedPlayback(prepared)) 0.0 else 0.05
        val tolerance = CMTimeMakeWithSeconds(toleranceSec, 600)
        prepared.player.seekToTime(cueTime, toleranceBefore = tolerance, toleranceAfter = tolerance) { finished ->
            scope.launch(Dispatchers.Main.immediate) {
                if (preparedPlayback !== prepared) return@launch
                if (prepared.preCueInFlightMs == incomingStartMs) {
                    prepared.preCueInFlightMs = null
                    prepared.preCueStartedMark = null
                }
                if (finished) {
                    prepared.preCuedStartMs = incomingStartMs
                    prepared.preCueFailedAttempts = 0
                    sampleChanges.trySend(Unit)
                } else {
                    prepared.preCueFailedAttempts += 1
                }
            }
        }
    }

    internal fun setUpcomingAutoMixCandidate(song: SongItem?) {
        val current = upcomingAutoMixCandidate
        if (current?.id == song?.id && current?.duration == song?.duration) return
        upcomingAutoMixCandidate = song
        invalidateAutoMixPlanCache()
        if (song == null && preparedPlayback == null && !isAutoMixPreviewActive) {
            _autoMixWindow.value = null
        }
        sampleChanges.trySend(Unit)
    }

    private fun resolveAutoMixPlan(
        incoming: SongItem,
        incomingDurationMs: Long,
        durationMs: Long,
        previewOverride: AutoMixTransitionConfig?,
    ): AutoMixPlan? {
        val outgoingSong = _currentSong.value ?: return null
        // AutoMix outranks same-album gapless: the gapless toggle only applies to plain crossfade mode,
        // otherwise playing a single album would silently disable every mix during normal playback.
        if (previewOverride == null && !Settings.shared.autoMixEnabled) return null
        if (durationMs <= 0L) return null
        // A track shorter than the mix window would spend its whole life fading; hand off cleanly instead.
        if (previewOverride == null && durationMs < AUTOMIX_MIN_OUTGOING_MS) return null
        // The plan is re-evaluated on every fade tick (20 ms while mixing), so identical inputs reuse the
        // cached plan instead of re-running key/tempo/loudness analysis and reallocating it mid-transition.
        val planKey =
            "${outgoingSong.id}|${incoming.id}|$durationMs|$incomingDurationMs|" +
                (previewOverride?.hashCode() ?: 0)
        if (planKey == cachedAutoMixPlanKey) return cachedAutoMixPlan
        return AutoMixTransitionStore
            .planTransition(
                outgoing = outgoingSong,
                incoming = incoming,
                outgoingDurationMs = durationMs,
                incomingDurationMs = incomingDurationMs,
                overrideConfig = previewOverride,
            ).also {
                cachedAutoMixPlanKey = planKey
                cachedAutoMixPlan = it
            }
    }

    private fun preparedAutoMixPlan(
        prepared: PreparedPlayback,
        durationMs: Long,
    ): AutoMixPlan? {
        val incomingDuration = CMTimeGetSeconds(prepared.item.duration)
        val knownIncomingDurationMs =
            if (!incomingDuration.isFinite() || incomingDuration <= 0.0) {
                prepared.song.duration?.times(1000L) ?: prepared.resource.durationSeconds?.times(1000L) ?: durationMs
            } else {
                (incomingDuration * 1000).toLong()
            }
        return resolveAutoMixPlan(
            incoming = prepared.song,
            incomingDurationMs = knownIncomingDurationMs,
            durationMs = durationMs,
            previewOverride = previewAutoMixConfig,
        )
    }

    private fun invalidateAutoMixPlanCache() {
        cachedAutoMixPlanKey = null
        cachedAutoMixPlan = null
    }

    internal fun isPreparedPlaybackReady(songId: String): Boolean {
        val prepared = preparedPlayback ?: return false
        return prepared.song.id == songId &&
            prepared.audioProcessingReady &&
            prepared.item.status == AVPlayerItemStatusReadyToPlay
    }

    private fun clearAutoMixPreviewState() {
        val wasPreviewing = isAutoMixPreviewActive || previewAutoMixConfig != null
        previewTickerJob?.cancel()
        previewTickerJob = null
        previewFinishJob?.cancel()
        previewFinishJob = null
        previewSeekTimeoutJob?.cancel()
        previewSeekTimeoutJob = null
        previewBufferWaitJob?.cancel()
        previewBufferWaitJob = null
        isAutoMixPreviewActive = false
        previewAutoMixConfig = null
        previewPlan = null
        previewLeadInMs = 0L
        previewLeadOutStartIncomingMs = null
        previewIncomingCued = false
        previewReturnPositionMs = null
        previewWasPlaying = false
        lastOutgoingRateUpdateMark = null
        lastIncomingRateUpdateMark = null
        _autoMixPreviewProgress.value = null
        if (wasPreviewing) {
            activeAutoMixPlan = null
        } else {
            _autoMixTransitioning.value =
                shouldExposeAutoMixTransitioning(hasActivePlan = activeAutoMixPlan != null, isPreviewActive = false)
        }
    }

    internal fun startAutoMixPreview(config: AutoMixTransitionConfig): Boolean {
        val prepared = preparedPlayback ?: return false
        val endMs = playbackEndMs()
        if (endMs <= 0L) return false

        previewTickerJob?.cancel()
        previewTickerJob = null
        previewFinishJob?.cancel()
        previewFinishJob = null
        previewSeekTimeoutJob?.cancel()
        previewSeekTimeoutJob = null
        previewBufferWaitJob?.cancel()
        previewBufferWaitJob = null
        if (!isAutoMixPreviewActive) {
            previewReturnPositionMs = nativePositionMs()
            previewWasPlaying = wantsPlayback
        }
        cancelActiveCrossfade()
        previewAutoMixConfig = config
        isAutoMixPreviewActive = true
        _autoMixTransitioning.value = false
        previewLeadOutStartIncomingMs = null
        previewIncomingCued = false
        lastOutgoingRateUpdateMark = null
        lastIncomingRateUpdateMark = null
        _autoMixIncomingClock.value = null
        _autoMixPreviewProgress.value = 0f

        val plan = preparedAutoMixPlan(prepared, endMs)
        if (plan == null) {
            stopAutoMixPreview()
            return false
        }

        val leadInMs = (plan.outgoingStartMs - AUTOMIX_PREVIEW_LEAD_IN_MS).coerceAtLeast(0L)
        previewPlan = plan
        previewLeadInMs = leadInMs

        val seekGeneration = ++resourceReloadGeneration
        val seekPlaybackInstanceId = playbackInstanceId
        clearReloadSeek()
        didEmitEof = false
        pendingEofPlaybackInstanceId = null
        beginPositionSeek()
        val targetTime = CMTimeMakeWithSeconds(leadInMs.toDouble() / 1000.0, 600)
        val zeroCMTime = CMTimeMakeWithSeconds(0.0, 600)
        configureAudioSession()
        wantsPlayback = true
        _isPlaying.value = true
        player.pause()
        prepared.player.pause()
        prepared.player.volume = 0f

        var deckAReady = false
        var deckBReady = false
        var launched = false

        fun startPreviewPlayback() {
            if (seekGeneration != resourceReloadGeneration || seekPlaybackInstanceId != playbackInstanceId) return
            previewSeekTimeoutJob?.cancel()
            previewSeekTimeoutJob = null
            clearPositionSeek()
            if (isAutoMixPreviewActive && preparedPlayback === prepared) {
                previewIncomingCued = true
                _autoMixPreviewProgress.value = 0f
                _autoMixTransitioning.value = false
                player.volume = _volume.value
                player.play()
                if (abs(player.rate - _playbackSpeed.value) > 0.005f) {
                    player.rate = _playbackSpeed.value
                }
                updatePlaybackObservation()
                sampleChanges.trySend(Unit)
                // Single 30Hz clock reading real AVPlayer CMTime (fadeIntervalMs is disabled during
                // preview so two timers never double-tick DSP or AVPlayer.rate on Main).
                previewTickerJob?.cancel()
                previewTickerJob =
                    scope.launch(Dispatchers.Main.immediate) {
                        while (isAutoMixPreviewActive && previewLeadOutStartIncomingMs == null) {
                            if (!isPositionSeekPending && !isResourceReloadSeekPending) {
                                updatePreparedPlayback(nativePositionMs(), playbackEndMs())
                            }
                            delay(AUTOMIX_PREVIEW_TICK_MS)
                        }
                    }
            }
        }

        fun launchIfBothCued() {
            if (launched || !deckAReady || !deckBReady) return
            if (seekGeneration != resourceReloadGeneration || seekPlaybackInstanceId != playbackInstanceId) return
            launched = true
            if (isLocalPreparedPlayback(prepared)) {
                startPreviewPlayback()
                return
            }
            // Give remote Deck B a brief non-blocking buffer head-start at incomingStartMs before
            // Deck A starts its 1.5s lead-in so the incoming track doesn't starve right at the mix.
            previewBufferWaitJob?.cancel()
            previewBufferWaitJob =
                scope.launch(Dispatchers.Main.immediate) {
                    val waitMark = TimeSource.Monotonic.markNow()
                    while (isAutoMixPreviewActive &&
                        preparedPlayback === prepared &&
                        seekGeneration == resourceReloadGeneration &&
                        seekPlaybackInstanceId == playbackInstanceId
                    ) {
                        val ahead = incomingBufferedAheadMs(plan.incomingStartMs, itemLoadedRangesMs(prepared.item))
                        if (ahead >= AUTOMIX_PREVIEW_MIN_BUFFER_AHEAD_MS ||
                            waitMark.elapsedNow().inWholeMilliseconds >= AUTOMIX_PREVIEW_BUFFER_WAIT_MS
                        ) {
                            break
                        }
                        delay(60L)
                    }
                    startPreviewPlayback()
                }
        }

        // Guard against stalled or dropped AVPlayer seek callbacks on flaky remote streams.
        previewSeekTimeoutJob =
            scope.launch(Dispatchers.Main.immediate) {
                delay(AUTOMIX_PREVIEW_SEEK_TIMEOUT_MS)
                if (!launched &&
                    isAutoMixPreviewActive &&
                    seekGeneration == resourceReloadGeneration &&
                    seekPlaybackInstanceId == playbackInstanceId
                ) {
                    stopAutoMixPreview()
                }
            }

        // Pre-cue Deck B to its exact incoming beat BEFORE Deck A starts so the mix enters on the exact millisecond.
        val incomingCueTime = CMTimeMakeWithSeconds(plan.incomingStartMs.coerceAtLeast(0L).toDouble() / 1000.0, 600)
        prepared.player.seekToTime(
            incomingCueTime,
            toleranceBefore = zeroCMTime,
            toleranceAfter = zeroCMTime,
        ) { _ ->
            scope.launch(Dispatchers.Main.immediate) {
                deckBReady = true
                launchIfBothCued()
            }
        }
        player.seekToTime(
            targetTime,
            toleranceBefore = zeroCMTime,
            toleranceAfter = zeroCMTime,
        ) { _ ->
            scope.launch(Dispatchers.Main.immediate) {
                deckAReady = true
                launchIfBothCued()
            }
        }
        // Keep the frozen UI position at the audition's return point, not at the deck's lead-in.
        _currentPosition.value = previewReturnPositionMs ?: leadInMs
        updatePlaybackObservation()
        sampleChanges.trySend(Unit)
        return true
    }

    internal fun stopAutoMixPreview() {
        if (!isAutoMixPreviewActive && previewAutoMixConfig == null) {
            previewTickerJob?.cancel()
            previewTickerJob = null
            previewFinishJob?.cancel()
            previewFinishJob = null
            previewSeekTimeoutJob?.cancel()
            previewSeekTimeoutJob = null
            previewBufferWaitJob?.cancel()
            previewBufferWaitJob = null
            return
        }
        val returnPos = previewReturnPositionMs
        val shouldResume = previewWasPlaying
        // Pause Deck A & arm a pending seek BEFORE clearing isAutoMixPreviewActive so no periodic
        // observer tick sees Deck A still sitting at the outro and accidentally starts a real skip.
        player.pause()
        val seekGeneration = ++resourceReloadGeneration
        val seekPlaybackInstanceId = playbackInstanceId
        if (returnPos != null) {
            beginPositionSeek()
            _currentPosition.value = returnPos
        } else {
            clearPositionSeek()
        }
        clearAutoMixPreviewState()
        cancelActiveCrossfade()
        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        preparedPlayback?.audioTapAutoMixDsp?.value = AutoMixDeckDspState.BYPASS
        _autoMixTransitioning.value = false
        if (returnPos != null) {
            val targetTime = CMTimeMakeWithSeconds(returnPos.toDouble() / 1000.0, 600)
            val zeroCMTime = CMTimeMakeWithSeconds(0.0, 600)
            player.seekToTime(targetTime, toleranceBefore = zeroCMTime, toleranceAfter = zeroCMTime) { _ ->
                scope.launch(Dispatchers.Main.immediate) {
                    if (seekGeneration != resourceReloadGeneration || seekPlaybackInstanceId != playbackInstanceId) {
                        return@launch
                    }
                    clearPositionSeek()
                    _currentPosition.value = returnPos
                    if (shouldResume) {
                        configureAudioSession()
                        wantsPlayback = true
                        _isPlaying.value = true
                        player.play()
                        if (abs(player.rate - _playbackSpeed.value) > 0.005f) {
                            player.rate = _playbackSpeed.value
                        }
                    } else {
                        player.pause()
                        wantsPlayback = false
                        _isPlaying.value = false
                    }
                    applyPlaybackVolume(returnPos)
                    updatePlaybackObservation()
                    updateNowPlayingInfo()
                    sampleChanges.trySend(Unit)
                }
            }
            updatePlaybackObservation()
            sampleChanges.trySend(Unit)
        } else {
            applyPlaybackVolume()
            updatePlaybackObservation()
            updateNowPlayingInfo()
            sampleChanges.trySend(Unit)
        }
    }

    private fun preparedFadeDurationMs(
        prepared: PreparedPlayback,
        durationMs: Long,
    ): Long {
        preparedAutoMixPlan(prepared, durationMs)?.let { return it.fadeDurationMs }
        val incomingDuration = CMTimeGetSeconds(prepared.item.duration)
        val knownIncomingDurationMs =
            if (!incomingDuration.isFinite() || incomingDuration <= 0.0) {
                prepared.song.duration?.times(1000L) ?: prepared.resource.durationSeconds?.times(1000L) ?: Long.MAX_VALUE
            } else {
                (incomingDuration * 1000).toLong()
            }
        return playbackCrossfadeDurationMs(
            enabled = Settings.shared.crossfadeEnabled,
            preserveSameAlbumGapless = Settings.shared.crossfadeGapless,
            sameAlbum = songsShareAlbum(_currentSong.value, prepared.song),
            configuredDurationMs = (Settings.shared.crossfadeDuration * 1000f).toLong(),
            outgoingDurationMs = durationMs,
            incomingDurationMs = knownIncomingDurationMs,
        )
    }

    private fun playbackEndMs(): Long {
        val seconds = player.currentItem?.let { CMTimeGetSeconds(it.duration) }
        val nativeMs = seconds?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * 1000).toLong() } ?: 0L
        return correctedNativeDurationMs(_duration.value, nativeMs).takeIf { it > 0L } ?: _duration.value
    }

    private fun updatePlaybackObservation() {
        val positionMs = nativePositionMs()
        val endMs = playbackEndMs()
        val prepared = preparedPlayback
        val autoMixPlan = prepared?.let { preparedAutoMixPlan(it, endMs) }
        val displayAutoMixPlan =
            autoMixPlan ?: if (prepared == null && !isAutoMixPreviewActive && Settings.shared.autoMixEnabled && !isListenTogetherActive()) {
                upcomingAutoMixCandidate?.let { candidate ->
                    val candidateDurationMs = candidate.duration?.takeIf { it > 0L }?.times(1000L) ?: endMs
                    resolveAutoMixPlan(
                        incoming = candidate,
                        incomingDurationMs = candidateDurationMs,
                        durationMs = endMs,
                        previewOverride = null,
                    )
                }
            } else {
                null
            }
        val fadeLeadMs =
            autoMixPlan?.let { (endMs - it.outgoingStartMs).coerceAtLeast(it.fadeDurationMs) }
                ?: prepared?.let { preparedFadeDurationMs(it, endMs) }
                ?: 0L
        if (!isAutoMixPreviewActive) {
            _autoMixWindow.value =
                if (Settings.shared.autoMixEnabled) {
                    displayAutoMixPlan
                        ?.takeIf { endMs > 0L }
                        ?.let {
                            AutoMixWindow(it.outgoingStartMs, (it.outgoingStartMs + it.fadeDurationMs).coerceAtMost(endMs))
                        }
                } else {
                    null
                }
        }
        val activeMixWindowStart =
            _autoMixWindow.value?.startMs
                ?: autoMixPlan?.outgoingStartMs
        val isTransitionOrPreview =
            crossfadeStartMs != null || crossfadeAwaitingIncoming || isAutoMixPreviewActive
        val effectiveSilenceIntervals =
            if (Settings.shared.skipSilence && !isListenTogetherActive() && !isTransitionOrPreview) {
                silenceIntervals.filterNot { interval ->
                    shouldSuppressSilenceSkipForAutoMix(
                        silenceStartMs = interval.startMs,
                        silenceEndMs = interval.endMs,
                        autoMixWindowStartMs = activeMixWindowStart,
                        isCrossfadeOrPreviewActive = false,
                    )
                }
            } else {
                emptyList()
            }
        val boundary =
            if (wantsPlayback && !isPositionSeekPending && !isResourceReloadSeekPending) {
                nextIosPlaybackBoundaryMs(
                    positionMs,
                    endMs,
                    fadeLeadMs,
                    effectiveSilenceIntervals,
                    lastSilenceSkipEndMs,
                    preparationDurationMs = _duration.value,
                )
            } else {
                null
            }
        val sleepFadeStart = (_duration.value - 60_000L).coerceAtLeast(1L).takeIf { stopAfterSongFade && _duration.value > 0L }
        val nextBoundary = listOfNotNull(boundary, sleepFadeStart?.takeIf { wantsPlayback && it > positionMs }).minOrNull()
        playbackObservation?.update(
            iosPlaybackSampleIntervalMs(uiObserving),
            nextBoundary,
            fadeIntervalMs =
                when {
                    !wantsPlayback || isPositionSeekPending || isResourceReloadSeekPending -> null
                    // previewTickerJob drives preview at a single 30Hz clock; skip the duplicate 50Hz timer.
                    isAutoMixPreviewActive -> null
                    crossfadeStartMs != null || crossfadeAwaitingIncoming -> 25L
                    sleepFadeStart != null && positionMs >= sleepFadeStart -> 100L
                    else -> null
                },
        )
    }

    private fun updateFade() {
        if (!wantsPlayback || isPositionSeekPending || isResourceReloadSeekPending) return
        val positionMs = nativePositionMs()
        val previousPlayer = player
        val wasCrossfading = crossfadeStartMs != null
        val wasAwaiting = crossfadeAwaitingIncoming
        if (wasCrossfading || wasAwaiting || isAutoMixPreviewActive) {
            updatePreparedPlayback(positionMs, playbackEndMs())
        }
        if (stopAfterSongFade) sleepTimerProgress.tryEmit(positionMs to _duration.value)
        if (previousPlayer != player || (wasCrossfading && crossfadeStartMs == null) || (wasAwaiting && crossfadeStartMs != null)) {
            sampleChanges.trySend(Unit)
        }
    }

    private fun updatePreparedPlayback(
        positionMs: Long,
        durationMs: Long,
    ) {
        val prepared = preparedPlayback ?: return
        if (prepared.item.status == AVPlayerItemStatusFailed && prepared.resource.isSabr) {
            sabrPreparationFailures.tryEmit(IosAudioCaptureFailure(prepared.resource, wantsPlayback, prepared.capture?.failure))
            prepared.capture?.markFailed()
        }
        val itemFailed = prepared.item.status == AVPlayerItemStatusFailed
        if (itemFailed || queue.songs.value
                .getOrNull(prepared.queueIndex)
                ?.id != prepared.song.id ||
            !isNextQueueIndex(prepared.queueIndex)
        ) {
            val failedSongId = prepared.song.id
            val wasPreviewing = isAutoMixPreviewActive
            cancelPreparedPlayback()
            if (wasPreviewing) stopAutoMixPreview()
            if (itemFailed) {
                // Notify controller so stale preResolveKey is cleared and AutoMix re-resolves a fresh URL.
                preparedPlaybackFailuresFlow.tryEmit(failedSongId)
            }
            return
        }
        if (!wantsPlayback || durationMs <= 0L) return
        if (isAutoMixPreviewActive && previewLeadOutStartIncomingMs != null) return
        if (!prepared.audioProcessingReady) {
            if (crossfadeStartMs != null) {
                cancelCrossfadeReporting(prepared)
                crossfadeStartMs = null
                crossfadeEndMs = null
                crossfadeAwaitingIncoming = true
                crossfadeIncomingStallMark = null
                applyPlaybackVolume()
            }
            return
        }
        if (prepared.item.status != AVPlayerItemStatusReadyToPlay) {
            if (crossfadeStartMs != null) {
                cancelCrossfadeReporting(prepared)
                crossfadeStartMs = null
                crossfadeEndMs = null
                crossfadeAwaitingIncoming = true
                crossfadeIncomingStallMark = null
                applyPlaybackVolume()
            }
            return
        }
        if (crossfadeStartMs != null) {
            val incomingStatus = prepared.player.timeControlStatus
            if (incomingStatus == AVPlayerTimeControlStatusPlaying) {
                crossfadeIncomingStallMark = null
            } else {
                _autoMixIncomingClock.value = null
                val stallMark =
                    crossfadeIncomingStallMark ?: TimeSource.Monotonic.markNow().also {
                        crossfadeIncomingStallMark = it
                    }
                if (incomingStatus != AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate) {
                    prepared.player.play()
                }
                val remainingOutgoingMs = (durationMs - positionMs).coerceAtLeast(0L)
                if (shouldAbortStalledCrossfade(stallMark.elapsedNow().inWholeMilliseconds, remainingOutgoingMs)) {
                    cancelCrossfadeReporting(prepared)
                    crossfadeStartMs = null
                    crossfadeEndMs = null
                    crossfadeAwaitingIncoming = true
                    crossfadeIncomingStallMark = null
                    applyPlaybackVolume()
                }
                return
            }
        }
        if (crossfadeStartMs == null) {
            val autoMixPlan =
                if (isAutoMixPreviewActive) {
                    previewPlan ?: preparedAutoMixPlan(prepared, durationMs)
                } else {
                    preparedAutoMixPlan(prepared, durationMs)
                }
            val fadeDuration = autoMixPlan?.fadeDurationMs ?: preparedFadeDurationMs(prepared, durationMs)
            val triggerPositionMs =
                (autoMixPlan?.outgoingStartMs ?: (durationMs - fadeDuration)).coerceIn(0L, (durationMs - 1_200L).coerceAtLeast(0L))
            val incomingStartMs = autoMixPlan?.incomingStartMs ?: 0L
            if (isAutoMixPreviewActive && autoMixPlan != null) {
                if (positionMs < triggerPositionMs) {
                    val leadSpan = (triggerPositionMs - previewLeadInMs).coerceAtLeast(1L)
                    val leadFraction = ((positionMs - previewLeadInMs).toFloat() / leadSpan.toFloat()).coerceIn(0f, 1f)
                    _autoMixPreviewProgress.value = leadFraction * AUTOMIX_PREVIEW_ZONE_LEFT
                } else if (fadeDuration > 0L) {
                    val mixFrac = ((positionMs - triggerPositionMs).toFloat() / fadeDuration.toFloat()).coerceIn(0f, 1f)
                    _autoMixPreviewProgress.value =
                        AUTOMIX_PREVIEW_ZONE_LEFT + mixFrac * (AUTOMIX_PREVIEW_ZONE_RIGHT - AUTOMIX_PREVIEW_ZONE_LEFT)
                }
            } else if (fadeDuration > 0L && !crossfadeAwaitingIncoming &&
                shouldPreCueIncomingAutoMix(positionMs, triggerPositionMs, incomingStartMs)
            ) {
                preCuePreparedPlaybackIfNeeded(prepared, incomingStartMs)
            }
            if (fadeDuration == 0L && crossfadeAwaitingIncoming) {
                cancelActiveCrossfade()
                return
            }
            if (positionMs < triggerPositionMs) {
                prepared.mixWindowEnteredMark = null
            }
            if (fadeDuration > 0L && positionMs >= triggerPositionMs && positionMs < durationMs && positionMs > 0L) {
                val enteredMark =
                    prepared.mixWindowEnteredMark ?: TimeSource.Monotonic.markNow().also {
                        prepared.mixWindowEnteredMark = it
                    }
                if (!crossfadeAwaitingIncoming && !isAutoMixPreviewActive && incomingStartMs > 0L &&
                    !isPreparedCuedNear(prepared, incomingStartMs)
                ) {
                    preCuePreparedPlaybackIfNeeded(prepared, incomingStartMs)
                }
                val isLocalOrPreview = isAutoMixPreviewActive || isLocalPreparedPlayback(prepared)
                val bufferedAheadMs =
                    if (isLocalOrPreview || crossfadeAwaitingIncoming) {
                        Long.MAX_VALUE
                    } else {
                        incomingBufferedAheadMs(incomingStartMs, itemLoadedRangesMs(prepared.item))
                    }
                val waitElapsedMs =
                    if (isLocalOrPreview || crossfadeAwaitingIncoming) {
                        0L
                    } else {
                        enteredMark.elapsedNow().inWholeMilliseconds
                    }
                val canLaunchNow =
                    crossfadeAwaitingIncoming ||
                        shouldStartIncomingCrossfade(
                            positionMs = positionMs,
                            triggerPositionMs = triggerPositionMs,
                            durationMs = durationMs,
                            fadeDurationMs = fadeDuration,
                            bufferedAheadMs = bufferedAheadMs,
                            isLocalOrPreview = isLocalOrPreview,
                            waitElapsedMs = waitElapsedMs,
                        )
                val preCueElapsedMs = prepared.preCueStartedMark?.elapsedNow()?.inWholeMilliseconds ?: 0L
                val waitingOnPreCue =
                    !crossfadeAwaitingIncoming && !isAutoMixPreviewActive && incomingStartMs > 0L &&
                        shouldWaitForPreCueSeek(
                            isPreCueInFlight = prepared.preCueInFlightMs == incomingStartMs,
                            preCueElapsedMs = preCueElapsedMs,
                            remainingOutgoingMs = durationMs - positionMs,
                        )
                if (canLaunchNow && !waitingOnPreCue) {
                    if (!crossfadeAwaitingIncoming) {
                        crossfadeAwaitingIncoming = true
                        crossfadeIncomingStallMark = null
                        // Avoid flashing AutoMix handoff UI on a completely cold 0-buffer wake until
                        // Deck B actually starts rendering audio; warm buffers hand off immediately.
                        if (isLocalOrPreview || bufferedAheadMs >= 1_000L) {
                            activeAutoMixPlan = autoMixPlan
                        }
                        val startRate = _playbackSpeed.value * (autoMixPlan?.incomingStartSpeed ?: 1f)
                        if ((isAutoMixPreviewActive && previewIncomingCued) || isPreparedCuedNear(prepared, incomingStartMs)) {
                            // Deck B is already pre-cued near incomingStartMs — play immediately without flushing its buffer.
                            prepared.launchCueInFlight = false
                            prepared.player.play()
                            if (abs(startRate - 1f) > 0.005f) {
                                prepared.player.rate = startRate
                            }
                        } else if (incomingStartMs > 0L) {
                            prepared.launchCueInFlight = true
                            val cueTime = CMTimeMakeWithSeconds(incomingStartMs.toDouble() / 1000.0, 600)
                            val toleranceSec = if (isLocalPreparedPlayback(prepared)) 0.0 else 0.08
                            val tolerance = CMTimeMakeWithSeconds(toleranceSec, 600)
                            prepared.player.seekToTime(cueTime, toleranceBefore = tolerance, toleranceAfter = tolerance) { finished ->
                                scope.launch(Dispatchers.Main.immediate) {
                                    if (preparedPlayback !== prepared) return@launch
                                    prepared.launchCueInFlight = false
                                    if (crossfadeAwaitingIncoming || crossfadeStartMs != null) {
                                        if (finished) {
                                            prepared.preCuedStartMs = incomingStartMs
                                        }
                                        // Even if AVPlayer coalesced/cancelled an exact seek, start playback
                                        // instead of deadlocking crossfadeAwaitingIncoming forever until EOF.
                                        prepared.player.play()
                                        if (abs(startRate - 1f) > 0.005f) {
                                            prepared.player.rate = startRate
                                        }
                                        sampleChanges.trySend(Unit)
                                    }
                                }
                            }
                        } else {
                            prepared.launchCueInFlight = false
                            prepared.player.play()
                            if (abs(startRate - 1f) > 0.005f) {
                                prepared.player.rate = startRate
                            }
                        }
                        updatePlaybackObservation()
                        sampleChanges.trySend(Unit)
                    } else if (!prepared.launchCueInFlight &&
                        prepared.player.timeControlStatus == AVPlayerTimeControlStatusPaused
                    ) {
                        // Self-heal if Deck B remained paused while awaiting incoming without an active seek.
                        val startRate = _playbackSpeed.value * (autoMixPlan?.incomingStartSpeed ?: 1f)
                        prepared.player.play()
                        if (abs(startRate - 1f) > 0.005f) {
                            prepared.player.rate = startRate
                        }
                    }
                    if (prepared.player.timeControlStatus == AVPlayerTimeControlStatusPlaying) {
                        if (activeAutoMixPlan == null && autoMixPlan != null) {
                            activeAutoMixPlan = autoMixPlan
                        }
                        val anchoredStartMs =
                            if (isAutoMixPreviewActive) {
                                triggerPositionMs.coerceAtMost(positionMs)
                            } else {
                                positionMs
                            }
                        crossfadeStartMs = anchoredStartMs
                        crossfadeEndMs = (anchoredStartMs + fadeDuration).coerceAtMost(durationMs)
                        crossfadeAwaitingIncoming = false
                        crossfadeIncomingStallMark = null
                        updatePlaybackObservation()
                    }
                }
            }
        }
        val startMs = crossfadeStartMs
        val endMs = crossfadeEndMs
        if (startMs != null && endMs != null) {
            val progress = playbackCrossfadeProgress(startMs, endMs, positionMs)
            applyPlaybackVolume(positionMs)
            if (isAutoMixPreviewActive) {
                val clamped = progress.coerceIn(0f, 1f)
                _autoMixPreviewProgress.value =
                    AUTOMIX_PREVIEW_ZONE_LEFT + clamped * (AUTOMIX_PREVIEW_ZONE_RIGHT - AUTOMIX_PREVIEW_ZONE_LEFT)
            }
            if (!isAutoMixPreviewActive && progress > 0f && prepared.player.timeControlStatus == AVPlayerTimeControlStatusPlaying) {
                val incomingSeconds = CMTimeGetSeconds(prepared.player.currentTime())
                val incomingDuration = CMTimeGetSeconds(prepared.item.duration)
                if (activeAutoMixPlan != null && incomingSeconds.isFinite() && incomingSeconds >= 0.0) {
                    val durationMs =
                        if (incomingDuration.isFinite() && incomingDuration > 0.0) {
                            (incomingDuration * 1000).toLong()
                        } else {
                            (prepared.song.duration ?: 0L) * 1000L
                        }
                    _autoMixIncomingClock.value = AutoMixIncomingClock(prepared.song.id, (incomingSeconds * 1000).toLong(), durationMs)
                }
                beginCrossfadeReporting(prepared)
            }
            if (progress >= 1f) {
                if (isAutoMixPreviewActive) {
                    beginAutoMixPreviewLeadOut(prepared)
                } else {
                    finishPreparedPlaybackTransition(requireIncomingPlaying = true)
                }
            }
        }
    }

    private fun beginAutoMixPreviewLeadOut(prepared: PreparedPlayback) {
        if (previewLeadOutStartIncomingMs != null) return
        previewTickerJob?.cancel()
        previewTickerJob = null
        player.volume = 0f
        player.pause()
        prepared.player.volume = _volume.value
        prepared.audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        lastOutgoingRateUpdateMark = null
        lastIncomingRateUpdateMark = null
        if (prepared.player.timeControlStatus != AVPlayerTimeControlStatusPlaying) {
            prepared.player.play()
        }
        if (abs(prepared.player.rate - _playbackSpeed.value) > 0.005f) {
            prepared.player.rate = _playbackSpeed.value
        }
        val incomingSec = CMTimeGetSeconds(prepared.player.currentTime())
        val leadOutStart =
            if (incomingSec.isFinite() && incomingSec >= 0.0) {
                (incomingSec * 1000.0).toLong()
            } else {
                0L
            }
        previewLeadOutStartIncomingMs = leadOutStart
        _autoMixPreviewProgress.value = AUTOMIX_PREVIEW_ZONE_RIGHT
        previewFinishJob?.cancel()
        previewFinishJob =
            scope.launch(Dispatchers.Main.immediate) {
                val wallStart = TimeSource.Monotonic.markNow()
                while (isAutoMixPreviewActive && preparedPlayback === prepared) {
                    val curSec = CMTimeGetSeconds(prepared.player.currentTime())
                    val audioElapsedMs =
                        if (curSec.isFinite() && curSec >= 0.0) {
                            ((curSec * 1000.0).toLong() - leadOutStart).coerceAtLeast(0L)
                        } else {
                            wallStart.elapsedNow().inWholeMilliseconds
                        }
                    val effectiveElapsedMs =
                        if (audioElapsedMs > 0L) audioElapsedMs else wallStart.elapsedNow().inWholeMilliseconds
                    val frac = (effectiveElapsedMs.toFloat() / AUTOMIX_PREVIEW_LEAD_OUT_MS.toFloat()).coerceIn(0f, 1f)
                    _autoMixPreviewProgress.value =
                        AUTOMIX_PREVIEW_ZONE_RIGHT + frac * (1f - AUTOMIX_PREVIEW_ZONE_RIGHT)
                    if (effectiveElapsedMs >= AUTOMIX_PREVIEW_LEAD_OUT_MS ||
                        wallStart.elapsedNow().inWholeMilliseconds >= AUTOMIX_PREVIEW_LEAD_OUT_MS + 400L
                    ) {
                        break
                    }
                    delay(AUTOMIX_PREVIEW_TICK_MS)
                }
                stopAutoMixPreview()
            }
    }

    private fun finishPreparedPlaybackTransition(requireIncomingPlaying: Boolean = false): Boolean {
        val prepared = preparedPlayback ?: return false
        if (prepared.item.status != AVPlayerItemStatusReadyToPlay ||
            (requireIncomingPlaying && prepared.player.timeControlStatus != AVPlayerTimeControlStatusPlaying)
        ) {
            cancelPreparedPlayback()
            return false
        }
        if (queue.songs.value
                .getOrNull(prepared.queueIndex)
                ?.id != prepared.song.id || !isNextQueueIndex(prepared.queueIndex)
        ) {
            cancelPreparedPlayback()
            return false
        }
        _currentPosition.value = currentPositionMs()
        val oldPlayer = player
        prepared.closeObservations()
        val isSameSongOccurrence = _currentSong.value?.id == prepared.song.id
        val outgoingInstance = crossfadeOutgoingInstance
        val incomingInstance = crossfadeIncomingInstance
        val transitionedSong = queue.skipTo(prepared.queueIndex) ?: return false
        if (incomingInstance == null) {
            completedPlaybackInstanceEvents.tryEmit(playbackInstanceId)
            playbackReporter.onPlaybackEnded(playbackInstanceId, _currentPosition.value)
        } else {
            val outgoing = requireNotNull(outgoingInstance)
            val incomingReporter = requireNotNull(crossfadePlaybackReporter)
            val incomingSeconds = CMTimeGetSeconds(prepared.player.currentTime())
            incomingReporter.onPlaybackSample(
                playbackInstanceId = incomingInstance.first,
                resource = prepared.resource,
                positionMs = if (incomingSeconds.isFinite() && incomingSeconds >= 0.0) (incomingSeconds * 1000).toLong() else 0L,
                isRendering = prepared.player.timeControlStatus == AVPlayerTimeControlStatusPlaying,
                wantsPlayback = wantsPlayback,
                playbackSpeed = _playbackSpeed.value,
            )
            playbackReporter.onPlaybackEnded(outgoing.first, _currentPosition.value)
            playbackReporter = incomingReporter
            crossfadePlaybackReporter = null
        }
        cleanupItemObservers()
        oldPlayer.pause()
        oldPlayer.replaceCurrentItemWithPlayerItem(null)
        val incomingWasPlaying = crossfadeStartMs != null
        player = prepared.player
        val promotedSec = CMTimeGetSeconds(player.currentTime())
        val promotedPosMs = if (promotedSec.isFinite() && promotedSec >= 0.0) (promotedSec * 1000.0).toLong() else 0L
        val promotedHasHealthyBuffer =
            isLocalPreparedPlayback(prepared) ||
                incomingBufferedAheadMs(promotedPosMs, itemLoadedRangesMs(prepared.item)) >= AUTOMIX_DEFAULT_MIN_START_BUFFER_MS
        if (promotedHasHealthyBuffer) {
            player.automaticallyWaitsToMinimizeStalling = true
            prepared.item.preferredForwardBufferDuration = 0.0
        }
        if (playbackCapture === prepared.capture) playbackCache?.release(prepared.capture) else playbackCapture = prepared.capture
        audioProcessingReady = prepared.audioProcessingReady
        audioTapInstalled = prepared.audioTapInstalled
        audioTapGain = prepared.audioTapGain
        audioTapAutoMixDsp = prepared.audioTapAutoMixDsp
        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        activeAutoMixPlan = null
        lastOutgoingRateUpdateMark = null
        lastIncomingRateUpdateMark = null
        if (wantsPlayback && player.timeControlStatus == AVPlayerTimeControlStatusPlaying &&
            abs(player.rate - _playbackSpeed.value) > 0.005f
        ) {
            player.rate = _playbackSpeed.value
        }
        activePitchAvailability.value = prepared.pitchAvailability
        preparedPlayback = null
        crossfadeStartMs = null
        crossfadeEndMs = null
        crossfadeAwaitingIncoming = false
        crossfadeIncomingStallMark = null
        _currentPlaybackResource.value = prepared.resource
        _currentSong.value = transitionedSong
        metadataDurationSeconds = transitionedSong.duration?.takeIf { it > 0L } ?: prepared.resource.durationSeconds?.takeIf { it > 0L }
        if (incomingInstance != null) {
            playbackInstanceId = incomingInstance.first
            crossfadeOutgoingInstance = null
            crossfadeIncomingInstance = null
            crossfadeReportingEvents.tryEmit(IosPlaybackOverlapEvent.Finished(outgoingInstance ?: incomingInstance, incomingInstance))
            playbackInstanceFlow.value = incomingInstance.first to transitionedSong
            crossfadeReportingActiveFlow.value = false
            crossfadeCacheInstanceFlow.value = null
        } else {
            playbackInstanceId = ++nextPlaybackInstanceId
            playbackInstanceFlow.value = playbackInstanceId to transitionedSong
        }
        val incomingSeconds = CMTimeGetSeconds(player.currentTime())
        _currentPosition.value = if (!incomingSeconds.isNaN() && incomingSeconds > 0.0) (incomingSeconds * 1000).toLong() else 0L
        _duration.value =
            preferredPlaybackDurationMs(
                metadataDurationSeconds,
                (CMTimeGetSeconds(prepared.item.duration).takeIf { it.isFinite() && it > 0.0 }?.times(1000))?.toLong() ?: 0L,
            )
        _bufferedPosition.value = _duration.value
        loadedRangesDirty = true
        publishedDurationMs = -1L
        didEmitEof = false
        pendingEofPlaybackInstanceId = null
        _loadError.value = null
        wasPlayingBeforeInterruption = false
        silenceAnalysisJob?.cancel()
        silenceAnalysisJob = null
        silenceMapSongId = null
        silenceMapPlaybackInstanceId = null
        silenceIntervals = emptyList()
        lastSilenceSkipEndMs = 0L
        upcomingAutoMixCandidate = null
        invalidateAutoMixPlanCache()
        _autoMixWindow.value = null
        resourceReloadGeneration++
        clearReloadSeek()
        clearPositionSeek()
        resourceReloadFallback = null
        observePlayerItem(prepared.item)
        updatePlaybackObservation()
        val needsStart =
            !incomingWasPlaying ||
                (
                    player.timeControlStatus != AVPlayerTimeControlStatusPlaying &&
                        player.timeControlStatus != AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
                )
        if (needsStart && wantsPlayback && audioProcessingReady) {
            configureAudioSession()
            player.play()
            if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
        }
        _isPlaying.value = wantsPlayback
        sampleChanges.trySend(Unit)
        startSilenceAnalysis(transitionedSong, prepared.resource)
        applyPlaybackVolume()
        loadNowPlayingArtwork(transitionedSong)
        updateNowPlayingInfo()
        if (isSameSongOccurrence && incomingInstance == null) transitionRequestsFlow.tryEmit(transitionedSong)
        return true
    }

    internal fun analyzeSilenceFromCache(
        song: SongItem,
        resource: PlaybackResource,
    ) {
        if (_currentSong.value?.id == song.id) startSilenceAnalysis(song, resource)
    }

    private fun startAutoMixAnalysisIfLocal(
        song: SongItem,
        resource: PlaybackResource,
        isPrepared: Boolean = false,
    ) {
        if (isPrepared) {
            preparedAutoMixAnalysisJob?.cancel()
            preparedAutoMixAnalysisJob = null
        } else {
            currentAutoMixAnalysisJob?.cancel()
            currentAutoMixAnalysisJob = null
        }
        if (!Settings.shared.autoMixEnabled) return
        if (!resource.url.startsWith("file:", ignoreCase = true)) return
        val durationMs = (song.duration ?: resource.durationSeconds ?: 180L) * 1000L
        val job =
            scope.launch {
                // Defer full-track local AVAssetReader PCM/FFT decode briefly so rapid skips don't
                // stack heavy background decodes against initial audio startup & UI frame rendering.
                delay(IOS_LOCAL_ANALYSIS_DEFER_MS)
                val stillRelevant =
                    if (isPrepared) {
                        preparedPlayback?.song?.id == song.id || _currentSong.value?.id == song.id
                    } else {
                        _currentSong.value?.id == song.id
                    }
                if (!stillRelevant) return@launch
                val analyzed = runCatching { analyzeLocalAudioForAutoMix(song.id, resource.url, durationMs) }.getOrNull()
                if (analyzed != null &&
                    (
                        _currentSong.value?.id == song.id ||
                            preparedPlayback?.song?.id == song.id ||
                            upcomingAutoMixCandidate?.id == song.id
                    )
                ) {
                    invalidateAutoMixPlanCache()
                    sampleChanges.trySend(Unit)
                }
            }
        if (isPrepared) {
            preparedAutoMixAnalysisJob = job
        } else {
            currentAutoMixAnalysisJob = job
        }
    }

    private fun startSilenceAnalysis(
        song: SongItem,
        resource: PlaybackResource,
    ) {
        val analysisPlaybackInstanceId = playbackInstanceIdForCurrentPlayer(playbackInstanceId, crossfadeOutgoingInstance?.first)
        if (silenceMapSongId == song.id && silenceMapPlaybackInstanceId == analysisPlaybackInstanceId && silenceAnalysisJob != null) return
        silenceAnalysisJob?.cancel()
        silenceAnalysisJob = null
        silenceMapSongId = null
        silenceMapPlaybackInstanceId = null
        silenceIntervals = emptyList()
        if (!Settings.shared.skipSilence || !resource.url.startsWith("file:", ignoreCase = true)) return
        silenceMapSongId = song.id
        silenceMapPlaybackInstanceId = analysisPlaybackInstanceId
        lastSilenceSkipEndMs = 0L
        silenceAnalysisJob =
            scope.launch {
                delay(IOS_LOCAL_ANALYSIS_DEFER_MS)
                if (playbackInstanceIdForCurrentPlayer(
                        playbackInstanceId,
                        crossfadeOutgoingInstance?.first,
                    ) != analysisPlaybackInstanceId ||
                    _currentSong.value?.id != song.id
                ) {
                    return@launch
                }
                val intervals = analyzeIosSilenceMap(resource.url)
                if (playbackInstanceIdForCurrentPlayer(
                        playbackInstanceId,
                        crossfadeOutgoingInstance?.first,
                    ) == analysisPlaybackInstanceId &&
                    _currentSong.value?.id == song.id
                ) {
                    silenceIntervals = intervals
                    sampleChanges.trySend(Unit)
                }
            }
    }

    private fun skipDetectedSilence(positionMs: Long) {
        val currentPlayerInstanceId = playbackInstanceIdForCurrentPlayer(playbackInstanceId, crossfadeOutgoingInstance?.first)
        if (isListenTogetherActive() || !wantsPlayback || !Settings.shared.skipSilence || silenceMapSongId != _currentSong.value?.id ||
            silenceMapPlaybackInstanceId != currentPlayerInstanceId
        ) {
            return
        }
        val silence =
            silenceIntervals.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs && it.endMs > lastSilenceSkipEndMs }
                ?: return
        if (silence.endMs - positionMs < 100L) return
        if (shouldSuppressSilenceSkipForAutoMix(
                silenceStartMs = silence.startMs,
                silenceEndMs = silence.endMs,
                autoMixWindowStartMs = _autoMixWindow.value?.startMs,
                isCrossfadeOrPreviewActive =
                    crossfadeStartMs != null || crossfadeAwaitingIncoming || isAutoMixPreviewActive,
            )
        ) {
            return
        }
        lastSilenceSkipEndMs = silence.endMs
        playbackReporter.onSeek(currentPlayerInstanceId, positionMs, silence.endMs, continuePlaying = wantsPlayback)
        val target = CMTimeMakeWithSeconds(silence.endMs.toDouble() / 1000.0, 600)
        val zero = CMTimeMakeWithSeconds(0.0, 600)
        val generation = ++resourceReloadGeneration
        beginPositionSeek()
        player.seekToTime(target, toleranceBefore = zero, toleranceAfter = zero) {
            scope.launch(Dispatchers.Main.immediate) {
                if (generation == resourceReloadGeneration) {
                    clearPositionSeek()
                    sampleChanges.trySend(Unit)
                }
            }
        }
        _currentPosition.value = silence.endMs
    }

    fun playbackSpeed(): Float = _playbackSpeed.value

    fun setPlaybackSpeed(
        speed: Float,
        linkPitch: Boolean = false,
    ) {
        val clamped = normalizePlaybackTempo(speed) ?: return
        val speedChanged = _playbackSpeed.value != clamped
        val pitchChanged = linkPitch && _playbackPitch.value != clamped
        if (!speedChanged && !pitchChanged) return
        // Update both values before selecting the audio algorithm. Otherwise every slider step
        // briefly switches to spectral processing before switching back to native varispeed.
        _playbackSpeed.value = clamped
        if (linkPitch) _playbackPitch.value = clamped
        syncAudioTimePitchMode()
        if (speedChanged) updateNowPlayingInfo()
    }

    fun setPlaybackPitch(pitch: Float) {
        val normalized = normalizePlaybackTempo(pitch) ?: return
        if (_playbackPitch.value == normalized) return
        _playbackPitch.value = normalized
        syncAudioTimePitchMode()
    }

    fun setVocalLevel(level: Float) {
        VocalControlStore.setVocalLevel(level)
    }

    fun setQueue(
        songs: List<SongItem>,
        startIndex: Int = 0,
        startPlaying: Boolean = false,
    ) {
        restoreQueue(MusicQueueSnapshot(songs, songs, startIndex, isShuffled = false))
        if (startPlaying && startIndex in songs.indices) {
            emitQueuePlayback(songs[startIndex])
        }
    }

    internal fun queueSnapshot(): MusicQueueSnapshot = queue.snapshot()

    internal fun <T> editQueue(edit: MusicQueue.() -> T): T = queue.edit().also { updateNowPlayingInfo() }

    internal fun restoreQueue(snapshot: MusicQueueSnapshot) {
        queue.restore(snapshot)
        queue.currentItem()?.let { song ->
            _currentSong.value = song
            metadataDurationSeconds = song.duration?.takeIf { it > 0L }
            val durationMs = preferredPlaybackDurationMs(metadataDurationSeconds, nativeDurationMs = 0L)
            _duration.value = durationMs
            loadNowPlayingArtwork(song)
            updateNowPlayingInfo()
        }
    }

    fun addToQueue(
        song: SongItem,
        playNext: Boolean = false,
    ) {
        if (playNext) {
            queue.playNext(song, Settings.shared.preventDuplicateTracksInQueue)
        } else {
            queue.addToQueue(song, Settings.shared.preventDuplicateTracksInQueue)
        }
    }

    fun removeQueueItem(index: Int) {
        removeQueueItems(setOf(index))
    }

    internal fun removeQueueItems(indices: Set<Int>): QueueRemoval? {
        val removal = queue.removeAt(indices - queue.currentIndex.value) ?: return null
        updateNowPlayingInfo()
        return removal
    }

    internal fun restoreQueueItems(removals: List<QueueRemoval>) {
        queue.restore(removals)
        updateNowPlayingInfo()
    }

    fun moveQueueItem(
        from: Int,
        to: Int,
    ) {
        queue.move(from, to)
    }

    fun replaceUpcomingQueue(songs: List<SongItem>) {
        queue.replaceUpcomingQueue(songs)
    }

    fun syncQueue(
        songs: List<SongItem>,
        index: Int,
    ) {
        editQueue { syncQueue(songs, index, Settings.shared.persistentShuffleAcrossQueues, Settings.shared.useLegacyShuffle) }
    }

    fun skipToNext() {
        nextTrackRequestFlow.tryEmit(Unit)
    }

    fun skipToPrevious() {
        previousTrackRequestFlow.tryEmit(Unit)
    }

    fun skipToQueueItem(index: Int) {
        queue.skipTo(index)?.let { song ->
            emitQueuePlayback(song)
        }
    }

    fun toggleShuffle(): Boolean {
        queue.toggleShuffle(legacyShuffle = Settings.shared.useLegacyShuffle)
        updateNowPlayingInfo()
        return queue.isShuffled
    }

    fun restoreShuffleMode(enabled: Boolean) {
        queue.restoreShuffleMode(enabled)
    }

    fun setPreferredDevice(device: Any?) {}

    fun getAudioSessionId(): Int = 0

    fun release() {
        volumeObservation?.close()
        volumeObservation = null
        cancelPreparedPlayback()
        upcomingAutoMixCandidate = null
        _autoMixWindow.value = null
        currentAutoMixAnalysisJob?.cancel()
        currentAutoMixAnalysisJob = null
        silenceAnalysisJob?.cancel()
        silenceAnalysisJob = null
        resourceReloadGeneration++
        clearReloadSeek()
        clearPositionSeek()
        resourceReloadFallback = null
        finishPlaybackReporting()
        cleanupItemObservers()
        interruptionObserverToken?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        interruptionObserverToken = null
        routeChangeObserverToken?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        routeChangeObserverToken = null
        player.replaceCurrentItemWithPlayerItem(null)
        playbackCapture = null
        player.pause()
        remoteTargets.forEach { (command, target) -> command.removeTarget(target) }
        remoteTargets.clear()
        hasActiveNowPlayingSession = false
        artworkJob?.cancel()
        artworkJob = null
        nowPlayingArtwork = null
        nowPlayingArtworkImage = null
        clearNowPlayingAnimatedArtwork(updateInfo = false)
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
        scope.cancel()
    }

    private fun restoreReloadFallback(fallback: ResourceReloadFallback) {
        fallback.capture?.let { it.users++ }
        if (playbackCapture === fallback.capture) playbackCache?.release(fallback.capture) else playbackCapture = fallback.capture
        resourceReloadFallback = null
        val positionMs = _currentPosition.value.coerceAtMost(fallback.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)
        player.pause()
        cleanupItemObservers()
        player.replaceCurrentItemWithPlayerItem(fallback.item)
        observePlayerItem(fallback.item)
        audioTapInstalled = fallback.audioTapInstalled
        audioTapGain = fallback.audioTapGain
        audioTapAutoMixDsp = fallback.audioTapAutoMixDsp
        audioTapAutoMixDsp.value = AutoMixDeckDspState.BYPASS
        activeAutoMixPlan = null
        activePitchAvailability.value = fallback.pitchAvailability
        _currentPlaybackResource.value = fallback.resource
        metadataDurationSeconds = fallback.metadataDurationSeconds
        _duration.value = fallback.durationMs
        _bufferedPosition.value = fallback.durationMs
        _currentPosition.value = positionMs
        didEmitEof = false
        pendingEofPlaybackInstanceId = null
        val instanceId = playbackInstanceId
        val generation = ++resourceReloadGeneration
        clearPositionSeek()
        if (positionMs > 0L) {
            beginReloadSeek()
            val targetTime = CMTimeMakeWithSeconds(positionMs.toDouble() / 1000.0, 600)
            val zeroCMTime = CMTimeMakeWithSeconds(0.0, 600)
            player.seekToTime(targetTime, toleranceBefore = zeroCMTime, toleranceAfter = zeroCMTime) {
                scope.launch(Dispatchers.Main.immediate) {
                    if (generation == resourceReloadGeneration) {
                        clearReloadSeek()
                        sampleChanges.trySend(Unit)
                        if (wantsPlayback && playbackInstanceId == instanceId) {
                            configureAudioSession()
                            player.play()
                            if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
                        }
                    }
                }
            }
        } else {
            clearReloadSeek()
            if (wantsPlayback) {
                configureAudioSession()
                player.play()
                if (_playbackSpeed.value != 1f) player.rate = _playbackSpeed.value
            }
        }
        playbackReporter.onPlaybackRecovered(
            previousPlaybackInstanceId = instanceId,
            playbackInstanceId = instanceId,
            positionMs = positionMs,
            format = fallback.resource?.itag,
        )
        applyPlaybackVolume()
        updateNowPlayingInfo()
    }

    private fun observePlayerItem(playerItem: AVPlayerItem) {
        playbackObservation =
            IosPlaybackObservation(
                player,
                playerItem,
                scope,
                onSample = { sampleChanges.trySend(Unit) },
                onItemChange = { key ->
                    if (key == "loadedTimeRanges") loadedRangesDirty = true
                    sampleChanges.trySend(Unit)
                },
                onFade = { updateFade() },
            )
        // Objective-C getters can return different Kotlin wrappers for the same native item.
        listOf(
            AVPlayerItemNewAccessLogEntryNotification,
            AVPlayerItemNewErrorLogEntryNotification,
            AVPlayerItemTimeJumpedNotification,
        ).forEach { name ->
            itemStateObserverTokens +=
                NSNotificationCenter.defaultCenter.addObserverForName(
                    name = name,
                    `object` = playerItem,
                    queue = NSOperationQueue.mainQueue,
                ) { if (player.currentItem == playerItem) sampleChanges.trySend(Unit) }
        }
        sampleChanges.trySend(Unit)
        endObserverToken =
            NSNotificationCenter.defaultCenter.addObserverForName(
                name = AVPlayerItemDidPlayToEndTimeNotification,
                `object` = playerItem,
                queue = NSOperationQueue.mainQueue,
            ) { _ ->
                if (player.currentItem == playerItem) notifyPlaybackEnded()
            }
        failObserverToken =
            NSNotificationCenter.defaultCenter.addObserverForName(
                name = AVPlayerItemFailedToPlayToEndTimeNotification,
                `object` = playerItem,
                queue = NSOperationQueue.mainQueue,
            ) { notification ->
                if (player.currentItem == playerItem) {
                    handlePlaybackFailed(
                        notification?.userInfo?.get(AVPlayerItemFailedToPlayToEndTimeErrorKey) as? NSError ?: playerItem.error,
                    )
                }
            }
    }

    internal fun handlePlaybackFailed(error: NSError? = player.currentItem?.error) {
        if (_loadError.value == null) {
            failedPlaybackWanted = wantsPlayback
            failedPlaybackCategory = iosNativePlaybackFailureCategory(error)
            val failedResource = _currentPlaybackResource.value
            playbackCapture?.let { capture ->
                capture.markFailed()
                val song = _currentSong.value
                val resource = _currentPlaybackResource.value
                if (resource != null && resource.requiresIosAudioCapture) {
                    audioCaptureFailure = IosAudioCaptureFailure(resource, wantsPlayback, capture.failure)
                } else if (resourceReloadFallback == null && playbackInstanceId > 0L && song != null && resource != null) {
                    if (play(song, resource.url, resource.headers, resource, preservePlaybackInstance = true)) {
                        resourceReloadFallback = null
                        return
                    }
                }
            }
            resourceReloadFallback?.let { fallback ->
                if (failedResource?.isSabr == true) {
                    sabrPreparationFailures.tryEmit(IosAudioCaptureFailure(failedResource, wantsPlayback, audioCaptureFailure?.cause))
                }
                restoreReloadFallback(fallback)
                Logger.w("IosMusicPlayer", "Audio quality replacement failed; restored previous stream")
                return
            }
            PlaybackEventLog.error(
                kind = PlaybackEventKind.PLAYER,
                message = "AVPlayer playback failed",
                videoId = failedResource?.videoId,
                clientName = failedResource?.clientName,
                details =
                    buildMap {
                        error?.let {
                            it.domain?.let { domain -> put("errorDomain", domain) }
                            put("errorCode", it.code.toString())
                        }
                    },
            )
            _loadError.value =
                generateSequence(error) { it.userInfo[NSUnderlyingErrorKey] as? NSError }
                    .take(4)
                    .joinToString(prefix = "playback-failed", separator = "") { " ${it.domain}:${it.code}" }
            readinessFlow.value = PlaybackReadiness.FAILED
            clearReloadSeek()
            clearPositionSeek()
            clearAutoMixPreviewState()
            cancelPreparedPlayback()
            player.pause()
            wantsPlayback = false
            _isPlaying.value = false
            finishPlaybackReporting()
            updateNowPlayingInfo()
        }
    }

    internal fun notifyPlaybackEnded() {
        if (isAutoMixPreviewActive) {
            preparedPlayback?.let(::beginAutoMixPreviewLeadOut) ?: stopAutoMixPreview()
            return
        }
        if (didEmitEof || !wantsPlayback) return
        _currentPosition.value = currentPositionMs()
        val crossfadeHadStarted = crossfadeStartMs != null
        val crossfadeWasPending = crossfadeHadStarted || crossfadeAwaitingIncoming
        val requireIncomingPlayingAtEof = crossfadeWasPending && !crossfadeHadStarted
        preparedPlayback
            ?.takeIf {
                it.item.status == AVPlayerItemStatusReadyToPlay &&
                    (!crossfadeHadStarted || it.audioProcessingReady) &&
                    queue.songs.value
                        .getOrNull(it.queueIndex)
                        ?.id == it.song.id &&
                    isNextQueueIndex(it.queueIndex) &&
                    (!requireIncomingPlayingAtEof || it.player.timeControlStatus == AVPlayerTimeControlStatusPlaying)
            }?.let {
                if (finishPreparedPlaybackTransition(requireIncomingPlaying = requireIncomingPlayingAtEof)) return
            }
        if (crossfadeWasPending) cancelPreparedPlayback()
        resourceReloadFallback = null
        didEmitEof = true
        val endedPlaybackInstanceId = playbackInstanceId
        pendingEofPlaybackInstanceId = endedPlaybackInstanceId
        readinessFlow.value = PlaybackReadiness.IDLE
        playbackReporter.onPlaybackEnded(playbackInstanceId, _currentPosition.value)
        playbackInstanceId = 0L
        playbackInstanceFlow.value = null
        wantsPlayback = false
        _isPlaying.value = false
        updateNowPlayingInfo()
        _onEOF.tryEmit(endedPlaybackInstanceId)
    }

    internal fun consumePendingEof(playbackInstanceId: Long): Boolean {
        if (pendingEofPlaybackInstanceId != playbackInstanceId) return false
        pendingEofPlaybackInstanceId = null
        return true
    }

    private fun configureRemoteCommands() {
        val center = MPRemoteCommandCenter.sharedCommandCenter()
        register(center.playCommand) {
            if (isListenTogetherGuest()) return@register MPRemoteCommandHandlerStatusCommandFailed
            Settings.shared.pendingContinuePlayback = false
            pendingInterruptionRecovery = false
            if (onRemotePlay?.invoke() != true) resume()
            MPRemoteCommandHandlerStatusSuccess
        }
        register(center.pauseCommand) {
            if (isListenTogetherGuest()) return@register MPRemoteCommandHandlerStatusCommandFailed
            Settings.shared.pendingContinuePlayback = false
            wasPlayingBeforeInterruption = false
            pendingInterruptionRecovery = false
            if (onRemotePause?.invoke() != true) pause()
            MPRemoteCommandHandlerStatusSuccess
        }
        register(center.togglePlayPauseCommand) {
            if (isListenTogetherGuest()) return@register MPRemoteCommandHandlerStatusCommandFailed
            Settings.shared.pendingContinuePlayback = false
            if (onRemoteToggle?.invoke() != true) {
                if (_isPlaying.value) {
                    wasPlayingBeforeInterruption = false
                    pendingInterruptionRecovery = false
                    if (onRemotePause?.invoke() != true) pause()
                } else if (onRemotePause?.invoke() == true) {
                    wasPlayingBeforeInterruption = false
                    pendingInterruptionRecovery = false
                } else {
                    pendingInterruptionRecovery = false
                    if (onRemotePlay?.invoke() != true) resume()
                }
            }
            MPRemoteCommandHandlerStatusSuccess
        }
        register(center.nextTrackCommand) { handleRemoteSkip(next = true) }
        register(center.previousTrackCommand) { handleRemoteSkip(next = false) }
        updateRemoteSkipAvailability(canSkipNext = false, canSkipPrevious = false)
        center.skipForwardCommand.enabled = false
        center.skipBackwardCommand.enabled = false
        register(center.changePlaybackPositionCommand) { event ->
            if (isListenTogetherGuest()) return@register MPRemoteCommandHandlerStatusCommandFailed
            val position =
                (event as? MPChangePlaybackPositionCommandEvent)?.positionTime
                    ?: return@register MPRemoteCommandHandlerStatusCommandFailed
            requestSeek((position * 1000).toLong())
            MPRemoteCommandHandlerStatusSuccess
        }
    }

    internal fun updateRemotePlaybackLock() {
        val center = MPRemoteCommandCenter.sharedCommandCenter()
        val enabled = !isListenTogetherGuest()
        center.playCommand.enabled = enabled
        center.pauseCommand.enabled = enabled
        center.togglePlayPauseCommand.enabled = enabled
        center.changePlaybackPositionCommand.enabled = enabled
    }

    internal fun requestSeek(
        positionMs: Long,
        relative: Boolean = false,
    ) {
        if (isListenTogetherGuest()) return
        seekRequestFlow.tryEmit(positionMs to relative)
    }

    internal fun updateRemoteSkipAvailability(
        canSkipNext: Boolean,
        canSkipPrevious: Boolean,
    ) {
        val center = MPRemoteCommandCenter.sharedCommandCenter()
        center.nextTrackCommand.enabled = canSkipNext
        center.previousTrackCommand.enabled = canSkipPrevious
    }

    internal fun handleRemoteSkip(next: Boolean): Long {
        val center = MPRemoteCommandCenter.sharedCommandCenter()
        val command = if (next) center.nextTrackCommand else center.previousTrackCommand
        if (isListenTogetherGuest() || !command.enabled) return MPRemoteCommandHandlerStatusCommandFailed
        if (onRemoteSkip?.invoke(next) != true) {
            if (next) skipToNext() else skipToPrevious()
        }
        return MPRemoteCommandHandlerStatusSuccess
    }

    private fun register(
        command: MPRemoteCommand,
        handler: (Any?) -> Long,
    ) {
        command.enabled = true
        remoteTargets += command to command.addTargetWithHandler(handler)
    }

    private fun updateNowPlayingInfo() {
        val song = _currentSong.value ?: return
        publishedDurationMs = _duration.value
        val queueList = queue.songs.value
        val queueIndex = queue.currentIndex.value
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo =
            mutableMapOf<Any?, Any?>(
                MPMediaItemPropertyTitle to song.title,
                MPMediaItemPropertyArtist to song.artists.joinToString { it.name },
                MPMediaItemPropertyPlaybackDuration to _duration.value / 1000.0,
                MPNowPlayingInfoPropertyElapsedPlaybackTime to currentPositionMs() / 1000.0,
                MPNowPlayingInfoPropertyPlaybackRate to
                    if (!isAutoMixPreviewActive &&
                        _isPlaying.value &&
                        player.timeControlStatus == AVPlayerTimeControlStatusPlaying
                    ) {
                        _playbackSpeed.value
                    } else {
                        0f
                    },
                MPNowPlayingInfoPropertyMediaType to 1L,
                MPNowPlayingInfoPropertyPlaybackQueueIndex to if (queueIndex >= 0) queueIndex else 0,
                MPNowPlayingInfoPropertyPlaybackQueueCount to queueList.size,
            ).apply {
                song.album?.name?.let { put(MPMediaItemPropertyAlbumTitle, it) }
                nowPlayingArtwork?.let { put(MPMediaItemPropertyArtwork, it) }
                nowPlayingAnimatedArtwork.forEach { (key, value) -> put(key, value) }
            }
    }

    @OptIn(BetaInteropApi::class)
    private fun loadNowPlayingArtwork(song: SongItem) {
        hasActiveNowPlayingSession = true
        artworkJob?.cancel()
        nowPlayingArtwork = null
        nowPlayingArtworkImage = null
        loadNowPlayingAnimatedArtwork(song)
        val rawArtworkUrl = song.thumbnail ?: return
        val artworkUrl =
            if (rawArtworkUrl.contains("googleusercontent.com") || rawArtworkUrl.contains("ggpht.com")) {
                rawArtworkUrl.replace(Regex("=w\\d+-h\\d+"), "=w2048-h2048")
            } else {
                rawArtworkUrl
            }
        artworkJob =
            scope.launch {
                val context = PlatformContext.INSTANCE
                val request =
                    ImageRequest
                        .Builder(context)
                        .data(artworkUrl)
                        .size(2048, 2048)
                        .maxBitmapSize(Size(2048, 2048))
                        .precision(Precision.INEXACT)
                        .build()
                val bitmap =
                    ((SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image as? BitmapImage)?.bitmap
                        ?: return@launch
                val image =
                    withContext(Dispatchers.Default) {
                        Image.makeFromBitmap(bitmap).use { skiaImage ->
                            skiaImage.encodeToData()?.use { data ->
                                data.bytes.usePinned { bytes ->
                                    UIImage.imageWithData(NSData.create(bytes.addressOf(0), data.size.toULong()))
                                }
                            }
                        }
                    } ?: return@launch
                if (_currentSong.value?.id != song.id) return@launch
                nowPlayingArtworkImage = image
                nowPlayingArtwork = MPMediaItemArtwork(CGSizeMake(2048.0, 2048.0)) { image }
                updateNowPlayingInfo()
            }
    }

    private fun nowPlayingAnimatedArtworkSettingsKey(): List<Any> =
        listOf(
            Settings.shared.isCanvasEnabled,
            Settings.shared.enableAnimatedCovers,
            Settings.shared.canvasEnabledSources,
            Settings.shared.canvasContentOrder,
            Settings.shared.animatedCoverResolution,
            Settings.shared.disableAnimatedArtworkOnMobileData,
        )

    private fun isNowPlayingAnimatedArtworkEnabled(): Boolean =
        Settings.shared.isAnimatedArtworkAllowedOnNetwork() &&
            CanvasContentSource.APPLE_MUSIC in CanvasContentSource.parseEnabled(Settings.shared.canvasEnabledSources) &&
            CanvasContentSource.APPLE_MUSIC.isEnabled(Settings.shared.isCanvasEnabled, Settings.shared.enableAnimatedCovers)

    private fun clearNowPlayingAnimatedArtwork(updateInfo: Boolean) {
        animatedArtworkJob?.cancel()
        animatedArtworkJob = null
        val hadEntries = nowPlayingAnimatedArtwork.isNotEmpty()
        nowPlayingAnimatedArtwork = emptyMap()
        activeAnimatedArtworkIds = emptySet()
        animatedArtworkAlbumId = null
        animatedArtworkSongId = null
        animatedArtworkSourceKind = null
        animatedArtworkSettingsKey = null
        IosNowPlayingAnimatedArtworkCache.updateActiveArtworkIds(emptySet())
        if (updateInfo && hadEntries) updateNowPlayingInfo()
    }

    private fun isNowPlayingCanvasArtworkEnabled(): Boolean {
        val enabledSources = CanvasContentSource.parseEnabled(Settings.shared.canvasEnabledSources)
        return Settings.shared.isAnimatedArtworkAllowedOnNetwork() &&
            CanvasContentSource.SPOTIFY_CANVAS in enabledSources &&
            CanvasContentSource.SPOTIFY_CANVAS.isEnabled(
                Settings.shared.isCanvasEnabled,
                Settings.shared.enableAnimatedCovers,
            )
    }

    private fun isNowPlayingArtworkSourceEnabled(): Boolean = isNowPlayingAnimatedArtworkEnabled() || isNowPlayingCanvasArtworkEnabled()

    private fun orderedNowPlayingArtworkSources(
        appleEnabled: Boolean,
        canvasEnabled: Boolean,
    ): List<CanvasContentSource> =
        CanvasContentSource.parseOrder(Settings.shared.canvasContentOrder).filter { source ->
            when (source) {
                CanvasContentSource.APPLE_MUSIC -> appleEnabled
                CanvasContentSource.SPOTIFY_CANVAS -> canvasEnabled
                CanvasContentSource.YOUTUBE_MUSIC_VIDEO -> false
            }
        }

    private fun loadNowPlayingAnimatedArtwork(
        song: SongItem,
        forceReload: Boolean = false,
    ) {
        if (!IosNowPlayingAnimatedArtworkBridge.isSupported) return
        val appleEnabled = isNowPlayingAnimatedArtworkEnabled()
        val canvasEnabled = isNowPlayingCanvasArtworkEnabled()
        val orderedSources = orderedNowPlayingArtworkSources(appleEnabled, canvasEnabled)
        if (orderedSources.isEmpty()) {
            clearNowPlayingAnimatedArtwork(updateInfo = true)
            return
        }
        val settingsKey = nowPlayingAnimatedArtworkSettingsKey()
        val albumId = song.album?.id?.takeIf(String::isNotBlank)
        // Apple Music covers are album-scoped, whereas Spotify Canvas is per-track.
        val canReuseAlbumArtwork =
            albumId != null &&
                albumId == animatedArtworkAlbumId &&
                animatedArtworkSourceKind == CanvasContentSource.APPLE_MUSIC &&
                orderedSources.firstOrNull() == CanvasContentSource.APPLE_MUSIC
        val canReuseSongArtwork = song.id == animatedArtworkSongId
        if (!forceReload &&
            (canReuseSongArtwork || canReuseAlbumArtwork) &&
            animatedArtworkSettingsKey == settingsKey &&
            nowPlayingAnimatedArtwork.isNotEmpty()
        ) {
            return
        }
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        if (artist.isBlank()) {
            clearNowPlayingAnimatedArtwork(updateInfo = true)
            return
        }
        clearNowPlayingAnimatedArtwork(updateInfo = true)
        animatedArtworkSettingsKey = settingsKey
        animatedArtworkJob =
            scope.launch {
                val source =
                    resolveNowPlayingArtworkSource(
                        song = song,
                        artist = artist,
                        orderedSources = orderedSources,
                    )
                if (!hasActiveNowPlayingSession || _currentSong.value?.id != song.id) return@launch
                if (source == null) {
                    clearNowPlayingAnimatedArtwork(updateInfo = true)
                    return@launch
                }
                val squareUrl = source.squareUrl
                val tallUrl = source.tallUrl
                val squareId = squareUrl?.let { "1x1:${it.encodeUtf8().sha256().hex()}" }
                val tallId = tallUrl?.let { "3x4:${it.encodeUtf8().sha256().hex()}" }
                val newActiveIds = setOfNotNull(squareId, tallId)
                if (newActiveIds.isEmpty()) {
                    clearNowPlayingAnimatedArtwork(updateInfo = true)
                    return@launch
                }
                if (newActiveIds == activeAnimatedArtworkIds && nowPlayingAnimatedArtwork.isNotEmpty()) {
                    animatedArtworkAlbumId = albumId
                    animatedArtworkSongId = song.id
                    animatedArtworkSourceKind = source.source
                    return@launch
                }
                // Preload Retina preview images AND pre-download local MP4 video files in parallel
                // BEFORE publishing MPMediaItemAnimatedArtwork to SpringBoard so videoAssetFileURLRequestHandler
                // returns a verified local file immediately (no background download timeout on Lock Screen).
                val (previews, localVideos) =
                    coroutineScope {
                        val previewsDeferred =
                            async {
                                withTimeoutOrNull(6_000L) {
                                    coroutineScope {
                                        val squareDeferred =
                                            source.previewImageUrl?.takeIf { squareUrl != null }?.let { url ->
                                                async(Dispatchers.IO) {
                                                    runCatching { preloadIosAnimatedArtworkPreviewImage(url, 2048, 2048) }.getOrNull()
                                                }
                                            }
                                        val tallDeferred =
                                            source.tallPreviewImageUrl?.takeIf { tallUrl != null }?.let { url ->
                                                async(Dispatchers.IO) {
                                                    runCatching { preloadIosAnimatedArtworkPreviewImage(url, 1536, 2048) }.getOrNull()
                                                }
                                            }
                                        squareDeferred?.await() to tallDeferred?.await()
                                    }
                                } ?: (null to null)
                            }
                        val videosDeferred =
                            async {
                                withTimeoutOrNull(30_000L) {
                                    coroutineScope {
                                        val squareVideoDeferred =
                                            if (squareId != null && squareUrl != null) {
                                                async(Dispatchers.IO) {
                                                    runCatching {
                                                        IosNowPlayingAnimatedArtworkCache.getOrDownloadVideoPath(squareId, squareUrl)
                                                    }.getOrNull()
                                                }
                                            } else {
                                                null
                                            }
                                        val tallVideoDeferred =
                                            if (tallId != null && tallUrl != null) {
                                                async(Dispatchers.IO) {
                                                    runCatching {
                                                        IosNowPlayingAnimatedArtworkCache.getOrDownloadVideoPath(tallId, tallUrl)
                                                    }.getOrNull()
                                                }
                                            } else {
                                                null
                                            }
                                        squareVideoDeferred?.await() to tallVideoDeferred?.await()
                                    }
                                } ?: (null to null)
                            }
                        previewsDeferred.await() to videosDeferred.await()
                    }
                val (squarePreview, tallPreview) = previews
                val (squareLocalPath, tallLocalPath) = localVideos
                if (!hasActiveNowPlayingSession ||
                    _currentSong.value?.id != song.id ||
                    !isNowPlayingArtworkSourceEnabled()
                ) {
                    return@launch
                }
                val readySquareId = squareId?.takeIf { !squareLocalPath.isNullOrBlank() }
                val readyTallId = tallId?.takeIf { !tallLocalPath.isNullOrBlank() }
                val readyActiveIds = setOfNotNull(readySquareId, readyTallId)
                if (readyActiveIds.isEmpty()) {
                    clearNowPlayingAnimatedArtwork(updateInfo = true)
                    return@launch
                }
                val spec =
                    IosNowPlayingAnimatedArtworkSpec(
                        squareArtworkId = readySquareId,
                        squareVideoUrl = squareUrl.takeIf { readySquareId != null },
                        squareLocalVideoPath = squareLocalPath.takeIf { readySquareId != null },
                        squarePreviewImageUrl = source.previewImageUrl.takeIf { readySquareId != null },
                        squarePreviewImage = squarePreview.takeIf { readySquareId != null },
                        tallArtworkId = readyTallId,
                        tallVideoUrl = tallUrl.takeIf { readyTallId != null },
                        tallLocalVideoPath = tallLocalPath.takeIf { readyTallId != null },
                        tallPreviewImageUrl = source.tallPreviewImageUrl.takeIf { readyTallId != null },
                        tallPreviewImage = tallPreview.takeIf { readyTallId != null },
                    )
                val entries = IosNowPlayingAnimatedArtworkBridge.createEntries(spec, nowPlayingArtworkImage)
                if (entries.isEmpty()) {
                    clearNowPlayingAnimatedArtwork(updateInfo = true)
                    return@launch
                }
                activeAnimatedArtworkIds = readyActiveIds
                animatedArtworkAlbumId = albumId
                animatedArtworkSongId = song.id
                animatedArtworkSourceKind = source.source
                IosNowPlayingAnimatedArtworkCache.updateActiveArtworkIds(readyActiveIds)
                nowPlayingAnimatedArtwork = entries
                updateNowPlayingInfo()
            }
    }

    /**
     * Lock Screen motion artwork source, tried in the user's configured [Settings.canvasContentOrder]
     * across enabled Apple Music and Spotify Canvas sources. Both go out at the top available
     * quality; the Canvas master is a single vertical MP4 that SpringBoard's artwork host
     * center-crops to the 1x1 and 3x4 slots.
     */
    private suspend fun resolveNowPlayingArtworkSource(
        song: SongItem,
        artist: String,
        orderedSources: List<CanvasContentSource>,
    ): NowPlayingArtworkSource? {
        for (candidate in orderedSources) {
            when (candidate) {
                CanvasContentSource.APPLE_MUSIC -> {
                    val result =
                        try {
                            withContext(Dispatchers.IO) {
                                animatedArtworkService.fetchAnimatedCover(
                                    title = song.title,
                                    artist = artist,
                                    album = song.album?.name,
                                    explicit = song.artworkExplicitness,
                                    // The lock screen is the showcase surface: always take the top
                                    // variant even when the player square honors a lower setting.
                                    resolution = AnimatedCoverResolution.ORIGINAL,
                                )
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                    if (result != null) {
                        return NowPlayingArtworkSource(
                            source = CanvasContentSource.APPLE_MUSIC,
                            squareUrl = result.url.takeUnless { result.squareIsTallFallback },
                            tallUrl = result.tallUrl,
                            previewImageUrl = result.previewImageUrl,
                            tallPreviewImageUrl = result.tallPreviewImageUrl,
                        )
                    }
                }

                CanvasContentSource.SPOTIFY_CANVAS -> {
                    val canvasUrl =
                        try {
                            withContext(Dispatchers.IO) {
                                SpotifyCanvasResolver.resolve(
                                    title = song.title,
                                    artist = artist,
                                    album = song.album?.name,
                                    durationMs = song.duration?.takeIf { it > 0 }?.times(1000L),
                                    primaryArtist = song.artists.firstOrNull()?.name,
                                )
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                    if (!canvasUrl.isNullOrBlank()) {
                        Logger.d("IosMusicPlayer", "Lock Screen artwork resolved via Spotify Canvas")
                        return NowPlayingArtworkSource(
                            source = CanvasContentSource.SPOTIFY_CANVAS,
                            squareUrl = canvasUrl,
                            tallUrl = canvasUrl,
                            previewImageUrl = null,
                            tallPreviewImageUrl = null,
                        )
                    }
                }

                CanvasContentSource.YOUTUBE_MUSIC_VIDEO -> Unit
            }
        }
        return null
    }

    private class NowPlayingArtworkSource(
        val source: CanvasContentSource,
        val squareUrl: String?,
        val tallUrl: String?,
        val previewImageUrl: String?,
        val tallPreviewImageUrl: String?,
    )

    private fun emitQueuePlayback(song: SongItem) {
        suspendForQueueTransition()
        _latestQueuePlaybackRequestId++
        _queuePlaybackRequests.tryEmit(
            QueuePlaybackRequest(
                requestId = _latestQueuePlaybackRequestId,
                song = song,
            ),
        )
    }

    private fun finishPlaybackReporting() {
        _currentPosition.value = currentPositionMs()
        if (playbackInstanceId > 0L) {
            playbackReporter.onPlaybackStopped(playbackInstanceId, _currentPosition.value)
            playbackInstanceId = 0L
        }
        playbackInstanceFlow.value = null
    }

    private fun cleanupItemObservers() {
        primaryTapTimeoutJob?.cancel()
        primaryTapTimeoutJob = null
        playbackObservation?.close()
        playbackObservation = null
        clearPositionSeek()
        loadedRangesDirty = true
        loadedRanges = emptyList()
        itemStateObserverTokens.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }
        itemStateObserverTokens.clear()
        endObserverToken?.let {
            NSNotificationCenter.defaultCenter.removeObserver(it)
            endObserverToken = null
        }
        failObserverToken?.let {
            NSNotificationCenter.defaultCenter.removeObserver(it)
            failObserverToken = null
        }
    }
}

internal fun iosNativePlaybackFailureCategory(error: NSError?): PlaybackFailureCategory {
    val networkError =
        generateSequence(error) { it.userInfo[NSUnderlyingErrorKey] as? NSError }
            .take(4)
            .firstOrNull { it.domain == NSURLErrorDomain }
            ?: return PlaybackFailureCategory.UNKNOWN
    return when (networkError.code) {
        NSURLErrorTimedOut -> PlaybackFailureCategory.TIMEOUT
        NSURLErrorFileDoesNotExist, NSURLErrorNoPermissionsToReadFile -> PlaybackFailureCategory.UNAVAILABLE
        else -> PlaybackFailureCategory.NETWORK
    }
}
