package com.music.bitchord.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.runtime.saveable.rememberSaveable
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.VideoCaptionCue
import com.music.bitchord.data.model.VideoCaptionTrack
import com.music.bitchord.ui.player.VideoCaptionOverlay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.ShortVideo
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.lightweightLiquidGlass
import com.music.bitchord.ui.player.ShortsPlayerEngine
import com.music.bitchord.ui.player.ShortsVideoSurface
import com.music.bitchord.ui.player.VideoCommentsContent

/**
 * Full-bleed vertical-swipe YouTube Shorts player with Liquid Glass right-hand
 * actions (Like, Comments, Share, Save — without Remix) and comments sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortsScreen(
    state: UiState<List<ShortVideo>>,
    onActiveShortChanged: (ShortVideo) -> Unit,
    onToggleLike: (ShortVideo) -> Unit,
    onShare: (ShortVideo) -> Unit,
    onSave: (ShortVideo) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    initialPage: Int = 0,
    feedVersion: Int = 0,
    onLoadMore: (() -> Unit)? = null,
    onPageChanged: ((Int, ShortVideo) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isPlaying by ShortsPlayerEngine.isPlaying.collectAsStateWithLifecycle()
    val userPaused by ShortsPlayerEngine.userPaused.collectAsStateWithLifecycle()
    val renderedVideoId by ShortsPlayerEngine.renderedVideoId.collectAsStateWithLifecycle()
    val errorVideoId by ShortsPlayerEngine.errorVideoId.collectAsStateWithLifecycle()
    val errorMessage by ShortsPlayerEngine.errorMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var commentsShort by remember { mutableStateOf<ShortVideo?>(null) }
    var captionsShort by remember { mutableStateOf<ShortVideo?>(null) }
    var preferredCaptionLang by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(preferredCaptionLang) {
        ShortsPlayerEngine.setCaptionsTickerActive(preferredCaptionLang != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { ShortsPlayerEngine.setCaptionsTickerActive(false) }
    }

    when (state) {
        is UiState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Color.White)
            }
        }
        is UiState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                MessageState(
                    message = state.message,
                    actionLabel = "Retry",
                    onAction = onRetry,
                )
            }
        }
        is UiState.Success -> {
            val shorts = state.data
            if (shorts.isEmpty()) {
                Box(
                    modifier = modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    MessageState(
                        message = "No Shorts available right now",
                        actionLabel = "Refresh",
                        onAction = onRetry,
                    )
                }
                return
            }

            val clampedInitial = initialPage.coerceIn(0, (shorts.size - 1).coerceAtLeast(0))
            val pagerState = androidx.compose.runtime.key(feedVersion) {
                rememberPagerState(initialPage = clampedInitial, pageCount = { shorts.size })
            }
            val latestOnActive by rememberUpdatedState(onActiveShortChanged)
            val latestLoadMore by rememberUpdatedState(onLoadMore)
            val latestOnPageChanged by rememberUpdatedState(onPageChanged)

            LaunchedEffect(pagerState.currentPage, shorts.size, feedVersion) {
                val idx = pagerState.currentPage
                shorts.getOrNull(idx)?.let { current ->
                    latestOnPageChanged?.invoke(idx, current)
                    latestOnActive(current)
                }
                ShortsPlayerEngine.preload(
                    listOfNotNull(
                        shorts.getOrNull(idx + 1)?.videoId,
                        shorts.getOrNull(idx + 2)?.videoId,
                        shorts.getOrNull(idx + 3)?.videoId,
                    ),
                )
                if (idx >= shorts.lastIndex - 3) {
                    latestLoadMore?.invoke()
                }
            }

            VerticalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                key = { index -> "${feedVersion}:${shorts[index].videoId}#$index" },
                modifier = modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) { page ->
                val short = shorts[page]
                val isActive = page == pagerState.currentPage
                var captionTracks by remember(short.videoId) {
                    mutableStateOf<List<VideoCaptionTrack>>(emptyList())
                }
                var selectedCaption by remember(short.videoId) {
                    mutableStateOf<VideoCaptionTrack?>(null)
                }
                var captionCues by remember(selectedCaption?.baseUrl) {
                    mutableStateOf<List<VideoCaptionCue>>(emptyList())
                }
                LaunchedEffect(short.videoId, isActive) {
                    if (!isActive) return@LaunchedEffect
                    val tracks = YtMusicRepository.youtubeCaptions(short.videoId).getOrNull().orEmpty()
                    captionTracks = tracks
                    val lang = preferredCaptionLang
                    selectedCaption = if (lang != null) {
                        tracks.firstOrNull { it.languageCode.equals(lang, ignoreCase = true) }
                            ?: tracks.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                            ?: tracks.firstOrNull()
                    } else null
                }
                LaunchedEffect(selectedCaption?.baseUrl) {
                    val track = selectedCaption
                    captionCues = if (track == null) {
                        emptyList()
                    } else {
                        YtMusicRepository.youtubeCaptionCues(track.baseUrl).getOrNull().orEmpty()
                    }
                }
                ShortVideoPage(
                    short = short,
                    isActive = isActive,
                    isPlaying = isPlaying,
                    userPaused = userPaused,
                    videoRendered = renderedVideoId == short.videoId,
                    playbackError = if (isActive && errorVideoId == short.videoId) errorMessage else null,
                    onRetryPlayback = { ShortsPlayerEngine.retry(context, short.videoId) },
                    bottomInset = contentPadding.calculateBottomPadding(),
                    captionCues = captionCues,
                    captionsActive = selectedCaption != null,
                    onOpenCaptions = { captionsShort = short },
                    onTogglePlayPause = ShortsPlayerEngine::togglePlayPause,
                    onToggleLike = { onToggleLike(short) },
                    onOpenComments = { commentsShort = short },
                    onShare = { onShare(short) },
                    onSave = { onSave(short) },
                )
            }
        }
    }

    commentsShort?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { commentsShort = null },
            sheetState = sheetState,
            containerColor = Color(0xFF141418),
            contentColor = Color.White,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp)
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Comments",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { commentsShort = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
                VideoCommentsContent(
                    continuation = target.commentsContinuation,
                    videoId = target.videoId,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    }

    captionsShort?.let { target ->
        var sheetTracks by remember(target.videoId) { mutableStateOf<List<VideoCaptionTrack>>(emptyList()) }
        var loadingTracks by remember(target.videoId) { mutableStateOf(true) }
        LaunchedEffect(target.videoId) {
            loadingTracks = true
            sheetTracks = YtMusicRepository.youtubeCaptions(target.videoId).getOrNull().orEmpty()
            loadingTracks = false
        }
        val selectedTrack = preferredCaptionLang?.let { lang ->
            sheetTracks.firstOrNull { it.languageCode.equals(lang, ignoreCase = true) }
                ?: sheetTracks.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                ?: sheetTracks.firstOrNull()
        }
        val captionSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { captionsShort = null },
            sheetState = captionSheetState,
            containerColor = Color(0xFF141418),
            contentColor = Color.White,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Captions",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { captionsShort = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ShortCaptionOptionRow(
                        label = "Off",
                        badge = null,
                        selected = selectedTrack == null,
                        onClick = {
                            preferredCaptionLang = null
                            captionsShort = null
                        },
                    )
                    if (loadingTracks) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Checking captions...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.7f),
                            )
                        }
                    } else if (sheetTracks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = "No captions available for this Short",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.65f),
                            )
                        }
                    } else {
                        sheetTracks.forEach { track ->
                            ShortCaptionOptionRow(
                                label = track.label,
                                badge = if (track.isAutoGenerated) "Auto" else track.languageCode.uppercase(),
                                selected = selectedTrack?.baseUrl == track.baseUrl,
                                onClick = {
                                    preferredCaptionLang = track.languageCode
                                    captionsShort = null
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortCaptionOptionRow(
    label: String,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (selected) 0.14f else 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.padding(horizontal = 10.dp),
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ShortVideoPage(
    short: ShortVideo,
    isActive: Boolean,
    isPlaying: Boolean,
    userPaused: Boolean,
    videoRendered: Boolean,
    playbackError: String?,
    onRetryPlayback: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp,
    captionCues: List<VideoCaptionCue>,
    captionsActive: Boolean,
    onOpenCaptions: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenComments: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
) {
    val likeOverrides by LikeState.overrides.collectAsStateWithLifecycle()
    val baseLiked = short.likeStatus == LikeStatus.LIKE
    val isLiked = (likeOverrides[short.videoId] ?: short.likeStatus) == LikeStatus.LIKE
    val likeLabel = remember(short.likeCountText, short.likedCountText, baseLiked, isLiked) {
        adjustedShortLikeLabel(
            baseCountText = short.likeCountText,
            likedCountText = short.likedCountText,
            baseLiked = baseLiked,
            isLiked = isLiked,
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val isTablet = maxWidth >= 600.dp
        val frameShape = if (isTablet) RoundedCornerShape(22.dp) else RoundedCornerShape(0.dp)
        val stageModifier = if (isTablet) {
            Modifier
                .padding(vertical = 16.dp)
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .clip(frameShape)
        } else {
            Modifier.fillMaxSize()
        }

        Box(
            modifier = stageModifier
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTogglePlayPause,
                ),
        ) {
            AsyncImage(
                model = short.thumbnailUrl,
                contentDescription = short.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            if (isActive) {
                ShortsVideoSurface(
                    videoId = short.videoId,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!videoRendered) {
                    if (playbackError != null) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = playbackError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.Black,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                                    .clickable(onClick = onRetryPlayback)
                                    .padding(horizontal = 18.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }

        // Subtle readability scrim at top & bottom edges over the vertical video.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.35f),
                        0.22f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.65f),
                    ),
                ),
        )

        AnimatedVisibility(
            visible = isActive && userPaused && !isPlaying,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp),
                )
            }
        }

        if (isActive && captionsActive && captionCues.isNotEmpty()) {
            val positionMs by ShortsPlayerEngine.positionMs.collectAsStateWithLifecycle()
            val activeCaptionText = captionCues.lastOrNull {
                positionMs >= it.startMs && positionMs <= it.endMs
            }?.text
            VideoCaptionOverlay(
                text = activeCaptionText,
                fullscreen = false,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 76.dp, bottom = bottomInset + 22.dp),
            )
        }

        // Right-hand Liquid Glass action stack (Like, Comments, Captions, Share, Save — no Remix).
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = bottomInset + 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ShortGlassAction(
                icon = if (isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                label = likeLabel,
                highlighted = isLiked,
                accentColor = Color(0xFFFF3B5C),
                onClick = onToggleLike,
            )
            ShortGlassAction(
                icon = Icons.AutoMirrored.Rounded.Comment,
                label = "Comments",
                highlighted = false,
                onClick = onOpenComments,
            )
            ShortGlassAction(
                icon = if (captionsActive) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                label = "Captions",
                highlighted = captionsActive,
                onClick = onOpenCaptions,
            )
            ShortGlassAction(
                icon = Icons.Rounded.Share,
                label = "Share",
                highlighted = false,
                onClick = onShare,
            )
            ShortGlassAction(
                icon = Icons.Rounded.BookmarkAdd,
                label = "Save",
                highlighted = false,
                onClick = onSave,
            )
        }
        }
    }
}

@Composable
private fun ShortGlassAction(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                // Lightweight Liquid Glass rim + translucent fill: ShortsScreen sits inside
                // MainActivity's appBackdrop LayerBackdrop, so calling drawBackdrop/liquidGlass
                // recursively inside ShortsScreen triggers an HWUI RenderNode infinite loop.
                .lightweightLiquidGlass(
                    shape = CircleShape,
                    fallbackColor = if (highlighted) accentColor.copy(alpha = 0.24f) else Color(0x88141418),
                )
                .then(
                    if (highlighted) {
                        Modifier
                            .background(accentColor.copy(alpha = 0.22f), CircleShape)
                            .border(BorderStroke(1.2.dp, accentColor.copy(alpha = 0.72f)), CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) accentColor else Color.White,
                modifier = Modifier.size(23.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (highlighted) accentColor else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun adjustedShortLikeLabel(
    baseCountText: String?,
    likedCountText: String?,
    baseLiked: Boolean,
    isLiked: Boolean,
): String {
    val cleanBase = baseCountText?.trim()?.takeIf { it.isNotEmpty() }
    val cleanLiked = likedCountText?.trim()?.takeIf { it.isNotEmpty() }
    if (isLiked == baseLiked) return cleanBase ?: if (isLiked) "1" else "Like"
    if (isLiked && !baseLiked) {
        if (cleanLiked != null && cleanLiked != cleanBase && !cleanLiked.equals("Like", ignoreCase = true)) {
            return cleanLiked
        }
        if (cleanBase == null || cleanBase.equals("Like", ignoreCase = true)) return "1"
        val parsed = cleanBase.replace(",", "").toLongOrNull()
        if (parsed != null) {
            val next = parsed + 1L
            return if (cleanBase.contains(',')) java.text.NumberFormat.getIntegerInstance().format(next) else next.toString()
        }
        return cleanBase
    }
    // Unliked a Short that was originally fetched as liked.
    if (cleanBase != null) {
        val parsed = cleanBase.replace(",", "").toLongOrNull()
        if (parsed != null) {
            val prev = (parsed - 1L).coerceAtLeast(0L)
            return if (prev == 0L) "Like" else if (cleanBase.contains(',')) {
                java.text.NumberFormat.getIntegerInstance().format(prev)
            } else {
                prev.toString()
            }
        }
    }
    return cleanBase ?: "Like"
}
