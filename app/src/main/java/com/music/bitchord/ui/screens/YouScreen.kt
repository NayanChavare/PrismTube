package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import com.music.bitchord.data.model.UserPlaylist
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.thumbnailBorder

/**
 * YouTube-style "You" tab aggregating Google Account, Watch History,
 * Downloads, and quick Settings navigation.
 */
@Composable
fun YouScreen(
    signedIn: Boolean,
    account: Account?,
    recentHistory: List<Song>,
    watchLater: List<Song>,
    watchLaterTotalCount: Int? = null,
    likedVideos: List<Song>,
    likedVideosTotalCount: Int? = null,
    playlists: List<UserPlaylist> = emptyList(),
    downloadCount: Int,
    onSignIn: () -> Unit,
    onSwitchAccount: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenWatchLater: () -> Unit,
    onOpenLikedVideos: () -> Unit,
    onOpenPlaylists: () -> Unit = {},
    onOpenPlaylist: (UserPlaylist) -> Unit = {},
    onOpenDownloads: () -> Unit,
    onPlayVideo: (Song) -> Unit,
    onPlayWatchLaterVideo: (Song) -> Unit = onPlayVideo,
    onPlayLikedVideo: (Song) -> Unit = onPlayVideo,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = PAGE_GUTTER,
            end = PAGE_GUTTER,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxSize(),
    ) {
        item(key = "you-account") {
            YouAccountCard(
                signedIn = signedIn,
                account = account,
                onSignIn = onSignIn,
                onSwitchAccount = onSwitchAccount,
            )
        }

        youVideoCollectionSection(
            keyPrefix = "you-history",
            icon = Icons.Rounded.History,
            title = "History",
            subtitle = if (recentHistory.isEmpty()) {
                "Videos you watch appear here"
            } else {
                "${recentHistory.size} recent"
            },
            videos = recentHistory,
            onOpen = onOpenHistory,
            onPlayVideo = onPlayVideo,
        )

        val likedDisplayCount = maxOf(likedVideosTotalCount ?: 0, likedVideos.size)
        youVideoCollectionSection(
            keyPrefix = "you-liked",
            icon = Icons.Rounded.ThumbUp,
            title = "Liked videos",
            subtitle = when {
                !signedIn -> "Sign in to view liked videos"
                likedDisplayCount == 0 -> "Videos you like appear here"
                else -> "$likedDisplayCount videos"
            },
            videos = likedVideos,
            onOpen = onOpenLikedVideos,
            onPlayVideo = onPlayLikedVideo,
        )

        val watchLaterDisplayCount = maxOf(watchLaterTotalCount ?: 0, watchLater.size)
        youVideoCollectionSection(
            keyPrefix = "you-watch-later",
            icon = Icons.Rounded.Schedule,
            title = "Watch later",
            subtitle = when {
                !signedIn -> "Sign in to view Watch later"
                watchLaterDisplayCount == 0 -> "Videos saved for later appear here"
                else -> "$watchLaterDisplayCount videos"
            },
            videos = watchLater,
            onOpen = onOpenWatchLater,
            onPlayVideo = onPlayWatchLaterVideo,
        )

        item(key = "you-playlists") {
            YouSectionTile(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                title = "Playlists",
                subtitle = when {
                    !signedIn -> "Sign in to view playlists"
                    playlists.isEmpty() -> "Saved and created playlists appear here"
                    playlists.size == 1 -> "1 playlist"
                    else -> "${playlists.size} playlists"
                },
                onClick = onOpenPlaylists,
            )
        }
        if (playlists.isNotEmpty()) {
            item(key = "you-playlists-strip") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val preview = playlists.take(10)
                    items(
                        count = preview.size,
                        key = { idx -> "you-playlist:$idx:${preview[idx].playlistId}" },
                    ) { idx ->
                        val playlist = preview[idx]
                        PlaylistMiniCard(playlist = playlist, onClick = { onOpenPlaylist(playlist) })
                    }
                }
            }
        }

        item(key = "you-downloads") {
            YouSectionTile(
                icon = Icons.Rounded.Download,
                title = "Downloads",
                subtitle = if (downloadCount == 0) {
                    "No offline downloads yet"
                } else {
                    "$downloadCount downloaded"
                },
                onClick = onOpenDownloads,
            )
        }
    }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.youVideoCollectionSection(
    keyPrefix: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    videos: List<Song>,
    onOpen: () -> Unit,
    onPlayVideo: (Song) -> Unit,
) {
    item(key = keyPrefix) {
        YouSectionTile(
            icon = icon,
            title = title,
            subtitle = subtitle,
            onClick = onOpen,
        )
    }
    if (videos.isNotEmpty()) {
        item(key = "$keyPrefix-strip") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val preview = videos.take(10)
                items(
                    count = preview.size,
                    key = { idx -> "$keyPrefix:$idx:${preview[idx].videoId}" },
                ) { idx ->
                    val song = preview[idx]
                    HistoryMiniCard(song = song, onClick = { onPlayVideo(song) })
                }
            }
        }
    }
}

@Composable
private fun YouAccountCard(
    signedIn: Boolean,
    account: Account?,
    onSignIn: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!account?.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = account.thumbnailUrl.artworkAt(com.music.bitchord.data.model.ROW_ART_PX),
                    contentDescription = account.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (signedIn) account?.name?.ifBlank { "Google Account" } ?: "Signed in" else "Guest",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val secondary = when {
                    signedIn && !account?.email.isNullOrBlank() -> account.email.orEmpty()
                    signedIn -> "Manage account & channels"
                    else -> "Sign in for personalized home & subscriptions"
                }
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (signedIn) {
                    FilledTonalButton(
                        onClick = onSwitchAccount,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Text("Switch account", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Button(
                        onClick = onSignIn,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text("Sign in", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun YouSectionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "youSectionScale",
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HistoryMiniCard(
    song: Song,
    onClick: () -> Unit,
) {
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "historyMiniCardScale",
    )
    Column(
        modifier = Modifier
            .width(156.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .thumbnailBorder(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = song.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (song.artist.isNotBlank()) {
            Text(
                text = song.artist,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaylistMiniCard(
    playlist: UserPlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(156.dp),
) {
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "playlistMiniCardScale",
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .thumbnailBorder(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (!playlist.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = playlist.thumbnailUrl,
                    contentDescription = playlist.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = playlist.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (playlist.subtitle.isNotBlank()) {
            Text(
                text = playlist.subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun YouPlaylistsScreen(
    signedIn: Boolean,
    playlists: List<UserPlaylist>,
    loading: Boolean,
    onOpenPlaylist: (UserPlaylist) -> Unit,
    onSignIn: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        when {
            !signedIn -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Sign in to view your playlists",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Button(onClick = onSignIn) { Text("Sign in") }
                }
            }
            loading && playlists.isEmpty() -> {
                Box(Modifier.align(Alignment.Center)) {
                    com.music.bitchord.ui.components.ExpressiveLoadingIndicator(size = 32.dp)
                }
            }
            playlists.isEmpty() -> {
                Text(
                    text = "No playlists yet",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            else -> {
                val columns = when {
                    maxWidth >= 900.dp -> 4
                    maxWidth >= 600.dp -> 3
                    else -> 2
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(
                        start = PAGE_GUTTER,
                        end = PAGE_GUTTER,
                        top = contentPadding.calculateTopPadding() + 8.dp,
                        bottom = contentPadding.calculateBottomPadding() + 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        items = playlists,
                        key = { it.playlistId },
                    ) { playlist ->
                        PlaylistMiniCard(
                            playlist = playlist,
                            onClick = { onOpenPlaylist(playlist) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
