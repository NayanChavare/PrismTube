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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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
import androidx.compose.runtime.CompositionLocalProvider
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.LocalAppBackdrop
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.lightweightLiquidGlass
import com.music.bitchord.ui.components.liquidGlass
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
                    ),
                )
                if (idx >= (shorts.lastIndex - 2).coerceAtLeast(1) || (shorts.size <= 2 && idx == shorts.lastIndex)) {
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
                val rawShort = shorts[page]
                val isActive = page == pagerState.currentPage
                var detailOverride by remember(rawShort.videoId) { mutableStateOf<ShortVideo?>(null) }
                val short = detailOverride ?: rawShort
                LaunchedEffect(rawShort.videoId, isActive) {
                    if (!isActive || detailOverride != null) return@LaunchedEffect
                    if (rawShort.likeCountText == null && rawShort.description == null) {
                        YtMusicRepository.youtubeShortDetails(rawShort).getOrNull()?.let { enriched ->
                            detailOverride = enriched
                        }
                    }
                }
                var captionTracks by remember(short.videoId) {
                    mutableStateOf<List<VideoCaptionTrack>>(emptyList())
                }
                var selectedCaption by remember(short.videoId) {
                    mutableStateOf<VideoCaptionTrack?>(null)
                }
                var captionCues by remember(selectedCaption?.baseUrl) {
                    mutableStateOf<List<VideoCaptionCue>>(emptyList())
                }
                LaunchedEffect(short.videoId, isActive, preferredCaptionLang) {
                    val lang = preferredCaptionLang
                    if (!isActive || lang == null) {
                        selectedCaption = null
                        return@LaunchedEffect
                    }
                    val tracks = YtMusicRepository.youtubeCaptions(short.videoId).getOrNull().orEmpty()
                    captionTracks = tracks
                    selectedCaption = tracks.firstOrNull { it.languageCode.equals(lang, ignoreCase = true) }
                        ?: tracks.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                        ?: tracks.firstOrNull()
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
        val colorScheme = MaterialTheme.colorScheme
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { commentsShort = null },
            sheetState = sheetState,
            containerColor = colorScheme.surfaceContainerLow,
            contentColor = colorScheme.onSurface,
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
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { commentsShort = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colorScheme.onSurfaceVariant)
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
        val colorScheme = MaterialTheme.colorScheme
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
            containerColor = colorScheme.surfaceContainerLow,
            contentColor = colorScheme.onSurface,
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
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { captionsShort = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colorScheme.onSurfaceVariant)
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
                                color = colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Checking captions...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (sheetTracks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colorScheme.surfaceContainerHighest)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = "No captions available for this Short",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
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
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colorScheme.onPrimaryContainer.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = colorScheme.onPrimaryContainer,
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
        com.music.bitchord.data.model.LikeCountFormatter.adjustedLabel(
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

        val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
        val useLiveBlur = isActive && !reduceDynamicBlur && isGlassSupported()
        val shortsBackdrop = rememberLayerBackdrop()

        Box(
            modifier = stageModifier
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTogglePlayPause,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (useLiveBlur) Modifier.layerBackdrop(shortsBackdrop) else Modifier),
            ) {
            if (isActive) {
                ShortsVideoSurface(
                    videoId = short.videoId,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            AnimatedVisibility(
                visible = !isActive || !videoRendered,
                enter = androidx.compose.animation.EnterTransition.None,
                exit = fadeOut(androidx.compose.animation.core.tween(120)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = short.thumbnailUrl,
                        contentDescription = short.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isActive) {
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
        }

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

        // Right-hand frosted glass action stack (Like, Comments, Captions, Share, Save — no Remix).
        // Samples the sibling video/scrim `shortsBackdrop` directly so it never triggers a
        // recursive LayerBackdrop loop against MainActivity's outer `appBackdrop`.
        CompositionLocalProvider(LocalAppBackdrop provides shortsBackdrop) {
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
                    useLiveBlur = useLiveBlur,
                    accentColor = Color(0xFFFF3B5C),
                    onClick = onToggleLike,
                )
                ShortGlassAction(
                    icon = Icons.AutoMirrored.Rounded.Comment,
                    label = "Comments",
                    highlighted = false,
                    useLiveBlur = useLiveBlur,
                    onClick = onOpenComments,
                )
                ShortGlassAction(
                    icon = if (captionsActive) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                    label = "Captions",
                    highlighted = captionsActive,
                    useLiveBlur = useLiveBlur,
                    onClick = onOpenCaptions,
                )
                ShortGlassAction(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    highlighted = false,
                    useLiveBlur = useLiveBlur,
                    onClick = onShare,
                )
                ShortGlassAction(
                    icon = Icons.Rounded.BookmarkAdd,
                    label = "Save",
                    highlighted = false,
                    useLiveBlur = useLiveBlur,
                    onClick = onSave,
                )
            }
        }
        }
    }
}

@Composable
private fun ShortGlassAction(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    useLiveBlur: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    // Leave surfaceTint null when unhighlighted so liquidGlass applies the active
    // Material 3 Expressive wallpaper tint (or neutral glass in AMOLED).
    val surfaceTint = if (highlighted) accentColor.copy(alpha = 0.36f) else null
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            // Do not clip the outer Column: DefaultGlassShadow extends 24dp beyond the
            // circular button, and clipping the Column turns that soft shadow into a square box.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .then(
                    if (useLiveBlur) {
                        Modifier.liquidGlass(
                            shape = CircleShape,
                            surfaceTint = surfaceTint,
                        )
                    } else {
                        Modifier.lightweightLiquidGlass(
                            shape = CircleShape,
                            fallbackColor = if (highlighted) accentColor.copy(alpha = 0.24f) else Color(0x88141418),
                        )
                    },
                )
                .then(
                    if (highlighted) {
                        Modifier.border(BorderStroke(1.2.dp, accentColor.copy(alpha = 0.72f)), CircleShape)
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
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.65f),
                    offset = Offset(0f, 1.5f),
                    blurRadius = 4f,
                ),
            ),
            color = if (highlighted) accentColor else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
