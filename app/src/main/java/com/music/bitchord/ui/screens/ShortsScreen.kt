package com.music.bitchord.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.FastForward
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.ShortVideo
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.MessageState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import android.os.Build
import com.music.bitchord.ui.player.LocalVideoBackdrop
import com.music.bitchord.ui.player.nativeVideoBackdropBlur
import com.music.bitchord.ui.player.ShortsPlayerEngine
import com.music.bitchord.ui.player.ShortsVideoSurface
import com.music.bitchord.ui.player.VideoCommentsContent
import com.music.bitchord.ui.player.VideoControlBox
import kotlinx.coroutines.delay

/**
 * Full-bleed vertical-swipe YouTube Shorts player with frosted right-hand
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
    onOpenComments: ((ShortVideo) -> Unit)? = null,
    onOpenCaptions: ((ShortVideo) -> Unit)? = null,
    externalCaptionLang: String? = null,
    isTabActive: Boolean = true,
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
    val activeCaptionLang = if (onOpenCaptions != null) externalCaptionLang else preferredCaptionLang
    LaunchedEffect(activeCaptionLang) {
        ShortsPlayerEngine.setCaptionsTickerActive(activeCaptionLang != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { ShortsPlayerEngine.setCaptionsTickerActive(false) }
    }
    LaunchedEffect(isTabActive) {
        if (!isTabActive) ShortsPlayerEngine.stop()
    }

    when (state) {
        is UiState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                    size = 44.dp,
                    color = Color.White,
                    delayMillis = 200L,
                )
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
            androidx.compose.runtime.key(feedVersion) {
            val pagerState = rememberPagerState(initialPage = clampedInitial, pageCount = { shorts.size })
            val latestOnActive by rememberUpdatedState(onActiveShortChanged)
            val latestLoadMore by rememberUpdatedState(onLoadMore)
            val latestOnPageChanged by rememberUpdatedState(onPageChanged)
            val latestIsTabActive by rememberUpdatedState(isTabActive)

            LaunchedEffect(pagerState.currentPage, shorts.size, feedVersion, isTabActive) {
                if (!isTabActive) return@LaunchedEffect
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
                key = { index -> "${feedVersion}:${shorts.getOrNull(index)?.videoId.orEmpty()}#$index" },
                modifier = modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) { page ->
                val rawShort = shorts.getOrNull(page) ?: return@VerticalPager
                val isCurrentPage = page == pagerState.currentPage
                val isActive = isTabActive && isCurrentPage
                var detailOverride by remember(rawShort.videoId) { mutableStateOf<ShortVideo?>(null) }
                val short = detailOverride ?: rawShort
                LaunchedEffect(rawShort.videoId, isActive) {
                    if (!isActive || detailOverride != null) return@LaunchedEffect
                    if (rawShort.likeCountText == null || rawShort.description == null || rawShort.commentCountText == null) {
                        YtMusicRepository.youtubeShortDetails(rawShort).getOrNull()?.let { enriched ->
                            detailOverride = enriched
                            if (latestIsTabActive && page == pagerState.currentPage) {
                                latestOnActive(enriched)
                            }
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
                LaunchedEffect(short.videoId, isActive, activeCaptionLang) {
                    val lang = activeCaptionLang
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
                    holdSurface = isCurrentPage && !isTabActive,
                    isPlaying = isPlaying,
                    userPaused = userPaused,
                    videoRendered = renderedVideoId == short.videoId,
                    playbackError = if (isActive && errorVideoId == short.videoId) errorMessage else null,
                    onRetryPlayback = { ShortsPlayerEngine.retry(context, short.videoId) },
                    bottomInset = contentPadding.calculateBottomPadding(),
                    captionCues = captionCues,
                    captionsActive = selectedCaption != null,
                    onOpenCaptions = {
                        if (onOpenCaptions != null) {
                            onOpenCaptions(short)
                        } else {
                            captionsShort = short
                        }
                    },
                    onTogglePlayPause = ShortsPlayerEngine::togglePlayPause,
                    onToggleLike = { onToggleLike(short) },
                    onOpenComments = {
                        if (onOpenComments != null) {
                            onOpenComments(short)
                        } else {
                            commentsShort = short
                        }
                    },
                    onShare = { onShare(short) },
                    onSave = { onSave(short) },
                )
            }
            }
        }
    }

    commentsShort?.let { target ->
        val colorScheme = MaterialTheme.colorScheme
        val sheetContainer = lerp(colorScheme.surfaceContainerLow, colorScheme.primaryContainer, 0.14f)
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { commentsShort = null },
            sheetState = sheetState,
            sheetMaxWidth = 640.dp,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = sheetContainer,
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
                        text = listOfNotNull("Comments", target.commentCountText?.takeIf { it.isNotBlank() }).joinToString(" • "),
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
        val sheetContainer = lerp(colorScheme.surfaceContainerLow, colorScheme.primaryContainer, 0.14f)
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
            sheetMaxWidth = 640.dp,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = sheetContainer,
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
                val optionRows = buildList {
                    add(
                        ShortCaptionOption(
                            label = "Off",
                            badge = null,
                            selected = selectedTrack == null,
                            onClick = {
                                preferredCaptionLang = null
                                captionsShort = null
                            },
                        ),
                    )
                    sheetTracks.forEach { track ->
                        add(
                            ShortCaptionOption(
                                label = track.label,
                                badge = if (track.isAutoGenerated) "Auto" else track.languageCode.uppercase(),
                                selected = selectedTrack?.baseUrl == track.baseUrl,
                                onClick = {
                                    preferredCaptionLang = track.languageCode
                                    captionsShort = null
                                },
                            ),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.5.dp),
                ) {
                    if (loadingTracks) {
                        ShortCaptionOptionRow(
                            label = optionRows.first().label,
                            badge = optionRows.first().badge,
                            selected = optionRows.first().selected,
                            shape = RoundedCornerShape(20.dp),
                            onClick = optionRows.first().onClick,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                                size = 20.dp,
                                color = colorScheme.primary,
                                delayMillis = 200L,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Checking captions...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (sheetTracks.isEmpty()) {
                        ShortCaptionOptionRow(
                            label = optionRows.first().label,
                            badge = optionRows.first().badge,
                            selected = optionRows.first().selected,
                            shape = RoundedCornerShape(20.dp),
                            onClick = optionRows.first().onClick,
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(colorScheme.surfaceContainerHighest.copy(alpha = 0.42f))
                                .border(0.5.dp, colorScheme.outlineVariant.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = "No captions available for this Short",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        optionRows.forEachIndexed { idx, row ->
                            ShortCaptionOptionRow(
                                label = row.label,
                                badge = row.badge,
                                selected = row.selected,
                                shape = shortSegmentedShape(idx, optionRows.size),
                                onClick = row.onClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class ShortCaptionOption(
    val label: String,
    val badge: String?,
    val selected: Boolean,
    val onClick: () -> Unit,
)

private fun shortSegmentedShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 20.dp
    val inner = 4.dp
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
private fun ShortCaptionOptionRow(
    label: String,
    badge: String?,
    selected: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val rowBg = if (selected) {
        lerp(colorScheme.primaryContainer, colorScheme.primary, 0.20f).copy(alpha = 0.88f)
    } else {
        colorScheme.surfaceContainerHighest.copy(alpha = 0.42f)
    }
    val rowBorder = if (selected) {
        colorScheme.primary.copy(alpha = 0.36f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.16f)
    }
    val labelColor = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface
    val badgeColor = if (selected) colorScheme.onPrimaryContainer.copy(alpha = 0.80f) else colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(rowBg)
            .border(if (selected) 1.dp else 0.5.dp, rowBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                color = badgeColor,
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
    holdSurface: Boolean = false,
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
        val frameShape = if (isTablet) RoundedCornerShape(28.dp) else RoundedCornerShape(0.dp)
        val stageModifier = if (isTablet) {
            val stageHeight = (maxHeight - 32.dp).coerceAtLeast(240.dp)
            val stageWidth = (stageHeight * (9f / 16f)).coerceAtMost(maxWidth - 24.dp)
            Modifier
                .padding(vertical = 16.dp)
                .width(stageWidth)
                .height(stageHeight)
                .clip(frameShape)
        } else {
            Modifier.fillMaxSize()
        }

        val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
        val useLiveBlur = !reduceDynamicBlur && !nativeVideoBackdropBlur &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val shortsHaze = remember { HazeState() }
        var holding2x by remember(short.videoId) { mutableStateOf(false) }
        var likeBurstVisible by remember(short.videoId) { mutableStateOf(false) }
        val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
        val latestOnToggleLike by rememberUpdatedState(onToggleLike)
        val latestIsLiked by rememberUpdatedState(isLiked)
        LaunchedEffect(likeBurstVisible) {
            if (likeBurstVisible) {
                delay(650L)
                likeBurstVisible = false
            }
        }
        androidx.compose.runtime.DisposableEffect(short.videoId, isActive) {
            onDispose {
                if (holding2x) {
                    holding2x = false
                    ShortsPlayerEngine.setTemporary2xSpeed(false)
                }
            }
        }

        Box(
            modifier = stageModifier
                .background(Color.Black)
                .pointerInput(short.videoId, isActive) {
                    if (!isActive) return@pointerInput
                    var activated2x = false
                    detectTapGestures(
                        onTap = { latestOnTogglePlayPause() },
                        onDoubleTap = {
                            if (!latestIsLiked) latestOnToggleLike()
                            likeBurstVisible = true
                        },
                        onLongPress = {
                            activated2x = true
                            holding2x = true
                            ShortsPlayerEngine.setTemporary2xSpeed(true)
                        },
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                if (activated2x) {
                                    activated2x = false
                                    holding2x = false
                                    ShortsPlayerEngine.setTemporary2xSpeed(false)
                                }
                            }
                        },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (useLiveBlur) Modifier.hazeSource(shortsHaze) else Modifier),
            ) {
            val keepRenderedFrame = remember(short.videoId) { mutableStateOf(videoRendered) }
            if (videoRendered) keepRenderedFrame.value = true
            val holdingFrame = holdSurface && keepRenderedFrame.value
            if (isActive || holdingFrame) {
                ShortsVideoSurface(
                    videoId = short.videoId,
                    holdLastFrame = holdingFrame,
                    isActive = isActive,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            AnimatedVisibility(
                visible = !videoRendered && !holdingFrame,
                enter = androidx.compose.animation.EnterTransition.None,
                exit = fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
                modifier = Modifier.fillMaxSize(),
            ) {
                AsyncImage(
                    model = short.thumbnailUrl,
                    contentDescription = short.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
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

        // Provide the sibling video/scrim HazeState to all frosted controls
        // (loading/retry, 2x pill, center Play button, and right-hand action circles).
        CompositionLocalProvider(LocalVideoBackdrop provides if (useLiveBlur) shortsHaze else null) {
            if (isActive && !videoRendered) {
                if (playbackError != null) {
                    VideoControlBox(
                        shape = RoundedCornerShape(20.dp),
                        cornerRadius = 20.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(start = 20.dp, end = 78.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable(onClick = onRetryPlayback)
                                    .padding(horizontal = 18.dp, vertical = 8.dp),
                            )
                        }
                    }
                } else {
                    VideoControlBox(
                        shape = CircleShape,
                        cornerRadius = (-1).dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(48.dp),
                    ) {
                        com.music.bitchord.ui.components.ExpressiveLoadingIndicator(
                            size = 28.dp,
                            color = MaterialTheme.colorScheme.primary,
                            delayMillis = 200L,
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = isActive && holding2x,
                enter = if (com.music.bitchord.ui.player.nativeVideoBackdropBlur) androidx.compose.animation.EnterTransition.None else fadeIn(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
                exit = if (com.music.bitchord.ui.player.nativeVideoBackdropBlur) androidx.compose.animation.ExitTransition.None else fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isTablet) 14.dp else 56.dp),
            ) {
                VideoControlBox(
                    shape = RoundedCornerShape(50),
                    cornerRadius = (-1).dp,
                    active = true,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "2x speed",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isActive && userPaused && !isPlaying,
                enter = if (com.music.bitchord.ui.player.nativeVideoBackdropBlur) androidx.compose.animation.EnterTransition.None else fadeIn(),
                exit = if (com.music.bitchord.ui.player.nativeVideoBackdropBlur) androidx.compose.animation.ExitTransition.None else fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                VideoControlBox(
                    shape = CircleShape,
                    cornerRadius = (-1).dp,
                    modifier = Modifier.size(64.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.size(36.dp),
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
                        .padding(start = 14.dp, end = 76.dp, bottom = bottomInset + 18.dp),
                )
            }

            AnimatedVisibility(
                visible = isActive && likeBurstVisible,
                enter = fadeIn(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
                exit = fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects()),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ThumbUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(92.dp),
                )
            }

            // Right-hand M3E frosted action stack (Like, Comments, Captions, Share, Save — no Remix).
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = bottomInset + 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShortGlassAction(
                    icon = if (isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                    label = likeLabel,
                    highlighted = isLiked,
                    onClick = onToggleLike,
                )
                ShortGlassAction(
                    icon = Icons.AutoMirrored.Rounded.Comment,
                    label = short.commentCountText?.takeIf { it.isNotBlank() } ?: "Comments",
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
}

@Composable
private fun ShortGlassAction(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val iconTint = if (highlighted) scheme.onPrimaryContainer else Color.White.copy(alpha = 0.94f)
    val labelTint = if (highlighted) scheme.primary else Color.White
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        VideoControlBox(
            shape = CircleShape,
            cornerRadius = (-1).dp,
            active = highlighted,
            modifier = Modifier.size(46.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.80f),
                    offset = Offset(0f, 1.5f),
                    blurRadius = 8f,
                ),
            ),
            color = labelTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
