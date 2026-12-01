package com.music.bitchord.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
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
import androidx.compose.ui.text.font.FontWeight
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
    onLoadMore: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isPlaying by ShortsPlayerEngine.isPlaying.collectAsStateWithLifecycle()
    val renderedVideoId by ShortsPlayerEngine.renderedVideoId.collectAsStateWithLifecycle()
    var commentsShort by remember { mutableStateOf<ShortVideo?>(null) }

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

            val pagerState = rememberPagerState(pageCount = { shorts.size })
            val latestOnActive by rememberUpdatedState(onActiveShortChanged)
            val latestLoadMore by rememberUpdatedState(onLoadMore)

            LaunchedEffect(pagerState.settledPage, shorts.size) {
                val idx = pagerState.settledPage
                shorts.getOrNull(idx)?.let(latestOnActive)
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
                key = { index -> "${shorts[index].videoId}#$index" },
                modifier = modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) { page ->
                val short = shorts[page]
                val isActive = page == pagerState.settledPage
                ShortVideoPage(
                    short = short,
                    isActive = isActive,
                    isPlaying = isPlaying,
                    videoRendered = renderedVideoId == short.videoId,
                    bottomInset = contentPadding.calculateBottomPadding(),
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
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ShortVideoPage(
    short: ShortVideo,
    isActive: Boolean,
    isPlaying: Boolean,
    videoRendered: Boolean,
    bottomInset: androidx.compose.ui.unit.Dp,
    onTogglePlayPause: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenComments: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
) {
    val likeOverrides by LikeState.overrides.collectAsStateWithLifecycle()
    val isLiked = likeOverrides[short.videoId] == LikeStatus.LIKE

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
            if (!videoRendered || !isActive) {
                AsyncImage(
                    model = short.thumbnailUrl,
                    contentDescription = short.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (isActive) {
                ShortsVideoSurface(
                    videoId = short.videoId,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!videoRendered) {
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
            visible = isActive && !isPlaying && videoRendered,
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

        // Right-hand Liquid Glass action stack (Like, Comments, Share, Save — no Remix).
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = bottomInset + 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ShortGlassAction(
                icon = if (isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                label = short.likeCountText ?: "Like",
                highlighted = isLiked,
                onClick = onToggleLike,
            )
            ShortGlassAction(
                icon = Icons.AutoMirrored.Rounded.Comment,
                label = "Comments",
                highlighted = false,
                onClick = onOpenComments,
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
                    fallbackColor = Color(0x88141418),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier.size(23.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
