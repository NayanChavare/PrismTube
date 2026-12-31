package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.LastPlayerScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Everything the player takes from the application it is drawn in.
 */
interface PlayerHost {
    val settings: PlayerSettingsSource

    /**
     * Whether this platform shows a video's picture over the playing
     * audio. False keeps every video surface out of the player altogether.
     */
    val musicVideoSupported: Boolean get() = false

    /**
     * The playing video's picture, fitted into these bounds ([fit]) or
     * cropped to fill them. Draws nothing until a frame of [videoId] has
     * landed, reported through [onRenderedChanged].
     */
    @Composable
    fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) = Unit

    /** Whether [videoId] shows its picture. */
    fun showsMusicVideoPicture(videoId: String): Boolean = true

    /** The playing video's width over its height. */
    val musicVideoAspect: StateFlow<Float> get() = DefaultVideoAspect

    /** The heights the playing video offers, and which one is held. */
    val musicVideoQuality: StateFlow<MusicVideoQualityUi> get() = NoVideoQuality

    /** Holds the picture at [height] from now on, or lets it choose with null. Remembered. */
    fun setMusicVideoQuality(height: Int?) = Unit

    /** Fetches selectable original and dubbed audio tracks for [videoId]. */
    suspend fun fetchVideoAudioTracks(videoId: String): List<com.music.bitchord.data.model.AudioTrackOption> = emptyList()

    /** Currently selected audio track id for [videoId], or null for Original audio. */
    fun selectedVideoAudioTrack(videoId: String): String? = null

    /** Whether Picture-in-Picture is available for video playback on this platform. */
    val pipSupported: Boolean get() = false

    /** Whether the host window is currently in Picture-in-Picture mode. */
    val isInPictureInPicture: StateFlow<Boolean> get() = NoPip

    /** Enters Picture-in-Picture mode for the currently playing video. */
    fun requestPip() = Unit

    /** Reports the window bounds of the active video surface for smooth PiP transitions. */
    fun onVideoSurfaceBounds(left: Int, top: Int, right: Int, bottom: Int) = Unit

    /** The system output level the player's volume bar drives, if it drives one. */
    val volume: SystemVolume

    /** A short, non-blocking notice — a Toast on the phone. */
    fun showMessage(message: String)

    @Composable
    fun rememberPlayerFrost(): PlayerFrost? = null

    /** Optional live video backdrop (Android 12–17 QPR0 fallback behind video controls). */
    @Composable
    fun rememberVideoBackdrop(): Any? = null

    /** Marks the live video layer sampled by [rememberVideoBackdrop]. */
    @Composable
    fun Modifier.videoBackdropSource(backdrop: Any?): Modifier = this

    /** Draws live frosted blur over [backdrop] matching Android 17 QPR2 glass surfaces. */
    @Composable
    fun Modifier.videoControlFrost(
        backdrop: Any?,
        shape: androidx.compose.ui.graphics.Shape,
        fill: androidx.compose.ui.graphics.Color,
    ): Modifier = this
}

private val DefaultVideoAspect = MutableStateFlow(16f / 9f)

private val NoVideoQuality = MutableStateFlow(MusicVideoQualityUi())

private val NoPip = MutableStateFlow(false)

/** What the video quality box draws — the web player's VideoQuality, by the same rules. */
data class MusicVideoQualityUi(
    /** Every height the loaded video offers, largest first. */
    val heights: List<Int> = emptyList(),
    /** The listener's pick, or null for Auto. */
    val held: Int? = null,
    /** The height actually on screen. */
    val activeHeight: Int? = null,
)

/** How a height is named on screen: the marketing name where there is one, the height otherwise. */
internal fun videoQualityLabel(height: Int): String = when {
    height >= 4320 -> "8K"
    height >= 2160 -> "4K"
    height >= 1440 -> "2K"
    height >= 1080 -> "FullHD"
    height >= 720 -> "HD"
    else -> "${height}p"
}

/** Whether [song]'s picture can be shown here — a video, on a platform that plays one. */
fun showsMusicVideo(song: Song): Boolean =
    song.isVideo && PlayerPlatform.host.musicVideoSupported &&
        PlayerPlatform.host.showsMusicVideoPicture(song.videoId)

/** @see PlayerHost.MusicVideo */
@Composable
internal fun MusicVideoSurface(
    videoId: String,
    modifier: Modifier = Modifier,
    fit: Boolean = true,
    onRenderedChanged: (Boolean) -> Unit = {},
) = PlayerPlatform.host.MusicVideo(videoId, fit, onRenderedChanged, modifier)

/** Where the installed [PlayerHost] lives. */
object PlayerPlatform {
    @Volatile
    private var installed: PlayerHost? = null

    val host: PlayerHost
        get() = installed ?: error("PlayerPlatform.install() was never called")

    fun install(host: PlayerHost) {
        installed = host
    }
}

/** The settings the player reads, named and typed as the phone's AppSettings has them. */
interface PlayerSettingsSource {
    val audioQualityCellular: StateFlow<AudioQuality>
    val audioQualityWifi: StateFlow<AudioQuality>
    val fullBleedArtwork: StateFlow<Boolean>
    val showTotalDuration: StateFlow<Boolean>
    val doubleTapSeekSeconds: StateFlow<Int> get() = defaultDoubleTapSeekSeconds
    val hideSongStatus: StateFlow<Boolean>
    val showQueueHistory: StateFlow<Boolean>
    val hideVolumeBar: StateFlow<Boolean>
    /** Hide the device status bar while the player is up. Always false where there is none. */
    val hideStatusBar: StateFlow<Boolean>
    val lastPlayerScreen: StateFlow<LastPlayerScreen>
    val meteredConnection: StateFlow<Boolean?>
    val reduceAnimation: StateFlow<Boolean>
    val reduceDynamicBlur: StateFlow<Boolean>
    /** Turns [LocalPlayerChrome] off: glyphs and text over the artwork in plain white. */
    val disableBlendEffects: StateFlow<Boolean>
    val showNerdStats: StateFlow<Boolean>
    val playbackSpeed: StateFlow<Float> get() = defaultPlaybackSpeed
    val playerGesturesEnabled: StateFlow<Boolean> get() = defaultPlayerGesturesEnabled

    fun setLastPlayerScreen(value: LastPlayerScreen)
    fun setPlaybackSpeed(value: Float, persist: Boolean = true) = Unit
    fun setShowTotalDuration(value: Boolean) = Unit
}

/** The player's name for the installed host's settings, read where AppSettings used to be. */
internal val PlayerSettings: PlayerSettingsSource
    get() = PlayerPlatform.host.settings

private val defaultPlaybackSpeed: StateFlow<Float> = MutableStateFlow(1.0f)
private val defaultPlayerGesturesEnabled: StateFlow<Boolean> = MutableStateFlow(false)
private val defaultDoubleTapSeekSeconds: StateFlow<Int> = MutableStateFlow(10)

/** A system output level, 0..1, and the means to set it. */
interface SystemVolume {
    /** The level as the system reports it, following hardware keys and other apps. */
    val level: StateFlow<Float>
    fun set(level: Float)

    /**
     * Reads the level again. Android keeps one media volume per output and
     * swaps which is in force on a route change without announcing it.
     */
    fun refresh()
}

/** Media3's repeat modes, by value, so the transport can speak them without Media3. */
object RepeatModes {
    const val OFF = 0
    const val ONE = 1
    const val ALL = 2
}

@Composable
internal fun rememberRemoteArtworkUrl(song: Song?): String? = song?.thumbnailUrl
