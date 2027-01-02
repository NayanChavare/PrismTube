package com.music.bitchord.ui.components

import com.music.bitchord.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.player.PlayerDock
import com.music.bitchord.ui.player.PlayerSkipGlyph
import com.music.bitchord.ui.player.PlayerSkipMotion
import com.music.bitchord.ui.player.rememberPlayerSkipMotion
import com.music.bitchord.ui.player.PlayerPlayPauseGlyph
import com.music.bitchord.ui.player.rememberPlayerPlayPauseMotion
import com.music.bitchord.ui.player.AndroidMusicVideo
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateDpAsState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The transport buttons' touch target. Material's default 48dp is what a bar
 * this slim is really made of, so it sets the height on its own.
 */
private val GLYPH_SLOT = 40.dp

/**
 * The play and skip glyphs themselves.
 *
 * Deliberately grown inside [GLYPH_SLOT] rather than by growing the slot: the
 * slot is level with the 40dp artwork opposite it, and it is the taller of the
 * two that sets the row's height — so a bigger slot would make the whole bar
 * taller, which is not what a bigger glyph is being asked for. At 32 there is
 * still 4dp of clearance to the slot's edge on every side.
 */
private val GLYPH_SIZE = 32.dp

/** The spinner that stands in for the play glyph, kept in proportion to it. */
private val SPINNER_SIZE = 22.dp

/**
 * The gap between the two transport controls.
 *
 * Material asks for at least 8dp between adjacent touch targets, and these had
 * none: two [GLYPH_SLOT] boxes sharing an edge, so the boundary between "pause"
 * and "skip" was a line with nothing either side of it. What space there looked
 * to be was only the margin each glyph keeps inside its own slot, and a thumb
 * lands on a target's edge far more often than it lands on a glyph's.
 *
 * Taken from the title's width rather than the bar's height, so nothing above
 * or below it moves.
 */
private val TRANSPORT_GAP = 8.dp

/**
 * Vertical padding, which with the 40dp artwork sets the bar's height at 56dp
 * and so its pill radius at 28.
 */
private val ROW_PADDING_VERTICAL = 8.dp

/**
 * Horizontal padding, deliberately larger than the vertical.
 *
 * A pill's ends are semicircles, so the edge nearest the artwork is not the
 * one beside it but the one curving away above and below it. At the artwork's
 * top corner that edge has already come 8.4dp in from the left — level with
 * where square corners would have put the whole side. Padding the ends by the
 * vertical figure would leave the artwork touching the curve; 12 clears it
 * with room, and reads as centred rather than jammed into the round.
 */
private val ROW_PADDING_HORIZONTAL = 12.dp

/**
 * The artwork's corner, on the 8dp every other thumbnail in the app carries.
 *
 * It used to be 7, picked so the bar's corner could sit concentric with it.
 * A pill has no corner to be concentric with — its radius is whatever half the
 * height happens to be — so that constraint is gone and the artwork can go
 * back to matching [SongRow].
 */
private val ART_CORNER = 8.dp

/** Distance that makes a horizontal drag an intentional track change. */
private val TRACK_SWIPE_THRESHOLD = 72.dp

/**
 * How much further a drag may go sideways than up and still be a pull. A
 * thumb swiping up from the bottom of the screen travels on an arc, and judged
 * level, 1:1, a good share of real pulls came out sideways — too short to skip
 * a track, so they did nothing at all. Steeper than about 34 degrees above
 * level is a pull.
 */
private const val PULL_BIAS = 1.5f

/**
 * The finger distance over which the bar's own rise slows to about half its
 * starting rate. It is the player that follows the finger; the bar gives a
 * little and then less, so the pull visibly takes hold of something before
 * the player has come up over it.
 */
private val PULL_LIFT_EASE = 72.dp

/** The bar's rise per pixel of finger as a pull starts. */
private const val PULL_LIFT_RATE = 0.5f

/**
 * How far the bar rises for [pulled] pixels of finger: [PULL_LIFT_RATE] of the
 * finger to begin with, slowing the further it goes — a rubber band with no
 * end to it, so the bar keeps creeping up for as long as the finger does
 * rather than meeting a ceiling. Its rate is RATE / sqrt(1 + pulled / ease).
 */
private fun pullLift(pulled: Float, ease: Float): Float =
    if (pulled <= 0f || ease <= 0f) {
        0f
    } else {
        PULL_LIFT_RATE * 2f * ease * (sqrt(1f + pulled / ease) - 1f)
    }

/**
 * Pulling the mini player up into the full player, the way the full player is
 * pulled back down into it: the player follows the finger the whole way, and
 * on release carries on to whichever end the gesture meant — open for a flick
 * upwards or for most of the way up, closed for anything less.
 *
 * Implemented by the host, which owns the player's sheet.
 */
interface MiniPlayerPull {
    /** The finger moved this far, in pixels — negative is upwards. */
    fun drag(delta: Float)

    /** The finger lifted, moving this fast in pixels a second. */
    fun release(velocity: Float)
}

/**
 * Both of the bar's drags, for both mini-player materials: sideways through
 * the queue — a left swipe advances, a right one goes back, matching the full
 * player's artwork — and up into the player through [pull].
 *
 * One detector rather than one per axis, so a gesture is decided once, by the
 * way it is heading as it passes the touch slop. Two detectors raced each
 * other to their own axis's slop, and the sideways one was asked first — see
 * [PULL_BIAS] for what that did to pulls. The tap to expand is left to the
 * clickable, and is cancelled by this consuming the drag, as it was before.
 *
 * Under a pull the bar itself rises with it, less and less ([pullLift]), so this goes
 * where the bar's own transforms start: the finger is read outside that lift,
 * so a rising bar doesn't take distance off the finger it is following.
 *
 * Track swipes wait until the finger lifts, so one long gesture never skips
 * more than one item.
 */
@Composable
internal fun Modifier.miniPlayerGestures(
    pull: MiniPlayerPull?,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    /** Swipe left, right, or down to close/dismiss the active mini-player video. */
    onDismiss: (() -> Unit)? = null,
    /** Listening in a party whose host holds the controls. Swipes say so instead of skipping. */
    locked: Boolean = false,
    onBlocked: () -> Unit = {},
): Modifier {
    val currentPull by rememberUpdatedState(pull)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentLocked by rememberUpdatedState(locked)
    val currentOnBlocked by rememberUpdatedState(onBlocked)
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    // Read at draw only, in the layer below: drags move the pill without recomposing it.
    val lift = remember { mutableFloatStateOf(0f) }
    val offsetX = remember { mutableFloatStateOf(0f) }
    val offsetY = remember { mutableFloatStateOf(0f) }
    val dismissAlpha = remember { mutableFloatStateOf(1f) }
    val pillWidth = remember { mutableFloatStateOf(0f) }
    val settle = remember { arrayOfNulls<Job>(1) }
    val dismissing = remember { booleanArrayOf(false) }

    return onSizeChanged { pillWidth.floatValue = it.width.toFloat() }
        .pointerInput(Unit) {
            val trackThreshold = TRACK_SWIPE_THRESHOLD.toPx()
            val dismissDownThreshold = 44.dp.toPx()
            val dismissVelocity = 650.dp.toPx()
            val liftEase = PULL_LIFT_EASE.toPx()
            val maxVelocity = viewConfiguration.maximumFlingVelocity
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // Always suspend on awaitFirstDown() before checking dismissing[0]:
                // returning early before suspending spins awaitEachGesture in a tight
                // loop on ACTION_UP and triggers an input-dispatch ANR.
                if (dismissing[0]) {
                    drag(down.id) { it.consume() }
                    return@awaitEachGesture
                }
                val pointer = down.id
                var start: PointerInputChange? = null
                var upward = false
                var downward = false
                while (start == null) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == pointer }
                        ?: return@awaitEachGesture
                    if (!change.pressed || change.isConsumed) return@awaitEachGesture
                    val moved = change.position - down.position
                    if (moved.getDistance() < viewConfiguration.touchSlop) continue
                    upward = moved.y < 0f && abs(moved.x) < -moved.y * PULL_BIAS
                    downward = moved.y > 0f && abs(moved.x) < moved.y * PULL_BIAS
                    val horizontal = abs(moved.x) >= abs(moved.y)
                    if (!upward && !downward && !horizontal) return@awaitEachGesture
                    if (upward && currentPull == null) return@awaitEachGesture
                    if (downward && currentOnDismiss == null) return@awaitEachGesture
                    change.consume()
                    start = change
                }
                val slopped = start

                // ---- Horizontal swipe: dismiss video if onDismiss is wired, else skip ----
                if (!upward && !downward) {
                    val dismissCb = currentOnDismiss
                    if (dismissCb == null) {
                        var dragged = slopped.position.x - down.position.x
                        val finished = drag(pointer) { change ->
                            dragged += change.positionChange().x
                            change.consume()
                        }
                        if (!finished) return@awaitEachGesture
                        val crossed = dragged <= -trackThreshold || dragged >= trackThreshold
                        when {
                            currentLocked -> if (crossed) currentOnBlocked()
                            dragged <= -trackThreshold -> currentOnNext()
                            dragged >= trackThreshold -> currentOnPrevious()
                        }
                        return@awaitEachGesture
                    }

                    settle[0]?.cancel()
                    val tracker = VelocityTracker()
                    tracker.addPointerInputChange(down)
                    tracker.addPointerInputChange(slopped)
                    var dragX = slopped.position.x - down.position.x
                    offsetX.floatValue = dragX
                    val width = pillWidth.floatValue.coerceAtLeast(300f)
                    val finished = drag(pointer) { change ->
                        val dx = change.positionChange().x
                        change.consume()
                        tracker.addPointerInputChange(change)
                        dragX += dx
                        offsetX.floatValue = dragX
                        dismissAlpha.floatValue = (1f - abs(dragX) / (width * 0.9f)).coerceIn(0.25f, 1f)
                    }
                    val vx = if (finished) tracker.calculateVelocity().x.coerceIn(-maxVelocity, maxVelocity) else 0f
                    val threshold = (width * 0.28f).coerceAtLeast(88.dp.toPx())
                    val shouldDismiss = finished && (abs(dragX) >= threshold || abs(vx) >= dismissVelocity)
                    val fromX = offsetX.floatValue
                    val fromAlpha = dismissAlpha.floatValue
                    if (shouldDismiss) {
                        dismissing[0] = true
                        haptics.play(Haptic.Select)
                        val targetX = if (dragX > 0f || (dragX == 0f && vx > 0f)) width * 1.15f else -width * 1.15f
                        settle[0] = scope.launch {
                            try {
                                animate(
                                    initialValue = 0f,
                                    targetValue = 1f,
                                    animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
                                ) { t, _ ->
                                    offsetX.floatValue = fromX + (targetX - fromX) * t
                                    dismissAlpha.floatValue = fromAlpha * (1f - t)
                                }
                                dismissCb()
                            } finally {
                                offsetX.floatValue = 0f
                                offsetY.floatValue = 0f
                                dismissAlpha.floatValue = 1f
                                dismissing[0] = false
                            }
                        }
                    } else {
                        settle[0] = scope.launch {
                            animate(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
                            ) { t, _ ->
                                offsetX.floatValue = fromX * (1f - t)
                                dismissAlpha.floatValue = fromAlpha + (1f - fromAlpha) * t
                            }
                        }
                    }
                    return@awaitEachGesture
                }

                // ---- Downward swipe: dismiss/close video ----
                if (downward) {
                    val dismissCb = currentOnDismiss ?: return@awaitEachGesture
                    settle[0]?.cancel()
                    val tracker = VelocityTracker()
                    tracker.addPointerInputChange(down)
                    tracker.addPointerInputChange(slopped)
                    var dragY = (slopped.position.y - down.position.y).coerceAtLeast(0f)
                    offsetY.floatValue = dragY
                    val finished = drag(pointer) { change ->
                        val dy = change.positionChange().y
                        change.consume()
                        tracker.addPointerInputChange(change)
                        dragY = (dragY + dy).coerceAtLeast(0f)
                        offsetY.floatValue = dragY
                        dismissAlpha.floatValue = (1f - dragY / 160.dp.toPx()).coerceIn(0.25f, 1f)
                    }
                    val vy = if (finished) tracker.calculateVelocity().y.coerceIn(-maxVelocity, maxVelocity) else 0f
                    val shouldDismiss = finished && (dragY >= dismissDownThreshold || vy >= dismissVelocity)
                    val fromY = offsetY.floatValue
                    val fromAlpha = dismissAlpha.floatValue
                    if (shouldDismiss) {
                        dismissing[0] = true
                        haptics.play(Haptic.Select)
                        val targetY = 120.dp.toPx()
                        settle[0] = scope.launch {
                            try {
                                animate(
                                    initialValue = 0f,
                                    targetValue = 1f,
                                    animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
                                ) { t, _ ->
                                    offsetY.floatValue = fromY + (targetY - fromY) * t
                                    dismissAlpha.floatValue = fromAlpha * (1f - t)
                                }
                                dismissCb()
                            } finally {
                                offsetX.floatValue = 0f
                                offsetY.floatValue = 0f
                                dismissAlpha.floatValue = 1f
                                dismissing[0] = false
                            }
                        }
                    } else {
                        settle[0] = scope.launch {
                            animate(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
                            ) { t, _ ->
                                offsetY.floatValue = fromY * (1f - t)
                                dismissAlpha.floatValue = fromAlpha + (1f - fromAlpha) * t
                            }
                        }
                    }
                    return@awaitEachGesture
                }

                // ---- Upward swipe: pull open full player ----
                val target = currentPull ?: return@awaitEachGesture
                settle[0]?.cancel()
                val tracker = VelocityTracker()
                tracker.addPointerInputChange(down)
                tracker.addPointerInputChange(slopped)
                target.drag(slopped.position.y - down.position.y)
                var pulled = 0f
                val finished = drag(pointer) { change ->
                    val delta = change.positionChange().y
                    change.consume()
                    tracker.addPointerInputChange(change)
                    pulled -= delta
                    target.drag(delta)
                    lift.floatValue = pullLift(pulled, liftEase)
                }
                target.release(
                    if (finished) tracker.calculateVelocity().y.coerceIn(-maxVelocity, maxVelocity) else 0f,
                )
                val from = lift.floatValue
                settle[0] = scope.launch {
                    animate(
                        initialValue = from,
                        targetValue = 0f,
                        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
                    ) { value, _ -> lift.floatValue = value }
                }
            }
        }
        .graphicsLayer {
            translationX = offsetX.floatValue
            translationY = -lift.floatValue + offsetY.floatValue
            alpha = dismissAlpha.floatValue
            val dropScale = 1f - (offsetY.floatValue / 900f).coerceIn(0f, 0.08f)
            scaleX = dropScale
            scaleY = dropScale
        }
}

/**
 * The mini player's cover as one end of the player opening and closing — see
 * [PlayerDock]. Shared by both mini-player materials.
 *
 * Reports where it is on being placed, and nothing more: the coordinates are
 * the same object for as long as the cover is on screen, and the player turns
 * them into a position only on the frames it is actually flying to them, so a
 * bar folding and unfolding on every scroll pays nothing for this.
 *
 * Stands aside while the player's own artwork is on its way to or from here.
 * Read at draw, off the sheet's offset — a layer property per frame of the
 * sheet's travel, never a recomposition of the bar.
 */
@Composable
internal fun Modifier.playerDockArt(dock: PlayerDock?, corner: Dp): Modifier {
    if (dock == null) return this
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(dock) {
        onDispose { placed[0]?.let(dock::releaseMiniArt) }
    }
    return this
        .onPlaced { coordinates ->
            placed[0] = coordinates
            dock.reportMiniArt(coordinates, corner)
        }
        .graphicsLayer { alpha = if (dock.coversMiniArt) 0f else 1f }
}

/**
 * Reports the mini player pill's own bounds so the expanding/contracting full
 * player can morph directly out of and back into the pill container.
 */
@Composable
internal fun Modifier.playerDockBar(dock: PlayerDock?): Modifier {
    if (dock == null) return this
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(dock) {
        onDispose { placed[0]?.let(dock::releaseMiniBar) }
    }
    return this
        .onPlaced { coordinates ->
            placed[0] = coordinates
            dock.reportMiniBar(coordinates)
        }
        .graphicsLayer { alpha = dock.miniBarAlpha() }
}

/** The mini player's cover for a music video: 16:9 at the cover's 40dp height. */
private val VIDEO_ART_WIDTH = 71.dp

/** Frosted mini player that rides just above the floating tab bar. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun MiniPlayer(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    hazeState: HazeState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    controlsLocked: Boolean = false,
    onBlockedControl: () -> Unit = {},
    /** Where the player's artwork lands when it closes into this bar. */
    dock: PlayerDock? = null,
    /** Dragging the bar up into the player. */
    pull: MiniPlayerPull? = null,
    /** False while the expanded player covers this bar. */
    animationsActive: Boolean = true,
    /** Smooth fade for the mini player during Watch expand/minimize morphs. */
    accessoryAlpha: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val playPauseMotion = rememberPlayerPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading,
        reduceMotion = reduceAnimation,
    )
    // percent rather than a dp figure, so the corner stays exactly half the
    // height if the row's contents ever change it — which is what keeps a pill
    // a pill instead of a rounded rectangle. Same idiom as [FloatingBottomBar]
    // directly below it, so the two shapes are the same family.
    val shape = RoundedCornerShape(percent = 50)
    val tintSurface = LocalGlassTintOverride.current?.tint ?: MaterialTheme.colorScheme.surface
    val interactive = accessoryAlpha >= 0.25f
    Box(
        modifier = modifier
            .padding(horizontal = BAR_GUTTER)
            .playerDockBar(dock)
            .graphicsLayer { alpha = accessoryAlpha }
            // Ahead of the surface, so a pull lifts the whole of it, frost and all.
            .then(
                if (interactive) {
                    Modifier.miniPlayerGestures(
                        pull = pull,
                        onNext = {
                            haptics.play(Haptic.SkipNext)
                            onNext()
                        },
                        onPrevious = {
                            haptics.play(Haptic.SkipPrevious)
                            onPrevious()
                        },
                        onDismiss = onDismiss,
                        locked = controlsLocked,
                        onBlocked = onBlockedControl,
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .then(
                if (reduceDynamicBlur) {
                    Modifier.background(tintSurface)
                } else {
                    Modifier.optimizedHazeEffect(
                        state = hazeState,
                        style = menuFrost(tintSurface),
                    )
                },
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
            // Deliberately silent: the whole bar is the target, so it catches
            // stray taps meant for the page behind it, and the sheet rising is
            // its own confirmation. The glyphs on it still buzz.
            .then(if (interactive) Modifier.clickable(onClick = onExpand) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = ROW_PADDING_HORIZONTAL,
                    vertical = ROW_PADDING_VERTICAL,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showsPicture = song.isVideo
            val artWidth by animateDpAsState(
                targetValue = if (showsPicture && !VideoThumbnails.square) VIDEO_ART_WIDTH else 40.dp,
                label = "miniArtWidth",
            )
            Box(
                modifier = Modifier
                    .size(width = artWidth, height = 40.dp)
                    .playerDockArt(dock, ART_CORNER)
                    .clip(RoundedCornerShape(ART_CORNER))
                    .thumbnailBorder(RoundedCornerShape(ART_CORNER))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                MiniPlayerArtwork(song)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                // The badge in the artist line's colour and a long line faded
                // out at its end, as on the glass bar's mini player.
                ExplicitSongTitle(
                    song = song,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    fadeOverflow = true,
                )
                FadingLine(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isLoading) {
                Box(Modifier.size(GLYPH_SLOT), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingIndicator(
                        size = SPINNER_SIZE + 4.dp,
                        color = MaterialTheme.colorScheme.onBackground,
                        delayMillis = 200L,
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                        playPauseMotion.onTap()
                        onPlayPause()
                    },
                    enabled = interactive,
                    modifier = Modifier.size(GLYPH_SLOT),
                ) {
                    PlayerPlayPauseGlyph(
                        motion = playPauseMotion,
                        play = Icons.Rounded.PlayArrow,
                        pause = Icons.Rounded.Pause,
                        playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                        pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                        contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(GLYPH_SIZE),
                    )
                }
            }
            Spacer(Modifier.width(TRANSPORT_GAP))
            // Faded and inert rather than removed while the host holds the
            // controls, so the bar keeps its shape — see [controlsLocked].
            IconButton(
                onClick = {
                    haptics.play(Haptic.SkipNext)
                    nextMotion.onTap()
                    onNext()
                },
                enabled = interactive && !controlsLocked,
                modifier = Modifier.size(GLYPH_SLOT),
            ) {
                MiniPlayerNextGlyph(
                    motion = nextMotion,
                    tint = MaterialTheme.colorScheme.onBackground
                        .copy(alpha = if (controlsLocked) 0.3f else 1f),
                )
            }
        }
    }
}

@Composable
internal fun MiniPlayerArtwork(song: Song) {
    val model = song.thumbnailUrl?.artworkAt(ROW_ART_PX)
    AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
}

/**
 * The full player's skip-forward glyph, at the mini player's scale.
 *
 * Sized against the play glyph beside it the way the full player sizes it
 * against its own play button — about half as wide again and two thirds as
 * tall — and squashed by the same 0.85, so the two players' next buttons
 * read as one glyph at two sizes. Shared with the glass bar's docked player.
 */
@Composable
internal fun MiniPlayerNextGlyph(tint: Color, motion: PlayerSkipMotion) {
    PlayerSkipGlyph(
        motion = motion,
        contentDescription = stringResource(R.string.widget_next),
        tint = tint,
        modifier = Modifier
            .size(NEXT_GLYPH_SIZE)
            .graphicsLayer { scaleY = 0.85f },
    )
}

private val NEXT_GLYPH_SIZE = 25.dp
