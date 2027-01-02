package com.music.bitchord.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp as lerpRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.AudioTrackOption
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.PLAYER_ART_PX
import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.VideoCaptionCue
import com.music.bitchord.data.model.VideoCaptionTrack
import com.music.bitchord.data.model.isMixPlayback
import com.music.bitchord.playback.BACK_RESTARTS_AFTER_MS
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.like
import com.music.bitchord.sharedui.resources.more
import com.music.bitchord.sharedui.resources.remove_from_liked
import com.music.bitchord.ui.components.ExplicitBadge
import com.music.bitchord.ui.components.menuAnchor
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.theme.HideStatusBar
import com.music.bitchord.ui.theme.HideSystemBars
import com.music.bitchord.ui.theme.StatusBarIcons
import com.music.bitchord.ui.theme.rememberScreenOrientation
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.jetbrains.compose.resources.stringResource

/** Full-resolution artwork size requested by player cover and same-size widgets. */
internal const val ART_PX = PLAYER_ART_PX

/** Retry budget for a transient cover image failure. */
internal const val ART_RETRIES = 3

/** Delay before retrying a failed cover load. */
internal const val ART_RETRY_DELAY_MS = 1_500L

/** Distance within which the player's reported position releases the pending scrub position. */
internal const val SEEK_SETTLE_TOLERANCE_MS = 1_500L

/** Maximum time a dropped scrub handle stays pinned while waiting for seek settlement. */
internal const val SEEK_SETTLE_TIMEOUT_MS = 4_000L

internal val PLAYER_GUTTER = 30.dp
internal val PLAYER_MAX_WIDTH = 560.dp

private val TABLET_PLAYER_MIN_WIDTH = 700.dp
private val LANDSCAPE_PLAYER_MIN_WIDTH = 560.dp
private val IN_PLACE_VIDEO_FULLSCREEN_MIN_SIDE = 600.dp

/** Whether full-bleed artwork mode is meaningful on a window of [windowWidth]. */
fun fullBleedArtworkAvailable(windowWidth: Dp): Boolean =
    playerFillsWindow(windowWidth) || tabletSizedPlayer(windowWidth)

private fun playerFillsWindow(windowWidth: Dp): Boolean =
    windowWidth <= PLAYER_MAX_WIDTH + PLAYER_GUTTER * 2

private fun tabletSizedPlayer(windowWidth: Dp): Boolean =
    windowWidth >= TABLET_PLAYER_MIN_WIDTH

/** Whether the window has landscape proportions wide enough for landscape video/player layout. */
fun landscapePlayerAvailable(windowWidth: Dp, windowHeight: Dp): Boolean =
    windowWidth > windowHeight && windowWidth >= LANDSCAPE_PLAYER_MIN_WIDTH

internal fun upgradeVideoPreviewThumb(videoId: String, raw: String?, isVideo: Boolean = true): String? {
    val clean = raw?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("//")) "https:$it" else it }
    if (videoId.length != 11) return clean
    val isLowYtImg = clean == null ||
        (clean.contains("ytimg.com/") && (
            clean.contains("/hqdefault.") ||
                clean.contains("/mqdefault.") ||
                clean.contains("/sddefault.") ||
                clean.contains("/default.") ||
                clean.contains("/frame0.") ||
                clean.contains("/vi_webp/") ||
                clean.contains("sqp=")
            )) ||
        (isVideo && clean.contains("googleusercontent.com"))
    return if (isLowYtImg) "https://i.ytimg.com/vi/$videoId/hq720.jpg" else clean
}

private fun videoFullscreenInPlace(windowWidth: Dp, windowHeight: Dp): Boolean =
    minOf(windowWidth, windowHeight) >= IN_PLACE_VIDEO_FULLSCREEN_MIN_SIDE

private class WatchDockFrame {
    var anchor: Offset? by mutableStateOf(null)
    var anchorFor = IntSize.Zero
}

/**
 * Primary Watch & Player screen for PrismTube videos (portrait watch layout,
 * landscape/tablet in-place fullscreen video player, captions/audio-track/quality/speed sheets,
 * plus a clean audio fallback with queue drawer if a non-video item is played).
 */
@Composable
fun NowPlayingScreen(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    autoplayEnabled: Boolean,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit = {},
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    previousRestarts: () -> Boolean = { position.positionMs > BACK_RESTARTS_AFTER_MS },
    onSeek: (Long) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLoopVideo: () -> Unit = { onCycleRepeat() },
    onToggleAutoplay: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveInQueue: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onQueueSongMenu: (Int, Song) -> Unit = { _, _ -> },
    onQueueSwipeToQueue: suspend (Int, Song) -> Boolean = { _, _ -> false },
    queueUndoNotice: @Composable (HazeState) -> Unit = {},
    onQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { _, _ -> false },
    onQueueRemoveEntries: suspend (List<QueueEntryIdentity>) -> Unit = {},
    onQueueAddAllToPlaylist: (List<Song>) -> Unit = {},
    onOpenMenu: () -> Unit,
    onSave: () -> Unit = onOpenMenu,
    inWatchLater: Boolean = false,
    onToggleWatchLater: (() -> Unit)? = null,
    onSaveToPlaylist: (() -> Unit)? = null,
    onDownloadVideo: (() -> Unit)? = null,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    windowWidth: Dp,
    windowHeight: Dp,
    menuOpen: () -> Boolean = { false },
    onPlayRelated: (Song) -> Unit = {},
    onShare: () -> Unit = {},
    onMinimize: () -> Unit = {},
    onSelectAudioTrack: (String?) -> Unit = {},
    bottomInset: Dp = 0.dp,
    expandFraction: Float = 1f,
    onDragDown: (Float) -> Unit = {},
    onDragEnd: (Float) -> Unit = {},
    onVideoFullscreenChanged: (Boolean) -> Unit = {},
    onVideoFullscreenProgress: (Float) -> Unit = {},
    isLive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val remoteArt = rememberRemoteArtworkUrl(song)
    val videoMode = showsMusicVideo(song)

    StatusBarIcons(dark = false)
    val hideStatusBar by PlayerSettings.hideStatusBar.collectAsStateWithLifecycle()
    HideStatusBar(hideStatusBar)

    val playerHaze = remember { HazeState() }
    val queueHaze = remember { HazeState() }

    var showVideoSettings by remember { mutableStateOf(false) }
    var showVideoQuality by remember { mutableStateOf(false) }
    var showVideoSpeed by remember { mutableStateOf(false) }
    var showCaptionsSheet by remember { mutableStateOf(false) }
    var showAudioTrackSheet by remember { mutableStateOf(false) }
    var showVideoSave by remember { mutableStateOf(false) }
    var returnToVideoSettings by remember { mutableStateOf(false) }

    val playbackSpeed by PlayerSettings.playbackSpeed.collectAsStateWithLifecycle()
    var preHoldSpeed by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            preHoldSpeed?.let { PlayerSettings.setPlaybackSpeed(it, persist = false) }
            preHoldSpeed = null
        }
    }
    val onHoldSpeed2x: (Boolean) -> Unit = { holding ->
        if (holding) {
            if (preHoldSpeed == null) preHoldSpeed = playbackSpeed
            PlayerSettings.setPlaybackSpeed(2.0f, persist = false)
        } else {
            preHoldSpeed?.let { PlayerSettings.setPlaybackSpeed(it, persist = false) }
            preHoldSpeed = null
        }
    }

    var preferredCaptionLang by rememberSaveable { mutableStateOf<String?>(null) }
    var audioTracks by remember(song.videoId) { mutableStateOf<List<AudioTrackOption>>(emptyList()) }
    var selectedAudioTrackId by remember(song.videoId) {
        mutableStateOf(PlayerPlatform.host.selectedVideoAudioTrack(song.videoId))
    }
    var captionTracks by remember(song.videoId) { mutableStateOf<List<VideoCaptionTrack>>(emptyList()) }
    var selectedCaption by remember(song.videoId) { mutableStateOf<VideoCaptionTrack?>(null) }
    var captionCues by remember(selectedCaption?.baseUrl) { mutableStateOf<List<VideoCaptionCue>>(emptyList()) }

    LaunchedEffect(song.videoId, videoMode, preferredCaptionLang, showCaptionsSheet) {
        if (!videoMode) {
            captionTracks = emptyList()
            selectedCaption = null
            return@LaunchedEffect
        }
        val lang = preferredCaptionLang
        if (lang == null && !showCaptionsSheet) {
            selectedCaption = null
            return@LaunchedEffect
        }
        val tracks = YtMusicRepository.youtubeCaptions(song.videoId).getOrNull().orEmpty()
        captionTracks = tracks
        selectedCaption = if (lang != null) {
            tracks.firstOrNull { it.languageCode.equals(lang, ignoreCase = true) }
                ?: tracks.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                ?: tracks.firstOrNull()
        } else {
            null
        }
    }
    LaunchedEffect(song.videoId, videoMode) {
        if (!videoMode) {
            audioTracks = emptyList()
            return@LaunchedEffect
        }
        audioTracks = PlayerPlatform.host.fetchVideoAudioTracks(song.videoId)
    }
    LaunchedEffect(selectedCaption?.baseUrl) {
        val track = selectedCaption
        captionCues = if (track == null) {
            emptyList()
        } else {
            YtMusicRepository.youtubeCaptionCues(track.baseUrl).getOrNull().orEmpty()
        }
    }

    var videoRendered by remember(song.videoId) { mutableStateOf(false) }
    val videoAspectState = PlayerPlatform.host.musicVideoAspect.collectAsStateWithLifecycle()
    val screenOrientation = rememberScreenOrientation()
    var fullscreenRequested by remember { mutableStateOf(false) }
    val sideways = landscapePlayerAvailable(windowWidth, windowHeight)
    LaunchedEffect(sideways) { if (!sideways) fullscreenRequested = false }

    val fullscreenInPlace = videoFullscreenInPlace(windowWidth, windowHeight)
    var inPlaceFullscreen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(fullscreenInPlace, videoMode) {
        if (!fullscreenInPlace || !videoMode) inPlaceFullscreen = false
    }
    val videoFullscreen = videoMode && if (fullscreenInPlace) inPlaceFullscreen else sideways
    val latestFullscreenCb by rememberUpdatedState(onVideoFullscreenChanged)
    val latestFullscreenProgressCb by rememberUpdatedState(onVideoFullscreenProgress)
    LaunchedEffect(videoFullscreen) { latestFullscreenCb(videoFullscreen) }
    DisposableEffect(Unit) {
        onDispose {
            latestFullscreenProgressCb(0f)
            latestFullscreenCb(false)
        }
    }

    val enterFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = true
        } else {
            fullscreenRequested = true
            screenOrientation.landscape()
        }
    }
    val exitFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = false
        } else {
            fullscreenRequested = false
            screenOrientation.portrait()
        }
    }

    var queueOpen by rememberSaveable { mutableStateOf(false) }
    val queueSelection = remember { QueueSelectionState() }
    val watchSheetState = remember(song.videoId) {
        WatchSheetState(YtMusicRepository.cachedWatchInfo(song.videoId))
    }
    LaunchedEffect(song.videoId, videoMode) {
        if (!videoMode) return@LaunchedEffect
        YtMusicRepository.rememberChannelAvatar(song.artistId, song.channelAvatarUrl)
        if (watchSheetState.watchInfoState.value != null) return@LaunchedEffect
        val cached = YtMusicRepository.cachedWatchInfo(song.videoId)
        if (cached != null) {
            watchSheetState.watchInfoState.value = cached
            return@LaunchedEffect
        }
        val info = YtMusicRepository.youtubeWatchInfo(song.videoId).getOrNull()
        info?.likeStatus?.let { status ->
            com.music.bitchord.data.LikeState.rememberStated(song.videoId, status)
        }
        watchSheetState.watchInfoState.value = info
    }
    val scrub = rememberPlayerScrub(song.videoId, position, durationMs)
    val shown: () -> Float = { scrub.shown(position.positionMs, durationMs) }
    val isLiveStream = isLive || song.durationText?.trim().equals("LIVE", ignoreCase = true)

    val currentMenuOpen by rememberUpdatedState(menuOpen)
    val overlayOpen = remember {
        derivedStateOf {
            currentMenuOpen() || showVideoSettings || showVideoQuality || showVideoSpeed || showCaptionsSheet || showAudioTrackSheet || showVideoSave
        }
    }

    val closeSubMenus: () -> Unit = {
        showVideoQuality = false
        showVideoSpeed = false
        showCaptionsSheet = false
        showAudioTrackSheet = false
        showVideoSave = false
        returnToVideoSettings = false
    }
    val backToVideoSettings: () -> Unit = {
        closeSubMenus()
        showVideoSettings = true
    }
    val canInlineSave = onToggleWatchLater != null && onSaveToPlaylist != null && onDownloadVideo != null

    PlayerBackHandler(
        enabled = if (fullscreenInPlace) videoFullscreen else sideways && (videoMode || fullscreenRequested),
        onBack = exitFullscreen,
    )
    PlayerBackHandler(enabled = !videoMode && queueOpen) {
        if (queueSelection.active) queueSelection.clear() else queueOpen = false
    }
    PlayerBackHandler(enabled = showVideoSettings) { showVideoSettings = false }
    PlayerBackHandler(enabled = showVideoQuality) { if (returnToVideoSettings) backToVideoSettings() else closeSubMenus() }
    PlayerBackHandler(enabled = showVideoSpeed) { if (returnToVideoSettings) backToVideoSettings() else closeSubMenus() }
    PlayerBackHandler(enabled = showCaptionsSheet) { if (returnToVideoSettings) backToVideoSettings() else closeSubMenus() }
    PlayerBackHandler(enabled = showAudioTrackSheet) { if (returnToVideoSettings) backToVideoSettings() else closeSubMenus() }
    PlayerBackHandler(enabled = showVideoSave) { if (returnToVideoSettings) backToVideoSettings() else closeSubMenus() }

    val onScrub: (Float) -> Unit = scrub::drag
    val onScrubFinished: () -> Unit = {
        haptics.play(Haptic.Select)
        scrub.release(onSeekFraction)
    }

    val playerOverlays: @Composable () -> Unit = {
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // Keep floating player sheets clear of the bottom nav bar pill even when
        // bottomInset is halved while the Watch surface is open.
        val drawerBottomPadding = if (videoFullscreen) {
            16.dp
        } else {
            // Only the bottom nav bar pill is visible over Watch (no mini-player),
            // so anchor directly above the nav bar rather than `bottomInset` (which
            // can include the hidden mini-player's height).
            navBarBottom.coerceAtLeast(15.dp) + 76.dp
        }
        if (showVideoSettings) {
            val activeAudioTrackLabel = audioTracks
                .firstOrNull { it.trackId == selectedAudioTrackId }
                ?.displayName
                ?: audioTracks.firstOrNull { it.isOriginal }?.displayName
                ?: "Original"
            VideoSettingsSheet(
                hazeState = playerHaze,
                fullscreen = videoFullscreen,
                playbackSpeed = playbackSpeed,
                captionLabel = selectedCaption?.label ?: "Off",
                audioTracksAvailable = audioTracks.size > 1,
                audioTrackLabel = activeAudioTrackLabel,
                loopEnabled = repeatMode == RepeatModes.ONE,
                likeStatus = likeStatus,
                onOpenSpeed = {
                    showVideoSettings = false
                    returnToVideoSettings = true
                    showVideoSpeed = true
                },
                onOpenQuality = {
                    showVideoSettings = false
                    returnToVideoSettings = true
                    showVideoQuality = true
                },
                onOpenCaptions = {
                    showVideoSettings = false
                    returnToVideoSettings = true
                    showCaptionsSheet = true
                },
                onOpenAudioTrack = {
                    showVideoSettings = false
                    returnToVideoSettings = true
                    showAudioTrackSheet = true
                },
                onToggleLoop = onToggleLoopVideo,
                onToggleLike = onToggleLike,
                onToggleDislike = onToggleDislike,
                onSave = {
                    showVideoSettings = false
                    if (canInlineSave) {
                        returnToVideoSettings = true
                        showVideoSave = true
                    } else {
                        onSave()
                    }
                },
                onDismiss = { showVideoSettings = false },
                bottomPadding = drawerBottomPadding,
            )
        }
        if (showVideoQuality) {
            VideoQualitySheet(
                hazeState = playerHaze,
                onDismiss = closeSubMenus,
                bottomPadding = drawerBottomPadding,
                onBack = if (returnToVideoSettings) backToVideoSettings else null,
            )
        }
        if (showVideoSpeed) {
            VideoSpeedSheet(
                hazeState = playerHaze,
                selectedSpeed = playbackSpeed,
                onSelect = { speed -> PlayerSettings.setPlaybackSpeed(speed, persist = true) },
                onDismiss = closeSubMenus,
                bottomPadding = drawerBottomPadding,
                onBack = if (returnToVideoSettings) backToVideoSettings else null,
            )
        }
        if (showAudioTrackSheet) {
            VideoAudioTracksSheet(
                hazeState = playerHaze,
                tracks = audioTracks,
                selectedTrackId = selectedAudioTrackId,
                onSelect = { chosen ->
                    selectedAudioTrackId = chosen
                    onSelectAudioTrack(chosen)
                },
                onDismiss = closeSubMenus,
                bottomPadding = drawerBottomPadding,
                onBack = if (returnToVideoSettings) backToVideoSettings else null,
            )
        }
        if (showCaptionsSheet) {
            VideoCaptionsSheet(
                hazeState = playerHaze,
                tracks = captionTracks,
                selected = selectedCaption,
                onSelect = { chosen ->
                    selectedCaption = chosen
                    preferredCaptionLang = chosen?.languageCode
                },
                onDismiss = closeSubMenus,
                bottomPadding = drawerBottomPadding,
                onBack = if (returnToVideoSettings) backToVideoSettings else null,
            )
        }
        if (showVideoSave && canInlineSave) {
            VideoSaveSheet(
                hazeState = playerHaze,
                title = song.title,
                signedIn = signedIn,
                inWatchLater = inWatchLater,
                onDismiss = closeSubMenus,
                onToggleWatchLater = {
                    closeSubMenus()
                    onToggleWatchLater()
                },
                onSaveToPlaylist = {
                    closeSubMenus()
                    onSaveToPlaylist()
                },
                onDownload = {
                    closeSubMenus()
                    onDownloadVideo()
                },
                bottomPadding = drawerBottomPadding,
                onBack = if (returnToVideoSettings) backToVideoSettings else null,
            )
        }
    }

    val dock = LocalPlayerDock.current
    if (dock != null) {
        DisposableEffect(dock) {
            dock.attached = true
            onDispose { dock.attached = false }
        }
    }
    val dockFrame = remember { WatchDockFrame() }
    val videoDockHost: Modifier = Modifier.then(
        if (dock != null) {
            Modifier.onGloballyPositioned { coordinates ->
                if (dockFrame.anchor != null && dockFrame.anchorFor == coordinates.size) {
                    return@onGloballyPositioned
                }
                val offset = dock.offset() ?: return@onGloballyPositioned
                dockFrame.anchorFor = coordinates.size
                dockFrame.anchor = coordinates.positionOnScreen() - Offset(0f, offset.roundToInt().toFloat())
                if (!dock.attached) dock.attached = true
            }
        } else {
            Modifier
        },
    )

    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val frostOff by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val frost = if (frostOff) null else PlayerPlatform.host.rememberPlayerFrost()
    val disableBlendEffects by PlayerSettings.disableBlendEffects.collectAsStateWithLifecycle()

    FrostedPlayerFrame(
        modifier = modifier,
        chrome = !disableBlendEffects && !videoFullscreen && !videoMode,
        softened = true,
        frost = frost,
        live = false,
        hazeState = playerHaze.takeIf { !frostOff },
        overlayOpen = { overlayOpen.value && !currentMenuOpen() },
        overlays = playerOverlays,
    ) {
        var chainedSeekTargetMs by remember(song.videoId) { mutableStateOf(0L) }
        var chainedSeekAtNanos by remember(song.videoId) { mutableStateOf(0L) }
        var chainedSeekBaseSeeks by remember(song.videoId) { mutableStateOf(-1) }
        val onSeekBy: (Long) -> Unit = { deltaMs ->
            val nowNanos = System.nanoTime()
            val baseMs = if (chainedSeekBaseSeeks == position.seeks &&
                nowNanos - chainedSeekAtNanos in 0L..1_200_000_000L
            ) {
                chainedSeekTargetMs
            } else {
                position.positionMs
            }
            val maxMs = if (durationMs > 0L) durationMs else Long.MAX_VALUE
            val targetMs = (baseMs + deltaMs).coerceIn(0L, maxMs)
            chainedSeekTargetMs = targetMs
            chainedSeekAtNanos = nowNanos
            chainedSeekBaseSeeks = position.seeks
            onSeek(targetMs)
        }
        val activeCaptionText: () -> String? = captionText@{
            if (selectedCaption == null || captionCues.isEmpty()) return@captionText null
            val posMs = position.positionMs
            captionCues.lastOrNull { posMs >= it.startMs && posMs <= it.endMs }?.text
        }
        val pastRestartPoint = previousRestarts()
        val art = rememberPlayerArtwork(remoteArt)
        val nextUpRelated = if (song.isMixPlayback()) {
            null
        } else {
            watchSheetState.watchInfoState.value?.relatedVideos?.firstOrNull()
        }
        val effectiveHasNext = hasNext || nextUpRelated != null
        val effectiveOnNext: () -> Unit = {
            if (hasNext) {
                onNext()
            } else {
                nextUpRelated?.let(onPlayRelated)
            }
        }

        if (videoMode) {
            PlayerBackHandler(enabled = videoFullscreen) { exitFullscreen() }
            HideSystemBars(videoFullscreen)
            // Use a pure GPU spring morph for in-place (tablet/foldable) fullscreen transitions.
            // On phones that rotate portrait <-> landscape, snap immediately so Android's window
            // rotation owns the transition instead of fighting a stale portrait/landscape rect.
            val fsProgressState = animateFloatAsState(
                targetValue = if (videoFullscreen) 1f else 0f,
                animationSpec = if (reduceAnimation || !fullscreenInPlace) {
                    snap()
                } else {
                    spring(
                        dampingRatio = 0.88f,
                        stiffness = 340f,
                        visibilityThreshold = 0.001f,
                    )
                },
                label = "videoFullscreenMorph",
            )
            val watchLayerVisible = true
            val fullscreenLayerVisible by remember { derivedStateOf { fsProgressState.value > 0.02f } }
            val videoLayerElevated by remember { derivedStateOf { fsProgressState.value > 0.001f } }
            LaunchedEffect(Unit) {
                snapshotFlow { fsProgressState.value }
                    .collect { latestFullscreenProgressCb(it.coerceIn(0f, 1f)) }
            }
            var containerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
            var watchVideoRectInRoot by remember { mutableStateOf(Rect.Zero) }
            var watchVideoCorner by remember { mutableStateOf(0.dp) }
            // Reset cached Watch geometry on orientation flips so returning to portrait never
            // reuses stale landscape coordinates.
            LaunchedEffect(sideways, fullscreenInPlace) {
                if (!fullscreenInPlace) {
                    watchVideoRectInRoot = Rect.Zero
                }
            }
            val density = LocalDensity.current
            val videoAspect = videoAspectState.value.coerceAtLeast(0.25f)
            val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
            val liveVideoBackdrop = if (!reduceDynamicBlur && !backdropRenderEffectSupported) {
                PlayerPlatform.host.rememberVideoBackdrop()
            } else {
                null
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .then(videoDockHost)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached && fsProgressState.value <= 0.001f) {
                            containerOriginInRoot = coords.positionInRoot()
                        }
                    },
            ) {
                val containerW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val containerH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

                // Layer 1: Opaque Watch background behind everything when not using the
                // host container morph (which paints a single smooth fading backdrop).
                val watchBgColor = MaterialTheme.colorScheme.background
                val isDocking by remember(dock) {
                    androidx.compose.runtime.derivedStateOf {
                        dock != null && dock.containerMorph && dock.openFraction() < 0.999f
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(0f)
                        .graphicsLayer {
                            alpha = if (dock?.containerMorph == true) 0f else 1f
                        }
                        .background(watchBgColor),
                )

                // Layer 2: Pure black fullscreen backdrop behind the expanding video frame
                // and ABOVE Watch UI (Up next, title, comments) so nothing ghosts over the video.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.5f)
                        .graphicsLayer {
                            val t = fsProgressState.value.coerceIn(0f, 1f)
                            alpha = t * t * (3f - 2f * t)
                        }
                        .background(Color.Black),
                )

                // Layer 3: THE ONE SINGLE MusicVideoSurface (TextureView).
                // Laid out ONCE at full container size and transformed purely via graphicsLayer
                // (scaleX/scaleY/translationX/translationY) so entering/exiting fullscreen never
                // re-measures or resizes the live TextureView per frame.
                val fullRect = Rect(0f, 0f, containerW, containerH)
                val hasWatchRect = watchVideoRectInRoot.width > 1f &&
                    watchVideoRectInRoot.height > 1f &&
                    watchVideoRectInRoot.width <= containerW * 1.1f &&
                    watchVideoRectInRoot.height <= containerH * 1.1f
                val startRect = if (hasWatchRect) {
                    watchVideoRectInRoot.translate(-containerOriginInRoot.x, -containerOriginInRoot.y)
                } else {
                    fullRect
                }
                val fullWider = (containerW / containerH) > videoAspect
                val fitFullW = if (fullWider) containerH * videoAspect else containerW
                val fitFullH = if (fullWider) containerH else containerW / videoAspect
                val startW = startRect.width.coerceAtLeast(1f)
                val startH = startRect.height.coerceAtLeast(1f)
                val startWider = (startW / startH) > videoAspect
                val fitStartW = if (startWider) startH * videoAspect else startW
                val restScale = if (hasWatchRect && fitFullW > 1f) {
                    (fitStartW / fitFullW).coerceIn(0.05f, 1f)
                } else {
                    1f
                }
                val restTx = if (hasWatchRect) startRect.center.x - fullRect.center.x else 0f
                val restTy = if (hasWatchRect) startRect.center.y - fullRect.center.y else 0f
                val watchCornerPx = with(density) { watchVideoCorner.toPx() }
                val videoW = fitFullW.roundToInt().coerceAtLeast(1)
                val videoH = fitFullH.roundToInt().coerceAtLeast(1)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (videoLayerElevated || isDocking) 4f else 1f)
                        .then(
                            if (liveVideoBackdrop != null) {
                                with(PlayerPlatform.host) { Modifier.videoBackdropSource(liveVideoBackdrop) }
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val thumbModel = remember(song.videoId, song.thumbnailUrl, song.isVideo) {
                        upgradeVideoPreviewThumb(song.videoId, song.thumbnailUrl, song.isVideo)
                    } ?: art.request
                    val miniArtPxCorner: (Float) -> Float = { openNow ->
                        val miniCornerPx = with(density) { (dock?.miniArtCorner() ?: 8.dp).toPx() }
                        miniCornerPx + (watchCornerPx - miniCornerPx) * openNow
                    }
                    // While loading in Watch mode, fill the Watch hero slot directly — and during
                    // mini-player <-> Watch morphs, fly straight between the mini-player cover and
                    // startRect just like PrismTube-Music's shared-element artwork portal.
                    if (!videoRendered && !videoFullscreen && hasWatchRect) {
                        AsyncImage(
                            model = thumbModel,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .layout { measurable, _ ->
                                    val w = startW.roundToInt().coerceAtLeast(1)
                                    val h = startH.roundToInt().coerceAtLeast(1)
                                    val placeable = measurable.measure(Constraints.fixed(w, h))
                                    layout(w, h) { placeable.place(0, 0) }
                                }
                                .graphicsLayer {
                                    val openNow = if (dock?.containerMorph == true) dock.openFraction() else 1f
                                    val mini = if (openNow < 0.999f) {
                                        dock?.miniArtInRoot()?.translate(-containerOriginInRoot.x, -containerOriginInRoot.y)
                                    } else null
                                    if (mini != null && mini.width > 0f && mini.height > 0f) {
                                        val rect = lerpRect(mini, startRect, openNow)
                                        val sx = (rect.width / startW).coerceIn(0.04f, 1f)
                                        val sy = (rect.height / startH).coerceIn(0.04f, 1f)
                                        scaleX = sx
                                        scaleY = sy
                                        translationX = rect.center.x - startW / 2f
                                        translationY = rect.center.y - startH / 2f
                                        val corner = miniArtPxCorner(openNow) / minOf(sx, sy).coerceAtLeast(0.04f)
                                        clip = corner > 0.5f
                                        if (corner > 0.5f) shape = RoundedCornerShape(corner)
                                    } else {
                                        scaleX = 1f
                                        scaleY = 1f
                                        translationX = startRect.left
                                        translationY = startRect.top
                                        clip = watchCornerPx > 0.5f
                                        if (watchCornerPx > 0.5f) shape = RoundedCornerShape(watchCornerPx)
                                    }
                                }
                                .background(Color.Black),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .layout { measurable, _ ->
                                val placeable = measurable.measure(Constraints.fixed(videoW, videoH))
                                layout(videoW, videoH) { placeable.place(0, 0) }
                            }
                            .graphicsLayer {
                                val raw = fsProgressState.value.coerceIn(0f, 1f)
                                val openNow = if (!videoFullscreen && raw <= 0.001f && dock?.containerMorph == true) {
                                    dock.openFraction()
                                } else {
                                    1f
                                }
                                val mini = if (openNow < 0.999f && hasWatchRect) {
                                    dock?.miniArtInRoot()?.translate(-containerOriginInRoot.x, -containerOriginInRoot.y)
                                } else null
                                if (mini != null && mini.width > 0f && mini.height > 0f) {
                                    val rect = lerpRect(mini, startRect, openNow)
                                    val rw = rect.width.coerceAtLeast(1f)
                                    val rh = rect.height.coerceAtLeast(1f)
                                    val rWider = (rw / rh) > videoAspect
                                    val fitRW = if (rWider) rh * videoAspect else rw
                                    val scale = (fitRW / fitFullW).coerceIn(0.04f, 1f)
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = rect.center.x - fullRect.center.x
                                    translationY = rect.center.y - fullRect.center.y
                                    val corner = miniArtPxCorner(openNow) / scale.coerceAtLeast(0.04f)
                                    if (corner > 0.5f) {
                                        clip = true
                                        shape = RoundedCornerShape(corner)
                                    } else {
                                        clip = false
                                    }
                                } else {
                                    val scale = (restScale + (1f - restScale) * raw).coerceIn(0.05f, 1f)
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = restTx * (1f - raw)
                                    translationY = restTy * (1f - raw)
                                    val corner = (watchCornerPx * (1f - raw)) / scale.coerceAtLeast(0.05f)
                                    if (corner > 0.5f) {
                                        clip = true
                                        shape = RoundedCornerShape(corner)
                                    } else {
                                        clip = false
                                    }
                                }
                                alpha = when {
                                    !videoFullscreen && !hasWatchRect -> 0f
                                    !videoFullscreen && !videoRendered -> 0f
                                    else -> 1f
                                }
                            }
                            .background(Color.Black),
                    ) {
                        if (!videoRendered && (videoFullscreen || !hasWatchRect)) {
                            AsyncImage(
                                model = thumbModel,
                                contentDescription = song.title,
                                contentScale = if (videoFullscreen) ContentScale.Fit else ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        MusicVideoSurface(
                            videoId = song.videoId,
                            fit = true,
                            onRenderedChanged = { videoRendered = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // Layer 4: Watch layout & controls (transparent video slot over Layer 3).
                if (watchLayerVisible) {
                    CompositionLocalProvider(LocalVideoBackdrop provides liveVideoBackdrop) {
                    YouTubeWatchLayout(
                        song = song,
                        isPlaying = isPlaying,
                        rendered = videoRendered,
                        onRenderedChanged = { videoRendered = it },
                        likeStatus = likeStatus,
                        onToggleLike = onToggleLike,
                        onPlayPause = onPlayPause,
                        onEnterFullscreen = enterFullscreen,
                        onOpenSettings = { showVideoSettings = true },
                        onEnterPip = PlayerPlatform.host::requestPip,
                        onOpenMenu = onOpenMenu,
                        onSave = {
                            if (canInlineSave) {
                                returnToVideoSettings = false
                                showVideoSave = true
                            } else {
                                onSave()
                            }
                        },
                        onMinimize = onMinimize,
                        onShare = onShare,
                        onOpenChannel = onOpenArtist,
                        onPlayRelated = onPlayRelated,
                        fallbackQueue = queue,
                        autoplayEnabled = autoplayEnabled,
                        onToggleAutoplay = onToggleAutoplay,
                        loopEnabled = repeatMode == RepeatModes.ONE,
                        onToggleLoop = onToggleLoopVideo,
                        isLoading = isLoading,
                        onSeekBy = onSeekBy,
                        onSeekToMs = { targetMs ->
                            haptics.play(Haptic.Select)
                            onSeek(if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L))
                        },
                        onHoldSpeed2x = onHoldSpeed2x,
                        isLive = isLiveStream,
                        scrubber = {
                            VideoCapsuleProgressBar(
                                isLive = isLiveStream,
                                shown = shown,
                                durationMs = durationMs,
                                onScrub = onScrub,
                                onScrubFinished = onScrubFinished,
                                compact = true,
                                dense = windowWidth < 600.dp,
                            )
                        },
                        windowWidth = windowWidth,
                        windowHeight = windowHeight,
                        videoAspect = videoAspectState.value,
                        bottomInset = bottomInset,
                        expandFraction = expandFraction,
                        onDragDown = onDragDown,
                        onDragEnd = onDragEnd,
                        activeCaptionText = activeCaptionText,
                        watchState = watchSheetState,
                        renderVideoSurface = false,
                        onVideoBoundsInRoot = { bounds, corner ->
                            // Freeze bounds while morphing so hiding/showing system bars never
                            // makes the expanding or shrinking video frame jump mid-transition.
                            if (fsProgressState.value <= 0.001f || watchVideoRectInRoot == Rect.Zero) {
                                watchVideoRectInRoot = bounds
                                watchVideoCorner = corner
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(2f)
                            .graphicsLayer {
                                val t = (fsProgressState.value / 0.45f).coerceIn(0f, 1f)
                                alpha = 1f - t * t * (3f - 2f * t)
                            },
                    )
                    }
                }

                // Layer 5: Fullscreen controls overlay — kept mounted once so
                // entering/exiting fullscreen never reloads top controls or scrubber.
                // Drops behind Layer 1 (zIndex -1f) when inactive so it takes no touches.
                CompositionLocalProvider(LocalVideoBackdrop provides liveVideoBackdrop) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (fullscreenLayerVisible) 4f else -1f)
                            .graphicsLayer {
                                val t = ((fsProgressState.value - 0.15f) / 0.65f).coerceIn(0f, 1f)
                                alpha = t * t * (3f - 2f * t)
                            },
                    ) {
                        FullscreenVideoPlayer(
                            song = song,
                            isPlaying = isPlaying,
                            artRequest = art.request,
                            rendered = videoRendered,
                            onRenderedChanged = { videoRendered = it },
                            onExitFullscreen = exitFullscreen,
                            onOpenSettings = { showVideoSettings = true },
                            isLoading = isLoading,
                            onSeekBy = onSeekBy,
                            onHoldSpeed2x = onHoldSpeed2x,
                            activeCaptionText = activeCaptionText,
                            isLive = isLiveStream,
                            renderVideoSurface = false,
                            scrubber = {
                                VideoCapsuleProgressBar(
                                    isLive = isLiveStream,
                                    shown = shown,
                                    durationMs = durationMs,
                                    onScrub = onScrub,
                                    onScrubFinished = onScrubFinished,
                                    fullscreen = true,
                                    onToggleFullscreen = null,
                                )
                            },
                            transport = {
                                TransportRow(
                                    isPlaying = isPlaying,
                                    isLoading = isLoading,
                                    previousEnabled = hasPrevious || pastRestartPoint,
                                    nextEnabled = effectiveHasNext,
                                    onPrevious = onPrevious,
                                    onPlayPause = onPlayPause,
                                    onNext = effectiveOnNext,
                                    compact = true,
                                    highContrastBackdrop = true,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
