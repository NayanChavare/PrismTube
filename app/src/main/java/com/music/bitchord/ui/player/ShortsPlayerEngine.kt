package com.music.bitchord.ui.player

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.music.bitchord.data.innertube.Http
import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.innertube.StreamResolveException
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ChunkedDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Standalone single-Short ExoPlayer completely isolated from [com.music.bitchord.playback.PlaybackService],
 * so playing Shorts never creates or overwrites a Mini Player entry and plays audio+video in sync.
 */
@OptIn(UnstableApi::class)
object ShortsPlayerEngine {

    private var player: ExoPlayer? = null
    private var activeSurface: TextureView? = null
    private var loadedId: String? = null
    private var loadJob: Job? = null
    private val scope = MainScope()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _renderedVideoId = MutableStateFlow<String?>(null)
    val renderedVideoId: StateFlow<String?> = _renderedVideoId.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
        }

        override fun onRenderedFirstFrame() {
            _renderedVideoId.value = loadedId
        }

        override fun onPlayerError(error: PlaybackException) {
            _isPlaying.value = false
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer = player ?: ExoPlayer.Builder(context.applicationContext)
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

    fun play(context: Context, videoId: String) {
        if (loadedId == videoId && player != null) {
            player?.playWhenReady = true
            return
        }
        loadJob?.cancel()
        loadedId = videoId
        _renderedVideoId.value = null
        val exo = ensurePlayer(context)
        exo.stop()
        exo.clearMediaItems()
        activeSurface?.let { exo.setVideoTextureView(it) }

        loadJob = scope.launch {
            val stream = try {
                val cap = if (AppSettings.meteredConnection.value == true) {
                    AppSettings.videoQualityCellular.value.maxHeight ?: 720
                } else {
                    AppSettings.videoQualityWifi.value.maxHeight ?: 1080
                }
                withContext(Dispatchers.IO) {
                    runCatching { InnerTubeXResolver.extractVideo(videoId, cap) }.getOrNull()
                        ?: runCatching { InnerTubeXResolver.extractVideo(videoId, cap, ageRestricted = true) }.getOrNull()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: StreamResolveException) {
                null
            } catch (_: Exception) {
                null
            }
            if (loadedId != videoId || stream == null) return@launch

            val audioUrl = stream.audioUrl ?: withContext(Dispatchers.IO) {
                runCatching { InnerTubeXResolver.extract(videoId, maxKbps = 160)?.url }.getOrNull()
            }
            if (loadedId != videoId) return@launch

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
        activeSurface = view
        val exo = ensurePlayer(view.context)
        if (loadedId == videoId) {
            exo.setVideoTextureView(view)
        }
        return {
            if (activeSurface === view) {
                activeSurface = null
                player?.clearVideoTextureView(view)
            }
        }
    }

    fun togglePlayPause() {
        val exo = player ?: return
        exo.playWhenReady = !exo.playWhenReady
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
        loadedId = null
        _renderedVideoId.value = null
        _isPlaying.value = false
        activeSurface = null
        player?.let {
            it.stop()
            it.clearMediaItems()
        }
    }
}

/** TextureView surface wired cleanly into [ShortsPlayerEngine] without touching PlaybackService. */
@Composable
fun ShortsVideoSurface(
    videoId: String,
    modifier: Modifier = Modifier,
) {
    val holder = remember(videoId) { arrayOfNulls<TextureView>(1) }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
                holder[0] = this
                ShortsPlayerEngine.attachSurface(this, videoId)
            }
        },
        update = { view ->
            holder[0] = view
            ShortsPlayerEngine.attachSurface(view, videoId)
        },
        modifier = modifier,
    )
    DisposableEffect(videoId) {
        onDispose {
            holder[0]?.let { view ->
                ShortsPlayerEngine.attachSurface(view, "")()
            }
        }
    }
}
