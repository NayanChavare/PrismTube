package com.music.bitchord.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.music.bitchord.data.innertube.MorpheStreamResolver
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.playback.pip.PipController
import com.music.bitchord.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.SnapshotBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.effects.blur
import com.music.bitchord.ui.components.backdrop.effects.colorControls
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.menuBackdropFrost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * The phone's answers to [PlayerHost]: AppSettings, video surface/quality/PiP
 * bindings, and the music stream's volume.
 */
class AndroidPlayerHost(context: Context) : PlayerHost {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override val settings: PlayerSettingsSource = object : PlayerSettingsSource {
        override val audioQualityCellular get() = AppSettings.audioQualityCellular
        override val audioQualityWifi get() = AppSettings.audioQualityWifi
        override val fullBleedArtwork get() = AppSettings.fullBleedArtwork
        override val showTotalDuration get() = AppSettings.showTotalDuration
        override val hideSongStatus: StateFlow<Boolean> = MutableStateFlow(false)
        override val showQueueHistory get() = AppSettings.showQueueHistory
        override val hideVolumeBar get() = AppSettings.hideVolumeBar
        override val hideStatusBar get() = AppSettings.hideStatusBarInPlayer
        override val lastPlayerScreen get() = AppSettings.lastPlayerScreen
        override val playerTheme get() = AppSettings.playerTheme
        override val meteredConnection get() = AppSettings.meteredConnection
        override val reduceAnimation get() = AppSettings.reduceAnimation
        override val reduceDynamicBlur get() = AppSettings.reduceDynamicBlur
        override val disableBlendEffects get() = AppSettings.disableBlendEffects
        override val showNerdStats get() = AppSettings.showNerdStats
        override val playbackSpeed get() = AppSettings.playbackSpeed

        override fun setLastPlayerScreen(value: LastPlayerScreen) = AppSettings.setLastPlayerScreen(value)
        override fun setPlaybackSpeed(value: Float, persist: Boolean) =
            AppSettings.setPlaybackSpeed(value, persist)
    }

    override val musicVideoSupported: Boolean get() = true

    @Composable
    override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) =
        AndroidMusicVideo(videoId, fit, onRenderedChanged, modifier)

    override val musicVideoAspect: StateFlow<Float> get() = MusicVideoEngine.aspect

    override val musicVideoQuality: StateFlow<MusicVideoQualityUi> get() = MusicVideoEngine.quality

    override fun setMusicVideoQuality(height: Int?) = MusicVideoEngine.setQuality(height)

    override suspend fun fetchVideoAudioTracks(videoId: String) =
        MorpheStreamResolver.fetchAudioTrackOptions(videoId)

    override fun selectedVideoAudioTrack(videoId: String): String? =
        MorpheStreamResolver.preferredAudioTrack(videoId)

    override val pipSupported: Boolean get() = PipController.isSupported()

    override val isInPictureInPicture: StateFlow<Boolean> get() = PipController.isInPip

    override fun requestPip() {
        PipController.requestPip()
    }

    override fun onVideoSurfaceBounds(left: Int, top: Int, right: Int, bottom: Int) {
        PipController.updateBounds(left, top, right, bottom)
    }

    override val volume: SystemVolume by lazy { MusicStreamVolume(app) }

    override fun showMessage(message: String) {
        main.post { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
    }

    @Composable
    override fun rememberPlayerFrost(): PlayerFrost? {
        if (!isGlassSupported()) return null
        val backdrop = rememberSnapshotBackdrop()
        return remember(backdrop) { BackdropPlayerFrost(backdrop) }
    }

    @Composable
    override fun rememberVideoBackdrop(): Any? {
        if (!isGlassSupported()) return null
        return rememberLayerBackdrop()
    }

    @Composable
    override fun Modifier.videoBackdropSource(backdrop: Any?): Modifier {
        val layer = backdrop as? LayerBackdrop ?: return this
        return layerBackdrop(layer)
    }

    @Composable
    override fun Modifier.videoControlFrost(
        backdrop: Any?,
        shape: Shape,
        fill: Color,
    ): Modifier {
        val layer = backdrop as? LayerBackdrop ?: return this
        return drawBackdrop(
            backdrop = layer,
            shape = { shape },
            effects = {
                colorControls(saturation = 1.25f)
                blur(34.dp.toPx() * 0.25f)
            },
            highlight = null,
            shadow = null,
            onDrawSurface = { drawRect(fill) },
            backdropScale = 0.25f,
        )
    }
}

private class MusicStreamVolume(context: Context) : SystemVolume {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val _level = MutableStateFlow(read())
    override val level: StateFlow<Float> = _level.asStateFlow()

    init {
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    refresh()
                }
            },
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    private fun max(): Int = manager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15

    private fun read(): Float =
        (manager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / max()

    override fun set(level: Float) {
        manager?.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max()).roundToInt(), 0)
    }

    override fun refresh() {
        _level.value = read()
    }
}

private class BackdropPlayerFrost(private val backdrop: SnapshotBackdrop) : PlayerFrost {
    @Composable
    override fun Modifier.frostSource(): Modifier = snapshotBackdropSource(backdrop)

    override fun capture() = backdrop.capture()

    override fun release() = backdrop.release()

    override fun Modifier.frostPanel(shape: Shape, fill: Color): Modifier = menuBackdropFrost(backdrop, shape, fill)
}
