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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
    var controlsShown by remember { mutableStateOf(true) }
    // Bumped by every touch on the controls, so the idle timer starts over.
    var touches by remember { mutableIntStateOf(0) }
    var holding2x by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<VideoSeekFeedback?>(null) }
    val latestOnHoldSpeed2x by rememberUpdatedState(onHoldSpeed2x)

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (renderVideoSurface) Modifier.background(Color.Black) else Modifier)
            .pointerInput(Unit) {
                val exitDownThresholdPx = 72.dp.toPx()
                val topEdgeGuardPx = 72.dp.toPx()
                val bottomEdgeGuardPx = 48.dp.toPx()
                val sideEdgeGuardPx = 24.dp.toPx()
                var totalDownY = 0f
                var triggered = false
                var ignoreGesture = false
                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        totalDownY = 0f
                        triggered = false
                        // Never exit fullscreen when pulling down the status bar / notification shade
                        // or using system back / home edge gestures.
                        ignoreGesture = startOffset.y <= topEdgeGuardPx ||
                            startOffset.y >= size.height - bottomEdgeGuardPx ||
                            startOffset.x <= sideEdgeGuardPx ||
                            startOffset.x >= size.width - sideEdgeGuardPx
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (ignoreGesture || triggered) return@detectVerticalDragGestures
                        totalDownY += dragAmount
                        if (totalDownY >= exitDownThresholdPx) {
                            triggered = true
                            change.consume()
                            onExitFullscreen()
                        }
                    },
                )
            }
            .videoPlayerGestures(
                enabled = true,
                onTap = { controlsShown = !controlsShown },
                onDoubleTapSeek = { forward ->
                    if (!isLive) {
                        onSeekBy(if (forward) 10_000L else -10_000L)
                        val prev = seekFeedback
                        seekFeedback = VideoSeekFeedback(
                            id = (prev?.id ?: 0) + 1,
                            forward = forward,
                            seconds = if (prev != null && prev.forward == forward) prev.seconds + 10 else 10,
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
                val thumbModel = song.thumbnailUrl?.takeIf { it.isNotBlank() } ?: artRequest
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
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        VideoGestureFeedbackOverlay(
            holding2x = holding2x,
            seekFeedback = seekFeedback,
            topPadding = 20.dp,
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
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(300)),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Keep transport aligned to the unpadded frame center so it matches
            // VideoLoadingBackdrop; apply cutout insets only to top/bottom bars.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.66f),
                            0.45f to Color.Black.copy(alpha = 0.36f),
                            1f to Color.Black.copy(alpha = 0.86f),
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
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topPadding),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
        AnimatedVisibility(
            visible = seekFeedback != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(240)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val active = seekFeedback
            if (active != null) {
                Box(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .align(if (active.forward) Alignment.CenterEnd else Alignment.CenterStart)
                            .padding(horizontal = 36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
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

/**
 * What stands in for a music video until its first frame lands: black, with a
 * spinner, rather than the still artwork. Shared by the portrait card and the
 * fullscreen landscape player.
 */
@Composable
fun VideoLoadingBackdrop(modifier: Modifier = Modifier) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            color = Color.White,
            strokeWidth = 3.dp,
            modifier = Modifier.size(36.dp),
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
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .widthIn(min = 38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = if (playbackSpeed != 1f) 0.65f else 0.38f))
                    .clickable(onClick = onOpenSpeed)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatPlaybackSpeed(playbackSpeed),
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        if (onOpenAudioTrack != null) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(onClick = onOpenAudioTrack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = "Audio language",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (onOpenCaptions != null) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = if (captionsActive) 0.65f else 0.38f))
                    .clickable(onClick = onOpenCaptions),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (captionsActive) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                    contentDescription = "Captions",
                    tint = if (captionsActive) Color.White else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (onToggleLoop != null) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = if (loopEnabled) 0.65f else 0.38f))
                    .clickable(onClick = onToggleLoop),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (loopEnabled) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = if (loopEnabled) "Looping video" else "Loop video",
                    tint = if (loopEnabled) Color.White else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.38f))
                .clickable(onClick = onToggleFullscreen),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp),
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
    Box(
        modifier = Modifier
            .height(30.dp)
            .widthIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.38f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = label,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
            label = "videoQualityLabel",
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
    currentAudioLabel: String? = null,
    onOpenAudioTrack: (() -> Unit)? = null,
    playbackSpeed: Float = 1f,
    onOpenSpeed: (() -> Unit)? = null,
) {
    val quality by PlayerPlatform.host.musicVideoQuality.collectAsStateWithLifecycle()
    val selected = quality.selected()
    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(Res.string.video_quality),
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QualityRow(
                name = stringResource(Res.string.video_quality_auto),
                detail = if (quality.held == null) selected?.let(::videoQualityLabel) else null,
                active = quality.held == null,
            ) {
                PlayerPlatform.host.setMusicVideoQuality(null)
                onDismiss()
            }
            quality.heights.forEach { height ->
                QualityRow(
                    name = videoQualityLabel(height),
                    detail = "${height}p",
                    active = quality.held != null && selected == height,
                ) {
                    PlayerPlatform.host.setMusicVideoQuality(height)
                    onDismiss()
                }
            }
            if (onOpenSpeed != null) {
                QualityRow(
                    name = "Playback speed",
                    detail = formatPlaybackSpeed(playbackSpeed),
                    active = false,
                    isAction = true,
                ) {
                    onDismiss()
                    onOpenSpeed()
                }
            }
            if (onOpenAudioTrack != null) {
                QualityRow(
                    name = "Audio track",
                    detail = currentAudioLabel ?: "Original",
                    active = false,
                    isAction = true,
                ) {
                    onDismiss()
                    onOpenAudioTrack()
                }
            }
        }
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
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PLAYBACK_SPEED_OPTIONS.forEach { speed ->
                val isSelected = kotlin.math.abs(selectedSpeed - speed) < 0.01f
                QualityRow(
                    name = formatPlaybackSpeed(speed),
                    detail = if (speed == 1.0f) "Normal" else null,
                    active = isSelected,
                ) {
                    onSelect(speed)
                    onDismiss()
                }
            }
        }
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
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QualityRow(
                name = originalTrack?.displayName ?: "Original",
                detail = "Default",
                active = originalSelected,
            ) {
                onSelect(null)
                onDismiss()
            }
            if (dubbedTracks.isEmpty()) {
                Text(
                    text = "Only original audio is available for this video",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                )
            } else {
                dubbedTracks.forEach { track ->
                    QualityRow(
                        name = track.displayName,
                        detail = if (track.isDefault) "Auto" else null,
                        active = selectedTrackId == track.trackId,
                    ) {
                        onSelect(track.trackId)
                        onDismiss()
                    }
                }
            }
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
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.74f))
            .padding(
                horizontal = if (fullscreen) 14.dp else 10.dp,
                vertical = if (fullscreen) 6.dp else 4.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = shown,
            color = Color.White,
            fontSize = if (fullscreen) 16.sp else 12.sp,
            lineHeight = if (fullscreen) 21.sp else 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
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
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QualityRow(
                name = "Off",
                detail = null,
                active = selected == null,
            ) {
                onSelect(null)
                onDismiss()
            }
            if (tracks.isEmpty()) {
                Text(
                    text = "No captions available for this video",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                )
            } else {
                tracks.forEach { track ->
                    QualityRow(
                        name = track.label,
                        detail = if (track.isAutoGenerated) "Auto" else track.languageCode.uppercase(),
                        active = selected?.baseUrl == track.baseUrl,
                    ) {
                        onSelect(track)
                        onDismiss()
                    }
                }
            }
        }
    }
}

/** One row of [VideoQualitySheet] and sibling player sheets, styled with Material 3 Expressive frosted glass. */
@Composable
private fun QualityRow(
    name: String,
    detail: String?,
    active: Boolean,
    isAction: Boolean = false,
    onSelect: () -> Unit,
) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    val rowBg = if (active) {
        lerp(scheme.primaryContainer, scheme.primary, 0.14f).copy(alpha = 0.80f)
    } else {
        scheme.surfaceContainerHighest.copy(alpha = 0.38f)
    }
    val rowBorder = if (active) {
        scheme.primary.copy(alpha = 0.34f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.24f)
    }
    val labelColor = if (active) scheme.onPrimaryContainer else scheme.onSurface
    val detailColor = if (active) {
        scheme.onPrimaryContainer.copy(alpha = 0.78f)
    } else {
        scheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ROW_SHAPE)
            .background(rowBg)
            .border(if (active) 1.dp else 0.5.dp, rowBorder, ROW_SHAPE)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onSelect()
            }
            .padding(horizontal = 16.dp, vertical = 15.dp),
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
