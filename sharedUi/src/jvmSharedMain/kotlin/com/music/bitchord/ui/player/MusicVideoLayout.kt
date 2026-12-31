package com.music.bitchord.ui.player

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.music.bitchord.data.model.AudioTrackOption
import com.music.bitchord.data.model.VideoCaptionTrack
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.video_quality
import com.music.bitchord.sharedui.resources.video_quality_auto
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.theme.HideSystemBars
import kotlinx.coroutines.delay

/** How long the controls stay over a playing video untouched. */
private const val VIDEO_CONTROLS_IDLE_MS = 3_500L

/**
 * A music video on a phone held sideways, or on a tablet whose full-screen
 * button asked for it, in either orientation: the picture is the whole screen,
 * letterboxed in black, with the system bars away. A tap brings the controls
 * up over it — the title, the scrubber and the transport — and they stand
 * down again a few seconds after the last touch while it plays, as in every
 * video player. [onExitFullscreen] goes back to the ordinary landscape player.
 */
@Composable
internal fun FullscreenVideoPlayer(
    song: Song,
    isPlaying: Boolean,
    artRequest: ImageRequest,
    onRenderedChanged: (Boolean) -> Unit,
    rendered: Boolean,
    onExitFullscreen: () -> Unit,
    onOpenQuality: () -> Unit,
    scrubber: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    playbackSpeed: Float = 1f,
    onOpenSpeed: () -> Unit = {},
    onSeekBy: (Long) -> Unit = {},
    onHoldSpeed2x: (Boolean) -> Unit = {},
    activeCaptionText: () -> String? = { null },
    captionsAvailable: Boolean = false,
    captionsActive: Boolean = false,
    onOpenCaptions: () -> Unit = {},
    audioTracksAvailable: Boolean = false,
    onOpenAudioTrack: () -> Unit = {},
    loopEnabled: Boolean = false,
    onToggleLoop: (() -> Unit)? = null,
    isLive: Boolean = false,
    renderVideoSurface: Boolean = true,
) {
    if (renderVideoSurface) HideSystemBars(true)
    val playerGesturesEnabled by PlayerSettings.playerGesturesEnabled.collectAsStateWithLifecycle()
    val doubleTapSeekSeconds by PlayerSettings.doubleTapSeekSeconds.collectAsStateWithLifecycle()
    var adjustHud by remember { mutableStateOf<PlayerAdjustHud?>(null) }
    var controlsShown by remember { mutableStateOf(true) }
    // Bumped by every touch on the controls, so the idle timer starts over.
    var touches by remember { mutableIntStateOf(0) }
    var holding2x by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<VideoSeekFeedback?>(null) }
    val latestOnHoldSpeed2x by rememberUpdatedState(onHoldSpeed2x)

    LaunchedEffect(adjustHud?.dragging, adjustHud?.level, adjustHud?.kind) {
        val current = adjustHud ?: return@LaunchedEffect
        if (!current.dragging) {
            delay(650L)
            if (adjustHud?.dragging == false) adjustHud = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (holding2x) {
                holding2x = false
                latestOnHoldSpeed2x(false)
            }
        }
    }

    LaunchedEffect(seekFeedback?.id) {
        val current = seekFeedback ?: return@LaunchedEffect
        delay(750L)
        if (seekFeedback?.id == current.id) seekFeedback = null
    }

    LaunchedEffect(controlsShown, isPlaying, touches) {
        if (controlsShown && isPlaying) {
            delay(VIDEO_CONTROLS_IDLE_MS)
            controlsShown = false
        }
    }

    val exitDownThresholdPx = with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.toPx() }
    var exitTotalDownY by remember { mutableStateOf(0f) }
    var exitTriggered by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (renderVideoSurface) Modifier.background(Color.Black) else Modifier)
            .playerBrightnessVolumeGestures(
                enabled = playerGesturesEnabled,
                onHudChanged = { adjustHud = it },
                onVerticalDragFallbackStart = {
                    exitTotalDownY = 0f
                    exitTriggered = false
                },
                onVerticalDragFallback = { dragAmount ->
                    if (!exitTriggered) {
                        exitTotalDownY += dragAmount
                        if (exitTotalDownY >= exitDownThresholdPx) {
                            exitTriggered = true
                            onExitFullscreen()
                        }
                    }
                },
            )
            .videoPlayerGestures(
                enabled = true,
                onTap = { controlsShown = !controlsShown },
                onDoubleTapSeek = { forward ->
                    if (!isLive) {
                        val stepSec = doubleTapSeekSeconds
                        onSeekBy(if (forward) stepSec * 1_000L else -stepSec * 1_000L)
                        val prev = seekFeedback
                        seekFeedback = VideoSeekFeedback(
                            id = (prev?.id ?: 0) + 1,
                            forward = forward,
                            seconds = if (prev != null && prev.forward == forward) prev.seconds + stepSec else stepSec,
                        )
                    }
                },
                onHoldChanged = { holding ->
                    holding2x = holding
                    latestOnHoldSpeed2x(holding)
                },
            ),
    ) {
        if (renderVideoSurface) {
            // Show the video thumbnail until the fullscreen TextureView delivers its frame
            // so entering/exiting fullscreen never flashes pure black.
            if (!rendered) {
                val thumbModel = remember(song.videoId, song.thumbnailUrl, song.isVideo) {
                    upgradeVideoPreviewThumb(song.videoId, song.thumbnailUrl, song.isVideo)
                } ?: artRequest
                AsyncImage(
                    model = thumbModel,
                    contentDescription = song.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                )
            }
            MusicVideoSurface(
                videoId = song.videoId,
                fit = true,
                onRenderedChanged = onRenderedChanged,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (rendered && isLoading && !controlsShown) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                    size = 34.dp,
                    color = Color.White,
                    delayMillis = 200L,
                )
            }
        }

        VideoGestureFeedbackOverlay(
            holding2x = holding2x,
            seekFeedback = seekFeedback,
            topPadding = 20.dp,
            modifier = Modifier.fillMaxSize(),
        )
        PlayerAdjustHudOverlay(
            hud = adjustHud,
            modifier = Modifier.fillMaxSize(),
        )

        ActiveVideoCaptionOverlay(
            text = activeCaptionText,
            fullscreen = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 32.dp, vertical = if (controlsShown) 88.dp else 28.dp),
        )

        AnimatedVisibility(
            visible = controlsShown,
            enter = if (backdropRenderEffectSupported) androidx.compose.animation.EnterTransition.None else fadeIn(com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects()),
            exit = if (backdropRenderEffectSupported) androidx.compose.animation.ExitTransition.None else fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects()),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Keep transport aligned to the unpadded frame center so it matches
            // VideoLoadingBackdrop; apply cutout insets only to top/bottom bars.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.34f),
                            0.45f to Color.Black.copy(alpha = 0.16f),
                            1f to Color.Black.copy(alpha = 0.64f),
                        ),
                    )
                    // Any touch on the controls starts the idle timer over.
                    // Watched, not taken: a tap on bare picture still reaches
                    // the box below and puts them away.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                touches++
                            }
                        }
                    },
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    VideoCornerControls(
                        fullscreen = true,
                        onToggleFullscreen = onExitFullscreen,
                        onOpenQuality = onOpenQuality,
                        playbackSpeed = playbackSpeed,
                        onOpenSpeed = onOpenSpeed,
                        captionsActive = captionsActive,
                        onOpenCaptions = onOpenCaptions,
                        onOpenAudioTrack = if (audioTracksAvailable) onOpenAudioTrack else null,
                        loopEnabled = loopEnabled,
                        onToggleLoop = onToggleLoop,
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 420.dp),
                ) {
                    transport()
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    scrubber()
                }
            }
        }
    }
}

internal val PLAYBACK_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

internal fun formatPlaybackSpeed(speed: Float): String {
    val hundredths = (speed * 100f).roundToInt()
    return when {
        hundredths % 100 == 0 -> "${hundredths / 100}x"
        hundredths % 10 == 0 -> "${hundredths / 100}.${(hundredths % 100) / 10}x"
        else -> "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}x"
    }
}

internal data class VideoSeekFeedback(val id: Int, val forward: Boolean, val seconds: Int = 10)

@Composable
internal fun Modifier.videoPlayerGestures(
    enabled: Boolean,
    onTap: () -> Unit,
    onDoubleTapSeek: (forward: Boolean) -> Unit,
    onHoldChanged: (holding: Boolean) -> Unit,
): Modifier {
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnDoubleTapSeek by rememberUpdatedState(onDoubleTapSeek)
    val latestOnHoldChanged by rememberUpdatedState(onHoldChanged)
    return pointerInput(enabled) {
        if (!enabled) return@pointerInput
        var holding = false
        detectTapGestures(
            onTap = { latestOnTap() },
            onDoubleTap = { offset ->
                latestOnDoubleTapSeek(offset.x >= size.width / 2f)
            },
            onLongPress = {
                holding = true
                latestOnHoldChanged(true)
            },
            onPress = {
                try {
                    tryAwaitRelease()
                } finally {
                    if (holding) {
                        holding = false
                        latestOnHoldChanged(false)
                    }
                }
            },
        )
    }
}

@Composable
internal fun VideoGestureFeedbackOverlay(
    holding2x: Boolean,
    seekFeedback: VideoSeekFeedback?,
    topPadding: Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = holding2x,
            enter = if (backdropRenderEffectSupported) androidx.compose.animation.EnterTransition.None else fadeIn(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
            exit = if (backdropRenderEffectSupported) androidx.compose.animation.ExitTransition.None else fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topPadding),
        ) {
            VideoControlBox(
                shape = RoundedCornerShape(50),
                cornerRadius = (-1).dp,
                fallbackTint = Color.Black.copy(alpha = 0.78f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "2x speed",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = seekFeedback != null,
            enter = if (backdropRenderEffectSupported) androidx.compose.animation.EnterTransition.None else fadeIn(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
            exit = if (backdropRenderEffectSupported) androidx.compose.animation.ExitTransition.None else fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects()),
            modifier = Modifier.fillMaxSize(),
        ) {
            val active = seekFeedback
            if (active != null) {
                Box(Modifier.fillMaxSize()) {
                    VideoControlBox(
                        shape = RoundedCornerShape(50),
                        cornerRadius = (-1).dp,
                        fallbackTint = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(if (active.forward) Alignment.CenterEnd else Alignment.CenterStart)
                            .padding(horizontal = 36.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (active.forward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = if (active.forward) "+${active.seconds}s" else "-${active.seconds}s",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * What stands in for a music video until its first frame lands: black, with a
 * spinner, rather than the still artwork. Shared by the portrait card and the
 * fullscreen landscape player.
 */
@Composable
fun VideoLoadingBackdrop(modifier: Modifier = Modifier) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
            size = 40.dp,
            color = Color.White,
            delayMillis = 200L,
        )
    }
}

/**
 * The two glass boxes in a music video's top-right corner: the quality box —
 * the web player's VideoQuality, which reads the rendition on screen and opens
 * the quality drawer — and the full-screen button beside it.
 */
@Composable
internal fun VideoCornerControls(
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenQuality: () -> Unit,
    modifier: Modifier = Modifier,
    playbackSpeed: Float = 1f,
    onOpenSpeed: (() -> Unit)? = null,
    captionsActive: Boolean = false,
    onOpenCaptions: (() -> Unit)? = null,
    onOpenAudioTrack: (() -> Unit)? = null,
    loopEnabled: Boolean = false,
    onToggleLoop: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoQualityBox(onClick = onOpenQuality)
        if (onOpenSpeed != null) {
            VideoControlBox(
                shape = RoundedCornerShape(50),
                cornerRadius = (-1).dp,
                active = playbackSpeed != 1f,
                onClick = onOpenSpeed,
                modifier = Modifier
                    .height(32.dp)
                    .widthIn(min = 42.dp),
            ) {
                Text(
                    text = formatPlaybackSpeed(playbackSpeed),
                    color = if (playbackSpeed != 1f) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.94f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }
        if (onOpenAudioTrack != null) {
            VideoControlBox(
                shape = RoundedCornerShape(50),
                cornerRadius = (-1).dp,
                onClick = onOpenAudioTrack,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = "Audio language",
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (onOpenCaptions != null) {
            val ccRadius by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (captionsActive) 10.dp else 16.dp,
                animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
                label = "ccShape",
            )
            VideoControlBox(
                shape = RoundedCornerShape(ccRadius.coerceAtLeast(0.dp)),
                cornerRadius = ccRadius.coerceAtLeast(0.dp),
                active = captionsActive,
                onClick = onOpenCaptions,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = if (captionsActive) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                    contentDescription = "Captions",
                    tint = if (captionsActive) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (onToggleLoop != null) {
            val loopRadius by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (loopEnabled) 10.dp else 16.dp,
                animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
                label = "loopShape",
            )
            VideoControlBox(
                shape = RoundedCornerShape(loopRadius.coerceAtLeast(0.dp)),
                cornerRadius = loopRadius.coerceAtLeast(0.dp),
                active = loopEnabled,
                onClick = onToggleLoop,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = if (loopEnabled) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = if (loopEnabled) "Looping video" else "Loop video",
                    tint = if (loopEnabled) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        VideoControlBox(
            shape = RoundedCornerShape(50),
            cornerRadius = (-1).dp,
            onClick = onToggleFullscreen,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription = if (fullscreen) "Exit fullscreen" else "Enter fullscreen",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** What the quality box and drawer say is playing: the held height, else the one on screen. */
private fun MusicVideoQualityUi.selected(): Int? =
    if (held == null || held !in heights) activeHeight else held

/**
 * The playing video's quality: 360p, 480p, HD, FullHD, 2K, 4K — what is on
 * screen, which is not always what was picked (4K held, then a video shot in
 * 1080p). Nothing until the renditions are known and there is a choice to make.
 */
@Composable
private fun VideoQualityBox(onClick: () -> Unit) {
    val quality by PlayerPlatform.host.musicVideoQuality.collectAsStateWithLifecycle()
    if (quality.heights.size < 2) return
    val label = quality.selected()?.let(::videoQualityLabel) ?: "Auto"
    VideoControlBox(
        shape = RoundedCornerShape(50),
        cornerRadius = (-1).dp,
        onClick = onClick,
        modifier = Modifier
            .height(32.dp)
            .widthIn(min = 48.dp),
    ) {
        AnimatedContent(
            targetState = label,
            transitionSpec = {
                fadeIn(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()) togetherWith
                    fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects())
            },
            label = "videoQualityLabel",
            modifier = Modifier.padding(horizontal = 10.dp),
        ) { text ->
            Text(
                text = text,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                maxLines = 1,
            )
        }
    }
}

/**
 * The quality list, in the same drawer as the audio output: Auto, then every
 * height this video offers, the one playing marked. Picking one holds it from
 * now on — for the next video too, where that video has it.
 */
@Composable
internal fun VideoQualitySheet(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    val quality by PlayerPlatform.host.musicVideoQuality.collectAsStateWithLifecycle()
    val selected = quality.selected()
    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(Res.string.video_quality),
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
    ) {
        val options = buildList<Triple<String, String?, Pair<Boolean, Pair<Boolean, () -> Unit>>>> {
            add(
                Triple(
                    stringResource(Res.string.video_quality_auto),
                    if (quality.held == null) selected?.let(::videoQualityLabel) else null,
                    (quality.held == null) to (false to {
                        PlayerPlatform.host.setMusicVideoQuality(null)
                        onDismiss()
                    }),
                ),
            )
            quality.heights.forEach { height ->
                add(
                    Triple(
                        videoQualityLabel(height),
                        "${height}p",
                        (quality.held != null && selected == height) to (false to {
                            PlayerPlatform.host.setMusicVideoQuality(height)
                            onDismiss()
                        }),
                    ),
                )
            }
        }
        SegmentedSheetGroup(options)
    }
}

@Composable
internal fun VideoSpeedSheet(
    hazeState: HazeState,
    selectedSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    PlayerDrawer(
        hazeState = hazeState,
        title = "Playback speed",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
    ) {
        val options = PLAYBACK_SPEED_OPTIONS.map { speed ->
            Triple(
                formatPlaybackSpeed(speed),
                if (speed == 1.0f) "Normal" else null,
                (kotlin.math.abs(selectedSpeed - speed) < 0.01f) to (false to {
                    onSelect(speed)
                    onDismiss()
                }),
            )
        }
        SegmentedSheetGroup(options)
    }
}

@Composable
fun VideoAudioTracksSheet(
    hazeState: HazeState,
    tracks: List<AudioTrackOption>,
    selectedTrackId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    val originalTrack = tracks.firstOrNull { it.isOriginal }
    val dubbedTracks = tracks.filterNot { it.isOriginal }
    val originalSelected = selectedTrackId == null || selectedTrackId == originalTrack?.trackId
    PlayerDrawer(
        hazeState = hazeState,
        title = "Audio language",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
    ) {
        val options = buildList<Triple<String, String?, Pair<Boolean, Pair<Boolean, () -> Unit>>>> {
            add(
                Triple(
                    originalTrack?.displayName ?: "Original",
                    "Default",
                    originalSelected to (false to {
                        onSelect(null)
                        onDismiss()
                    }),
                ),
            )
            dubbedTracks.forEach { track ->
                add(
                    Triple(
                        track.displayName,
                        if (track.isDefault) "Auto" else null,
                        (selectedTrackId == track.trackId) to (false to {
                            onSelect(track.trackId)
                            onDismiss()
                        }),
                    ),
                )
            }
        }
        SegmentedSheetGroup(options)
        if (dubbedTracks.isEmpty()) {
            Text(
                text = "Only original audio is available for this video",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
internal fun ActiveVideoCaptionOverlay(
    text: () -> String?,
    modifier: Modifier = Modifier,
    fullscreen: Boolean = false,
) {
    VideoCaptionOverlay(
        text = text(),
        modifier = modifier,
        fullscreen = fullscreen,
    )
}

@Composable
fun VideoCaptionOverlay(
    text: String?,
    modifier: Modifier = Modifier,
    fullscreen: Boolean = false,
) {
    val shown = text?.takeIf { it.isNotBlank() } ?: return
    VideoControlBox(
        shape = RoundedCornerShape(8.dp),
        cornerRadius = 6.dp,
        fallbackTint = Color.Black.copy(alpha = 0.74f),
        modifier = modifier,
    ) {
        Text(
            text = shown,
            color = Color.White,
            fontSize = if (fullscreen) 16.sp else 12.sp,
            lineHeight = if (fullscreen) 21.sp else 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(
                horizontal = if (fullscreen) 14.dp else 10.dp,
                vertical = if (fullscreen) 6.dp else 4.dp,
            ),
        )
    }
}

@Composable
fun VideoCaptionsSheet(
    hazeState: HazeState,
    tracks: List<VideoCaptionTrack>,
    selected: VideoCaptionTrack?,
    onSelect: (VideoCaptionTrack?) -> Unit,
    onDismiss: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    PlayerDrawer(
        hazeState = hazeState,
        title = "Captions",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
    ) {
        val options = buildList<Triple<String, String?, Pair<Boolean, Pair<Boolean, () -> Unit>>>> {
            add(
                Triple(
                    "Off",
                    null,
                    (selected == null) to (false to {
                        onSelect(null)
                        onDismiss()
                    }),
                ),
            )
            tracks.forEach { track ->
                add(
                    Triple(
                        track.label,
                        if (track.isAutoGenerated) "Auto" else track.languageCode.uppercase(),
                        (selected?.baseUrl == track.baseUrl) to (false to {
                            onSelect(track)
                            onDismiss()
                        }),
                    ),
                )
            }
        }
        SegmentedSheetGroup(options)
        if (tracks.isEmpty()) {
            Text(
                text = "No captions available for this video",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }
}

/** Android 17 segmented card group for player sheets (20dp outer / 4dp inner, 2.5dp gap). */
@Composable
private fun SegmentedSheetGroup(
    entries: List<Triple<String, String?, Pair<Boolean, Pair<Boolean, () -> Unit>>>>,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.5.dp),
    ) {
        entries.forEachIndexed { index, (name, detail, meta) ->
            val (active, actionPair) = meta
            val (isAction, onSelect) = actionPair
            val top = if (index == 0) 20.dp else 4.dp
            val bottom = if (index == entries.lastIndex) 20.dp else 4.dp
            val shape = if (entries.size <= 1) {
                RoundedCornerShape(20.dp)
            } else {
                RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
            }
            QualityRow(
                name = name,
                detail = detail,
                active = active,
                isAction = isAction,
                shape = shape,
                onSelect = onSelect,
            )
        }
    }
}

/** One row of [VideoQualitySheet] and sibling player sheets, styled with Android 17 segmented cards. */
@Composable
private fun QualityRow(
    name: String,
    detail: String?,
    active: Boolean,
    isAction: Boolean = false,
    shape: RoundedCornerShape = ROW_SHAPE,
    onSelect: () -> Unit,
) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val rowScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "qualityRowScale",
    )
    val rowShape = if (active) RoundedCornerShape(com.music.bitchord.ui.theme.ExpressiveShapeTokens.Large) else shape
    val rowBg by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            lerp(scheme.primaryContainer, scheme.primary, 0.20f).copy(alpha = 0.88f)
        } else {
            scheme.surfaceContainerHighest.copy(alpha = 0.42f)
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "qualityRowBg",
    )
    val rowBorder by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            scheme.primary.copy(alpha = 0.36f)
        } else {
            scheme.outlineVariant.copy(alpha = 0.16f)
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "qualityRowBorder",
    )
    val labelColor = if (active) scheme.onPrimaryContainer else scheme.onSurface
    val detailColor = if (active) {
        scheme.onPrimaryContainer.copy(alpha = 0.80f)
    } else {
        scheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .clip(rowShape)
            .background(rowBg)
            .border(if (active) 1.dp else 0.5.dp, rowBorder, rowShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onSelect()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = labelColor,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelMedium,
                color = detailColor,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
        }
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            when {
                active -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                isAction -> Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
