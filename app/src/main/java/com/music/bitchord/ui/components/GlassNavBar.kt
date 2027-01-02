/*
 * The bar's structure and its inline/expanded behaviour are
 * EchoMusicApp/Echo-Music's AppFloatingNavBar + FloatingMiniPlayer (GPL-3.0),
 * over the FloatingTabBar vendored in [com.music.bitchord.ui.components.floatingtabbar].
 * BitChord's own tabs, song model, transport and haptics are wired through it in
 * place of Echo's Screens routing and PlayerConnection.
 */
@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.music.bitchord.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.floatingtabbar.FloatingTabBar
import com.music.bitchord.ui.components.floatingtabbar.FloatingTabBarDefaults
import com.music.bitchord.ui.components.floatingtabbar.FloatingTabBarScrollConnection
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.player.PlayerDock
import com.music.bitchord.ui.player.rememberPlayerSkipMotion
import com.music.bitchord.ui.player.PlayerPlayPauseGlyph
import com.music.bitchord.ui.player.rememberPlayerPlayPauseMotion
import com.music.bitchord.ui.player.AndroidMusicVideo
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.lerp

/**
 * The frosted floating navigation bar: the iOS 26 shape where the now playing
 * controls and the tabs are one component rather than two stacked bars.
 *
 * Expanded, it is a full width now playing pill sitting over the tab pill, with
 * Search as the pill's last tab. Scrolling down collapses it inline — the tabs
 * fold down to just the selected one, the now playing controls narrow into the
 * gap between it and Search, and the whole thing becomes a single row the width
 * of the screen. Scrolling back up expands it. The fold is driven by
 * [scrollConnection], which the page's scroll has to be dispatched into for any
 * of this to move; see MainActivity's `nestedScroll`.
 *
 * Every surface here uses Android 17 QPR2 Haze blur through [Modifier.frostedBarSurface].
 *
 * [song] null means nothing is playing, and the accessory is simply absent: the
 * bar is then the tab pill and Search alone, and the collapse still works.
 */
@Composable
fun GlassNavBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    controlsLocked: Boolean = false,
    onBlockedControl: () -> Unit = {},
    /** Where the player's artwork lands when it closes into this bar. */
    dock: PlayerDock? = null,
    /** Dragging the bar's player up into the full player. */
    pull: MiniPlayerPull? = null,
    /** False while the expanded player covers either accessory density. */
    animationsActive: Boolean = true,
    /** Smooth fade for the mini player accessory during Watch expand/minimize morphs. */
    accessoryAlpha: Float = 1f,
    modifier: Modifier = Modifier,
    /** Called when the user taps the currently active tab (scroll-to-top). */
    onActiveTabTap: () -> Unit = {},
    /** Haze backdrop source sampled by the bar's frosted surfaces. */
    hazeState: dev.chrisbanes.haze.HazeState? = null,
    /** When non-null, overrides [scrollConnection]'s inline state synchronously on the same frame. */
    forceInline: Boolean? = null,
    /** When non-null, the single accessory pill cross-fades cleanly into the active Short title. */
    shortOverlayTitle: String? = null,
    shortOverlayAvatarUrl: String? = null,
    onShortOverlayClick: (() -> Unit)? = null,
) {
    // Held for the same reason [tabs] is. The glass factory below closes over
    // this shape, and a fresh RoundedCornerShape each pass means a fresh factory
    // lambda, which the tab bar sees as a changed argument and recomposes on.
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    val contentColor = glassContentColor()
    val selectedColor = contentColor
    val unselectedColor = contentColor.copy(alpha = 0.65f)
    val haptics = rememberHaptics()

    // The tab content lambdas below are captured once per contentKey and held
    // until it changes, so a click handler that reached back to this call's
    // `onTabSelected` would go stale the moment anything it closes over moved.
    // Held through a state that is always current instead, which also keeps the
    // handler out of the key.
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)

    // All four tabs (Home, Shorts, Subscriptions, You) share the pill cleanly
    // now that Search lives in the top bar.
    val standaloneIndex = -1

    // A factory, not a value — see the note in FloatingTabBar's header.
    // Uses pure Android 17 QPR2 Haze blur (matching PT Music).
    val glassSurface: @Composable () -> Modifier = remember(pillShape, hazeState) {
        { Modifier.frostedBarSurface(shape = pillShape, hazeState = hazeState) }
    }

    val narrowPhone = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 420
    val hasAccessory = song != null || shortOverlayTitle != null
    val accessoryLambda: (@Composable (Modifier, Boolean) -> Unit)? = if (hasAccessory) {
        { accessoryModifier, isInline ->
            GlassNowPlaying(
                song = song,
                shortOverlayTitle = if (isInline) shortOverlayTitle else null,
                shortOverlayAvatarUrl = if (isInline) shortOverlayAvatarUrl else null,
                onShortOverlayClick = if (isInline) onShortOverlayClick else null,
                isInline = isInline,
                isPlaying = isPlaying,
                isLoading = isLoading,
                animationsActive = animationsActive,
                accessoryAlpha = accessoryAlpha,
                contentColor = contentColor,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onExpand = onExpand,
                onDismiss = onDismiss,
                controlsLocked = controlsLocked,
                onBlockedControl = onBlockedControl,
                dock = dock,
                pull = pull,
                modifier = Modifier
                    .then(if (shortOverlayTitle == null) Modifier.playerDockBar(dock) else Modifier)
                    .then(accessoryModifier)
                    .then(if (!isInline) Modifier.fillMaxWidth() else Modifier)
                    .then(glassSurface()),
            )
        }
    } else {
        null
    }
    val inShortOverlay = shortOverlayTitle != null
    val currentOnInlineTabClick by rememberUpdatedState(
        if (inShortOverlay) {
            { currentOnTabSelected(0) }
        } else {
            null
        },
    )
    FloatingTabBar(
        selectedTabKey = if (inShortOverlay) 0 else selectedIndex,
        scrollConnection = scrollConnection,
        onInlineTabClick = currentOnInlineTabClick,
        forceInline = forceInline,
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = NAV_BAR_GUTTER)
            .padding(bottom = NAV_BAR_LIFT)
            .fillMaxWidth(),
        tabBarContentModifier = glassSurface,
        inlineAccessory = if (song != null || inShortOverlay) {
            accessoryLambda?.let { block -> { m, _ -> block(m, true) } }
        } else {
            null
        },
        expandedAccessory = if (song != null) {
            accessoryLambda?.let { block -> { m, _ -> block(m, false) } }
        } else {
            null
        },
        // Transparent: the glass surface underneath is the background, and a
        // colour over it would be the thing you saw instead of the backdrop.
        colors = FloatingTabBarDefaults.colors(
            backgroundColor = Color.Transparent,
            accessoryBackgroundColor = Color.Transparent,
            indicatorColor = glassIndicatorColor(),
        ),
        // Flat, because the glass is not. Every surface here already draws its
        // own [Shadow.Default] as part of the backdrop pass, and the library's
        // Modifier.shadow on top of that is a second offscreen layer and a
        // second shadow render for each of them — three at rest, six mid-fold,
        // paying twice for a shadow you can only see once.
        elevations = FloatingTabBarDefaults.elevations(
            inlineElevation = 0.dp,
            expandedElevation = 0.dp,
        ),
        // Expanded, this is meant to be the plain [FloatingBottomBar] with a
        // different material — same outer width, same pill inset, same tab
        // padding, same glyph — so the two bars measure identically and the
        // toggle changes the surface rather than the layout. The horizontal tab
        // padding is gone with it: the tabs divide the pill by weight now, the
        // way the plain bar's do, so a per-tab horizontal padding would only
        // inset the ripple.
        sizes = FloatingTabBarDefaults.sizes(
            tabBarContentPadding = PaddingValues(PILL_INSET),
            tabExpandedContentPadding = PaddingValues(vertical = TAB_VERTICAL_PADDING),
            // Collapsed, Apple's row is narrower and more spaced: 48pt circles
            // 28pt in from the screen's sides, 14pt apart, centred on the line
            // the expanded bar's middle runs along.
            inlineComponentSpacing = if (narrowPhone) 8.dp else INLINE_SPACING,
            inlineBarPadding = PaddingValues(
                start = if (narrowPhone) 0.dp else (INLINE_GUTTER - NAV_BAR_GUTTER),
                end = if (narrowPhone) 0.dp else (INLINE_GUTTER - NAV_BAR_GUTTER),
                bottom = INLINE_LIFT,
            ),
        ),
        // Held too: this is declared `Any?`, so a fresh list every pass is a
        // changed argument by identity and defeats skipping on its own.
        contentKey = remember(selectedIndex, tabs, contentColor) {
            listOf(selectedIndex, tabs, contentColor)
        },
        // Expanded, Search shares the tab pill; collapsed, it is the circle at
        // the end of the row.
        mergeStandaloneWhenExpanded = true,
    ) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = index == selectedIndex
            val tint = if (isSelected) selectedColor else unselectedColor
            val onClick = {
                if (isSelected) {
                    onActiveTabTap()
                } else {
                    haptics.play(Haptic.Select)
                }
                currentOnTabSelected(index)
            }
            val icon = @Composable {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = tint,
                    modifier = Modifier.size(TAB_ICON_SIZE),
                )
            }
            val title = @Composable {
                Text(
                    text = tab.label,
                    style = tabLabelStyle(),
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // The library's Tab stacks the glyph and the label
                    // with nothing between them; the plain bar spaces
                    // them, and this is where that gap goes.
                    modifier = Modifier.padding(top = TAB_ICON_LABEL_GAP),
                )
            }
            if (index == standaloneIndex) {
                // Titled for the expanded bar, where it is the pill's last tab.
                standaloneTab(key = index, icon = icon, onClick = onClick, title = title)
            } else {
                tab(key = index, icon = icon, title = title, onClick = onClick)
            }
        }
    }
}

/**
 * Morphs continuously between the expanded 4-tab bar ([progress] = 0f) and the
 * collapsed Shorts bar ([progress] = 1f): non-Home tabs contract smoothly into
 * the circular Home button on the left as the Short playing info pill slides in
 * from the right, and plays in exact reverse when tapping Home to exit Shorts.
 */
@Composable
fun ShortsContractingNavBar(
    progress: Float,
    tabs: List<BottomTab>,
    selectedIndex: Int,
    shortTitle: String,
    avatarUrl: String?,
    onInfoClick: () -> Unit,
    onHomeClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
) {
    val t = progress.coerceIn(0f, 1f)
    val contentColor = glassContentColor()
    val unselectedColor = contentColor.copy(alpha = 0.65f)
    val indicatorColor = glassIndicatorColor()
    val horizontalGutter = NAV_BAR_GUTTER
    val bottomPadding = lerp(NAV_BAR_LIFT, INLINE_LIFT, t)
    val barHeight = lerp(62.dp, 54.dp, t)
    val circleSize = 54.dp
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = horizontalGutter)
            .padding(bottom = bottomPadding)
            .fillMaxWidth(),
    ) {
        val totalWidth = maxWidth
        val gap = 12.dp * t
        val homePillWidth = lerp(totalWidth, circleSize, t).coerceAtLeast(circleSize)
        val infoWidth = (totalWidth - homePillWidth - gap).coerceAtLeast(0.dp)
        val labelAlpha = (1f - t * 2.4f).coerceIn(0f, 1f)
        val otherTabsAlpha = (1f - t * 2.1f).coerceIn(0f, 1f)
        val infoAlpha = ((t - 0.14f) / 0.86f).coerceIn(0f, 1f)
        val infoOffsetPx = with(density) { (44.dp * (1f - t)).toPx() }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left frosted pill: starts full-width with all tabs and contracts cleanly into Home.
            Row(
                modifier = Modifier
                    .width(homePillWidth)
                    .height(barHeight)
                    .frostedBarSurface(shape = RoundedCornerShape(50), hazeState = hazeState)
                    .clickable(enabled = t > 0.5f, onClick = onHomeClick)
                    .padding(lerp(PILL_INSET, 0.dp, t)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isHome = index == 0
                    val isSelected = index == selectedIndex
                    val tint = if (isHome || isSelected) contentColor else unselectedColor
                    if (isHome) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(50))
                                .then(
                                    if (isSelected && t < 0.8f) {
                                        Modifier.background(indicatorColor.copy(alpha = indicatorColor.alpha * (1f - t)))
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable(onClick = onHomeClick),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(TAB_ICON_SIZE),
                            )
                            if (labelAlpha > 0.02f) {
                                Text(
                                    text = tab.label,
                                    style = tabLabelStyle(),
                                    color = tint.copy(alpha = tint.alpha * labelAlpha),
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier
                                        .padding(top = TAB_ICON_LABEL_GAP * labelAlpha)
                                        .graphicsLayer {
                                            alpha = labelAlpha
                                            scaleY = labelAlpha
                                        },
                                )
                            }
                        }
                    } else if (otherTabsAlpha > 0.01f && t < 0.96f) {
                        val tabWeight = (1f - t).coerceAtLeast(0.001f)
                        Column(
                            modifier = Modifier
                                .weight(tabWeight)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(50))
                                .then(
                                    if (isSelected) {
                                        Modifier.background(indicatorColor.copy(alpha = indicatorColor.alpha * otherTabsAlpha))
                                    } else {
                                        Modifier
                                    },
                                )
                                .graphicsLayer {
                                    alpha = otherTabsAlpha
                                    scaleX = (1f - 0.5f * t).coerceIn(0.2f, 1f)
                                    scaleY = (1f - 0.35f * t).coerceIn(0.5f, 1f)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(TAB_ICON_SIZE),
                            )
                            if (labelAlpha > 0.02f) {
                                Text(
                                    text = tab.label,
                                    style = tabLabelStyle(),
                                    color = tint.copy(alpha = tint.alpha * labelAlpha),
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier.padding(top = TAB_ICON_LABEL_GAP),
                                )
                            }
                        }
                    }
                }
            }

            if (infoWidth > 2.dp && infoAlpha > 0.01f) {
                Spacer(Modifier.width(gap))
                Row(
                    modifier = Modifier
                        .width(infoWidth)
                        .height(circleSize)
                        .graphicsLayer {
                            alpha = infoAlpha
                            translationX = infoOffsetPx
                        }
                        .frostedBarSurface(shape = RoundedCornerShape(50), hazeState = hazeState)
                        .clickable(onClick = onInfoClick)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!avatarUrl.isNullOrBlank()) {
                        coil3.compose.AsyncImage(
                            model = avatarUrl,
                            contentDescription = shortTitle,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(contentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = shortTitle.firstOrNull()?.uppercaseChar()?.toString() ?: "S",
                                style = MaterialTheme.typography.titleSmall,
                                color = contentColor,
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = shortTitle,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * The now playing controls docked into [GlassNavBar] as its accessory.
 *
 * Two densities of the same row rather than two components, so the shared
 * element carrying it between the bar's states has one thing to interpolate:
 * [isInline] drops the skip button and draws the play button smaller. The
 * artwork and the type are the same at both, as they are in Apple's accessory,
 * which only changes width between its two placements.
 *
 * The content is [MiniPlayer]'s — same artwork, same transport, same haptics —
 * and not Echo's, which reaches into a player connection this app doesn't have.
 * The press response is Echo's, and belongs to the glass rather than the row:
 * a surface you can push on is the whole point of the material.
 */
@Composable
private fun GlassNowPlaying(
    song: Song?,
    shortOverlayTitle: String? = null,
    shortOverlayAvatarUrl: String? = null,
    onShortOverlayClick: (() -> Unit)? = null,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    animationsActive: Boolean,
    accessoryAlpha: Float = 1f,
    contentColor: Color,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    modifier: Modifier = Modifier,
) {
    val inShortOverlay = shortOverlayTitle != null
    // When entering Shorts while a song is playing, start the inline accessory
    // showing the Mini Player so it drops down and cross-fades smoothly into the
    // Short title instead of snapping to "[S] Shorts" at the top row.
    var displayShortOverlay by remember { mutableStateOf(inShortOverlay && song == null) }
    LaunchedEffect(inShortOverlay, song == null) {
        if (inShortOverlay && song != null) {
            kotlinx.coroutines.delay(90L)
            displayShortOverlay = true
        } else {
            displayShortOverlay = inShortOverlay
        }
    }
    // Hold the last real Short title & avatar so the exit crossfade never flashes "[S] Shorts".
    var lastShortTitle by remember { mutableStateOf("Shorts") }
    var lastShortAvatar by remember { mutableStateOf<String?>(null) }
    if (shortOverlayTitle != null) {
        lastShortTitle = shortOverlayTitle
        lastShortAvatar = shortOverlayAvatarUrl
    }
    val haptics = rememberHaptics()
    val pressSource = remember { MutableInteractionSource() }
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive && !inShortOverlay, reduceMotion = reduceAnimation)
    val playPauseMotion = rememberPlayerPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading && !inShortOverlay,
        reduceMotion = reduceAnimation,
    )
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 1.04f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.standardFastSpatial(),
        label = "accessoryPressScale",
    )

    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = ACCESSORY_TITLE_SIZE,
        fontWeight = ACCESSORY_TITLE_WEIGHT,
        letterSpacing = ACCESSORY_TITLE_TRACKING,
    )
    val artistStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = ACCESSORY_ARTIST_SIZE,
        letterSpacing = ACCESSORY_ARTIST_TRACKING,
    )
    val glyphSlot = if (isInline) 32.dp else 40.dp
    val glyphSize = if (isInline) 24.dp else EXPANDED_GLYPH_SIZE

    val interactive = accessoryAlpha >= 0.25f
    val narrowPhone = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 420
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .then(
                if (interactive && !inShortOverlay) {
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
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(modifier)
            .then(
                if (interactive) {
                    Modifier.clickable(
                        interactionSource = pressSource,
                        indication = null,
                        onClick = {
                            if (inShortOverlay) {
                                onShortOverlayClick?.invoke()
                            } else if ((dock?.miniBarAlpha() ?: 1f) >= 0.25f) {
                                onExpand()
                            }
                        },
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        AnimatedContent(
            targetState = displayShortOverlay,
            transitionSpec = {
                fadeIn(tween(220)) togetherWith fadeOut(tween(150))
            },
            label = "accessoryModeCrossfade",
        ) { showingShort ->
            if (showingShort) {
                val label = (shortOverlayTitle ?: lastShortTitle).ifBlank { "Shorts" }
                val avatar = shortOverlayAvatarUrl ?: lastShortAvatar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(INLINE_BAR_HEIGHT)
                        .padding(
                            start = if (isInline && narrowPhone) 10.dp else 14.dp,
                            end = 14.dp,
                        ),
                ) {
                    if (!avatar.isNullOrBlank()) {
                        coil3.compose.AsyncImage(
                            model = avatar,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(ACCESSORY_ART_SIZE)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(contentColor.copy(alpha = 0.14f)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(ACCESSORY_ART_SIZE)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(contentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label.firstOrNull()?.uppercaseChar()?.toString() ?: "S",
                                style = MaterialTheme.typography.titleSmall,
                                color = contentColor,
                            )
                        }
                    }
                    Spacer(Modifier.width(if (isInline && narrowPhone) 8.dp else 10.dp))
                    Text(
                        text = label,
                        style = titleStyle.copy(lineHeight = 16.sp),
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (song != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isInline && narrowPhone) 10.dp else 16.dp,
                            end = when {
                                isInline && narrowPhone -> 6.dp
                                isInline -> 8.dp
                                else -> 12.dp
                            },
                            top = 4.dp,
                            bottom = 4.dp,
                        ),
                ) {
                    val showsPicture = song.isVideo
                    val artWidth by animateDpAsState(
                        targetValue = if (showsPicture && !VideoThumbnails.square) ACCESSORY_ART_SIZE * (16f / 9f) else ACCESSORY_ART_SIZE,
                        label = "glassMiniArtWidth",
                    )
                    Box(
                        modifier = Modifier
                            .size(width = artWidth, height = ACCESSORY_ART_SIZE)
                            .playerDockArt(dock, ACCESSORY_ART_CORNER)
                            .clip(RoundedCornerShape(ACCESSORY_ART_CORNER))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        MiniPlayerArtwork(song)
                    }
                    Spacer(Modifier.width(if (isInline && narrowPhone) 6.dp else if (isInline) 8.dp else 9.dp))
                    Column(Modifier.weight(1f)) {
                        val secondary = contentColor.copy(alpha = 0.7f)
                        ExplicitSongTitle(
                            song = song,
                            style = titleStyle,
                            color = contentColor,
                            badgeColor = secondary,
                            fadeOverflow = true,
                        )
                        FadingLine(
                            text = song.artist,
                            style = artistStyle,
                            color = secondary,
                        )
                    }
                    if (isLoading) {
                        Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                            ExpressiveLoadingIndicator(
                                size = if (isInline) 20.dp else 24.dp,
                                color = contentColor,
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
                            modifier = Modifier.size(glyphSlot),
                        ) {
                            PlayerPlayPauseGlyph(
                                motion = playPauseMotion,
                                play = Icons.Rounded.PlayArrow,
                                pause = Icons.Rounded.Pause,
                                playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                                pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                                contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                                tint = contentColor,
                                modifier = Modifier.size(glyphSize),
                            )
                        }
                    }
                    if (!isInline) {
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                haptics.play(Haptic.SkipNext)
                                nextMotion.onTap()
                                onNext()
                            },
                            enabled = interactive && !controlsLocked,
                            modifier = Modifier.size(glyphSlot),
                        ) {
                            MiniPlayerNextGlyph(
                                motion = nextMotion,
                                tint = contentColor.copy(alpha = if (controlsLocked) 0.3f else 1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The collapsed row's fixed height (matches the 28dp icon + 10dp top/bottom inline pill). */
private val INLINE_BAR_HEIGHT = 48.dp

/** The collapsed row's margin at either side of the screen, and its items' spacing. */
private val INLINE_GUTTER = 28.dp
private val INLINE_SPACING = 14.dp

/**
 * Half the difference between the expanded tab row, 62dp, and the collapsed
 * one, 48 — a 28dp glyph in 10dp of padding — so the one folds onto the
 * other's centre line.
 */
private val INLINE_LIFT = 7.dp

/**
 * The accessory's type, measured off Apple's, collapsed and expanded alike:
 * 13pt over 12pt, set looser than the scale's 16 and 14 as SF Pro Text spaces
 * these sizes — the title less so than measured, tuned by eye on device: in
 * Semibold +0.4 read loose and the cut's own spacing tight.
 */
private val ACCESSORY_TITLE_SIZE = 13.sp

/**
 * W700 bold weight so the compact accessory title stays crisp at 13sp.
 */
private val ACCESSORY_TITLE_WEIGHT = FontWeight.W700
private val ACCESSORY_TITLE_TRACKING = 0.15.sp
private val ACCESSORY_ARTIST_SIZE = 12.sp
private val ACCESSORY_ARTIST_TRACKING = 0.35.sp

/** The accessory's artwork, about Apple's 30pt at both densities, and its corner. */
private val ACCESSORY_ART_SIZE = 30.4.dp
private val ACCESSORY_ART_CORNER = 5.7.dp

/** The expanded play glyph: its triangle about Apple's 15pt tall. */
private val EXPANDED_GLYPH_SIZE = 29.dp
