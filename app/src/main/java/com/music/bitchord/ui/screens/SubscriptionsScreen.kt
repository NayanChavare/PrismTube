package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.SubscribedChannel
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.consumeHorizontalOverscroll
import com.music.bitchord.ui.components.feedMoreSkeleton
import com.music.bitchord.ui.components.feedSkeleton

/**
 * Subscriptions screen showing subscribed channels horizontally at the top
 * (`FEchannels`) and vertical 16:9 video uploads (`FEsubscriptions`) below.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    signedIn: Boolean,
    onSignIn: () -> Unit,
    channels: List<SubscribedChannel>,
    onChannelClick: (SubscribedChannel) -> Unit,
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onVideoChannelClick: ((ShelfItem) -> Unit)? = null,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (!signedIn) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = PAGE_GUTTER),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Subscriptions,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = "Sign in to see your subscriptions",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Stay up to date with new uploads from your favorite YouTube channels.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onSignIn,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text("Sign in")
                    }
                }
            }
        }
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val videoColumns = when {
            maxWidth >= 900.dp -> 3
            maxWidth >= 600.dp -> 2
            else -> 1
        }
        PullToRefresh(
            refreshing = refreshing,
            onRefresh = onRefresh,
            state = pullState,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = contentPadding.calculateTopPadding() + 6.dp,
                    bottom = contentPadding.calculateBottomPadding() + 8.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (channels.isNotEmpty()) {
                    item(key = "sub-channels-strip") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .consumeHorizontalOverscroll()
                                .padding(bottom = 14.dp),
                        ) {
                            items(
                                items = channels,
                                key = { "sub-ch:${it.channelId}" },
                            ) { channel ->
                                SubscribedChannelChip(
                                    channel = channel,
                                    onClick = { onChannelClick(channel) },
                                )
                            }
                        }
                    }
                }

                when (state) {
                    is UiState.Loading -> feedSkeleton()
                    is UiState.Error -> item {
                        MessageState(state.message, actionLabel = "Retry", onAction = onRetry)
                    }
                    is UiState.Success -> {
                        val videos = state.data.flatMap { shelf ->
                            shelf.items.map { shelf.title to it }
                        }
                        if (videos.isEmpty()) {
                            item {
                                MessageState(
                                    message = "No recent videos from your subscriptions",
                                    actionLabel = "Refresh",
                                    onAction = onRetry,
                                )
                            }
                        } else if (videoColumns <= 1) {
                            items(
                                count = videos.size,
                                key = { idx ->
                                    val (shelfTitle, item) = videos[idx]
                                    "sub:$shelfTitle:$idx:${item.videoId ?: item.title}"
                                },
                            ) { idx ->
                                val (shelfTitle, item) = videos[idx]
                                val isCurrent = currentSong != null && item.videoId == currentSong.videoId
                                YouTubeVideoFeedCard(
                                    item = item,
                                    onClick = { onItemClick(item, shelfTitle) },
                                    onLongPress = onItemLongPress?.let { { it(item) } },
                                    onChannelClick = onVideoChannelClick?.takeIf { !item.channelId.isNullOrBlank() }?.let { { it(item) } },
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && isPlaying,
                                    modifier = Modifier.padding(bottom = 18.dp),
                                )
                            }
                            if (loadingMore) feedMoreSkeleton()
                        } else {
                            val rows = videos.chunked(videoColumns)
                            items(
                                count = rows.size,
                                key = { rowIdx -> "sub-grid:$rowIdx:${rows[rowIdx].firstOrNull()?.second?.videoId.orEmpty()}" },
                            ) { rowIdx ->
                                val rowItems = rows[rowIdx]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = PAGE_GUTTER)
                                        .padding(bottom = 18.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    for (col in 0 until videoColumns) {
                                        val entry = rowItems.getOrNull(col)
                                        if (entry != null) {
                                            val (shelfTitle, item) = entry
                                            val isCurrent = currentSong != null && item.videoId == currentSong.videoId
                                            YouTubeVideoFeedCard(
                                                item = item,
                                                onClick = { onItemClick(item, shelfTitle) },
                                                onLongPress = onItemLongPress?.let { { it(item) } },
                                                onChannelClick = onVideoChannelClick?.takeIf { !item.channelId.isNullOrBlank() }?.let { { it(item) } },
                                                isCurrent = isCurrent,
                                                isPlaying = isCurrent && isPlaying,
                                                horizontalMargin = 0.dp,
                                                modifier = Modifier.weight(1f),
                                            )
                                        } else {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                            if (loadingMore) feedMoreSkeleton()
                        }
                    }
                }
            }
        }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.distinctUntilChanged().collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }
}

@Composable
private fun SubscribedChannelChip(
    channel: SubscribedChannel,
    onClick: () -> Unit,
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "subChannelChipScale",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(64.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        if (!channel.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = channel.thumbnailUrl.artworkAt(com.music.bitchord.data.model.ROW_ART_PX),
                contentDescription = channel.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = channel.title.firstOrNull()?.uppercaseChar()?.toString() ?: "C",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = channel.title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
