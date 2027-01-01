package com.music.bitchord.ui.player

import android.content.Context
import android.net.Uri
import android.view.TextureView
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.music.bitchord.data.Http
import com.music.bitchord.data.innertube.MorpheStreamResolver
import com.music.bitchord.data.innertube.PlaybackTracker
import com.music.bitchord.data.innertube.SabrProtocol
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ChunkedDataSource
import com.music.bitchord.playback.SabrDataSource
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Standalone single-Short ExoPlayer completely isolated from [com.music.bitchord.playback.PlaybackService],
 * so playing Shorts never creates or overwrites a Mini Player entry and plays audio+video in sync.
 */
@OptIn(UnstableApi::class)
object ShortsPlayerEngine {

    private data class CachedShortStream(
        val video: MorpheStreamResolver.VideoStream,
        val audioUrl: String?,
        val fetchedAtMs: Long,
    )

    private const val CACHE_TTL_MS = 10 * 60 * 1000L
    private const val MAX_CACHED_STREAMS = 12
    private const val MAX_HEAD_ENTRIES = 6
    private const val VIDEO_HEAD_BYTES = 262_144
    private const val AUDIO_HEAD_BYTES = 98_304
    private const val DEFAULT_SHORTS_ASPECT = 9f / 16f

    private var appContext: Context? = null
    private var sabrRetryId: String? = null
    private var player: ExoPlayer? = null
    private var activeSurface: TextureView? = null
    private var boundSurface: TextureView? = null
    private var loadedId: String? = null
    private var loadJob: Job? = null
    private val preloadJobs = ConcurrentHashMap<String, Deferred<CachedShortStream?>>()
    private class CachedHead(val bytes: ByteArray, val totalBytes: Long)

    private val headJobs = ConcurrentHashMap<String, Job>()
    private val headCache: MutableMap<String, CachedHead> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedHead>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedHead>?): Boolean =
                size > MAX_HEAD_ENTRIES
        },
    )
    private val streamCache: MutableMap<String, CachedShortStream> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedShortStream>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedShortStream>?): Boolean =
                size > MAX_CACHED_STREAMS
        },
    )
    private val scope = MainScope()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _userPaused = MutableStateFlow(false)
    val userPaused: StateFlow<Boolean> = _userPaused.asStateFlow()

    private val _renderedVideoId = MutableStateFlow<String?>(null)
    val renderedVideoId: StateFlow<String?> = _renderedVideoId.asStateFlow()

    private val _videoAspect = MutableStateFlow(DEFAULT_SHORTS_ASPECT)
    val videoAspect: StateFlow<Float> = _videoAspect.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _errorVideoId = MutableStateFlow<String?>(null)
    val errorVideoId: StateFlow<String?> = _errorVideoId.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var positionJob: Job? = null
    private var trackingJob: Job? = null
    private var stallWatchJob: Job? = null
    private var lastStallReloadId: String? = null
    @Volatile
    private var captionsTickerActive = false

    /** Invoked on the main thread when Shorts starts or resumes playback so Watch playback pauses cleanly. */
    var onPlaybackRequested: (() -> Unit)? = null

    fun setCaptionsTickerActive(active: Boolean) {
        captionsTickerActive = active
        if (!active) {
            positionJob?.cancel()
            positionJob = null
        } else if (_isPlaying.value) {
            startPositionTicker()
        }
    }

    private fun startPositionTicker() {
        if (trackingJob?.isActive != true) {
            trackingJob = scope.launch {
                while (isActive) {
                    val exo = player ?: break
                    val id = loadedId
                    if (id != null && exo.isPlaying) {
                        PlaybackTracker.onProgress(id, (exo.currentPosition / 1000L).coerceAtLeast(0L))
                    }
                    delay(2_500L)
                }
            }
        }
        if (!captionsTickerActive || positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive && captionsTickerActive) {
                val exo = player ?: break
                _positionMs.value = exo.currentPosition.coerceAtLeast(0L)
                delay(250L)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val exo = player ?: return
            if (playbackState == Player.STATE_BUFFERING && exo.playWhenReady) {
                val id = loadedId ?: return
                if (stallWatchJob?.isActive != true && lastStallReloadId != id) {
                    stallWatchJob = scope.launch {
                        delay(8_000L)
                        val current = player ?: return@launch
                        if (loadedId == id &&
                            current.playbackState == Player.STATE_BUFFERING &&
                            current.playWhenReady
                        ) {
                            lastStallReloadId = id
                            streamCache.remove(id)
                            SabrProtocol.trimMemory(aggressive = false)
                            val ctx = activeSurface?.context ?: return@launch
                            retry(ctx, id)
                        }
                    }
                }
            } else {
                stallWatchJob?.cancel()
                stallWatchJob = null
                if (playbackState == Player.STATE_READY) {
                    lastStallReloadId = null
                }
            }
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                _isPlaying.value = false
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying || player?.playWhenReady == false) {
                _isPlaying.value = isPlaying
            }
            if (isPlaying) {
                onPlaybackRequested?.invoke()
                startPositionTicker()
            } else {
                positionJob?.cancel()
                positionJob = null
                trackingJob?.cancel()
                trackingJob = null
                player?.let { _positionMs.value = it.currentPosition.coerceAtLeast(0L) }
            }
        }

        override fun onRenderedFirstFrame() {
            _renderedVideoId.value = loadedId
            loadedId?.let { PlaybackTracker.onPlaying(it, preferWeb = true) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val w = videoSize.width * videoSize.pixelWidthHeightRatio
            if (w > 0f && videoSize.height > 0) {
                _videoAspect.value = (w / videoSize.height).coerceIn(0.25f, 3f)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            stallWatchJob?.cancel()
            stallWatchJob = null
            loadedId?.let { id ->
                streamCache.remove(id)
                val ctx = appContext
                val expiredSabr = error.cause?.message?.contains("SABR stream handle expired", ignoreCase = true) == true
                if (expiredSabr && ctx != null && sabrRetryId != id) {
                    sabrRetryId = id
                    retry(ctx, id)
                    return
                }
                _errorVideoId.value = id
                _errorMessage.value = "Couldn't play Short (${error.errorCodeName}). Tap Retry."
            }
            _isPlaying.value = false
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer {
        val app = context.applicationContext
        appContext = app
        return player ?: ExoPlayer.Builder(app)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(4_000, 12_000, 120, 350)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build(),
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setSeekParameters(SeekParameters.CLOSEST_SYNC)
        .setWakeMode(C.WAKE_MODE_NONE)
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 1f
            addListener(listener)
        }
        .also { player = it }
    }

    private fun currentCap(): Int = if (AppSettings.meteredConnection.value == true) {
        AppSettings.videoQualityCellular.value.maxHeight ?: 720
    } else {
        AppSettings.videoQualityWifi.value.maxHeight ?: 1080
    }

    private fun cachedFor(videoId: String): CachedShortStream? {
        val entry = streamCache[videoId] ?: return null
        if (System.currentTimeMillis() - entry.fetchedAtMs > CACHE_TTL_MS) {
            streamCache.remove(videoId)
            return null
        }
        val videoDead = SabrProtocol.isSabrUri(entry.video.url) &&
            SabrProtocol.handleForUri(entry.video.url) == null
        val audioDead = entry.audioUrl != null &&
            SabrProtocol.isSabrUri(entry.audioUrl) &&
            SabrProtocol.handleForUri(entry.audioUrl) == null
        if (videoDead || audioDead) {
            streamCache.remove(videoId)
            return null
        }
        return entry
    }

    private suspend fun resolveShort(videoId: String): CachedShortStream? {
        cachedFor(videoId)?.let { return it }
        preloadJobs[videoId]?.let { existing ->
            runCatching { existing.await() }.getOrNull()?.let { return it }
        }
        val deferred = preloadJobs.getOrPut(videoId) {
            scope.async(Dispatchers.IO) {
                try {
                    val cap = currentCap()
                    val stream = MorpheStreamResolver.extractVideo(videoId, cap) ?: return@async null
                    val manifestOnly = stream.isLive || isDashStream(stream) || isHlsStream(stream)
                    val audioUrl = if (manifestOnly) {
                        null
                    } else {
                        stream.audioUrl
                            ?: runCatching { MorpheStreamResolver.extractAudio(videoId, maxKbps = 160)?.url }.getOrNull()
                    }
                    CachedShortStream(
                        video = stream,
                        audioUrl = audioUrl,
                        fetchedAtMs = System.currentTimeMillis(),
                    ).also { streamCache[videoId] = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } finally {
                    preloadJobs.remove(videoId)
                }
            }
        }
        return runCatching { deferred.await() }.getOrNull()
    }

    fun preload(videoIds: List<String>) {
        val unique = videoIds.distinct().take(1)
        val firstId = unique.firstOrNull()
        unique.forEach { id ->
            val job = if (cachedFor(id) == null && !preloadJobs.containsKey(id)) {
                scope.launch(Dispatchers.IO) {
                    val resolved = resolveShort(id)
                    if (id == firstId && resolved != null) {
                        warmHeads(resolved)
                    }
                }
            } else null
            if (id == firstId && job == null) {
                cachedFor(id)?.let { resolved ->
                    scope.launch(Dispatchers.IO) { warmHeads(resolved) }
                }
            }
        }
    }

    private fun warmHeads(resolved: CachedShortStream) {
        if (resolved.video.isLive || isDashStream(resolved.video) || isHlsStream(resolved.video)) return
        prefetchHead(resolved.video.url, resolved.video.headers, VIDEO_HEAD_BYTES)
        resolved.audioUrl?.let { prefetchHead(it, resolved.video.headers, AUDIO_HEAD_BYTES) }
    }

    private fun prefetchHead(url: String, headers: Map<String, String>, bytes: Int) {
        if (!SabrProtocol.isSabrUri(url) && !url.startsWith("http", ignoreCase = true)) return
        if (headCache.containsKey(url)) return
        headJobs.computeIfAbsent(url) {
            scope.launch(Dispatchers.IO) {
                try {
                    if (SabrProtocol.isSabrUri(url)) {
                        SabrProtocol.handleForUri(url)?.warmInit()
                        return@launch
                    }
                    val reqBuilder = okhttp3.Request.Builder()
                        .url(url)
                        .header("Range", "bytes=0-${bytes - 1}")
                    headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                    Http.client.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val totalBytes = resp.header("Content-Range")
                                ?.substringAfterLast('/')
                                ?.toLongOrNull()
                                ?: -1L
                            val data = resp.body.bytes()
                            if (data.isNotEmpty()) {
                                headCache[url] = CachedHead(data, totalBytes)
                            }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    headJobs.remove(url)
                }
            }
        }
    }

    fun retry(context: Context, videoId: String) {
        streamCache.remove(videoId)
        if (loadedId == videoId) loadedId = null
        play(context, videoId)
    }

    fun play(context: Context, videoId: String) {
        onPlaybackRequested?.invoke()
        _userPaused.value = false
        if (loadedId == videoId && player != null && _errorVideoId.value != videoId) {
            _isPlaying.value = true
            player?.playWhenReady = true
            return
        }
        loadJob?.cancel()
        // Keep RAM bounded across long Shorts sessions by clearing cold SABR chunks
        // and stale head jobs when switching Shorts.
        SabrProtocol.trimMemory(aggressive = false)
        if (headJobs.size > 4) {
            headJobs.keys.toList().forEach { key ->
                headJobs.remove(key)?.cancel()
            }
        }
        if (loadedId != null && loadedId != videoId) {
            sabrRetryId = null
            PlaybackTracker.onTrackChanged(((player?.currentPosition ?: 0L) / 1000L).coerceAtLeast(0L))
        }
        loadedId = videoId
        _errorVideoId.value = null
        _errorMessage.value = null
        _renderedVideoId.value = null
        boundSurface = null
        _isPlaying.value = true
        _videoAspect.value = cachedFor(videoId)?.video?.aspect?.takeIf { it > 0f } ?: DEFAULT_SHORTS_ASPECT
        val exo = ensurePlayer(context)
        exo.setPlaybackSpeed(1f)
        exo.stop()
        exo.clearMediaItems()
        activeSurface?.let { exo.setVideoTextureView(it) }

        loadJob = scope.launch {
            val resolved = resolveShort(videoId)
            if (loadedId != videoId) return@launch
            if (resolved == null) {
                _errorVideoId.value = videoId
                _errorMessage.value = if (MorpheStreamResolver.lastBotBlocked.value) {
                    "YouTube blocked anonymous playback on this network. Sign in with Google or retry."
                } else {
                    "Couldn't load this Short right now."
                }
                return@launch
            }
            val stream = resolved.video
            if (stream.aspect > 0f) {
                _videoAspect.value = stream.aspect.coerceIn(0.25f, 3f)
            }
            val audioUrl = resolved.audioUrl

            val okHttpFactory = OkHttpDataSource.Factory(Http.client).setDefaultRequestProperties(stream.headers)
            val dataFactory = SabrDataSource.Factory(okHttpFactory)
            val isDash = isDashStream(stream)
            val isHls = !isDash && isHlsStream(stream)
            val finalSource = when {
                isDash -> DashMediaSource.Factory(dataFactory).createMediaSource(MediaItem.fromUri(stream.url))
                isHls -> HlsMediaSource.Factory(dataFactory).createMediaSource(MediaItem.fromUri(stream.url))
                else -> {
                val prefixFactory = DataSource.Factory { PrefixDataSource(dataFactory.createDataSource()) }
                val factory = ProgressiveMediaSource.Factory(ChunkedDataSource.Factory(prefixFactory, 1024L * 1024))
                val videoSource = factory.createMediaSource(MediaItem.fromUri(stream.url))
                if (!audioUrl.isNullOrBlank()) {
                    val audioSource = factory.createMediaSource(MediaItem.fromUri(audioUrl))
                    MergingMediaSource(videoSource, audioSource)
                } else {
                    videoSource
                }
            }
            }
            val currentExo = player ?: return@launch
            currentExo.setMediaSource(finalSource)
            currentExo.playWhenReady = true
            currentExo.prepare()
            activeSurface?.let { view ->
                if (boundSurface !== view) {
                    boundSurface = view
                    currentExo.setVideoTextureView(view)
                }
            }
        }
    }

    fun attachSurface(view: TextureView, videoId: String): () -> Unit {
        val exo = ensurePlayer(view.context)
        activeSurface = view
        if (loadedId == videoId && boundSurface !== view) {
            boundSurface = view
            exo.setVideoTextureView(view)
        }
        return {
            if (activeSurface === view) {
                activeSurface = null
                if (boundSurface === view) {
                    boundSurface = null
                    player?.clearVideoTextureView(view)
                }
            }
        }
    }

    fun togglePlayPause() {
        val exo = player ?: return
        val nextPlay = !exo.playWhenReady
        _userPaused.value = !nextPlay
        _isPlaying.value = nextPlay
        if (nextPlay) onPlaybackRequested?.invoke()
        exo.playWhenReady = nextPlay
    }

    fun setTemporary2xSpeed(active: Boolean) {
        val exo = player ?: return
        val target = if (active) 2f else 1f
        if (exo.playbackParameters.speed != target) {
            exo.setPlaybackSpeed(target)
        }
    }

    fun pause() {
        stallWatchJob?.cancel()
        stallWatchJob = null
        _userPaused.value = true
        _isPlaying.value = false
        player?.setPlaybackSpeed(1f)
        player?.playWhenReady = false
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
        positionJob?.cancel()
        positionJob = null
        trackingJob?.cancel()
        trackingJob = null
        stallWatchJob?.cancel()
        stallWatchJob = null
        lastStallReloadId = null
        if (loadedId != null) {
            PlaybackTracker.onPlaybackFinished(((player?.currentPosition ?: 0L) / 1000L).coerceAtLeast(0L))
        }
        _positionMs.value = 0L
        preloadJobs.values.forEach { it.cancel() }
        preloadJobs.clear()
        headJobs.values.forEach { it.cancel() }
        headJobs.clear()
        headCache.clear()
        loadedId = null
        _errorVideoId.value = null
        _errorMessage.value = null
        _renderedVideoId.value = null
        boundSurface = null
        _isPlaying.value = false
        _videoAspect.value = DEFAULT_SHORTS_ASPECT
        activeSurface = null
        player?.let {
            it.removeListener(listener)
            it.stop()
            it.clearMediaItems()
            it.release()
        }
        player = null
    }

    fun trimMemory(aggressive: Boolean = false) {
        headCache.clear()
        if (aggressive) {
            val active = loadedId
            streamCache.entries.removeAll { it.key != active }
        }
    }

    private fun isDashStream(stream: MorpheStreamResolver.VideoStream): Boolean =
        stream.mimeType.contains("dash", ignoreCase = true) ||
            ".mpd" in stream.url ||
            "/api/manifest/dash" in stream.url

    private fun isHlsStream(stream: MorpheStreamResolver.VideoStream): Boolean =
        stream.isLive ||
            stream.mimeType.contains("mpegURL", ignoreCase = true) ||
            ".m3u8" in stream.url

    /** Serves pre-buffered leading bytes straight from RAM before lazily opening the network upstream. */
    private class PrefixDataSource(
        private val upstream: DataSource,
    ) : DataSource {
        private var pos = 0L
        private var remaining = 0L
        private var prefix: CachedHead? = null
        private var spec: DataSpec? = null
        private var upstreamOpened = false

        override fun addTransferListener(transferListener: TransferListener) {
            upstream.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            spec = dataSpec
            pos = dataSpec.position
            upstreamOpened = false
            val cached = headCache[dataSpec.uri.toString()]
            if (cached != null && pos < cached.bytes.size) {
                prefix = cached
                remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                    dataSpec.length
                } else if (cached.totalBytes > 0L) {
                    (cached.totalBytes - pos).coerceAtLeast(0L)
                } else {
                    C.LENGTH_UNSET.toLong()
                }
                return remaining
            }
            prefix = null
            upstreamOpened = true
            return upstream.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
            if (readLength == 0) return 0
            if (!upstreamOpened) {
                val p = prefix
                if (p != null && pos < p.bytes.size) {
                    val avail = (p.bytes.size - pos).toInt()
                    val cap = if (remaining == C.LENGTH_UNSET.toLong()) {
                        readLength
                    } else {
                        minOf(readLength.toLong(), remaining).toInt()
                    }
                    if (cap <= 0) return C.RESULT_END_OF_INPUT
                    val count = minOf(cap, avail)
                    System.arraycopy(p.bytes, pos.toInt(), buffer, offset, count)
                    pos += count
                    if (remaining != C.LENGTH_UNSET.toLong()) remaining -= count
                    return count
                }
                if (remaining == 0L || (p != null && p.totalBytes > 0L && pos >= p.totalBytes)) {
                    return C.RESULT_END_OF_INPUT
                }
                val nextSpec = requireNotNull(spec).buildUpon()
                    .setPosition(pos)
                    .setLength(remaining)
                    .build()
                upstream.open(nextSpec)
                upstreamOpened = true
            }
            return upstream.read(buffer, offset, readLength)
        }

        override fun getUri(): Uri? = if (upstreamOpened) upstream.uri else spec?.uri

        override fun close() {
            spec = null
            prefix = null
            if (upstreamOpened) {
                upstreamOpened = false
                upstream.close()
            }
        }
    }
}

/**
 * TextureView surface wired cleanly into [ShortsPlayerEngine] without touching PlaybackService,
 * preserving the Short's native aspect ratio centered within bounds (never stretching/distorting).
 */
@Composable
fun ShortsVideoSurface(
    videoId: String,
    holdLastFrame: Boolean = false,
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var textureView by remember(videoId) { mutableStateOf<TextureView?>(null) }
    val videoAspect by ShortsPlayerEngine.videoAspect.collectAsStateWithLifecycle()
    val renderedId by ShortsPlayerEngine.renderedVideoId.collectAsStateWithLifecycle()
    val playing by ShortsPlayerEngine.isPlaying.collectAsStateWithLifecycle()
    val rendered = renderedId == videoId || holdLastFrame
    val awake = rendered && playing
    LaunchedEffect(textureView, awake) {
        textureView?.keepScreenOn = awake
    }
    // Snap TextureView opaque immediately when the first decoded frame arrives while
    // the thumbnail cover overlay on top fades cleanly out — avoiding any black flash.
    val surfaceAlpha = if (rendered) 1f else 0f
    val aspect = videoAspect.coerceIn(0.25f, 3f)

    DisposableEffect(textureView, videoId, isActive) {
        if (!isActive) return@DisposableEffect onDispose {}
        val view = textureView ?: return@DisposableEffect onDispose {}
        val detach = ShortsPlayerEngine.attachSurface(view, videoId)
        onDispose {
            view.keepScreenOn = false
            detach()
        }
    }

    Box(
        modifier = modifier.clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    isOpaque = false
                    this.alpha = 0f
                    textureView = this
                }
            },
            update = { view ->
                textureView = view
                view.alpha = surfaceAlpha
                val opaque = surfaceAlpha >= 0.999f
                if (view.isOpaque != opaque) view.isOpaque = opaque
            },
            onRelease = { view ->
                view.keepScreenOn = false
                if (textureView === view) textureView = null
            },
            modifier = Modifier.layout { measurable, constraints ->
                val width = constraints.maxWidth.coerceAtLeast(1)
                val height = if (constraints.hasBoundedHeight) {
                    constraints.maxHeight.coerceAtLeast(1)
                } else {
                    (width / aspect).roundToInt().coerceAtLeast(1)
                }
                val boundsAspect = width.toFloat() / height
                val wider = boundsAspect > aspect
                // fit = true: preserve native proportions cleanly inside bounds without stretching or cropping
                val (w, h) = if (wider) {
                    (height * aspect).roundToInt().coerceAtLeast(1) to height
                } else {
                    width to (width / aspect).roundToInt().coerceAtLeast(1)
                }
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(width, height) {
                    placeable.place((width - w) / 2, (height - h) / 2)
                }
            },
        )
    }
}
