package com.music.bitchord.ui.player

import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.ui.components.VideoDurationBadge
import com.music.bitchord.data.model.DescriptionLink
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.VideoComment
import com.music.bitchord.data.model.VideoWatchInfo
import com.music.bitchord.data.model.WatchChannel
import com.music.bitchord.data.model.isMixPlayback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watch sheet UI state preserved across portrait <-> fullscreen transitions for a video.
 */
@Stable
internal class WatchSheetState(
    initialWatchInfo: VideoWatchInfo? = null,
) {
    val watchInfoState = mutableStateOf(initialWatchInfo)
    val refreshingUpNextState = mutableStateOf(false)
    val descriptionExpandedState = mutableStateOf(false)
    val commentsOpenState = mutableStateOf(false)
    val listState = LazyListState()
}

/**
 * YouTube-style portrait watch layout: 16:9 video player at the top followed by
 * title/description, channel row, frosted action pills (Like, Comments, Share, Save),
 * expandable Comments list, and Up Next videos below.
 */
@Composable
internal fun YouTubeWatchLayout(
    song: Song,
    isPlaying: Boolean,
    rendered: Boolean,
    onRenderedChanged: (Boolean) -> Unit,
    likeStatus: LikeStatus,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onEnterFullscreen: () -> Unit,
    onOpenQuality: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenMenu: () -> Unit,
    onSave: () -> Unit = onOpenMenu,
    onMinimize: () -> Unit,
    onShare: () -> Unit,
    onOpenChannel: (String?, String) -> Unit,
    onPlayRelated: (Song) -> Unit,
    fallbackQueue: List<Song>,
    scrubber: @Composable () -> Unit,
    isLoading: Boolean = false,
    playbackSpeed: Float = 1f,
    onOpenSpeed: () -> Unit = {},
    onSeekBy: (Long) -> Unit = {},
    onHoldSpeed2x: (Boolean) -> Unit = {},
    windowWidth: Dp = 400.dp,
    windowHeight: Dp = 800.dp,
    videoAspect: Float = 16f / 9f,
    bottomInset: Dp = 0.dp,
    expandFraction: Float = 1f,
    onDragDown: (Float) -> Unit = {},
    onDragEnd: (Float) -> Unit = {},
    activeCaptionText: () -> String? = { null },
    captionsAvailable: Boolean = false,
    captionsActive: Boolean = false,
    onOpenCaptions: () -> Unit = {},
    audioTracksAvailable: Boolean = false,
    currentAudioLabel: String? = null,
    audioOverrideActive: Boolean = false,
    onOpenAudioTrack: () -> Unit = {},
    autoplayEnabled: Boolean = true,
    onToggleAutoplay: () -> Unit = {},
    loopEnabled: Boolean = false,
    onToggleLoop: () -> Unit = {},
    isLive: Boolean = false,
    watchState: WatchSheetState = remember(song.videoId) {
        WatchSheetState(YtMusicRepository.cachedWatchInfo(song.videoId))
    },
    renderVideoSurface: Boolean = true,
    onVideoBoundsInRoot: (Rect, Dp) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var watchInfo by watchState.watchInfoState
    var refreshingUpNext by watchState.refreshingUpNextState
    var descriptionExpanded by watchState.descriptionExpandedState
    var commentsOpen by watchState.commentsOpenState
    var collaboratorPickerOpen by remember(song.videoId) { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var holding2x by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<VideoSeekFeedback?>(null) }
    val latestOnHoldSpeed2x by rememberUpdatedState(onHoldSpeed2x)
    val latestOnDragDown by rememberUpdatedState(onDragDown)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnEnterFullscreen by rememberUpdatedState(onEnterFullscreen)
    val latestExpandFraction by rememberUpdatedState(expandFraction)
    val latestHolding2x by rememberUpdatedState(holding2x)
    val latestOnVideoBoundsInRoot by rememberUpdatedState(onVideoBoundsInRoot)
    val watchScope = rememberCoroutineScope()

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
    val twoColumnLayout = windowWidth >= 840.dp || (windowWidth >= 600.dp && windowWidth > windowHeight)
    val playerContainerAspect = videoAspect.takeIf { it > 0f }?.coerceIn(0.85f, 16f / 9f) ?: (16f / 9f)
    val dock = LocalPlayerDock.current
    val usesContainerMorph = dock?.containerMorph == true
    val liveOpenFraction: () -> Float = { dock?.openFraction() ?: expandFraction }
    val collapseT = (1f - expandFraction).coerceIn(0f, 1f)
    val bgAlpha = if (usesContainerMorph) 1f else ((expandFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)
    val detailsAlphaFn: () -> Float = {
        val open = liveOpenFraction()
        val t = ((open - 0.08f) / 0.80f).coerceIn(0f, 1f)
        t * t * (3f - 2f * t)
    }
    val heroFadeAlpha = if (usesContainerMorph) 1f else (expandFraction / 0.14f).coerceIn(0f, 1f)
    val watchBgColor = MaterialTheme.colorScheme.background
    val watchSurfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val watchSurfaceActiveColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val watchHeaderSurfaceColor = MaterialTheme.colorScheme.surfaceContainer
    val onWatchSurface = MaterialTheme.colorScheme.onSurface
    val onWatchSurfaceMuted = MaterialTheme.colorScheme.onSurfaceVariant
    val watchPullNestedScroll = remember(onDragDown, onDragEnd) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    onDragDown(available.y)
                    return available
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                onDragEnd(available.y)
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(song.videoId) {
        YtMusicRepository.rememberChannelAvatar(song.artistId, song.channelAvatarUrl)
        if (watchInfo != null) return@LaunchedEffect
        val cached = YtMusicRepository.cachedWatchInfo(song.videoId)
        if (cached != null) {
            watchInfo = cached
            return@LaunchedEffect
        }
        val info = YtMusicRepository.youtubeWatchInfo(song.videoId).getOrNull()
        info?.likeStatus?.let { status ->
            com.music.bitchord.data.LikeState.rememberStated(song.videoId, status)
        }
        watchInfo = info
    }

    val refreshUpNextOnly: () -> Unit = {
        if (!refreshingUpNext) {
            refreshingUpNext = true
            watchScope.launch {
                try {
                    val fresh = YtMusicRepository.youtubeWatchInfo(song.videoId, forceRefresh = true).getOrNull()
                    if (fresh != null) {
                        watchInfo = watchInfo?.copy(relatedVideos = fresh.relatedVideos) ?: fresh
                    }
                } finally {
                    refreshingUpNext = false
                }
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(3_200L)
            controlsVisible = false
        }
    }

    val isMix = song.isMixPlayback()
    val upNext = remember(watchInfo, fallbackQueue, song.videoId, isMix) {
        if (isMix) {
            fallbackQueue.filterNot { it.videoId == song.videoId }
        } else {
            val related = watchInfo?.relatedVideos.orEmpty()
            if (related.isNotEmpty()) related else fallbackQueue.filterNot { it.videoId == song.videoId }
        }
    }

    val videoPlayerSurface: @Composable (Modifier, Dp?) -> Unit = { videoModifier, maxVideoHeight ->
        val velocityTracker = remember { VelocityTracker() }
        var videoRootOrigin by remember { mutableStateOf(Offset.Zero) }
        var heroBounds by remember { mutableStateOf(Rect.Zero) }
        var lastRootY by remember { mutableFloatStateOf(0f) }
        val heroCornerDp = lerpDp(if (twoColumnLayout) 12.dp else 0.dp, 8.dp, collapseT)
        BoxWithConstraints(
            modifier = videoModifier.zIndex(10f),
            contentAlignment = Alignment.Center,
        ) {
            val aspect = playerContainerAspect
            val fullHeight = maxWidth / aspect
            val boundedHeight = if (maxVideoHeight != null && fullHeight > maxVideoHeight) maxVideoHeight else fullHeight
            val frameWidth = (boundedHeight * aspect).coerceAtMost(maxWidth)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(boundedHeight)
                    .then(
                        if (!renderVideoSurface) {
                            Modifier
                        } else if (twoColumnLayout) {
                            Modifier
                                .clip(RoundedCornerShape(heroCornerDp))
                                .background(Color.Black.copy(alpha = bgAlpha))
                        } else {
                            Modifier.background(Color.Black.copy(alpha = bgAlpha))
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
        Box(
            modifier = Modifier
                .width(frameWidth)
                .height(boundedHeight)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val origin = coords.positionInRoot()
                        val bounds = Rect(origin, coords.size.toSize())
                        videoRootOrigin = origin
                        heroBounds = bounds
                        latestOnVideoBoundsInRoot(bounds, heroCornerDp)
                    }
                }
                .pointerInput(Unit) {
                    val upFullscreenThresholdPx = 48.dp.toPx()
                    val upFlickDistancePx = 12.dp.toPx()
                    val upFlickVelocityPx = -750f
                    var dragStartRootY = 0f
                    var totalDeltaY = 0f
                    // 0 = undecided, 1 = collapse drag, 2 = swipe-up fullscreen consumed
                    var gestureMode = 0
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            velocityTracker.resetTracking()
                            dragStartRootY = videoRootOrigin.y + startOffset.y
                            lastRootY = dragStartRootY
                            totalDeltaY = 0f
                            gestureMode = 0
                        },
                        onVerticalDrag = { change, _ ->
                            val rootPos = videoRootOrigin + change.position
                            val deltaY = rootPos.y - lastRootY
                            lastRootY = rootPos.y
                            totalDeltaY = rootPos.y - dragStartRootY
                            velocityTracker.addPosition(change.uptimeMillis, rootPos)
                            when (gestureMode) {
                                2 -> {
                                    change.consume()
                                }
                                1 -> {
                                    if (deltaY != 0f) latestOnDragDown(deltaY)
                                }
                                else -> {
                                    val canSwipeFullscreen = !latestHolding2x && (dock?.openFraction() ?: latestExpandFraction) >= 0.98f
                                    when {
                                        canSwipeFullscreen && totalDeltaY <= -upFullscreenThresholdPx -> {
                                            gestureMode = 2
                                            change.consume()
                                            latestOnEnterFullscreen()
                                        }
                                        totalDeltaY > viewConfiguration.touchSlop -> {
                                            gestureMode = 1
                                            if (deltaY != 0f) latestOnDragDown(deltaY)
                                        }
                                        !canSwipeFullscreen && deltaY != 0f -> {
                                            gestureMode = 1
                                            latestOnDragDown(deltaY)
                                        }
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            val vy = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
                            when (gestureMode) {
                                2 -> Unit
                                1 -> latestOnDragEnd(vy)
                                else -> {
                                    val canSwipeFullscreen = !latestHolding2x && (dock?.openFraction() ?: latestExpandFraction) >= 0.98f
                                    if (canSwipeFullscreen && totalDeltaY <= -upFlickDistancePx && vy <= upFlickVelocityPx) {
                                        latestOnEnterFullscreen()
                                    } else {
                                        latestOnDragEnd(vy)
                                    }
                                }
                            }
                            gestureMode = 0
                        },
                        onDragCancel = {
                            if (gestureMode == 1) latestOnDragEnd(0f)
                            gestureMode = 0
                        },
                    )
                }
                .videoPlayerGestures(
                    enabled = expandFraction > 0.7f,
                    onTap = { controlsVisible = !controlsVisible },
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = heroFadeAlpha
                        if (!usesContainerMorph && collapseT > 0.001f && heroBounds.width > 0f && heroBounds.height > 0f) {
                            val target = dock?.miniArtInRoot()
                            if (target != null && target.width > 0f && target.height > 0f) {
                                val targetScale = (target.width / heroBounds.width).coerceIn(0.04f, 1f)
                                val s = androidx.compose.ui.util.lerp(1f, targetScale, collapseT)
                                scaleX = s
                                scaleY = s
                                translationX = (target.center.x - heroBounds.center.x) * collapseT
                                translationY = (target.center.y - heroBounds.center.y) * collapseT
                            } else {
                                val s = androidx.compose.ui.util.lerp(1f, 0.25f, collapseT)
                                scaleX = s
                                scaleY = s
                                translationY = collapseT * heroBounds.height * 0.65f
                            }
                        }
                    }
                    .clip(RoundedCornerShape(heroCornerDp))
                    .then(if (renderVideoSurface) Modifier.background(Color.Black) else Modifier),
            ) {
            if (renderVideoSurface) {
                if (!rendered) {
                    val thumbUrl = song.thumbnailUrl
                    if (!thumbUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f)),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    } else {
                        VideoLoadingBackdrop(Modifier.fillMaxSize())
                    }
                }
                MusicVideoSurface(
                    videoId = song.videoId,
                    fit = true,
                    onRenderedChanged = onRenderedChanged,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (rendered && isLoading && !(expandFraction > 0.7f && (controlsVisible || !isPlaying))) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            VideoGestureFeedbackOverlay(
                holding2x = holding2x,
                seekFeedback = seekFeedback,
                topPadding = 12.dp,
                modifier = Modifier.fillMaxSize(),
            )
            ActiveVideoCaptionOverlay(
                text = activeCaptionText,
                fullscreen = false,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        horizontal = 12.dp,
                        vertical = if (expandFraction > 0.7f && (controlsVisible || !isPlaying)) 44.dp else 10.dp,
                    ),
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = expandFraction > 0.7f && (controlsVisible || !isPlaying),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.62f),
                                0.45f to Color.Black.copy(alpha = 0.36f),
                                1f to Color.Black.copy(alpha = 0.86f),
                            ),
                        ),
                ) {
                    IconButton(
                        onClick = onMinimize,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Minimize",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(onClick = onOpenCaptions) {
                            Icon(
                                imageVector = if (captionsActive) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                                contentDescription = "Captions",
                                tint = if (captionsActive) Color.White else Color.White.copy(alpha = 0.72f),
                            )
                        }
                        if (audioTracksAvailable) {
                            IconButton(onClick = onOpenAudioTrack) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = "Audio language",
                                    tint = if (audioOverrideActive) Color.White else Color.White.copy(alpha = 0.88f),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = if (playbackSpeed != 1f) 0.65f else 0.38f))
                                .clickable(onClick = onOpenSpeed)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = formatPlaybackSpeed(playbackSpeed),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        IconButton(onClick = onOpenQuality) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Quality", tint = Color.White)
                        }
                        IconButton(onClick = onEnterFullscreen) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = "Fullscreen", tint = Color.White)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                            .clickable(onClick = onPlayPause),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp),
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        scrubber()
                    }
                }
            }
            }
        }
            }
        }
    }

    val collaborators = watchInfo?.channels.orEmpty()
    val rawFallbackArtist = song.artist.substringBefore(" • ").trim()
    val channelName = watchInfo?.channelName?.ifBlank { null }
        ?: rawFallbackArtist.ifBlank { "YouTube Channel" }
    val channelId = watchInfo?.channelId ?: song.artistId ?: collaborators.firstOrNull()?.channelId

    if (collaboratorPickerOpen && collaborators.size > 1) {
        WatchCollaboratorsDialog(
            channels = collaborators,
            onDismiss = { collaboratorPickerOpen = false },
            onSelect = { selected ->
                collaboratorPickerOpen = false
                onOpenChannel(selected.channelId, selected.name)
            },
        )
    }

    val renderMetaItems: LazyListScope.() -> Unit = {
        item(key = "watch-header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { descriptionExpanded = !descriptionExpanded },
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = onWatchSurface,
                            maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (descriptionExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = onWatchSurfaceMuted,
                            modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                        )
                    }
                    val meta = listOfNotNull(
                        watchInfo?.viewCountText,
                        watchInfo?.publishedText,
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = onWatchSurfaceMuted,
                        )
                    }
                }
                if (descriptionExpanded && !watchInfo?.description.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    LinkedDescriptionText(
                        text = watchInfo?.description.orEmpty(),
                        links = watchInfo?.descriptionLinks.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = onWatchSurface.copy(alpha = 0.88f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Show less",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = onWatchSurfaceMuted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { descriptionExpanded = false }
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }

        item(key = "watch-channel") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (collaborators.size > 1) {
                            collaboratorPickerOpen = true
                        } else {
                            onOpenChannel(channelId, channelName)
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (collaborators.size > 1) {
                    val stacked = collaborators.take(3)
                    Box(
                        modifier = Modifier
                            .width((36 + (stacked.size - 1) * 20).dp)
                            .height(38.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        stacked.forEachIndexed { idx, ch ->
                            WatchChannelAvatar(
                                avatarUrl = ch.avatarUrl,
                                fallbackInitial = ch.name.firstOrNull()?.uppercaseChar()?.toString() ?: "C",
                                modifier = Modifier
                                    .offset(x = (idx * 20).dp)
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, watchBgColor, CircleShape),
                            )
                        }
                    }
                } else {
                    val avatarVersion by YtMusicRepository.channelAvatarVersion.collectAsStateWithLifecycle()
                    val avatar = remember(song.videoId, song.channelAvatarUrl, channelId, watchInfo?.channelAvatarUrl, avatarVersion) {
                        watchInfo?.channelAvatarUrl?.takeIf { it.isNotBlank() }
                            ?: song.channelAvatarUrl?.takeIf { it.isNotBlank() }
                            ?: YtMusicRepository.cachedChannelAvatar(channelId)
                    }
                    WatchChannelAvatar(
                        avatarUrl = avatar,
                        fallbackInitial = channelName.first().uppercaseChar().toString(),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (collaborators.size > 1) {
                            collaborators.joinToString(" & ") { it.name }
                        } else {
                            channelName
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = onWatchSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = if (collaborators.size > 1) {
                        "${collaborators.size} channels • Tap to choose"
                    } else {
                        watchInfo?.subscriberCountText
                    }
                    subtitle?.let { sub ->
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelMedium,
                            color = onWatchSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item(key = "watch-actions") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    val info = watchInfo
                    val watchLikeLabel = remember(
                        info?.likeCountText,
                        info?.likedCountText,
                        info?.likeStatus,
                        likeStatus,
                    ) {
                        com.music.bitchord.data.model.LikeCountFormatter.adjustedLabel(
                            baseCountText = info?.likeCountText,
                            likedCountText = info?.likedCountText,
                            baseLiked = info?.likeStatus == LikeStatus.LIKE,
                            isLiked = likeStatus == LikeStatus.LIKE,
                        )
                    }
                    WatchActionChip(
                        icon = if (likeStatus == LikeStatus.LIKE) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                        label = watchLikeLabel,
                        highlighted = likeStatus == LikeStatus.LIKE,
                        onClick = onToggleLike,
                    )
                }
                item {
                    WatchActionChip(
                        icon = Icons.AutoMirrored.Rounded.Comment,
                        label = watchInfo?.commentCountText?.let { "Comments ($it)" } ?: "Comments",
                        highlighted = commentsOpen,
                        onClick = { commentsOpen = !commentsOpen },
                    )
                }
                item {
                    WatchActionChip(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        highlighted = false,
                        onClick = onShare,
                    )
                }
                item {
                    WatchActionChip(
                        icon = Icons.Rounded.BookmarkAdd,
                        label = "Save",
                        highlighted = false,
                        onClick = onSave,
                    )
                }
                if (audioTracksAvailable) {
                    item {
                        WatchActionChip(
                            icon = Icons.Rounded.Language,
                            label = currentAudioLabel ?: "Audio",
                            highlighted = audioOverrideActive,
                            onClick = onOpenAudioTrack,
                        )
                    }
                }
                item {
                    WatchActionChip(
                        icon = if (loopEnabled) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        label = if (loopEnabled) "Looping" else "Loop",
                        highlighted = loopEnabled,
                        onClick = onToggleLoop,
                    )
                }
                item {
                    WatchActionChip(
                        icon = Icons.Rounded.Fullscreen,
                        label = "Fullscreen",
                        highlighted = false,
                        onClick = onEnterFullscreen,
                    )
                }
            }
        }
    }

    if (twoColumnLayout) {
        val landscapeMaxVideoHeight = (windowHeight * 0.54f).coerceAtLeast(200.dp)
        Row(
            modifier = modifier
                .fillMaxSize()
                .then(if (renderVideoSurface) Modifier.background(watchBgColor.copy(alpha = bgAlpha)) else Modifier)
                .nestedScroll(watchPullNestedScroll)
                .statusBarsPadding()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.60f)
                    .fillMaxHeight()
                    .zIndex(10f),
            ) {
                videoPlayerSurface(Modifier.fillMaxWidth(), landscapeMaxVideoHeight)
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .graphicsLayer { alpha = detailsAlphaFn() },
                    contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
                ) {
                    renderMetaItems()
                    item(key = "watch-tablet-comments-teaser") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (commentsOpen) watchSurfaceActiveColor else watchSurfaceColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { commentsOpen = !commentsOpen },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Comment,
                                    contentDescription = null,
                                    tint = onWatchSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = when {
                                        commentsOpen -> "Viewing comments • Tap to show Up next"
                                        watchInfo?.commentCountText != null -> "View comments (${watchInfo?.commentCountText})"
                                        else -> "Tap to view comments"
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = onWatchSurface,
                                )
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(0.40f)
                    .fillMaxHeight()
                    .graphicsLayer { alpha = detailsAlphaFn() },
            ) {
                if (commentsOpen) {
                    WatchCommentsHeader(
                        commentCountText = watchInfo?.commentCountText,
                        onClose = { commentsOpen = false },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(watchHeaderSurfaceColor)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                    VideoCommentsContent(
                        continuation = watchInfo?.commentsContinuation,
                        videoId = song.videoId,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = bottomInset),
                    )
                } else {
                    LazyColumn(
                        state = watchState.listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
                    ) {
                        if (upNext.isNotEmpty()) {
                            item(key = "watch-upnext-tablet") {
                                UpNextHeader(
                                    horizontalPadding = 8.dp,
                                    isMix = isMix,
                                    autoplayEnabled = autoplayEnabled,
                                    onToggleAutoplay = onToggleAutoplay,
                                    refreshing = refreshingUpNext,
                                    onRefresh = refreshUpNextOnly,
                                )
                            }
                            items(
                                items = upNext,
                                key = { "upnext:${it.videoId}" },
                            ) { video ->
                                val chName = video.artists.firstOrNull()?.name ?: video.artist.substringBefore(" • ")
                                UpNextVideoCard(
                                    video = video,
                                    horizontalPadding = 8.dp,
                                    onClick = { onPlayRelated(video) },
                                    onChannelClick = video.artistId?.let { id -> { onOpenChannel(id, chName) } },
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (renderVideoSurface) Modifier.background(watchBgColor.copy(alpha = bgAlpha)) else Modifier)
            .nestedScroll(watchPullNestedScroll)
            .statusBarsPadding(),
    ) {
        val portraitMaxVideoHeight = if (commentsOpen) {
            (windowHeight * 0.36f).coerceAtLeast(180.dp)
        } else {
            (windowHeight * 0.56f).coerceAtLeast(220.dp)
        }
        videoPlayerSurface(Modifier.fillMaxWidth(), portraitMaxVideoHeight)

        if (commentsOpen) {
            WatchCommentsHeader(
                commentCountText = watchInfo?.commentCountText,
                onClose = { commentsOpen = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .background(watchHeaderSurfaceColor)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .graphicsLayer { alpha = detailsAlphaFn() },
            )
            VideoCommentsContent(
                continuation = watchInfo?.commentsContinuation,
                videoId = song.videoId,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = bottomInset)
                    .graphicsLayer { alpha = detailsAlphaFn() },
            )
            return@Column
        }

        LazyColumn(
            state = watchState.listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer { alpha = detailsAlphaFn() },
            contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
        ) {
            renderMetaItems()

            item(key = "watch-comments-teaser") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = watchSurfaceColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { commentsOpen = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Comment,
                            contentDescription = null,
                            tint = onWatchSurface,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (watchInfo?.commentCountText != null) {
                                "View comments (${watchInfo?.commentCountText})"
                            } else {
                                "Tap to view comments"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = onWatchSurface,
                        )
                    }
                }
            }

            if (upNext.isNotEmpty()) {
                item(key = "watch-upnext-header") {
                    UpNextHeader(
                        horizontalPadding = 16.dp,
                        isMix = isMix,
                        autoplayEnabled = autoplayEnabled,
                        onToggleAutoplay = onToggleAutoplay,
                        refreshing = refreshingUpNext,
                        onRefresh = refreshUpNextOnly,
                    )
                }
                items(
                    items = upNext,
                    key = { "upnext:${it.videoId}" },
                ) { video ->
                    val chName = video.artists.firstOrNull()?.name ?: video.artist.substringBefore(" • ")
                    UpNextVideoCard(
                        video = video,
                        onClick = { onPlayRelated(video) },
                        onChannelClick = video.artistId?.let { id -> { onOpenChannel(id, chName) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchActionChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun UpNextHeader(
    horizontalPadding: Dp,
    isMix: Boolean,
    autoplayEnabled: Boolean,
    onToggleAutoplay: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = (horizontalPadding - 8.dp).coerceAtLeast(4.dp), top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Up next",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (isMix) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = "Mix",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (autoplayEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onToggleAutoplay),
            ) {
                Text(
                    text = if (autoplayEnabled) "Autoplay On" else "Autoplay Off",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (autoplayEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !refreshing,
                modifier = Modifier.size(36.dp),
            ) {
                if (refreshing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh recommendations",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UpNextVideoCard(
    video: Song,
    horizontalPadding: Dp = 16.dp,
    onClick: () -> Unit,
    onChannelClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 10.dp),
    ) {
        var thumbTier by remember(video.videoId, video.thumbnailUrl) { mutableStateOf(0) }
        val normalizedThumb = remember(video.videoId, video.thumbnailUrl) {
            val raw = video.thumbnailUrl
            val isLowYtImg = raw.isNullOrBlank() ||
                (raw.contains("ytimg.com/") && (
                    raw.contains("/hqdefault.") ||
                        raw.contains("/mqdefault.") ||
                        raw.contains("/default.") ||
                        raw.contains("/vi_webp/") ||
                        raw.contains("sqp=")
                    )) ||
                (video.isVideo && raw.contains("googleusercontent.com"))
            if (isLowYtImg && video.videoId.length == 11) {
                "https://i.ytimg.com/vi/${video.videoId}/hq720.jpg"
            } else {
                raw ?: "https://i.ytimg.com/vi/${video.videoId}/hq720.jpg"
            }
        }
        val thumbModel = when (thumbTier) {
            0 -> normalizedThumb
            1 -> "https://i.ytimg.com/vi/${video.videoId}/sddefault.jpg"
            else -> "https://i.ytimg.com/vi/${video.videoId}/hqdefault.jpg"
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            AsyncImage(
                model = thumbModel,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                onError = {
                    if (thumbTier < 2) {
                        thumbTier++
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            VideoDurationBadge(
                durationText = video.durationText,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            val channelLabel = video.artists.firstOrNull()?.name
                ?: video.artist.substringBefore(" • ").trim()
            val avatarModifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .let { if (onChannelClick != null) it.clickable(onClick = onChannelClick) else it }
            val avatarVersion by YtMusicRepository.channelAvatarVersion.collectAsStateWithLifecycle()
            val cachedAvatar = remember(video.videoId, video.channelAvatarUrl, video.artistId, avatarVersion) {
                video.channelAvatarUrl?.takeIf { it.isNotBlank() }
                    ?: YtMusicRepository.cachedChannelAvatar(video.artistId)
            }
            if (!cachedAvatar.isNullOrBlank()) {
                AsyncImage(
                    model = cachedAvatar,
                    contentDescription = channelLabel,
                    contentScale = ContentScale.Crop,
                    modifier = avatarModifier.background(Color.White.copy(alpha = 0.12f)),
                )
                Spacer(Modifier.width(12.dp))
            } else if (channelLabel.isNotBlank()) {
                Box(
                    modifier = avatarModifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = channelLabel.first().uppercaseChar().toString(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (video.artist.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = video.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Shared paginated YouTube comments list used by both [YouTubeWatchLayout] and
 * the vertical Shorts player comments sheet.
 */
@Composable
fun VideoCommentsContent(
    continuation: String?,
    modifier: Modifier = Modifier,
    videoId: String? = null,
) {
    var comments by remember(continuation, videoId) { mutableStateOf<List<VideoComment>>(emptyList()) }
    var nextToken by remember(continuation, videoId) { mutableStateOf<String?>(null) }
    var loading by remember(continuation, videoId) { mutableStateOf(true) }
    var loadingMore by remember(continuation, videoId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(continuation, videoId) {
        if (continuation.isNullOrBlank() && videoId.isNullOrBlank()) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        YtMusicRepository.youtubeVideoComments(continuation, videoId = videoId).onSuccess { result ->
            comments = result.comments
            nextToken = result.continuation
        }
        loading = false
    }

    if (loading) {
        Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    if (comments.isEmpty()) {
        Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                text = "No comments available",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items = comments, key = { "comment:${it.id}" }) { comment ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                if (!comment.authorAvatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = comment.authorAvatarUrl,
                        contentDescription = comment.author,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.1f)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = comment.author.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    val headerLine = listOfNotNull(
                        comment.author.takeIf { it.isNotBlank() },
                        comment.publishedText.takeIf { it.isNotBlank() },
                    ).joinToString(" • ")
                    if (headerLine.isNotBlank()) {
                        Text(
                            text = headerLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.65f),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = comment.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    comment.likeCountText?.let { likes ->
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUpOffAlt,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = likes,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }
        }

        nextToken?.let { token ->
            item(key = "load-more-comments") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(
                        enabled = !loadingMore,
                        onClick = {
                            scope.launch {
                                loadingMore = true
                                YtMusicRepository.youtubeVideoComments(token).onSuccess { next ->
                                    comments = (comments + next.comments).distinctBy { it.id }
                                    nextToken = next.continuation
                                }
                                loadingMore = false
                            }
                        },
                    ) {
                        Text(if (loadingMore) "Loading..." else "Load more comments", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchChannelAvatar(
    avatarUrl: String?,
    fallbackInitial: String,
    modifier: Modifier = Modifier,
) {
    if (!avatarUrl.isNullOrBlank()) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(Color.White.copy(alpha = 0.1f)),
        )
    } else {
        Box(
            modifier = modifier.background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = fallbackInitial,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun WatchCollaboratorsDialog(
    channels: List<WatchChannel>,
    onDismiss: () -> Unit,
    onSelect: (WatchChannel) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surfaceContainerHigh,
            contentColor = colorScheme.onSurface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Channels",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = colorScheme.onSurfaceVariant,
                        )
                    }
                }
                channels.forEach { ch ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.surfaceContainerHighest)
                            .clickable { onSelect(ch) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        WatchChannelAvatar(
                            avatarUrl = ch.avatarUrl,
                            fallbackInitial = ch.name.firstOrNull()?.uppercaseChar()?.toString() ?: "C",
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = ch.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            ch.subtitle?.let { sub ->
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val PLAIN_URL_REGEX = Regex("""(?:https?://|www\.)[^\s<>()\[\]"']+""")

/**
 * Renders description text with tappable hyperlinks (both explicit Innertube command runs
 * and plain URLs) that launch the system browser.
 */
@Composable
fun LinkedDescriptionText(
    text: String,
    links: List<DescriptionLink> = emptyList(),
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated: AnnotatedString = remember(text, links, linkColor) {
        buildAnnotatedString {
            append(text)
            val added = mutableListOf<IntRange>()
            links.forEach { link ->
                val start = link.startIndex
                val end = link.startIndex + link.length
                if (start in 0 until text.length && end in (start + 1)..text.length) {
                    val normalizedUrl = if (link.url.startsWith("http://") || link.url.startsWith("https://")) {
                        link.url
                    } else if (link.url.startsWith("/")) {
                        "https://www.youtube.com${link.url}"
                    } else {
                        "https://${link.url}"
                    }
                    addLink(
                        LinkAnnotation.Url(
                            url = normalizedUrl,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            ),
                        ),
                        start = start,
                        end = end,
                    )
                    added += start until end
                }
            }
            for (match in PLAIN_URL_REGEX.findAll(text)) {
                val raw = match.value.trimEnd('.', ',', ';', ':', '!', '?')
                if (raw.isEmpty()) continue
                val start = match.range.first
                val end = start + raw.length
                val overlaps = added.any { existing -> start < existing.last + 1 && end > existing.first }
                if (overlaps) continue
                val url = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
                addLink(
                    LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                    ),
                    start = start,
                    end = end,
                )
            }
        }
    }
    Text(
        text = annotated,
        style = style.copy(color = color),
        modifier = modifier,
    )
}

@Composable
private fun WatchCommentsHeader(
    commentCountText: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
            Text(
                text = listOfNotNull("Comments", commentCountText).joinToString(" • "),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Close comments",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
    }
}
