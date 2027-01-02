package com.music.bitchord.ui.player

import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
    onOpenSettings: () -> Unit,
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
    onSeekBy: (Long) -> Unit = {},
    onSeekToMs: (Long) -> Unit = {},
    onHoldSpeed2x: (Boolean) -> Unit = {},
    windowWidth: Dp = 400.dp,
    windowHeight: Dp = 800.dp,
    videoAspect: Float = 16f / 9f,
    bottomInset: Dp = 0.dp,
    expandFraction: Float = 1f,
    onDragDown: (Float) -> Unit = {},
    onDragEnd: (Float) -> Unit = {},
    activeCaptionText: () -> String? = { null },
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
    val bgAlpha = if (usesContainerMorph) 0f else ((expandFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)
    val detailsAlphaFn: () -> Float = {
        val open = liveOpenFraction()
        val t = ((open - 0.14f) / 0.60f).coerceIn(0f, 1f)
        t * t * (3f - 2f * t)
    }
    val heroFadeAlpha = if (usesContainerMorph) 1f else (expandFraction / 0.14f).coerceIn(0f, 1f)
    val watchBgColor = MaterialTheme.colorScheme.background
    val watchSurfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val watchSurfaceActiveColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val watchHeaderSurfaceColor = MaterialTheme.colorScheme.surfaceContainer
    val onWatchSurface = MaterialTheme.colorScheme.onSurface
    val onWatchSurfaceMuted = MaterialTheme.colorScheme.onSurfaceVariant
    val playerGesturesEnabled by PlayerSettings.playerGesturesEnabled.collectAsStateWithLifecycle()
    val doubleTapSeekSeconds by PlayerSettings.doubleTapSeekSeconds.collectAsStateWithLifecycle()
    var adjustHud by remember { mutableStateOf<PlayerAdjustHud?>(null) }
    LaunchedEffect(adjustHud?.dragging, adjustHud?.level, adjustHud?.kind) {
        val current = adjustHud ?: return@LaunchedEffect
        if (!current.dragging) {
            delay(650L)
            if (adjustHud?.dragging == false) adjustHud = null
        }
    }
    var descriptionCollapsePullY by remember { mutableStateOf(0f) }
    var swallowPullAfterDescCollapse by remember { mutableStateOf(false) }
    val latestDescriptionExpanded by rememberUpdatedState(descriptionExpanded)
    val watchPullNestedScroll = remember(onDragDown, onDragEnd) {
        val descCollapseThresholdPx = 56f
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (swallowPullAfterDescCollapse && source == NestedScrollSource.UserInput && available.y > 0f) {
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    if (swallowPullAfterDescCollapse) return available
                    // When the full video's description is expanded, swiping down collapses
                    // the description first instead of minimizing the whole video player.
                    if (latestDescriptionExpanded) {
                        descriptionCollapsePullY += available.y
                        if (descriptionCollapsePullY >= descCollapseThresholdPx) {
                            descriptionCollapsePullY = 0f
                            swallowPullAfterDescCollapse = true
                            descriptionExpanded = false
                        }
                        return available
                    }
                    onDragDown(available.y)
                    return available
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                descriptionCollapsePullY = 0f
                if (swallowPullAfterDescCollapse) {
                    swallowPullAfterDescCollapse = false
                    return available
                }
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
    val isPlaylist = !isMix &&
        song.playbackSourceType == com.music.bitchord.data.model.PlaybackSourceType.BROWSE &&
        song.playbackSourceId?.let { id ->
            id.startsWith("VL") || id.startsWith("PL") || id.startsWith("UU")
        } == true
    val playlistBadge = when {
        isMix -> "Mix"
        isPlaylist -> song.playbackSource?.takeIf { it.isNotBlank() } ?: "Playlist"
        else -> null
    }
    val upNext = remember(watchInfo, fallbackQueue, song.videoId, isMix, isPlaylist) {
        when {
            isPlaylist && fallbackQueue.isNotEmpty() -> fallbackQueue
            isMix -> fallbackQueue.filterNot { it.videoId == song.videoId }
            else -> {
                val related = watchInfo?.relatedVideos.orEmpty()
                if (related.isNotEmpty()) related else fallbackQueue.filterNot { it.videoId == song.videoId }
            }
        }
    }
    val suggestedAfterPlaylist = remember(watchInfo, fallbackQueue, song.videoId, isPlaylist) {
        if (!isPlaylist || fallbackQueue.size >= STANDARD_UP_NEXT_COUNT) {
            emptyList()
        } else {
            val existingIds = fallbackQueue.mapTo(HashSet()) { it.videoId }
            existingIds += song.videoId
            watchInfo?.relatedVideos.orEmpty()
                .filter { it.videoId !in existingIds }
                .take(STANDARD_UP_NEXT_COUNT - fallbackQueue.size)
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
                        } else {
                            Modifier
                                .drawBehind {
                                    val a = if (usesContainerMorph) detailsAlphaFn() else bgAlpha
                                    if (a > 0f) {
                                        if (twoColumnLayout) {
                                            val r = heroCornerDp.toPx()
                                            drawRoundRect(
                                                color = Color.Black.copy(alpha = a),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                                            )
                                        } else {
                                            drawRect(Color.Black.copy(alpha = a))
                                        }
                                    }
                                }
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
                    val topEdgeGuardPx = 48.dp.toPx()
                    val bottomEdgeGuardPx = 40.dp.toPx()
                    var dragStartRootY = 0f
                    var totalDeltaY = 0f
                    var ignoreEdgeGesture = false
                    // 0 = undecided, 1 = collapse drag, 2 = swipe-up fullscreen consumed
                    var gestureMode = 0
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            velocityTracker.resetTracking()
                            dragStartRootY = videoRootOrigin.y + startOffset.y
                            lastRootY = dragStartRootY
                            totalDeltaY = 0f
                            ignoreEdgeGesture = startOffset.y <= topEdgeGuardPx ||
                                startOffset.y >= size.height - bottomEdgeGuardPx
                            gestureMode = 0
                        },
                        onVerticalDrag = { change, _ ->
                            if (ignoreEdgeGesture) return@detectVerticalDragGestures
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
                            if (ignoreEdgeGesture) {
                                ignoreEdgeGesture = false
                                gestureMode = 0
                                return@detectVerticalDragGestures
                            }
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
                            if (ignoreEdgeGesture) {
                                ignoreEdgeGesture = false
                                gestureMode = 0
                                return@detectVerticalDragGestures
                            }
                            if (gestureMode == 1) latestOnDragEnd(0f)
                            gestureMode = 0
                        },
                    )
                }
                .playerBrightnessVolumeGestures(
                    enabled = playerGesturesEnabled && expandFraction > 0.7f,
                    onHudChanged = { adjustHud = it },
                )
                .videoPlayerGestures(
                    enabled = expandFraction > 0.7f,
                    onTap = { controlsVisible = !controlsVisible },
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = heroFadeAlpha
                        val open = liveOpenFraction()
                        val targetCornerDp = if (twoColumnLayout) 12.dp else 0.dp
                        if (!usesContainerMorph && open < 0.999f && heroBounds.width > 0f && heroBounds.height > 0f) {
                            val t = 1f - open
                            val target = dock?.miniArtInRoot()
                            if (target != null && target.width > 0f && target.height > 0f) {
                                val targetScale = (target.width / heroBounds.width).coerceIn(0.04f, 1f)
                                val s = androidx.compose.ui.util.lerp(1f, targetScale, t)
                                scaleX = s
                                scaleY = s
                                translationX = (target.center.x - heroBounds.center.x) * t
                                translationY = (target.center.y - heroBounds.center.y) * t
                                val cornerPx = lerpDp(targetCornerDp, dock.miniArtCorner(), t).toPx() / s.coerceAtLeast(0.04f)
                                shape = RoundedCornerShape(cornerPx)
                                clip = cornerPx > 0f
                            } else {
                                val s = androidx.compose.ui.util.lerp(1f, 0.25f, t)
                                scaleX = s
                                scaleY = s
                                translationX = 0f
                                translationY = t * heroBounds.height * 0.65f
                                shape = RoundedCornerShape(heroCornerDp)
                                clip = heroCornerDp > 0.dp
                            }
                        } else {
                            scaleX = 1f
                            scaleY = 1f
                            translationX = 0f
                            translationY = 0f
                            shape = RoundedCornerShape(targetCornerDp)
                            clip = targetCornerDp > 0.dp
                        }
                    }
                    .then(if (renderVideoSurface) Modifier.background(Color.Black) else Modifier),
            ) {
            val showControlsOverlay = expandFraction > 0.7f && (controlsVisible || !isPlaying)
            val compactPhoneVideo = !twoColumnLayout && (windowWidth < 600.dp)
            if (renderVideoSurface) {
                if (!rendered) {
                    val thumbUrl = remember(song.videoId, song.thumbnailUrl, song.isVideo) {
                        upgradeVideoPreviewThumb(song.videoId, song.thumbnailUrl, song.isVideo)
                    }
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
                        if (!showControlsOverlay) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(60.dp)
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
                    } else if (!showControlsOverlay) {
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
            if (rendered && isLoading && !showControlsOverlay) {
                VideoControlBox(
                    shape = CircleShape,
                    cornerRadius = (-1).dp,
                    fallbackTint = Color.Unspecified,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(60.dp),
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
                topPadding = 12.dp,
                modifier = Modifier.fillMaxSize(),
            )
            PlayerAdjustHudOverlay(
                hud = adjustHud,
                modifier = Modifier.fillMaxSize(),
            )
            if (!(compactPhoneVideo && showControlsOverlay)) {
                ActiveVideoCaptionOverlay(
                    text = activeCaptionText,
                    fullscreen = false,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            horizontal = 12.dp,
                            vertical = if (showControlsOverlay) 88.dp else 10.dp,
                        ),
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = expandFraction > 0.7f && (controlsVisible || !isPlaying),
                enter = if (backdropRenderEffectSupported) androidx.compose.animation.EnterTransition.None else fadeIn(),
                exit = if (backdropRenderEffectSupported) androidx.compose.animation.ExitTransition.None else fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.34f),
                                0.45f to Color.Black.copy(alpha = 0.16f),
                                1f to Color.Black.copy(alpha = 0.64f),
                            ),
                        ),
                ) {
                    VideoControlBox(
                        shape = CircleShape,
                        cornerRadius = (-1).dp,
                        onClick = onMinimize,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .size(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Minimize",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VideoControlBox(
                            shape = RoundedCornerShape(50),
                            cornerRadius = (-1).dp,
                            onClick = onOpenSettings,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        VideoControlBox(
                            shape = RoundedCornerShape(50),
                            cornerRadius = (-1).dp,
                            onClick = onEnterFullscreen,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Fullscreen,
                                contentDescription = "Fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    VideoControlBox(
                        shape = CircleShape,
                        cornerRadius = (-1).dp,
                        fallbackTint = Color.Unspecified,
                        onClick = onPlayPause,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(if (compactPhoneVideo) 50.dp else 60.dp),
                    ) {
                        if (isLoading) {
                            com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                                size = if (compactPhoneVideo) 28.dp else 34.dp,
                                color = Color.White,
                                delayMillis = 200L,
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(if (compactPhoneVideo) 30.dp else 36.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = if (compactPhoneVideo) 6.dp else 8.dp),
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
                        videoId = song.videoId,
                        onTimestampClick = onSeekToMs,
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
                            ?: YtMusicRepository.cachedChannelAvatar(channelId, song.videoId)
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
                horizontalArrangement = Arrangement.spacedBy(com.music.bitchord.ui.theme.ExpressiveSpacing.GroupGapSmall),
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
                item {
                    WatchActionChip(
                        icon = if (loopEnabled) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        label = "Loop",
                        highlighted = loopEnabled,
                        onClick = onToggleLoop,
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
                .windowInsetsPadding(com.music.bitchord.ui.theme.stableStatusBarInsets())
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
                            .padding(
                                bottom = if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) {
                                    0.dp
                                } else {
                                    maxOf(
                                        bottomInset,
                                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().coerceAtLeast(15.dp) + 74.dp,
                                    )
                                },
                            ),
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
                                    queueBadge = playlistBadge,
                                    autoplayEnabled = autoplayEnabled,
                                    onToggleAutoplay = onToggleAutoplay,
                                    refreshing = refreshingUpNext,
                                    onRefresh = refreshUpNextOnly,
                                )
                            }
                            items(
                                count = upNext.size,
                                key = { idx -> "upnext:$idx:${upNext[idx].videoId}" },
                            ) { idx ->
                                val video = upNext[idx]
                                val chName = video.artists.firstOrNull()?.name ?: video.artist.substringBefore(" • ")
                                UpNextVideoCard(
                                    video = video,
                                    isCurrent = isPlaylist && video.videoId == song.videoId,
                                    horizontalPadding = 8.dp,
                                    fallbackChannelName = watchInfo?.channelName,
                                    fallbackChannelAvatarUrl = watchInfo?.channelAvatarUrl,
                                    onClick = { onPlayRelated(video) },
                                    onChannelClick = video.artistId?.let { id -> { onOpenChannel(id, chName) } },
                                )
                            }
                        }
                        if (suggestedAfterPlaylist.isNotEmpty()) {
                            item(key = "watch-suggested-after-playlist-tablet") {
                                SuggestedAfterPlaylistHeader(
                                    horizontalPadding = 8.dp,
                                    refreshing = refreshingUpNext,
                                    onRefresh = refreshUpNextOnly,
                                )
                            }
                            items(
                                count = suggestedAfterPlaylist.size,
                                key = { idx -> "suggested:$idx:${suggestedAfterPlaylist[idx].videoId}" },
                            ) { idx ->
                                val video = suggestedAfterPlaylist[idx]
                                val chName = video.artists.firstOrNull()?.name ?: video.artist.substringBefore(" • ")
                                UpNextVideoCard(
                                    video = video,
                                    horizontalPadding = 8.dp,
                                    fallbackChannelName = watchInfo?.channelName,
                                    fallbackChannelAvatarUrl = watchInfo?.channelAvatarUrl,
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
            .windowInsetsPadding(com.music.bitchord.ui.theme.stableStatusBarInsets()),
    ) {
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val portraitMaxVideoHeight = when {
            commentsOpen && imeVisible -> (windowHeight * 0.22f).coerceAtLeast(120.dp)
            commentsOpen -> (windowHeight * 0.36f).coerceAtLeast(180.dp)
            else -> (windowHeight * 0.56f).coerceAtLeast(220.dp)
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
                    .padding(
                        bottom = if (imeVisible) {
                            0.dp
                        } else {
                            maxOf(
                                bottomInset,
                                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().coerceAtLeast(15.dp) + 74.dp,
                            )
                        },
                    )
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
                        queueBadge = playlistBadge,
                        autoplayEnabled = autoplayEnabled,
                        onToggleAutoplay = onToggleAutoplay,
                        refreshing = refreshingUpNext,
                        onRefresh = refreshUpNextOnly,
                    )
                }
                items(
                    count = upNext.size,
                    key = { idx -> "upnext:$idx:${upNext[idx].videoId}" },
                ) { idx ->
                    val video = upNext[idx]
                    val chName = video.artists.firstOrNull()?.name ?: video.artist.substringBefore(" • ")
                    UpNextVideoCard(
                        video = video,
                        isCurrent = isPlaylist && video.videoId == song.videoId,
                        fallbackChannelName = watchInfo?.channelName,
                        fallbackChannelAvatarUrl = watchInfo?.channelAvatarUrl,
                        onClick = { onPlayRelated(video) },
                        onChannelClick = video.artistId?.let { id -> { onOpenChannel(id, chName) } },
                    )
                }
            }
            if (suggestedAfterPlaylist.isNotEmpty()) {
                item(key = "watch-suggested-after-playlist") {
                    SuggestedAfterPlaylistHeader(
                        horizontalPadding = 16.dp,
                        refreshing = refreshingUpNext,
                        onRefresh = refreshUpNextOnly,
                    )
                }
                items(
                    count = suggestedAfterPlaylist.size,
                    key = { idx -> "suggested:$idx:${suggestedAfterPlaylist[idx].videoId}" },
                ) { idx ->
                    val video = suggestedAfterPlaylist[idx]
                    val chName = video.artists.firstOrNull()?.name ?: video.artist.substringBefore(" • ")
                    UpNextVideoCard(
                        video = video,
                        fallbackChannelName = watchInfo?.channelName,
                        fallbackChannelAvatarUrl = watchInfo?.channelAvatarUrl,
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
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(highlighted) {
        if (settled) {
            pop.snapTo(1.14f)
            pop.animateTo(1f, com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial())
        }
        settled = true
    }
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "watchChipPress",
    )
    val iconScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (highlighted) 1.18f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "watchChipIconScale",
    )
    val corner by animateDpAsState(
        targetValue = when {
            pressed -> com.music.bitchord.ui.theme.ExpressiveShapeTokens.Small
            highlighted -> com.music.bitchord.ui.theme.ExpressiveShapeTokens.Medium
            else -> 20.dp
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "watchChipCorner",
    )
    val bg by animateColorAsState(
        targetValue = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "watchChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "watchChipFg",
    )
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Surface(
        shape = shape,
        color = bg,
        modifier = Modifier
            .height(40.dp)
            .graphicsLayer {
                val s = pressScale * pop.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    },
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun UpNextHeader(
    horizontalPadding: Dp,
    queueBadge: String?,
    autoplayEnabled: Boolean,
    onToggleAutoplay: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = if (queueBadge != null) horizontalPadding else (horizontalPadding - 8.dp).coerceAtLeast(4.dp),
                top = 6.dp,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Up next",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        val autoInteraction = remember { MutableInteractionSource() }
        val autoPressed by autoInteraction.collectIsPressedAsState()
        val autoPop = remember { androidx.compose.animation.core.Animatable(1f) }
        var autoSettled by remember { mutableStateOf(false) }
        LaunchedEffect(autoplayEnabled) {
            if (autoSettled) {
                autoPop.snapTo(1.14f)
                autoPop.animateTo(1f, com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial())
            }
            autoSettled = true
        }
        val autoPressScale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (autoPressed) 0.86f else 1f,
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
            label = "autoplayPress",
        )
        val autoCorner by animateDpAsState(
            targetValue = when {
                autoPressed -> com.music.bitchord.ui.theme.ExpressiveShapeTokens.Small
                autoplayEnabled -> com.music.bitchord.ui.theme.ExpressiveShapeTokens.Medium
                else -> 16.dp
            },
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
            label = "autoplayCorner",
        )
        val autoBg by animateColorAsState(
            targetValue = if (autoplayEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
            label = "autoplayBg",
        )
        val autoFg by animateColorAsState(
            targetValue = if (autoplayEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
            label = "autoplayFg",
        )
        val autoShape = RoundedCornerShape(autoCorner.coerceAtLeast(0.dp))
        Surface(
            shape = autoShape,
            color = autoBg,
            modifier = Modifier
                .height(32.dp)
                .graphicsLayer {
                    val s = autoPressScale * autoPop.value
                    scaleX = s
                    scaleY = s
                }
                .clip(autoShape)
                .clickable(interactionSource = autoInteraction, indication = null, onClick = onToggleAutoplay),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Autoplay",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = autoFg,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (queueBadge != null) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = queueBadge,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 140.dp)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        if (queueBadge == null) {
            IconButton(
                onClick = onRefresh,
                enabled = !refreshing,
                modifier = Modifier.size(36.dp),
            ) {
                if (refreshing) {
                    com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                        size = 18.dp,
                        color = MaterialTheme.colorScheme.primary,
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

private const val STANDARD_UP_NEXT_COUNT = 20

@Composable
private fun SuggestedAfterPlaylistHeader(
    horizontalPadding: Dp,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 6.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = horizontalPadding, end = (horizontalPadding - 8.dp).coerceAtLeast(4.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Suggested videos",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onRefresh,
                enabled = !refreshing,
                modifier = Modifier.size(36.dp),
            ) {
                if (refreshing) {
                    com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                        size = 18.dp,
                        color = MaterialTheme.colorScheme.primary,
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
    isCurrent: Boolean = false,
    horizontalPadding: Dp = 16.dp,
    fallbackChannelName: String? = null,
    fallbackChannelAvatarUrl: String? = null,
    onClick: () -> Unit,
    onChannelClick: (() -> Unit)? = null,
) {
    val upInteraction = remember { MutableInteractionSource() }
    val upPressed by upInteraction.collectIsPressedAsState()
    val upScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (upPressed) 0.97f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "upNextCardScale",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = upScale
                scaleY = upScale
            }
            .then(
                if (isCurrent) {
                    Modifier
                        .padding(horizontal = (horizontalPadding - 8.dp).coerceAtLeast(0.dp), vertical = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f))
                } else {
                    Modifier
                },
            )
            .clickable(interactionSource = upInteraction, indication = null, onClick = onClick)
            .padding(
                horizontal = if (isCurrent) 8.dp else horizontalPadding,
                vertical = 10.dp,
            ),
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
            val cachedAvatar = remember(
                video.videoId,
                video.channelAvatarUrl,
                video.artistId,
                channelLabel,
                fallbackChannelName,
                fallbackChannelAvatarUrl,
                avatarVersion,
            ) {
                video.channelAvatarUrl?.takeIf { it.isNotBlank() }
                    ?: YtMusicRepository.cachedChannelAvatar(video.artistId, video.videoId)
                    ?: fallbackChannelAvatarUrl?.takeIf {
                        it.isNotBlank() &&
                            !fallbackChannelName.isNullOrBlank() &&
                            channelLabel.equals(fallbackChannelName, ignoreCase = true)
                    }
                    ?: YtMusicRepository.cachedChannelAvatarByName(channelLabel)
            }
            if (cachedAvatar.isNullOrBlank() && (!video.artistId.isNullOrBlank() || video.videoId.isNotBlank())) {
                LaunchedEffect(video.artistId, video.videoId) {
                    YtMusicRepository.ensureChannelAvatar(video.artistId, video.videoId)
                }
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
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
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
 * Shared YouTube-style interactive comments view used by both [YouTubeWatchLayout] and
 * the vertical Shorts player comments sheet (sort, like/dislike, creator badges,
 * expandable reply threads, and authenticated comment/reply composer).
 */
@Composable
fun VideoCommentsContent(
    continuation: String?,
    modifier: Modifier = Modifier,
    videoId: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val composerFocus = remember { FocusRequester() }
    val signedIn = remember { YtMusicRepository.isSignedIn }

    val contentKey = videoId?.takeIf { it.isNotBlank() } ?: continuation
    var sortOverrideToken by remember(contentKey) { mutableStateOf<String?>(null) }
    var comments by remember(contentKey) { mutableStateOf<List<VideoComment>>(emptyList()) }
    var nextToken by remember(contentKey) { mutableStateOf<String?>(null) }
    var createCommentParams by remember(contentKey) { mutableStateOf<String?>(null) }
    var needsChannelCreation by remember(contentKey) { mutableStateOf(false) }
    var sortTokens by remember(contentKey) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var selectedSortIndex by remember(contentKey) { mutableStateOf(0) }
    var loading by remember(contentKey) { mutableStateOf(true) }
    var loadingMore by remember(contentKey) { mutableStateOf(false) }

    // Per-comment expandable reply thread state.
    var expandedThreads by remember(contentKey) { mutableStateOf<Set<String>>(emptySet()) }
    var threadReplies by remember(contentKey) { mutableStateOf<Map<String, List<VideoComment>>>(emptyMap()) }
    var threadNextToken by remember(contentKey) { mutableStateOf<Map<String, String?>>(emptyMap()) }
    var threadLoading by remember(contentKey) { mutableStateOf<Set<String>>(emptySet()) }

    // Bottom composer state (new comment, reply to [replyTarget], or edit [editingTarget]).
    val copyToClipboard = rememberCopyToClipboard()
    var draftText by remember(contentKey) { mutableStateOf("") }
    var replyTarget by remember(contentKey) { mutableStateOf<VideoComment?>(null) }
    var replyParentId by remember(contentKey) { mutableStateOf<String?>(null) }
    var editingTarget by remember(contentKey) { mutableStateOf<VideoComment?>(null) }
    var pendingDelete by remember(contentKey) { mutableStateOf<VideoComment?>(null) }
    var posting by remember(contentKey) { mutableStateOf(false) }
    var actionStatus by remember(contentKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(actionStatus) {
        if (actionStatus != null) {
            delay(3_000L)
            actionStatus = null
        }
    }

    LaunchedEffect(contentKey, sortOverrideToken) {
        val initialToken = sortOverrideToken ?: continuation
        if (initialToken.isNullOrBlank() && videoId.isNullOrBlank()) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        YtMusicRepository.youtubeVideoComments(initialToken, videoId = videoId).onSuccess { result ->
            comments = result.comments
            nextToken = result.continuation
            needsChannelCreation = result.needsChannelCreation
            if (result.createCommentParams != null) {
                createCommentParams = result.createCommentParams
            } else if (result.needsChannelCreation) {
                createCommentParams = null
            }
            if (result.sortTokens.isNotEmpty() && sortTokens.isEmpty()) {
                sortTokens = result.sortTokens
            }
        }
        loading = false
    }

    fun updateCommentById(targetId: String, transform: (VideoComment) -> VideoComment) {
        comments = comments.map { if (it.id == targetId) transform(it) else it }
        threadReplies = threadReplies.mapValues { (_, list) ->
            list.map { if (it.id == targetId) transform(it) else it }
        }
    }

    val createChannelMessage = "Create a YouTube channel using the YouTube website and continue here"

    fun toggleLike(comment: VideoComment) {
        if (!signedIn) {
            actionStatus = "Sign in to like comments"
            return
        }
        val token = if (comment.isLiked) comment.unlikeActionToken else comment.likeActionToken
        if (token.isNullOrBlank()) {
            actionStatus = if (needsChannelCreation) createChannelMessage else "Like unavailable for this comment"
            return
        }
        val prev = comment
        updateCommentById(comment.id) {
            it.copy(isLiked = !prev.isLiked, isDisliked = if (!prev.isLiked) false else prev.isDisliked)
        }
        scope.launch {
            YtMusicRepository.youtubeCommentAction(token).onFailure { err ->
                updateCommentById(comment.id) { prev }
                actionStatus = "Couldn't update like${err.message?.take(60)?.let { ": $it" }.orEmpty()}"
            }
        }
    }

    fun loadThreadReplies(parent: VideoComment, more: Boolean = false) {
        val token = if (more) threadNextToken[parent.id] else parent.repliesContinuation
        if (token.isNullOrBlank() || parent.id in threadLoading) return
        threadLoading = threadLoading + parent.id
        scope.launch {
            YtMusicRepository.youtubeVideoComments(token).onSuccess { res ->
                val existing = if (more) threadReplies[parent.id].orEmpty() else emptyList()
                threadReplies = threadReplies + (parent.id to (existing + res.comments).distinctBy { it.id })
                threadNextToken = threadNextToken + (parent.id to res.continuation)
            }.onFailure {
                actionStatus = "Couldn't load replies"
            }
            threadLoading = threadLoading - parent.id
        }
    }

    fun toggleReplies(parent: VideoComment) {
        if (parent.id in expandedThreads) {
            expandedThreads = expandedThreads - parent.id
        } else {
            expandedThreads = expandedThreads + parent.id
            if (threadReplies[parent.id].isNullOrEmpty() && parent.repliesContinuation != null) {
                loadThreadReplies(parent, more = false)
            }
        }
    }

    fun startReply(target: VideoComment, parentId: String = target.id, fallbackParams: String? = null) {
        if (!signedIn) {
            actionStatus = "Sign in to reply to comments"
            return
        }
        val effectiveParams = target.replyParams ?: fallbackParams
        if (effectiveParams.isNullOrBlank()) {
            actionStatus = if (needsChannelCreation) createChannelMessage else "Replies are unavailable for this comment"
            return
        }
        editingTarget = null
        replyTarget = if (target.replyParams != null) target else target.copy(replyParams = effectiveParams)
        replyParentId = parentId
        if (target.id != parentId && target.author.isNotBlank()) {
            val handle = "@${target.author.removePrefix("@").trim()} "
            if (draftText.isBlank() || draftText.startsWith("@")) {
                draftText = handle
            }
        }
        try { composerFocus.requestFocus() } catch (_: Throwable) {}
    }

    fun startEdit(target: VideoComment) {
        if (target.editParams.isNullOrBlank()) {
            actionStatus = "Editing is unavailable for this comment"
            return
        }
        replyTarget = null
        replyParentId = null
        editingTarget = target
        draftText = target.text
        try { composerFocus.requestFocus() } catch (_: Throwable) {}
    }

    fun removeCommentById(targetId: String) {
        comments = comments.filterNot { it.id == targetId }
        threadReplies = threadReplies.mapValues { (_, list) -> list.filterNot { it.id == targetId } }
    }

    fun confirmDelete(target: VideoComment) {
        val token = target.deleteActionToken ?: return
        pendingDelete = null
        scope.launch {
            YtMusicRepository.youtubeCommentAction(token).onSuccess {
                removeCommentById(target.id)
                actionStatus = "Comment deleted"
            }.onFailure { err ->
                actionStatus = "Couldn't delete comment${err.message?.take(60)?.let { ": $it" }.orEmpty()}"
            }
        }
    }

    fun submitComposer() {
        val body = draftText.trim()
        if (body.isEmpty() || posting) return
        val editing = editingTarget
        val target = replyTarget
        val parentThreadId = replyParentId ?: target?.id
        posting = true
        scope.launch {
            if (editing != null) {
                val params = editing.editParams
                if (params.isNullOrBlank()) {
                    actionStatus = "Editing is unavailable for this comment"
                    posting = false
                    return@launch
                }
                YtMusicRepository.youtubeUpdateComment(params, body).onSuccess { updated ->
                    updateCommentById(editing.id) { current ->
                        updated?.copy(
                            editParams = updated.editParams ?: current.editParams,
                            deleteActionToken = updated.deleteActionToken ?: current.deleteActionToken,
                            isOwnComment = true,
                        ) ?: current.copy(text = body)
                    }
                    draftText = ""
                    editingTarget = null
                    actionStatus = "Comment updated"
                }.onFailure { err ->
                    actionStatus = "Couldn't update comment${err.message?.take(60)?.let { ": $it" }.orEmpty()}"
                }
            } else if (target != null && parentThreadId != null) {
                val params = target.replyParams
                if (params.isNullOrBlank()) {
                    actionStatus = "Replies are unavailable for this comment"
                    posting = false
                    return@launch
                }
                YtMusicRepository.youtubeCreateCommentReply(params, body).onSuccess { created ->
                    val nestedLevel = if (target.id != parentThreadId) {
                        (target.replyLevel + 1).coerceAtLeast(2)
                    } else {
                        1
                    }
                    val fallback = (created ?: VideoComment(
                        id = "local-reply-${System.currentTimeMillis()}",
                        author = "You",
                        publishedText = "Just now",
                        text = body,
                        isOwnComment = true,
                    )).copy(replyLevel = maxOf(created?.replyLevel ?: 0, nestedLevel))
                    val existing = threadReplies[parentThreadId].orEmpty()
                    val updatedList = if (target.id != parentThreadId) {
                        val insertAfter = existing.indexOfFirst { it.id == target.id }
                        if (insertAfter >= 0) {
                            (existing.subList(0, insertAfter + 1) + fallback + existing.subList(insertAfter + 1, existing.size))
                                .distinctBy { it.id }
                        } else {
                            (existing + fallback).distinctBy { it.id }
                        }
                    } else {
                        (listOf(fallback) + existing).distinctBy { it.id }
                    }
                    threadReplies = threadReplies + (parentThreadId to updatedList)
                    expandedThreads = expandedThreads + parentThreadId
                    draftText = ""
                    replyTarget = null
                    replyParentId = null
                    actionStatus = "Reply posted"
                }.onFailure { err ->
                    actionStatus = "Couldn't post reply${err.message?.take(60)?.let { ": $it" }.orEmpty()}"
                }
            } else {
                val params = createCommentParams
                if (params.isNullOrBlank()) {
                    actionStatus = "Comments are unavailable on this video"
                    posting = false
                    return@launch
                }
                YtMusicRepository.youtubeCreateComment(params, body).onSuccess { created ->
                    val fallback = created ?: VideoComment(
                        id = "local-comment-${System.currentTimeMillis()}",
                        author = "You",
                        publishedText = "Just now",
                        text = body,
                        isOwnComment = true,
                    )
                    comments = (listOf(fallback) + comments).distinctBy { it.id }
                    draftText = ""
                    actionStatus = "Comment posted"
                }.onFailure { err ->
                    actionStatus = "Couldn't post comment${err.message?.take(60)?.let { ": $it" }.orEmpty()}"
                }
            }
            posting = false
        }
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        if (sortTokens.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(
                    count = sortTokens.size,
                    key = { index -> "sort:${sortTokens[index].first}:$index" },
                ) { index ->
                    val (label, token) = sortTokens[index]
                    val selected = index == selectedSortIndex
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                        border = if (selected) null else BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = !loading) {
                                if (index != selectedSortIndex) {
                                    selectedSortIndex = index
                                    expandedThreads = emptySet()
                                    threadReplies = emptyMap()
                                    threadNextToken = emptyMap()
                                    sortOverrideToken = token
                                }
                            },
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        when {
            loading -> {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                        size = 38.dp,
                        color = scheme.primary,
                        delayMillis = 200L,
                    )
                }
            }
            comments.isEmpty() -> {
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No comments available",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(count = comments.size, key = { idx -> "comment:$idx:${comments[idx].id}" }) { idx ->
                        val comment = comments[idx]
                        val isExpanded = comment.id in expandedThreads
                        val replies = threadReplies[comment.id].orEmpty()
                        val loadingReplies = comment.id in threadLoading
                        val moreRepliesToken = threadNextToken[comment.id]

                        Column(Modifier.fillMaxWidth()) {
                            CommentItemRow(
                                comment = comment,
                                isReply = false,
                                onToggleLike = { toggleLike(comment) },
                                onReply = if (comment.replyParams != null) {
                                    { startReply(comment, parentId = comment.id) }
                                } else {
                                    null
                                },
                                onCopy = {
                                    copyToClipboard(comment.text)
                                    actionStatus = "Copied comment"
                                },
                                onEdit = comment.editParams?.let { { startEdit(comment) } },
                                onDelete = comment.deleteActionToken?.let { { pendingDelete = comment } },
                            )

                            val hasReplies = comment.repliesContinuation != null || replies.isNotEmpty() || comment.replyCountText != null
                            if (hasReplies) {
                                val toggleLabel = when {
                                    isExpanded -> "Hide replies"
                                    comment.replyCountText == "1" -> "1 reply"
                                    comment.replyCountText != null -> "${comment.replyCountText} replies"
                                    else -> "View replies"
                                }
                                Row(
                                    modifier = Modifier
                                        .padding(start = 38.dp, top = 4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable(enabled = comment.repliesContinuation != null || replies.isNotEmpty()) {
                                            toggleReplies(comment)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = toggleLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.primary,
                                    )
                                }
                            }

                            if (isExpanded) {
                                val nestedReplies = remember(replies, comment.author) {
                                    buildNestedReplyList(replies, comment.author)
                                }
                                val lineColor = scheme.outlineVariant.copy(alpha = 0.55f)
                                val indentStep = 22.dp
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, top = 6.dp),
                                ) {
                                    // Outer vertical Reddit/YouTube-style thread line; tapping collapses the thread.
                                    Box(
                                        modifier = Modifier.matchParentSize(),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .width(18.dp)
                                                .clickable { toggleReplies(comment) }
                                                .drawBehind {
                                                    val x = size.width / 2f
                                                    drawLine(
                                                        color = lineColor,
                                                        start = Offset(x, 0f),
                                                        end = Offset(x, (size.height - 10.dp.toPx()).coerceAtLeast(0f)),
                                                        strokeWidth = 1.5.dp.toPx(),
                                                        cap = StrokeCap.Round,
                                                    )
                                                },
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 26.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        nestedReplies.forEachIndexed { rIdx, (reply, depth) ->
                                            val nextDepth = nestedReplies.getOrNull(rIdx + 1)?.second ?: -1
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = indentStep * depth)
                                                    .drawBehind {
                                                        val stepPx = indentStep.toPx()
                                                        val strokeW = 1.5.dp.toPx()
                                                        // Draw ancestor vertical guide lines for nested sub-replies.
                                                        for (d in 1..depth) {
                                                            val gx = -(stepPx * (depth - d)) - 13.dp.toPx()
                                                            val lineBottom = if (nextDepth >= d) size.height + 12.dp.toPx() else size.height
                                                            drawLine(
                                                                color = lineColor,
                                                                start = Offset(gx, -12.dp.toPx()),
                                                                end = Offset(gx, if (d == depth) 13.dp.toPx() else lineBottom),
                                                                strokeWidth = strokeW,
                                                                cap = StrokeCap.Round,
                                                            )
                                                        }
                                                        val elbowStartX = if (depth == 0) (-17).dp.toPx() else (-13).dp.toPx()
                                                        val elbowY = 13.dp.toPx()
                                                        val radius = 8.dp.toPx()
                                                        val path = Path().apply {
                                                            moveTo(elbowStartX, elbowY - radius)
                                                            quadraticTo(
                                                                elbowStartX,
                                                                elbowY,
                                                                elbowStartX + radius,
                                                                elbowY,
                                                            )
                                                            lineTo((-4).dp.toPx(), elbowY)
                                                        }
                                                        drawPath(
                                                            path = path,
                                                            color = lineColor,
                                                            style = Stroke(width = strokeW, cap = StrokeCap.Round),
                                                        )
                                                    },
                                            ) {
                                                CommentItemRow(
                                                    comment = reply,
                                                    isReply = true,
                                                    onToggleLike = { toggleLike(reply) },
                                                    onReply = if (reply.replyParams != null || comment.replyParams != null) {
                                                        {
                                                            startReply(
                                                                target = reply,
                                                                parentId = comment.id,
                                                                fallbackParams = comment.replyParams,
                                                            )
                                                        }
                                                    } else {
                                                        null
                                                    },
                                                    onCopy = {
                                                        copyToClipboard(reply.text)
                                                        actionStatus = "Copied reply"
                                                    },
                                                    onEdit = reply.editParams?.let { { startEdit(reply) } },
                                                    onDelete = reply.deleteActionToken?.let { { pendingDelete = reply } },
                                                )
                                            }
                                        }
                                        if (loadingReplies) {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                                contentAlignment = Alignment.CenterStart,
                                            ) {
                                                com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                                                    size = 20.dp,
                                                    color = scheme.primary,
                                                    delayMillis = 200L,
                                                )
                                            }
                                        } else if (moreRepliesToken != null) {
                                            TextButton(
                                                onClick = { loadThreadReplies(comment, more = true) },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = "Show more replies",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = scheme.primary,
                                                )
                                            }
                                        }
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
                                    Text(
                                        text = if (loadingMore) "Loading..." else "Load more comments",
                                        color = scheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = actionStatus != null) {
            actionStatus?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(scheme.primaryContainer.copy(alpha = 0.85f))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        // Floating M3E bottom composer (no opaque rectangular box over frosted sheets).
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(0.5.dp)
                    .background(scheme.outlineVariant.copy(alpha = 0.22f)),
            )
            if (!signedIn) {
                Text(
                    text = "Sign in to add a comment or reply",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else if (needsChannelCreation) {
                Text(
                    text = createChannelMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else if (editingTarget == null && replyTarget == null && createCommentParams == null) {
                Text(
                    text = "Tap Reply on a comment to join the thread",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(top = 10.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    editingTarget?.let {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.45f))
                                .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.20f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Editing comment",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    editingTarget = null
                                    draftText = ""
                                },
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel edit",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    replyTarget?.let { target ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.45f))
                                .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.20f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Replying to ${target.author.ifBlank { "comment" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    replyTarget = null
                                    replyParentId = null
                                },
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel reply",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(24.dp))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.46f))
                                .border(0.75.dp, scheme.outlineVariant.copy(alpha = 0.24f), RoundedCornerShape(24.dp))
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                        ) {
                            if (draftText.isEmpty()) {
                                Text(
                                    text = when {
                                        editingTarget != null -> "Edit comment..."
                                        replyTarget != null -> "Add a reply..."
                                        else -> "Add a comment..."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            BasicTextField(
                                value = draftText,
                                onValueChange = { draftText = it },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                                cursorBrush = SolidColor(scheme.primary),
                                singleLine = false,
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(composerFocus),
                            )
                        }
                        val canPost = draftText.isNotBlank() && !posting
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (canPost) {
                                        scheme.primary
                                    } else {
                                        scheme.surfaceContainerHighest.copy(alpha = 0.46f)
                                    },
                                )
                                .border(
                                    0.75.dp,
                                    if (canPost) scheme.primary else scheme.outlineVariant.copy(alpha = 0.24f),
                                    CircleShape,
                                )
                                .clickable(enabled = canPost, onClick = ::submitComposer),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (posting) {
                                com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                                    size = 20.dp,
                                    color = scheme.primary,
                                    delayMillis = 200L,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = if (editingTarget != null) "Save" else "Post",
                                    tint = if (canPost) scheme.onPrimary else scheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete comment?") },
            text = { Text("This will permanently remove your comment from YouTube.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete(target) }) {
                    Text("Delete", color = scheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

private val LEADING_MENTION_REGEX = Regex("^@([\\w.-]+)")

/**
 * Arranges replies inside a comment thread into a Reddit/YouTube-style nested tree
 * (depth `0..3`, where `0` is a direct reply to the top-level comment).
 * Uses YouTube's server `replyLevel` whenever present (`>= 2`); otherwise nests
 * flat replies by matching leading `@handle` mentions to earlier replies in the thread.
 */
private fun buildNestedReplyList(
    replies: List<VideoComment>,
    topAuthor: String,
): List<Pair<VideoComment, Int>> {
    if (replies.isEmpty()) return emptyList()
    if (replies.any { it.replyLevel >= 2 }) {
        return replies.map { it to (it.replyLevel - 1).coerceIn(0, 3) }
    }
    val topHandle = topAuthor.removePrefix("@").trim().lowercase()
    val handleToIndex = LinkedHashMap<String, Int>()
    val children = HashMap<Int, MutableList<Int>>()
    val roots = mutableListOf<Int>()

    replies.forEachIndexed { idx, reply ->
        val mention = LEADING_MENTION_REGEX.find(reply.text.trimStart())
            ?.groupValues?.getOrNull(1)?.lowercase()
        val parentIdx = if (mention != null && mention != topHandle) {
            handleToIndex[mention]
        } else {
            null
        }
        if (parentIdx != null) {
            children.getOrPut(parentIdx) { mutableListOf() }.add(idx)
        } else {
            roots.add(idx)
        }
        val authorHandle = reply.author.removePrefix("@").trim().lowercase()
        if (authorHandle.isNotEmpty()) {
            handleToIndex[authorHandle] = idx
        }
    }

    val result = ArrayList<Pair<VideoComment, Int>>(replies.size)
    fun visit(index: Int, depth: Int) {
        result.add(replies[index] to depth.coerceAtMost(3))
        children[index]?.forEach { childIdx -> visit(childIdx, depth + 1) }
    }
    roots.forEach { visit(it, 0) }
    return result
}

@Composable
private fun CommentItemRow(
    comment: VideoComment,
    isReply: Boolean,
    onToggleLike: () -> Unit,
    onReply: (() -> Unit)?,
    onCopy: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val avatarSize = if (isReply) 26.dp else 34.dp
    var likePopVisible by remember(comment.id) { mutableStateOf(false) }
    var menuExpanded by remember(comment.id) { mutableStateOf(false) }
    val latestIsLiked by rememberUpdatedState(comment.isLiked)
    val latestOnToggleLike by rememberUpdatedState(onToggleLike)
    LaunchedEffect(likePopVisible) {
        if (likePopVisible) {
            delay(550L)
            likePopVisible = false
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(comment.id) {
                detectTapGestures(
                    onDoubleTap = {
                        if (!latestIsLiked) latestOnToggleLike()
                        likePopVisible = true
                    },
                    onLongPress = {
                        menuExpanded = true
                    },
                )
            },
    ) {
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(16.dp),
        ) {
            DropdownMenuItem(
                text = { Text("Copy") },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onCopy()
                },
            )
            DropdownMenuItem(
                text = { Text(if (comment.isLiked) "Unlike" else "Like") },
                leadingIcon = {
                    Icon(
                        if (comment.isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                        contentDescription = null,
                    )
                },
                onClick = {
                    menuExpanded = false
                    onToggleLike()
                },
            )
            if (onReply != null) {
                DropdownMenuItem(
                    text = { Text("Reply") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Comment, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onReply()
                    },
                )
            }
            if (onEdit != null) {
                DropdownMenuItem(
                    text = { Text("Edit") },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onEdit()
                    },
                )
            }
            if (onDelete != null) {
                DropdownMenuItem(
                    text = { Text("Delete", color = scheme.error) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = scheme.error) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    },
                )
            }
        }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        if (!comment.authorAvatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = comment.authorAvatarUrl,
                contentDescription = comment.author,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = comment.author.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    style = if (isReply) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = scheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (comment.isPinned) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = "Pinned",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (comment.author.isNotBlank()) {
                    if (comment.isCreator) {
                        Text(
                            text = comment.author,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onPrimaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(scheme.primaryContainer)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    } else {
                        Text(
                            text = comment.author,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (comment.publishedText.isNotBlank()) {
                    Text(
                        text = comment.publishedText,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onToggleLike)
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (comment.isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                        contentDescription = "Like comment",
                        tint = if (comment.isLiked) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    val shownLikes = if (comment.isLiked) {
                        comment.likedCountText ?: comment.likeCountText
                    } else {
                        comment.likeCountText
                    }
                    if (!shownLikes.isNullOrBlank()) {
                        Text(
                            text = shownLikes,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (comment.isLiked) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                }
                if (comment.isHearted) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Creator hearted",
                        tint = Color(0xFFFF4057),
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (onReply != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onReply)
                            .padding(vertical = 2.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Comment,
                            contentDescription = "Reply",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Reply",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = likePopVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.Center),
    ) {
        Icon(
            imageVector = Icons.Rounded.ThumbUp,
            contentDescription = null,
            tint = scheme.primary.copy(alpha = 0.85f),
            modifier = Modifier.size(34.dp),
        )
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
private val TIMESTAMP_REGEX = Regex("""(?<![\w:/])(?:(\d{1,2}):)?([0-5]?\d):([0-5]\d)(?![\w:/])""")
private val WATCH_VIDEO_ID_REGEX = Regex("""[?&]v=([A-Za-z0-9_-]{11})(?:&|$)""")
private val WATCH_TIME_REGEX = Regex("""[?&]t=(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s?)?(?:&|$)""")

internal fun parseTimestampMs(raw: String): Long? {
    val match = TIMESTAMP_REGEX.matchEntire(raw.trim()) ?: return null
    val hours = match.groupValues[1].toLongOrNull() ?: 0L
    val minutes = match.groupValues[2].toLongOrNull() ?: return null
    val seconds = match.groupValues[3].toLongOrNull() ?: return null
    if (hours > 24L || minutes > 59L || seconds > 59L) return null
    return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
}

private fun parseWatchTimestampMs(url: String, currentVideoId: String?): Long? {
    if (currentVideoId.isNullOrBlank()) return null
    val linkedVideoId = WATCH_VIDEO_ID_REGEX.find(url)?.groupValues?.getOrNull(1) ?: return null
    if (linkedVideoId != currentVideoId) return null
    val tMatch = WATCH_TIME_REGEX.find(url) ?: return null
    val h = tMatch.groupValues[1].toLongOrNull() ?: 0L
    val m = tMatch.groupValues[2].toLongOrNull() ?: 0L
    val s = tMatch.groupValues[3].toLongOrNull() ?: 0L
    if (h == 0L && m == 0L && s == 0L && !url.contains("t=0")) return null
    return ((h * 3600L) + (m * 60L) + s) * 1000L
}

/**
 * Renders description text with tappable hyperlinks (both explicit Innertube command runs
 * and plain URLs) plus clickable chapter/timestamp links (`MM:SS` / `H:MM:SS` and
 * same-video `?t=` links) that seek the active video player directly.
 */
@Composable
fun LinkedDescriptionText(
    text: String,
    links: List<DescriptionLink> = emptyList(),
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    videoId: String? = null,
    onTimestampClick: ((Long) -> Unit)? = null,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated: AnnotatedString = remember(text, links, linkColor, videoId, onTimestampClick != null) {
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
                    val chapterMs = if (onTimestampClick != null) {
                        parseWatchTimestampMs(normalizedUrl, videoId)
                            ?: parseTimestampMs(text.substring(start, end))
                    } else {
                        null
                    }
                    if (chapterMs != null && onTimestampClick != null) {
                        addLink(
                            LinkAnnotation.Clickable(
                                tag = "chapter:$chapterMs",
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                ),
                                linkInteractionListener = { onTimestampClick(chapterMs) },
                            ),
                            start = start,
                            end = end,
                        )
                    } else {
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
                    }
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
                added += start until end
            }
            if (onTimestampClick != null) {
                for (match in TIMESTAMP_REGEX.findAll(text)) {
                    val start = match.range.first
                    val end = match.range.last + 1
                    val overlaps = added.any { existing -> start < existing.last + 1 && end > existing.first }
                    if (overlaps) continue
                    val targetMs = parseTimestampMs(match.value) ?: continue
                    addLink(
                        LinkAnnotation.Clickable(
                            tag = "ts:$targetMs",
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    fontWeight = FontWeight.Medium,
                                ),
                            ),
                            linkInteractionListener = { onTimestampClick(targetMs) },
                        ),
                        start = start,
                        end = end,
                    )
                    added += start until end
                }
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
