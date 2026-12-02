package com.music.bitchord.ui.player

import android.graphics.SurfaceTexture
import android.content.Context
import android.view.TextureView
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.metrolist.innertubex.extraction.StreamResolveException
import com.music.bitchord.data.Http
import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.innertube.PlaybackTracker
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ChunkedDataSource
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
        val video: InnerTubeXResolver.VideoStream,
        val audioUrl: String?,
        val fetchedAtMs: Long,
    )

    private const val CACHE_TTL_MS = 10 * 60 * 1000L
    private const val MAX_CACHED_STREAMS = 12
    private const val DEFAULT_SHORTS_ASPECT = 9f / 16f

    private var player: ExoPlayer? = null
    private var activeSurface: TextureView? = null
    private var loadedId: String? = null
    private var loadJob: Job? = null
    private val preloadJobs = ConcurrentHashMap<String, Deferred<CachedShortStream?>>()
    private val streamCache: MutableMap<String, CachedShortStream> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedShortStream>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedShortStream>?): Boolean =
                size > MAX_CACHED_STREAMS
        },
    )
    private val scope = MainScope()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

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
    @Volatile
    private var captionsTickerActive = false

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
        if (!captionsTickerActive || positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive && captionsTickerActive) {
                val exo = player ?: break
                _positionMs.value = exo.currentPosition.coerceAtLeast(0L)
                delay(180L)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (isPlaying) startPositionTicker() else {
                positionJob?.cancel()
                positionJob = null
                player?.let { _positionMs.value = it.currentPosition.coerceAtLeast(0L) }
            }
        }

        override fun onRenderedFirstFrame() {
            _renderedVideoId.value = loadedId
            loadedId?.let(PlaybackTracker::onPlaying)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val w = videoSize.width * videoSize.pixelWidthHeightRatio
            if (w > 0f && videoSize.height > 0) {
                _videoAspect.value = (w / videoSize.height).coerceIn(0.25f, 3f)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            loadedId?.let { id ->
                streamCache.remove(id)
                _errorVideoId.value = id
                _errorMessage.value = "Couldn't play Short (${error.errorCodeName}). Tap Retry."
            }
            _isPlaying.value = false
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer = player ?: ExoPlayer.Builder(context.applicationContext)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(6_000, 15_000, 250, 600)
                .build(),
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 1f
            addListener(listener)
        }
        .also { player = it }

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
                    val stream = try {
                        InnerTubeXResolver.extractVideo(videoId, cap)
                    } catch (e: StreamResolveException) {
                        if (e.reason == StreamResolveException.Reason.AGE_RESTRICTED) {
                            runCatching { InnerTubeXResolver.extractVideo(videoId, cap, ageRestricted = true) }.getOrNull()
                        } else {
                            null
                        }
                    } ?: return@async null
                    val audioUrl = stream.audioUrl
                        ?: runCatching { InnerTubeXResolver.extract(videoId, maxKbps = 160)?.url }.getOrNull()
                    CachedShortStream(
                        video = stream,
                        audioUrl = audioUrl,
                        fetchedAtMs = System.currentTimeMillis(),
                    ).also { streamCache[videoId] = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: StreamResolveException) {
                    null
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
        videoIds.distinct().take(1).forEach { id ->
            if (cachedFor(id) == null && !preloadJobs.containsKey(id)) {
                scope.launch(Dispatchers.IO) { resolveShort(id) }
            }
        }
    }

    fun retry(context: Context, videoId: String) {
        streamCache.remove(videoId)
        if (loadedId == videoId) loadedId = null
        play(context, videoId)
    }

    fun play(context: Context, videoId: String) {
        if (loadedId == videoId && player != null && _errorVideoId.value != videoId) {
            player?.playWhenReady = true
            return
        }
        loadJob?.cancel()
        loadedId = videoId
        _errorVideoId.value = null
        _errorMessage.value = null
        _renderedVideoId.value = null
        _videoAspect.value = cachedFor(videoId)?.video?.aspect?.takeIf { it > 0f } ?: DEFAULT_SHORTS_ASPECT
        val exo = ensurePlayer(context)
        exo.stop()
        exo.clearMediaItems()
        activeSurface?.let { exo.setVideoTextureView(it) }

        loadJob = scope.launch {
            val resolved = resolveShort(videoId)
            if (loadedId != videoId) return@launch
            if (resolved == null) {
                _errorVideoId.value = videoId
                _errorMessage.value = if (InnerTubeXResolver.lastBotBlocked.value) {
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

            val upstream = OkHttpDataSource.Factory(Http.client)
                .setDefaultRequestProperties(stream.headers)
            val factory = ProgressiveMediaSource.Factory(ChunkedDataSource.Factory(upstream, 1L * 1024 * 1024))
            val videoSource = factory.createMediaSource(MediaItem.fromUri(stream.url))
            val finalSource = if (!audioUrl.isNullOrBlank()) {
                val audioSource = factory.createMediaSource(MediaItem.fromUri(audioUrl))
                MergingMediaSource(videoSource, audioSource)
            } else {
                videoSource
            }
            val currentExo = player ?: return@launch
            currentExo.setMediaSource(finalSource)
            currentExo.playWhenReady = true
            currentExo.prepare()
            activeSurface?.let { currentExo.setVideoTextureView(it) }
        }
    }

    fun attachSurface(view: TextureView, videoId: String): () -> Unit {
        val exo = ensurePlayer(view.context)
        if (activeSurface !== view) {
            activeSurface = view
            if (loadedId == videoId) {
                exo.setVideoTextureView(view)
            }
        } else if (loadedId == videoId) {
            exo.setVideoTextureView(view)
        }
        return {
            if (activeSurface === view) {
                activeSurface = null
                player?.clearVideoTextureView(view)
            }
        }
    }

    internal fun markFrameDrawn(videoId: String) {
        if (loadedId == videoId && player?.playbackState != Player.STATE_IDLE && _renderedVideoId.value != videoId) {
            _renderedVideoId.value = videoId
        }
    }

    fun togglePlayPause() {
        val exo = player ?: return
        exo.playWhenReady = !exo.playWhenReady
    }

    fun pause() {
        player?.playWhenReady = false
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
        positionJob?.cancel()
        positionJob = null
        _positionMs.value = 0L
        preloadJobs.values.forEach { it.cancel() }
        preloadJobs.clear()
        loadedId = null
        _errorVideoId.value = null
        _errorMessage.value = null
        _renderedVideoId.value = null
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
}

/**
 * TextureView surface wired cleanly into [ShortsPlayerEngine] without touching PlaybackService,
 * preserving the Short's native aspect ratio centered within bounds (never stretching/distorting).
 */
@Composable
fun ShortsVideoSurface(
    videoId: String,
    modifier: Modifier = Modifier,
) {
    var textureView by remember(videoId) { mutableStateOf<TextureView?>(null) }
    val videoAspect by ShortsPlayerEngine.videoAspect.collectAsStateWithLifecycle()
    val renderedId by ShortsPlayerEngine.renderedVideoId.collectAsStateWithLifecycle()
    val rendered = renderedId == videoId
    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "shortsVideoAlpha",
    )
    val aspect = videoAspect.coerceIn(0.25f, 3f)

    DisposableEffect(textureView, videoId) {
        val view = textureView ?: return@DisposableEffect onDispose {}
        val detach = ShortsPlayerEngine.attachSurface(view, videoId)
        onDispose { detach() }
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
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = Unit
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                            ShortsPlayerEngine.markFrameDrawn(videoId)
                        }
                    }
                    textureView = this
                }
            },
            update = { view ->
                textureView = view
                view.alpha = alpha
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
