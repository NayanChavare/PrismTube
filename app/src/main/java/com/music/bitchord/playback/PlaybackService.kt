package com.music.bitchord.playback

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.music.bitchord.data.model.isMixPlayback
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.music.bitchord.MainActivity
import com.music.bitchord.R
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.auth.SignedIn
import com.music.bitchord.data.Http
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.LocalWatchHistory
import com.music.bitchord.data.NerdStats
import com.music.bitchord.data.TelemetryProvenance
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.innertube.PlaybackTracker
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.NOTIFICATION_ART_PX
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.download.Downloads
import com.music.bitchord.ui.player.MusicVideoEngine
import com.music.bitchord.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.random.Random

/** Session command used by both the player UI and the media notification. */
const val ACTION_TOGGLE_AUTOPLAY = "com.music.bitchord.action.TOGGLE_AUTOPLAY"

private val BOUNDED_CONTINUATION_RETRIES_MS = longArrayOf(2_000L, 5_000L, 15_000L)

const val ACTION_START_BOUNDED_CONTEXT = "com.music.bitchord.action.START_BOUNDED_CONTEXT"
const val ACTION_CLEAR_BOUNDED_CONTEXT = "com.music.bitchord.action.CLEAR_BOUNDED_CONTEXT"
const val EXTRA_BOUNDED_CONTEXT_SONGS = "bitchord.boundedContext.songs"

const val ACTION_SWAP_VERSION = "com.music.bitchord.action.SWAP_VERSION"
const val EXTRA_SWAP_MEDIA_ITEM = "bitchord.swap.media_item"

const val ACTION_TOGGLE_FAVORITE = "com.music.bitchord.action.TOGGLE_FAVORITE"
const val ACTION_TOGGLE_SHUFFLE = "com.music.bitchord.action.TOGGLE_SHUFFLE"
const val ACTION_START_STATION = "com.music.bitchord.action.START_STATION"
const val ACTION_SET_AUDIO_TRACK = "com.music.bitchord.action.SET_AUDIO_TRACK"
const val EXTRA_AUDIO_TRACK_ID = "audioTrackId"

const val ACTION_BEGIN_RADIO_QUEUE = "com.music.bitchord.action.BEGIN_RADIO_QUEUE"
const val ACTION_COMMIT_RADIO_QUEUE = "com.music.bitchord.action.COMMIT_RADIO_QUEUE"

const val ACTION_QUEUE_DRAG = "com.music.bitchord.action.QUEUE_DRAG"
const val ACTION_QUEUE_MOVE_TO_USER = "com.music.bitchord.action.QUEUE_MOVE_TO_USER"
const val ACTION_QUEUE_REPLAY_HISTORY = "com.music.bitchord.action.QUEUE_REPLAY_HISTORY"

private fun Song.canStartStation(): Boolean =
    videoId.isNotBlank() &&
        !videoId.startsWith("content://") &&
        !videoId.startsWith("file://")

/**
 * Single-player Media3 background playback service for PrismTube video & background audio.
 *
 * Uses Android's hardware/system decoders by default (`DefaultRenderersFactory`) with FFmpeg
 * fallback only for formats platform decoders don't handle, and `WAKE_MODE_NONE` so the
 * device can sleep cleanly between audio buffer refills when the display is off.
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private var sessionPlayer: SessionPlayer? = null
    private var player: ExoPlayer? = null
    private var mediaSourceFactory: MediaSource.Factory? = null
    private var videoReloadGen = 0L
    private var stallWatchJob: Job? = null
    private var lastStallReloadKey: String? = null

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val searchResults = ConcurrentHashMap<String, List<Song>>()
    private val searchBrowseResults = ConcurrentHashMap<String, List<BrowseItem>>()
    private val songCache = ConcurrentHashMap<String, Song>()

    private var cachedRecents: Pair<Long, List<Song>>? = null
    private val recentsMutex = Mutex()
    private val RECENTS_CACHE_TTL_MS = 30_000L

    private var cachedQuickPicks: Pair<Long, List<Song>>? = null
    private val quickPicksMutex = Mutex()
    private val QUICK_PICKS_CACHE_TTL_MS = 60_000L

    private var cachedLiked: Pair<Long, List<Song>>? = null
    private var cachedLikedCookie: String? = null
    private var cachedLikedPage: YtMusicRepository.SongPage? = null
    private val likedMutex = Mutex()
    private val LIKED_CACHE_TTL_MS = 60_000L

    private var cachedHome: Pair<Long, com.music.bitchord.data.model.HomeFeed>? = null
    private val homeMutex = Mutex()
    private val HOME_CACHE_TTL_MS = 60_000L
    private val HOME_NETWORK_TIMEOUT_MS = 2_500L

    private var cachedPlaylistCards: Pair<Long, List<ShelfItem>>? = null
    private var cachedPlaylistCookie: String? = null
    private val playlistsMutex = Mutex()
    private val PLAYLISTS_CACHE_TTL_MS = 60_000L

    private class ExpiredBrowseContextException :
        IllegalArgumentException("Browse context expired; reopen the folder")

    private data class AutoBrowseContext(
        val page: YtMusicRepository.SongPage,
        val cookie: String?,
        val source: QueueSource,
    )

    private val autoBrowseContexts = LinkedHashMap<String, AutoBrowseContext>()

    private val boundedContextRegistry = ContextRegistry { snapshot ->
        scope.launch {
            val window = boundedContextWindow ?: return@launch
            if (snapshot.contextToken != boundedContextToken) return@launch
            window.extendTo(snapshot.songs.size)
            boundedContextRequest?.let { BoundedContextRequests.publish(it, snapshot) }
            player?.let(::saveBoundedContextSnapshot)
            scheduleBoundedContextTopUp()
        }
    }

    private var boundedContextWindow: QueueWindow? = null
    private var boundedContextToken: String? = null
    private var boundedContextSource: QueueSource? = null
    private var boundedContextRequest: BoundedContextRequests.Request? = null
    private var boundedCanonicalJob: Job? = null
    private var boundedContinuationJob: Job? = null
    private var boundedTopUpJob: Job? = null
    private var boundedEditState = BoundedQueueEditState()

    private val playbackSignal = MutableStateFlow(false)
    private fun notifyPlaybackSignal() {
        playbackSignal.value = player?.isPlaying == true
    }

    private var lastPositionSeconds = 0L
    private var trackSelectedAt: Long? = null
    private var audibleMediaId: String? = null
    private var consecutiveErrorSkips = 0
    private val recoveries = mutableMapOf<String, Int>()
    private var retryingMediaId: String? = null
    private var swappingMediaId: String? = null

    private var favoriteActionJob: Job? = null
    private var stationActionJob: Job? = null
    private var autoplayLoadJob: Job? = null
    private var preferredPrefetchRequest: List<String>? = null
    private var autoplaySeed: String? = null
    private var persistedQueueStart = 0
    private var repeatAllStash: List<MediaItem> = emptyList()
    private var repeatAllStashSeed: String? = null
    private var lastRepeatMode = Player.REPEAT_MODE_OFF
    private val sessionSongHistory = mutableListOf<Song>()
    private var autoplayAheadSeen = 0

    private val boundedContextCommand = SessionCommand(ACTION_START_BOUNDED_CONTEXT, Bundle.EMPTY)
    private val clearBoundedContextCommand = SessionCommand(ACTION_CLEAR_BOUNDED_CONTEXT, Bundle.EMPTY)
    private val favoriteCommand = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)
    private val autoplayCommand = SessionCommand(ACTION_TOGGLE_AUTOPLAY, Bundle.EMPTY)
    private val shuffleCommand = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
    private val startStationCommand = SessionCommand(ACTION_START_STATION, Bundle.EMPTY)
    private val setAudioTrackCommand = SessionCommand(ACTION_SET_AUDIO_TRACK, Bundle.EMPTY)
    private val beginRadioQueueCommand = SessionCommand(ACTION_BEGIN_RADIO_QUEUE, Bundle.EMPTY)
    private val commitRadioQueueCommand = SessionCommand(ACTION_COMMIT_RADIO_QUEUE, Bundle.EMPTY)
    private val swapVersionCommand = SessionCommand(ACTION_SWAP_VERSION, Bundle.EMPTY)
    private val queueDragCommand = SessionCommand(ACTION_QUEUE_DRAG, Bundle.EMPTY)
    private val queueMoveToUserCommand = SessionCommand(ACTION_QUEUE_MOVE_TO_USER, Bundle.EMPTY)
    private val queueReplayHistoryCommand = SessionCommand(ACTION_QUEUE_REPLAY_HISTORY, Bundle.EMPTY)
    private val queueMoveMutex = Mutex()
    private val queueRemoveUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_WITH_UNDO, Bundle.EMPTY)
    private val queueRemoveEntriesUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO, Bundle.EMPTY)
    private val queueClearUndoCommand = SessionCommand(ACTION_QUEUE_CLEAR_WITH_UNDO, Bundle.EMPTY)
    private val queueUndoCommand = SessionCommand(ACTION_QUEUE_UNDO, Bundle.EMPTY)

    private data class QueueUndoFingerprint(
        val player: ExoPlayer,
        val items: List<MediaItem>,
        val currentIndex: Int,
        val repeatMode: Int,
        val playWhenReady: Boolean,
        val contextToken: String?,
        val contextRegistryToken: String?,
        val contextVersion: Long?,
        val window: QueueWindowSnapshot?,
        val edits: BoundedQueueEditState,
        val source: QueueSource?,
    )

    private data class QueueUndoEdit(
        val token: String,
        val before: QueueUndoFingerprint,
        val positionMs: Long,
        val removedCurrent: Boolean,
        val after: QueueUndoFingerprint,
        val expiresAt: Long,
    )

    private data class QueueUndoRestoreBatch(val player: ExoPlayer, val items: List<MediaItem>, val index: Int) {
        var applying = true
        val settled = CompletableDeferred<Unit>()
        fun matches(active: ExoPlayer): Boolean = player === active &&
            active.currentMediaItemIndex == index && active.mediaItemCount == items.size &&
            items.indices.all { active.getMediaItemAt(it) === items[it] }
    }

    private var queueUndoEdit: QueueUndoEdit? = null
    private var queueUndoExpiryJob: Job? = null
    private var queueUndoRestoreBatch: QueueUndoRestoreBatch? = null
    private var queueUndoInvalidationRevision = 0L
    private var queueUndoMutationSettled: CompletableDeferred<Unit>? = null

    private val measuredBitrateCache = ConcurrentHashMap<String, Int>()
    private val measuringBitrate: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val manifestMimes = ConcurrentHashMap<String, String>()

    private val carControllers = mutableSetOf<MediaSession.ControllerInfo>()

    private val playbackListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            queueUndoMutationSettled?.complete(Unit)
            queueUndoRestoreBatch?.takeIf { it.matches(player as ExoPlayer) }?.settled?.complete(Unit)
            checkQueueUndoValidity()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            notifyPlaybackSignal()
            val exoPlayer = player ?: return
            if (isPlaying) {
                trackSelectedAt?.let {
                    TrackLog.d(
                        "BitChord",
                        "TIMING first audio: ${SystemClock.elapsedRealtime() - it}ms since track selected",
                        about = exoPlayer.currentMediaItem?.mediaId,
                    )
                    trackSelectedAt = null
                }
                audibleMediaId = exoPlayer.currentMediaItem?.mediaId
                consecutiveErrorSkips = 0
                registerCurrentPlay()
                prefetchAround(exoPlayer)
            } else {
                cancelPrefetch()
            }
            savePlaybackState(exoPlayer)
            publishWidgetState()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            publishWidgetState(playing = playWhenReady)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                invalidateQueueUndo()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            stallWatchJob?.cancel()
            stallWatchJob = null
            lastStallReloadKey = null
            invalidateQueueUndo()
            val exoPlayer = player ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                mediaItem?.mediaId != null &&
                mediaItem.mediaId == swappingMediaId
            ) {
                swappingMediaId = null
                return
            }

            onTrackBecameCurrent(
                mediaItem = mediaItem,
                previousEnded = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
                reason = reason,
            )
            if (!isQueueUndoRestoring(exoPlayer)) QueueCoordinator.consumePlayedUserQueue(exoPlayer)

            autoplayLoadJob?.cancel()
            autoplayLoadJob = null
            autoplaySeed = null
            loadAutoplayForCurrentTrack()
            refreshCustomLayouts()
        }

        override fun onPlayerError(error: PlaybackException) {
            val exoPlayer = player ?: return
            recoverFrom(error, exoPlayer)
        }

        override fun onPlaybackStateChanged(state: Int) {
            val exoPlayer = player
            if (state == Player.STATE_BUFFERING && exoPlayer?.playWhenReady == true) {
                startBufferingStallWatch(exoPlayer)
            } else {
                stallWatchJob?.cancel()
                stallWatchJob = null
                if (state == Player.STATE_READY) {
                    lastStallReloadKey = null
                }
            }
            if (state == Player.STATE_ENDED) {
                if (exoPlayer != null &&
                    exoPlayer.repeatMode == Player.REPEAT_MODE_OFF &&
                    !exoPlayer.hasNextMediaItem()
                ) {
                    // Clear play intent at the end of a non-looping queue so completed videos stay paused.
                    exoPlayer.playWhenReady = false
                }
                PlaybackTracker.onPlaybackFinished(lastPositionSeconds)
                lastPositionSeconds = 0
                refreshAutoplayIfQueueEmpty()
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            invalidateQueueUndo()
            val previous = lastRepeatMode
            lastRepeatMode = repeatMode
            when {
                repeatMode == Player.REPEAT_MODE_ALL -> {
                    stashAutoplayTracks()
                    if (boundedContextWindow != null) scheduleBoundedContextTopUp()
                }
                previous == Player.REPEAT_MODE_ALL -> restoreAutoplayTracks()
            }
            loadAutoplayForCurrentTrack()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val exoPlayer = player ?: return
            checkQueueUndoValidity()
            if (exoPlayer.isPlaying) prefetchAround(exoPlayer)
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                saveQueueSnapshot(exoPlayer)
                refreshCustomLayouts()
                refreshAutoplayIfQueueEmpty()
            }
        }
    }

    private val formatListener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            val hasFormatBitrate = (format.averageBitrate > 0) || (format.bitrate > 0)
            if (AppSettings.showNerdStats.value || hasFormatBitrate) {
                publishNerdStats()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Innertube.cookie == null) {
            Innertube.cookie = AuthStore(this).cookie
        }
        NerdStats.forgetLastSession()
        measuredBitrateCache.clear()
        manifestMimes.clear()
        songCache.clear()
        searchResults.clear()
        searchBrowseResults.clear()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.playback_channel_name)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification_logo) },
        )

        scope.launch {
            QueueShuffle.enabled.collectLatest { enabled ->
                refreshCustomLayouts()
                publishWidgetState()
                sessionPlayer?.onShuffleChanged(enabled)
            }
        }
        scope.launch {
            SignedIn.state(this@PlaybackService)
                .drop(1)
                .collectLatest {
                    refreshCustomLayouts()
                    publishWidgetState()
                }
        }
        scope.launch {
            LikeState.overrides
                .map { it[player?.currentMediaItem?.mediaId] }
                .distinctUntilChanged()
                .collectLatest {
                    refreshCustomLayouts()
                    publishWidgetState()
                }
        }

        val streamResolver = ResolvingDataSource.Resolver { dataSpec ->
            if (dataSpec.uri.scheme != "bitchord") {
                val scheme = dataSpec.uri.scheme
                val host = dataSpec.uri.host
                if ((scheme == "http" || scheme == "https") &&
                    host?.endsWith("googlevideo.com") == true &&
                    "User-Agent" !in dataSpec.httpRequestHeaders
                ) {
                    val headers = StreamResolver.mediaHeadersFor(dataSpec.uri.toString())
                    if (headers.isNotEmpty()) {
                        return@Resolver dataSpec.buildUpon()
                            .setHttpRequestHeaders(dataSpec.httpRequestHeaders + headers)
                            .build()
                    }
                }
                return@Resolver dataSpec
            }
            val mediaId = dataSpec.uri.getQueryParameter("v") ?: mediaIdIn(dataSpec.uri)
                ?: throw IOException("No stream id in ${dataSpec.uri}")
            val about = TrackLog.about(mediaId)
            val streamUrl = try {
                runBlocking(about) {
                    withTimeout(RESOLVE_TIMEOUT_MS) { StreamResolver.resolve(mediaId) }
                }
            } catch (e: TimeoutCancellationException) {
                throw IOException("Stream resolution timed out for $mediaId", e)
            }
            val manifestMime = manifestMimeForUrl(streamUrl)
            if (manifestMime != null) {
                manifestMimes[mediaId] = manifestMime
            } else {
                manifestMimes.remove(mediaId)
            }
            val headers = StreamResolver.mediaHeadersFor(streamUrl)
            NerdStats.recordSource(mediaId, "YouTube")
            dataSpec.buildUpon()
                .setUri(Uri.parse(streamUrl))
                .setHttpRequestHeaders(headers)
                .build()
        }

        val resolvingFactory = ResolvingDataSource.Factory(
            ChunkedDataSource.Factory(
                SabrDataSource.Factory(OkHttpDataSource.Factory(Http.client)),
                STREAM_CHUNK_BYTES,
            ),
        ) { dataSpec ->
            streamResolver.resolveDataSpec(dataSpec).also { resolved ->
                AudioCache.recordServed(dataSpec, resolved.uri.toString())
            }
        }
        val defaultDataSourceFactory = DefaultDataSource.Factory(this, resolvingFactory)
        AudioCache.setUpstream(defaultDataSourceFactory)
        val audioDelegate = DefaultMediaSourceFactory(
            AudioCache.playbackFactory(defaultDataSourceFactory),
        ).setLoadErrorHandlingPolicy(PermanentAwareLoadErrorPolicy())
        mediaSourceFactory = UnifiedMediaSourceFactory(scope, audioDelegate)
            .setLoadErrorHandlingPolicy(PermanentAwareLoadErrorPolicy())

        val exoPlayer = buildPlayer()
        player = exoPlayer
        MusicVideoEngine.attachServicePlayer(exoPlayer) { videoId ->
            reloadCurrentVideoStream(videoId)
        }
        applySettings(exoPlayer)
        observeSettings()

        val restored = restoreBoundedQueueOrLast(exoPlayer)
        if (restored) {
            publishWidgetState()
        } else {
            MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
        }
        lastRepeatMode = exoPlayer.repeatMode
        exoPlayer.addListener(playbackListener)
        exoPlayer.addAnalyticsListener(formatListener)
        if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
            loadAutoplayForCurrentTrack()
        }
        reportProgress()

        val wrapper = SessionPlayer(
            player = exoPlayer,
            onShuffleRequest = { toggleShuffleFromSession() },
            onStopRequest = {
                stopAndDismissNotification(
                    saveState = false,
                    stopService = !hasAppUiController(),
                )
            },
        )
        sessionPlayer = wrapper
        mediaSession = MediaLibrarySession.Builder(
            this,
            wrapper,
            MediaLibraryCallback(),
        )
            .setId(SESSION_ID)
            .setSessionActivity(sessionActivity())
            .setSessionExtras(transportSlotReservations())
            .build()
        refreshCustomLayouts()
    }

    private fun buildPlayer(): ExoPlayer = ExoPlayer.Builder(this)
        .setRenderersFactory(silenceSkippingRenderers())
        .setMediaSourceFactory(requireNotNull(mediaSourceFactory))
        .setLoadControl(farBufferingLoadControl())
        .setAudioAttributes(AUDIO_ATTRIBUTES, /* handleAudioFocus = */ true)
        .setHandleAudioBecomingNoisy(true)
        .setSeekParameters(SeekParameters.CLOSEST_SYNC)
        .setWakeMode(C.WAKE_MODE_NONE)
        .setMaxSeekToPreviousPositionMs(BACK_RESTARTS_AFTER_MS)
        .build()
        .apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !MusicVideoEngine.shouldEnableVideoTrack())
                .build()
        }

    private fun farBufferingLoadControl() = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            VIDEO_MIN_BUFFER_MS,
            VIDEO_MAX_BUFFER_MS,
            START_PLAYBACK_MS,
            RESUME_PLAYBACK_MS,
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .setBackBuffer(BACK_BUFFER_MS, true)
        .build()

    private fun silenceSkippingRenderers() = object : FfmpegFallbackRenderersFactory(this) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams || enableFloatOutput)
            .setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(
                    emptyArray<AudioProcessor>(),
                    SilenceSkippingAudioProcessor(
                        MIN_SILENCE_US,
                        SilenceSkippingAudioProcessor.DEFAULT_SILENCE_RETENTION_RATIO,
                        SilenceSkippingAudioProcessor.DEFAULT_MAX_SILENCE_TO_KEEP_DURATION_US,
                        SilenceSkippingAudioProcessor.DEFAULT_MIN_VOLUME_TO_KEEP_PERCENTAGE,
                        SilenceSkippingAudioProcessor.DEFAULT_SILENCE_THRESHOLD_LEVEL,
                    ),
                    SonicAudioProcessor(),
                ),
            )
            .build()
    }

    private fun syncSkipSilence(exoPlayer: ExoPlayer, desired: Boolean = AppSettings.skipSilence.value) {
        val isVideo = exoPlayer.currentMediaItem?.toSong()?.isVideo == true
        exoPlayer.skipSilenceEnabled = desired && !isVideo
    }

    private fun applySettings(player: ExoPlayer) {
        syncSkipSilence(player, AppSettings.skipSilence.value)
        player.setPlaybackSpeed(AppSettings.playbackSpeed.value)
        player.repeatMode = AppSettings.repeatMode.value
        QueueShuffle.setEnabled(AppSettings.shuffleEnabled.value)
        player.shuffleModeEnabled = false
    }

    private fun observeSettings() {
        scope.launch {
            AppSettings.autoplay.drop(1).collect { enabled -> applyAutoplayPreference(enabled) }
        }
        scope.launch {
            AppSettings.skipSilence.collect { on -> player?.let { syncSkipSilence(it, on) } }
        }
        scope.launch {
            AppSettings.playbackSpeed.collect { speed -> player?.setPlaybackSpeed(speed) }
        }
    }

    private fun transportSlotReservations() = Bundle().apply {
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
    }

    private fun sessionActivity(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun registerCurrentPlay() {
        val current = player?.currentMediaItem ?: return
        val song = current.toSong()
        PlaybackTracker.onPlaying(current.mediaId, preferWeb = song.isVideo)
        LocalWatchHistory.record(song)
        YtMusicRepository.invalidateHistoryCache()
    }

    private fun onTrackBecameCurrent(
        mediaItem: MediaItem?,
        previousEnded: Boolean,
        reason: Int,
    ) {
        val exoPlayer = player ?: return
        syncBoundedContextCursor(exoPlayer, mediaItem)
        syncSkipSilence(exoPlayer)
        if (boundedContextWindow != null) saveBoundedContextSnapshot(exoPlayer)
        NerdStats.onTrackTransition(mediaItem?.mediaId)
        measuredBitrateCache.clear()
        mediaItem?.let { AudioCache.notePlayed(it.toSong(), it.localConfiguration?.uri) }

        val expiredHistory = queueHistoryTrimCount(exoPlayer.currentMediaItemIndex)
        if (expiredHistory > 0 && !isQueueUndoRestoring(exoPlayer)) {
            if (boundedContextWindow != null) {
                exoPlayer.removeMediaItems(0, expiredHistory)
            } else if (exoPlayer.repeatMode == Player.REPEAT_MODE_ALL) {
                exoPlayer.rotateExpiredHistory(expiredHistory)
            } else {
                exoPlayer.removeMediaItems(0, expiredHistory)
            }
        }
        scheduleBoundedContextTopUp()

        val becameCurrent = mediaItem?.mediaId
        if (becameCurrent == null || becameCurrent != retryingMediaId) {
            recoveries.clear()
        }
        retryingMediaId = null
        trackSelectedAt = SystemClock.elapsedRealtime()
        mediaItem?.mediaId?.let(TrackLog::onTrackStarted)
        TrackLog.d(
            "BitChord",
            "TIMING track selected: ${mediaItem?.mediaId} (reason=$reason)",
            about = mediaItem?.mediaId,
        )

        PlaybackTracker.onTrackChanged(lastPositionSeconds)
        lastPositionSeconds = 0
        NerdStats.current.value = null

        if (exoPlayer.isPlaying) registerCurrentPlay()
        savePlaybackState(exoPlayer)
        prefetchAround(exoPlayer)
        publishWidgetState()
    }

    private fun isNetworkFault(error: PlaybackException): Boolean =
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
            AudioCache.isOffline()

    private fun recoverFrom(error: PlaybackException, player: ExoPlayer) {
        val item = player.currentMediaItem ?: return
        val mediaId = item.mediaId
        val uri = item.localConfiguration?.uri
        val position = player.currentPosition.coerceAtLeast(0L)
        val attempts = recoveries.getOrDefault(mediaId, 0) + 1
        recoveries[mediaId] = attempts
        TrackLog.w(
            "BitChord",
            "playback failed for $mediaId at ${position}ms (${error.errorCodeName}), attempt $attempts",
            error,
            about = mediaId,
        )
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
            restreamMissingLocalFile(player, item, uri, position)
        ) {
            return
        }
        if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
            replayAsManifest(player, item, uri, position)
        ) {
            return
        }
        val verdict = permanentReason(error)
        val givingUp = verdict != null || attempts > MAX_RECOVERIES
        val neverStarted = audibleMediaId != mediaId
        if (verdict != null) {
            TrackLog.w("BitChord", "$mediaId cannot be played: $verdict", about = mediaId)
        } else if (givingUp) {
            TrackLog.w("BitChord", "$mediaId has failed $attempts times; leaving it alone", about = mediaId)
        }
        NerdStats.clearDeclared(mediaId)
        val song = item.toSong()
        if (song.isVideo) {
            MusicVideoEngine.onPlaybackError(mediaId, error)
        }
        uri?.getQueryParameter("v")?.let { vid ->
            if (!isNetworkFault(error)) StreamResolver.forgetResolved(vid)
        }
        val networkFault = isNetworkFault(error)
        val mime = item.localConfiguration?.mimeType
        val isManifestItem = mime == MimeTypes.APPLICATION_M3U8 || mime == MimeTypes.APPLICATION_MPD
        scope.launch(TrackLog.about(mediaId)) {
            delay(RECOVERY_DELAY_MS)
            uri?.let { withContext(Dispatchers.IO) { AudioCache.discard(it, keepComplete = networkFault) } }
            if (givingUp) {
                skipReason(verdict, error, neverStarted, attempts)?.let { reason ->
                    withContext(Dispatchers.Main) { skipPastUnplayable(mediaId, reason) }
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                val live = this@PlaybackService.player ?: return@withContext
                if (live.currentMediaItem?.mediaId != mediaId) return@withContext
                retryingMediaId = mediaId
                if (song.isVideo && uri?.scheme == "bitchord") {
                    reloadCurrentVideoStream(mediaId, preservePositionMs = position)
                } else {
                    if (isManifestItem) {
                        live.seekToDefaultPosition(live.currentMediaItemIndex)
                    } else {
                        live.seekTo(live.currentMediaItemIndex, position)
                    }
                    live.prepare()
                }
            }
        }
    }

    private fun restreamMissingLocalFile(
        player: ExoPlayer,
        item: MediaItem,
        uri: Uri?,
        position: Long,
    ): Boolean {
        val scheme = uri?.scheme
        if (scheme != "file" && scheme != "content") return false
        val mediaId = item.mediaId
        Downloads.forgetMissing(mediaId)
        val restreamed = item.toSong().copy(localUri = null, localPath = null).toMediaItem()
        if (restreamed.localConfiguration?.uri == uri) return false
        recoveries.remove(mediaId)
        player.replaceMediaItem(player.currentMediaItemIndex, restreamed)
        player.seekTo(player.currentMediaItemIndex, position)
        player.prepare()
        return true
    }

    private fun manifestMimeForUrl(url: String): String? = when {
        url.startsWith("live-dash://", ignoreCase = true) ||
            url.contains(".mpd", ignoreCase = true) ||
            url.contains("/api/manifest/dash", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
        url.contains(".m3u8", ignoreCase = true) ||
            url.contains("mpegURL", ignoreCase = true) ||
            StreamResolver.isLiveUrl(url) -> MimeTypes.APPLICATION_M3U8
        else -> null
    }

    private fun replayAsManifest(
        player: ExoPlayer,
        item: MediaItem,
        uri: Uri?,
        position: Long,
    ): Boolean {
        val mediaId = item.mediaId
        if (item.localConfiguration?.mimeType != null) return false
        val mime = manifestMimes[mediaId] ?: return false
        val playbackUri = uri ?: return false
        val reopenedUri = playbackUri.buildUpon()
            .appendQueryParameter("manifest_reopen", "1")
            .build()
        TrackLog.w(
            "BitChord",
            "$mediaId was served a manifest through a progressive source; reopening it as $mime",
            about = mediaId,
        )
        recoveries.remove(mediaId)
        val declared = item.buildUpon()
            .setUri(reopenedUri)
            .setMimeType(mime)
            .build()
        scope.launch(TrackLog.about(mediaId)) {
            withContext(Dispatchers.IO) { AudioCache.discard(playbackUri) }
            withContext(Dispatchers.Main) {
                val live = this@PlaybackService.player ?: return@withContext
                if (live.currentMediaItem?.mediaId != mediaId) return@withContext
                live.replaceMediaItem(live.currentMediaItemIndex, declared)
                if (position > 0L) {
                    live.seekTo(live.currentMediaItemIndex, position)
                } else {
                    live.seekToDefaultPosition(live.currentMediaItemIndex)
                }
                live.prepare()
            }
        }
        return true
    }

    private fun skipReason(
        verdict: String?,
        error: PlaybackException,
        neverStarted: Boolean,
        attempts: Int,
    ): String? {
        if (verdict != null) return verdict
        if (!neverStarted) return null
        if (consecutiveErrorSkips >= MAX_CONSECUTIVE_SKIPS) return null
        consecutiveErrorSkips++
        return "failed to start after $attempts attempts (${error.errorCodeName})"
    }

    private fun skipPastUnplayable(mediaId: String, reason: String) {
        val exoPlayer = player ?: return
        if (exoPlayer.currentMediaItem?.mediaId != mediaId) return
        if (!exoPlayer.hasNextMediaItem()) {
            TrackLog.w("BitChord", "$reason — and nothing after it in the queue", about = mediaId)
            return
        }
        TrackLog.w("BitChord", "$reason — skipping to the next track", about = mediaId)
        exoPlayer.seekToNextMediaItem()
        exoPlayer.prepare()
    }

    private fun permanentReason(error: Throwable?): String? {
        var cause = error
        var depth = 0
        while (cause != null && depth++ < PERMANENT_CAUSE_DEPTH) {
            if (cause is StreamResolver.PermanentlyUnplayableException) {
                return cause.message ?: "This video cannot be played"
            }
            cause = cause.cause?.takeIf { it !== cause }
        }
        return null
    }

    private fun canLike(item: MediaItem?): Boolean =
        item != null && SignedIn.state(this).value

    private fun isLiked(item: MediaItem?): Boolean {
        val song = item?.toSong() ?: return false
        return LikeState.overrides.value[song.videoId] == LikeStatus.LIKE
    }

    private fun notificationButtons(): List<CommandButton> {
        val currentItem = player?.currentMediaItem
        val song = currentItem?.toSong()
        val isVideo = song?.isVideo == true || song?.isVideoOrigin == true
        val liked = isLiked(currentItem)
        val favorite = if (!canLike(currentItem)) null else {
            CommandButton.Builder(
                if (liked) CommandButton.ICON_THUMB_UP_FILLED else CommandButton.ICON_THUMB_UP_UNFILLED,
            )
                .setCustomIconResId(
                    if (liked) R.drawable.ic_notification_thumb_up_filled else R.drawable.ic_notification_thumb_up,
                )
                .setSessionCommand(favoriteCommand)
                .setDisplayName(if (liked) "Liked" else "Like")
                .build()
        }
        if (isVideo) return listOfNotNull(favorite)
        val shuffleEnabled = QueueShuffle.enabled.value
        val shuffle = CommandButton.Builder(
            if (shuffleEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
        )
            .setCustomIconResId(
                if (shuffleEnabled) R.drawable.ic_notification_shuffle else R.drawable.ic_notification_shuffle_off,
            )
            .setSessionCommand(shuffleCommand)
            .setDisplayName(if (shuffleEnabled) "Shuffle off" else "Shuffle on")
            .build()
        return listOfNotNull(favorite, shuffle)
    }

    private fun carButtons(): List<CommandButton> {
        val current = player?.currentMediaItem?.toSong()
        val station = current?.takeIf { it.canStartStation() }?.let {
            CommandButton.Builder(CommandButton.ICON_RADIO)
                .setSessionCommand(startStationCommand)
                .setDisplayName(getString(R.string.start_radio))
                .build()
        }
        return notificationButtons() + listOfNotNull(station)
    }

    private fun refreshCustomLayouts() {
        val session = mediaSession ?: return
        val buttons = if (carControllers.isEmpty()) notificationButtons() else carButtons()
        session.setCustomLayout(buttons)
        session.getMediaNotificationControllerInfo()?.let { session.setCustomLayout(it, buttons) }
    }

    private fun startStationFromSession() {
        val originalPlayer = player ?: return
        val currentItem = originalPlayer.currentMediaItem ?: return
        val seed = currentItem.toSong().takeIf { it.canStartStation() } ?: return
        val originalManualQueue = (0 until originalPlayer.mediaItemCount)
            .map { originalPlayer.getMediaItemAt(it) }
            .filterNot { it.fromAutoplay }
            .map { it.mediaId }

        stationActionJob?.cancel()
        stationActionJob = scope.launch {
            val radioSeed = seed.copy(radioName = seed.title)
            val related = loadAutoplayTracks(
                existing = listOf(radioSeed),
                seedSong = radioSeed,
                limit = INITIAL_STATION_TRACKS,
            ).getOrElse { return@launch }
            if (related.isEmpty()) return@launch

            val activePlayer = player ?: return@launch
            val activeManualQueue = (0 until activePlayer.mediaItemCount)
                .map { activePlayer.getMediaItemAt(it) }
                .filterNot { it.fromAutoplay }
                .map { it.mediaId }
            if (activePlayer.currentMediaItem?.mediaId != currentItem.mediaId ||
                activeManualQueue != originalManualQueue
            ) return@launch

            beginRadioQueue()
            val currentIndex = activePlayer.currentMediaItemIndex
            activePlayer.addMediaItems(currentIndex + 1, related.map { it.toMediaItem() })
            val oldTail = currentIndex + 1 + related.size
            if (oldTail < activePlayer.mediaItemCount) {
                activePlayer.removeMediaItems(oldTail, activePlayer.mediaItemCount)
            }
            if (currentIndex > 0) activePlayer.removeMediaItems(0, currentIndex)
            saveQueueSnapshotImmediately(activePlayer)
        }
    }

    private fun startBufferingStallWatch(exoPlayer: ExoPlayer) {
        if (stallWatchJob?.isActive == true) return
        val mediaItem = exoPlayer.currentMediaItem ?: return
        val videoId = mediaItem.mediaId
        if (videoId.isBlank() || mediaItem.localConfiguration?.uri?.scheme != "bitchord") return
        val startPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val reloadKey = "$videoId:${startPos / 5_000L}"
        if (lastStallReloadKey == reloadKey) return
        stallWatchJob = scope.launch {
            delay(10_000L)
            val current = player ?: return@launch
            if (current.playbackState != Player.STATE_BUFFERING || !current.playWhenReady) return@launch
            if (current.currentMediaItem?.mediaId != videoId) return@launch
            lastStallReloadKey = reloadKey
            TrackLog.w("PlaybackService", "video stall detected after 10s buffering for $videoId at ${startPos}ms; reloading fresh stream")
            StreamResolver.forgetResolved(videoId)
            MusicVideoEngine.invalidateStream(videoId)
            reloadCurrentVideoStream(videoId, preservePositionMs = current.currentPosition.coerceAtLeast(0L))
        }
    }

    private fun reloadCurrentVideoStream(videoId: String, preservePositionMs: Long? = null) {
        val activePlayer = player ?: return
        val index = activePlayer.currentMediaItemIndex
        if (index !in 0 until activePlayer.mediaItemCount) return
        val currentItem = activePlayer.currentMediaItem ?: return
        if (currentItem.mediaId != videoId) return
        val currentUri = currentItem.localConfiguration?.uri ?: return
        if (currentUri.scheme != "bitchord") return
        val rebuiltUri = currentUri.buildUpon().clearQuery().apply {
            currentUri.queryParameterNames
                .filterNot { it == "vq" }
                .forEach { key ->
                    currentUri.getQueryParameters(key).forEach { value ->
                        appendQueryParameter(key, value)
                    }
                }
            appendQueryParameter("vq", (++videoReloadGen).toString())
        }.build()
        val updatedItem = currentItem.buildUpon().setUri(rebuiltUri).build()
        val liveNow = activePlayer.isCurrentMediaItemLive
        val pos = preservePositionMs ?: activePlayer.currentPosition.coerceAtLeast(0L)
        val wasPlaying = activePlayer.playWhenReady && activePlayer.playbackState != Player.STATE_ENDED
        swappingMediaId = videoId
        activePlayer.replaceMediaItem(index, updatedItem)
        if (liveNow) {
            activePlayer.seekToDefaultPosition(index)
        } else {
            activePlayer.seekTo(index, pos)
        }
        activePlayer.playWhenReady = wasPlaying
        activePlayer.prepare()
    }

    private fun switchCurrentAudioTrack(args: Bundle) {
        val activePlayer = player ?: return
        val index = activePlayer.currentMediaItemIndex
        if (index !in 0 until activePlayer.mediaItemCount) return
        val song = activePlayer.currentMediaItem?.toSong() ?: return
        val requestedVideoId = args.getString("videoId")?.takeIf { it.isNotBlank() } ?: song.videoId
        if (requestedVideoId != song.videoId) return
        val trackId = args.getString(EXTRA_AUDIO_TRACK_ID)?.takeIf { it.isNotBlank() }
        com.music.bitchord.data.innertube.MorpheStreamResolver.setPreferredAudioTrack(song.videoId, trackId)
        StreamResolver.forgetResolved(song.videoId)
        MusicVideoEngine.invalidateStream(song.videoId)
        val baseItem = song.toDirectYouTubeMediaItem()
        val baseUri = baseItem.localConfiguration?.uri
        val updatedUri = baseUri?.buildUpon()?.apply {
            if (trackId != null) appendQueryParameter("lang", trackId)
            appendQueryParameter("vq", (++videoReloadGen).toString())
        }?.build() ?: baseUri
        val finalItem = baseItem.buildUpon().setUri(updatedUri).build()
        val position = activePlayer.currentPosition
        val wasPlaying = activePlayer.playWhenReady && activePlayer.playbackState != Player.STATE_ENDED
        swappingMediaId = song.videoId
        activePlayer.replaceMediaItem(index, finalItem)
        activePlayer.seekTo(index, position)
        activePlayer.playWhenReady = wasPlaying
        activePlayer.prepare()
        refreshCustomLayouts()
    }

    private fun queueUndoFingerprint(): QueueUndoFingerprint? {
        val raw = player ?: return null
        val context = boundedContextRegistry.snapshot()
        return QueueUndoFingerprint(
            player = raw,
            items = (0 until raw.mediaItemCount).map(raw::getMediaItemAt),
            currentIndex = raw.currentMediaItemIndex,
            repeatMode = raw.repeatMode,
            playWhenReady = raw.playWhenReady,
            contextToken = boundedContextToken,
            contextRegistryToken = context?.contextToken,
            contextVersion = context?.version,
            window = boundedContextWindow?.snapshot(),
            edits = boundedEditState,
            source = boundedContextSource,
        )
    }

    private fun invalidateQueueUndo() {
        queueUndoInvalidationRevision++
        queueUndoEdit = null
        queueUndoExpiryJob?.cancel()
        queueUndoExpiryJob = null
        QueueScreenUndo.clear()
    }

    private fun checkQueueUndoValidity() {
        val edit = queueUndoEdit ?: return
        if (SystemClock.elapsedRealtime() >= edit.expiresAt || queueUndoFingerprint() != edit.after) {
            invalidateQueueUndo()
        }
    }

    private fun isQueueUndoRestoring(raw: ExoPlayer): Boolean = queueUndoRestoreBatch?.let {
        it.player === raw && (it.applying || it.matches(raw))
    } == true

    private suspend fun settleQueueUndoEdit(): Boolean = true

    private fun queueEntryIdentities(args: Bundle): List<QueueEntryIdentity>? {
        val mediaIds = args.getStringArrayList(EXTRA_QUEUE_BULK_MEDIA_IDS) ?: return null
        val entryIds = args.getStringArrayList(EXTRA_QUEUE_BULK_ENTRY_IDS) ?: return null
        val hasEntryIds = args.getBooleanArray(EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT) ?: return null
        val occurrences = args.getIntArray(EXTRA_QUEUE_BULK_OCCURRENCES) ?: return null
        if (mediaIds.isEmpty() || mediaIds.size != entryIds.size ||
            mediaIds.size != hasEntryIds.size || mediaIds.size != occurrences.size
        ) return null
        if (mediaIds.indices.any {
                mediaIds[it].isBlank() || occurrences[it] < 0 ||
                    (hasEntryIds[it] && entryIds[it].isEmpty()) ||
                    (!hasEntryIds[it] && entryIds[it].isNotEmpty())
            }
        ) return null
        return mediaIds.indices.map { index ->
            QueueEntryIdentity(
                mediaIds[index],
                entryIds[index].takeIf { hasEntryIds[index] },
                occurrences[index],
            )
        }
    }

    private fun resolveQueueEntryIndices(
        before: QueueUndoFingerprint,
        identities: List<QueueEntryIdentity>,
        window: QueueWindow?,
    ): List<Int> {
        val candidates = HashMap<Pair<String, String?>, MutableList<Int>>()
        before.items.forEachIndexed { index, item ->
            candidates.getOrPut(item.mediaId to item.queueEntryId) { mutableListOf() } += index
        }
        val requested = HashSet<QueueEntryIdentity>()
        val indices = mutableListOf<Int>()
        identities.forEach { identity ->
            if (!requested.add(identity)) return@forEach
            val index = candidates[identity.mediaId to identity.queueEntryId]?.getOrNull(identity.occurrence)
                ?: return@forEach
            val item = before.items[index]
            if (index > before.currentIndex && item.queueTier == QueueTier.CONTEXT) {
                val canonicalIndex = item.canonicalIndex
                val cycleId = item.contextCycleId
                if (window == null || canonicalIndex == null || cycleId == null ||
                    !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))
                ) return@forEach
            }
            indices += index
        }
        return indices.sorted()
    }

    private fun sameQueueUndoRoute(
        before: QueueUndoFingerprint,
        current: QueueUndoFingerprint,
    ): Boolean = before.player === current.player &&
        before.contextToken == current.contextToken &&
        before.contextRegistryToken == current.contextRegistryToken &&
        before.source == current.source

    private suspend fun finishQueueUndoRemoval(
        before: QueueUndoFingerprint,
        raw: ExoPlayer,
        oldPosition: Long,
        removedCurrent: Boolean,
        mutationSettled: CompletableDeferred<Unit>,
        removedCount: Int,
        messageForCount: (Int) -> String,
    ): Boolean {
        saveQueueSnapshotImmediately(raw)
        val synchronousAfter = queueUndoFingerprint() ?: return true
        val settlingRevision = queueUndoInvalidationRevision
        boundedTopUpJob?.join()
        val settled = withTimeoutOrNull(1_000L) { mutationSettled.await(); true } ?: false
        if (queueUndoMutationSettled === mutationSettled) queueUndoMutationSettled = null
        if (!settled) return true
        delay(1L)
        val after = queueUndoFingerprint() ?: return true
        if (queueUndoInvalidationRevision != settlingRevision ||
            after != synchronousAfter.copy(items = after.items, window = after.window, edits = after.edits) ||
            after.edits.contextGeneration != synchronousAfter.edits.contextGeneration ||
            !isQueueUndoSubsequence(synchronousAfter.items, after.items)
        ) return true
        val token = UUID.randomUUID().toString()
        val edit = QueueUndoEdit(
            token, before, oldPosition, removedCurrent, after,
            SystemClock.elapsedRealtime() + 4_500L,
        )
        queueUndoEdit = edit
        QueueScreenUndo.publish(QueueUndoNotice(token, messageForCount(removedCount)))
        queueUndoExpiryJob = scope.launch {
            while (queueUndoEdit === edit) {
                delay(minOf(100L, (edit.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1L)))
                checkQueueUndoValidity()
            }
        }
        return true
    }

    private suspend fun removeQueueEntriesWithUndo(args: Bundle): Boolean {
        val requested = queueUndoFingerprint() ?: return false
        val identities = queueEntryIdentities(args) ?: return false
        if (!settleQueueUndoEdit()) return false
        val before = queueUndoFingerprint() ?: return false
        if (!sameQueueUndoRoute(requested, before)) return false
        if (before.window != null &&
            (before.contextToken != before.contextRegistryToken || boundedContextWindow == null)
        ) return false

        val contextWindow = before.window?.let { QueueWindow.restore(it) }
        val indices = resolveQueueEntryIndices(before, identities, contextWindow)
        if (indices.isEmpty()) return false
        val raw = before.player
        val oldPosition = raw.currentPosition.coerceAtLeast(0L)
        val removedCurrent = before.currentIndex in indices
        invalidateQueueUndo()
        boundedContextWindow = contextWindow
        val mutationSettled = CompletableDeferred<Unit>()
        queueUndoMutationSettled = mutationSettled
        try {
            var end = indices.size
            while (end > 0) {
                var start = end - 1
                while (start > 0 && indices[start - 1] == indices[start] - 1) start--
                raw.removeMediaItems(indices[start], indices[end - 1] + 1)
                end = start
            }
        } catch (error: Exception) {
            queueUndoMutationSettled = null
            boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
            throw error
        }
        val removedCount = before.items.size - raw.mediaItemCount
        if (removedCount <= 0) {
            queueUndoMutationSettled = null
            boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
            return false
        }
        return finishQueueUndoRemoval(
            before = before,
            raw = raw,
            oldPosition = oldPosition,
            removedCurrent = removedCurrent,
            mutationSettled = mutationSettled,
            removedCount = removedCount,
            messageForCount = { count -> resources.getQuantityString(R.plurals.queue_removed_count, count, count) },
        )
    }

    private suspend fun removeQueueWithUndo(args: Bundle, clear: Boolean): Boolean {
        val requested = queueUndoFingerprint() ?: return false
        val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
        if (!clear) {
            val item = requested.items.getOrNull(requestedIndex) ?: return false
            if (item.mediaId != args.getString(EXTRA_QUEUE_MOVE_MEDIA) ||
                item.queueEntryId != args.getString(EXTRA_QUEUE_MOVE_ENTRY)
            ) return false
        }
        if (!settleQueueUndoEdit() || queueUndoFingerprint() != requested) return false
        val before = queueUndoFingerprint() ?: return false
        if (before.window != null && before.contextToken != before.contextRegistryToken) return false
        val raw = before.player
        val indices = if (clear) {
            (before.currentIndex + 1 until before.items.size).filter {
                before.items[it].queueTier == QueueTier.USER_QUEUE
            }
        } else listOf(requestedIndex)
        if (indices.isEmpty()) return false
        val oldPosition = raw.currentPosition.coerceAtLeast(0L)
        val removedCurrent = before.currentIndex in indices
        invalidateQueueUndo()
        val mutationSettled = CompletableDeferred<Unit>()
        queueUndoMutationSettled = mutationSettled
        try {
            if (clear) QueueCoordinator.clearUserQueue(raw) else raw.removeMediaItem(requestedIndex)
        } catch (error: Exception) {
            queueUndoMutationSettled = null
            throw error
        }
        if (raw.mediaItemCount == before.items.size) {
            queueUndoMutationSettled = null
            boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
            return false
        }
        val removedCount = before.items.size - raw.mediaItemCount
        return finishQueueUndoRemoval(
            before = before,
            raw = raw,
            oldPosition = oldPosition,
            removedCurrent = removedCurrent,
            mutationSettled = mutationSettled,
            removedCount = removedCount,
            messageForCount = {
                if (clear) getString(R.string.queue_cleared)
                else getString(
                    R.string.queue_removed_song,
                    before.items[requestedIndex].mediaMetadata.title?.toString().orEmpty(),
                )
            },
        )
    }

    private fun isQueueUndoSubsequence(held: List<MediaItem>, original: List<MediaItem>): Boolean {
        var next = 0
        original.forEach { if (next < held.size && held[next] === it) next++ }
        return next == held.size
    }

    private suspend fun undoQueueEdit(args: Bundle): Boolean {
        checkQueueUndoValidity()
        val edit = queueUndoEdit ?: return false
        if (args.getString(EXTRA_QUEUE_UNDO_TOKEN) != edit.token) return false
        checkQueueUndoValidity()
        if (queueUndoEdit !== edit) return false
        val raw = player ?: return false
        val before = edit.before
        val restoredWindow = before.window?.let { QueueWindow.restore(it) }
        val reinsertOnly = !edit.removedCurrent && isQueueUndoSubsequence(edit.after.items, before.items)
        val position = if (edit.removedCurrent) edit.positionMs else raw.currentPosition.coerceAtLeast(0L)
        invalidateQueueUndo()
        boundedTopUpJob?.cancel()
        boundedTopUpJob = null
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        boundedContextWindow = restoredWindow
        boundedEditState = before.edits
        val batch = QueueUndoRestoreBatch(raw, before.items, before.currentIndex)
        queueUndoRestoreBatch = batch
        try {
            if (reinsertOnly) {
                var index = 0
                while (index < before.items.size) {
                    if (index < raw.mediaItemCount && raw.getMediaItemAt(index) === before.items[index]) {
                        index++
                    } else {
                        val start = index
                        val nextHeld = if (index < raw.mediaItemCount) raw.getMediaItemAt(index) else null
                        while (index < before.items.size && before.items[index] !== nextHeld) index++
                        raw.addMediaItems(start, before.items.subList(start, index))
                    }
                }
            } else {
                raw.setMediaItems(before.items, before.currentIndex, position)
                raw.prepare()
                raw.playWhenReady = before.playWhenReady
            }
            batch.applying = false
            val settled = withTimeoutOrNull(1_000L) { batch.settled.await(); true } ?: false
            if (!settled) return false
            if (!batch.matches(raw) || player !== raw) return false
            saveQueueSnapshotImmediately(raw)
            return true
        } finally {
            if (queueUndoRestoreBatch === batch) queueUndoRestoreBatch = null
        }
    }

    private suspend fun replayFromHistory(args: Bundle): Boolean {
        val before = sessionPlayer ?: return false
        val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
        val entryId = args.getString(EXTRA_QUEUE_MOVE_ENTRY)
        val mediaId = args.getString(EXTRA_QUEUE_MOVE_MEDIA)
        val candidates = (0 until before.mediaItemCount).filter { index ->
            val candidate = before.getMediaItemAt(index)
            candidate.mediaId == mediaId && candidate.queueEntryId == entryId
        }
        val originalIndex = if (entryId != null) {
            candidates.singleOrNull() ?: candidates.firstOrNull { it == requestedIndex }
        } else candidates.firstOrNull { it == requestedIndex }
        if (originalIndex == null || originalIndex >= before.currentMediaItemIndex) return false
        val original = before.getMediaItemAt(originalIndex)
        if (boundedContextWindow != null && original.queueTier == QueueTier.CONTEXT) return false
        if (!before.replayFromHistory(originalIndex)) return false
        player?.let(::saveQueueSnapshotImmediately)
        return true
    }

    private suspend fun moveQueueEntryToUser(args: Bundle): Boolean {
        val before = sessionPlayer ?: return false
        val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
        val entryId = args.getString(EXTRA_QUEUE_MOVE_ENTRY)
        val mediaId = args.getString(EXTRA_QUEUE_MOVE_MEDIA)
        val candidates = (0 until before.mediaItemCount).filter { index ->
            val candidate = before.getMediaItemAt(index)
            candidate.mediaId == mediaId && candidate.queueEntryId == entryId
        }
        val originalIndex = if (entryId != null) {
            candidates.singleOrNull() ?: candidates.firstOrNull { it == requestedIndex }
        } else candidates.firstOrNull { it == requestedIndex }
        if (originalIndex == null || originalIndex == before.currentMediaItemIndex) return false
        val original = before.getMediaItemAt(originalIndex)
        val wasHistory = originalIndex < before.currentMediaItemIndex
        val activePlayer = player ?: return false
        if (originalIndex == activePlayer.currentMediaItemIndex ||
            (originalIndex < activePlayer.currentMediaItemIndex) != wasHistory
        ) return false
        val timeline = (0 until activePlayer.mediaItemCount).map { activePlayer.getMediaItemAt(it).toSong() }
        val insertion = QueueCoordinator.findUserQueueInsertionIndex(
            timeline = timeline,
            currentIndex = activePlayer.currentMediaItemIndex,
            isNext = AppSettings.swipeToPlayNext.value,
        )
        val target = if (originalIndex < insertion) insertion - 1 else insertion
        if (original.queueTier == QueueTier.USER_QUEUE && originalIndex == target) return false
        val window = boundedContextWindow
        if (!wasHistory && original.queueTier == QueueTier.CONTEXT && window != null) {
            if (boundedContextToken == null ||
                boundedContextRegistry.snapshot()?.contextToken != boundedContextToken
            ) return false
            val canonicalIndex = original.canonicalIndex ?: return false
            val cycleId = original.contextCycleId ?: return false
            val excluded = window.snapshot().excludedEntries
            val lastPlannedOccurrence = cycleId > window.cycleId &&
                (0 until window.canonicalSize).none { index ->
                    index != canonicalIndex && QueueWindowEntry(index, cycleId) !in excluded
                }
            if (!lastPlannedOccurrence && !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))) {
                return false
            }
        }
        activePlayer.replaceMediaItem(
            originalIndex,
            QueueShuffle.withQueueMetadata(original, newTier = QueueTier.USER_QUEUE),
        )
        if (originalIndex != target) activePlayer.moveMediaItem(originalIndex, target)
        if (originalIndex == target) {
            val entryIdNonNull = original.queueEntryId
            if (entryIdNonNull != null) {
                mediaSession?.let { session ->
                    val extras = Bundle(session.sessionExtras)
                    val revision = extras.getLong(EXTRA_QUEUE_REFRESH_REVISION, 0L) + 1L
                    extras.putLong(EXTRA_QUEUE_REFRESH_REVISION, revision)
                    extras.putString(EXTRA_QUEUE_REFRESH_ENTRY_ID, entryIdNonNull)
                    extras.putString(EXTRA_QUEUE_REFRESH_MEDIA_ID, original.mediaId)
                    extras.putString(EXTRA_QUEUE_REFRESH_TIER, QueueTier.USER_QUEUE.name)
                    session.setSessionExtras(extras)
                }
            }
        }
        saveQueueSnapshotImmediately(activePlayer)
        return true
    }

    private fun toggleShuffleFromSession() {
        val window = boundedContextWindow
        if (window != null) {
            val target = !(boundedEditState.desiredShuffle ?: window.isShuffleEnabled)
            boundedEditState = BoundedQueueEdits.requestShuffle(boundedEditState, desiredShuffle = target)
            applyDeferredBoundedQueueEdit()
            return
        }
        player?.let(QueueShuffle::toggle)
        refreshCustomLayouts()
    }

    private fun applyDeferredBoundedQueueEdit() {
        val exoPlayer = player ?: return
        val window = boundedContextWindow ?: return
        val settlement = BoundedQueueEdits.settle(boundedEditState, boundedEditState.contextGeneration)
        val edit = settlement.edit ?: return
        boundedEditState = settlement.state
        boundedContextAnchor(exoPlayer)?.let { anchor ->
            if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
        }
        if (edit.desiredShuffle != null) {
            window.setShuffle(edit.desiredShuffle, shuffleSeed = Random.nextLong())
            QueueShuffle.setEnabled(edit.desiredShuffle)
            AppSettings.setShuffleEnabled(edit.desiredShuffle)
            replaceBoundedUpcoming(exoPlayer, window)
        }
        if (edit.refresh) replaceBoundedUpcoming(exoPlayer, window)
        if (edit.topUp) applyBoundedContextTopUp()
        refreshCustomLayouts()
    }

    private fun replaceBoundedUpcoming(exoPlayer: ExoPlayer, window: QueueWindow) {
        val snapshot = boundedContextRegistry.snapshot() ?: return
        if (snapshot.contextToken != boundedContextToken) return
        window.extendTo(snapshot.songs.size)
        val from = exoPlayer.currentMediaItemIndex + 1
        if (from < 0) return
        val existing = (from until exoPlayer.mediaItemCount).map(exoPlayer::getMediaItemAt)
        val users = existing.filter { it.queueTier == QueueTier.USER_QUEUE }
        val autoplay = existing.filter { it.queueTier == QueueTier.AUTOPLAY }
        val existingContext = existing.filter { it.queueTier == QueueTier.CONTEXT }
            .associateBy { QueueWindowEntry(it.canonicalIndex ?: -1, it.contextCycleId ?: window.cycleId) }
        val context = BoundedQueuePlanner.physicalUpcoming(
            window = window,
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
                BoundedQueuePlanner.canRepeat(snapshot.continuationState),
        ).map { entry ->
            existingContext[entry] ?: boundedMediaItem(
                snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId,
            )
        }
        QueueShuffle.replaceChanged(exoPlayer, from, exoPlayer.mediaItemCount, users + context + autoplay)
    }

    private fun startBoundedContext(args: Bundle) {
        val requestToken = args.getString(EXTRA_BOUNDED_CONTEXT_SONGS) ?: return
        val request = BoundedContextRequests.take(requestToken) ?: return
        val result = prepareBoundedContext(request) ?: return
        val exoPlayer = player ?: return
        exoPlayer.setMediaItems(result.mediaItems, result.startIndex, result.startPositionMs)
        saveBoundedContextSnapshot(exoPlayer)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    private fun prepareBoundedContext(
        request: BoundedContextRequests.Request,
    ): MediaSession.MediaItemsWithStartPosition? {
        val exoPlayer = player ?: return null
        BoundedContextPersistence.clearImmediately()
        boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
        val source = request.source
        val requestedSongs = request.songs.map {
            it.copy(
                queueTier = QueueTier.CONTEXT,
                playbackSource = source.title,
                playbackSourceType = source.type,
                playbackSourceId = source.id,
            )
        }
        if (requestedSongs.isEmpty()) return null
        val requestedIndex = request.startIndex.coerceIn(requestedSongs.indices)
        val selectedKey = requestedSongs[requestedIndex].contextEntryKey()
        val contextToken = "${source.type.name}:${source.id.orEmpty()}:${UUID.randomUUID()}"
        val registered = boundedContextRegistry.register(
            contextToken = contextToken,
            sourceKey = "${source.type.name}:${source.id.orEmpty()}",
            browseId = source.id,
            songs = requestedSongs,
            continuationToken = request.continuationToken,
        )
        val selectedIndex = registered.songs.indexOfFirst { it.contextEntryKey() == selectedKey }.takeIf { it >= 0 } ?: 0
        val window = QueueWindow(registered.songs.size, shuffleSeed = Random.nextLong())
            .startAt(selectedIndex, request.shuffle)

        boundedContinuationJob?.cancel()
        boundedContextWindow = window
        boundedContextToken = contextToken
        boundedContextSource = source
        boundedContextRequest = request
        BoundedContextRequests.publish(request, registered)

        val currentIndex = exoPlayer.currentMediaItemIndex
        val upcoming = if (currentIndex in 0 until exoPlayer.mediaItemCount) {
            (currentIndex + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
        } else emptyList()
        val userQueue = upcoming.filter { it.queueTier == QueueTier.USER_QUEUE }.map(MediaItem::toSong)
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
        val plan = BoundedQueuePlanner.buildInitialPlan(
            contextSnapshot = registered,
            selectedIndex = selectedIndex,
            queueWindow = window,
            preservedUserQueue = userQueue,
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
        )

        boundedCanonicalJob?.cancel()
        QueueShuffle.clearCanonicalContext()
        boundedCanonicalJob = scope.launch(Dispatchers.Default) {
            val canonicalItems = registered.songs.mapIndexed { index, song ->
                val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
                QueueShuffle.withQueueMetadata(
                    canonical.toMediaItem(),
                    newEntryId = canonical.queueEntryId,
                    newCanonicalIndex = index,
                    newTier = QueueTier.CONTEXT,
                )
            }
            if (isActive) QueueShuffle.setCanonicalContext(canonicalItems)
        }

        val items = boundedMediaItems(plan, window)
        startBoundedContinuationLoading(contextToken)
        return MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(items), plan.history.size.coerceIn(items.indices), 0L,
        )
    }

    private fun clearBoundedContext() {
        boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
        boundedContextRequest?.handoffToken?.let(BoundedContextRequests::discard)
        boundedCanonicalJob?.cancel()
        boundedCanonicalJob = null
        boundedContinuationJob?.cancel()
        boundedContinuationJob = null
        boundedTopUpJob?.cancel()
        boundedTopUpJob = null
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        boundedContextRegistry.register(
            contextToken = "cleared:${UUID.randomUUID()}",
            sourceKey = "cleared",
            browseId = null,
            songs = emptyList(),
            continuationToken = null,
        )
        BoundedContextPersistence.clearImmediately()
        boundedContextWindow = null
        boundedContextToken = null
        boundedContextSource = null
        boundedContextRequest = null
        QueueShuffle.clearCanonicalContext()
    }

    private fun startBoundedContinuationLoading(contextToken: String) {
        boundedContinuationJob?.cancel()
        boundedContinuationJob = scope.launch {
            var failures = 0
            while (isActive && boundedContextToken == contextToken) {
                val request = boundedContextRegistry.claimContinuation(contextToken) ?: return@launch
                val page = withContext(Dispatchers.IO) {
                    YtMusicRepository.moreSongs(request.continuationToken).getOrNull()
                }
                if (page == null) {
                    boundedContextRegistry.fail(request)
                    if (++failures > BOUNDED_CONTINUATION_RETRIES_MS.size) {
                        boundedContextRequest?.handoffToken?.let(BoundedContextRequests::release)
                        return@launch
                    }
                    delay(BOUNDED_CONTINUATION_RETRIES_MS[failures - 1])
                    continue
                }
                failures = 0
                val source = boundedContextSource
                val songs = page.songs.map { song ->
                    if (source == null) song else song.copy(
                        queueTier = QueueTier.CONTEXT,
                        playbackSource = source.title,
                        playbackSourceType = source.type,
                        playbackSourceId = source.id,
                    )
                }
                val result = boundedContextRegistry.complete(
                    request,
                    ContinuationPage(songs = songs, continuationToken = page.continuation),
                )
                if (result.status != ContinuationResultStatus.COMPLETED) return@launch
            }
        }
    }

    private fun scheduleBoundedContextTopUp() {
        if (player?.let(::isQueueUndoRestoring) == true) return
        if (boundedContextWindow == null || boundedContextToken == null) return
        boundedEditState = BoundedQueueEdits.requestTopUp(boundedEditState)
        if (boundedTopUpJob?.isActive == true) return
        boundedTopUpJob = scope.launch {
            applyBoundedContextTopUp()
            boundedEditState = boundedEditState.copy(topUpPending = false)
        }
    }

    private fun applyBoundedContextTopUp() {
        val exoPlayer = player ?: return
        val window = boundedContextWindow ?: return
        val snapshot = boundedContextRegistry.snapshot() ?: return
        if (snapshot.contextToken != boundedContextToken) return
        window.extendTo(snapshot.songs.size)
        val currentIndex = boundedContextAnchor(exoPlayer) ?: window.currentCanonicalIndex ?: return
        if (window.currentCanonicalIndex != currentIndex) window.jumpTo(currentIndex)
        val now = exoPlayer.currentMediaItemIndex
        val afterCurrent = if (now in 0 until exoPlayer.mediaItemCount) {
            (now + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
        } else emptyList()
        val existingEntries = afterCurrent
            .filter { it.queueTier == QueueTier.CONTEXT }
            .mapNotNull { item ->
                val canonicalIndex = QueueShuffle.getCanonicalIndex(item) ?: return@mapNotNull null
                QueueWindowEntry(canonicalIndex, item.contextCycleId ?: window.cycleId)
            }
        val repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
            BoundedQueuePlanner.canRepeat(snapshot.continuationState)
        val additions = BoundedQueuePlanner.topUpEntries(window, existingEntries, repeatAll)
        if (additions.isEmpty()) return
        val autoplayIndex = (now + 1 until exoPlayer.mediaItemCount)
            .firstOrNull { exoPlayer.getMediaItemAt(it).queueTier == QueueTier.AUTOPLAY }
            ?: exoPlayer.mediaItemCount
        val items = additions.map { entry ->
            boundedMediaItem(snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
        }
        exoPlayer.addMediaItems(autoplayIndex, items)
    }

    private fun boundedContextAnchor(exoPlayer: ExoPlayer): Int? {
        val current = exoPlayer.currentMediaItem
        if (current?.queueTier == QueueTier.CONTEXT) {
            QueueShuffle.getCanonicalIndex(current)?.let { return it }
        }
        for (index in exoPlayer.currentMediaItemIndex - 1 downTo 0) {
            val item = exoPlayer.getMediaItemAt(index)
            if (item.queueTier == QueueTier.CONTEXT) {
                QueueShuffle.getCanonicalIndex(item)?.let { return it }
            }
        }
        return null
    }

    private fun syncBoundedContextCursor(exoPlayer: ExoPlayer, mediaItem: MediaItem?) {
        if (isQueueUndoRestoring(exoPlayer)) return
        val window = boundedContextWindow ?: return
        if (mediaItem?.queueTier != QueueTier.CONTEXT) return
        val canonicalIndex = QueueShuffle.getCanonicalIndex(mediaItem) ?: return
        val cycle = mediaItem.contextCycleId
        if (cycle != null) window.commit(QueueWindowEntry(canonicalIndex, cycle))
        else if (window.currentCanonicalIndex != canonicalIndex) window.jumpTo(canonicalIndex)
    }

    private fun boundedMediaItems(plan: BoundedContextPlan, window: QueueWindow): List<MediaItem> {
        val canonical = plan.canonicalContext
        val history = plan.history.map { song ->
            boundedMediaItem(song, canonical.indexOfFirst { it.contextEntryKey() == song.contextEntryKey() }, window.cycleId)
        }
        val current = boundedMediaItem(plan.current, plan.currentCanonicalIndex, window.cycleId)
        val user = plan.userQueue.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
        val context = plan.contextUpcoming.map { entry ->
            boundedMediaItem(canonical[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
        }
        val autoplay = plan.autoplay.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
        return history + listOf(current) + user + context + autoplay
    }

    private fun boundedMediaItem(song: Song, canonicalIndex: Int, cycleId: Long): MediaItem {
        val entry = song.copy(queueTier = QueueTier.CONTEXT, queueEntryId = "window:${UUID.randomUUID()}")
        return QueueShuffle.withQueueMetadata(
            entry.toMediaItem(),
            newEntryId = entry.queueEntryId,
            newCanonicalIndex = canonicalIndex,
            newTier = QueueTier.CONTEXT,
            newContextCycleId = cycleId,
        )
    }

    private fun applyAutoplayPreference(enabled: Boolean) {
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        if (enabled) {
            loadAutoplayForCurrentTrack()
        } else {
            dropAutoplayTracksFromQueue()
            repeatAllStash = emptyList()
            repeatAllStashSeed = null
        }
        refreshCustomLayouts()
    }

    private fun toggleAutoplayFromNotification() {
        val enabled = !AppSettings.autoplay.value
        AppSettings.setAutoplay(enabled)
        applyAutoplayPreference(enabled)
    }

    private fun loadAutoplayForCurrentTrack() {
        val exoPlayer = player ?: return
        if (isQueueUndoRestoring(exoPlayer)) return
        if (!AppSettings.autoplay.value || exoPlayer.repeatMode == Player.REPEAT_MODE_ALL) return
        if (boundedContextWindow != null && !boundedAutoplayEligible(exoPlayer)) return
        val current = exoPlayer.currentMediaItem?.toSong() ?: return
        if (current.isMixPlayback()) return
        if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += current
        val queuedAutoplay = (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
            .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
        val needed = MAX_QUEUED_AUTOPLAY - queuedAutoplay
        if (needed <= 0) return
        if (autoplaySeed == current.videoId) return
        autoplaySeed = current.videoId
        autoplayLoadJob = scope.launch {
            var remaining = needed
            var emptyRefreshesRemaining = MAX_AUTOPLAY_EMPTY_REFRESHES
            var seedBack = 0
            while (isActive) {
                val activePlayer = player ?: return@launch
                if (!AppSettings.autoplay.value ||
                    activePlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                    activePlayer.currentMediaItem?.mediaId != current.videoId
                ) return@launch
                val queueSongs = (0 until activePlayer.mediaItemCount).map { activePlayer.getMediaItemAt(it).toSong() }
                val existing = if (AppSettings.dontRepeatSuggestions.value) queueSongs + sessionSongHistory else queueSongs
                val seedSong = if (seedBack == 0) current else {
                    val at = activePlayer.currentMediaItemIndex - seedBack
                    if (at >= 0) activePlayer.getMediaItemAt(at).toSong() else current
                }
                val resolved = loadAutoplayTracks(existing, seedSong, remaining).getOrDefault(emptyList())
                val latestPlayer = player ?: return@launch
                if (!AppSettings.autoplay.value ||
                    latestPlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                    latestPlayer.currentMediaItem?.mediaId != current.videoId
                ) return@launch
                if (resolved.isNotEmpty()) {
                    val queuedNow = (0 until latestPlayer.mediaItemCount).map { latestPlayer.getMediaItemAt(it).toSong() }
                    val room = MAX_QUEUED_AUTOPLAY -
                        (latestPlayer.currentMediaItemIndex + 1 until latestPlayer.mediaItemCount)
                            .count { latestPlayer.getMediaItemAt(it).fromAutoplay }
                    val fresh = resolved
                        .filterNot { song -> queuedNow.any { QueueBuilder.isSameRecording(it, song) } }
                        .take(room.coerceAtLeast(0))
                    if (fresh.isNotEmpty()) latestPlayer.addMediaItems(fresh.map { it.toMediaItem() })
                    if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += resolved
                    return@launch
                }
                val at = latestPlayer.currentMediaItemIndex
                if (at < 0 || at != latestPlayer.mediaItemCount - 1) return@launch
                if (emptyRefreshesRemaining-- > 0) {
                    delay(AUTOPLAY_EMPTY_REFRESH_DELAY_MS)
                } else {
                    delay(AUTOPLAY_WATCHDOG_MS)
                    if (player?.playWhenReady == false) {
                        playbackSignal.first { it && player?.playWhenReady == true }
                    }
                    seedBack = if (at - (seedBack + 1) >= 0) seedBack + 1 else 0
                }
                remaining = MAX_QUEUED_AUTOPLAY
            }
        }
    }

    private fun refreshAutoplayIfQueueEmpty() {
        val exoPlayer = player ?: return
        if (exoPlayer.mediaItemCount == 0 || exoPlayer.currentMediaItem == null) return
        if (isQueueUndoRestoring(exoPlayer)) return
        if (exoPlayer.currentMediaItem?.toSong()?.isMixPlayback() == true) return
        val aheadNow = (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
            .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
        val tailShrank = aheadNow < autoplayAheadSeen
        autoplayAheadSeen = aheadNow
        if (!autoplayQueueNeedsRefresh(
                enabled = AppSettings.autoplay.value,
                repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
                currentIndex = exoPlayer.currentMediaItemIndex,
                itemCount = exoPlayer.mediaItemCount,
                loadInProgress = autoplayLoadJob?.isActive == true,
            ) && !(tailShrank && aheadNow < MAX_QUEUED_AUTOPLAY &&
                AppSettings.autoplay.value &&
                exoPlayer.repeatMode != Player.REPEAT_MODE_ALL &&
                autoplayLoadJob?.isActive != true)
        ) return
        autoplayLoadJob = null
        autoplaySeed = null
        loadAutoplayForCurrentTrack()
    }

    private fun boundedAutoplayEligible(exoPlayer: ExoPlayer): Boolean {
        val window = boundedContextWindow ?: return true
        val snapshot = boundedContextRegistry.snapshot() ?: return false
        if (snapshot.contextToken != boundedContextToken) return false
        boundedContextAnchor(exoPlayer)?.let { anchor ->
            if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
        }
        return BoundedQueuePlanner.autoplayEligible(
            window = window,
            continuationState = snapshot.continuationState,
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
        )
    }

    private fun dropAutoplayTracksFromQueue(): List<MediaItem> {
        val exoPlayer = player ?: return emptyList()
        val dropped = mutableListOf<MediaItem>()
        for (index in exoPlayer.mediaItemCount - 1 downTo exoPlayer.currentMediaItemIndex + 1) {
            val item = exoPlayer.getMediaItemAt(index)
            if (!item.fromAutoplay) continue
            dropped += item
            exoPlayer.removeMediaItem(index)
        }
        return dropped.reversed()
    }

    private fun stashAutoplayTracks() {
        val exoPlayer = player ?: return
        if (repeatAllStash.isNotEmpty()) return
        val dropped = dropAutoplayTracksFromQueue()
        if (dropped.isEmpty()) return
        repeatAllStash = dropped
        repeatAllStashSeed = exoPlayer.currentMediaItem?.mediaId
    }

    private fun restoreAutoplayTracks() {
        val exoPlayer = player ?: return
        val stashed = repeatAllStash
        val seed = repeatAllStashSeed
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        if (stashed.isEmpty() || !AppSettings.autoplay.value) return
        if (exoPlayer.currentMediaItem?.mediaId != seed) return
        val present = (0 until exoPlayer.mediaItemCount).mapTo(mutableSetOf()) { exoPlayer.getMediaItemAt(it).mediaId }
        val restored = stashed.filter { it.mediaId !in present }
        if (restored.isNotEmpty()) exoPlayer.addMediaItems(restored)
    }

    private fun toggleFavoriteFromNotification(videoId: String) {
        favoriteActionJob?.cancel()
        val previous = LikeState.overrides.value[videoId] ?: LikeStatus.INDIFFERENT
        val target = if (previous == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE
        LikeState.set(videoId, target)
        refreshCustomLayouts()
        favoriteActionJob = scope.launch {
            YtMusicRepository.rate(videoId, target).onFailure {
                LikeState.set(videoId, previous)
                refreshCustomLayouts()
            }
        }
    }

    private fun publishNerdStats() {
        val player = player ?: return
        val format = player.audioFormat
        val mediaId = player.currentMediaItem?.mediaId
        val generation = NerdStats.currentGeneration
        val bitrate = when {
            format?.averageBitrate != null && format.averageBitrate > 0 ->
                (format.averageBitrate + 500) / 1000
            format?.bitrate != null && format.bitrate > 0 ->
                (format.bitrate + 500) / 1000
            else -> measuredStreamKbps(player)
        }
        NerdStats.publish(
            NerdStats.Snapshot(
                mimeType = format?.sampleMimeType,
                bitrateKbps = bitrate,
                bitrateProvenance = if (bitrate != null) TelemetryProvenance.AUTHORITATIVE else TelemetryProvenance.UNKNOWN,
                pcmDataRateKbps = null,
                sampleRateHz = format?.sampleRate?.takeIf { it > 0 },
                channels = format?.channelCount?.takeIf { it > 0 },
                bitDepth = null,
                claimed = NerdStats.declaredFormat(mediaId),
                sourceName = if (mediaId != null && Downloads.verifiedSavedUri(mediaId) != null) "Local Storage" else "YouTube",
                container = null,
                mediaId = mediaId,
            ),
            expectedGeneration = generation,
        )
    }

    private fun measuredStreamKbps(player: Player): Int? {
        val uri = player.currentMediaItem?.localConfiguration?.uri ?: return null
        val key = uri.toString()
        measuredBitrateCache[key]?.let { return it }
        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
        if (measuringBitrate.add(key)) {
            scope.launch(Dispatchers.IO) {
                try {
                    val bytes = AudioCache.contentLengthOf(uri)
                    if (bytes > 0) {
                        val kbps = (bytes * 8 / durationMs).toInt()
                        if (kbps > 0) measuredBitrateCache[key] = kbps
                    }
                } finally {
                    measuringBitrate.remove(key)
                }
            }
        }
        return null
    }

    private fun saveQueueSnapshot(player: ExoPlayer) {
        if (player.mediaItemCount == 0) {
            persistedQueueStart = 0
            LastPlayed.clear()
            BoundedContextPersistence.clear()
            return
        }
        val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
        if (range.isEmpty()) return
        persistedQueueStart = range.first
        LastPlayed.saveQueue(
            songs = range.map { player.getMediaItemAt(it).toSong() },
            index = player.currentMediaItemIndex - range.first,
        )
        saveBoundedContextSnapshot(player)
        savePlaybackState(player)
    }

    private fun saveQueueSnapshotImmediately(player: ExoPlayer) {
        if (player.mediaItemCount == 0) {
            persistedQueueStart = 0
            LastPlayed.clearImmediately()
            BoundedContextPersistence.clearImmediately()
            return
        }
        val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
        persistedQueueStart = range.first
        LastPlayed.saveQueueImmediately(
            songs = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() },
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition,
        )
        saveBoundedContextSnapshot(player, immediately = true)
    }

    private fun saveBoundedContextSnapshot(player: ExoPlayer, immediately: Boolean = false) {
        val window = boundedContextWindow ?: return
        val context = boundedContextRegistry.snapshot() ?: return
        val source = boundedContextSource ?: return
        if (context.contextToken != boundedContextToken || context.songs.isEmpty()) return
        val currentIndex = safeCurrentIndex(player.currentMediaItemIndex, player.mediaItemCount)
        val range = LastPlayed.window(player.mediaItemCount, currentIndex)
        if (range.isEmpty()) return
        val entries = range.map { index ->
            val item = player.getMediaItemAt(index)
            BoundedContextPersistence.Entry(
                song = item.toSong(),
                canonicalIndex = if (item.queueTier == QueueTier.CONTEXT) item.canonicalIndex else null,
                cycleId = if (item.queueTier == QueueTier.CONTEXT) item.contextCycleId else null,
            )
        }
        val state = BoundedContextPersistence.State(
            context = context,
            source = source,
            window = window.snapshot(),
            entries = entries,
            currentIndex = currentIndex - range.first,
            positionMs = player.currentPosition,
        )
        if (immediately) BoundedContextPersistence.saveImmediately(state) else BoundedContextPersistence.save(state)
    }

    private fun beginRadioQueue() {
        clearBoundedContext()
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
        sessionSongHistory.clear()
        persistedQueueStart = 0
        LastPlayed.clearImmediately()
    }

    private fun savePlaybackState(player: ExoPlayer) {
        if (player.mediaItemCount == 0) return
        if (boundedContextWindow != null) {
            BoundedContextPersistence.savePlaybackState(
                currentEntryId = player.currentMediaItem?.queueEntryId,
                positionMs = player.currentPosition,
            )
        }
        LastPlayed.savePlaybackState(
            index = player.currentMediaItemIndex - persistedQueueStart,
            positionMs = player.currentPosition,
        )
    }

    private fun restoreLastQueue(player: ExoPlayer): Boolean {
        val last = LastPlayed.load() ?: return false
        persistedQueueStart = 0
        player.setMediaItems(last.songs.map { it.toMediaItem() }, last.index, last.positionMs)
        return true
    }

    private fun restoreBoundedQueueOrLast(player: ExoPlayer): Boolean {
        val persisted = BoundedContextPersistence.load()
        if (persisted != null && restoreBoundedQueue(player, persisted)) return true
        if (persisted != null) BoundedContextPersistence.clearImmediately()
        return restoreLastQueue(player)
    }

    private fun restoreBoundedQueue(
        exoPlayer: ExoPlayer,
        persisted: BoundedContextPersistence.State,
    ): Boolean {
        val projected = BoundedContextPersistence.restoreProjection(
            persisted,
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
        ) ?: return false
        val restoredWindow = runCatching { QueueWindow.restore(projected.window) }.getOrNull() ?: return false
        if (restoredWindow.canonicalSize != projected.context.songs.size) return false
        val restoredCurrent = restoredWindow.currentCanonicalIndex ?: return false
        if (projected.currentIndex !in projected.entries.indices) return false
        val restoredContext = runCatching { boundedContextRegistry.restore(projected.context) }.getOrNull()
            ?: return false
        if (restoredContext.songs.isEmpty()) return false

        val contextToken = restoredContext.contextToken
        val canonicalMediaItems = restoredContext.songs.mapIndexed { index, song ->
            val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
            QueueShuffle.withQueueMetadata(
                canonical.toMediaItem(),
                newEntryId = canonical.queueEntryId,
                newCanonicalIndex = index,
                newTier = QueueTier.CONTEXT,
            )
        }
        QueueShuffle.setCanonicalContext(canonicalMediaItems)

        val items = projected.entries.map { entry ->
            val canonicalIndex = entry.canonicalIndex
            if (canonicalIndex == null) {
                entry.song.toMediaItem()
            } else {
                boundedMediaItem(
                    entry.song.copy(queueTier = QueueTier.CONTEXT),
                    canonicalIndex,
                    entry.cycleId ?: restoredWindow.cycleId,
                )
            }
        }
        if (items.size != projected.entries.size) return false

        boundedContextWindow = restoredWindow
        boundedContextToken = contextToken
        boundedContextSource = persisted.source
        boundedContextRequest = BoundedContextRequests.restore(
            BoundedContextRequests.Request(
                songs = restoredContext.songs,
                startIndex = restoredCurrent,
                source = persisted.source,
                continuationToken = restoredContext.continuationToken,
                shuffle = restoredWindow.isShuffleEnabled,
            ),
        )
        boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
        persistedQueueStart = 0
        exoPlayer.setMediaItems(items, projected.currentIndex, projected.positionMs)
        startBoundedContinuationLoading(contextToken)
        return true
    }

    private fun publishWidgetState(playing: Boolean? = null) {
        val exoPlayer = player
        val song = exoPlayer?.currentMediaItem?.toSong()
        if (song == null) {
            MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
            return
        }
        val liked = LikeState.overrides.value[song.videoId]?.let { it == LikeStatus.LIKE }
            ?: MediaWidgetSnapshot.load(this).takeIf { it.mediaId == song.videoId }?.isLiked
            ?: false
        val reported: Player = sessionPlayer ?: exoPlayer
        MediaWidgetSnapshot.save(
            this,
            MediaWidgetSnapshot(
                mediaId = song.videoId,
                title = song.title,
                artist = song.artist,
                artworkUrl = song.thumbnailUrl,
                isPlaying = playing ?: reported.playWhenReady,
                hasPrevious = exoPlayer.hasPreviousMediaItem(),
                hasNext = exoPlayer.hasNextMediaItem(),
                isLiked = liked,
                canLike = canLike(exoPlayer.currentMediaItem),
                shuffleEnabled = QueueShuffle.enabled.value,
            ),
        )
    }

    private fun prefetchAround(player: ExoPlayer) {
        val nextIndex = player.nextMediaItemIndex
        val upcomingSongs = if (nextIndex != C.INDEX_UNSET) {
            val end = (nextIndex + AudioCache.QUEUE_DEPTH - 1).coerceAtMost(player.mediaItemCount - 1)
            (nextIndex..end).map { player.getMediaItemAt(it).toSong() }
        } else emptyList()
        if (upcomingSongs.none { !it.isVideo }) {
            if (preferredPrefetchRequest != null) cancelPrefetch()
            return
        }
        AudioCache.noteSongs(upcomingSongs)
        val request = upcomingSongs.map { it.videoId }
        if (request == preferredPrefetchRequest) return
        preferredPrefetchRequest = request
        AudioCache.prefetchQueue(
            upcomingSongs.map { song ->
                AudioCache.Upcoming(mediaId = song.videoId, isVideo = song.isVideo)
            },
        )
    }

    private fun cancelPrefetch() {
        preferredPrefetchRequest = null
        AudioCache.cancel()
    }

    private fun reportProgress() {
        scope.launch {
            var saveTick = 0
            var lastSavedMediaId: String? = null
            var lastSavedSec = Long.MIN_VALUE
            while (isActive) {
                val player = this@PlaybackService.player
                if (player != null && player.isPlaying) {
                    lastPositionSeconds = player.currentPosition / 1000
                    val mediaId = player.currentMediaItem?.mediaId
                    mediaId?.let { PlaybackTracker.onProgress(it, lastPositionSeconds) }
                    if (++saveTick >= PROGRESS_SAVE_INTERVAL_TICKS) {
                        saveTick = 0
                        if (mediaId != lastSavedMediaId || lastPositionSeconds != lastSavedSec) {
                            lastSavedMediaId = mediaId
                            lastSavedSec = lastPositionSeconds
                            savePlaybackState(player)
                        }
                    }
                    val currentStats = NerdStats.current.value
                    if (AppSettings.showNerdStats.value || currentStats?.mediaId != mediaId) {
                        publishNerdStats()
                    }
                } else {
                    saveTick = 0
                    playbackSignal.first { it }
                    continue
                }
                delay(PROGRESS_SAMPLE_MS)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    private fun hasAppUiController(): Boolean =
        mediaSession?.connectedControllers?.any { it.packageName == packageName } == true

    private fun clearPlaybackNotification() {
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Throwable) {}
        getSystemService(NotificationManager::class.java)
            ?.cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
    }

    private fun stopAndDismissNotification(
        saveState: Boolean,
        stopService: Boolean,
    ) {
        stallWatchJob?.cancel()
        stallWatchJob = null
        cancelPrefetch()
        player?.let { p ->
            if (saveState && p.mediaItemCount > 0) {
                saveQueueSnapshot(p)
                savePlaybackState(p)
            }
            p.playWhenReady = false
            p.stop()
            p.clearMediaItems()
        }
        playbackSignal.value = false
        publishWidgetState(playing = false)
        clearPlaybackNotification()
        if (stopService) {
            stopSelf()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (AppSettings.stopOnTaskRemoved.value) {
            // Stop and clear media items before MediaSessionService checks playback state,
            // so SystemUI does not retain a lingering video notification controller.
            stopAndDismissNotification(saveState = true, stopService = true)
            return
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        invalidateQueueUndo()
        queueUndoRestoreBatch = null
        queueUndoMutationSettled = null
        player?.let {
            if (it.mediaItemCount > 0) {
                saveQueueSnapshot(it)
                savePlaybackState(it)
            }
        }
        publishWidgetState(playing = false)
        clearPlaybackNotification()
        stallWatchJob?.cancel()
        stallWatchJob = null
        cancelPrefetch()
        PlaybackTracker.onPlaybackFinished(player?.currentPosition?.div(1000) ?: lastPositionSeconds)
        scope.cancel()
        mediaSession?.release()
        mediaSession = null
        sessionPlayer = null
        player?.let {
            MusicVideoEngine.detachServicePlayer(it)
            it.removeListener(playbackListener)
            it.removeAnalyticsListener(formatListener)
            it.release()
        }
        player = null
        MusicVideoEngine.trimMemory(aggressive = true)
        com.music.bitchord.data.innertube.SabrProtocol.trimMemory(aggressive = true)
        com.music.bitchord.data.innertube.LiveDashProtocol.clearAll()
        NerdStats.forgetLastSession()
        measuredBitrateCache.clear()
        manifestMimes.clear()
        songCache.clear()
        searchResults.clear()
        searchBrowseResults.clear()
        synchronized(autoBrowseContexts) { autoBrowseContexts.clear() }
        recoveries.clear()
        playbackSignal.value = false
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            searchResults.clear()
            searchBrowseResults.clear()
            measuredBitrateCache.clear()
            if (player?.isPlaying != true) {
                songCache.clear()
            }
        }
    }

    private class PermanentAwareLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            if (isPermanent(loadErrorInfo.exception)) return C.TIME_UNSET
            return super.getRetryDelayMsFor(loadErrorInfo)
        }

        private fun isPermanent(error: Throwable?): Boolean {
            var cause = error
            var depth = 0
            while (cause != null && depth++ < CAUSE_DEPTH) {
                if (cause is StreamResolver.PermanentlyUnplayableException) return true
                cause = cause.cause?.takeIf { it !== cause }
            }
            return false
        }

        private companion object {
            const val CAUSE_DEPTH = 8
        }
    }

    private class SessionPlayer(
        player: Player,
        private val onShuffleRequest: () -> Unit,
        private val onStopRequest: () -> Unit,
    ) : ForwardingPlayer(player) {

        private val listeners = CopyOnWriteArraySet<Player.Listener>()

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
            super.removeListener(listener)
        }

        override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled != QueueShuffle.enabled.value) onShuffleRequest()
        }

        override fun getShuffleModeEnabled(): Boolean = QueueShuffle.enabled.value

        fun onShuffleChanged(enabled: Boolean) {
            listeners.forEach { it.onShuffleModeEnabledChanged(enabled) }
            val events = Player.Events(FlagSet.Builder().add(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED).build())
            listeners.forEach { it.onEvents(this, events) }
        }

        private fun seekLiveToEdgeIfResuming() {
            if (wrappedPlayer.isCurrentMediaItemLive &&
                (!wrappedPlayer.playWhenReady || wrappedPlayer.playbackState == Player.STATE_ENDED)
            ) {
                wrappedPlayer.seekToDefaultPosition(wrappedPlayer.currentMediaItemIndex)
            }
        }

        override fun play() {
            seekLiveToEdgeIfResuming()
            super.play()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) seekLiveToEdgeIfResuming()
            super.setPlayWhenReady(playWhenReady)
        }

        override fun stop() {
            onStopRequest()
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            if (mediaItemIndex !in 0 until wrappedPlayer.mediaItemCount) return
            if (mediaItemIndex <= wrappedPlayer.currentMediaItemIndex) {
                wrappedPlayer.seekTo(mediaItemIndex, positionMs)
                return
            }
            QueueCoordinator.jumpToQueueItem(wrappedPlayer, mediaItemIndex, positionMs = positionMs, play = false)
        }

        fun replayFromHistory(index: Int): Boolean {
            if (index !in 0 until wrappedPlayer.currentMediaItemIndex) return false
            return QueueCoordinator.replayFromHistory(wrappedPlayer, index)
        }
    }

    private inner class MediaLibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            if (!isControllerAllowed(
                    packageName = controller.packageName,
                    ownPackage = packageName,
                    trusted = controller.isTrusted,
                    automotive = session.isAutomotiveController(controller),
                    autoCompanion = session.isAutoCompanionController(controller),
                )
            ) {
                return MediaSession.ConnectionResult.reject()
            }
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(favoriteCommand)
                .add(boundedContextCommand)
                .add(clearBoundedContextCommand)
                .add(autoplayCommand)
                .add(shuffleCommand)
                .add(startStationCommand)
                .add(setAudioTrackCommand)
                .add(beginRadioQueueCommand)
                .add(commitRadioQueueCommand)
                .add(swapVersionCommand)
                .add(queueDragCommand)
                .add(queueMoveToUserCommand)
                .add(queueReplayHistoryCommand)
                .add(queueRemoveUndoCommand)
                .add(queueRemoveEntriesUndoCommand)
                .add(queueClearUndoCommand)
                .add(queueUndoCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder()
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (session.isAutoCompanionController(controller) || session.isAutomotiveController(controller)) {
                carControllers += controller
                refreshCustomLayouts()
            }
        }

        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (carControllers.remove(controller)) {
                refreshCustomLayouts()
                val p = player
                val inactive = p == null ||
                    !p.playWhenReady ||
                    p.playbackState == Player.STATE_IDLE ||
                    p.playbackState == Player.STATE_ENDED
                if (carControllers.isEmpty() && !hasAppUiController() && inactive) {
                    stopAndDismissNotification(saveState = true, stopService = true)
                }
            }
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_QUEUE_REMOVE_WITH_UNDO, ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO,
                ACTION_QUEUE_CLEAR_WITH_UNDO, ACTION_QUEUE_UNDO -> {
                    val editArgs = Bundle(args)
                    return scope.future {
                        queueMoveMutex.withLock {
                            val success = when (customCommand.customAction) {
                                ACTION_QUEUE_UNDO -> undoQueueEdit(editArgs)
                                ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO -> removeQueueEntriesWithUndo(editArgs)
                                else -> removeQueueWithUndo(
                                    editArgs,
                                    customCommand.customAction == ACTION_QUEUE_CLEAR_WITH_UNDO,
                                )
                            }
                            SessionResult(if (success) SessionResult.RESULT_SUCCESS else SessionError.ERROR_INVALID_STATE)
                        }
                    }
                }
                ACTION_QUEUE_MOVE_TO_USER -> {
                    val moveArgs = Bundle(args)
                    return scope.future {
                        queueMoveMutex.withLock {
                            SessionResult(
                                if (moveQueueEntryToUser(moveArgs)) SessionResult.RESULT_SUCCESS
                                else SessionError.ERROR_INVALID_STATE,
                            )
                        }
                    }
                }
                ACTION_QUEUE_REPLAY_HISTORY -> {
                    val replayArgs = Bundle(args)
                    return scope.future {
                        queueMoveMutex.withLock {
                            SessionResult(
                                if (replayFromHistory(replayArgs)) SessionResult.RESULT_SUCCESS
                                else SessionError.ERROR_INVALID_STATE,
                            )
                        }
                    }
                }
                ACTION_START_BOUNDED_CONTEXT -> startBoundedContext(args)
                ACTION_CLEAR_BOUNDED_CONTEXT -> clearBoundedContext()
                ACTION_TOGGLE_AUTOPLAY -> toggleAutoplayFromNotification()
                ACTION_TOGGLE_SHUFFLE -> toggleShuffleFromSession()
                ACTION_START_STATION -> startStationFromSession()
                ACTION_SET_AUDIO_TRACK -> switchCurrentAudioTrack(args)
                ACTION_BEGIN_RADIO_QUEUE -> beginRadioQueue()
                ACTION_COMMIT_RADIO_QUEUE -> player?.let(::saveQueueSnapshotImmediately)
                ACTION_QUEUE_DRAG -> Unit
                ACTION_TOGGLE_FAVORITE -> session.player.currentMediaItem
                    ?.takeIf(::canLike)
                    ?.let { item -> toggleFavoriteFromNotification(item.mediaId) }
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val isRecent = params?.isRecent == true ||
                params?.extras?.getBoolean("android.service.media.extra.RECENT") == true ||
                params?.extras?.getBoolean("androidx.media.MediaBrowserCompat.EXTRA_RECENT") == true
            val rootId = if (isRecent) MEDIA_RECENTS_ID else MEDIA_ROOT_ID
            val rootExtras = buildContentStyleBundle(
                CONTENT_STYLE_GRID_ITEM_HINT_VALUE,
                CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
            ).apply {
                // Advertise browsable search support (MediaConstants.BROWSER_SERVICE_EXTRAS_KEY_SEARCH_SUPPORTED).
                putBoolean(EXTRA_SEARCH_SUPPORTED, true)
            }
            val rootItem = MediaItem.Builder()
                .setMediaId(rootId)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.app_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .setExtras(rootExtras)
                        .build(),
                )
                .build()
            scope.launch(Dispatchers.IO) { try { cachedHomeFeed() } catch (_: Throwable) {} }
            return Futures.immediateFuture(
                LibraryResult.ofItem(rootItem, LibraryParams.Builder().setExtras(rootExtras).build()),
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
            val isGridFolder = parentId == MEDIA_ROOT_ID || parentId == MEDIA_PLAYLISTS_ID
            val items: List<MediaItem> = when (parentId) {
                MEDIA_ROOT_ID -> listOf(
                    createFolderItem(MEDIA_QUICK_PICKS_ID, getString(R.string.auto_quick_picks), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    createFolderItem(MEDIA_RECENTS_ID, getString(R.string.auto_recents), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true),
                    createFolderItem(MEDIA_MORE_ID, getString(R.string.more), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                )
                MEDIA_MORE_ID -> listOf(
                    createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    createFolderItem(MEDIA_DOWNLOADS_ID, getString(R.string.downloads), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                )
                MEDIA_RECENTS_ID -> {
                    val songs = cachedRecentsSongs()
                    if (songs.isNotEmpty()) autoBrowseItems(songs, QueueSource(getString(R.string.auto_recents), PlaybackSourceType.BROWSE, parentId))
                    else listOf(createInfoItem("msg:empty_recents", getString(R.string.auto_empty_recents_title), getString(R.string.auto_empty_recents_subtitle)))
                }
                MEDIA_QUICK_PICKS_ID -> {
                    val songs = cachedQuickPicksSongs()
                    if (songs.isNotEmpty()) autoBrowseItems(songs, QueueSource(getString(R.string.auto_quick_picks), PlaybackSourceType.BROWSE, parentId))
                    else listOf(createInfoItem("msg:empty_quick_picks", getString(R.string.auto_empty_quick_picks_title), getString(R.string.auto_empty_quick_picks_subtitle)))
                }
                MEDIA_LIKED_ID -> {
                    if (Innertube.cookie == null) listOf(createLoginPromptItem())
                    else {
                        val songs = cachedLikedSongs()
                        if (songs.isNotEmpty()) {
                            likedMutex.withLock {
                                val likedPage = cachedLikedPage
                                autoBrowseItems(
                                    likedPage?.songs ?: songs,
                                    QueueSource(getString(R.string.auto_liked), PlaybackSourceType.BROWSE, YtMusicRepository.LIKED_MUSIC),
                                    likedPage?.continuation,
                                    cachedLikedCookie,
                                )
                            }
                        } else {
                            listOf(createInfoItem("msg:empty_liked", getString(R.string.auto_empty_liked_title), getString(R.string.auto_empty_liked_subtitle)))
                        }
                    }
                }
                MEDIA_DOWNLOADS_ID -> {
                    val downloaded = Downloads.getDownloadedSongs(this@PlaybackService)
                    downloaded.forEach { songCache[it.videoId] = it }
                    if (downloaded.isNotEmpty()) autoBrowseItems(downloaded, QueueSource(getString(R.string.downloads), PlaybackSourceType.BROWSE, parentId), cookie = null)
                    else listOf(createInfoItem("msg:empty_downloads", getString(R.string.auto_empty_offline_title), getString(R.string.auto_empty_offline_subtitle)))
                }
                MEDIA_PLAYLISTS_ID -> {
                    if (Innertube.cookie == null) listOf(createLoginPromptItem())
                    else {
                        val playlists = cachedPlaylistCards()
                        if (playlists.isNotEmpty()) playlists.map(::shelfToGridPlaylistItem)
                        else listOf(createInfoItem("msg:empty_playlists", getString(R.string.auto_empty_playlists_title), getString(R.string.auto_empty_playlists_subtitle)))
                    }
                }
                else -> when {
                    parentId.startsWith("playlist:") || parentId.startsWith("browse:") -> {
                        val id = parentId.substringAfter(':')
                        val browseId = if (parentId.startsWith("playlist:")) "VL$id" else id
                        val cookie = Innertube.cookie
                        val songPage = withTimeoutOrNull(2500L) {
                            YtMusicRepository.browseSongs(browseId).getOrNull()
                                ?: if (browseId != id) YtMusicRepository.browseSongs(id).getOrNull() else null
                        }
                        if (songPage == null) emptyList() else {
                            songPage.songs.forEach { songCache[it.videoId] = it }
                            autoBrowseItems(
                                songPage.songs,
                                QueueSource(songPage.header?.title ?: getString(R.string.playlists), PlaybackSourceType.BROWSE, browseId),
                                songPage.continuation,
                                cookie,
                            )
                        }
                    }
                    else -> listOfNotNull(songCache[parentId]?.toMediaItem())
                }
            }
            val returnParams = LibraryParams.Builder().setExtras(
                buildContentStyleBundle(
                    if (isGridFolder) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
                    CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
                ),
            ).build()
            LibraryResult.ofItemList(ImmutableList.copyOf(paginate(items, page, pageSize)), returnParams)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
            if (mediaId.startsWith("auto-browse:")) {
                val selection = runCatching { autoBrowseSelection(mediaId) }.getOrNull()
                if (selection != null) {
                    val (context, index) = selection
                    return@future LibraryResult.ofItem(
                        context.page.songs[index].toMediaItem().buildUpon().setMediaId(mediaId).build(),
                        null,
                    )
                }
            }
            val item = when (mediaId) {
                MEDIA_ROOT_ID -> createFolderItem(MEDIA_ROOT_ID, getString(R.string.app_name))
                MEDIA_RECENTS_ID -> createFolderItem(MEDIA_RECENTS_ID, getString(R.string.auto_recents), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                MEDIA_QUICK_PICKS_ID -> createFolderItem(MEDIA_QUICK_PICKS_ID, getString(R.string.auto_quick_picks), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                MEDIA_PLAYLISTS_ID -> createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
                MEDIA_MORE_ID -> createFolderItem(MEDIA_MORE_ID, getString(R.string.more))
                MEDIA_LIKED_ID -> createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                MEDIA_DOWNLOADS_ID -> createFolderItem(MEDIA_DOWNLOADS_ID, getString(R.string.downloads))
                "msg:login_required" -> createLoginPromptItem()
                else -> songCache[mediaId]?.toMediaItem()
                    ?: createInfoItem("msg:unavailable|$mediaId", getString(R.string.auto_unavailable_title), getString(R.string.auto_unavailable_subtitle))
            }
            LibraryResult.ofItem(item, null)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
            val activePlayer = player
            if (activePlayer != null && activePlayer.mediaItemCount > 0) {
                val count = activePlayer.mediaItemCount
                val currentIndex = activePlayer.currentMediaItemIndex.coerceIn(0, count - 1)
                val window = LastPlayed.window(count, currentIndex)
                val currentItems = window.map { activePlayer.getMediaItemAt(it) }
                return@future MediaSession.MediaItemsWithStartPosition(
                    ImmutableList.copyOf(currentItems),
                    currentIndex - window.first,
                    activePlayer.currentPosition.coerceAtLeast(0L),
                )
            }
            val downloaded = Downloads.getDownloadedSongs(this@PlaybackService)
            if (downloaded.isNotEmpty()) {
                return@future MediaSession.MediaItemsWithStartPosition(
                    ImmutableList.copyOf(downloaded.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }),
                    0,
                    0L,
                )
            }
            MediaSession.MediaItemsWithStartPosition(ImmutableList.of(), 0, 0L)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = scope.future(Dispatchers.IO) {
            val (songs, browses) = searchAll(query)
            storeSearchResults(query, songs, browses)
            session.notifySearchResultChanged(browser, query, songs.size + browses.size, params)
            LibraryResult.ofVoid(params)
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
            val key = searchCacheKey(query)
            val cachedSongs = searchResults[key]
            val cachedBrowses = searchBrowseResults[key]
            val (songs, browses) = if (cachedSongs != null || cachedBrowses != null) {
                cachedSongs.orEmpty() to cachedBrowses.orEmpty()
            } else {
                searchAll(query).also { storeSearchResults(query, it.first, it.second) }
            }
            songs.forEach { songCache[it.videoId] = it }
            val items = songs.map { it.toMediaItem() } + browses.map(::browseItemToGridItem)
            LibraryResult.ofItemList(ImmutableList.copyOf(paginate(items, page, pageSize)), params)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
            val selected = (if (startIndex in mediaItems.indices) mediaItems[startIndex] else null)
                ?: mediaItems.singleOrNull()
                ?: mediaItems.firstOrNull { it.mediaId.startsWith("auto-browse:") }
            if (selected?.mediaId?.startsWith("auto-browse:") == true) {
                val (context, index) = try {
                    autoBrowseSelection(selected.mediaId)
                } catch (expired: ExpiredBrowseContextException) {
                    val fallbackSong = resolveExpiredAutoBrowseTrack(selected.mediaId)
                    if (fallbackSong != null) {
                        songCache[fallbackSong.videoId] = fallbackSong
                        return@future MediaSession.MediaItemsWithStartPosition(
                            ImmutableList.of(fallbackSong.toMediaItem()),
                            0,
                            startPositionMs.coerceAtLeast(0L),
                        )
                    }
                    withContext(Dispatchers.Main) {
                        mediaSession.sendError(
                            controller,
                            SessionError(SessionError.ERROR_BAD_VALUE, "Reopen the folder and select the track again"),
                        )
                    }
                    throw expired
                }
                return@future withContext(Dispatchers.Main) {
                    val token = BoundedContextRequests.put(
                        BoundedContextRequests.Request(
                            songs = context.page.songs,
                            startIndex = index,
                            source = context.source,
                            continuationToken = context.page.continuation,
                            shuffle = QueueShuffle.enabled.value,
                        ),
                    )
                    val request = checkNotNull(BoundedContextRequests.take(token))
                    val result = prepareBoundedContext(request)
                        ?: run {
                            BoundedContextRequests.discard(token)
                            error("Player unavailable")
                        }
                    MediaSession.MediaItemsWithStartPosition(
                        result.mediaItems, result.startIndex, startPositionMs.coerceAtLeast(0L),
                    )
                }
            }
            val resolved = resolveMediaItems(mediaItems)
            val validIndex = startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
            MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(resolved),
                validIndex,
                startPositionMs.coerceAtLeast(0L),
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = scope.future(Dispatchers.IO) {
            resolveMediaItems(mediaItems)
        }

        private fun autoBrowseSelection(mediaId: String): Pair<AutoBrowseContext, Int> {
            val parts = mediaId.split(':', limit = 4)
            require((parts.size == 3 || parts.size == 4) && parts[0] == "auto-browse") { "Invalid browse id" }
            val context = synchronized(autoBrowseContexts) { autoBrowseContexts[parts[1]] }
                ?: throw ExpiredBrowseContextException()
            val index = parts[2].toIntOrNull()
            require(index != null && index in context.page.songs.indices) { "Invalid browse index" }
            return context to index
        }

        private suspend fun resolveExpiredAutoBrowseTrack(mediaId: String): Song? {
            val videoId = mediaId.split(':', limit = 4).getOrNull(3)?.takeIf { it.isNotBlank() } ?: return null
            songCache[videoId]?.let { return it }
            Downloads.getDownloadedSongs(this@PlaybackService)
                .firstOrNull { it.videoId == videoId }
                ?.let { return it }
            return runCatching {
                withTimeoutOrNull(VOICE_SEARCH_TIMEOUT_MS) {
                    YtMusicRepository.trackLinks(videoId).getOrNull()
                }
            }.getOrNull()
        }

        private suspend fun resolveMediaItems(mediaItems: List<MediaItem>): List<MediaItem> {
            val resolved = mutableListOf<MediaItem>()
            for (item in mediaItems) {
                val id = item.mediaId
                val searchQuery = item.requestMetadata.searchQuery
                val requestExtras = item.requestMetadata.extras
                val hasVoiceExtras = hasVoiceSearchExtras(requestExtras)
                val cachedSong = songCache[id]
                val metaUri = item.requestMetadata.mediaUri
                when {
                    id.startsWith("auto-browse:") -> {
                        val selection = runCatching { autoBrowseSelection(id) }.getOrNull()
                        if (selection != null) {
                            val (context, index) = selection
                            resolved.add(context.page.songs[index].toMediaItem())
                        } else {
                            resolveExpiredAutoBrowseTrack(id)?.let { song ->
                                songCache[song.videoId] = song
                                resolved.add(song.toMediaItem())
                            }
                        }
                    }
                    !searchQuery.isNullOrBlank() || hasVoiceExtras -> {
                        val songs = resolveVoiceSearch(searchQuery, requestExtras)
                        if (songCache.size + songs.size > 200) songCache.clear()
                        songs.forEach { songCache[it.videoId] = it }
                        if (songs.isNotEmpty()) {
                            resolved.addAll(songs.map { it.toMediaItem() })
                        }
                    }
                    id.isBlank() && item.localConfiguration == null && metaUri == null -> {
                        val fallback = resolveEmptyVoiceQuery()
                        if (fallback.isNotEmpty()) {
                            resolved.addAll(fallback)
                        }
                    }
                    cachedSong != null -> resolved.add(cachedSong.toMediaItem())
                    item.localConfiguration != null -> resolved.add(item)
                    metaUri != null -> {
                        val videoId = metaUri.getQueryParameter("v") ?: metaUri.lastPathSegment.orEmpty()
                        if (videoId.isNotEmpty() && !videoId.startsWith("http")) {
                            resolved.add(
                                (songCache[videoId] ?: Song(
                                    videoId = videoId,
                                    title = item.mediaMetadata.title?.toString() ?: "Video",
                                    artist = item.mediaMetadata.artist?.toString().orEmpty(),
                                    thumbnailUrl = null,
                                    isVideo = true,
                                )).toMediaItem(),
                            )
                        } else {
                            resolved.add(item.buildUpon().setUri(metaUri).build())
                        }
                    }
                    else -> resolved.add((songCache[id] ?: item.toSong()).toMediaItem())
                }
            }
            return if (resolved.isEmpty()) mediaItems else resolved
        }
    }

    private suspend fun cachedRecentsSongs(): List<Song> = recentsMutex.withLock {
        cachedRecents?.let { (at, songs) ->
            if (SystemClock.elapsedRealtime() - at < RECENTS_CACHE_TTL_MS && songs.isNotEmpty()) return songs
        }
        val songs = runCatching { withTimeoutOrNull(4000L) { YtMusicRepository.recents().getOrNull() } }.getOrNull().orEmpty()
        if (songs.isNotEmpty()) {
            cachedRecents = SystemClock.elapsedRealtime() to songs
            songs.forEach { songCache[it.videoId] = it }
        }
        songs
    }

    private suspend fun cachedQuickPicksSongs(): List<Song> = quickPicksMutex.withLock {
        cachedQuickPicks?.let { (at, songs) ->
            if (SystemClock.elapsedRealtime() - at < QUICK_PICKS_CACHE_TTL_MS && songs.isNotEmpty()) return songs
        }
        val recentsIds = cachedRecents?.second?.mapTo(HashSet()) { it.videoId } ?: emptySet()
        val songs = runCatching {
            withTimeoutOrNull(4000L) { YtMusicRepository.quickPicks(excludeSongIds = recentsIds).getOrNull() }
        }.getOrNull().orEmpty()
        if (songs.isNotEmpty()) {
            cachedQuickPicks = SystemClock.elapsedRealtime() to songs
            songs.forEach { songCache[it.videoId] = it }
        }
        songs
    }

    private suspend fun cachedLikedSongs(): List<Song> = likedMutex.withLock {
        val cookie = Innertube.cookie ?: return emptyList()
        if (cachedLikedCookie != null && cachedLikedCookie != cookie) {
            cachedLikedPage = null
            cachedLiked = null
        }
        cachedLiked?.let { (at, songs) ->
            if (SystemClock.elapsedRealtime() - at < LIKED_CACHE_TTL_MS && songs.isNotEmpty()) return songs
        }
        val page = withTimeoutOrNull(4000L) {
            YtMusicRepository.browseSongs(YtMusicRepository.LIKED_MUSIC).getOrNull()?.takeIf { it.songs.isNotEmpty() }
                ?: YtMusicRepository.browseSongs("LM").getOrNull()?.takeIf { it.songs.isNotEmpty() }
        }
        val songs = page?.songs.orEmpty()
        if (songs.isNotEmpty()) {
            cachedLikedPage = page
            cachedLiked = SystemClock.elapsedRealtime() to songs
            cachedLikedCookie = cookie
            songs.forEach { songCache[it.videoId] = it }
            LikeState.seedLiked(songs.mapTo(HashSet()) { it.videoId })
        }
        songs
    }

    private suspend fun cachedHomeFeed(): com.music.bitchord.data.model.HomeFeed? = homeMutex.withLock {
        cachedHome?.let { (at, feed) -> if (SystemClock.elapsedRealtime() - at < HOME_CACHE_TTL_MS) return feed }
        val feed = withTimeoutOrNull(HOME_NETWORK_TIMEOUT_MS) { YtMusicRepository.home().getOrNull() } ?: return null
        cachedHome = SystemClock.elapsedRealtime() to feed
        feed
    }

    private suspend fun cachedPlaylistCards(): List<ShelfItem> = playlistsMutex.withLock {
        val cookie = Innertube.cookie ?: return emptyList()
        if (cachedPlaylistCookie != null && cachedPlaylistCookie != cookie) cachedPlaylistCards = null
        cachedPlaylistCards?.let { (at, cards) ->
            if (SystemClock.elapsedRealtime() - at < PLAYLISTS_CACHE_TTL_MS && cards.isNotEmpty()) return cards
        }
        val cards = withTimeoutOrNull(3_000L) {
            YtMusicRepository.libraryPlaylists().getOrNull()
                ?: YtMusicRepository.userPlaylists().getOrNull()?.map {
                    ShelfItem(it.title, it.subtitle, it.thumbnailUrl, null, "VL${it.playlistId}")
                }
        }.orEmpty()
        if (cards.isNotEmpty()) {
            cachedPlaylistCards = SystemClock.elapsedRealtime() to cards
            cachedPlaylistCookie = cookie
        }
        cards
    }

    private fun autoBrowseItems(
        songs: List<Song>,
        source: QueueSource,
        continuation: String? = null,
        cookie: String? = Innertube.cookie,
    ): List<MediaItem> {
        if (songs.isEmpty()) return emptyList()
        val context = AutoBrowseContext(YtMusicRepository.SongPage(songs, continuation), cookie, source)
        val token = synchronized(autoBrowseContexts) {
            UUID.randomUUID().toString().also { key ->
                if (autoBrowseContexts.size >= 32) autoBrowseContexts.remove(autoBrowseContexts.keys.first())
                autoBrowseContexts[key] = context
            }
        }
        return songs.mapIndexed { index, song ->
            song.toMediaItem().buildUpon()
                .setMediaId("auto-browse:$token:$index:${song.videoId}")
                .build()
        }
    }

    private fun searchCacheKey(query: String): String =
        query.trim().lowercase(java.util.Locale.ROOT)

    private fun hasVoiceSearchExtras(extras: Bundle?): Boolean =
        MusicLink.voiceExtrasFromBundle(extras)?.hasSearchField == true

    private suspend fun resolveVoiceSearch(query: String?, extras: Bundle?): List<Song> =
        MusicLink.resolveVoiceSearch(
            query = query,
            voice = MusicLink.voiceExtrasFromBundle(extras),
            cachedSongs = { searchResults[searchCacheKey(it)] },
        ).songs

    private suspend fun resolveEmptyVoiceQuery(): List<MediaItem> {
        val activePlayer = player
        if (activePlayer != null && activePlayer.mediaItemCount > 0) {
            val count = activePlayer.mediaItemCount
            val currentIndex = activePlayer.currentMediaItemIndex.coerceIn(0, count - 1)
            val window = LastPlayed.window(count, currentIndex)
            return window.map { activePlayer.getMediaItemAt(it) }
        }
        val recents = cachedRecentsSongs()
        if (recents.isNotEmpty()) return recents.map { it.toMediaItem() }
        val downloaded = Downloads.getDownloadedSongs(this@PlaybackService)
        return downloaded.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
    }

    private suspend fun searchAll(query: String): Pair<List<Song>, List<BrowseItem>> {
        val safeQuery = query.trim().take(MAX_AUTO_SEARCH_QUERY_CHARS)
        if (safeQuery.isEmpty()) return emptyList<Song>() to emptyList()
        val results = runCatching {
            withTimeoutOrNull(VOICE_SEARCH_TIMEOUT_MS) { YtMusicRepository.search(safeQuery, SearchFilter.ALL).getOrNull() }
        }.getOrNull().orEmpty()
        val songs = results.mapNotNull {
            when (it) {
                is SearchResult.Track -> it.song
                is SearchResult.TopTrack -> it.song
                else -> null
            }
        }.distinctBy { it.videoId }
        val browses = results.mapNotNull { (it as? SearchResult.Browse)?.item }.distinctBy { it.browseId }
        return songs to browses
    }

    private fun storeSearchResults(query: String, songs: List<Song>, browses: List<BrowseItem>) {
        val key = searchCacheKey(query)
        while (searchResults.size >= MAX_AUTO_SEARCH_CACHE_ENTRIES) {
            val oldest = searchResults.keys.firstOrNull() ?: break
            searchResults.remove(oldest)
            searchBrowseResults.remove(oldest)
        }
        searchResults[key] = songs
        searchBrowseResults[key] = browses
        songs.forEach { songCache[it.videoId] = it }
    }

    private fun browseItemToGridItem(item: BrowseItem): MediaItem = createGridPlaylistItem(
        mediaId = "browse:${item.browseId}",
        title = item.title,
        subtitle = item.subtitle,
        artworkUrl = item.thumbnailUrl,
        mediaType = if (item.browseId.startsWith("MPREb_")) MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS else MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
    )

    private fun shelfToGridPlaylistItem(playlist: ShelfItem): MediaItem {
        val browseId = playlist.browseId ?: "VL${playlist.videoId}"
        val mediaId = if (browseId.startsWith("VL")) "playlist:${browseId.removePrefix("VL")}" else "browse:$browseId"
        return createGridPlaylistItem(mediaId, playlist.title, playlist.subtitle, playlist.thumbnailUrl)
    }

    private fun createFolderItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        isGrid: Boolean = false,
    ): MediaItem {
        val style = if (isGrid) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE
        val extras = buildContentStyleBundle(style, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(if (isGrid && mediaType == MediaMetadata.MEDIA_TYPE_FOLDER_MIXED) MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS else mediaType)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    private fun createGridPlaylistItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        artworkUrl: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(artworkUrl?.artworkAt(NOTIFICATION_ART_PX)?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .setExtras(buildContentStyleBundle(CONTENT_STYLE_GRID_ITEM_HINT_VALUE, CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                .build(),
        )
        .build()

    private fun createLoginPromptItem(): MediaItem = createInfoItem(
        "msg:login_required",
        getString(R.string.auto_login_title),
        getString(R.string.auto_login_subtitle),
    )

    private fun createInfoItem(mediaId: String, title: String, subtitle: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(false)
                    .setIsPlayable(false)
                    .setExtras(buildContentStyleBundle(CONTENT_STYLE_LIST_ITEM_HINT_VALUE, CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                    .build(),
            )
            .build()

    private fun buildContentStyleBundle(browsableHint: Int, playableHint: Int): Bundle =
        Bundle().apply {
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT, browsableHint)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT, playableHint)
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_AX, browsableHint)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_AX, playableHint)
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_LEGACY, browsableHint)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_LEGACY, playableHint)
            putInt("android.media.extras.CONTENT_STYLE_BROWSABLE_HINT", browsableHint)
            putInt("android.media.extras.CONTENT_STYLE_PLAYABLE_HINT", playableHint)
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", browsableHint)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", playableHint)
            putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED, true)
            putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED_AX, true)
        }

    private fun <T> paginate(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0 || items.isEmpty()) return emptyList()
        val safePageSize = pageSize.coerceAtMost(MAX_AUTO_PAGE_SIZE)
        val fromLong = page.toLong() * safePageSize.toLong()
        if (fromLong >= items.size.toLong()) return emptyList()
        val from = fromLong.toInt()
        val to = (fromLong + safePageSize).coerceAtMost(items.size.toLong()).toInt()
        return items.subList(from, to)
    }

    private companion object {
        const val MEDIA_ROOT_ID = "root"
        const val MEDIA_RECENTS_ID = "recents"
        const val MEDIA_QUICK_PICKS_ID = "quick_picks"
        const val MEDIA_PLAYLISTS_ID = "playlists"
        const val MEDIA_MORE_ID = "more"
        const val MEDIA_LIKED_ID = "liked"
        const val MEDIA_DOWNLOADS_ID = "downloads"
        const val MAX_AUTO_PAGE_SIZE = 50
        const val MAX_AUTO_SEARCH_QUERY_CHARS = 200
        private const val VOICE_SEARCH_TIMEOUT_MS = 8_000L
        const val MAX_AUTO_SEARCH_CACHE_ENTRIES = 20

        const val EXTRA_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
        const val EXTRA_CONTENT_STYLE_SUPPORTED = "android.media.browse.extra.CONTENT_STYLE_SUPPORTED"
        const val EXTRA_CONTENT_STYLE_SUPPORTED_AX = "androidx.media.contentstyle.CONTENT_STYLE_SUPPORTED"
        const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.extra.CONTENT_STYLE_BROWSABLE_HINT"
        const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.extra.CONTENT_STYLE_PLAYABLE_HINT"
        const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT_AX = "androidx.media.contentstyle.CONTENT_STYLE_BROWSABLE_HINT"
        const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT_AX = "androidx.media.contentstyle.CONTENT_STYLE_PLAYABLE_HINT"
        const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT_LEGACY = "androidx.media.utils.CONTENT_STYLE_BROWSABLE_HINT"
        const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT_LEGACY = "androidx.media.utils.CONTENT_STYLE_PLAYABLE_HINT"
        const val CONTENT_STYLE_LIST_ITEM_HINT_VALUE = 1
        const val CONTENT_STYLE_GRID_ITEM_HINT_VALUE = 4

        val AUDIO_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        const val CHANNEL_ID = "bitchord_playback"
        const val SESSION_ID = "BitChordPlayback"
        const val PROGRESS_SAMPLE_MS = 5_000L
        const val PROGRESS_SAVE_INTERVAL_TICKS = 4
        const val STREAM_CHUNK_BYTES = 1L * 1024 * 1024
        const val MIN_SILENCE_US = 1_000_000L
        const val VIDEO_MIN_BUFFER_MS = 12_000
        const val VIDEO_MAX_BUFFER_MS = 25_000
        const val BACK_BUFFER_MS = 15 * 1000
        const val START_PLAYBACK_MS = 500
        const val RESUME_PLAYBACK_MS = 1_500
        const val RESOLVE_TIMEOUT_MS = 120_000L
        const val MAX_RECOVERIES = 2
        const val MAX_CONSECUTIVE_SKIPS = 4
        const val PERMANENT_CAUSE_DEPTH = 8
        const val RECOVERY_DELAY_MS = 350L
        const val AUTOPLAY_EMPTY_REFRESH_DELAY_MS = 2_000L
        const val MAX_AUTOPLAY_EMPTY_REFRESHES = 1
        const val INITIAL_STATION_TRACKS = 25
        const val AUTOPLAY_WATCHDOG_MS = 15_000L
    }
}

internal const val EXTRA_QUEUE_MOVE_INDEX = "bitchord.queueMove.index"
internal const val EXTRA_QUEUE_MOVE_ENTRY = "bitchord.queueMove.entryId"
internal const val EXTRA_QUEUE_MOVE_MEDIA = "bitchord.queueMove.mediaId"
internal const val EXTRA_QUEUE_DRAG_ACTIVE = "bitchord.queueDrag.active"

private open class FfmpegFallbackRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
    }
}

internal fun safeCurrentIndex(current: Int, count: Int): Int =
    if (count <= 0) 0 else current.coerceIn(0, count - 1)

internal fun retireThenStart(oldActive: ExoPlayer, oldSpare: ExoPlayer, newActive: ExoPlayer, playWhenReady: Boolean) {
    oldActive.release()
    oldSpare.release()
    newActive.playWhenReady = playWhenReady
}

internal fun isMediaAudioOutputDevice(deviceType: Int): Boolean = when (deviceType) {
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_LINE_ANALOG,
    AudioDeviceInfo.TYPE_LINE_DIGITAL,
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_AUX_LINE,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_ACCESSORY,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST,
    AudioDeviceInfo.TYPE_HDMI,
    AudioDeviceInfo.TYPE_HDMI_ARC,
    AudioDeviceInfo.TYPE_HDMI_EARC -> true
    else -> false
}

internal fun isCallAudioMode(audioMode: Int): Boolean = when (audioMode) {
    AudioManager.MODE_RINGTONE,
    AudioManager.MODE_IN_CALL,
    AudioManager.MODE_IN_COMMUNICATION,
    -> true
    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && audioMode == AudioManager.MODE_CALL_SCREENING
}

internal fun shouldDeferOutputReconfiguration(audioMode: Int, playbackSuppressionReason: Int): Boolean =
    playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE || isCallAudioMode(audioMode)

private val TRUSTED_CONTROLLER_PACKAGES = setOf(
    "android",
    "com.android.systemui",
    "com.android.bluetooth",
    "com.google.android.gms",
    "com.google.android.googlequicksearchbox",
    "com.google.android.carassistant",
    "com.google.android.projection.gearhead",
    "com.google.android.wearable.app",
)

internal fun isControllerAllowed(
    packageName: String,
    ownPackage: String,
    trusted: Boolean,
    automotive: Boolean,
    autoCompanion: Boolean,
): Boolean = packageName == ownPackage ||
    trusted ||
    automotive ||
    autoCompanion ||
    packageName in TRUSTED_CONTROLLER_PACKAGES
