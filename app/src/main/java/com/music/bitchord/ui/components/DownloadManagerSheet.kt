package com.music.bitchord.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.download.DownloadProgress
import com.music.bitchord.download.DownloadSession
import com.music.bitchord.download.Downloads
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import kotlinx.coroutines.launch

/**
 * The download indicator in the top bar, beside the account photo.
 *
 * Absent until something is actually downloading, and absent again once the user
 * has looked at the result — neither of which is this composable's decision.
 * [DownloadSession.State.visible] owns both, because "should this be on screen"
 * is a question about a batch of work rather than about a bar, and the same
 * answer has to hold whichever page is showing.
 *
 * It draws the batch's overall progress rather than the running track's. The
 * track is what the notification reports on; from here the interesting number is
 * how much of the *album* is left, and a ring that restarts from zero forty
 * times says nothing about that. Once the queue is quiet the ring is dropped for
 * a tick or a warning — a full circle and a finished job look identical, and only
 * one of them is worth walking over to.
 */
@Composable
fun TopBarDownloadButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val session by DownloadSession.state.collectAsStateWithLifecycle()

    val haptics = rememberHaptics()
    // Animated, because the fraction lands in steps — one track at a time, plus
    // whatever the running one reports — and a ring that jumps in twenty-fifths
    // reads as a stutter rather than as progress.
    val progress by animateFloatAsState(
        targetValue = session.fraction,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects(),
        label = "downloadRingProgress",
    )
    val failed = session.failed > 0
    val tint by animateColorAsState(
        targetValue = when {
            failed -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "downloadRingTint",
    )

    AnimatedVisibility(
        visible = session.visible,
        modifier = modifier,
        // Open the slot with M3E expressive spatial bounce; fade critically damped.
        enter = expandHorizontally(
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.defaultSpatial(),
            expandFrom = Alignment.End,
        ) + fadeIn(
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        ),
        exit = fadeOut(
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        ) + shrinkHorizontally(
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
            shrinkTowards = Alignment.End,
        ),
    ) {
        IconButton(
            onClick = {
                haptics.play(Haptic.Select)
                onClick()
            },
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (session.busy) {
                    CircularProgressIndicator(
                        // Never quite zero: a ring pinned at nothing reads as
                        // stalled where the first sliver reads as starting.
                        progress = { progress.coerceAtLeast(0.02f) },
                        modifier = Modifier.size(RING_SIZE),
                        color = tint,
                        trackColor = tint.copy(alpha = 0.22f),
                        strokeWidth = 2.5.dp,
                        strokeCap = StrokeCap.Round,
                        gapSize = 3.dp,
                    )
                }
                Icon(
                    imageVector = when {
                        failed -> Icons.Rounded.ErrorOutline
                        // A bare arrow inside the ring, not the tray-and-arrow: the
                        // ring is already saying "downloading", and a second glyph
                        // that says it too is detail nobody can resolve at 15dp.
                        session.busy -> Icons.Rounded.ArrowDownward
                        else -> Icons.Rounded.DownloadDone
                    },
                    contentDescription = when {
                        session.busy -> stringResource(
                            R.string.downloads_progress,
                            (session.fraction * 100).toInt(),
                        )
                        failed -> pluralStringResource(
                            R.plurals.downloads_failed_count,
                            session.failed,
                            session.failed,
                        )
                        else -> stringResource(R.string.downloads_finished)
                    },
                    tint = tint,
                    modifier = Modifier.size(if (session.busy) GLYPH_IN_RING else GLYPH_SIZE),
                )
            }
        }
    }
}

/**
 * The list behind that indicator: every track asked for this session, what
 * became of it, and a way out of the ones still going.
 *
 * A list rather than a single line because the thing being reported on is a
 * batch. `SongActionsMenu`'s download row already answers "what about *this*
 * song" perfectly well and is the right size for that question; the question
 * here is the one it cannot answer — forty tracks were asked for, which of them
 * arrived — and that has as many answers as there were tracks.
 *
 * Rows carry the cover, the title and the credit because a filename is not how
 * anybody remembers a song, and because a batch download is precisely when a
 * user cannot tell from a name whether the right thing is being fetched: the
 * track that fails is one of forty and the only way to recognise it is to see it.
 *
 * A page on the back stack, so leaving it is whatever leaves any other page.
 * Leaving is also what marks the batch seen and takes the indicator down, and
 * marking it on the way *out* rather than on the way in is deliberate: it is the
 * outcome the user is signing off on, and while the page is up there may not be
 * one yet.
 *
 * @param onCleared leaves the page once its list has been cleared, there being
 *   nothing left on it to read.
 */
@Composable
fun DownloadManagerPage(
    onCleared: () -> Unit,
    onPlayVideo: (Song) -> Unit = {},
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by DownloadSession.state.collectAsStateWithLifecycle()
    val savedMap by Downloads.saved.collectAsStateWithLifecycle()
    var savedVideos by remember { mutableStateOf<List<Song>>(emptyList()) }
    // Newest ask last, the order the queue will actually reach them in.
    val items = remember(session.items) { session.items.sortedBy { it.sequence } }
    val activeIds = remember(items) { items.map { it.videoId }.toSet() }
    val persistedOnly = remember(savedVideos, activeIds) {
        savedVideos.filterNot { it.videoId in activeIds }
    }

    LaunchedEffect(savedMap) {
        savedVideos = Downloads.getDownloadedSongs(context)
    }

    DisposableEffect(Unit) {
        onDispose { DownloadSession.markSeen() }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        if (items.isNotEmpty() || session.busy) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = session.summary(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (session.failed > 0 && !session.busy) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (session.busy) {
                            TextButton(
                                onClick = {
                                    items.filterNot { it.progress.settled }
                                        .forEach { Downloads.cancel(it.videoId) }
                                },
                            ) {
                                Text(stringResource(R.string.cancel_all))
                            }
                        } else {
                            TextButton(
                                onClick = {
                                    DownloadSession.clear()
                                    if (savedVideos.isEmpty()) onCleared()
                                },
                            ) {
                                Text(stringResource(R.string.clear))
                            }
                        }
                    }

                    if (session.busy) {
                        LinearWavyProgressIndicator(
                            progress = session.fraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.secondaryContainer,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }

            items(items.indices.toList(), key = { "session_${items[it].videoId}" }) { idx ->
                val item = items[idx]
                DownloadManagerRow(
                    item = item,
                    shape = com.music.bitchord.ui.theme.ExpressiveShapeTokens.segmentedItemShape(
                        index = idx,
                        count = items.size,
                    ),
                    onPlay = {
                        val saved = savedVideos.firstOrNull { it.videoId == item.videoId }
                        onPlayVideo((saved ?: item.song).copy(isVideo = true))
                    },
                    onDelete = {
                        scope.launch {
                            Downloads.delete(context, item.videoId)
                            DownloadSession.forget(item.videoId)
                            savedVideos = savedVideos.filterNot { it.videoId == item.videoId }
                        }
                    },
                    onCancel = { Downloads.cancel(item.videoId) },
                    onRetry = { Downloads.enqueue(context, item.song, item.from) },
                )
                if (idx < items.lastIndex) {
                    Spacer(Modifier.height(com.music.bitchord.ui.theme.ExpressiveSpacing.SegmentedGap))
                }
            }
        }

        if (persistedOnly.isNotEmpty()) {
            item(key = "saved_header") {
                Text(
                    text = if (persistedOnly.size == 1) {
                        "1 saved video"
                    } else {
                        "${persistedOnly.size} saved videos"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                )
            }
            items(persistedOnly.indices.toList(), key = { "saved_${persistedOnly[it].videoId}" }) { idx ->
                val song = persistedOnly[idx]
                SavedDownloadRow(
                    song = song,
                    shape = com.music.bitchord.ui.theme.ExpressiveShapeTokens.segmentedItemShape(
                        index = idx,
                        count = persistedOnly.size,
                    ),
                    onPlay = { onPlayVideo(song.copy(isVideo = true)) },
                    onDelete = {
                        scope.launch {
                            Downloads.delete(context, song.videoId)
                            savedVideos = savedVideos.filterNot { it.videoId == song.videoId }
                        }
                    },
                )
                if (idx < persistedOnly.lastIndex) {
                    Spacer(Modifier.height(com.music.bitchord.ui.theme.ExpressiveSpacing.SegmentedGap))
                }
            }
        } else if (items.isEmpty() && !session.busy) {
            item(key = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No downloaded videos yet",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedDownloadRow(
    song: Song,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    val rowInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val rowPressed by rowInteraction.collectIsPressedAsState()
    val rowScale by animateFloatAsState(
        targetValue = if (rowPressed) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "savedRowScale",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(interactionSource = rowInteraction, indication = null, onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(ART_SIZE), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = song.artworkAt(ROW_ART_PX),
                contentDescription = null,
                modifier = Modifier
                    .size(ART_SIZE)
                    .clip(RoundedCornerShape(8.dp))
                    .thumbnailBorder(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Box(
                modifier = Modifier
                    .size(ART_SIZE)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = listOfNotNull(
                    song.artist.takeIf { it.isNotBlank() },
                    song.durationText?.takeIf { it.isNotBlank() },
                ).joinToString(" · ").ifBlank { stringResource(R.string.unknown_artist) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        RowAction(Icons.Rounded.DeleteOutline, "Delete video", onDelete)
    }
}

/** One track: its cover, what it is, and where it has got to. */
@Composable
private fun DownloadManagerRow(
    item: DownloadSession.Item,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val progress = item.progress
    val failed = progress as? DownloadProgress.Failed
    val done = progress is DownloadProgress.Done
    val rowInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val rowPressed by rowInteraction.collectIsPressedAsState()
    val rowScale by animateFloatAsState(
        targetValue = if (rowPressed && done) 0.96f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "downloadRowScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (done) {
                    Modifier.clickable(interactionSource = rowInteraction, indication = null, onClick = onPlay)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(ART_SIZE), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = item.song.artworkAt(ROW_ART_PX),
                contentDescription = null,
                modifier = Modifier
                    .size(ART_SIZE)
                    .clip(RoundedCornerShape(8.dp))
                    .thumbnailBorder(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            // A finished or failed track is stated over its own cover rather
            // than in a fourth column: the list is scanned for the odd one out,
            // and a mark on the artwork is what the eye actually lands on.
            if (progress.settled) {
                Box(
                    modifier = Modifier
                        .size(ART_SIZE)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            failed != null -> Icons.Rounded.ErrorOutline
                            done -> Icons.Rounded.PlayArrow
                            else -> Icons.Rounded.DownloadDone
                        },
                        contentDescription = null,
                        tint = if (failed != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color.White
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = item.song,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                // The release is worth naming where there is one: in a list of
                // forty rows off three albums, the credit alone does not say
                // which batch a row belongs to.
                text = listOfNotNull(
                    item.song.artist.takeIf { it.isNotBlank() },
                    item.from?.takeIf { it.isNotBlank() && it != item.song.artist },
                ).joinToString(" · ").ifBlank { stringResource(R.string.unknown_artist) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            when (progress) {
                is DownloadProgress.Queued -> RowStatus(stringResource(R.string.queued))
                is DownloadProgress.Running -> {
                    LinearWavyProgressIndicator(
                        // Indeterminate until the first response names a
                        // length — a bar frozen at nothing reads as broken.
                        progress = if (progress.fraction > 0f) progress.fraction else null,
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.secondaryContainer,
                    )
                    Spacer(Modifier.height(3.dp))
                    RowStatus(
                        if (progress.fraction > 0f) {
                            stringResource(R.string.downloading_progress, (progress.fraction * 100).toInt())
                        } else {
                            stringResource(R.string.starting)
                        },
                    )
                }
                is DownloadProgress.Done -> Unit
                is DownloadProgress.Failed ->
                    RowStatus(progress.reason, MaterialTheme.colorScheme.error)
            }
        }
        Spacer(Modifier.width(8.dp))
        // One control, and which one it is follows the row's state: a running
        // track can be stopped, a failed one can be asked for again, and a
        // finished one needs nothing at all.
        when {
            failed != null -> RowAction(Icons.Rounded.Refresh, stringResource(R.string.retry), onRetry)
            !progress.settled -> RowAction(Icons.Rounded.Close, stringResource(R.string.cancel), onCancel)
            else -> RowAction(Icons.Rounded.DeleteOutline, "Delete video", onDelete)
        }
    }
}

@Composable
private fun RowStatus(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun RowAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * The one line under the heading — what state the batch as a whole is in.
 *
 * Counts rather than a percentage: the page already draws the percentage as a
 * bar, and what a percentage cannot say is that thirty-nine of forty arrived and
 * one did not, which is the only outcome anybody needs to act on.
 */
@Composable
private fun DownloadSession.State.summary(): String {
    val waitingText = if (waiting > 0) {
        pluralStringResource(R.plurals.download_waiting_count, waiting, waiting)
    } else null
    val finishedText = if (finished > 0) {
        pluralStringResource(R.plurals.download_done_count, finished, finished)
    } else null
    val failedText = if (failed > 0) {
        pluralStringResource(R.plurals.download_failed_count, failed, failed)
    } else null
    val parts = listOfNotNull(waitingText, finishedText, failedText)
    return when {
        parts.isEmpty() -> stringResource(R.string.nothing_downloading)
        busy -> parts.joinToString(" · ")
        failed > 0 -> parts.joinToString(" · ")
        else -> pluralStringResource(R.plurals.all_songs_downloaded, finished, finished)
    }
}

/** The progress ring in the bar, sized to the account photo beside it. */
private val RING_SIZE = 26.dp

/** The glyph inside that ring, small enough to leave the stroke clear. */
private val GLYPH_IN_RING = 15.dp

/** With no ring around it, the glyph is a normal bar icon. */
private val GLYPH_SIZE = 22.dp

/** A row's cover: under a track row's 52dp, since this is a status list. */
private val ART_SIZE = 44.dp
