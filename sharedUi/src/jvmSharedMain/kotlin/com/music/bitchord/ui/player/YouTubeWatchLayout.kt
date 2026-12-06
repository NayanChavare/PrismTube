package com.music.bitchord.ui.player

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.ui.components.VideoDurationBadge
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.VideoComment
import com.music.bitchord.data.model.VideoWatchInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    activeCaptionText: String? = null,
    captionsAvailable: Boolean = false,
    captionsActive: Boolean = false,
    onOpenCaptions: () -> Unit = {},
    audioTracksAvailable: Boolean = false,
    currentAudioLabel: String? = null,
    audioOverrideActive: Boolean = false,
    onOpenAudioTrack: () -> Unit = {},
    isLive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var watchInfo by remember(song.videoId) {
        mutableStateOf(YtMusicRepository.cachedWatchInfo(song.videoId))
    }
    var refreshingUpNext by remember(song.videoId) { mutableStateOf(false) }
    var descriptionExpanded by remember(song.videoId) { mutableStateOf(false) }
    var commentsOpen by remember(song.videoId) { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var holding2x by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<VideoSeekFeedback?>(null) }
    val latestOnHoldSpeed2x by rememberUpdatedState(onHoldSpeed2x)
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
    val collapseT = (1f - expandFraction).coerceIn(0f, 1f)
    val bgAlpha = ((expandFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)
    val detailsAlpha = ((expandFraction - 0.48f) / 0.45f).coerceIn(0f, 1f)
    val heroFadeAlpha = (expandFraction / 0.14f).coerceIn(0f, 1f)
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

    val upNext = remember(watchInfo, fallbackQueue, song.videoId) {
        val related = watchInfo?.relatedVideos.orEmpty()
        if (related.isNotEmpty()) related else fallbackQueue.filterNot { it.videoId == song.videoId }
    }

    val videoPlayerSurface: @Composable (Modifier) -> Unit = { videoModifier ->
        val velocityTracker = remember { VelocityTracker() }
        var videoRootOrigin by remember { mutableStateOf(Offset.Zero) }
        var heroBounds by remember { mutableStateOf(Rect.Zero) }
        var lastRootY by remember { mutableFloatStateOf(0f) }
        val heroCornerDp = lerpDp(if (twoColumnLayout) 12.dp else 0.dp, 8.dp, collapseT)
        Box(
            modifier = videoModifier
                .zIndex(10f)
                .aspectRatio(playerContainerAspect)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val origin = coords.positionInRoot()
                        videoRootOrigin = origin
                        heroBounds = Rect(origin, coords.size.toSize())
                    }
                }
                .pointerInput(onDragDown, onDragEnd) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            velocityTracker.resetTracking()
                            lastRootY = videoRootOrigin.y + startOffset.y
                        },
                        onVerticalDrag = { change, _ ->
                            val rootPos = videoRootOrigin + change.position
                            val deltaY = rootPos.y - lastRootY
                            lastRootY = rootPos.y
                            velocityTracker.addPosition(change.uptimeMillis, rootPos)
                            if (deltaY != 0f) onDragDown(deltaY)
                        },
                        onDragEnd = {
                            val vy = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
                            onDragEnd(vy)
                        },
                        onDragCancel = { onDragEnd(0f) },
                    )
                }
                .videoPlayerGestures(
                    enabled = expandFraction > 0.7f,
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTapSeek = { forward ->
                        if (!isLive) {
                            onSeekBy(if (forward) 10_000L else -10_000L)
                            seekFeedback = VideoSeekFeedback(
                                id = (seekFeedback?.id ?: 0) + 1,
                                forward = forward,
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
                        if (collapseT > 0.001f && heroBounds.width > 0f && heroBounds.height > 0f) {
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
                    .background(Color.Black),
            ) {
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
            VideoCaptionOverlay(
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

    val channelName = watchInfo?.channelName?.ifBlank { null } ?: song.artist.ifBlank { "YouTube Channel" }
    val channelId = watchInfo?.channelId ?: song.artistId
    val renderMetaItems: LazyListScope.() -> Unit = {
        item(key = "watch-header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { descriptionExpanded = !descriptionExpanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = if (descriptionExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f),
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
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }
                if (descriptionExpanded && !watchInfo?.description.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = watchInfo?.description.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.82f),
                    )
                }
            }
        }

        item(key = "watch-channel") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenChannel(channelId, channelName) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val avatar = remember(song.videoId, song.channelAvatarUrl, channelId, watchInfo?.channelAvatarUrl) {
                    watchInfo?.channelAvatarUrl?.takeIf { it.isNotBlank() }
                        ?: song.channelAvatarUrl?.takeIf { it.isNotBlank() }
                        ?: YtMusicRepository.cachedChannelAvatar(channelId)
                }
                if (!avatar.isNullOrBlank()) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = channelName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.1f)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = channelName.first().uppercaseChar().toString(),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = channelName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    watchInfo?.subscriberCountText?.let { subs ->
                        Text(
                            text = subs,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.6f),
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
                    WatchActionChip(
                        icon = if (likeStatus == LikeStatus.LIKE) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                        label = watchInfo?.likeCountText ?: "Like",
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
        Row(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF0B0B0D).copy(alpha = bgAlpha))
                .nestedScroll(watchPullNestedScroll)
                .statusBarsPadding()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.66f)
                    .fillMaxHeight()
                    .zIndex(10f),
            ) {
                videoPlayerSurface(Modifier.fillMaxWidth())
                if (commentsOpen) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF141418))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .graphicsLayer { alpha = detailsAlpha },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = listOfNotNull("Comments", watchInfo?.commentCountText).joinToString(" • "),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { commentsOpen = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close comments", tint = Color.White)
                        }
                    }
                    VideoCommentsContent(
                        continuation = watchInfo?.commentsContinuation,
                        videoId = song.videoId,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = bottomInset)
                            .graphicsLayer { alpha = detailsAlpha },
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .graphicsLayer { alpha = detailsAlpha },
                        contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
                    ) {
                        renderMetaItems()
                        item(key = "watch-tablet-comments-teaser") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.08f),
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
                                        tint = Color.White,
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
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(0.34f)
                    .fillMaxHeight()
                    .graphicsLayer { alpha = detailsAlpha },
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
                ) {
                    if (upNext.isNotEmpty()) {
                        item(key = "watch-upnext-tablet") {
                            UpNextHeader(
                                horizontalPadding = 8.dp,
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
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0D).copy(alpha = bgAlpha))
            .nestedScroll(watchPullNestedScroll)
            .statusBarsPadding(),
    ) {
        videoPlayerSurface(Modifier.fillMaxWidth())

        if (commentsOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141418))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .graphicsLayer { alpha = detailsAlpha },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = listOfNotNull("Comments", watchInfo?.commentCountText).joinToString(" • "),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { commentsOpen = false }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close comments", tint = Color.White)
                }
            }
            VideoCommentsContent(
                continuation = watchInfo?.commentsContinuation,
                videoId = song.videoId,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = bottomInset)
                    .graphicsLayer { alpha = detailsAlpha },
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer { alpha = detailsAlpha },
            contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
        ) {
            renderMetaItems()

            item(key = "watch-comments-teaser") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White.copy(alpha = 0.08f),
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
                            tint = Color.White,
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
                            color = Color.White,
                        )
                    }
                }
            }

            if (upNext.isNotEmpty()) {
                item(key = "watch-upnext-header") {
                    UpNextHeader(
                        horizontalPadding = 16.dp,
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
        color = if (highlighted) Color.White else Color.White.copy(alpha = 0.11f),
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
                tint = if (highlighted) Color.Black else Color.White,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = if (highlighted) Color.Black else Color.White,
            )
        }
    }
}

@Composable
private fun UpNextHeader(
    horizontalPadding: Dp,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = (horizontalPadding - 8.dp).coerceAtLeast(4.dp), top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Up next",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onRefresh,
            enabled = !refreshing,
            modifier = Modifier.size(36.dp),
        ) {
            if (refreshing) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh recommendations",
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp),
                )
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
        var useFallbackThumb by remember(video.videoId, video.thumbnailUrl) { mutableStateOf(false) }
        val thumbModel = if (useFallbackThumb) {
            "https://i.ytimg.com/vi/${video.videoId}/hqdefault.jpg"
        } else {
            video.thumbnailUrl ?: "https://i.ytimg.com/vi/${video.videoId}/hq720.jpg"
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
                    if (!useFallbackThumb && thumbModel != "https://i.ytimg.com/vi/${video.videoId}/hqdefault.jpg") {
                        useFallbackThumb = true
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
            val cachedAvatar = remember(video.videoId, video.channelAvatarUrl, video.artistId) {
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
                    modifier = avatarModifier.background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = channelLabel.first().uppercaseChar().toString(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (video.artist.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = video.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f),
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
