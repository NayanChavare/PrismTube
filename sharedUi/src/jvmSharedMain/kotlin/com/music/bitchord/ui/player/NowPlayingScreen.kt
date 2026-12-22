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
import com.music.bitchord.data.settings.PlayerTheme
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

    var showVideoQuality by remember { mutableStateOf(false) }
    var showVideoSpeed by remember { mutableStateOf(false) }
    var showCaptionsSheet by remember { mutableStateOf(false) }
    var showAudioTrackSheet by remember { mutableStateOf(false) }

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
            currentMenuOpen() || showVideoQuality || showVideoSpeed || showCaptionsSheet || showAudioTrackSheet
        }
    }

    PlayerBackHandler(
        enabled = if (fullscreenInPlace) videoFullscreen else sideways && (videoMode || fullscreenRequested),
        onBack = exitFullscreen,
    )
    PlayerBackHandler(enabled = !videoMode && queueOpen) {
        if (queueSelection.active) queueSelection.clear() else queueOpen = false
    }
    PlayerBackHandler(enabled = showVideoQuality) { showVideoQuality = false }
    PlayerBackHandler(enabled = showVideoSpeed) { showVideoSpeed = false }
    PlayerBackHandler(enabled = showCaptionsSheet) { showCaptionsSheet = false }
    PlayerBackHandler(enabled = showAudioTrackSheet) { showAudioTrackSheet = false }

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
            0.dp
        } else {
            maxOf(bottomInset + 10.dp, navBarBottom.coerceAtLeast(15.dp) + 74.dp)
        }
        val currentAudioLabel = selectedAudioTrackId?.let { chosenId ->
            audioTracks.firstOrNull { it.trackId == chosenId }?.displayName
        } ?: audioTracks.firstOrNull { it.isOriginal }?.displayName ?: "Original"
        if (showVideoQuality) {
            VideoQualitySheet(
                hazeState = playerHaze,
                onDismiss = { showVideoQuality = false },
                bottomPadding = drawerBottomPadding,
                currentAudioLabel = currentAudioLabel,
                onOpenAudioTrack = { showAudioTrackSheet = true },
                playbackSpeed = playbackSpeed,
                onOpenSpeed = { showVideoSpeed = true },
            )
        }
        if (showVideoSpeed) {
            VideoSpeedSheet(
                hazeState = playerHaze,
                selectedSpeed = playbackSpeed,
                onSelect = { speed -> PlayerSettings.setPlaybackSpeed(speed, persist = true) },
                onDismiss = { showVideoSpeed = false },
                bottomPadding = drawerBottomPadding,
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
                onDismiss = { showAudioTrackSheet = false },
                bottomPadding = drawerBottomPadding,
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
                onDismiss = { showCaptionsSheet = false },
                bottomPadding = drawerBottomPadding,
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

    val playerTheme by PlayerSettings.playerTheme.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val frostOff by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val frost = if (frostOff) null else PlayerPlatform.host.rememberPlayerFrost()
    val disableBlendEffects by PlayerSettings.disableBlendEffects.collectAsStateWithLifecycle()

    FrostedPlayerFrame(
        modifier = modifier,
        chrome = !disableBlendEffects && !videoFullscreen && !videoMode,
        softened = playerTheme == PlayerTheme.DEFAULT || playerTheme == PlayerTheme.LEGACY,
        frost = frost,
        live = false,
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
        val loopCurrentVideo = repeatMode == RepeatModes.ONE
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
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 320f,
                        visibilityThreshold = 0.001f,
                    )
                },
                label = "videoFullscreenMorph",
            )
            val watchLayerVisible by remember { derivedStateOf { fsProgressState.value < 0.99f } }
            val fullscreenLayerVisible by remember { derivedStateOf { fsProgressState.value > 0.25f } }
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

                // Layer 1: Opaque Watch background behind everything so Home never bleeds through.
                val watchBgColor = MaterialTheme.colorScheme.background
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(0f)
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
                        .zIndex(if (videoLayerElevated) 3f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .layout { measurable, _ ->
                                val placeable = measurable.measure(Constraints.fixed(videoW, videoH))
                                layout(videoW, videoH) { placeable.place(0, 0) }
                            }
                            .graphicsLayer {
                                val raw = fsProgressState.value.coerceIn(0f, 1f)
                                val scale = restScale + (1f - restScale) * raw
                                scaleX = scale
                                scaleY = scale
                                translationX = restTx * (1f - raw)
                                translationY = restTy * (1f - raw)
                                alpha = if (!videoFullscreen && !hasWatchRect) 0f else 1f
                                val corner = (watchCornerPx * (1f - raw)) / scale.coerceAtLeast(0.05f)
                                if (corner > 0.5f) {
                                    clip = true
                                    shape = RoundedCornerShape(corner)
                                } else {
                                    clip = false
                                }
                            }
                            .background(Color.Black),
                    ) {
                        if (!videoRendered) {
                            val thumbModel = song.thumbnailUrl?.takeIf { it.isNotBlank() } ?: art.request
                            AsyncImage(
                                model = thumbModel,
                                contentDescription = song.title,
                                contentScale = ContentScale.Fit,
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
                    YouTubeWatchLayout(
                        song = song,
                        isPlaying = isPlaying,
                        rendered = videoRendered,
                        onRenderedChanged = { videoRendered = it },
                        likeStatus = likeStatus,
                        onToggleLike = onToggleLike,
                        onPlayPause = onPlayPause,
                        onEnterFullscreen = enterFullscreen,
                        onOpenQuality = { showVideoQuality = true },
                        onEnterPip = PlayerPlatform.host::requestPip,
                        onOpenMenu = onOpenMenu,
                        onSave = onSave,
                        onMinimize = onMinimize,
                        onShare = onShare,
                        onOpenChannel = onOpenArtist,
                        onPlayRelated = onPlayRelated,
                        fallbackQueue = queue,
                        autoplayEnabled = autoplayEnabled,
                        onToggleAutoplay = onToggleAutoplay,
                        loopEnabled = loopCurrentVideo,
                        onToggleLoop = onToggleLoopVideo,
                        isLoading = isLoading,
                        playbackSpeed = playbackSpeed,
                        onOpenSpeed = { showVideoSpeed = true },
                        onSeekBy = onSeekBy,
                        onHoldSpeed2x = onHoldSpeed2x,
                        isLive = isLiveStream,
                        scrubber = {
                            PlayerTimelineSlot(
                                isLive = isLiveStream,
                                shown = shown,
                                durationMs = durationMs,
                                loading = false,
                                onScrub = onScrub,
                                onScrubFinished = onScrubFinished,
                                highContrastVideo = true,
                            ) {
                                PlaybackQualityLabel(
                                    song = song,
                                    isLoading = isLoading,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(horizontal = 8.dp),
                                )
                            }
                        },
                        windowWidth = windowWidth,
                        windowHeight = windowHeight,
                        videoAspect = videoAspectState.value,
                        bottomInset = bottomInset,
                        expandFraction = expandFraction,
                        onDragDown = onDragDown,
                        onDragEnd = onDragEnd,
                        activeCaptionText = activeCaptionText,
                        captionsAvailable = captionTracks.isNotEmpty(),
                        captionsActive = selectedCaption != null,
                        onOpenCaptions = { showCaptionsSheet = true },
                        audioTracksAvailable = audioTracks.size > 1,
                        currentAudioLabel = selectedAudioTrackId?.let { chosenId ->
                            audioTracks.firstOrNull { it.trackId == chosenId }?.displayName
                        },
                        audioOverrideActive = selectedAudioTrackId != null,
                        onOpenAudioTrack = { showAudioTrackSheet = true },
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

                // Layer 5: Fullscreen controls overlay (transparent over Layer 3's single TextureView).
                if (fullscreenLayerVisible) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(4f)
                            .graphicsLayer {
                                val t = ((fsProgressState.value - 0.35f) / 0.55f).coerceIn(0f, 1f)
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
                            onOpenQuality = { showVideoQuality = true },
                            isLoading = isLoading,
                            playbackSpeed = playbackSpeed,
                            onOpenSpeed = { showVideoSpeed = true },
                            onSeekBy = onSeekBy,
                            onHoldSpeed2x = onHoldSpeed2x,
                            activeCaptionText = activeCaptionText,
                            captionsAvailable = captionTracks.isNotEmpty(),
                            captionsActive = selectedCaption != null,
                            onOpenCaptions = { showCaptionsSheet = true },
                            audioTracksAvailable = audioTracks.size > 1,
                            onOpenAudioTrack = { showAudioTrackSheet = true },
                            loopEnabled = loopCurrentVideo,
                            onToggleLoop = onToggleLoopVideo,
                            isLive = isLiveStream,
                            renderVideoSurface = false,
                            scrubber = {
                                PlayerTimelineSlot(
                                    isLive = isLiveStream,
                                    shown = shown,
                                    durationMs = durationMs,
                                    loading = false,
                                    onScrub = onScrub,
                                    onScrubFinished = onScrubFinished,
                                    highContrastVideo = true,
                                ) {
                                    PlaybackQualityLabel(
                                        song = song,
                                        isLoading = isLoading,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .padding(horizontal = 8.dp),
                                    )
                                }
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
        } else {
            FallbackAudioPlayer(
                song = song,
                art = art,
                remoteArt = remoteArt,
                isPlaying = isPlaying,
                isLoading = isLoading,
                isLive = isLiveStream,
                shown = shown,
                durationMs = durationMs,
                queue = queue,
                queueIndex = queueIndex,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                pastRestartPoint = pastRestartPoint,
                repeatMode = repeatMode,
                shuffleEnabled = shuffleEnabled,
                autoplayEnabled = autoplayEnabled,
                signedIn = signedIn,
                likeStatus = likeStatus,
                queueOpen = queueOpen,
                queueSelection = queueSelection,
                playerHaze = playerHaze,
                queueHaze = queueHaze,
                overlayOpen = { overlayOpen.value },
                onToggleQueue = { queueOpen = !queueOpen },
                onToggleLike = onToggleLike,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onScrub = onScrub,
                onScrubFinished = onScrubFinished,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleAutoplay = onToggleAutoplay,
                onJumpTo = onJumpTo,
                onRemoveFromQueue = onRemoveFromQueue,
                onMoveInQueue = onMoveInQueue,
                onClearQueue = onClearQueue,
                onQueueSongMenu = onQueueSongMenu,
                onQueueSwipeToQueue = onQueueSwipeToQueue,
                queueUndoNotice = queueUndoNotice,
                onQueueBulkAction = onQueueBulkAction,
                onQueueRemoveEntries = onQueueRemoveEntries,
                onQueueAddAllToPlaylist = onQueueAddAllToPlaylist,
                onOpenMenu = onOpenMenu,
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                onMinimize = onMinimize,
                modifier = Modifier.fillMaxSize().then(videoDockHost),
            )
        }
    }
}

@Composable
private fun FallbackAudioPlayer(
    song: Song,
    art: PlayerArtwork,
    remoteArt: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    isLive: Boolean,
    shown: () -> Float,
    durationMs: Long,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    pastRestartPoint: Boolean,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    autoplayEnabled: Boolean,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    queueOpen: Boolean,
    queueSelection: QueueSelectionState,
    playerHaze: HazeState,
    queueHaze: HazeState,
    overlayOpen: () -> Boolean,
    onToggleQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLoopVideo: () -> Unit = { onCycleRepeat() },
    onToggleAutoplay: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveInQueue: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onQueueSongMenu: (Int, Song) -> Unit,
    onQueueSwipeToQueue: suspend (Int, Song) -> Boolean,
    queueUndoNotice: @Composable (HazeState) -> Unit,
    onQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean,
    onQueueRemoveEntries: suspend (List<QueueEntryIdentity>) -> Unit,
    onQueueAddAllToPlaylist: (List<Song>) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkColors(remoteArt)
    val volume = rememberPlayerVolume()
    val hideVolumeBar by PlayerSettings.hideVolumeBar.collectAsStateWithLifecycle()

    Box(modifier = modifier.background(Color.Black)) {
        MeshGradientBackground(
            palette = palette,
            trackKey = song.videoId,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(playerHaze)
                .hazeSource(queueHaze, zIndex = -1f),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = PLAYER_GUTTER),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onMinimize) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Color.White,
                    )
                }
                GlassDiscPair(hazeState = playerHaze, overlayOpen = overlayOpen) {
                    if (signedIn || song.localUri != null) {
                        val liked = likeStatus == LikeStatus.LIKE
                        CircleGlyph(
                            icon = if (liked) BitChordIcons.StarFilled else BitChordIcons.Star,
                            contentDescription = stringResource(if (liked) Res.string.remove_from_liked else Res.string.like),
                            onClick = onToggleLike,
                            active = liked,
                            haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    CircleGlyph(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = stringResource(Res.string.more),
                        onClick = onOpenMenu,
                        modifier = Modifier.menuAnchor(),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = PLAYER_MAX_WIDTH)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (queueOpen) {
                    InlineQueue(
                        queue = queue,
                        currentIndex = queueIndex,
                        autoplayEnabled = autoplayEnabled,
                        controlsLocked = false,
                        hazeState = queueHaze,
                        onJumpTo = onJumpTo,
                        onRemove = onRemoveFromQueue,
                        onMove = onMoveInQueue,
                        onClear = onClearQueue,
                        onSongMenu = onQueueSongMenu,
                        onSwipeToQueue = onQueueSwipeToQueue,
                        undoNotice = queueUndoNotice,
                        selection = queueSelection,
                        onBulkAction = onQueueBulkAction,
                        onRemoveSelected = onQueueRemoveEntries,
                        onAddAllToPlaylist = onQueueAddAllToPlaylist,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f)),
                    ) {
                        AsyncImage(
                            model = art.request,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            onState = art::onState,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    MarqueeText(
                        text = song.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        trailing = if (song.isExplicit == true) {
                            { ExplicitBadge(color = Color.White.copy(alpha = 0.72f)) }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .opensPage(song.albumId, onOpenAlbum),
                    )
                    Spacer(Modifier.height(4.dp))
                    ArtistCreditsMarquee(
                        text = song.artist,
                        credits = artistCredits(song.artist, song.artists, song.artistId),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.72f),
                        onOpenArtist = onOpenArtist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = PLAYER_MAX_WIDTH)
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PlayerTimelineSlot(
                    isLive = isLive,
                    shown = shown,
                    durationMs = durationMs,
                    loading = false,
                    onScrub = onScrub,
                    onScrubFinished = onScrubFinished,
                ) {
                    PlaybackQualityLabel(
                        song = song,
                        isLoading = isLoading,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                TransportRow(
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    previousEnabled = hasPrevious || pastRestartPoint,
                    nextEnabled = hasNext,
                    onPrevious = onPrevious,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                )
                if (!hideVolumeBar) {
                    Spacer(Modifier.height(12.dp))
                    VolumeRow(
                        value = { volume.level.value },
                        onValueChange = volume::drag,
                        onValueChangeFinished = volume::release,
                    )
                }
                Spacer(Modifier.height(10.dp))
                PlayerActionRow(
                    queueOpen = queueOpen,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    autoplayEnabled = autoplayEnabled,
                    onToggleQueue = onToggleQueue,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    onToggleAutoplay = onToggleAutoplay,
                )
            }
        }
    }
}
