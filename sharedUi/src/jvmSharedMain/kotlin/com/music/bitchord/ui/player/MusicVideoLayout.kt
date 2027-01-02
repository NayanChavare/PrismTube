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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.music.bitchord.data.model.AudioTrackOption
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.VideoCaptionTrack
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
    onOpenSettings: () -> Unit,
    scrubber: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    onSeekBy: (Long) -> Unit = {},
    onHoldSpeed2x: (Boolean) -> Unit = {},
    activeCaptionText: () -> String? = { null },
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
                        onOpenSettings = onOpenSettings,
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
 * The two glass boxes in a music video's top-right corner: the settings button
 * and the full-screen toggle beside it.
 */
@Composable
internal fun VideoCornerControls(
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoControlBox(
            shape = RoundedCornerShape(50),
            cornerRadius = (-1).dp,
            onClick = onOpenSettings,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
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

/** What the quality sheet says is playing: the held height, else the one on screen. */
private fun MusicVideoQualityUi.selected(): Int? =
    if (held == null || held !in heights) activeHeight else held

/**
 * Video settings menu opened from the single Settings icon on the watch and
 * fullscreen players. Speed, quality, and captions open their own sub-menus;
 * fullscreen additionally exposes Like, Dislike, Save, and Loop quick actions.
 */
@Composable
internal fun VideoSettingsSheet(
    hazeState: HazeState,
    fullscreen: Boolean,
    playbackSpeed: Float,
    captionLabel: String,
    audioTracksAvailable: Boolean,
    audioTrackLabel: String,
    loopEnabled: Boolean,
    likeStatus: LikeStatus,
    onOpenSpeed: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenCaptions: () -> Unit,
    onOpenAudioTrack: () -> Unit,
    onToggleLoop: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    val quality by PlayerPlatform.host.musicVideoQuality.collectAsStateWithLifecycle()
    val selectedQualityLabel = quality.selected()?.let(::videoQualityLabel)
    val qualityDetail = when {
        quality.held == null && selectedQualityLabel != null -> "Auto ($selectedQualityLabel)"
        quality.held == null -> stringResource(Res.string.video_quality_auto)
        else -> selectedQualityLabel ?: stringResource(Res.string.video_quality_auto)
    }
    val speedDetail = if (kotlin.math.abs(playbackSpeed - 1.0f) < 0.01f) {
        "Normal"
    } else {
        formatPlaybackSpeed(playbackSpeed)
    }

    PlayerDrawer(
        hazeState = hazeState,
        title = "Settings",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
    ) {
        if (fullscreen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            ) {
                VideoSettingsQuickAction(
                    icon = if (likeStatus == LikeStatus.LIKE) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                    label = "Like",
                    active = likeStatus == LikeStatus.LIKE,
                    shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 4.dp, bottomEnd = 4.dp),
                    onClick = onToggleLike,
                    modifier = Modifier.weight(1f),
                )
                VideoSettingsQuickAction(
                    icon = if (likeStatus == LikeStatus.DISLIKE) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                    label = "Dislike",
                    active = likeStatus == LikeStatus.DISLIKE,
                    shape = RoundedCornerShape(4.dp),
                    onClick = onToggleDislike,
                    modifier = Modifier.weight(1f),
                )
                VideoSettingsQuickAction(
                    icon = Icons.Rounded.BookmarkAdd,
                    label = "Save",
                    active = false,
                    shape = RoundedCornerShape(4.dp),
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                )
                VideoSettingsQuickAction(
                    icon = if (loopEnabled) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    label = "Loop",
                    active = loopEnabled,
                    shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 20.dp, bottomEnd = 20.dp),
                    onClick = onToggleLoop,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        val options = buildList<Triple<String, String?, Pair<Boolean, Pair<Boolean, () -> Unit>>>> {
            add(
                Triple(
                    "Playback speed",
                    speedDetail,
                    false to (true to onOpenSpeed),
                ),
            )
            add(
                Triple(
                    stringResource(Res.string.video_quality),
                    qualityDetail,
                    false to (true to onOpenQuality),
                ),
            )
            add(
                Triple(
                    "Captions",
                    captionLabel,
                    false to (true to onOpenCaptions),
                ),
            )
            if (audioTracksAvailable) {
                add(
                    Triple(
                        "Audio language",
                        audioTrackLabel,
                        false to (true to onOpenAudioTrack),
                    ),
                )
            }
        }
        SegmentedSheetGroup(options)
    }
}

@Composable
private fun VideoSettingsQuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "videoQuickActionScale",
    )
    val bg by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            lerp(scheme.primaryContainer, scheme.primary, 0.20f).copy(alpha = 0.88f)
        } else {
            scheme.surfaceContainerHighest.copy(alpha = 0.42f)
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "videoQuickActionBg",
    )
    val border by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            scheme.primary.copy(alpha = 0.36f)
        } else {
            scheme.outlineVariant.copy(alpha = 0.16f)
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "videoQuickActionBorder",
    )
    val tint = if (active) scheme.onPrimaryContainer else scheme.onSurface
    val actionShape = if (active) RoundedCornerShape(com.music.bitchord.ui.theme.ExpressiveShapeTokens.Large) else shape
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(actionShape)
            .background(bg)
            .border(if (active) 1.dp else 0.5.dp, border, actionShape)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
        )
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
    onBack: (() -> Unit)? = null,
) {
    val quality by PlayerPlatform.host.musicVideoQuality.collectAsStateWithLifecycle()
    val selected = quality.selected()
    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(Res.string.video_quality),
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
        onBack = onBack,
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
    onBack: (() -> Unit)? = null,
) {
    PlayerDrawer(
        hazeState = hazeState,
        title = "Playback speed",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
        onBack = onBack,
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
    onBack: (() -> Unit)? = null,
) {
    val originalTrack = tracks.firstOrNull { it.isOriginal }
    val dubbedTracks = tracks.filterNot { it.isOriginal }
    val originalSelected = selectedTrackId == null || selectedTrackId == originalTrack?.trackId
    PlayerDrawer(
        hazeState = hazeState,
        title = "Audio language",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
        onBack = onBack,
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
    onBack: (() -> Unit)? = null,
) {
    PlayerDrawer(
        hazeState = hazeState,
        title = "Captions",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
        onBack = onBack,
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

/**
 * Frosted Material 3 Expressive Save drawer shared by Watch, fullscreen video
 * Settings (with [onBack]), and Shorts.
 */
@Composable
fun VideoSaveSheet(
    hazeState: HazeState,
    title: String,
    signedIn: Boolean,
    inWatchLater: Boolean,
    onDismiss: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onSaveToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    bottomPadding: Dp = 0.dp,
    onBack: (() -> Unit)? = null,
) {
    PlayerDrawer(
        hazeState = hazeState,
        title = "Save",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
        onBack = onBack,
        titleGap = 4.dp,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, bottom = 12.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
            VideoSaveRow(
                icon = Icons.Rounded.Schedule,
                label = when {
                    !signedIn -> "Sign in to save to Watch later"
                    inWatchLater -> "Remove from Watch later"
                    else -> "Save to Watch later"
                },
                subtitle = when {
                    !signedIn -> "Sign in with Google to sync your Watch later list"
                    inWatchLater -> "Saved in your YouTube Watch later list"
                    else -> "Add to your YouTube Watch later list"
                },
                active = inWatchLater,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
                onClick = onToggleWatchLater,
            )
            VideoSaveRow(
                icon = Icons.Rounded.BookmarkAdd,
                label = if (signedIn) "Add to playlist" else "Sign in to save to playlist",
                subtitle = if (signedIn) "Add to your YouTube playlists" else "Sign in with Google to access YouTube playlists",
                active = false,
                shape = RoundedCornerShape(4.dp),
                onClick = onSaveToPlaylist,
            )
            VideoSaveRow(
                icon = Icons.Rounded.Download,
                label = "Save offline (Download)",
                subtitle = "Store on this device for offline playback",
                active = false,
                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
                onClick = onDownload,
            )
        }
    }
}

@Composable
private fun VideoSaveRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    active: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "videoSaveRowScale",
    )
    val rowShape = if (active) RoundedCornerShape(com.music.bitchord.ui.theme.ExpressiveShapeTokens.Large) else shape
    val bg by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            lerp(scheme.primaryContainer, scheme.primary, 0.20f).copy(alpha = 0.88f)
        } else {
            scheme.surfaceContainerHighest.copy(alpha = 0.42f)
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "videoSaveRowBg",
    )
    val border by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            scheme.primary.copy(alpha = 0.36f)
        } else {
            scheme.outlineVariant.copy(alpha = 0.16f)
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "videoSaveRowBorder",
    )
    val tint = if (active) scheme.onPrimaryContainer else scheme.onSurface
    val subTint = if (active) scheme.onPrimaryContainer.copy(alpha = 0.80f) else scheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(rowShape)
            .background(bg)
            .border(if (active) 1.dp else 0.5.dp, border, rowShape)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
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
