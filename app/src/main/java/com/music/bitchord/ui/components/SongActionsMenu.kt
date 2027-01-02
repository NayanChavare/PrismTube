package com.music.bitchord.ui.components

import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.components.trackArtSize
import androidx.compose.ui.layout.ContentScale
import com.music.bitchord.R

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.theme.ExpressiveMotion
import com.music.bitchord.ui.theme.ExpressiveShapeTokens
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.download.DownloadState
import com.music.bitchord.download.Downloads
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.theme.ArtworkPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Long-press menu for a track, in the shape music apps normally use.
 *
 * The account actions lead — rating, playlists, library — because they are
 * what the menu is opened for; the queue and navigation rows below it were
 * always the fallback for "I meant to do something with this song".
 *
 * Everything that writes to the account is hidden outright when [signedIn] is
 * false rather than shown and refused. A track playing from a local file or a
 * finished download (`song.localUri != null`) carries no YouTube identity to
 * rate, fetch again or share, so it gets the offline player's rows instead:
 * Like and Add to playlist against the device's own playlists (see
 * [com.music.bitchord.data.OfflinePlaylists]), signed in or not.
 *
 * [onDownload] is only the *start* of a download — cancelling one and deleting
 * a saved file are answered here, because neither needs anything the caller
 * has. Starting one might: below API 29 it needs a storage permission that only
 * an Activity can ask for.
 *
 * Only the rows, in the iOS panel's own colours: the frame is the host's —
 * [IosMenuPopover] hung off the ⋮ or the player's ⋯ that opened it, or
 * [HeldContextMenu] under the row a hold lifted.
 */
@Composable
fun SongActionsMenu(
    song: Song,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onStartRadio: () -> Unit,
    onDownload: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    inWatchLater: Boolean = false,
    onToggleWatchLater: (() -> Unit)? = null,
    /**
     * Removes this track from the account's listening history. Null hides the
     * row — the History screen passes one only when the menu is opened there.
     */
    onRemoveFromHistory: (() -> Unit)? = null,
    /**
     * Hides a Home video and notifies YouTube personalization ("Not interested").
     * Null outside the Home tab.
     */
    onNotInterested: (() -> Unit)? = null,
    /**
     * Hides all Home videos from this channel and notifies YouTube personalization.
     * Null outside the Home tab.
     */
    onDontSuggestChannel: (() -> Unit)? = null,
    /**
     * Sends the playing track back to YouTube's own upload, and keeps it there.
     * Offered for any player item that has one behind it — a substituted copy
     * can be the wrong recording from the first second, not only after a
     * visible upgrade. See
     * [com.music.bitchord.playback.hasYouTubeOriginal].
     */
    onRollbackToOriginal: (() -> Unit)? = null,
    /**
     * The way back from a revert: available only for a player item the listener
     * has pinned to YouTube's own upload, where nothing will go looking for a
     * better copy again until they ask.
     * See [com.music.bitchord.playback.OriginalVersion].
     */
    onUpgradeQuality: (() -> Unit)? = null,
    /** Keeps the upgrade row visible but untappable while its lookup is running. */
    upgradeQualityInProgress: Boolean = false,
    /**
     * Switches the playing track between its video and audio-only cuts. Null
     * hides the row — offered for the playing track only. See
     * [com.music.bitchord.playback.PlaybackService.smoothSwapCurrentTrackVersion].
     */
    onToggleAudioVersion: (() -> Unit)? = null,
    /** Which cut is playing now, so the row can offer the other one. */
    isAudioVersion: Boolean = false,
    /**
     * A switch already looked for the other cut and found none: the row says
     * so, greyed out, rather than offering the same dead end again.
     */
    audioVersionMissing: Boolean = false,
    onShare: (() -> Unit)? = null,
    /** Copies what the app logged while starting this track. */
    onCopyLog: (() -> Unit)? = null,
    resolvingLinks: Boolean = false,
    /** Queue rows already belong to the queue, so hide its insertion actions. */
    fromQueue: Boolean = false,
) {
    var showingSongInfo by remember(song.videoId) { mutableStateOf(false) }
    // A menu has no pages to swap, so Song Info opens as a dialog.
    if (showingSongInfo) SongInfoDialog(song) { showingSongInfo = false }
    // Neutral rather than the sleeve's colours: the panel floats over the page
    // or the player, and an accent pitched against the artwork's tint is not
    // guaranteed to read against the panel.
    val liked = likeStatus == LikeStatus.LIKE
    val disliked = likeStatus == LikeStatus.DISLIKE
    val isOffline = song.localUri != null
    val canRate = isOffline || signedIn
    val shareAction = onShare?.takeIf { !isOffline }
    val insideDrawer = LocalInsidePlayerDrawer.current

    val versionGroup = buildList<M3eActionItem> {
        (onRollbackToOriginal ?: onUpgradeQuality)?.let { action ->
            add(
                M3eActionItem(
                    icon = if (onRollbackToOriginal != null) SfIcons.Revert else SfIcons.Upgrade,
                    label = stringResource(
                        if (onRollbackToOriginal != null) R.string.revert_to_original else R.string.upgrade_quality,
                    ),
                    enabled = onRollbackToOriginal != null || !upgradeQualityInProgress,
                    onClick = action,
                ),
            )
        }
        onToggleAudioVersion?.let { action ->
            add(
                M3eActionItem(
                    icon = if (isAudioVersion) SfIcons.Video else SfIcons.MusicNote,
                    label = stringResource(
                        when {
                            audioVersionMissing && isAudioVersion -> R.string.no_video_version
                            audioVersionMissing -> R.string.no_audio_version
                            isAudioVersion -> R.string.convert_to_video
                            else -> R.string.convert_to_audio
                        },
                    ),
                    enabled = !audioVersionMissing,
                    onClick = action,
                ),
            )
        }
    }

    val saveGroup = buildList<M3eActionItem> {
        onToggleWatchLater?.let { toggle ->
            add(
                M3eActionItem(
                    icon = SfIcons.Clock,
                    label = if (inWatchLater) "Remove from Watch later" else "Save to Watch later",
                    active = inWatchLater,
                    onClick = toggle,
                ),
            )
        }
        if (canRate) {
            add(
                M3eActionItem(
                    icon = Icons.Rounded.BookmarkAdd,
                    label = stringResource(R.string.add_to_playlist),
                    onClick = onAddToPlaylist,
                ),
            )
        }
        onRemoveFromPlaylist?.let { remove ->
            add(
                M3eActionItem(
                    icon = SfIcons.RemoveFromPlaylist,
                    label = stringResource(R.string.remove_from_playlist),
                    onClick = remove,
                ),
            )
        }
    }

    val downloadItem = rememberDownloadActionItem(song, isOffline, onDownload)
    val playbackGroup = buildList<M3eActionItem> {
        if (!song.isVideo) {
            add(
                M3eActionItem(
                    icon = SfIcons.Radio,
                    label = stringResource(R.string.start_radio),
                    onClick = onStartRadio,
                ),
            )
        }
        downloadItem?.let(::add)
        onRemoveFromHistory?.let { remove ->
            add(
                M3eActionItem(
                    icon = SfIcons.History,
                    label = stringResource(R.string.remove_from_history),
                    onClick = remove,
                ),
            )
        }
        onNotInterested?.let { action ->
            add(
                M3eActionItem(
                    icon = SfIcons.VisibilityOff,
                    label = stringResource(R.string.not_interested),
                    onClick = action,
                ),
            )
        }
        onDontSuggestChannel?.let { action ->
            add(
                M3eActionItem(
                    icon = SfIcons.Close,
                    label = stringResource(R.string.dont_suggest_channel),
                    onClick = action,
                ),
            )
        }
    }

    val infoGroup = buildList<M3eActionItem> {
        if (!song.isVideo) {
            when (val id = song.albumId) {
                null -> if (resolvingLinks) {
                    add(M3eActionItem(icon = SfIcons.Album, label = stringResource(R.string.open_album), enabled = false, loading = true))
                }
                else -> add(
                    M3eActionItem(
                        icon = SfIcons.Album,
                        label = stringResource(R.string.open_album),
                        description = song.albumName,
                        onClick = { onOpenAlbum(id) },
                    ),
                )
            }
            when (val id = song.artistId) {
                null -> if (resolvingLinks) {
                    add(M3eActionItem(icon = SfIcons.Artist, label = stringResource(R.string.open_artist), enabled = false, loading = true))
                }
                else -> add(
                    M3eActionItem(
                        icon = SfIcons.Artist,
                        label = stringResource(R.string.open_artist),
                        description = song.artist.takeIf { it.isNotBlank() },
                        onClick = { onOpenArtist(id) },
                    ),
                )
            }
            add(
                M3eActionItem(
                    icon = SfIcons.Info,
                    label = stringResource(R.string.song_info),
                    onClick = { showingSongInfo = true },
                ),
            )
        }
        onCopyLog?.let { action ->
            add(M3eActionItem(icon = SfIcons.Bug, label = stringResource(R.string.copy_log), onClick = action))
        }
    }

    val quickActions = buildList<M3eQuickAction> {
        if (canRate) {
            add(
                M3eQuickAction(
                    icon = if (liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                    label = stringResource(R.string.like),
                    active = liked,
                    onClick = onToggleLike,
                ),
            )
        }
        if (signedIn && !isOffline) {
            add(
                M3eQuickAction(
                    icon = if (disliked) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                    label = stringResource(R.string.dislike),
                    active = disliked,
                    onClick = onToggleDislike,
                ),
            )
        }
        shareAction?.let { share ->
            add(
                M3eQuickAction(
                    icon = Icons.Rounded.Share,
                    label = stringResource(R.string.share),
                    active = false,
                    onClick = share,
                ),
            )
        }
    }

    val scrollMod = if (insideDrawer) Modifier else Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(scrollMod),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (song.artist.isNotBlank() && insideDrawer) {
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
            )
        }
        if (quickActions.isNotEmpty()) {
            M3eQuickActionsRow(quickActions)
        }
        if (versionGroup.isNotEmpty()) M3eMenuGroup(versionGroup)
        if (saveGroup.isNotEmpty()) M3eMenuGroup(saveGroup)
        if (playbackGroup.isNotEmpty()) M3eMenuGroup(playbackGroup)
        if (infoGroup.isNotEmpty()) M3eMenuGroup(infoGroup)
    }
}

/** True when rendered inside a [com.music.bitchord.ui.player.PlayerDrawer] that already scrolls. */
internal val LocalInsidePlayerDrawer = staticCompositionLocalOf { false }

private data class M3eQuickAction(
    val icon: ImageVector,
    val label: String,
    val active: Boolean,
    val onClick: () -> Unit,
)

internal data class M3eActionItem(
    val icon: ImageVector,
    val label: String,
    val description: String? = null,
    val value: String? = null,
    val active: Boolean = false,
    val isError: Boolean = false,
    val enabled: Boolean = true,
    val loading: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

@Composable
private fun M3eQuickActionsRow(actions: List<M3eQuickAction>) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
    ) {
        actions.forEachIndexed { index, action ->
            val shape = when {
                actions.size <= 1 -> RoundedCornerShape(18.dp)
                index == 0 -> RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 4.dp, bottomEnd = 4.dp)
                index == actions.lastIndex -> RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp)
                else -> RoundedCornerShape(4.dp)
            }
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.96f else 1f,
                animationSpec = ExpressiveMotion.fastSpatial(),
                label = "songQuickScale",
            )
            val bg by animateColorAsState(
                targetValue = if (action.active) {
                    lerp(scheme.primaryContainer, scheme.primary, 0.22f).copy(alpha = 0.92f)
                } else {
                    scheme.surfaceContainerHighest.copy(alpha = 0.56f)
                },
                animationSpec = ExpressiveMotion.fastEffects(),
                label = "songQuickBg",
            )
            val border by animateColorAsState(
                targetValue = if (action.active) {
                    scheme.primary.copy(alpha = 0.42f)
                } else {
                    scheme.outlineVariant.copy(alpha = 0.24f)
                },
                animationSpec = ExpressiveMotion.fastEffects(),
                label = "songQuickBorder",
            )
            val tint = if (action.active) scheme.onPrimaryContainer else scheme.onSurface
            val itemShape = if (action.active) RoundedCornerShape(ExpressiveShapeTokens.Medium) else shape
            Column(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(itemShape)
                    .background(bg)
                    .border(if (action.active) 1.dp else 0.75.dp, border, itemShape)
                    .clickable(interactionSource = interaction, indication = null) {
                        haptics.play(Haptic.Select)
                        action.onClick()
                    }
                    .padding(vertical = 9.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.label,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = action.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (action.active) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = tint,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun M3eMenuGroup(items: List<M3eActionItem>) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.5.dp),
    ) {
        items.forEachIndexed { index, item ->
            val top = if (index == 0) 18.dp else 4.dp
            val bottom = if (index == items.lastIndex) 18.dp else 4.dp
            val baseShape = if (items.size <= 1) {
                RoundedCornerShape(18.dp)
            } else {
                RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
            }
            val rowShape = if (item.active) RoundedCornerShape(ExpressiveShapeTokens.Medium) else baseShape
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed && item.enabled) 0.96f else 1f,
                animationSpec = ExpressiveMotion.fastSpatial(),
                label = "songMenuRowScale",
            )
            val bg by animateColorAsState(
                targetValue = if (item.active) {
                    lerp(scheme.primaryContainer, scheme.primary, 0.22f).copy(alpha = 0.92f)
                } else {
                    scheme.surfaceContainerHighest.copy(alpha = 0.56f)
                },
                animationSpec = ExpressiveMotion.fastEffects(),
                label = "songMenuRowBg",
            )
            val border by animateColorAsState(
                targetValue = if (item.active) {
                    scheme.primary.copy(alpha = 0.42f)
                } else {
                    scheme.outlineVariant.copy(alpha = 0.24f)
                },
                animationSpec = ExpressiveMotion.fastEffects(),
                label = "songMenuRowBorder",
            )
            val alpha = if (item.enabled) 1f else 0.45f
            val fg = when {
                item.isError -> scheme.error
                item.active -> scheme.onPrimaryContainer
                else -> scheme.onSurface
            }.copy(alpha = alpha)
            val subFg = (if (item.active) scheme.onPrimaryContainer.copy(alpha = 0.80f) else scheme.onSurfaceVariant).copy(alpha = alpha)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(rowShape)
                    .background(bg)
                    .border(if (item.active) 1.dp else 0.75.dp, border, rowShape)
                    .clickable(
                        enabled = item.enabled && item.onClick != null,
                        interactionSource = interaction,
                        indication = null,
                    ) {
                        haptics.play(Haptic.Select)
                        item.onClick?.invoke()
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (item.active) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!item.description.isNullOrBlank()) {
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = subFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                when {
                    item.loading -> ExpressiveLoadingIndicator(
                        size = 16.dp,
                        color = subFg,
                        delayMillis = 200L,
                    )
                    item.value != null -> Text(
                        text = item.value,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (item.isError) scheme.error else scheme.primary,
                        maxLines = 1,
                    )
                    item.active -> Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberDownloadActionItem(
    song: Song,
    isOffline: Boolean,
    onDownload: () -> Unit,
): M3eActionItem? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active by Downloads.active.collectAsStateWithLifecycle()
    val saved by Downloads.saved.collectAsStateWithLifecycle()
    val recorded = saved[song.videoId]
    val file by produceState(recorded?.let(Uri::parse), song.videoId, recorded) {
        value = Downloads.savedUri(context, song.videoId)
    }
    DisposableEffect(song.videoId) {
        onDispose { Downloads.dismissFailure(song.videoId) }
    }
    return when (val state = active[song.videoId]) {
        is DownloadState.Queued -> M3eActionItem(
            icon = SfIcons.Download,
            label = stringResource(R.string.queued),
            value = stringResource(R.string.cancel),
            onClick = { Downloads.cancel(song.videoId) },
        )
        is DownloadState.Running -> M3eActionItem(
            icon = SfIcons.Download,
            label = stringResource(R.string.download_notification_title),
            value = if (state.fraction > 0f) "${(state.fraction * 100).toInt()}%" else null,
            onClick = { Downloads.cancel(song.videoId) },
        )
        is DownloadState.Failed -> M3eActionItem(
            icon = SfIcons.ErrorOutline,
            label = state.reason,
            value = stringResource(R.string.retry),
            isError = true,
            onClick = onDownload,
        )
        null -> if (file != null) {
            M3eActionItem(
                icon = SfIcons.Downloaded,
                label = stringResource(R.string.saved_to_downloads),
                value = stringResource(R.string.delete),
                active = true,
                onClick = { scope.launch { Downloads.delete(context, song.videoId) } },
            )
        } else if (!isOffline) {
            M3eActionItem(
                icon = SfIcons.Download,
                label = stringResource(R.string.download),
                onClick = onDownload,
            )
        } else {
            null
        }
    }
}

/**
 * Row density and layout, set by whichever surface the rows are drawn on: the
 * playlist picker's sheet, or a menu panel.
 */
internal enum class ActionRowStyle { Sheet, Menu }

internal val LocalActionRowStyle = staticCompositionLocalOf { ActionRowStyle.Sheet }

/**
 * One line of an actions list: an iOS menu row on a menu panel, a full-width
 * row on the playlist picker's sheet — so the two read as the same control
 * rather than as two lists that happen to look alike.
 *
 * [tint] is for rows whose icon carries state — a filled heart on a liked
 * track — and is otherwise the ordinary foreground. [accent] colours the
 * trailing [value], and defaults to the app's own red; a surface with an
 * accent of its own passes that instead, so the row belongs to what it is
 * drawn on.
 */
@Composable
internal fun ActionRow(
    icon: ImageVector,
    label: String,
    value: String? = null,
    tint: Color? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    /** A dimmer second line — only the popup draws it, as iOS menus do. */
    description: String? = null,
    onClick: () -> Unit,
) {
    if (LocalActionRowStyle.current == ActionRowStyle.Menu) {
        IosMenuRow(
            label = label,
            icon = icon,
            onClick = onClick,
            description = description,
            value = value,
            iconTint = tint,
            valueColor = accent,
            enabled = enabled,
        )
        return
    }
    val foreground = MaterialTheme.colorScheme.onBackground
    val alpha = if (enabled) 1f else 0.4f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = (tint ?: foreground).copy(alpha = alpha),
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = foreground.copy(alpha = alpha),
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = accent.copy(alpha = alpha),
                maxLines = 1,
            )
        }
    }
}

/**
 * The track the playlist picker is adding, drawn at its head — the same track
 * the menu it was opened from was about.
 *
 * [title] is set when that track's artwork and artist preview an album instead.
 *
 * [subtitleColor] is for ground other than the flat theme background, where
 * the usual dim grey may not hold.
 */
@Composable
internal fun SheetTrackHeader(
    song: Song,
    modifier: Modifier = Modifier,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    title: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = song.artworkAt(ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .trackArtSize(52.dp, song.isVideo)
                .clip(RoundedCornerShape(8.dp))
                .thumbnailBorder(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (title == null) {
                ExplicitSongTitle(
                    song = song,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            } else {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The heading over a sheet's second half — "Add to playlist". */
@Composable
internal fun SheetHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 4.dp),
    )
}
