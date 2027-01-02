package com.music.bitchord

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Upgrade
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.music.bitchord.auth.WebSessionMode
import com.music.bitchord.auth.YtMusicLoginScreen
import com.music.bitchord.data.AppUpdateChecker
import com.music.bitchord.data.NerdStats
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.EntityType
import com.music.bitchord.data.model.SearchHistoryEntity
import com.music.bitchord.data.model.durationMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.ui.components.AccountProfileSelector
import com.music.bitchord.ui.components.LocalPlayingBarsMotion
import com.music.bitchord.ui.navigation.AppDestination
import com.music.bitchord.ui.navigation.AppRoute
import com.music.bitchord.ui.screens.SettingsChoicePage
import com.music.bitchord.ui.screens.AccountScreen
import com.music.bitchord.ui.screens.HistoryScreen
import com.music.bitchord.ui.screens.SettingsScreen
import com.music.bitchord.ui.screens.ShortsScreen
import com.music.bitchord.ui.screens.SubscriptionsScreen
import com.music.bitchord.ui.screens.YouScreen
import com.music.bitchord.playback.LinkRequest
import com.music.bitchord.playback.MusicLink
import com.music.bitchord.playback.PlayerDeepLink
import com.music.bitchord.playback.QueueCoordinator
import com.music.bitchord.playback.QueueCoordinator.asQueueEntry
import com.music.bitchord.playback.QueueShuffle
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.playback.beginRadioQueue
import com.music.bitchord.playback.commitRadioQueue
import com.music.bitchord.playback.moveQueueEntryToUser
import com.music.bitchord.playback.replayFromHistory
import com.music.bitchord.playback.QueueScreenUndo
import com.music.bitchord.playback.removeQueueItemWithUndo
import com.music.bitchord.playback.removeQueueEntriesWithUndo
import com.music.bitchord.playback.clearUserQueueWithUndo
import com.music.bitchord.playback.fromAutoplay
import com.music.bitchord.playback.loadAutoplayTracks
import com.music.bitchord.playback.undoQueueEdit
import com.music.bitchord.playback.playSongs
import com.music.bitchord.playback.BoundedQueuePlanner
import com.music.bitchord.playback.playBoundedContext
import com.music.bitchord.playback.contextEntryKey
import com.music.bitchord.playback.toMediaItem
import com.music.bitchord.playback.toSong
import com.music.bitchord.playback.selectVideoAudioTrack
import com.music.bitchord.playback.toggleAutoplay
import com.music.bitchord.playback.toggleShuffle
import com.music.bitchord.download.DownloadStore
import com.music.bitchord.download.DownloadTarget
import com.music.bitchord.download.Downloads
import com.music.bitchord.download.MediaTagger
import com.music.bitchord.ui.components.BrowseActionsMenu
import com.music.bitchord.ui.components.BrowseTarget
import com.music.bitchord.ui.components.DownloadManagerPage
import com.music.bitchord.ui.components.PlaylistPickerSheet
import com.music.bitchord.ui.components.QueuePlaylistPicker
import com.music.bitchord.ui.components.ReorderPlaylistPage
import com.music.bitchord.ui.components.LongPressOrigin
import com.music.bitchord.ui.components.MenuAnchor
import com.music.bitchord.ui.components.menuAnchor
import com.music.bitchord.ui.components.IosMenuPopover
import com.music.bitchord.ui.components.SongActionsMenu
import com.music.bitchord.ui.components.HeldContextMenu
import com.music.bitchord.ui.components.HeldItem
import androidx.media3.session.MediaController
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.BottomFadeScrim
import com.music.bitchord.ui.components.TopFadeBlur
import com.music.bitchord.ui.components.FloatingBarsTapGuard
import com.music.bitchord.ui.components.BottomTab
import com.music.bitchord.ui.components.FLOATING_BAR_MAX_WIDTH
import com.music.bitchord.ui.components.FloatingBottomBar
import com.music.bitchord.data.model.ShortVideo
import com.music.bitchord.ui.components.GlassNavBar
import com.music.bitchord.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import com.music.bitchord.ui.components.FrostedTopBar
import com.music.bitchord.ui.components.LocalGlassTintOverride
import com.music.bitchord.ui.components.rememberSeamlessGlassTint
import com.music.bitchord.ui.components.MiniPlayer
import com.music.bitchord.ui.components.QueueActionNotice
import com.music.bitchord.ui.components.QueueActionNoticeHost
import com.music.bitchord.ui.components.TopBarAccountButton
import com.music.bitchord.ui.components.TopBarBrandPill
import com.music.bitchord.ui.components.SearchField
import com.music.bitchord.sharedui.resources.Res as SharedRes
import com.music.bitchord.sharedui.resources.search_hint
import com.music.bitchord.ui.components.TopBarDownloadButton
import com.music.bitchord.ui.components.optimizedHazeEffect
import com.music.bitchord.ui.components.topBarContentPadding
import com.music.bitchord.ui.components.topBarHeight
import com.music.bitchord.ui.components.AppLanguageDialog
import com.music.bitchord.ui.components.pagerHorizontalResistance
import com.music.bitchord.ui.components.UpdateAvailableDialog
import com.music.bitchord.ui.icons.BitChordIcons
import androidx.media3.common.Player
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.QueueBulkAction
import kotlinx.coroutines.CompletableDeferred
import com.music.bitchord.ui.player.MusicVideoEngine
import com.music.bitchord.ui.player.PlayerSheetMotion
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp as lerpRect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import com.music.bitchord.ui.components.MiniPlayerPull
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.onSizeChanged
import com.music.bitchord.ui.player.LocalPlayerDock
import com.music.bitchord.ui.player.PlayerDock
import com.music.bitchord.ui.screens.DetailScreen
import com.music.bitchord.ui.screens.sortedForDetail
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.vector.ImageVector
import com.music.bitchord.ui.screens.HomeScreen
import com.music.bitchord.ui.screens.SearchScreen
import com.music.bitchord.data.settings.SongSort
import com.music.bitchord.ui.onboarding.OnboardingScreen
import com.music.bitchord.playback.pip.PictureInPictureHelper
import com.music.bitchord.playback.pip.PipController
import com.music.bitchord.ui.player.AndroidMusicVideo
import com.music.bitchord.ui.player.VideoLoadingBackdrop
import com.music.bitchord.ui.player.showsMusicVideo
import com.music.bitchord.ui.theme.BitChordTheme
import com.music.bitchord.ui.theme.rememberArtworkPalette
import com.music.bitchord.ui.theme.SystemBarIcons
import com.music.bitchord.ui.utils.guardSheetFromContentTouches
import com.music.bitchord.ui.utils.rememberIosOverscrollFactory
import com.music.bitchord.ui.performance.resolvePerformanceRefreshRate
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.Locale

/** A full first screen of a native YouTube Music radio before AutoPlay tops it up. */
/** How much of an artist page's header scrolls away before the top fade begins. */
private const val TOP_FADE_START = 0.55f

/** How much of the header's height the fade takes to reach full strength. */
private const val TOP_FADE_RAMP = 0.3f

private const val INITIAL_RADIO_TRACKS = 24

/** Duration of the smooth scroll-to-top animation in milliseconds. */
private const val SCROLL_TO_TOP_DURATION_MS = 550

/** Number of items above which we treat a list as "far" and do a bounded jump near the top. */
private const val FAR_LIST_THRESHOLD = 15

internal fun shouldSkipAfterDislike(
    previousStatus: LikeStatus,
    targetVideoId: String,
    currentVideoId: String?,
): Boolean = previousStatus != LikeStatus.DISLIKE && targetVideoId == currentVideoId

/**
 * [shown] keeps [page]'s own order: every entry is the page's, in the page's
 * sequence, though a search may have left some out. A sort breaks that, and
 * then the page snapshot can't stand in for the list on screen (#1141).
 */
internal fun inPageOrder(shown: List<String>, page: List<String>): Boolean {
    val rest = page.iterator()
    return shown.all { key -> rest.asSequence().any { it == key } }
}


class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PipController.bind(this)
        PipController.setInPip(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode)
        // Before the composition, so a cold launch from a widget's artwork has
        // the request already standing by the time BitChordApp first reads it.
        PlayerDeepLink.consume(intent)
        // Likewise for a link tapped or shared from another app — see [MusicLink].
        MusicLink.consume(intent)
        setContent {
            val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
            val amoledTheme by AppSettings.amoledTheme.collectAsStateWithLifecycle()
            val iosOverscrollFactory = rememberIosOverscrollFactory()
            val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
            val highPerformance = performanceRefreshRate > 0
            val composeView = LocalView.current
            LaunchedEffect(composeView, highPerformance, performanceRefreshRate) {
                applyPerformanceMode(highPerformance, performanceRefreshRate, composeView)
            }
            val darkTheme = when (theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            BitChordTheme(darkTheme = darkTheme, amoled = amoledTheme) {
                CompositionLocalProvider(
                    LocalOverscrollFactory provides iosOverscrollFactory,
                ) {
                // The window's width, measured rather than asked for.
                //
                // `Configuration.screenWidthDp` is the wrong question here: in a
                // freeform or desktop window it can report the display rather
                // than the window it is actually in, and it lands a beat late
                // when that window is dragged. The layout downstream splits in
                // two on the strength of this number and sizes both halves from
                // it, so a stale one is a player pane sized for a window that no
                // longer exists and a page squeezed to a sliver to pay for it.
                // A measured constraint cannot be stale — it is the very width
                // the split is about to be laid out in.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    BitChordApp(
                        darkTheme = darkTheme,
                        windowWidth = maxWidth,
                        windowHeight = maxHeight,
                    )
                }
                }
            }
        }
    }

    /**
     * Requests a window refresh rate without forcing a display mode or
     * resolution. Android may still lower it for temperature, battery state or
     * hardware limits, which is why Settings describes this as a preference.
     */
    private fun applyPerformanceMode(enabled: Boolean, refreshRate: Int, composeView: View) {
        val targetRate = if (enabled) {
            composeView.display?.resolvePerformanceRefreshRate(refreshRate)?.toFloat() ?: 0f
        } else {
            0f
        }
        window.attributes = window.attributes.apply {
            preferredRefreshRate = targetRate
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            composeView.requestedFrameRate = if (enabled) {
                targetRate
            } else {
                View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    /**
     * The other half of the relay. This activity is `singleTask`, so once it is
     * running a second tap on the widget does not rebuild anything — it arrives
     * here, and [onCreate] never runs again.
     */
    override fun onStart() {
        super.onStart()
        PipController.bind(this)
    }

    override fun onDestroy() {
        PipController.unbind(this)
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        PipController.onUserLeaveHint()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipController.setInPip(isInPictureInPictureMode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Replaces what getIntent() returns, so the extra this consumes is the
        // one that just arrived and not the one the task was started with.
        setIntent(intent)
        PlayerDeepLink.consume(intent)
        MusicLink.consume(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BitChordApp(
    darkTheme: Boolean,
    /** The width of the window this is laid out in — see the call site. */
    windowWidth: Dp,
    /**
     * The window's height, measured the same way and for the same reason as
     * [windowWidth] — and needed alongside it for exactly one thing: telling
     * a portrait window apart from a landscape one. Width alone can't; a
     * big tablet's portrait width comfortably clears a phone's landscape
     * width, so the two-column player (see [landscapePlayerAvailable])
     * would fire in portrait too if it only ever asked about width.
     */
    windowHeight: Dp,
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val hazeState = remember { HazeState() }
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val progressiveBlur by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    // What folds [GlassNavBar] between its expanded and inline shapes. Held here
    // rather than inside the bar because the page's scroll is what drives it,
    // and the page is a sibling of the bar rather than a child.
    val navBarScroll = rememberFloatingTabBarScrollConnection()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val mainTabPagerState = rememberPagerState(
        initialPage = selectedTab.coerceIn(0, 3),
        pageCount = { 4 },
    )
    var shortsReturnState by remember { mutableStateOf<Pair<Int, List<AppRoute>>?>(null) }
    LaunchedEffect(selectedTab) {
        if (selectedTab != TAB_SHORTS) shortsReturnState = null
        when (selectedTab) {
            TAB_SHORTS -> viewModel.onShortsShown()
            TAB_SUBSCRIPTIONS -> viewModel.onSubscriptionsShown()
            TAB_YOU -> {
                viewModel.loadHistory(force = true)
                viewModel.syncLikedVideosIfChanged()
                viewModel.syncWatchLaterIfChanged()
                viewModel.syncPlaylistsIfChanged()
            }
        }
    }
    /**
     * Whether the player's sheet is up. The player is always a full-screen
     * take-over raised over the page, on every window size — the library
     * stays full-screen behind a mini player rather than losing a lane to a
     * permanent pane.
     */
    var showNowPlaying by remember { mutableStateOf(false) }
    var optimisticWatchSong by remember { mutableStateOf<Song?>(null) }
    var watchFullscreen by remember { mutableStateOf(false) }
    val watchFullscreenProgress = remember { mutableFloatStateOf(0f) }
    val floatingBarsHeight = remember { mutableIntStateOf(0) }
    val appForeground = com.music.bitchord.ui.rememberIsForeground()
    val artworkMotion = appForeground && !showNowPlaying
    // Where the two ends of opening and closing the player meet: the mini
    // player's cover reports itself here, the sheet its offset, and the player
    // flies its artwork between them — see [PlayerDock].
    val playerDock = remember { PlayerDock() }
    // Who moves the player sheet when the app does rather than M3: a tap's
    // open, the pull up from the mini player, and every close — see
    // [PlayerSheetMotion].
    val playerSheetScope = rememberCoroutineScope()
    val playerSheetMotion = remember {
        PlayerSheetMotion(
            scope = playerSheetScope,
            dock = playerDock,
            shown = { showNowPlaying },
            setShown = { showNowPlaying = it },
        )
    }
    playerSheetMotion.windowInfo = LocalWindowInfo.current
    // "Reduce animation" keeps the player as it always was: M3's own slide up
    // and down, its own scrim and window animations, no pull from the mini
    // player and no artwork flying between the two. Everything below that
    // takes part in the docking asks for [activeDock] / this, never for the
    // dock or the motion directly.
    val reducePlayerMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val activeDock = playerDock.takeIf { !reducePlayerMotion }
    playerSheetMotion.flingVelocity = with(LocalDensity.current) { PLAYER_PULL_FLING_VELOCITY.toPx() }
    // How the app takes the player down, whatever for: a back press, or a page
    // opened from inside it. Set straight to false, the sheet left in one frame
    // on its window's own exit animation — the old fast drop, with a copy of the
    // artwork slipping down out of the mini player's cover after it.
    val dismissPlayer: () -> Unit = {
        if (reducePlayerMotion) showNowPlaying = false else playerSheetMotion.close()
    }
    // The far end of the relay from a widget's artwork. Cleared here rather than
    // where it was set, so the request is spent by being served — see
    // [PlayerDeepLink.handled]. The sheet itself is gated on there being a track,
    // so on a cold launch this simply arms it and it opens as the controller
    // connects.
    val openPlayerRequested by PlayerDeepLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayerRequested) {
        if (openPlayerRequested) {
            showNowPlaying = true
            PlayerDeepLink.handled()
        }
    }
    /**
     * What the in-app browser is open for, or null while it is closed —
     * signing in, or picking a channel in YouTube Music's own Accounts list.
     */
    var webSession by remember { mutableStateOf<WebSessionMode?>(null) }
    var showAppLanguage by remember { mutableStateOf(false) }
    var showAccountSelector by remember { mutableStateOf(false) }
    var songActions by remember { mutableStateOf<Song?>(null) }
    /**
     * Whether the track menu that is up was opened from the player.
     *
     * Its copy of the menu carries rows nothing else offers — a sleep timer,
     * the track log, share — and until now "opened from the player" and "the
     * player is on screen" were the same sentence, because the player was a
     * sheet and nothing else could be up behind it. On a tablet the player is
     * never *the* thing on screen: it is always beside whatever is, so the
     * question has to be answered by whoever opened the menu.
     */
    var menuFromPlayer by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from a row in the player's queue. */
    var menuFromQueue by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from the History screen. */
    var menuFromHistory by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from the Home tab. */
    var menuFromHome by remember { mutableStateOf(false) }
    /**
     * The row or card that was held to open the track menu, or null when it
     * was opened any other way. Non-null lifts that item into
     * [HeldContextMenu]; null hangs the menu off [songMenuAnchor] instead —
     * which is what the ⋮ on the very same row opens.
     */
    var songMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋮ or ⋯ the track menu was opened from, for [IosMenuPopover] to hang off. */
    var songMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    /** Holding a row anywhere but the player — the menu without the player's rows. */
    val openSongMenu: (Song) -> Unit = { song ->
        menuFromPlayer = false
        menuFromQueue = false
        songMenuOrigin = LongPressOrigin.consume()
        songMenuAnchor = MenuAnchor.consume()
        songActions = song
    }
    // Whether the player's album/artist lookup (below, for the current track)
    // is still in flight — read by the long-press sheet so it can show a
    // loading row instead of the two just being absent while it waits.
    var linksLoading by remember { mutableStateOf(false) }
    // Which track the playlist picker is adding, or null when it's closed.
    // Separate from [songActions] so the menu can close behind it — the picker
    // is the next step, not a second sheet stacked on the first.
    var playlistTarget by remember { mutableStateOf<Song?>(null) }
    var saveSheetTarget by remember { mutableStateOf<Song?>(null) }
    var shortCommentsTarget by remember { mutableStateOf<ShortVideo?>(null) }
    var shortCaptionsTarget by remember { mutableStateOf<ShortVideo?>(null) }
    var shortsCaptionLang by rememberSaveable { mutableStateOf<String?>(null) }
    // The album whose complete track list is being added to selected playlists.
    var albumPlaylistTarget by remember { mutableStateOf<BrowseTarget?>(null) }
    var queuePlaylistSongs by remember { mutableStateOf<List<Song>?>(null) }
    var queuePlaylistCompletion by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    // Which album or playlist the collection menu is open on, or null when it
    // is shut. One slot for every surface that can open it — the shelves on
    // three tabs, the search rows, the artist page's carousels, the release
    // page's own overflow — because only one of them can be held at a time.
    var browseActions by remember { mutableStateOf<BrowseTarget?>(null) }
    /** The card held to open [browseActions] — see [songMenuOrigin]. */
    var browseMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋯ [browseActions] was opened from — see [songMenuAnchor]. */
    var browseMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    /** Rename asked for from the menu, which hands it on to a sheet holding only the form. */
    var browseRenameInSheet by remember { mutableStateOf(false) }
    /** The playlist being rearranged, or null when the reorder page is shut. */
    var reorderTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    /** Its entries as YouTube has them now — fetched fresh when the sheet opens. */
    var reorderEntries by remember { mutableStateOf<UiState<List<Song>>>(UiState.Loading) }
    var reorderSaving by remember { mutableStateOf(false) }
    /** An album or playlist: lifted when it was a hold, else hung off the ⋯ that was tapped. */
    val openBrowseMenu: (BrowseTarget) -> Unit = { target ->
        browseMenuOrigin = LongPressOrigin.consume()
        browseMenuAnchor = MenuAnchor.consume()
        browseRenameInSheet = false
        browseActions = target
    }
    val autoplay by AppSettings.autoplay.collectAsStateWithLifecycle()
    val autoplayEnabled = autoplay
    // Set each time the search tab is tapped, which SearchScreen uses as a
    // signal to focus the input field.
    var searchFocusRequested by remember { mutableStateOf(false) }
    val searchFieldFocus = remember { FocusRequester() }
    // Invalidates an in-flight radio lookup when a later play request wins.
    var playRequestGeneration by remember { mutableIntStateOf(0) }
    // Starting radio from the item already playing must not replace that media
    // item just to add UI metadata. This temporary label covers that seed; all
    // following radio items carry radioName in their MediaItem extras.
    var activeRadioSeed by remember { mutableStateOf<Pair<String, String>?>(null) }

    // The modal player owns light status glyphs and its own contrast scrim.
    // Every other surface follows the theme; Replay's page and stories remain
    // dark artwork either way. So is the welcome, drawn over all of it.
    val onboardingComplete by AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    // Held through the slide away as well, so the glyphs don't turn dark over
    // the mesh while it is still on its way off the screen.
    val onboardingShown = remember { MutableTransitionState(!onboardingComplete) }
    onboardingShown.targetState = !onboardingComplete
    val onboardingVisible = onboardingShown.currentState || onboardingShown.targetState

    // ---- Navigation ----
    // One back stack for every page: the routes pushed over the tabs, and the
    // album / artist / playlist pages interleaved with them — see
    // [AppNavigator]. Whatever was opened last is what is on screen, and back
    // (the gesture or the bar's button alike) undoes exactly that.
    val navigator = viewModel.navigator
    val detailStack by viewModel.detailStack.collectAsStateWithLifecycle()
    val visibleEntry = navigator.visibleEntry(detailStack.size)
    val route = visibleEntry?.route
    val topDetail = detailStack.lastOrNull()
    val detail = topDetail?.takeIf { visibleEntry == null }
    // The reorder list lives on its playlist's page; leaving that page by any
    // route — Back, a tab, another page over it — puts the list away with it.
    LaunchedEffect(detail?.browseId) {
        if (reorderTarget?.browseId != detail?.browseId) reorderTarget = null
    }

    SystemBarIcons(
        dark = !darkTheme && !showNowPlaying && !onboardingVisible,
    )

    val homeState by viewModel.home.collectAsStateWithLifecycle()
    val dismissedHomeVideos by AppSettings.dismissedHomeVideoIds.collectAsStateWithLifecycle()
    val dismissedHomeChannels by AppSettings.dismissedHomeChannels.collectAsStateWithLifecycle()
    val visibleHomeState = remember(homeState, dismissedHomeVideos, dismissedHomeChannels) {
        when (val state = homeState) {
            is UiState.Success -> UiState.Success(
                com.music.bitchord.data.model.HomePersonalization.filterShelves(
                    shelves = state.data,
                    hiddenVideoIds = dismissedHomeVideos,
                    hiddenChannels = dismissedHomeChannels,
                ),
            )
            else -> state
        }
    }
    val homeLoadingMore by viewModel.homeLoadingMore.collectAsStateWithLifecycle()
    val shortsState by viewModel.shorts.collectAsStateWithLifecycle()
    val shortsInitialPage by viewModel.shortsInitialPage.collectAsStateWithLifecycle()
    val shortsFeedVersion by viewModel.shortsFeedVersion.collectAsStateWithLifecycle()
    val shortsLoadingMore by viewModel.shortsLoadingMore.collectAsStateWithLifecycle()
    val subscriptionsState by viewModel.subscriptions.collectAsStateWithLifecycle()
    val subscriptionsLoadingMore by viewModel.subscriptionsLoadingMore.collectAsStateWithLifecycle()
    val subscribedChannels by viewModel.subscribedChannels.collectAsStateWithLifecycle()
    var activeShort by remember { mutableStateOf<ShortVideo?>(null) }

    // The top bar's icon is the quiet, always-there nudge; this is the
    // once-per-launch popup version of the same news. `updateDialogShown`
    // rides out configuration changes on rememberSaveable so a rotation
    // doesn't bring it back — only a fresh launch does.
    var updateDialogShown by rememberSaveable { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    val updateAvailable by viewModel.updateAvailable.collectAsStateWithLifecycle()

    /**
     * The single gate both surfaces read, so the icon can't announce the update
     * a beat before the popup does — they're one piece of news, and staggering
     * them made the top bar look like it had caught something the app hadn't.
     */
    val updateNotice = updateAvailable

    LaunchedEffect(updateNotice) {
        if (updateNotice != null && !updateDialogShown) {
            updateDialogShown = true
            showUpdateDialog = true
        }
    }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val selectedChannelName by viewModel.selectedChannelName.collectAsStateWithLifecycle()
    val googleAccounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val historyState by viewModel.history.collectAsStateWithLifecycle()
    val watchLaterState by viewModel.watchLater.collectAsStateWithLifecycle()
    val watchLaterTotalCount by viewModel.watchLaterTotalCount.collectAsStateWithLifecycle()
    val watchLaterLoadingMore by viewModel.watchLaterLoadingMore.collectAsStateWithLifecycle()
    val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle()
    val likedVideosState by viewModel.likedVideos.collectAsStateWithLifecycle()
    val likedVideosTotalCount by viewModel.likedVideosTotalCount.collectAsStateWithLifecycle()
    val likedVideosLoadingMore by viewModel.likedVideosLoadingMore.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val searchSuggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val searchLoadingMore by viewModel.searchLoadingMore.collectAsStateWithLifecycle()
    val searchScrollReset by viewModel.searchScrollReset.collectAsStateWithLifecycle()
    val isReleaseDetail = detail != null && detail.type != BrowseType.ARTIST
    val detailSongSorts by AppSettings.detailSongSorts.collectAsStateWithLifecycle()
    val songSort = if (topDetail?.type == BrowseType.PLAYLIST) {
        SongSort.DEFAULT
    } else {
        topDetail?.browseId?.let { detailSongSorts[it] } ?: SongSort.DEFAULT
    }
    var songSortMenuOpen by remember { mutableStateOf(false) }
    var detailSearching by rememberSaveable(topDetail?.browseId) { mutableStateOf(false) }
    val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
    val likeStatusOf: (Song) -> LikeStatus = { song ->
        likeStatuses[song.videoId] ?: LikeStatus.INDIFFERENT
    }
    val toggleLikeOf: (Song) -> Unit = { song ->
        viewModel.toggleLike(song.videoId)
    }
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistsLoading by viewModel.playlistsLoading.collectAsStateWithLifecycle()
    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val savedCollections by Downloads.collections.collectAsStateWithLifecycle()
    val downloadIdFor: (String?) -> String? = { id ->
        id?.let { Downloads.recordIdOf(it) ?: it }?.takeIf { it in savedCollections }
    }
    LaunchedEffect(savedDownloads, savedCollections, topDetail?.browseId) {
        val openPage = topDetail ?: return@LaunchedEffect
        val open = openPage.browseId
        if (openPage.songs !is UiState.Loading &&
            (open == "local:downloads" || Downloads.recordIdOf(open) != null)
        ) {
            viewModel.reloadLocalDetail(open)
        }
    }
    val controller = rememberMediaController()
    var previousTabForShorts by remember { mutableIntStateOf(selectedTab) }
    LaunchedEffect(selectedTab) {
        if (previousTabForShorts == TAB_SHORTS && selectedTab != TAB_SHORTS &&
            activeShort != null && controller?.currentMediaItem?.mediaId == activeShort?.videoId
        ) {
            controller?.pause()
        }
        previousTabForShorts = selectedTab
    }
    val inPip by PipController.isInPip.collectAsStateWithLifecycle()
    val player = rememberPlayerState(controller, pollPosition = showNowPlaying || inPip)
    val activeWatchSongForCover = optimisticWatchSong?.takeIf {
        showNowPlaying && player.song?.videoId != it.videoId
    } ?: player.song
    val latestIsInActivityWatch by androidx.compose.runtime.rememberUpdatedState(
        activeWatchSongForCover?.isVideo == true,
    )
    val coveredByPlayer by remember {
        derivedStateOf {
            showNowPlaying && !latestIsInActivityWatch && playerDock.attached && playerDock.openFraction() >= 1f
        }
    }
    val queueUndo by QueueScreenUndo.notice.collectAsStateWithLifecycle()
    DisposableEffect(controller) {
        com.music.bitchord.ui.player.ShortsPlayerEngine.onPlaybackRequested = {
            MusicVideoEngine.pauseForExternalMedia()
            controller?.pause()
        }
        onDispose {
            com.music.bitchord.ui.player.ShortsPlayerEngine.onPlaybackRequested = null
        }
    }
    val videoAspect by MusicVideoEngine.aspect.collectAsStateWithLifecycle()
    DisposableEffect(controller, context) {
        val receiver = PictureInPictureHelper.createPipActionReceiver(
            onPlay = { controller?.play() },
            onPause = { controller?.pause() },
            onPrevious = { controller?.seekToPrevious() },
            onNext = { controller?.seekToNextMediaItem() },
            onBackground = { (context as? android.app.Activity)?.moveTaskToBack(true) },
            onReplay = {
                controller?.seekTo(0)
                controller?.play()
            },
        )
        ContextCompat.registerReceiver(
            context,
            receiver,
            PictureInPictureHelper.getPipIntentFilter(),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            try { context.unregisterReceiver(receiver) } catch (_: Throwable) {}
        }
    }
    // A resume in a party is performed on the instant the server schedules, not
    // when it was pressed, and nothing about the player moves in between — so
    // the transport spends that round trip drawn as though the tap never landed.
    // Folded into the buffering flag every play button already answers to, since
    // to a listener the two are the same fact: it is coming, wait.
    val playPauseBusy = player.isLoading
    var queueNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueNoticeId by remember { mutableIntStateOf(0) }
    var queueUndoNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    LaunchedEffect(queueUndo) {
        queueUndoNotice = queueUndo?.let { notice ->
            queueNoticeId += 1
            QueueActionNotice(queueNoticeId, notice.message)
        }
    }
    val showQueueNotice: (String) -> Unit = { message ->
        queueNoticeId += 1
        queueNotice = QueueActionNotice(queueNoticeId, message)
    }
    val toggleWatchLaterWithNotice: (Song) -> Unit = { target ->
        viewModel.toggleWatchLater(target) { added, ok ->
            val msg = when {
                !ok -> context.getString(R.string.failed)
                added -> "Saved to Watch later"
                else -> "Removed from Watch later"
            }
            showQueueNotice(msg)
        }
    }
    LaunchedEffect(queueNotice?.id) {
        val shown = queueNotice ?: return@LaunchedEffect
        delay(3_000)
        if (queueNotice?.id == shown.id) queueNotice = null
    }
    val botBlocked by com.music.bitchord.data.innertube.MorpheStreamResolver.lastBotBlocked.collectAsStateWithLifecycle()
    LaunchedEffect(botBlocked, signedIn) {
        if (botBlocked && !signedIn) {
            showQueueNotice("YouTube blocked anonymous playback — sign in with Google")
        }
    }

    val togglePlayPause: () -> Unit = {
        controller?.let { c ->
            if (c.isPlaying) {
                c.pause()
            } else {
                if (c.isCurrentMediaItemLive) {
                    c.seekToDefaultPosition(c.currentMediaItemIndex)
                } else if (c.playbackState == Player.STATE_ENDED) {
                    c.seekTo(0L)
                }
                c.play()
            }
        }
    }
    val shuffleEnabled by QueueShuffle.enabled.collectAsStateWithLifecycle()

    val homeListState = rememberLazyListState()
    val shortsGridState = rememberLazyGridState()
    val subscriptionsListState = rememberLazyListState()
    val youListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val watchLaterListState = rememberLazyListState()
    val likedVideosListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val currentListState = when {
        route == AppRoute.Search -> searchListState
        selectedTab == TAB_HOME -> homeListState
        selectedTab == TAB_SUBSCRIPTIONS -> subscriptionsListState
        else -> youListState
    }

    // Pull-to-refresh: the drag lives with the feed, but the indicator is the
    // line under the top bar, so the state has to be visible to both.
    val homePull = rememberPullToRefreshState()
    val shortsPull = rememberPullToRefreshState()
    val subscriptionsPull = rememberPullToRefreshState()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val currentFeed = when {
        route != null || detail != null -> null
        selectedTab == TAB_HOME -> MainViewModel.Feed.HOME
        selectedTab == TAB_SHORTS -> MainViewModel.Feed.SHORTS
        selectedTab == TAB_SUBSCRIPTIONS -> MainViewModel.Feed.SUBSCRIPTIONS
        else -> null
    }
    LaunchedEffect(currentFeed) {
        if (currentFeed == MainViewModel.Feed.SHORTS) viewModel.onShortsShown()
    }
    LaunchedEffect(currentFeed, signedIn, account) {
        if (currentFeed == MainViewModel.Feed.SUBSCRIPTIONS) viewModel.onSubscriptionsShown()
    }

    val currentPull = when (currentFeed) {
        MainViewModel.Feed.HOME -> homePull
        MainViewModel.Feed.SHORTS -> shortsPull
        MainViewModel.Feed.SUBSCRIPTIONS -> subscriptionsPull
        else -> null
    }
    val scrolled by remember(currentListState) {
        derivedStateOf {
            currentListState.firstVisibleItemIndex > 0 ||
                currentListState.firstVisibleItemScrollOffset > 24
        }
    }

    // A pushed album/artist/playlist page has a large header of its own — the
    // sleeve, or an artist's photo running edge to edge — which owns the title
    // until it is scrolled away, exactly as a tab's big heading does. The state
    // is hoisted because the bar lives beside that page rather than inside it,
    // and is rebuilt per page: pushing a second one must not inherit the
    // first's scroll offset.
    val detailListStates = remember { mutableMapOf<String, LazyListState>() }
    val detailListState = topDetail?.browseId?.let { browseId ->
        detailListStates.getOrPut(browseId) { LazyListState() }
    } ?: remember { LazyListState() }
    LaunchedEffect(detailStack.map { it.browseId }) {
        val open = detailStack.mapTo(HashSet()) { it.browseId }
        detailListStates.keys.retainAll(open)
    }
    val pageStates = rememberSaveableStateHolder()
    val pageKeysSeen = remember { mutableSetOf<String>() }
    val livePageKeys = navigator.entries.map { AppDestination.Route(it).key } +
        detailStack.map { AppDestination.Release(it.browseId).key }
    LaunchedEffect(livePageKeys) {
        val gone = pageKeysSeen.filter { it !in livePageKeys }
        gone.forEach(pageStates::removeState)
        pageKeysSeen.removeAll(gone.toSet())
    }
    val detailTitleDrop = with(LocalDensity.current) { DETAIL_TITLE_DROP.toPx() }
    val detailScrolled by remember(detailListState, detailTitleDrop) {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > 0 ||
                detailListState.firstVisibleItemScrollOffset > detailTitleDrop
        }
    }

    // Held, not rebuilt. `listOf` hands back a new instance on every pass, and a
    // List is not a type the compiler can call stable, so under strong skipping
    // the bar this is handed to compares it by identity, never matches, and so
    // can never skip. This composable re-runs on every frame of a scroll — it
    // reads [scrolled] — which made the whole floating bar, both of its states
    // and every glass surface on them recompose once per frame for the length of
    // a fold. Keyed on the labels so a locale change still rebuilds it.
    val homeLabel = stringResource(R.string.home)
    val searchLabel = stringResource(R.string.search)
    val historyLabel = stringResource(R.string.history)
    val queueLabel = stringResource(R.string.queue)
    val sharedLinkLabel = stringResource(R.string.shared_link)
    val tabs = remember(homeLabel) {
        listOf(
            BottomTab(homeLabel, BitChordIcons.Home),
            BottomTab("Shorts", Icons.Rounded.SmartDisplay),
            BottomTab("Subscriptions", Icons.Rounded.Subscriptions),
            BottomTab("You", Icons.Rounded.AccountCircle),
        )
    }

    val scope = rememberCoroutineScope()

    fun playFrom(
        songs: List<Song>,
        index: Int,
        source: QueueSource,
        boundedContext: Boolean = false,
        continuationToken: String? = null,
    ) {
        if (songs.isEmpty()) return
        playRequestGeneration++
        activeRadioSeed = null
        val firstSelected = songs.getOrNull(index)
        if (firstSelected?.isVideo == true) {
            MusicVideoEngine.prewarmForVideo(context, firstSelected.videoId)
        }
        scope.launch {
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex

            val boundedSong = songs.getOrNull(index)
            optimisticWatchSong = if (boundedSong?.isVideo == true) boundedSong else null
            if (boundedSong?.isVideo == true) {
                com.music.bitchord.data.LocalWatchHistory.record(boundedSong)
                YtMusicRepository.invalidateHistoryCache()
            }
            val bounded = boundedContext || songs.size > BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT
            if (bounded) {
                c.playBoundedContext(songs, index, source, continuationToken)
            } else {
                val result = QueueCoordinator.buildContextQueue(
                    currentTimeline = currentTimeline,
                    currentIndex = currentIndex,
                    newContextSongs = songs,
                    selectedIndex = index,
                    contextSource = source,
                )
                c.playSongs(result.timeline, result.startIndex)
            }
            // Expand the Watch player smoothly when starting a video.
            if (songs.getOrNull(index)?.isVideo == true && !showNowPlaying) {
                if (reducePlayerMotion) showNowPlaying = true else playerSheetMotion.open()
            }
        }
    }
    // Kept for entry points whose rows already carry their origin (notably a
    // collection action fetched before this callback). The explicit wrappers
    // below are preferred because a track's album is not necessarily where it
    // was played from.
    val play: (List<Song>, Int) -> Unit = { songs, index ->
        val first = songs.getOrNull(index)
        val source = QueueSource(
            title = first?.playbackSource ?: first?.albumName ?: queueLabel,
            type = first?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            id = first?.playbackSourceId,
        )
        playFrom(songs, index, source)
    }
    LaunchedEffect(player.song?.videoId, showNowPlaying) {
        if (!showNowPlaying || player.song?.videoId == optimisticWatchSong?.videoId) {
            optimisticWatchSong = null
        }
        if (activeRadioSeed?.first != player.song?.videoId) activeRadioSeed = null
    }

    /**
     * A song picked on its own — off a home card or a search hit — starts a
     * station rather than queueing the list it was shown in. Searching
     * "Perfect" and tapping the top hit otherwise queues twenty covers and
     * remixes of the same song. Album, artist and playlist pages keep [play],
     * where the surrounding list *is* the thing the user asked for.
     */
    val playRadio: (Song, QueueSource) -> Unit = { song, source ->
        playRequestGeneration++
        activeRadioSeed = null
        if (song.isVideo) {
            MusicVideoEngine.prewarmForVideo(context, song.videoId)
        }
        scope.launch {
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex
            val oneOffQueue = QueueCoordinator.buildOneOffQueue(
                currentTimeline = currentTimeline,
                currentIndex = currentIndex,
                tappedSong = song,
                source = source,
            )
            optimisticWatchSong = if (song.isVideo) song else null
            if (song.isVideo) {
                com.music.bitchord.data.LocalWatchHistory.record(song)
                YtMusicRepository.invalidateHistoryCache()
            }
            c.playSongs(oneOffQueue, 0)
            if (song.isVideo && !showNowPlaying) {
                if (reducePlayerMotion) showNowPlaying = true else playerSheetMotion.open()
            }
        }
    }

    /** Plays a Short in the isolated [ShortsPlayerEngine] without creating or touching any Mini Player. */
    val playShortInPlace: (ShortVideo) -> Unit = { incoming ->
        // Keep already-enriched metadata when the pager re-emits the stub row
        // (e.g. after background feed append or pagination changes shorts.size).
        val prev = activeShort
        val short = if (prev != null && prev.videoId == incoming.videoId) {
            val resolvedName = when {
                incoming.channelName.isNotBlank() && !incoming.channelName.startsWith("@") -> incoming.channelName
                prev.channelName.isNotBlank() && !prev.channelName.startsWith("@") -> prev.channelName
                else -> incoming.channelName.ifBlank { prev.channelName }
            }
            incoming.copy(
                title = incoming.title.ifBlank { prev.title },
                channelName = resolvedName,
                channelId = incoming.channelId ?: prev.channelId,
                channelAvatarUrl = incoming.channelAvatarUrl ?: prev.channelAvatarUrl,
                description = incoming.description ?: prev.description,
                likeCountText = incoming.likeCountText ?: prev.likeCountText,
                likedCountText = incoming.likedCountText ?: prev.likedCountText,
                commentCountText = incoming.commentCountText ?: prev.commentCountText,
                channels = incoming.channels.ifEmpty { prev.channels },
            )
        } else {
            incoming
        }
        activeShort = short
        com.music.bitchord.data.LocalWatchHistory.record(short.toSong())
        YtMusicRepository.invalidateHistoryCache()
        MusicVideoEngine.pauseForExternalMedia()
        controller?.pause()
        com.music.bitchord.ui.player.ShortsPlayerEngine.play(context, short.videoId)
    }

    /**
     * Starts the explicit station offered by every song overflow menu.
     *
     * The related tracks come from YouTube Music's own RDAMVM watch queue.
     * Loading happens before the player is touched so a failed request cannot
     * destroy the queue already playing. Once ready, the whole old queue is
     * replaced in one Media3 operation.
     */
    val startRadio: (Song) -> Unit = { song ->
        val originalController = controller
        if (originalController != null) {
            val request = ++playRequestGeneration
            // Ignore AutoPlay's tail: it may legitimately grow while the
            // request is in flight and does not mean the listener chose a
            // different queue. A new album/song queue does.
            val originalManualQueue = (0 until originalController.mediaItemCount)
                .map { originalController.getMediaItemAt(it) }
                .filterNot { it.fromAutoplay }
                .map { it.mediaId }
            scope.launch {
                val seed = song.copy(
                    radioName = song.title,
                    playbackSource = song.title,
                    playbackSourceType = PlaybackSourceType.SHARED_LINK,
                    playbackSourceId = song.videoId,
                )
                val related = loadAutoplayTracks(
                    existing = listOf(seed),
                    seedSong = seed,
                    limit = INITIAL_RADIO_TRACKS,
                ).getOrElse {
                    if (request == playRequestGeneration) {
                        Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                if (related.isEmpty()) {
                    if (request == playRequestGeneration) {
                        Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                val activeController = controller
                val activeManualQueue = (0 until activeController.mediaItemCount)
                    .map { activeController.getMediaItemAt(it) }
                    .filterNot { it.fromAutoplay }
                    .map { it.mediaId }
                if (request != playRequestGeneration || activeManualQueue != originalManualQueue) {
                    return@launch
                }
                // Cancel any armed crossfade/AutoPlay work and erase the old
                // cold-start snapshot before the visible queue is replaced.
                activeController.beginRadioQueue()
                val currentIndex = activeController.currentMediaItemIndex
                val currentItem = activeController.currentMediaItem
                if (currentIndex >= 0 && currentItem?.mediaId == song.videoId) {
                    // Keep the current MediaItem itself untouched. Replacing it,
                    // even with the same song, reparses the source at position
                    // zero and audibly stops/restarts the track.
                    // Station first, old tail after: removing first leaves the
                    // current track briefly last, and AutoPlay answers that by
                    // appending this same radio a second time.
                    activeController.addMediaItems(currentIndex + 1, related.map { it.toMediaItem() })
                    val oldTail = currentIndex + 1 + related.size
                    if (oldTail < activeController.mediaItemCount) {
                        activeController.removeMediaItems(oldTail, activeController.mediaItemCount)
                    }
                    if (currentIndex > 0) activeController.removeMediaItems(0, currentIndex)
                    activeRadioSeed = song.videoId to song.title
                } else {
                    activeRadioSeed = null
                    activeController.playSongs(listOf(seed) + related, 0)
                }
                // Make this station — never the queue from before it — what a
                // fresh process restores, even if it is killed immediately.
                activeController.commitRadioQueue()
                Toast.makeText(
                    context,
                    context.getString(R.string.radio_started, song.title),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val addToQueue: (Song) -> Unit = { song ->
        scope.launch {
            // The end of what the user queued, not the end of the queue: a song
            // asked for by name outranks whatever AutoPlay lined up behind it.
            controller?.let {
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = false,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_added_to_queue))
            }
        }
    }
    val playNext: (Song) -> Unit = { song ->
        scope.launch {
            controller?.let {
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = true,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_will_play_next))
            }
        }
    }
    val onSongSwipe: (Song) -> Unit = { song ->
        if (AppSettings.swipeToPlayNext.value) playNext(song) else addToQueue(song)
    }

    /**
     * Opens an artist or release page given its browse id — or, failing that,
     * its name.
     *
     * Replay's charts are the reason this exists. An artist there is counted by
     * *name*, because a name is the only thing every track carries: a browse id
     * rides along only when the row that queued the track happened to have one,
     * which for a home-feed card or an AutoPlay suggestion it does not. So half
     * the rows on a chart would have nothing to open, and a row that does
     * nothing when tapped is worse than a row that isn't tappable — it reads as
     * the app having failed rather than as the app not offering.
     *
     * Searching for the name is what the user would do next anyway, and it is
     * what the app already does to find a video's catalogue release (see
     * [YtMusicRepository.resolveAudio]). A search that finds nothing says so,
     * which is at least an answer.
     */
    fun openByName(
        browseId: String?,
        name: String,
        subtitle: String?,
        type: BrowseType,
        artwork: String? = null,
    ) {
        if (browseId != null) {
            val credit = subtitle ?: context.getString(
                if (type == BrowseType.ARTIST) R.string.artist else R.string.album,
            )
            viewModel.openDetail(browseId, name, credit, artwork, type)
            return
        }
        scope.launch {
            val filter = if (type == BrowseType.ARTIST) {
                SearchFilter.ARTISTS
            } else {
                SearchFilter.ALBUMS
            }
            val query = listOfNotNull(name, subtitle).joinToString(" ")
            val hit = YtMusicRepository.search(query, filter).getOrNull()
                ?.filterIsInstance<SearchResult.Browse>()
                ?.firstOrNull()
                ?.item
            if (hit == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.couldnt_find, name),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                viewModel.openDetail(
                    hit.browseId,
                    hit.title,
                    hit.subtitle,
                    hit.thumbnailUrl ?: artwork,
                    hit.type,
                )
            }
        }
    }

    /**
     * A whole album, playlist or library list onto the queue in one go.
     *
     * [next] picks which of the two positions the single-track menu already
     * offers it lands in — straight after the current track, or behind
     * everything else the user queued but still ahead of AutoPlay (see
     * [addToQueue]). The list keeps its own running order either way: this
     * *adds* a release, it doesn't start one, so [QueueShuffle] has no say here.
     *
     * There is usually nothing on screen to show for it — the queue panel is
     * shut, the current track carries on — so the count is said out loud, the
     * same way a batch download is.
     */
    val queueSongs: (List<Song>, Boolean) -> Unit = { songs, next ->
        if (songs.isNotEmpty()) {
            scope.launch {
                val c = controller
                if (c == null || c.mediaItemCount == 0) {
                    // Nothing to queue behind. "Add to queue" on a silent
                    // player can only mean start here — and adding without
                    // preparing would leave the list sitting in a player that
                    // never gets round to it.
                    play(songs, 0)
                } else {
                    val toAdd = songs
                    val timeline = player.queue.takeIf { q -> q.size == c.mediaItemCount }
                        ?: (0 until c.mediaItemCount).map { idx -> c.getMediaItemAt(idx).toSong() }
                    val at = QueueCoordinator.findUserQueueInsertionIndex(
                        timeline = timeline,
                        currentIndex = c.currentMediaItemIndex,
                        isNext = next,
                    )
                    val current = c.currentMediaItem?.toSong()
                    c.addMediaItems(
                        at,
                        toAdd.map {
                            it.copy(
                                radioName = current?.radioName,
                                playbackSource = current?.playbackSource ?: queueLabel,
                                playbackSourceType = current?.playbackSourceType
                                    ?: PlaybackSourceType.QUEUE,
                                playbackSourceId = current?.playbackSourceId,
                            ).asQueueEntry(QueueTier.USER_QUEUE).toMediaItem()
                        },
                    )
                    val message = context.resources.getQuantityString(
                        if (next) R.plurals.songs_will_play_next else R.plurals.songs_added_to_queue,
                        toAdd.size,
                        toAdd.size,
                    )
                    showQueueNotice(message)
                }
            }
        }
    }
    val addSongsToQueue: (List<Song>) -> Unit = { songs -> queueSongs(songs, false) }
    val playSongsNext: (List<Song>) -> Unit = { songs -> queueSongs(songs, true) }

    // ---- Links from outside the app ----

    /**
     * A YouTube Music link tapped elsewhere on the device, a link shared into
     * BitChord, or "play something" said to the assistant — see [MusicLink].
     *
     * Keyed on the controller as well as the request, because a link is as
     * often as not what cold-starts the app: the session it has to play into is
     * still connecting the first time this runs, and returning empty-handed
     * without spending the request is what lets the second run serve it.
     */
    val openShortInPlayer: (ShortVideo) -> Unit = { short ->
        val returnTo = selectedTab to navigator.entries.map { it.route }
        dismissPlayer()
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            shortsReturnState = returnTo
            viewModel.openShortWithFeed(short)
            navigator.clear()
            selectedTab = TAB_SHORTS
            mainTabPagerState.requestScrollToPage(TAB_SHORTS)
        }
    }

    val linkRequest by MusicLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(linkRequest, controller) {
        val request = linkRequest ?: return@LaunchedEffect
        // Shorts links never need the audio MediaSession controller, so route
        // them immediately on cold start without waiting for service binding.
        if (request is LinkRequest.Track && request.isShort) {
            openShortInPlayer(
                ShortVideo(
                    videoId = request.videoId,
                    title = "",
                    channelName = "",
                    thumbnailUrl = "https://i.ytimg.com/vi/${request.videoId}/frame0.jpg",
                ),
            )
            MusicLink.handled()
            return@LaunchedEffect
        }
        // Nothing else here can be served without somewhere to play it — even the
        // branches that only push a page are a beat away from a tap on one of
        // its rows, and half-serving a request would spend it.
        val session = controller ?: return@LaunchedEffect
        when (request) {
            is LinkRequest.Track -> {
                val song = YtMusicRepository.resolvePlayableLink(
                    request.videoId,
                    preferVideo = request.isVideoHost,
                ).getOrNull()
                if (song == null) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.couldnt_open_link),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    // A link is one song or video named on purpose, which is
                    // exactly the case [playRadio] exists for: play it and let
                    // AutoPlay carry on, rather than queueing around it.
                    val playable = if (request.isVideoHost) song.copy(isVideo = true) else song
                    playRadio(
                        playable,
                        QueueSource(sharedLinkLabel, PlaybackSourceType.SHARED_LINK, playable.videoId),
                    )
                }
            }
            is LinkRequest.Page -> {
                val resolvedId = if (request.browseId.startsWith("/")) {
                    YtMusicRepository.resolveBrowseId(request.browseId).getOrNull()
                } else {
                    request.browseId
                }
                if (resolvedId.isNullOrBlank()) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.couldnt_open_link),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    dismissPlayer()
                    // Titled by the page itself once it lands — a link carries a
                    // browse id and nothing else. See MainViewModel.openDetail.
                    viewModel.openDetail(resolvedId, title = "")
                }
            }
            is LinkRequest.Search -> {
                val resolved = if (!request.play) null else {
                    MusicLink.resolveVoiceSearch(request.query, request.voice)
                }
                val songs = resolved?.songs.orEmpty()
                if (resolved?.collectionTitle != null && songs.isNotEmpty()) {
                    playFrom(
                        songs,
                        0,
                        QueueSource(resolved.collectionTitle, PlaybackSourceType.SEARCH),
                    )
                } else {
                    val top = songs.firstOrNull()
                    if (top != null) {
                        playRadio(top, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                    } else {
                        // Either the link was a search to look at, or "play X"
                        // found nothing to start — and the results are a better
                        // answer to a spoken request than silence is.
                        dismissPlayer()
                        navigator.reset(AppRoute.Search)
                        viewModel.searchFor(request.query)
                    }
                }
            }
            // "Play music", nothing named. The playback service restores its
            // bounded queue before the controller connects, so this resumes
            // both a live session and one recovered after process death.
            LinkRequest.Resume -> if (session.mediaItemCount > 0) session.play()
        }
        MusicLink.handled()
    }

    // ---- Album / playlist menu ----

    /**
     * Holding an album or playlist card, wherever one is drawn.
     *
     * Artists are left out. An artist page is a selection of their work rather
     * than a running order, and "add Radiohead to the queue" has no answer that
     * isn't a guess — so holding an artist card does nothing, as it did before.
     */
    val onBrowseLongPress: (ShelfItem) -> Unit = { item ->
        val id = item.browseId
        val type = id?.let { viewModel.browseTypeOf(it) }
        if (id != null && type != BrowseType.ARTIST) {
            openBrowseMenu(
                BrowseTarget(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = type ?: BrowseType.OTHER,
                    downloadId = downloadIdFor(id),
                ),
            )
        }
    }

    /**
     * The track a song card stands for, or null if the card is a collection.
     *
     * The card's own subtitle is billed as "Song • Chelsea Wolfe"; only the
     * credit belongs in the field the player, mini player and everything
     * downstream read.
     */
    val shelfSong: (ShelfItem) -> Song? = { item ->
        item.videoId?.let { videoId ->
            Song(
                videoId = videoId,
                title = item.title,
                artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                thumbnailUrl = item.thumbnailUrl,
                durationText = item.durationText,
                artistId = item.channelId,
                isVideo = item.isVideo,
                channelAvatarUrl = item.channelAvatarUrl,
                feedbackToken = item.feedbackToken,
                channelFeedbackToken = item.channelFeedbackToken,
            )
        }
    }

    /** Loads and starts a YouTube Mix playlist so Up Next stays scoped strictly to that Mix. */
    val playMix: (ShelfItem, String) -> Unit = { item, shelfTitle ->
        val browseId = item.browseId
        val tappedSong = shelfSong(item)
        if (browseId.isNullOrBlank()) {
            tappedSong?.let { playRadio(it, QueueSource(shelfTitle, PlaybackSourceType.HOME)) }
        } else {
            val request = ++playRequestGeneration
            activeRadioSeed = null
            tappedSong?.takeIf { it.isVideo }?.let { seed ->
                optimisticWatchSong = seed.copy(
                    playbackSource = item.title,
                    playbackSourceType = PlaybackSourceType.BROWSE,
                    playbackSourceId = browseId,
                )
                MusicVideoEngine.prewarmForVideo(context, seed.videoId)
                if (!showNowPlaying) {
                    if (reducePlayerMotion) showNowPlaying = true else playerSheetMotion.open()
                }
            }
            scope.launch {
                val mixSongs = YtMusicRepository.browseSongs(browseId, seedVideoId = tappedSong?.videoId)
                    .getOrNull()?.songs.orEmpty()
                if (playRequestGeneration != request) return@launch
                if (mixSongs.isNotEmpty()) {
                    val foundIndex = tappedSong?.videoId?.let { id ->
                        mixSongs.indexOfFirst { it.videoId == id }
                    }?.takeIf { it >= 0 }
                    val orderedSongs = if (foundIndex == null && tappedSong != null) {
                        listOf(
                            tappedSong.copy(
                                playbackSource = item.title,
                                playbackSourceType = PlaybackSourceType.BROWSE,
                                playbackSourceId = browseId,
                            ),
                        ) + mixSongs
                    } else {
                        mixSongs
                    }
                    val startIndex = foundIndex ?: 0
                    playFrom(
                        orderedSongs,
                        startIndex,
                        QueueSource(item.title.ifBlank { shelfTitle }, PlaybackSourceType.BROWSE, browseId),
                        boundedContext = true,
                    )
                } else if (tappedSong != null) {
                    playRadio(
                        tappedSong.copy(
                            playbackSource = item.title,
                            playbackSourceType = PlaybackSourceType.BROWSE,
                            playbackSourceId = browseId,
                        ),
                        QueueSource(item.title.ifBlank { shelfTitle }, PlaybackSourceType.BROWSE, browseId),
                    )
                } else {
                    viewModel.openDetail(
                        browseId = browseId,
                        title = item.title,
                        subtitle = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        type = BrowseType.PLAYLIST,
                    )
                }
            }
        }
    }

    /**
     * Holding a card on a feed whose shelves mix tracks with collections —
     * Quick picks and Recently played are songs, Listen again is either.
     *
     * [onBrowseLongPress] alone answered only half of them: a track card
     * carries a videoId and no browse id, so holding one fell through its
     * null check and nothing opened. Dispatched on the same test as the tap
     * below, so a card that plays a song offers the track menu and a card that
     * opens a page offers the album / playlist one.
     */
    val onShelfLongPress: (ShelfItem) -> Unit = { item ->
        val song = shelfSong(item)
        if (song != null) openSongMenu(song) else onBrowseLongPress(item)
    }

    /**
     * Hands [action] the target's whole track list.
     *
     * A card has no tracks behind it — its page was never opened — so the
     * listing is fetched first, all of it, and the menu that asked has already
     * closed by the time it lands. A release page's overflow passes the rows it
     * is already showing and this is immediate.
     *
     * Album rows arrive with no album name of their own, the same way they do on
     * the page (see `withAlbum` below), so the title is stamped on here too —
     * otherwise a track queued from an album card reaches the player and the
     * download folder with nothing to file it under.
     */
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit = { target, action ->
        val stamp: (List<Song>) -> Unit = { songs ->
            action(
                songs.map { song ->
                    song.copy(
                        albumName = if (target.type == BrowseType.ALBUM) {
                            song.albumName ?: target.title
                        } else {
                            song.albumName
                        },
                        playbackSource = target.title,
                        playbackSourceType = PlaybackSourceType.BROWSE,
                        playbackSourceId = target.browseId,
                    )
                },
            )
        }
        when {
            target.songs.isNotEmpty() -> stamp(target.songs)
            target.browseId == null ->
                Toast.makeText(context, context.getString(R.string.no_tracks_here), Toast.LENGTH_SHORT).show()
            else -> viewModel.collectSongs(target.browseId, target.thumbnailUrl) { result ->
                result.fold(
                    onSuccess = stamp,
                    onFailure = {
                        val message = it.message ?: context.getString(R.string.couldnt_load_tracks)
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    // ---- Downloads ----
    // Two permissions, and never both on one device: writing to the shared
    // Music folder needs storage access below API 29 and none at all from
    // 29 on, where MediaStore grants an app its own rows; notifications are
    // only asked for from API 33. So the branches below are mutually exclusive
    // by SDK level, and nothing here can stack two dialogs on each other.
    var downloadPending by remember { mutableStateOf<List<Song>>(emptyList()) }
    /**
     * What the pending batch was asked for as, held alongside it for the same
     * reason: the storage-permission dialog is a round trip through another
     * process, and the release has to survive it or a whole album granted
     * permission arrives as forty loose tracks.
     */
    var downloadPendingFrom by remember { mutableStateOf<DownloadTarget?>(null) }
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Refusing costs the progress notification, not the download. */ }
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val songs = downloadPending
        val from = downloadPendingFrom
        downloadPending = emptyList()
        downloadPendingFrom = null
        when {
            songs.isEmpty() -> Unit
            granted -> {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
            // The one case where refusing is fatal: below API 29 there is no
            // other way to reach the Music folder.
            else -> Toast
                .makeText(context, context.getString(R.string.storage_required_save), Toast.LENGTH_SHORT)
                .show()
        }
    }
    val startDownload: (List<Song>, DownloadTarget?) -> Unit = { requested, from ->
        val saved = Downloads.saved.value
        // Already on disk, and already queued or running: neither needs asking
        // again. What's left is what a tap on "Download" actually means.
        //
        // The release's cover is stamped onto any row that hasn't got one, as a
        // last check before the tap becomes a file.
        //
        // An album page bills its artwork once, in the header — its track rows
        // carry no thumbnail at all, see [InnertubeParser.parseResponsiveListItem]
        // — and a row that reaches [MediaTagger.artworkFor] with a null url is a
        // track saved with no cover in the file and none in [SavedSongMetadata]
        // either, so nothing downstream can draw one afterwards.
        // `MainViewModel.withArtwork` normally fills those in as a page loads and
        // covers the usual route here; this is the backstop for a list that
        // reached this function some other way, and it is worth having precisely
        // because the failure is silent and permanent — the file is written
        // without a cover, and re-downloading adopts the untagged copy rather
        // than replacing it.
        val songs = requested
            .filter { it.videoId !in saved }
            .map { song ->
                val cover = from?.thumbnailUrl
                if (song.thumbnailUrl.isNullOrBlank() && !cover.isNullOrBlank()) {
                    song.copy(thumbnailUrl = cover)
                } else {
                    song
                }
            }
        // Asked here as well as inside [Downloads.enqueue] — not instead of it.
        // Enqueue is the invariant and has to refuse whoever calls it, including
        // the storage-permission continuation below, which resumes long enough
        // after this check for the connection to have changed under it. This is
        // the one place that knows the tap was for forty tracks and can say so
        // once, rather than leaving forty identical failed rows to be read.
        // A copy out of the song cache spends no data, so Wi-Fi only does not
        // refuse a batch that has one — [Downloads.enqueue] still refuses the
        // tracks in it that would need the network.
        val blocked = songs.isNotEmpty() && !AppSettings.downloadsAllowedNow &&
            songs.none { Downloads.servableFromCache(it.videoId) }
        if (songs.isNotEmpty() && !blocked) {
            val needsStorage = AppSettings.exportDownloads.value && DownloadStore.needsLegacyPermission() &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED

            // Asked for here rather than at launch because here is where it means
            // something: a download is the first thing this app does that the user
            // is expected to walk away from.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            if (needsStorage) {
                downloadPending = songs
                downloadPendingFrom = from
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
        }
        // Recorded for everything that was asked for, not just what still has to
        // be fetched: a release whose tracks are already on the device is still
        // that release, and the point of the record is to group them. Skipped
        // only when the whole batch was refused, since then there will be
        // nothing on disk for it to group.
        if (from != null && !blocked) {
            Downloads.rememberCollection(from, requested)
            // A collection cover is not part of any audio file. Cache the
            // header image separately so its Downloads card still has artwork
            // with no connection, then atomically replace the remote URL in
            // the persisted collection record.
            if (!from.thumbnailUrl.isNullOrBlank()) {
                scope.launch(Dispatchers.IO) {
                    MediaTagger.cacheArtwork(context.applicationContext, from.thumbnailUrl)
                        ?.let { Downloads.rememberCollectionArtwork(from.id, it) }
                }
            }
        }
        when {
            // The row's own icon reports a queued download, so a single tap
            // normally needs no toast — but a refused one leaves the row exactly
            // as it was, and a button that visibly does nothing is worse than a
            // long message. So this one is said whatever the count.
            blocked -> Toast.makeText(
                context,
                context.getString(R.string.wifi_only_download_refusal),
                Toast.LENGTH_LONG,
            ).show()
            requested.size > 1 -> {
                val message = if (songs.isEmpty()) {
                    context.getString(R.string.already_downloaded)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.downloading_song_count,
                        songs.size,
                        songs.size,
                    )
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    /**
     * One track on its own, which is never a release.
     *
     * A track reached through AutoPlay or a radio queue often has no duration
     * string at all — YouTube's watch-queue rows don't always send
     * `lengthText` — while the player itself knows exactly how long the same
     * track runs once it has loaded. Backfilled from there when it's the song
     * on screen, so downloading it isn't handed a duration of zero and
     * silently skipped for lyrics — see [LyricsTag.forTrack].
     */
    val downloadSong: (Song) -> Unit = { song ->
        val withDuration = if (song.durationMillis() <= 0L &&
            player.song?.videoId == song.videoId && player.durationMs > 0L
        ) {
            song.copy(durationText = com.music.bitchord.data.model.formatDurationMillis(player.durationMs))
        } else {
            song
        }
        startDownload(listOf(withDuration), null)
    }

    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { songs, action ->
        try {
            when (action) {
                QueueBulkAction.PLAYLIST -> if (queuePlaylistSongs != null) false else {
                    val completion = CompletableDeferred<Boolean>()
                    queuePlaylistCompletion = completion
                    queuePlaylistSongs = songs
                    try {
                        completion.await()
                    } finally {
                        if (queuePlaylistCompletion === completion) {
                            queuePlaylistCompletion = null
                            queuePlaylistSongs = null
                        }
                    }
                }
                QueueBulkAction.DOWNLOAD -> {
                    val requested = songs.filter { it.localUri == null }.distinctBy { it.videoId }
                    if (requested.isEmpty()) {
                        showQueueNotice(context.getString(R.string.already_downloaded))
                    } else startDownload(requested, null)
                    true
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(context, R.string.failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    // Content padding leaves room for the frosted bar above and the tab bar
    // (plus mini player) below, so nothing is ever trapped under the glass.
    //
    // The top is measured off the bar rather than guessed at: the bar is pinned
    // under the status bar inset, and that inset varies by device and by window,
    // so a fixed number only ever lines up on the one device it was picked on.
    // See [topBarContentPadding].
    val listPadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = if (player.song != null) 210.dp else 140.dp,
    )

    // What colour the page currently under the bars is. The fades either end
    // of the screen are flat colour wherever their blur has least to say, so
    // handing them the theme's background puts a black band on a page that is
    // washed in an artwork's colour instead. Off a detail page this resolves
    // to the theme's background anyway, which is exactly right there.
    //
    // An artist page is coloured from Apple's art when it has some, so this has
    // to read the same source the page does or the bars stay the YouTube photo's
    // colour while the page beneath them has moved on.
    val isTopDetailYouTubeChannel = topDetail != null &&
        topDetail.type == BrowseType.ARTIST && (
            topDetail.browseId.startsWith("UC") ||
                topDetail.bannerUrl != null ||
                topDetail.channelHandle != null ||
                (topDetail.songs as? UiState.Success)?.data?.any { it.isVideo } == true
            )
    val detailPalette = rememberArtworkPalette(
        imageUrl = topDetail?.thumbnailUrl,
        fallbackImageUrl = if (isTopDetailYouTubeChannel) topDetail.bannerUrl else null,
        preferEdgeHue = topDetail?.type == BrowseType.ARTIST && !isTopDetailYouTubeChannel,
    )

    // ---- The track in the player ----
    // Whatever started this track knew its title and its artwork, but rarely
    // which album or artist page it belongs to. Fill that in while the player
    // is actually up — when the sheet is raised, so playing an album from the
    // mini player still costs nothing.
    val playerShowing = showNowPlaying
    var links by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(player.song?.videoId, playerShowing) {
        links = null
        linksLoading = false
        if (!playerShowing) return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        if (current.isVideo) return@LaunchedEffect
        if (current.albumId != null && current.artistId != null) return@LaunchedEffect
        linksLoading = true
        links = YtMusicRepository.trackLinks(current.videoId).getOrNull()
        linksLoading = false
    }
    val playerSong = player.song?.let { current ->
        val extra = links?.takeIf { it.videoId == current.videoId } ?: return@let current
        current.copy(
            artistId = current.artistId ?: extra.artistId,
            albumId = current.albumId ?: extra.albumId,
            albumName = current.albumName ?: extra.albumName,
        )
    }
    // The three-dot menu snapshots the track into songActions when it's opened,
    // so a menu opened before the lookup above resolves would otherwise be
    // stuck without album/artist rows even after the ids come in. Keep it in
    // sync while it's showing this track.
    LaunchedEffect(playerSong) {
        if (playerSong != null && songActions?.videoId == playerSong.videoId) {
            songActions = playerSong
        }
    }

    // The player's whole parameter list, kept apart from the sheet that
    // mounts it so the sheet's own setup reads on its own.
    val nowPlaying: @Composable (Song) -> Unit = { song ->
        val displayedSong = activeRadioSeed
            ?.takeIf { (videoId, _) -> song.radioName == null && videoId == song.videoId }
            ?.let { (videoId, name) ->
                song.copy(
                    radioName = name,
                    playbackSource = name,
                    playbackSourceType = PlaybackSourceType.SHARED_LINK,
                    playbackSourceId = videoId,
                )
            }
            ?: song
        NowPlayingScreen(
            song = displayedSong,
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            menuOpen = { songActions != null && menuFromPlayer && songMenuOrigin == null },
            onPlayRelated = { related ->
                val currentDisplayed = displayedSong
                val srcId = currentDisplayed.playbackSourceId
                val isMixPlayback = com.music.bitchord.data.model.isMixPlaylistId(srcId)
                val inQueuePlaylist = isMixPlayback || (
                    currentDisplayed.playbackSourceType == PlaybackSourceType.BROWSE &&
                        srcId?.let { it.startsWith("VL") || it.startsWith("PL") || it.startsWith("UU") } == true
                    )
                if (inQueuePlaylist) {
                    val c = controller
                    val targetIndex = if (c != null) {
                        (0 until c.mediaItemCount).firstOrNull { i -> c.getMediaItemAt(i).mediaId == related.videoId }
                    } else {
                        null
                    }
                    if (c != null && targetIndex != null) {
                        c.seekToDefaultPosition(targetIndex)
                        c.play()
                    } else if (isMixPlayback) {
                        playRadio(
                            related.copy(
                                playbackSource = currentDisplayed.playbackSource,
                                playbackSourceType = currentDisplayed.playbackSourceType,
                                playbackSourceId = currentDisplayed.playbackSourceId,
                            ),
                            QueueSource(
                                currentDisplayed.playbackSource ?: "Mix",
                                PlaybackSourceType.BROWSE,
                                currentDisplayed.playbackSourceId,
                            ),
                        )
                    } else {
                        // A suggested video tapped outside the playlist leaves the
                        // playlist queue and resumes normal Up Next recommendations.
                        playRadio(
                            related.copy(
                                playbackSource = null,
                                playbackSourceType = PlaybackSourceType.HOME,
                                playbackSourceId = null,
                            ),
                            QueueSource("Up Next", PlaybackSourceType.HOME),
                        )
                    }
                } else {
                    playRadio(related, QueueSource("Up Next", PlaybackSourceType.HOME))
                }
            },
            onShare = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=${displayedSong.videoId}")
                }
                context.startActivity(Intent.createChooser(sendIntent, displayedSong.title))
            },
            onSave = { saveSheetTarget = displayedSong },
            inWatchLater = displayedSong.videoId in watchLaterIds,
            onToggleWatchLater = {
                if (signedIn) {
                    toggleWatchLaterWithNotice(displayedSong)
                } else {
                    webSession = WebSessionMode.SIGN_IN
                }
            },
            onSaveToPlaylist = {
                if (signedIn) {
                    viewModel.loadPlaylists()
                    playlistTarget = displayedSong
                } else {
                    webSession = WebSessionMode.SIGN_IN
                }
            },
            onDownloadVideo = { downloadSong(displayedSong) },
            isPlaying = player.isPlaying,
            isLoading = playPauseBusy,
            position = player.position,
            durationMs = player.durationMs,
            isLive = player.isLive,
            onPlayPause = {
                togglePlayPause()
            },
            onNext = { controller?.seekToNextMediaItem() },
            onPrevious = { controller?.seekToPrevious() },
            previousRestarts = {
                controller?.let {
                    it.currentPosition > it.maxSeekToPreviousPosition || !it.hasPreviousMediaItem()
                } ?: true
            },
            onSeekFraction = { fraction ->
                controller?.let { player ->
                    // Read at the moment of the seek, not from the
                    // polled snapshot the screen draws with: a track
                    // change updates the current item before it updates
                    // the duration, so a fraction dropped seconds after
                    // a transition would otherwise be scaled by the
                    // previous song's length.
                    val duration = player.duration
                    if (duration > 0) {
                        player.seekTo(
                            (fraction * duration).toLong()
                                .coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)),
                        )
                    }
                }
            },
            onSeek = { target ->
                controller?.let { player ->
                    // Clamped here rather than at each caller because
                    // not every caller can clamp. The scrubber's target
                    // is a fraction of the duration and cannot overrun,
                    // but a tapped lyric line seeks to a timestamp from
                    // whichever transcription matched on title, artist
                    // and duration — and a match against a slightly
                    // longer master puts every line late, so a tap near
                    // the end asks for a position past the end of this
                    // stream. Media3 answers that by clamping to the
                    // final millisecond, which ends the track and starts
                    // the next one: tapping the last line of a song
                    // skipped it.
                    val duration = player.duration
                    player.seekTo(
                        if (duration > 0) {
                            target.coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L))
                        } else {
                            target.coerceAtLeast(0L)
                        },
                    )
                }
            },
            queue = player.queue,
            queueIndex = player.queueIndex,
            hasPrevious = player.hasPrevious,
            hasNext = player.hasNext,
            repeatMode = player.repeatMode,
            shuffleEnabled = shuffleEnabled,
            autoplayEnabled = autoplayEnabled,
            signedIn = signedIn,
            likeStatus = likeStatusOf(song),
            onToggleLike = { toggleLikeOf(song) },
            onToggleDislike = { viewModel.toggleDislike(song.videoId) },
            // The service owns both the queue and the Shuffle state. Keeping
            // the toggle on that side prevents the UI from changing the icon
            // before its asynchronous reorder command has actually landed.
            onToggleShuffle = { controller?.toggleShuffle() },
            onCycleRepeat = {
                controller?.let {
                    val next = when (it.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    // Persist the new repeat mode so it survives app restarts.
                    AppSettings.setRepeatMode(next)
                    // Nothing else to do here: PlaybackService watches the
                    // repeat mode itself and takes AutoPlay's tracks out of
                    // the queue for the duration of repeat-all — and, unlike
                    // this screen, is still around to put them back when the
                    // loop ends.
                    it.repeatMode = next
                }
            },
            onToggleLoopVideo = {
                controller?.let {
                    val next = if (it.repeatMode == Player.REPEAT_MODE_ONE) {
                        Player.REPEAT_MODE_OFF
                    } else {
                        Player.REPEAT_MODE_ONE
                    }
                    AppSettings.setRepeatMode(next)
                    it.repeatMode = next
                }
            },
            onToggleAutoplay = {
                // PlaybackService owns the setting and queue extension so
                // this path and the notification use exactly one loader.
                controller?.toggleAutoplay()
            },
            onJumpTo = { index ->
                controller?.let { c ->
                    // The session applies the jump plan to its own player (see
                    // its seekTo override); editing the queue from here would
                    // round-trip every item through the controller and lose
                    // their bounded-window metadata.
                    val historySong = player.queue.getOrNull(index)
                        ?.takeIf { index < c.currentMediaItemIndex }
                    if (historySong == null) {
                        c.seekTo(index, 0L)
                        c.play()
                    } else {
                        // A history row plays again at the playhead, so what was
                        // played after it stays history rather than coming back
                        // as upcoming. The seek is the service's fallback.
                        scope.launch {
                            if (!c.replayFromHistory(index, historySong)) c.seekTo(index, 0L)
                            c.play()
                        }
                    }
                }
            },
            onRemoveFromQueue = { index ->
                val queueSong = player.queue.getOrNull(index)
                val c = controller
                if (c != null && queueSong != null) scope.launch { c.removeQueueItemWithUndo(index, queueSong) }
            },
            onQueueSwipeToQueue = { index, queueSong -> controller?.moveQueueEntryToUser(index, queueSong) ?: false },
            onQueueBulkAction = performQueueBulkAction,
            onQueueRemoveEntries = { entries ->
                controller?.removeQueueEntriesWithUndo(entries).let { }
            },
            onQueueAddAllToPlaylist = { songs ->
                scope.launch { performQueueBulkAction(songs, QueueBulkAction.PLAYLIST).let { } }
            },
            queueUndoNotice = { queueHaze ->
                QueueActionNoticeHost(
                    notice = queueUndoNotice,
                    hazeState = queueHaze,
                    modifier = Modifier.navigationBarsPadding(),
                    actionLabel = stringResource(R.string.queue_undo_action),
                    onAction = {
                        val token = queueUndo?.token
                        val c = controller
                        if (c != null && token != null) scope.launch { c.undoQueueEdit(token) }
                    },
                )
            },
            onMoveInQueue = { from, to -> controller?.moveMediaItem(from, to) },
            onQueueSongMenu = { _, queueSong ->
                menuFromQueue = true
                menuFromPlayer = true
                songMenuOrigin = LongPressOrigin.consume()
                songMenuAnchor = MenuAnchor.consume()
                songActions = queueSong
            },
            // The enriched copy, not player.song — otherwise the menu
            // hides the album and artist rows even once their browse
            // ids have been resolved.
            onOpenMenu = {
                menuFromQueue = false
                menuFromPlayer = true
                songMenuOrigin = null
                songMenuAnchor = MenuAnchor.consume()
                songActions = song
            },
            onMinimize = dismissPlayer,
            onSelectAudioTrack = { trackId ->
                controller?.selectVideoAudioTrack(displayedSong.videoId, trackId)
            },
            // Pushed over whatever page is under the player, so back from it
            // returns there.
            onOpenAlbum = { id ->
                dismissPlayer()
                viewModel.openDetail(
                    id,
                    song.albumName ?: song.title,
                    song.artist,
                    song.thumbnailUrl,
                    BrowseType.ALBUM,
                )
            },
            // A credit with a channel id opens that channel straight away.
            // YouTube does not give one to every credited artist - on a two-artist
            // track it linked only the first, and neither the byline nor the
            // album header had the second - so the rest go by name, through a
            // lookup that opens a page only when the answer is that name
            // exactly. Otherwise nothing opens, which beats opening a stranger.
            //
            // No artwork: this track's cover isn't the artist's
            // picture, and the page fills its own in once loaded.
            onOpenArtist = { id, name ->
                dismissPlayer()
                if (id != null) {
                    viewModel.openDetail(
                        id,
                        name,
                        "Channel",
                        null,
                        BrowseType.ARTIST,
                    )
                } else if (!displayedSong.isVideo) {
                    scope.launch {
                        val found = YtMusicRepository.findArtistPageId(name).getOrNull()
                        if (found != null) {
                            viewModel.openDetail(
                                found,
                                name,
                                "Channel",
                                null,
                                BrowseType.ARTIST,
                            )
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.couldnt_find, name),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.couldnt_find, name),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onClearQueue = {
                // Keep what's playing and context/autoplay; drop user-queued tracks.
                controller?.let { c ->
                    scope.launch { c.clearUserQueueWithUndo() }
                }
            },
            bottomInset = if (watchFullscreen) {
                0.dp
            } else {
                with(LocalDensity.current) { floatingBarsHeight.intValue.toDp() }
            },
            expandFraction = if (reducePlayerMotion || showNowPlaying) 1f else 0f,
            onDragDown = playerSheetMotion::dragFromOpen,
            onDragEnd = playerSheetMotion::release,
            onVideoFullscreenChanged = { watchFullscreen = it },
            onVideoFullscreenProgress = { watchFullscreenProgress.floatValue = it },
        )
    }

    // One step back, from anywhere: the page on top of the stack, then a mood
    // or genre opened inside Explore, then any tab but Home back to Home. Only
    // Home itself hands back to the system, which is what actually closes or
    // minimizes the app. The gesture and the bar's back button both come here,
    // so they can never disagree about what is on top.
    val canGoBack = navigator.entries.isNotEmpty() || detailStack.isNotEmpty() || selectedTab != TAB_HOME
    val goBack: () -> Unit = {
        val returnState = shortsReturnState
        if (selectedTab == TAB_SHORTS && returnState != null && navigator.entries.isEmpty()) {
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                shortsReturnState = null
                selectedTab = returnState.first
                if (returnState.second.isEmpty()) {
                    mainTabPagerState.requestScrollToPage(returnState.first)
                }
                returnState.second.forEach(navigator::push)
            }
        } else if (!navigator.pop()) {
            selectedTab = TAB_HOME
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Nothing of the page under a portrait player that is fully up:
            // that player is its own window, opaque from edge to edge, and
            // this one drawing on behind it — the page, the glass bar and the
            // blurs that sample it, a now-playing row's bars — is GPU time
            // taken from the player on every frame for nothing anyone can see.
            // The same test the player's own dim skips itself on. Composition
            // and layout carry on, so the page is current the moment the
            // player starts to come down and this draws again.
            .drawWithContent {
                if (!coveredByPlayer) drawContent()
            },
    ) {
        // A pushed page replaces the tab content but leaves the tab bar and
        // mini player in place.
        //
        // Back handlers answer newest-registered first, so the order below is
        // the order of precedence, lowest first: the page stack, then what is
        // drawn over a page, then the alerts drawn over everything. Each sheet
        // and dialog further down registers its own handler as it opens, and
        // so outranks all of these while it is up.
        BackHandler(enabled = canGoBack, onBack = goBack)
        BackHandler(enabled = showUpdateDialog) { showUpdateDialog = false }

        // On a tablet the page and the player stand side by side rather than
        // one over the other: everything a phone stacks in a single column —
        // the feed, the frosted bars, the tab row — becomes the left half of
        // a row, and the player is the right. Off a tablet the row has the
        // one child it always had and changes nothing.
        //
        // Everything a page's menu floats over; the menus themselves are drawn
        // outside it and sample [hazeState]. On the window's background, which
        // the pages don't paint: see `paintBackdrop`.
        val activeWatchSong = optimisticWatchSong?.takeIf {
            showNowPlaying && player.song?.videoId != it.videoId
        } ?: playerSong
        val watchInActivity = showNowPlaying && activeWatchSong?.isVideo == true
        val navBarOnlyHeightPx = remember { mutableIntStateOf(0) }
        val isDetailVisible = detail != null &&
            (detail.type == BrowseType.ALBUM ||
                detail.type == BrowseType.PLAYLIST ||
                detail.type == BrowseType.ARTIST)
        val isMusicArtistDetail = isDetailVisible &&
            detail.type == BrowseType.ARTIST &&
            !detail.browseId.startsWith("UC")
        val playerRaisedOverPage = showNowPlaying && !playerSheetMotion.closing
        val chromePageColor = when {
            !isDetailVisible || playerRaisedOverPage -> MaterialTheme.colorScheme.background
            isMusicArtistDetail -> detailPalette.wash
            else -> detailPalette.background
        }
        val chromeGlassTint = rememberSeamlessGlassTint(
            palette = if (isDetailVisible && !playerRaisedOverPage) detailPalette else null,
            reduceMotion = reducePlayerMotion,
            isArtist = isMusicArtistDetail,
        )

        val inShortsTab = selectedTab == TAB_SHORTS && visibleEntry == null && detail == null
        val inShortsViewActive = inShortsTab && !(showNowPlaying && !playerSheetMotion.closing)
        val watchFullscreenSettled by remember(watchFullscreen, watchFullscreenProgress) {
            derivedStateOf { watchFullscreen && watchFullscreenProgress.floatValue >= 0.995f }
        }
        val watchOpaqueCover by remember(watchFullscreenSettled, watchInActivity, activeWatchSong, reducePlayerMotion, playerDock) {
            derivedStateOf {
                watchFullscreenSettled ||
                    (watchInActivity && (reducePlayerMotion || playerDock.openFraction() >= 0.999f))
            }
        }
        val rootHazeActive = !reduceDynamicBlur && !watchFullscreenSettled
        val tabScrollScope = rememberCoroutineScope()
        var tabScrollJob by remember { mutableStateOf<Job?>(null) }
        var tabClickTarget by remember { mutableStateOf<Int?>(null) }
        var tabSwap by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        var tabJumpToken by remember { mutableIntStateOf(0) }
        val mapVisualToTab: (Int) -> Int = { page ->
            val swap = tabSwap
            when {
                swap == null -> page
                page == swap.first -> swap.second
                page == swap.second -> swap.first
                else -> page
            }
        }
        // Keep pager aligned when external callers (deep links, History Shorts, Back)
        // change `selectedTab` without going through the bottom bar click handler.
        LaunchedEffect(selectedTab) {
            val target = selectedTab.coerceIn(0, 3)
            if (tabClickTarget == null &&
                mainTabPagerState.currentPage != target &&
                !mainTabPagerState.isScrollInProgress
            ) {
                mainTabPagerState.scrollToPage(target)
            }
        }
        // Only reflect user finger drags back into `selectedTab` so bottom bar clicks
        // never fight or snap back while `animateScrollToPage` is in flight.
        LaunchedEffect(mainTabPagerState.currentPage, mainTabPagerState.isScrollInProgress) {
            if (tabClickTarget == null && mainTabPagerState.isScrollInProgress) {
                val draggedPage = mainTabPagerState.currentPage
                if (selectedTab != draggedPage) {
                    if (draggedPage == TAB_SHORTS && selectedTab != TAB_SHORTS) {
                        viewModel.onShortsTabSelected()
                    }
                    selectedTab = draggedPage
                }
            } else if (tabClickTarget == null &&
                !mainTabPagerState.isScrollInProgress &&
                mainTabPagerState.settledPage != selectedTab
            ) {
                selectedTab = mainTabPagerState.settledPage
            }
        }
        LaunchedEffect(
            inShortsViewActive,
            tabSwap,
            mainTabPagerState.currentPage,
            mainTabPagerState.settledPage,
            mainTabPagerState.isScrollInProgress,
        ) {
            if (!inShortsViewActive || tabSwap != null) {
                com.music.bitchord.ui.player.ShortsPlayerEngine.pause()
                if (!mainTabPagerState.isScrollInProgress && mainTabPagerState.settledPage != TAB_SHORTS) {
                    com.music.bitchord.ui.player.ShortsPlayerEngine.stop()
                }
            } else if (mainTabPagerState.settledPage != TAB_SHORTS) {
                com.music.bitchord.ui.player.ShortsPlayerEngine.stop()
            } else if (mainTabPagerState.currentPage != TAB_SHORTS) {
                com.music.bitchord.ui.player.ShortsPlayerEngine.pause()
            }
        }

        Row(
            Modifier.fillMaxSize(),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalPlayingBarsMotion provides artworkMotion) {
                AnimatedContent(
                    // Whatever is on top of the back stack — see [AppNavigator].
                    targetState = when {
                        visibleEntry != null -> AppDestination.Route(visibleEntry)
                        detail != null -> AppDestination.Release(detail.browseId)
                        else -> AppDestination.Tab(selectedTab)
                    },
                    // Keep all 4 main tabs inside one stable HorizontalPager slot so
                    // swiping Home <-> Shorts <-> Subscriptions <-> You follows the finger.
                    contentKey = { if (it is AppDestination.Tab) "tabs" else it.key },
                    // Tabs swap outright; everything else crossfades.
                    //
                    // A tab is not a place you travel to — the bar is the whole
                    // navigation and it carries its own movement — so a fade
                    // between two of them only ever reads as a stutter. And it
                    // cannot read as anything else: neither page paints a
                    // background, so a crossfade dissolves both through to the
                    // window and the switch dips through a dimmer frame in the
                    // middle. Pushing a page or raising Settings is a real
                    // change of context and keeps the fade.
                    //
                    // "Show all" swapping with the Library tab underneath it is
                    // the same case as a tab swap, not a pushed page: it's still
                    // that tab, just laid out as a grid instead of a row, sharing
                    // its background rather than painting its own — so this one
                    // pair gets the tab's no-fade swap too, in both directions, or
                    // the dip through a dim frame shows up on every hold of a
                    // card there. A card opened *from* the grid is a real page
                    // and keeps the fade, same as one opened from the row.
                    transitionSpec = {
                        val initial = initialState
                        val target = targetState
                        val tabSwap = initial is AppDestination.Tab && target is AppDestination.Tab
                        val shortsOverlayEnter = initial !is AppDestination.Tab &&
                            target is AppDestination.Tab && target.index == TAB_SHORTS
                        val shortsOverlayExit = initial is AppDestination.Tab && initial.index == TAB_SHORTS &&
                            target !is AppDestination.Tab
                        if (shortsOverlayEnter || shortsOverlayExit) {
                            if (reducePlayerMotion) {
                                fadeIn(tween(140)) togetherWith fadeOut(tween(140))
                            } else if (shortsOverlayEnter) {
                                (androidx.compose.animation.slideInHorizontally(
                                    animationSpec = tween(270, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                    initialOffsetX = { width -> width / 6 },
                                ) + fadeIn(tween(210, easing = com.music.bitchord.ui.components.SmoothFluidEasing))) togetherWith
                                    (androidx.compose.animation.slideOutHorizontally(
                                        animationSpec = tween(250, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                        targetOffsetX = { width -> -width / 10 },
                                    ) + fadeOut(tween(160, easing = com.music.bitchord.ui.components.SmoothFluidEasing)))
                            } else {
                                (androidx.compose.animation.slideInHorizontally(
                                    animationSpec = tween(250, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                    initialOffsetX = { width -> -width / 10 },
                                ) + fadeIn(tween(210, easing = com.music.bitchord.ui.components.SmoothFluidEasing))) togetherWith
                                    (androidx.compose.animation.slideOutHorizontally(
                                        animationSpec = tween(270, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                        targetOffsetX = { width -> width / 4 },
                                    ) + fadeOut(tween(180, easing = com.music.bitchord.ui.components.SmoothFluidEasing)))
                            }
                        } else if (tabSwap) {
                            if (reducePlayerMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                val direction = if (target.index >= initial.index) 1 else -1
                                (androidx.compose.animation.slideInHorizontally(
                                    animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.standardSlowSpatial(),
                                    initialOffsetX = { width -> (width / 5) * direction },
                                ) + fadeIn(
                                    animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects(),
                                )) togetherWith
                                    (androidx.compose.animation.slideOutHorizontally(
                                        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.standardSlowSpatial(),
                                        targetOffsetX = { width -> -(width / 5) * direction },
                                    ) + fadeOut(
                                        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects(),
                                    ))
                            }
                        } else if (reducePlayerMotion) {
                            fadeIn(tween(140)) togetherWith fadeOut(tween(140))
                        } else {
                            (fadeIn(tween(240, easing = com.music.bitchord.ui.components.SmoothFluidEasing)) +
                                androidx.compose.animation.scaleIn(
                                    initialScale = 0.97f,
                                    animationSpec = tween(270, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                )) togetherWith
                                (fadeOut(tween(180, easing = com.music.bitchord.ui.components.SmoothFluidEasing)) +
                                    androidx.compose.animation.scaleOut(
                                        targetScale = 0.99f,
                                        animationSpec = tween(180, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                    ))
                        }
                    },
                    modifier = Modifier
                        .drawWithContent { if (!watchOpaqueCover) drawContent() }
                        .then(if (rootHazeActive && !watchOpaqueCover) Modifier.hazeSource(hazeState) else Modifier)
                        .nestedScroll(navBarScroll),
                    label = "content",
                ) { destination ->
                    // Every branch below reads `destination` rather than the
                    // stack that produced it. The two are the same thing only
                    // for the page being entered: the one on its way out is
                    // still composed, and asking it what is on top *now* has it
                    // redraw itself as its own replacement — which then fades
                    // out from under the identical copy fading in behind it.
                    val key = destination.key
                    val pageRoute = (destination as? AppDestination.Route)?.entry?.route
                    val live = (destination as? AppDestination.Release)?.let { release ->
                        detailStack.lastOrNull()?.takeIf { it.browseId == release.browseId }
                    }
                    // Held for the same reason, one step further on: a popped
                    // page is off the stack before it has finished animating
                    // out, so `live` goes null under it and it would spend its
                    // exit drawing whatever is underneath instead of itself.
                    // Per slot, since each is remembered against its own key.
                    val held = remember(key) { mutableStateOf(live) }
                    if (live != null) held.value = live
                    val page = held.value
                    // Match [detailListStates]'s browseId key so header collapse
                    // observation and pruning operate on the exact same LazyListState.
                    val detailStateKey = (destination as? AppDestination.Release)?.browseId ?: key
                    val pageDetailListState = remember(detailStateKey) {
                        detailListStates.getOrPut(detailStateKey) { LazyListState() }
                    }
                    val pageContent: @Composable () -> Unit = {
                        if (pageRoute == AppRoute.History) {
                            HistoryScreen(
                                state = historyState,
                                listState = historyListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onSongClick = { songs, index ->
                                    val clicked = songs.getOrNull(index)
                                    if (clicked != null && clicked.isShort) {
                                        openShortInPlayer(
                                            ShortVideo(
                                                videoId = clicked.videoId,
                                                title = clicked.title,
                                                channelName = clicked.artist,
                                                channelId = clicked.artistId,
                                                thumbnailUrl = clicked.thumbnailUrl.orEmpty()
                                                    .ifBlank { "https://i.ytimg.com/vi/${clicked.videoId}/frame0.jpg" },
                                            ),
                                        )
                                    } else {
                                        playFrom(songs, index, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
                                    }
                                },
                                onSongLongPress = { song ->
                                    menuFromHistory = true
                                    openSongMenu(song)
                                },
                                onSongSwipe = onSongSwipe,
                                onRetry = viewModel::loadHistory,
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute == AppRoute.WatchLater) {
                            HistoryScreen(
                                state = watchLaterState,
                                listState = watchLaterListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onSongClick = { songs, index ->
                                    val clicked = songs.getOrNull(index)
                                    if (clicked != null && clicked.isShort) {
                                        openShortInPlayer(
                                            ShortVideo(
                                                videoId = clicked.videoId,
                                                title = clicked.title,
                                                channelName = clicked.artist,
                                                channelId = clicked.artistId,
                                                thumbnailUrl = clicked.thumbnailUrl.orEmpty()
                                                    .ifBlank { "https://i.ytimg.com/vi/${clicked.videoId}/frame0.jpg" },
                                            ),
                                        )
                                    } else {
                                        playFrom(songs, index, QueueSource("Watch later", PlaybackSourceType.BROWSE, "VLWL"))
                                    }
                                },
                                onSongLongPress = { song -> openSongMenu(song) },
                                onSongSwipe = onSongSwipe,
                                onRetry = { viewModel.loadWatchLater(force = true) },
                                onLoadMore = viewModel::loadMoreWatchLater,
                                loadingMore = watchLaterLoadingMore,
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute == AppRoute.LikedVideos) {
                            HistoryScreen(
                                state = likedVideosState,
                                listState = likedVideosListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onSongClick = { songs, index ->
                                    val clicked = songs.getOrNull(index)
                                    if (clicked != null && clicked.isShort) {
                                        openShortInPlayer(
                                            ShortVideo(
                                                videoId = clicked.videoId,
                                                title = clicked.title,
                                                channelName = clicked.artist,
                                                channelId = clicked.artistId,
                                                thumbnailUrl = clicked.thumbnailUrl.orEmpty()
                                                    .ifBlank { "https://i.ytimg.com/vi/${clicked.videoId}/frame0.jpg" },
                                            ),
                                        )
                                    } else {
                                        playFrom(songs, index, QueueSource("Liked videos", PlaybackSourceType.BROWSE, "VLLL"))
                                    }
                                },
                                onSongLongPress = { song -> openSongMenu(song) },
                                onSongSwipe = onSongSwipe,
                                onRetry = { viewModel.loadLikedVideos(force = true) },
                                onLoadMore = viewModel::loadMoreLikedVideos,
                                loadingMore = likedVideosLoadingMore,
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute == AppRoute.Playlists) {
                            com.music.bitchord.ui.screens.YouPlaylistsScreen(
                                signedIn = signedIn,
                                playlists = playlists,
                                loading = playlistsLoading,
                                onOpenPlaylist = { playlist ->
                                    viewModel.openDetail(
                                        browseId = playlist.browseId,
                                        title = playlist.title,
                                        subtitle = playlist.subtitle,
                                        thumbnailUrl = playlist.thumbnailUrl,
                                        type = BrowseType.PLAYLIST,
                                    )
                                },
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute == AppRoute.Search) {
                            AppSearchRoutePage(
                                query = query,
                                filter = filter,
                                playerSong = player.song,
                                isPlaying = player.isPlaying,
                                results = results,
                                searchLoadingMore = searchLoadingMore,
                                searchListState = searchListState,
                                searchScrollReset = searchScrollReset,
                                searchFocusRequested = searchFocusRequested,
                                onFocusHandled = { searchFocusRequested = false },
                                searchLabel = searchLabel,
                                searchHistory = searchHistory,
                                searchSuggestions = searchSuggestions,
                                viewModel = viewModel,
                                listPadding = listPadding,
                                playRadio = playRadio,
                                openSongMenu = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                openBrowseMenu = openBrowseMenu,
                                downloadIdFor = downloadIdFor,
                                onSetPlaylistTarget = {
                                    viewModel.loadPlaylists()
                                    playlistTarget = it
                                },
                                onShortClick = { shortList, idx ->
                                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                                        shortsReturnState = selectedTab to navigator.entries.map { it.route }
                                        viewModel.openChannelShort(shortList, idx)
                                        navigator.clear()
                                        selectedTab = TAB_SHORTS
                                        mainTabPagerState.requestScrollToPage(TAB_SHORTS)
                                    }
                                },
                            )
                        } else if (pageRoute == AppRoute.Account) {
                            AccountScreen(
                                signedIn = signedIn,
                                account = account,
                                channelName = selectedChannelName,
                                googleAccounts = googleAccounts,
                                activeAccountId = activeAccountId,
                                onSignIn = {
                                    navigator.clear()
                                    webSession = WebSessionMode.SIGN_IN
                                },
                                onSwitchChannel = {
                                    viewModel.loadChannels()
                                    showAccountSelector = true
                                },
                                onSelectAccount = { id -> viewModel.switchAccount(id) },
                                onRemoveAccount = { id ->
                                    if (id.isNotBlank() && googleAccounts.size > 1) {
                                        viewModel.removeAccount(id)
                                    } else {
                                        viewModel.signOut()
                                    }
                                    navigator.pop()
                                },
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute == AppRoute.Downloads) {
                            DownloadManagerPage(
                                onCleared = { navigator.pop() },
                                onPlayVideo = { song ->
                                    playRadio(
                                        song.copy(isVideo = true),
                                        QueueSource(
                                            context.getString(R.string.downloads),
                                            PlaybackSourceType.BROWSE,
                                        ),
                                    )
                                },
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute is AppRoute.SettingsChoice) {
                            SettingsChoicePage(
                                choice = pageRoute.choice,
                                onChosen = { navigator.pop() },
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute == AppRoute.Settings || pageRoute is AppRoute.SettingsSection) {
                            SettingsScreen(
                                windowWidth = windowWidth,
                                signedIn = signedIn,
                                account = account,
                                onSignIn = {
                                    navigator.clear()
                                    webSession = WebSessionMode.SIGN_IN
                                },
                                onOpenAccount = { navigator.push(AppRoute.Account) },
                                onAppLanguage = { showAppLanguage = true },
                                contentPadding = listPadding,
                                section = (pageRoute as? AppRoute.SettingsSection)?.category,
                                onOpenSection = { navigator.push(AppRoute.SettingsSection(it)) },
                                onOpenChoice = { navigator.push(AppRoute.SettingsChoice(it)) },
                            )
                        } else if (page != null) {
                            val withAlbum: (Song) -> Song = { song ->
                                if (page.type == BrowseType.ALBUM) {
                                    song.copy(albumName = song.albumName ?: page.title)
                                } else if (page.type == BrowseType.PLAYLIST) {
                                    song.copy(
                                        playbackSource = page.title,
                                        playbackSourceType = PlaybackSourceType.BROWSE,
                                        playbackSourceId = page.browseId,
                                    )
                                } else {
                                    song
                                }
                            }
                            fun playDetailSongs(songs: List<Song>, index: Int) {
                                val source = QueueSource(
                                    page.title,
                                    PlaybackSourceType.BROWSE,
                                    page.browseId,
                                )
                                val selected = songs.getOrNull(index)
                                val pageKeys =
                                    (page.songs as? UiState.Success)?.data.orEmpty().map { it.contextEntryKey() }
                                val pageSongKeys = pageKeys.toHashSet()
                                val useBounded =
                                    (page.type == BrowseType.ALBUM || page.type == BrowseType.PLAYLIST) &&
                                        selected?.contextEntryKey()?.let(pageSongKeys::contains) == true &&
                                        inPageOrder(songs.map { it.contextEntryKey() }, pageKeys)
                                val latestPage = if (useBounded) {
                                    viewModel.takePlaybackContext(page.browseId)
                                } else {
                                    null
                                }
                                val latestSongs = latestPage
                                    ?.let { (it.songs as? UiState.Success)?.data.orEmpty() }
                                    ?.map(withAlbum)
                                    ?.takeIf { it.isNotEmpty() }
                                val queue = latestSongs ?: songs.map(withAlbum)
                                if (queue.isEmpty()) return
                                val queueIndex = selected?.let { tapped ->
                                    queue.indexOfFirst { it.contextEntryKey() == tapped.contextEntryKey() }
                                }?.takeIf { it >= 0 } ?: index
                                playFrom(
                                    queue,
                                    queueIndex.coerceIn(queue.indices),
                                    source,
                                    boundedContext = useBounded,
                                    continuationToken = latestPage?.continuation ?: page.continuation,
                                )
                            }
                            // This page's songs being rearranged, drawn in place of its list.
                            val reordering = reorderTarget?.takeIf { it.browseId == page.browseId }
                            DetailScreen(
                                page = page,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                listState = pageDetailListState,
                                // Album/playlist playback hands the page snapshot to
                                // the service, which then owns continuation loading.
                                onSongClick = ::playDetailSongs,
                                onSongLongPress = { openSongMenu(withAlbum(it)) },
                                onSongSwipe = { onSongSwipe(withAlbum(it)) },
                                onPlay = { songs ->
                                    if (songs.isNotEmpty()) {
                                        // Play is the release in order, so a shuffle left on
                                        // from the last queue goes off before this one is built.
                                        QueueShuffle.disableForNextQueue()
                                        playDetailSongs(songs, 0)
                                    }
                                },
                                onShuffle = { songs ->
                                    if (songs.isNotEmpty()) {
                                        // Shuffle goes on first so the queue is built shuffled
                                        // as it is set — the random pick here only decides
                                        // which track leads it.
                                        QueueShuffle.enableForNextQueue()
                                        playDetailSongs(songs, songs.indices.random())
                                    }
                                },
                                onSectionItemClick = { item ->
                                    val video = shelfSong(item)?.takeIf { item.browseId == null }
                                    if (video != null) {
                                        // An artist's Videos shelf plays, from the page it is on.
                                        playRadio(video, QueueSource(page.title, PlaybackSourceType.BROWSE, page.browseId))
                                    } else {
                                        item.browseId?.let { id ->
                                            viewModel.openDetail(
                                                browseId = id,
                                                title = item.title,
                                                subtitle = item.subtitle,
                                                thumbnailUrl = item.thumbnailUrl,
                                                type = BrowseType.ALBUM,
                                            )
                                        }
                                    }
                                },
                                onSectionItemLongPress = onShelfLongPress,
                                // Only the page on its way in answers to the bar's
                                // search button; one fading out keeps its list whole.
                                searching = detailSearching && page.browseId == detail?.browseId,
                                onSearchingChange = { detailSearching = it },
                                onArtistClick = { id, name ->
                                    viewModel.openDetail(id, name, "Artist", null, BrowseType.ARTIST)
                                },
                                onAddSuggested = { song -> viewModel.addSuggestedSong(page.browseId, song) },
                                // Saving is an account action, so it isn't offered to a
                                // guest at all — same as the like and add-to-playlist rows
                                // in the track menu.
                                onToggleLibrary = if (signedIn) {
                                    { viewModel.toggleLibrary(page.browseId) }
                                } else {
                                    null
                                },
                                // Same rule for the artist page's subscribe circle:
                                // a channel subscription is the account's, so a
                                // guest is never shown the button.
                                onToggleSubscription = if (signedIn) {
                                    { viewModel.toggleSubscription(page.browseId) }
                                } else {
                                    null
                                },
                                onShortClick = { shortList, idx ->
                                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                                        shortsReturnState = selectedTab to navigator.entries.map { it.route }
                                        viewModel.openChannelShort(shortList, idx)
                                        navigator.clear()
                                        selectedTab = TAB_SHORTS
                                        mainTabPagerState.requestScrollToPage(TAB_SHORTS)
                                    }
                                },
                                songSort = if (page.type == BrowseType.PLAYLIST) SongSort.DEFAULT else songSort,
                                contentPadding = listPadding,
                                reorder = if (reordering != null) {
                                    { palette ->
                                        ReorderPlaylistPage(
                                            playlist = reordering,
                                            entries = reorderEntries,
                                            saving = reorderSaving,
                                            palette = palette,
                                            contentPadding = PaddingValues(
                                                bottom = listPadding.calculateBottomPadding(),
                                            ),
                                            onClose = { reorderTarget = null },
                                            onSave = { reordered ->
                                                val original = (reorderEntries as? UiState.Success)?.data.orEmpty()
                                                reorderSaving = true
                                                viewModel.reorderPlaylist(reordering, original, reordered) { saved ->
                                                    reorderSaving = false
                                                    showQueueNotice(
                                                        context.getString(
                                                            if (saved) R.string.playlist_reordered else R.string.reorder_failed,
                                                        ),
                                                    )
                                                    if (saved && reorderTarget == reordering) reorderTarget = null
                                                }
                                            },
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        } else HorizontalPager(
                            state = mainTabPagerState,
                            userScrollEnabled = visibleEntry == null && detail == null && !(showNowPlaying && !playerSheetMotion.closing),
                            beyondViewportPageCount = 3,
                            pageSpacing = 0.dp,
                            flingBehavior = com.music.bitchord.ui.components.rememberResistantPagerFlingBehavior(mainTabPagerState),
                            key = { page -> mapVisualToTab(page) },
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val tabPage = mapVisualToTab(page)
                            val tabVisible = tabPage == mainTabPagerState.currentPage ||
                                tabPage == mainTabPagerState.targetPage ||
                                tabSwap?.second == tabPage
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pagerHorizontalResistance(),
                            ) {
                            CompositionLocalProvider(LocalPlayingBarsMotion provides (LocalPlayingBarsMotion.current && tabVisible)) {
                            when (tabPage) {
                            TAB_HOME -> HomeScreen(
                                state = visibleHomeState,
                                listState = homeListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                title = null,
                                signedIn = signedIn,
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                onItemClick = { item, shelfTitle ->
                                    val song = shelfSong(item)
                                    val browseId = item.browseId
                                    when {
                                        browseId != null && com.music.bitchord.data.model.isMixPlaylistId(browseId) ->
                                            playMix(item, shelfTitle)
                                        song != null -> playRadio(
                                            song,
                                            QueueSource(shelfTitle, PlaybackSourceType.HOME),
                                        )
                                        browseId != null -> viewModel.openDetail(
                                            browseId = browseId,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        )
                                    }
                                },
                                onItemLongPress = { item ->
                                    val song = shelfSong(item)
                                    if (song != null) {
                                        menuFromHome = true
                                        openSongMenu(song)
                                    } else {
                                        onBrowseLongPress(item)
                                    }
                                },
                                onChannelClick = { item ->
                                    item.channelId?.let { id ->
                                        viewModel.openDetail(
                                            browseId = id,
                                            title = item.subtitle.substringBefore(" • ").ifBlank { "Channel" },
                                            subtitle = "Channel",
                                            thumbnailUrl = item.channelAvatarUrl,
                                            type = BrowseType.ARTIST,
                                        )
                                    }
                                },
                                onRetry = viewModel::loadHome,
                                refreshing = MainViewModel.Feed.HOME in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.HOME) },
                                pullState = homePull,
                                contentPadding = listPadding,
                                onLoadMore = viewModel::loadMoreHome,
                                loadingMore = homeLoadingMore,
                                recentlyPlayedLoading = false,
                                artworkMotion = artworkMotion,
                            )
                            TAB_SHORTS -> ShortsScreen(
                                state = shortsState,
                                onActiveShortChanged = { short ->
                                    if (inShortsViewActive &&
                                        tabSwap == null &&
                                        mainTabPagerState.currentPage == TAB_SHORTS &&
                                        mainTabPagerState.settledPage == TAB_SHORTS
                                    ) {
                                        playShortInPlace(short)
                                    }
                                },
                                isTabActive = inShortsViewActive &&
                                    tabSwap == null &&
                                    mainTabPagerState.currentPage == TAB_SHORTS &&
                                    mainTabPagerState.settledPage == TAB_SHORTS,
                                onToggleLike = { short ->
                                    if (!signedIn) {
                                        showQueueNotice("Sign in with Google to like Shorts")
                                        webSession = WebSessionMode.SIGN_IN
                                    } else {
                                        viewModel.toggleLike(short.videoId)
                                    }
                                },
                                onShare = { short ->
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/shorts/${short.videoId}")
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, short.title))
                                },
                                onOpenComments = { short -> shortCommentsTarget = short },
                                onOpenCaptions = { short -> shortCaptionsTarget = short },
                                externalCaptionLang = shortsCaptionLang,
                                onSave = { short -> saveSheetTarget = short.toSong() },
                                onRetry = viewModel::loadShorts,
                                contentPadding = PaddingValues(
                                    top = listPadding.calculateTopPadding(),
                                    bottom = 104.dp,
                                ),
                                initialPage = shortsInitialPage,
                                feedVersion = shortsFeedVersion,
                                onLoadMore = viewModel::loadMoreShorts,
                                onPageChanged = { idx, short -> viewModel.onShortWatched(idx, short.videoId) },
                            )
                            TAB_SUBSCRIPTIONS -> SubscriptionsScreen(
                                signedIn = signedIn,
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                channels = subscribedChannels,
                                onChannelClick = { ch ->
                                    viewModel.openDetail(
                                        browseId = ch.channelId,
                                        title = ch.title,
                                        subtitle = "Channel",
                                        thumbnailUrl = ch.thumbnailUrl,
                                        type = BrowseType.ARTIST,
                                    )
                                },
                                state = subscriptionsState,
                                listState = subscriptionsListState,
                                onItemClick = { item, shelfTitle ->
                                    val song = shelfSong(item)
                                    val browseId = item.browseId
                                    when {
                                        browseId != null && com.music.bitchord.data.model.isMixPlaylistId(browseId) ->
                                            playMix(item, shelfTitle)
                                        song != null -> playRadio(
                                            song,
                                            QueueSource(shelfTitle, PlaybackSourceType.HOME),
                                        )
                                        browseId != null -> viewModel.openDetail(
                                            browseId = browseId,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        )
                                    }
                                },
                                onItemLongPress = { item ->
                                    val song = shelfSong(item)
                                    if (song != null) {
                                        menuFromHome = true
                                        openSongMenu(song)
                                    } else {
                                        onBrowseLongPress(item)
                                    }
                                },
                                onVideoChannelClick = { item ->
                                    item.channelId?.let { id ->
                                        viewModel.openDetail(
                                            browseId = id,
                                            title = item.subtitle.substringBefore(" • ").ifBlank { "Channel" },
                                            subtitle = "Channel",
                                            thumbnailUrl = item.channelAvatarUrl,
                                            type = BrowseType.ARTIST,
                                        )
                                    }
                                },
                                onRetry = viewModel::loadSubscriptions,
                                refreshing = MainViewModel.Feed.SUBSCRIPTIONS in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.SUBSCRIPTIONS) },
                                pullState = subscriptionsPull,
                                contentPadding = listPadding,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onLoadMore = viewModel::loadMoreSubscriptions,
                                loadingMore = subscriptionsLoadingMore,
                            )
                            else -> YouScreen(
                                signedIn = signedIn,
                                account = account,
                                recentHistory = (historyState as? UiState.Success)?.data.orEmpty(),
                                watchLater = (watchLaterState as? UiState.Success)?.data.orEmpty(),
                                watchLaterTotalCount = watchLaterTotalCount,
                                likedVideos = (likedVideosState as? UiState.Success)?.data.orEmpty(),
                                likedVideosTotalCount = likedVideosTotalCount,
                                playlists = playlists,
                                downloadCount = savedDownloads.size,
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                onSwitchAccount = {
                                    viewModel.loadChannels()
                                    showAccountSelector = true
                                },
                                onOpenHistory = {
                                    navigator.push(AppRoute.History)
                                    viewModel.loadHistory(force = true)
                                },
                                onOpenWatchLater = {
                                    navigator.push(AppRoute.WatchLater)
                                    viewModel.syncWatchLaterIfChanged()
                                },
                                onOpenLikedVideos = {
                                    navigator.push(AppRoute.LikedVideos)
                                    viewModel.syncLikedVideosIfChanged()
                                },
                                onOpenPlaylists = {
                                    navigator.push(AppRoute.Playlists)
                                    viewModel.syncPlaylistsIfChanged()
                                },
                                onOpenPlaylist = { playlist ->
                                    viewModel.openDetail(
                                        browseId = playlist.browseId,
                                        title = playlist.title,
                                        subtitle = playlist.subtitle,
                                        thumbnailUrl = playlist.thumbnailUrl,
                                        type = BrowseType.PLAYLIST,
                                    )
                                },
                                onOpenDownloads = { navigator.push(AppRoute.Downloads) },
                                onPlayVideo = { song ->
                                    if (song.isShort) {
                                        openShortInPlayer(
                                            ShortVideo(
                                                videoId = song.videoId,
                                                title = song.title,
                                                channelName = song.artist,
                                                channelId = song.artistId,
                                                thumbnailUrl = song.thumbnailUrl.orEmpty()
                                                    .ifBlank { "https://i.ytimg.com/vi/${song.videoId}/frame0.jpg" },
                                            ),
                                        )
                                    } else {
                                        playRadio(
                                            song.copy(isVideo = true),
                                            QueueSource(historyLabel, PlaybackSourceType.HISTORY),
                                        )
                                    }
                                },
                                onPlayWatchLaterVideo = { song ->
                                    if (song.isShort) {
                                        openShortInPlayer(
                                            ShortVideo(
                                                videoId = song.videoId,
                                                title = song.title,
                                                channelName = song.artist,
                                                channelId = song.artistId,
                                                thumbnailUrl = song.thumbnailUrl.orEmpty()
                                                    .ifBlank { "https://i.ytimg.com/vi/${song.videoId}/frame0.jpg" },
                                            ),
                                        )
                                    } else {
                                        playRadio(
                                            song.copy(isVideo = true),
                                            QueueSource("Watch later", PlaybackSourceType.BROWSE, "VLWL"),
                                        )
                                    }
                                },
                                onPlayLikedVideo = { song ->
                                    if (song.isShort) {
                                        openShortInPlayer(
                                            ShortVideo(
                                                videoId = song.videoId,
                                                title = song.title,
                                                channelName = song.artist,
                                                channelId = song.artistId,
                                                thumbnailUrl = song.thumbnailUrl.orEmpty()
                                                    .ifBlank { "https://i.ytimg.com/vi/${song.videoId}/frame0.jpg" },
                                            ),
                                        )
                                    } else {
                                        playRadio(
                                            song.copy(isVideo = true),
                                            QueueSource("Liked videos", PlaybackSourceType.BROWSE, "VLLL"),
                                        )
                                    }
                                },
                                contentPadding = listPadding,
                            )
                            }
                            }
                            }
                        }
                    }
                    // A pushed page keeps its saved state — a scroll position,
                    // a search typed into Settings — for as long as it is on
                    // the stack, so coming back to it finds it as it was left.
                    // Tabs keep theirs hoisted above, as they always have.
                    //
                    // The playing bars hold still with the player up, the app in
                    // the background, or this page on its way out: each frame of
                    // them redraws the page under the glass, for nobody.
                    val barsMotion = LocalPlayingBarsMotion.current && transition.targetState == EnterExitState.Visible
                    CompositionLocalProvider(LocalPlayingBarsMotion provides barsMotion) {
                        if (destination is AppDestination.Tab) {
                            pageContent()
                        } else {
                            pageKeysSeen += key
                            pageStates.SaveableStateProvider(key, pageContent)
                        }
                    }
                }
                }

                // The top-bar footprint is transparent on every page so the
                // shared app-level gradient is continuous; its controls float
                // as separate circles in both the glass and blur materials.
                // Apple's scroll edge: what passes up under the status bar and the
                // controls is blurred — hardest at the top, none just below the
                // controls — rather than faded out to the page colour. With the
                // Progressive Blur setting off, or under reduce dynamic blur,
                // the bottom floor's own fade stands in, turned upside down, so
                // both edges share its curve and colour.
                // On an artist page the photograph and logo run up under the status
                // bar, and either across them would only muddy them. It comes in as
                // the page scrolls past that header, when content starts passing
                // under the bar and needs the cover.
                //
                // Home's wordmark sits up there too, lifted under the bar by
                // HOME_TITLE_LIFT, and at rest the fade washed it out. It is held
                // off the same way, from the first pixel of scroll rather than
                // partway through, since the wordmark is the top of its heading.
                val artistListState = detail
                    ?.takeIf { isDetailVisible && it.type == BrowseType.ARTIST }
                    ?.let { detailListStates.getOrPut(it.browseId) { LazyListState() } }
                val homeHeadingVisible = route == null && detail == null && selectedTab == TAB_HOME
                val headerListState = artistListState ?: homeListState.takeIf { homeHeadingVisible }
                val fadeStart = if (artistListState != null) TOP_FADE_START else 0f
                val fadeRamp = if (artistListState != null) TOP_FADE_RAMP else 1f
                val topFadeAlpha by remember(headerListState, fadeStart, fadeRamp) {
                    derivedStateOf {
                        val list = headerListState ?: return@derivedStateOf 1f
                        if (list.firstVisibleItemIndex > 0) return@derivedStateOf 1f
                        val header = list.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == 0 }?.size?.toFloat()
                            ?: return@derivedStateOf 0f
                        ((list.firstVisibleItemScrollOffset - header * fadeStart) /
                            (header * fadeRamp)).coerceIn(0f, 1f)
                    }
                }
                if (!watchOpaqueCover && !inShortsTab) {
                    if (reduceDynamicBlur || !progressiveBlur) {
                        BottomFadeScrim(
                            pageColor = chromePageColor,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .rotate(180f)
                                .graphicsLayer { alpha = topFadeAlpha },
                        )
                    } else {
                        TopFadeBlur(
                            hazeState = hazeState,
                            pageColor = chromePageColor,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .graphicsLayer { alpha = topFadeAlpha },
                        )
                    }
                }

                if (!watchOpaqueCover) {
                    val topBarTab = if (mainTabPagerState.isScrollInProgress) {
                        mapVisualToTab(mainTabPagerState.currentPage)
                    } else {
                        selectedTab
                    }
                    CompositionLocalProvider(
                        LocalGlassTintOverride provides chromeGlassTint,
                    ) {
                        FrostedTopBar(
                            title = when (route) {
                        AppRoute.Downloads -> stringResource(R.string.downloads)
                        AppRoute.History -> stringResource(R.string.history)
                        AppRoute.WatchLater -> "Watch later"
                        AppRoute.LikedVideos -> "Liked videos"
                        AppRoute.Playlists -> "Playlists"
                        AppRoute.Search -> stringResource(R.string.search)
                        AppRoute.Account -> "Account"
                        AppRoute.Settings -> stringResource(R.string.settings)
                        is AppRoute.SettingsSection -> stringResource(route.category.title)
                        is AppRoute.SettingsChoice -> stringResource(route.choice.title)
                        null -> detail?.title ?: tabs[topBarTab].label
                    },
                    transparentBackdrop = true,
                    artworkPageChrome = true,
                    backButtonHazeState = if (rootHazeActive) hazeState else null,
                    trailingTitle = null,
                    leading = if (route == null && detail == null && topBarTab == TAB_HOME) {
                        { TopBarBrandPill(hazeState = if (rootHazeActive) hazeState else null) }
                    } else {
                        null
                    },
                    scrolled = {
                        when {
                            route != null -> true
                            detail != null -> detailScrolled
                            else -> scrolled
                        }
                    },
                    refreshing = currentFeed != null && currentFeed in refreshing,
                    pullFraction = { currentPull?.distanceFraction ?: 0f },
                    onBack = when {
                        route != null || detail != null -> goBack
                        else -> null
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                    accessory = if (
                        route == AppRoute.Search && detail == null
                    ) {
                        {
                            val keyboard = LocalSoftwareKeyboardController.current
                            LaunchedEffect(searchFocusRequested) {
                                if (searchFocusRequested) {
                                    searchFieldFocus.requestFocus()
                                    keyboard?.show()
                                    searchFocusRequested = false
                                }
                            }
                            SearchField(
                                query = query,
                                onQueryChange = viewModel::onQueryChange,
                                onSubmit = viewModel::submitSearch,
                                focusRequester = searchFieldFocus,
                                placeholder = org.jetbrains.compose.resources.stringResource(
                                    SharedRes.string.search_hint,
                                ),
                            )
                        }
                    } else null,
                    actions = {
                        // Only worth surfacing where there's room for it and it won't
                        // be mistaken for a per-page action — Home, at rest.
                        if (route == null && detail == null && topBarTab == TAB_HOME) {
                            updateNotice?.let { update ->
                                IconButton(onClick = { showUpdateDialog = true }) {
                                    Icon(
                                        // An arrow rising out of a bar, not the
                                        // little phone-with-an-arrow: at 24dp the
                                        // handset outline is mush, and the glyph
                                        // has to read as "newer version" rather
                                        // than as "something about your device".
                                        Icons.Rounded.Upgrade,
                                        contentDescription = stringResource(R.string.update_available, update.version),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        if (!(route != null && AppRoute.Settings in navigator)) {
                            if (route == null && detail == null) {
                                IconButton(
                                    onClick = {
                                        viewModel.onQueryChange("")
                                        searchFocusRequested = true
                                        navigator.push(AppRoute.Search)
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.search),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (topBarTab == TAB_YOU) {
                                    IconButton(
                                        onClick = { navigator.push(AppRoute.Settings) },
                                    ) {
                                        Icon(
                                            Icons.Rounded.Settings,
                                            contentDescription = stringResource(R.string.settings),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                            val detailIconTint = chromeGlassTint.onTint ?: MaterialTheme.colorScheme.onSurface
                            if (isReleaseDetail) {
                                val releaseSongs = (detail.songs as? UiState.Success)?.data.orEmpty()
                                if (releaseSongs.isNotEmpty()) {
                                    IconButton(onClick = { detailSearching = !detailSearching }) {
                                        Icon(
                                            if (detailSearching) Icons.Rounded.Close else BitChordIcons.Search,
                                            contentDescription = stringResource(
                                                if (detailSearching) R.string.close_search else R.string.search_this_list,
                                            ),
                                            tint = detailIconTint,
                                        )
                                    }
                                }
                                if (detail.type != BrowseType.PLAYLIST) {
                                    IconButton(
                                        onClick = { songSortMenuOpen = true },
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = stringResource(R.string.sort_songs),
                                            tint = detailIconTint,
                                        )
                                    }
                                }
                                if (releaseSongs.isNotEmpty()) {
                                    IconButton(
                                        modifier = Modifier.menuAnchor(),
                                        onClick = {
                                            openBrowseMenu(BrowseTarget(
                                                browseId = detail.browseId,
                                                title = detail.title,
                                                subtitle = detail.subtitle,
                                                thumbnailUrl = detail.thumbnailUrl,
                                                type = detail.type,
                                                songs = releaseSongs.sortedForDetail(songSort).map { song ->
                                                    if (detail.type == BrowseType.ALBUM) {
                                                        song.copy(albumName = song.albumName ?: detail.title)
                                                    } else {
                                                        song
                                                    }
                                                },
                                                fromCard = false,
                                                downloadId = downloadIdFor(detail.browseId),
                                            ))
                                        },
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreHoriz,
                                            contentDescription = stringResource(R.string.more),
                                            tint = detailIconTint,
                                        )
                                    }
                                }
                            }
                            if (detail != null && detail.type == BrowseType.ARTIST &&
                                detail.browseId.startsWith("UC")
                            ) {
                                IconButton(
                                    onClick = {
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(
                                                Intent.EXTRA_TEXT,
                                                "https://www.youtube.com/channel/${detail.browseId}",
                                            )
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, detail.title))
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.IosShare,
                                        contentDescription = stringResource(R.string.share),
                                        tint = detailIconTint,
                                    )
                                }
                            }
                            // Left of the account photo, and only there while
                            // there is a batch to report on — see
                            // [TopBarDownloadButton], which decides that for
                            // itself rather than being told. Not on the page it
                            // opens, where it would only lead back to itself.
                            if (route != AppRoute.Downloads) {
                                TopBarDownloadButton(onClick = { navigator.push(AppRoute.Downloads) })
                            }
                            // Not on detail pages (release or channel): album/playlist
                            // pills carry their own controls, and channel pages keep only
                            // the share action without account switching.
                            if (detail == null) TopBarAccountButton(
                                account = account,
                                onClick = {
                                    if (signedIn) {
                                        viewModel.loadChannels()
                                        showAccountSelector = true
                                    } else navigator.push(AppRoute.Settings)
                                },
                                onSwipeProfile = { forward -> viewModel.stepProfile(forward) },
                            )
                        }
                    },
                )
                    }
                }

                // Keep the Watch overlay inside the root appBackdrop / hazeSource box so the
                // floating bottom bar samples and refracts the Video Player content just like Home.
                if (watchInActivity) {
                    BackHandler(enabled = showNowPlaying) { dismissPlayer() }
                    InActivityWatchPlayerOverlay(
                        showNowPlaying = showNowPlaying,
                        playerDock = playerDock,
                        playerSheetMotion = playerSheetMotion,
                        reducePlayerMotion = reducePlayerMotion,
                        modifier = if (rootHazeActive) Modifier.hazeSource(hazeState) else Modifier,
                        content = { nowPlaying(activeWatchSong) },
                    )
                }
                }

                val playerTargetOpen = showNowPlaying && !playerSheetMotion.closing
                val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val inSettings = route == AppRoute.Settings ||
                    route == AppRoute.Account ||
                    route is AppRoute.SettingsSection ||
                    route is AppRoute.SettingsChoice
                if (!watchFullscreenSettled && !imeVisible && !(inSettings && !showNowPlaying)) {
                    // Drawn before the bars so their own glass reads on top of it.
                    // Keep the same tall bottom fade active in both Home and Portrait Watch so
                    // the bottom haze around the bar does not shrink or pop during transitions,
                    // and slide it smoothly down/up with fullscreen progress.
                    BottomFadeScrim(
                        withMiniPlayer = (player.song != null || activeWatchSong != null) && !inShortsViewActive,
                        pageColor = chromePageColor,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer {
                                val p = watchFullscreenProgress.floatValue.coerceIn(0f, 1f)
                                translationY = size.height * p
                                alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                            },
                    )

                    FloatingBarsTapGuard(
                        barsHeight = {
                            if (watchFullscreenProgress.floatValue > 0.05f) 0 else floatingBarsHeight.intValue
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                var navBarInlineBeforeShorts by remember { mutableStateOf<Boolean?>(null) }
                // One tab handler, whichever bar is drawing it.
                // A tab is a fresh start: everything pushed over the old one —
                // routes and release pages alike — goes with it.
                val onTabSelected: (Int) -> Unit = { index ->
                    if (showNowPlaying) dismissPlayer()
                    val hadOverlay = navigator.entries.isNotEmpty() || detail != null
                    val fromTab = mapVisualToTab(mainTabPagerState.currentPage)
                    navigator.clear()
                    if (index == TAB_SHORTS && selectedTab != TAB_SHORTS) {
                        viewModel.onShortsTabSelected()
                    }
                    // Expand synchronously in the same snapshot as leaving Shorts so
                    // InlineBar never recomposes without its accessory before exiting
                    // (which snapped the Home circle to the center for a few frames).
                    if (fromTab == TAB_SHORTS && index != TAB_SHORTS &&
                        (player.song == null || navBarInlineBeforeShorts != true)
                    ) {
                        navBarScroll.expand()
                        navBarInlineBeforeShorts = null
                    }
                    selectedTab = index
                    tabScrollJob?.cancel()
                    val token = ++tabJumpToken
                    if (tabSwap != null) {
                        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                            tabSwap = null
                            mainTabPagerState.requestScrollToPage(fromTab)
                        }
                    }
                    if (hadOverlay || reducePlayerMotion || fromTab == index) {
                        tabClickTarget = index
                        tabScrollJob = tabScrollScope.launch {
                            try {
                                mainTabPagerState.scrollToPage(index)
                            } finally {
                                if (tabJumpToken == token) tabClickTarget = null
                            }
                        }
                    } else if (kotlin.math.abs(index - fromTab) > 1) {
                        // Temporarily swap the destination tab into the adjacent pager slot
                        // so tapping Home -> You slides directly without showing Shorts/Subs.
                        val adjacentSlot = if (index > fromTab) fromTab + 1 else fromTab - 1
                        tabClickTarget = index
                        tabSwap = adjacentSlot to index
                        tabScrollJob = tabScrollScope.launch {
                            try {
                                mainTabPagerState.animateScrollToPage(
                                    page = adjacentSlot,
                                    animationSpec = tween(durationMillis = 320, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                )
                                if (tabJumpToken == token) {
                                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                                        tabSwap = null
                                        mainTabPagerState.requestScrollToPage(index)
                                    }
                                }
                            } finally {
                                if (tabJumpToken == token) {
                                    if (tabSwap != null) {
                                        val resting = mapVisualToTab(mainTabPagerState.currentPage)
                                        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                                            tabSwap = null
                                            mainTabPagerState.requestScrollToPage(resting)
                                        }
                                    }
                                    tabClickTarget = null
                                }
                            }
                        }
                    } else {
                        tabClickTarget = index
                        tabScrollJob = tabScrollScope.launch {
                            try {
                                mainTabPagerState.animateScrollToPage(
                                    page = index,
                                    animationSpec = tween(durationMillis = 290, easing = com.music.bitchord.ui.components.SmoothFluidEasing),
                                )
                            } finally {
                                if (tabJumpToken == token) tabClickTarget = null
                            }
                        }
                    }
                }

                val haptics = rememberHaptics()
                val scrollScope = rememberCoroutineScope()
                var scrollJob by remember { mutableStateOf<Job?>(null) }
                /** Scroll the current tab's list back to top when the active tab is tapped. */
                val onActiveTabTap: () -> Unit = fun() {
                    if (route != null || detail != null) return
                    haptics.play(Haptic.Select)
                    scrollJob?.cancel()
                    scrollJob = scrollScope.launch {
                        currentListState.scrollToTopEased()
                    }
                }

                val inShortsPlayer = selectedTab == TAB_SHORTS && route == null && detail == null && !playerTargetOpen
                // Start the single-bar collapse / expand + Mini Player <-> Short title cross-fade
                // on the first pixel of a swipe toward or away from Shorts (zero per-frame recomposition).
                val targetTabForBar = tabClickTarget ?: mainTabPagerState.targetPage
                val shortsBarActive = targetTabForBar == TAB_SHORTS &&
                    route == null && detail == null && !playerTargetOpen
                val pipEligible = !inShortsPlayer &&
                    player.song?.let { showsMusicVideo(it) } == true &&
                    (showNowPlaying || player.isPlaying)
                LaunchedEffect(pipEligible, player.isPlaying, player.hasNext, videoAspect) {
                    PipController.syncState(
                        eligible = pipEligible,
                        isPlaying = player.isPlaying,
                        hasNext = player.hasNext,
                        aspectRatio = videoAspect,
                    )
                }
                navBarScroll.inlineBehavior = if (player.song != null && !shortsBarActive && !playerTargetOpen) {
                    com.music.bitchord.ui.components.floatingtabbar.FloatingTabBarInlineBehavior.OnScrollDown
                } else {
                    com.music.bitchord.ui.components.floatingtabbar.FloatingTabBarInlineBehavior.Never
                }
                var navBarInlineBeforePlayer by remember { mutableStateOf<Boolean?>(null) }
                LaunchedEffect(playerTargetOpen) {
                    if (playerTargetOpen) {
                        if (navBarInlineBeforePlayer == null) {
                            navBarInlineBeforePlayer = navBarScroll.isInline
                        }
                        if (navBarScroll.isInline) {
                            navBarScroll.expand()
                        }
                    } else {
                        when (navBarInlineBeforePlayer) {
                            true -> if (player.song != null || shortsBarActive) navBarScroll.inline()
                            false -> if (!shortsBarActive) navBarScroll.expand()
                            null -> Unit
                        }
                        navBarInlineBeforePlayer = null
                    }
                }
                LaunchedEffect(player.song == null, shortsBarActive) {
                    if (player.song == null && !shortsBarActive) navBarScroll.expand()
                }
                LaunchedEffect(shortsBarActive) {
                    if (!shortsBarActive) {
                        when (navBarInlineBeforeShorts) {
                            true -> if (player.song != null) navBarScroll.inline() else navBarScroll.expand()
                            false -> navBarScroll.expand()
                            null -> Unit
                        }
                        navBarInlineBeforeShorts = null
                    } else {
                        if (navBarInlineBeforeShorts == null) {
                            navBarInlineBeforeShorts = navBarScroll.isInline
                        }
                        navBarScroll.inline()
                    }
                }
                LaunchedEffect(inShortsPlayer) {
                    if (!inShortsPlayer) {
                        com.music.bitchord.ui.player.ShortsPlayerEngine.pause()
                    } else {
                        MusicVideoEngine.pauseForExternalMedia()
                        controller?.pause()
                    }
                }
                LaunchedEffect(inShortsPlayer, appForeground) {
                    if (inShortsPlayer && !appForeground) {
                        com.music.bitchord.ui.player.ShortsPlayerEngine.pause()
                    } else if (!appForeground && !PipController.isInPip.value) {
                        MusicVideoEngine.onAppBackgrounded()
                    }
                }
                val displaySelectedTab = if (mainTabPagerState.isScrollInProgress && tabClickTarget == null) {
                    mainTabPagerState.targetPage
                } else {
                    selectedTab
                }
                val forceNavBarInline: Boolean? = when {
                    shortsBarActive -> true
                    player.song == null -> false
                    navBarInlineBeforeShorts == false -> false
                    else -> null
                }
                if (!watchFullscreenSettled && !imeVisible && !(inSettings && !showNowPlaying)) {
                CompositionLocalProvider(LocalGlassTintOverride provides chromeGlassTint) {
                AppBottomNavRegion(
                    inShortsPlayer = shortsBarActive,
                    forceInline = forceNavBarInline,
                    activeShort = activeShort,
                    player = player,
                    tabs = tabs,
                    selectedTab = displaySelectedTab,
                    navBarScroll = navBarScroll,
                    hazeState = hazeState,
                    queueNotice = queueNotice,
                    playPauseBusy = playPauseBusy,
                    showNowPlaying = showNowPlaying,
                    activeDock = activeDock,
                    playerSheetMotion = playerSheetMotion,
                    reducePlayerMotion = reducePlayerMotion,
                    fullscreenProgress = { watchFullscreenProgress.floatValue },
                    onMeasureHeight = { floatingBarsHeight.intValue = it },
                    onMeasureNavBarHeight = { navBarOnlyHeightPx.intValue = it },
                    onTabSelected = onTabSelected,
                    onActiveTabTap = onActiveTabTap,
                    onGoHome = {
                        onTabSelected(TAB_HOME)
                    },
                    onOpenShortChannel = { chId, chName, avatar ->
                        viewModel.openDetail(
                            browseId = chId,
                            title = chName,
                            subtitle = "Channel",
                            thumbnailUrl = avatar,
                            type = BrowseType.ARTIST,
                        )
                    },
                    onPlayPause = { togglePlayPause() },
                    onNext = { controller?.seekToNextMediaItem() },
                    onPrevious = { controller?.seekToPrevious() },
                    onExpandPlayer = if (reducePlayerMotion) {
                        { showNowPlaying = true }
                    } else {
                        playerSheetMotion::open
                    },
                    onDismissMiniPlayer = {
                        ++playRequestGeneration
                        activeRadioSeed = null
                        navBarScroll.expand()
                        optimisticWatchSong = null
                        showNowPlaying = false
                        controller?.let { c ->
                            c.playWhenReady = false
                            c.sendCustomCommand(
                                androidx.media3.session.SessionCommand(
                                    com.music.bitchord.playback.ACTION_CLEAR_BOUNDED_CONTEXT,
                                    android.os.Bundle.EMPTY,
                                ),
                                android.os.Bundle.EMPTY,
                            )
                            c.stop()
                            c.clearMediaItems()
                        }
                    },
                )
                }
                }
            }

        }

        val effectiveSheetSong = optimisticWatchSong?.takeIf {
            showNowPlaying && player.song?.videoId != it.videoId
        } ?: playerSong
        val playerRaised = showNowPlaying && effectiveSheetSong != null
        val watchHandledInActivity = playerRaised && effectiveSheetSong.isVideo == true

        // ---- Long-press track actions ----
        // One body for every frame the track menu comes in: the panel hung off
        // a ⋮ or the player's ⋯, and the one a held row lifts into. Every
        // callback below is the same in each; only the frame differs.
        val songMenuBody: @Composable (Song) -> Unit = { heldSong ->
            // Set by whoever opened it — see [menuFromPlayer]. It cannot be
            // read off the player's own visibility any more, because on a
            // tablet the player is visible whatever the menu was opened from.
            val fromPlayer = menuFromPlayer
            val fromQueue = menuFromQueue
            // A row from search results, recents or a feed rarely knows which
            // album or artist page it belongs to, which left the menu with no
            // way to get there. Ask as the menu opens, the way the player
            // backfills its own track — the player's copy is already kept in
            // sync above, so it is left alone here.
            val needsLinks = (!fromPlayer || fromQueue) && !heldSong.isVideo &&
                heldSong.localUri == null &&
                heldSong.videoId.isNotBlank() &&
                (heldSong.albumId == null || heldSong.artistId == null)
            var menuLinks by remember(heldSong.videoId) { mutableStateOf<Song?>(null) }
            var menuLinksLoading by remember(heldSong.videoId) { mutableStateOf(needsLinks) }
            LaunchedEffect(heldSong.videoId, needsLinks) {
                if (!needsLinks) return@LaunchedEffect
                menuLinksLoading = true
                menuLinks = YtMusicRepository.trackLinks(heldSong.videoId).getOrNull()
                menuLinksLoading = false
            }
            val song = menuLinks?.takeIf { needsLinks && it.videoId == heldSong.videoId }?.let { extra ->
                heldSong.copy(
                    artistId = heldSong.artistId ?: extra.artistId,
                    albumId = heldSong.albumId ?: extra.albumId,
                    albumName = heldSong.albumName ?: extra.albumName,
                )
            } ?: heldSong
            val share: () -> Unit = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=${song.videoId}")
                }
                context.startActivity(Intent.createChooser(sendIntent, song.title))
                songActions = null
            }
            val openPage: (String, String, String, BrowseType) -> Unit = { id, title, sub, type ->
                songActions = null
                dismissPlayer()
                val art = song.thumbnailUrl.takeUnless { type == BrowseType.ARTIST }
                viewModel.openDetail(id, title, sub, art, type)
            }
            LaunchedEffect(song.videoId) { viewModel.loadSongMenu(song.videoId) }
            val editable = viewModel.editablePlaylist(detail?.browseId)
                ?.takeIf { !fromPlayer && song.setVideoId != null }
            SongActionsMenu(
                song = song,
                fromQueue = fromQueue,
                signedIn = signedIn,
                likeStatus = likeStatusOf(song),
                onPlayNext = { playNext(song); songActions = null },
                onAddToQueue = { addToQueue(song); songActions = null },
                onStartRadio = { startRadio(song); songActions = null },
                onDownload = { downloadSong(song) },
                onToggleLike = { toggleLikeOf(song) },
                onToggleDislike = {
                    val previousStatus = viewModel.toggleDislike(song.videoId)
                    if (
                        previousStatus != null &&
                        shouldSkipAfterDislike(
                            previousStatus = previousStatus,
                            targetVideoId = song.videoId,
                            currentVideoId = player.song?.videoId,
                        )
                    ) {
                        controller?.seekToNextMediaItem()
                    }
                },
                inWatchLater = song.videoId in watchLaterIds,
                onToggleWatchLater = if (signedIn && song.localUri == null && song.videoId.isNotBlank()) {
                    {
                        songActions = null
                        toggleWatchLaterWithNotice(song)
                    }
                } else {
                    null
                },
                onAddToPlaylist = {
                    songActions = null
                    viewModel.loadPlaylists()
                    playlistTarget = song
                },
                onRemoveFromPlaylist = editable?.let {
                    {
                        songActions = null
                        viewModel.removeFromPlaylist(it.browseId, song)
                    }
                },
                onRemoveFromHistory = song.feedbackToken?.takeIf { menuFromHistory }?.let { token ->
                    {
                        songActions = null
                        viewModel.removeFromHistory(token, onFailure = {
                            showQueueNotice(context.getString(R.string.remove_from_history_failed))
                        })
                    }
                },
                onNotInterested = if (menuFromHome && song.videoId.isNotBlank()) {
                    {
                        songActions = null
                        viewModel.dismissHomeVideo(song)
                        showQueueNotice(context.getString(R.string.not_interested_feedback))
                    }
                } else {
                    null
                },
                onDontSuggestChannel = if (menuFromHome && (song.artistId != null || song.artist.isNotBlank())) {
                    {
                        songActions = null
                        viewModel.dismissHomeChannel(song)
                        showQueueNotice(context.getString(R.string.dont_suggest_channel_feedback))
                    }
                } else {
                    null
                },
                onOpenAlbum = { id ->
                    openPage(
                        id,
                        song.albumName ?: song.title,
                        song.artist,
                        BrowseType.ALBUM,
                    )
                },
                onOpenArtist = { id ->
                    openPage(id, song.artist, context.getString(R.string.artist), BrowseType.ARTIST)
                },
                resolvingLinks = if (fromPlayer && !fromQueue) linksLoading else needsLinks && menuLinksLoading,
                onShare = share.takeIf { song.videoId.isNotBlank() },
                onCopyLog = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        scope.launch {
                            val text = TrackLog.forTrack(song, NerdStats.current.value)
                            clipboard.setClipEntry(
                                android.content.ClipData.newPlainText("PrismTube log", text).toClipEntry(),
                            )
                            Toast.makeText(
                                context,
                                context.resources.getQuantityString(
                                    R.plurals.log_copied_line_count,
                                    text.lineSequence().count(),
                                    text.lineSequence().count(),
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                } else {
                    null
                },
            )
        }
        // ---- Now Playing (Modal fallback for audio-only or fullscreen landscape) ----
        if (playerRaised && !watchHandledInActivity) {
            NowPlayingModalSheet(
                playerSheetMotion = playerSheetMotion,
                playerDock = playerDock,
                activeDock = activeDock,
                reducePlayerMotion = reducePlayerMotion,
                watchHandledInActivity = watchHandledInActivity,
                reduceDynamicBlur = reduceDynamicBlur,
                songActions = songActions,
                songMenuOrigin = songMenuOrigin,
                songMenuAnchor = songMenuAnchor,
                menuFromPlayer = menuFromPlayer,
                menuFromQueue = menuFromQueue,
                onDismissSheet = { showNowPlaying = false },
                onClearSongActions = { songActions = null },
                onOpenPreviewAlbum = { song ->
                    song.albumId?.let { id ->
                        songActions = null
                        dismissPlayer()
                        viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                    }
                },
                nowPlayingContent = { effectiveSheetSong.let { song -> nowPlaying(song) } },
                songMenuBody = songMenuBody,
            )
        }

        // ---- Track menu ----
        // In a recompose scope of its own: whether a menu is up is read in
        // here, and read in the app's own body it recomposed all of the app
        // on the frame the menu starts to grow — the stutter at the start of
        // its spring, blur or no blur.
        Isolated {
            val pageMenuGlassTint = rememberSeamlessGlassTint(
                palette = if (detail != null &&
                    (detail.type == BrowseType.ALBUM ||
                        detail.type == BrowseType.PLAYLIST ||
                        detail.type == BrowseType.ARTIST)
                ) detailPalette else null,
                reduceMotion = reducePlayerMotion,
            )
            // Drawn over everything, tab bar and mini player included, and kept
            // composed through its own exit — so it is not gated on songActions.
            CompositionLocalProvider(LocalGlassTintOverride provides pageMenuGlassTint) {
                HeldContextMenu(
                    item = songActions?.takeUnless { menuFromPlayer && !watchHandledInActivity && playerRaised },
                    held = songMenuOrigin,
                    hazeState = hazeState,
                    onDismiss = { songActions = null },
                    preview = if (menuFromQueue) {
                        { song -> com.music.bitchord.ui.player.QueueSongPreview(song) }
                    } else null,
                    // Tapping the lifted track opens its album, as Apple Music's does.
                    onPreviewClick = { song ->
                        song.albumId?.let { id ->
                            songActions = null
                            dismissPlayer()
                            viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                        }
                    },
                ) { song ->
                    songMenuBody(song)
                }
                // A tap on a ⋮ — or on the player's ⋯ while the player is part of the
                // page, as on a tablet — hangs the same menu off that button. While the
                // player is a sheet the sheet draws its own (above), so it can sit
                // over the player and blur it.
                // A player menu goes with the player: left up, it would carry on here,
                // over the page.
                LaunchedEffect(playerRaised) {
                    if (!playerRaised && menuFromPlayer) songActions = null
                }
                IosMenuPopover(
                    item = songActions?.takeIf { songMenuOrigin == null && !(menuFromPlayer && !watchHandledInActivity && playerRaised) },
                    anchor = songMenuAnchor,
                    onDismiss = { songActions = null },
                    hazeState = hazeState,
                ) { song ->
                    songMenuBody(song)
                }
            }
            // A closed menu forgets where it was held and what it hung off, so
            // whatever opens it next starts from nothing.
            LaunchedEffect(songActions == null) {
                if (songActions == null) {
                    songMenuOrigin = null
                    songMenuAnchor = null
                    menuFromQueue = false
                    menuFromHistory = false
                    menuFromHome = false
                }
            }
        }

        queuePlaylistSongs?.let { targets ->
            val completion = queuePlaylistCompletion
            val finish: (Boolean) -> Unit = { completed ->
                completion?.complete(completed)
                if (queuePlaylistCompletion === completion) queuePlaylistSongs = null
            }
            key(completion) {
                QueuePlaylistPicker(
                    songs = targets,
                    viewModel = viewModel,
                    onNotice = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
                    onComplete = { finish(true) },
                    onDismiss = { finish(false) },
                )
            }
        }

        // ---- Add to playlist / new playlist ----
        // One sheet for both, because they are one decision: the list of
        // playlists with a way to make another. `creatingPlaylist` opens it
        // straight onto the form, which is what the Library tile means.
        LaunchedEffect(inShortsViewActive) {
            if (!inShortsViewActive) {
                shortCommentsTarget = null
                shortCaptionsTarget = null
            }
        }
        shortCaptionsTarget?.let { target ->
            androidx.activity.compose.BackHandler { shortCaptionsTarget = null }
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            var tracks by remember(target.videoId) {
                mutableStateOf<List<com.music.bitchord.data.model.VideoCaptionTrack>>(emptyList())
            }
            LaunchedEffect(target.videoId) {
                tracks = YtMusicRepository.youtubeCaptions(target.videoId).getOrNull().orEmpty()
            }
            val selectedTrack = shortsCaptionLang?.let { lang ->
                tracks.firstOrNull { it.languageCode.equals(lang, ignoreCase = true) }
                    ?: tracks.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                    ?: tracks.firstOrNull()
            }
            com.music.bitchord.ui.player.VideoCaptionsSheet(
                hazeState = hazeState,
                tracks = tracks,
                selected = selectedTrack,
                onSelect = { chosen ->
                    shortsCaptionLang = chosen?.languageCode
                },
                onDismiss = { shortCaptionsTarget = null },
                bottomPadding = navBottom.coerceAtLeast(15.dp) + 76.dp,
            )
        }
        shortCommentsTarget?.let { target ->
            androidx.activity.compose.BackHandler { shortCommentsTarget = null }
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            com.music.bitchord.ui.player.PlayerDrawer(
                hazeState = hazeState,
                title = listOfNotNull("Comments", target.commentCountText?.takeIf { it.isNotBlank() }).joinToString(" • "),
                onDismiss = { shortCommentsTarget = null },
                bottomPadding = navBottom.coerceAtLeast(15.dp) + 76.dp,
                scrollable = false,
                maxHeight = 520.dp,
                titleGap = 8.dp,
            ) {
                com.music.bitchord.ui.player.VideoCommentsContent(
                    continuation = target.commentsContinuation,
                    videoId = target.videoId,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                )
            }
        }

        saveSheetTarget?.let { target ->
            androidx.activity.compose.BackHandler { saveSheetTarget = null }
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            com.music.bitchord.ui.player.VideoSaveSheet(
                hazeState = hazeState,
                title = target.title,
                signedIn = signedIn,
                inWatchLater = target.videoId in watchLaterIds,
                onDismiss = { saveSheetTarget = null },
                onToggleWatchLater = {
                    saveSheetTarget = null
                    if (signedIn) {
                        toggleWatchLaterWithNotice(target)
                    } else {
                        webSession = WebSessionMode.SIGN_IN
                    }
                },
                onSaveToPlaylist = {
                    saveSheetTarget = null
                    if (signedIn) {
                        viewModel.loadPlaylists()
                        playlistTarget = target
                    } else {
                        webSession = WebSessionMode.SIGN_IN
                    }
                },
                onDownload = {
                    saveSheetTarget = null
                    downloadSong(target)
                },
                bottomPadding = navBottom.coerceAtLeast(15.dp) + 76.dp,
            )
        }

        if (playlistTarget != null || creatingPlaylist) {
            val target = playlistTarget
            val dismiss = {
                playlistTarget = null
                creatingPlaylist = false
            }
            PlaylistPickerSheet(
                playlists = playlists,
                loading = playlistsLoading,
                song = target,
                startCreating = target == null,
                onDismiss = dismiss,
                onAdd = { picked ->
                    target?.let { song ->
                        viewModel.addToPlaylists(picked, song) { added, alreadyThere, failed ->
                            // One line for the whole batch, saying the outcome
                            // that matters most: what went in, else that it was
                            // all there already, else that it didn't work.
                            showQueueNotice(
                                when {
                                    added > 1 -> context.resources.getQuantityString(
                                        R.plurals.added_to_playlists_notice, added, added,
                                    )
                                    added == 1 -> context.getString(R.string.song_added_to_playlist)
                                    alreadyThere > 0 && failed == 0 ->
                                        context.getString(R.string.song_already_in_playlist)
                                    else -> context.getString(R.string.failed)
                                },
                            )
                        }
                    }
                },
                onCreate = { title, privacy ->
                    viewModel.createPlaylist(title, privacy, target)
                },
            )
        }

        albumPlaylistTarget?.let { target ->
            PlaylistPickerSheet(
                playlists = playlists,
                loading = playlistsLoading,
                song = target.songs.firstOrNull(),
                headerTitle = target.title,
                onDismiss = { albumPlaylistTarget = null },
                onAdd = { picked ->
                    viewModel.addSongsToPlaylists(picked, target.songs) { added, alreadyThere, failed ->
                        showQueueNotice(
                            when {
                                added > 0 -> context.getString(R.string.song_added_to_playlist)
                                alreadyThere > 0 && failed == 0 -> context.getString(R.string.song_already_in_playlist)
                                else -> context.getString(R.string.failed)
                            },
                        )
                    }
                },
                onCreate = { title, privacy ->
                    viewModel.createPlaylistWithVideoIds(
                        title = title,
                        privacy = privacy,
                        videoIds = target.songs.map { it.videoId },
                        songs = target.songs,
                    )
                },
            )
        }

        // ---- Album / playlist actions ----
        // Opened by holding a card on any tab, or from the release page's own
        // overflow.
        val browseMenuBody: @Composable (BrowseTarget) -> Unit = { target ->
            val act: ((List<Song>) -> Unit) -> () -> Unit = { action ->
                {
                    browseActions = null
                    withBrowseSongs(target, action)
                }
            }
            LaunchedEffect(target.browseId) {
                viewModel.resolvePlaylistOwnership(target.browseId)
            }
            val ownedPlaylists by viewModel.playlistOwned.collectAsStateWithLifecycle()
            val playlist = target.browseId
                ?.takeIf { signedIn && ownedPlaylists[it] == true }
                ?.let { id -> playlists.firstOrNull { it.browseId == id } }
            val remote = target.browseId?.startsWith("local:") == false
            val downloadable = remote
            BrowseActionsMenu(
                target = target.copy(playlist = playlist),
                onRenameInSheet = {
                    browseRenameInSheet = true
                    browseMenuOrigin = null
                },
                startRenaming = browseRenameInSheet,
                onPlayNext = act(playSongsNext),
                onAddToQueue = act(addSongsToQueue),
                onPlay = act { songs ->
                    QueueShuffle.disableForNextQueue()
                    play(songs, 0)
                }.takeIf { target.fromCard },
                onShuffle = act { songs ->
                    // As on a release page: shuffle goes on before the queue
                    // is built, so it is built shuffled rather than played
                    // out of order.
                    QueueShuffle.enableForNextQueue()
                    play(songs, songs.indices.random())
                }.takeIf { target.fromCard },
                onAddToPlaylists = if (target.type == BrowseType.ALBUM && target.browseId != null && signedIn) {
                    {
                        browseActions = null
                        viewModel.loadPlaylists()
                        withBrowseSongs(target) { songs ->
                            if (songs.isNotEmpty()) albumPlaylistTarget = target.copy(songs = songs)
                        }
                    }
                } else {
                    null
                },
                isSaved = if (target.browseId != null && detail?.browseId == target.browseId) {
                    detail.library?.saved == true
                } else {
                    target.browseId?.removePrefix("VL")?.let { rawId ->
                        playlists.any { it.playlistId == rawId }
                    } == true
                },
                onToggleSave = target.browseId
                    ?.takeIf {
                        signedIn &&
                            detail?.browseId == it &&
                            target.type == BrowseType.PLAYLIST &&
                            !it.startsWith("local:") &&
                            playlist == null &&
                            !com.music.bitchord.data.model.isMixPlaylistId(it) &&
                            (it.startsWith("VLPL") || it.startsWith("PL"))
                    }
                    ?.let { id ->
                        {
                            browseActions = null
                            viewModel.toggleLibrary(id)
                        }
                    },
                onOpen = target.browseId
                    ?.takeIf { target.fromCard }
                    ?.let { id ->
                        {
                            browseActions = null
                            viewModel.openDetail(
                                browseId = id,
                                title = target.title,
                                subtitle = target.subtitle,
                                thumbnailUrl = target.thumbnailUrl,
                                type = target.type,
                            )
                        }
                    },
                // The one place a whole release is asked for, from a card and
                // from the release's own page alike — its header spends that
                // spot on the search now. Nothing on this device needs
                // fetching to be on it, so a local page is the exception.
                // What the target carries that the tracks don't is the
                // release's own name and cover, which is exactly what the
                // record wants.
                onDownloadAll = act { songs ->
                    startDownload(
                        songs,
                        target.browseId
                            ?.takeIf { target.type != BrowseType.ARTIST }
                            ?.let { id ->
                                DownloadTarget(
                                    id = id,
                                    title = target.title,
                                    subtitle = target.subtitle,
                                    thumbnailUrl = target.thumbnailUrl,
                                    playlist = target.type == BrowseType.PLAYLIST,
                                )
                            },
                    )
                }.takeIf { downloadable },
                // The same link a share off YouTube Music's own overflow
                // gives — built from the browse id rather than fetched,
                // since nothing about it depends on the tracks or the
                // account. Left off an artist card (Share there is a
                // channel link, not a release, and nobody asked for it)
                // and off anything with no real browse id behind it.
                onShare = target.browseId
                    ?.takeIf { remote && (target.type == BrowseType.ALBUM || target.type == BrowseType.PLAYLIST) }
                    ?.let { id ->
                        {
                            val url = if (target.type == BrowseType.PLAYLIST) {
                                "https://www.youtube.com/playlist?list=${id.removePrefix("VL")}"
                            } else {
                                "https://music.youtube.com/browse/$id"
                            }
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, url)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, target.title))
                            browseActions = null
                        }
                    },
                onRename = playlist?.let { p ->
                    { name: String ->
                        browseActions = null
                        viewModel.renamePlaylist(p, name)
                    }
                },
                onReorder = playlist?.let { p ->
                    {
                        browseActions = null
                        if (detail?.browseId != p.browseId) {
                            viewModel.openDetail(
                                browseId = p.browseId,
                                title = p.title,
                                subtitle = p.subtitle,
                                thumbnailUrl = p.thumbnailUrl,
                                type = BrowseType.PLAYLIST,
                            )
                        }
                        detailSearching = false
                        reorderTarget = p
                        reorderEntries = UiState.Loading
                        reorderSaving = false
                        viewModel.loadPlaylistEntries(p) { result ->
                            if (reorderTarget != p) return@loadPlaylistEntries
                            reorderEntries = result.fold(
                                onSuccess = { UiState.Success(it) },
                                onFailure = { UiState.Error(context.getString(R.string.failed)) },
                            )
                        }
                    }
                },
                onDelete = playlist?.let { p ->
                    {
                        browseActions = null
                        viewModel.deletePlaylist(p)
                    }
                },
                onDeleteDownload = target.downloadId?.let { id ->
                    {
                        browseActions = null
                        scope.launch { Downloads.deleteCollection(context, id) }
                    }
                },
            )
        }
        // In a recompose scope of its own, as the track menu's is.
        Isolated {
            // Rename is a text field and a keyboard, which have no place on a menu
            // floating over the page: the menu hands it on, and the form comes up
            // here on a sheet of its own.
            browseActions?.takeIf { browseRenameInSheet }?.let { target ->
                ModalBottomSheet(
                    onDismissRequest = { browseActions = null },
                    sheetMaxWidth = 640.dp,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    browseMenuBody(target)
                }
            }
            val browseMenuGlassTint = rememberSeamlessGlassTint(
                palette = if (detail != null &&
                    (detail.type == BrowseType.ALBUM ||
                        detail.type == BrowseType.PLAYLIST ||
                        detail.type == BrowseType.ARTIST)
                ) detailPalette else null,
                reduceMotion = reducePlayerMotion,
            )
            CompositionLocalProvider(LocalGlassTintOverride provides browseMenuGlassTint) {
                HeldContextMenu(
                    item = browseActions,
                    held = browseMenuOrigin,
                    hazeState = hazeState,
                    onDismiss = { browseActions = null },
                    // Tapping the lifted card opens it, as a tap on it in the list
                    // would have. Not for a Local Music grouping, which has no page.
                    onPreviewClick = { target ->
                        target.browseId?.let { id ->
                            browseActions = null
                            viewModel.openDetail(
                                browseId = id,
                                title = target.title,
                                subtitle = target.subtitle,
                                thumbnailUrl = target.thumbnailUrl,
                                type = target.type,
                            )
                        }
                    },
                ) { target ->
                    browseMenuBody(target)
                }
                // A tap on a ⋯ — the release page's own — hangs the menu off it.
                IosMenuPopover(
                    item = browseActions?.takeIf { browseMenuOrigin == null && !browseRenameInSheet },
                    anchor = browseMenuAnchor,
                    onDismiss = { browseActions = null },
                    hazeState = hazeState,
                ) { target ->
                    browseMenuBody(target)
                }
            }
            LaunchedEffect(browseActions == null) {
                if (browseActions == null) {
                    browseMenuOrigin = null
                    browseMenuAnchor = null
                    browseRenameInSheet = false
                }
            }
        }

        // ---- Welcome (once; under the sign-in WebView it can open) ----
        // There from the first frame, so no way in; on the way out it drops
        // like a dismissed sheet onto the app it was standing in front of.
        AnimatedVisibility(
            visibleState = onboardingShown,
            enter = EnterTransition.None,
            exit = slideOutVertically(
                tween<IntOffset>(durationMillis = 560, easing = OnboardingDismissEasing),
            ) { it },
        ) {
            OnboardingScreen(
                signedIn = signedIn,
                initialName = account?.name.orEmpty(),
                onNameChosen = {},
                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                onFinish = AppSettings::setOnboardingComplete,
            )
        }

        // ---- Google sign-in (full screen WebView) ----
        webSession?.let { mode ->
            WebSessionOverlay(
                mode = mode,
                initialCookie = if (mode == WebSessionMode.SWITCH_CHANNEL) {
                    googleAccounts.firstOrNull { it.accountId == activeAccountId }?.cookie
                } else null,
                onClose = { webSession = null },
                onSubmitSession = { session, onComplete ->
                    viewModel.onWebSession(session, mode, onComplete)
                },
                onSignedInAccepted = {
                    webSession = null
                    if (mode == WebSessionMode.SIGN_IN) {
                        navigator.clear()
                        selectedTab = TAB_YOU
                    }
                },
            )
        }

        // ---- Update available (once per launch; held until the welcome is done) ----
        if (showUpdateDialog && onboardingComplete) {
            updateNotice?.let { update ->
                UpdateAvailableDialog(
                    version = update.version,
                    notes = update.notes,
                    hazeState = hazeState,
                    // A download in progress keeps running behind the closed
                    // sheet — only the sheet itself goes away. The top bar's
                    // update icon reopens it onto whatever state it reached.
                    onDismiss = { showUpdateDialog = false },
                    onDownload = {
                        if (update.apkUrl != null) {
                            scope.launch { AppUpdateChecker.downloadApk(context) }
                        } else {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                            showUpdateDialog = false
                        }
                    },
                    onCancelDownload = {
                        AppUpdateChecker.cancelDownload()
                    },
                    onInstall = {
                        val ready = AppUpdateChecker.download.value as? AppUpdateChecker.DownloadState.Ready
                        ready?.let { AppUpdateChecker.installApk(context, it.file) }
                    },
                    onOpenReleasePage = {
                        AppUpdateChecker.resetDownload()
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                        showUpdateDialog = false
                    },
                )
            }
        }

        if (songSortMenuOpen) {
            BackHandler { songSortMenuOpen = false }
            FrostedSortMenu(
                hazeState = hazeState,
                selected = songSort,
                offerTrackNumber = (detail?.songs as? UiState.Success)?.data
                    .orEmpty()
                    .any { it.trackNumber != null },
                onSelect = { option ->
                    detail?.browseId?.let { AppSettings.setDetailSongSort(it, option) }
                    songSortMenuOpen = false
                },
                onFlipDateDirection = {
                    detail?.browseId?.let { browseId ->
                        val next = when (songSort) {
                            SongSort.DATE_ADDED_DESC -> SongSort.DATE_ADDED_ASC
                            SongSort.DATE_ADDED_ASC -> SongSort.DATE_ADDED_DESC
                            else -> SongSort.DATE_ADDED_DESC
                        }
                        AppSettings.setDetailSongSort(browseId, next)
                    }
                },
                onDismiss = { songSortMenuOpen = false },
            )
        }

        if (showAccountSelector) {
            BackHandler { showAccountSelector = false }
            AccountProfileSelector(
                accounts = googleAccounts,
                activeAccountId = activeAccountId,
                activeProfileId = activeProfileId,
                hazeState = hazeState,
                onSelect = { selected, profile -> viewModel.selectProfile(selected.accountId, profile.profileId) },
                onAddAccount = {
                    showAccountSelector = false
                    webSession = WebSessionMode.SIGN_IN
                },
                onOpenSettings = {
                    showAccountSelector = false
                    navigator.push(AppRoute.Settings)
                },
                onDismiss = { showAccountSelector = false },
            )
        }

        if (showAppLanguage) {
            BackHandler { showAppLanguage = false }
            AppLanguageDialog(
                hazeState = hazeState,
                onDismiss = { showAppLanguage = false },
            )
        }

        AlertOverlays(
            inPip = inPip,
            pipVideoId = player.song?.videoId,
        )

    }
}

/** UIKit's sheet curve: leaves at once, settles long — a sheet let go of, not pushed. */
private val OnboardingDismissEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

private fun tween(durationMillis: Int) =
    androidx.compose.animation.core.tween<Float>(durationMillis)

/**
 * The track-list sort menu, styled after the account switcher: a full-screen
 * scrim to catch the dismissal tap, and the options on a frosted panel that
 * blurs the page behind it. Composed here in the main hierarchy rather than
 * as a popup window — which is exactly what lets the haze see the content it
 * is blurring.
 */
@Composable
private fun FrostedSortMenu(
    hazeState: HazeState,
    selected: SongSort,
    offerTrackNumber: Boolean,
    onSelect: (SongSort) -> Unit,
    onFlipDateDirection: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedMenuPanel(hazeState = hazeState, onDismiss = onDismiss) {
        // Date added is one row, Spotify-style: the arrow on it shows
        // the direction — up for newest first, down for oldest — and
        // tapping flips it, the rotation animating the flip. Up is
        // also where a fresh activation lands, newest first being the
        // point of the feature.
        val dateActive = selected == SongSort.DATE_ADDED_ASC ||
            selected == SongSort.DATE_ADDED_DESC
        val arrowRotation by animateFloatAsState(
            targetValue = if (selected == SongSort.DATE_ADDED_ASC) 180f else 0f,
            animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
            label = "dateAddedArrow",
        )
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onFlipDateDirection() }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.sort_date_added_toggle),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (dateActive) {
                Icon(
                    Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.rotate(arrowRotation),
                )
            }
        }
        SongSort.entries
            .filter { it != SongSort.DATE_ADDED_ASC && it != SongSort.DATE_ADDED_DESC }
            .filter { offerTrackNumber || it != SongSort.TRACK_NUMBER }
            .forEach { option ->
                FrostedMenuRow(
                    label = option.localizedLabel(),
                    checked = option == selected,
                    onClick = { onSelect(option) },
                )
            }
    }
}

/** The scrim and frosted panel both top-bar menus are drawn on. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun FrostedMenuPanel(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val tint = com.music.bitchord.ui.components.LocalGlassTintOverride.current?.tint
        ?: com.music.bitchord.ui.components.expressiveGlassTint()
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = .48f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.TopEnd,
    ) {
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier
                .padding(top = 56.dp, end = 20.dp)
                .width(IntrinsicSize.Max)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(tint)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = com.music.bitchord.ui.components.menuFrost(tint),
                        )
                    },
                )
                .clickable(onClick = {}),
        ) {
            Column(Modifier.padding(vertical = 8.dp), content = content)
        }
    }
}

/** One option on a frosted menu: its label, and a tick or [icon] at the end. */
@Composable
private fun FrostedMenuRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (checked) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        } else if (icon != null) {
            Spacer(Modifier.width(16.dp))
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SongSort.localizedLabel(): String = when (this) {
    SongSort.DEFAULT -> stringResource(R.string.sort_default)
    SongSort.TRACK_NUMBER -> stringResource(R.string.sort_track_number)
    SongSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    SongSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
    SongSort.DATE_ADDED_ASC -> stringResource(R.string.sort_date_added_oldest)
    SongSort.DATE_ADDED_DESC -> stringResource(R.string.sort_date_added)
}

/**
 * How far short of the end a seek is allowed to land.
 *
 * Seeking to the final millisecond is indistinguishable from the track running
 * out, so it starts the next song — which is not what anyone dragging to the end
 * of the bar, or tapping the last line of a lyric, is asking for. A second back
 * from the end plays the outro instead.
 */
private const val SEEK_END_GUARD_MS = 1_000L

/**
 * How far a detail page scrolls before its title moves up into the bar.
 *
 * Roughly the height of the sleeve and the credit stacked above the Play pair,
 * so the two titles hand over as the header one leaves rather than sitting on
 * screen together. The bar cross-fades over 220ms, which absorbs the difference
 * between that estimate and a particular page's real header.
 */
private val DETAIL_TITLE_DROP = 320.dp

/**
 * How fast, a second, a mini-player pull has to be moving when the finger
 * lifts to decide open or closed on its own, wherever it got to — see
 * [MiniPlayerPull]. A flick is a whole gesture; only a slow pull is judged by
 * the distance it covered.
 */
private val PLAYER_PULL_FLING_VELOCITY = 400.dp

/** M3's own scrim strength, which the player's dim stands in for. */
private const val PLAYER_SCRIM_ALPHA = 0.32f

/**
 * [content] in a recompose scope of its own, so state read inside it
 * recomposes it alone rather than everything it is written in.
 */
@Composable
private fun Isolated(content: @Composable () -> Unit) = content()

/** Longer than the ⋯ menu's exit, so its panel keeps its frost on the way out. */
private const val SNAPSHOT_RELEASE_DELAY_MS = 400L

/**
 * The player sheet's shape: square, as [RectangleShape] was, but reaching a
 * whole sheet's height above the sheet's top edge.
 *
 * The sheet's Surface clips its content to this shape, and on the way down to
 * the mini player the artwork travels ahead of the sheet carrying it — up
 * above the sheet's top edge, where a plain rectangle cut it off mid-air,
 * leaving only its lower part to arrive in the bar. Nothing else is drawn
 * outside the sheet (its background is transparent and it casts no shadow),
 * so at rest this is the rectangle it replaces.
 */
private object PlayerSheetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, -size.height, size.width, size.height))
}

private data class MorphRectShape(val rect: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(radius, radius)))
}

private const val TAB_HOME = 0
private const val TAB_SHORTS = 1
private const val TAB_SUBSCRIPTIONS = 2
private const val TAB_YOU = 3

/**
 * Smoothly scroll a LazyList back to the top with eased deceleration.
 *
 * For near lists (≤ FAR_LIST_THRESHOLD items above), animates the full estimated distance then
 * finishes at exactly index 0. For far lists, does a bounded jump near the top first, then
 * animates the remaining short distance — avoiding long-distance scroll inconsistencies.
 */
private suspend fun LazyListState.scrollToTopEased() {
    val firstIndex = this.firstVisibleItemIndex
    val scrollOffset = this.firstVisibleItemScrollOffset
    if (firstIndex == 0 && scrollOffset == 0) return // already at top

    val visibleItems = this.layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return // empty list guard

    val avgHeight: Float = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
    val estimatedDistance: Float = avgHeight * firstIndex + scrollOffset

    if (firstIndex > FAR_LIST_THRESHOLD) {
        // Far list: jump to a bounded index near the top, then animate the remainder.
        val targetIndex = firstIndex - FAR_LIST_THRESHOLD.coerceAtMost(firstIndex)
        this.scrollToItem(targetIndex)
        kotlinx.coroutines.delay(16L) // layout settle after scrollToItem
        val remainingOffset: Float = this.firstVisibleItemScrollOffset.toFloat() +
            visibleItems.getOrNull(0)?.size?.toFloat().orZero()
        if (remainingOffset > 0) {
            this.animateScrollBy(
                value = -remainingOffset,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    } else {
        // Near distance: animate the full estimated distance.
        if (estimatedDistance > 0) {
            this.animateScrollBy(
                value = -estimatedDistance,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    }
    // Finish at exactly index 0 with a short settling scroll.
    if (this.firstVisibleItemIndex != 0 || this.firstVisibleItemScrollOffset != 0) {
        this.animateScrollToItem(0)
    }
}

/** Safely converts a nullable Float to non-null, defaulting to 0f for null. */
private fun Float?.orZero(): Float = this ?: 0f

/** Extracted out of BitChordApp to keep its bytecode size well below the JVM 64KB cap. */
@Composable
private fun AppSearchRoutePage(
    query: String,
    filter: com.music.bitchord.data.model.SearchFilter,
    playerSong: com.music.bitchord.data.model.Song?,
    isPlaying: Boolean,
    results: com.music.bitchord.data.model.UiState<List<com.music.bitchord.data.model.SearchResult>>?,
    searchLoadingMore: Boolean,
    searchListState: LazyListState,
    searchScrollReset: Int,
    searchFocusRequested: Boolean,
    onFocusHandled: () -> Unit,
    searchLabel: String,
    searchHistory: List<SearchHistoryEntity>,
    searchSuggestions: List<String>,
    viewModel: MainViewModel,
    listPadding: PaddingValues,
    playRadio: (com.music.bitchord.data.model.Song, QueueSource) -> Unit,
    openSongMenu: (com.music.bitchord.data.model.Song) -> Unit,
    onSongSwipe: (com.music.bitchord.data.model.Song) -> Unit,
    openBrowseMenu: (BrowseTarget) -> Unit,
    downloadIdFor: (String?) -> String?,
    onSetPlaylistTarget: (com.music.bitchord.data.model.Song) -> Unit,
    onShortClick: (List<ShortVideo>, Int) -> Unit = { _, _ -> },
) {
    SearchScreen(
        query = query,
        onQueryChange = viewModel::onQueryChange,
        filter = filter,
        currentSong = playerSong,
        isPlaying = isPlaying,
        onFilterChange = viewModel::onFilterChange,
        results = results,
        loadingMore = searchLoadingMore,
        onLoadMore = viewModel::loadMoreSearchResults,
        listState = searchListState,
        scrollResetTrigger = searchScrollReset,
        focusRequested = searchFocusRequested,
        onFocusHandled = onFocusHandled,
        onShortClick = onShortClick,
        onSongClick = { songs, index ->
            songs.getOrNull(index)?.let { song ->
                viewModel.recordEntity(SearchHistoryEntity(
                    id = song.videoId,
                    title = song.title,
                    subtitle = song.artist.ifEmpty { "" },
                    artworkUrl = song.thumbnailUrl,
                    entityType = EntityType.TRACK,
                ))
                playRadio(song, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
            }
        },
        onSongLongPress = openSongMenu,
        onSongSwipe = onSongSwipe,
        onTopResultPlay = { song ->
            viewModel.recordEntity(SearchHistoryEntity(
                id = song.videoId,
                title = song.title,
                subtitle = song.artist.ifEmpty { "" },
                artworkUrl = song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            playRadio(song, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
        },
        onTopResultPlaylist = { song ->
            viewModel.recordEntity(SearchHistoryEntity(
                id = song.videoId,
                title = song.title,
                subtitle = song.artist.ifEmpty { "" },
                artworkUrl = song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            onSetPlaylistTarget(song)
        },
        onBrowseClick = { item ->
            viewModel.recordEntity(SearchHistoryEntity(
                id = item.browseId,
                title = item.title,
                subtitle = item.subtitle.ifBlank { "" },
                artworkUrl = item.thumbnailUrl,
                entityType = when (item.type) {
                    BrowseType.ALBUM -> EntityType.ALBUM
                    BrowseType.ARTIST -> EntityType.ARTIST
                    BrowseType.PLAYLIST -> EntityType.PLAYLIST
                    BrowseType.OTHER -> EntityType.OTHER
                },
            ))
            viewModel.openDetail(
                browseId = item.browseId,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                type = item.type,
            )
        },
        onBrowseLongPress = { item ->
            if (item.type != BrowseType.ARTIST) {
                openBrowseMenu(
                    BrowseTarget(
                        browseId = item.browseId,
                        title = item.title,
                        subtitle = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        type = item.type,
                        downloadId = downloadIdFor(item.browseId),
                    ),
                )
            }
        },
        history = searchHistory,
        suggestions = searchSuggestions,
        typeaheadResults = viewModel.typeaheadResults.collectAsStateWithLifecycle().value,
        onSubmit = viewModel::submitSearch,
        onSuggestionClick = viewModel::searchFor,
        onHistoryClick = { entity ->
            when (entity.entityType) {
                EntityType.TRACK -> {
                    playRadio(
                        com.music.bitchord.data.model.Song(
                            videoId = entity.id,
                            title = entity.title,
                            artist = entity.subtitle,
                            thumbnailUrl = entity.artworkUrl,
                            isVideo = true,
                        ),
                        QueueSource(entity.title, PlaybackSourceType.SEARCH),
                    )
                }
                EntityType.ALBUM, EntityType.ARTIST, EntityType.PLAYLIST, EntityType.OTHER -> {
                    viewModel.openDetail(
                        browseId = entity.id,
                        title = entity.title,
                        subtitle = entity.subtitle,
                        thumbnailUrl = entity.artworkUrl,
                    )
                }
            }
        },
        onHistoryRemove = viewModel::removeSearch,
        onHistoryClear = viewModel::clearSearchHistory,
        onTypeaheadLongPress = openSongMenu,
        contentPadding = listPadding,
        topPadding = topBarHeight() + 4.dp,
        showField = false,
        sourceSwitcher = null,
        searchingLibrary = false,
        libraryResults = null,
        searchingAddons = false,
        addonResults = null,
        isBlocked = { false },
        onBlockedSongClick = {},
        addonHistory = emptyList(),
        onAddonHistoryClick = {},
        onAddonHistoryRemove = {},
        onAddonHistoryClear = {},
        onLibrarySongClick = { _, _ -> },
    )
}

/** Extracted out of BitChordApp to keep its bytecode size well below the JVM 64KB cap. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.AppBottomNavRegion(
    inShortsPlayer: Boolean,
    forceInline: Boolean? = null,
    activeShort: ShortVideo?,
    player: com.music.bitchord.playback.PlayerState,
    tabs: List<com.music.bitchord.ui.components.BottomTab>,
    selectedTab: Int,
    navBarScroll: com.music.bitchord.ui.components.floatingtabbar.FloatingTabBarScrollConnection,
    hazeState: dev.chrisbanes.haze.HazeState,
    queueNotice: QueueActionNotice?,
    playPauseBusy: Boolean,
    showNowPlaying: Boolean,
    activeDock: com.music.bitchord.ui.player.PlayerDock?,
    playerSheetMotion: com.music.bitchord.ui.player.PlayerSheetMotion,
    reducePlayerMotion: Boolean,
    fullscreenProgress: () -> Float = { 0f },
    onMeasureHeight: (Int) -> Unit,
    onMeasureNavBarHeight: (Int) -> Unit,
    onTabSelected: (Int) -> Unit,
    onActiveTabTap: () -> Unit,
    onGoHome: () -> Unit,
    onOpenShortChannel: (String, String, String?) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpandPlayer: () -> Unit,
    onDismissMiniPlayer: () -> Unit,
) {
    // Single persistent GlassNavBar across all 4 tabs: entering Shorts smoothly
    // collapses the bar inline (just like scrolling down) and cross-fades the Mini
    // Player pill text into the active Short title. Leaving Shorts back-traces to
    // the bar's pre-Shorts state (inline or expanded) with zero bar swap or pop-in.
    val miniSong = player.song
    val miniVisibleAlpha by remember(miniSong, inShortsPlayer, showNowPlaying, activeDock) {
        derivedStateOf {
            when {
                inShortsPlayer -> 1f
                miniSong == null -> 0f
                !showNowPlaying -> 1f
                else -> {
                    val openNow = activeDock?.openFraction() ?: 1f
                    val t = (1f - (openNow / 0.28f)).coerceIn(0f, 1f)
                    t * t * (3f - 2f * t)
                }
            }
        }
    }

    var descriptionShort by remember { mutableStateOf<ShortVideo?>(null) }
    LaunchedEffect(inShortsPlayer) {
        if (!inShortsPlayer) descriptionShort = null
    }
    descriptionShort?.let { target ->
        androidx.activity.compose.BackHandler { descriptionShort = null }
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        ShortDescriptionSheet(
            short = target,
            hazeState = hazeState,
            bottomPadding = navBottom.coerceAtLeast(15.dp) + 76.dp,
            onDismiss = { descriptionShort = null },
            onOpenChannel = { chId, chName, avatar ->
                descriptionShort = null
                onOpenShortChannel(chId, chName, avatar)
            },
        )
    }

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .widthIn(max = FLOATING_BAR_MAX_WIDTH)
            .fillMaxWidth()
            .graphicsLayer {
                val p = fullscreenProgress().coerceIn(0f, 1f)
                translationY = (size.height + 24.dp.toPx()) * p
                alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
            }
            .onSizeChanged {
                if (miniSong == null && !inShortsPlayer) onMeasureNavBarHeight(it.height)
                onMeasureHeight(
                    if (miniVisibleAlpha >= 0.1f || inShortsPlayer) {
                        it.height
                    } else {
                        minOf(it.height, (it.height / 2).coerceAtLeast(1))
                    },
                )
            },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            QueueActionNoticeHost(queueNotice)
            GlassNavBar(
                tabs = tabs,
                selectedIndex = selectedTab,
                onTabSelected = onTabSelected,
                scrollConnection = navBarScroll,
                song = miniSong,
                isPlaying = player.isPlaying,
                isLoading = playPauseBusy,
                animationsActive = !showNowPlaying,
                accessoryAlpha = miniVisibleAlpha,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onExpand = onExpandPlayer,
                onDismiss = onDismissMiniPlayer,
                dock = activeDock,
                pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                modifier = Modifier.fillMaxWidth(),
                onActiveTabTap = onActiveTabTap,
                hazeState = hazeState,
                forceInline = forceInline,
                shortOverlayTitle = if (inShortsPlayer) {
                    activeShort?.title?.takeIf { it.isNotBlank() } ?: "Shorts"
                } else {
                    null
                },
                shortOverlayAvatarUrl = if (inShortsPlayer) {
                    activeShort?.channelAvatarUrl?.takeIf { it.isNotBlank() }
                } else {
                    null
                },
                onShortOverlayClick = if (inShortsPlayer) {
                    { activeShort?.let { descriptionShort = it } }
                } else {
                    null
                },
            )
        }
    }
}

/**
 * In-activity Watch player container that keeps the persistent bottom navigation
 * bar visible and smoothly morphs bounds, corner radius, and position straight
 * into the Mini Player pill on minimize/maximize.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InActivityWatchPlayerOverlay(
    showNowPlaying: Boolean,
    playerDock: com.music.bitchord.ui.player.PlayerDock,
    playerSheetMotion: com.music.bitchord.ui.player.PlayerSheetMotion,
    reducePlayerMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val useContainerMorph = !reducePlayerMotion
    val morphBgColor = MaterialTheme.colorScheme.background
    val morphPillColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val morphBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.26f)
    val overlayOriginRef = remember { arrayOf(Offset.Zero) }
    val offsetProvider: () -> Float = remember(playerSheetMotion) { playerSheetMotion::position }
    DisposableEffect(offsetProvider, useContainerMorph) {
        playerSheetMotion.sheet = null
        playerDock.sheetOffset = offsetProvider
        playerDock.containerMorph = useContainerMorph
        onDispose {
            if (playerDock.containerMorph == useContainerMorph) {
                playerDock.containerMorph = false
            }
            if (playerDock.sheetOffset === offsetProvider) {
                playerDock.sheetOffset = null
                playerSheetMotion.onSheetGone()
            }
        }
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) overlayOriginRef[0] = coords.positionOnScreen()
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        androidx.compose.runtime.SideEffect {
            playerDock.sheetTravel = totalHeightPx
            playerSheetMotion.laidOut = true
        }
        val currentOpenFractionRaw: () -> Float = {
            if (reducePlayerMotion) {
                1f
            } else {
                val raw = playerSheetMotion.position()
                if (raw.isNaN()) (if (showNowPlaying) 1f else 0f) else (1f - raw / totalHeightPx)
            }
        }
        val currentOpenFraction: () -> Float = { currentOpenFractionRaw().coerceIn(0f, 1f) }
        val touchBlocking by remember(reducePlayerMotion, showNowPlaying, playerSheetMotion, totalHeightPx) {
            derivedStateOf { currentOpenFraction() > 0.25f }
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                // Dimmed scrim drawn directly in draw phase — zero recomposition per frame.
                .drawBehind {
                    val open = currentOpenFraction()
                    val eased = open * open * (3f - 2f * open)
                    if (eased > 0f && !(open >= 0.999f && playerDock.attached)) {
                        drawRect(color = Color.Black.copy(alpha = PLAYER_SCRIM_ALPHA * eased))
                    }
                }
                .then(
                    if (touchBlocking) {
                        Modifier.clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) {}
                    } else {
                        Modifier
                    },
                ),
        ) {
            // Single morphing container: expands directly out of the REAL mini player pill's
            // exact screen rect into full screen (and contracts straight back into it).
            // Over open 0..0.22 the container smoothly crossfades straight into/out of the
            // real frosted mini player pill underneath — zero fake proxy, zero missing
            // Next button, and zero end-of-collapse snap!
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (useContainerMorph) {
                            val open = currentOpenFraction()
                            val shellT = (open / 0.16f).coerceIn(0f, 1f)
                            alpha = shellT * shellT * (3f - 2f * shellT)
                            if (open < 0.999f) {
                                val miniOnScreen = playerDock.miniBarOnScreen()
                                if (miniOnScreen != null && miniOnScreen.width > 0f && miniOnScreen.height > 0f) {
                                    val origin = overlayOriginRef[0]
                                    val localMini = miniOnScreen.translate(-origin.x, -origin.y)
                                    val full = Rect(0f, 0f, size.width, size.height)
                                    val morphed = lerpRect(localMini, full, open)
                                    val miniRadius = (localMini.height / 2f).coerceAtLeast(0f)
                                    val radius = (miniRadius * (1f - open)).coerceAtLeast(0f)
                                    shape = MorphRectShape(morphed, radius)
                                    clip = true
                                    translationY = 0f
                                } else {
                                    val cornerProgress = ((open - 0.55f) / 0.45f).coerceIn(0f, 1f)
                                    val radius = 32.dp.toPx() * (1f - cornerProgress)
                                    shape = MorphRectShape(Rect(0f, 0f, size.width, size.height), radius)
                                    clip = radius > 0f
                                    translationY = totalHeightPx * (1f - open)
                                }
                            } else {
                                clip = false
                                translationY = 0f
                            }
                        } else {
                            alpha = 1f
                            clip = false
                            translationY = 0f
                        }
                    }
                    .drawBehind {
                        if (useContainerMorph) {
                            val open = currentOpenFraction()
                            if (open < 1f) {
                                val bg = androidx.compose.ui.graphics.lerp(
                                    morphPillColor.copy(alpha = 0.85f),
                                    morphBgColor,
                                    (open / 0.50f).coerceIn(0f, 1f),
                                )
                                drawRect(color = bg)
                            }
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (useContainerMorph) {
                                val open = currentOpenFraction()
                                if (open < 0.999f) {
                                    val t = ((open - 0.08f) / 0.36f).coerceIn(0f, 1f)
                                    alpha = t * t * (3f - 2f * t)
                                    val s = androidx.compose.ui.util.lerp(0.92f, 1f, open).coerceIn(0.92f, 1f)
                                    scaleX = s
                                    scaleY = s
                                } else {
                                    alpha = 1f
                                    scaleX = 1f
                                    scaleY = 1f
                                }
                            }
                        },
                ) {
                    CompositionLocalProvider(
                        com.music.bitchord.ui.player.LocalPlayerDock provides playerDock.takeIf { !reducePlayerMotion },
                    ) {
                        content()
                    }
                }
                // Hairline pill rim that melts away as the pill opens into full screen.
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            if (useContainerMorph) {
                                val open = currentOpenFraction()
                                if (open in 0.01f..0.45f) {
                                    val miniOnScreen = playerDock.miniBarOnScreen()
                                    if (miniOnScreen != null && miniOnScreen.width > 0f && miniOnScreen.height > 0f) {
                                        val origin = overlayOriginRef[0]
                                        val localMini = miniOnScreen.translate(-origin.x, -origin.y)
                                        val full = Rect(0f, 0f, size.width, size.height)
                                        val morphed = lerpRect(localMini, full, open)
                                        val miniRadius = (localMini.height / 2f).coerceAtLeast(0f)
                                        val radius = miniRadius * (1f - open)
                                        val rimAlpha = (1f - open / 0.45f).coerceIn(0f, 1f)
                                        drawRoundRect(
                                            color = morphBorderColor.copy(alpha = morphBorderColor.alpha * rimAlpha),
                                            topLeft = morphed.topLeft,
                                            size = morphed.size,
                                            cornerRadius = CornerRadius(radius, radius),
                                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                                        )
                                    }
                                }
                            }
                        },
                )
            }
        }
    }
}

/** Extracted out of BitChordApp to keep its bytecode size well below the JVM 64KB cap. */
@OptIn(ExperimentalMaterial3Api::class)
private fun computeWatchExpandFraction(
    reducePlayerMotion: Boolean,
    showNowPlaying: Boolean,
    playerDock: com.music.bitchord.ui.player.PlayerDock,
    playerSheetMotion: com.music.bitchord.ui.player.PlayerSheetMotion,
): Float {
    if (reducePlayerMotion) return 1f
    val pos = playerSheetMotion.position()
    val travel = playerDock.sheetTravel
    return when {
        pos.isNaN() -> if (showNowPlaying) 1f else 0f
        travel > 0f -> (1f - pos / travel).coerceIn(0f, 1f)
        else -> if (playerSheetMotion.holding) 0f else if (showNowPlaying) 1f else 0f
    }
}

/** Extracted out of BitChordApp to keep its bytecode size well below the JVM 64KB cap. */
@Composable
private fun WebSessionOverlay(
    mode: WebSessionMode,
    initialCookie: String?,
    onClose: () -> Unit,
    onSubmitSession: (com.music.bitchord.auth.CapturedSession, (Boolean) -> Unit) -> Unit,
    onSignedInAccepted: () -> Unit,
) {
    BackHandler(onBack = onClose)
    var captureRequest by remember(mode) { mutableIntStateOf(0) }
    var captureFailed by remember(mode) { mutableStateOf(false) }
    var pageReady by remember(mode) { mutableStateOf(false) }
    var confirmingProfile by remember(mode) { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = when (mode) {
                            WebSessionMode.SIGN_IN -> stringResource(R.string.sign_in_youtube_music)
                            WebSessionMode.SWITCH_CHANNEL -> stringResource(R.string.choose_profile)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (pageReady) {
                        Text(
                            text = if (captureFailed) {
                                stringResource(R.string.profile_unavailable)
                            } else {
                                stringResource(R.string.switch_profile_hint)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                }
                if (pageReady) {
                    TextButton(onClick = {
                        captureFailed = false
                        confirmingProfile = true
                        captureRequest++
                    }, enabled = !confirmingProfile) {
                        Text(
                            if (confirmingProfile) stringResource(R.string.checking)
                            else stringResource(R.string.use_this_profile),
                        )
                    }
                }
            }
            YtMusicLoginScreen(
                mode = mode,
                initialCookie = initialCookie,
                captureRequest = captureRequest,
                onPageReady = { pageReady = it },
                onAutoCaptureStarted = {
                    captureFailed = false
                    confirmingProfile = true
                },
                onAutoCaptureCancelled = {
                    confirmingProfile = false
                },
                onCaptureUnavailable = {
                    confirmingProfile = false
                    captureFailed = true
                },
                onCaptured = { session ->
                    onSubmitSession(session) { accepted ->
                        confirmingProfile = false
                        if (accepted) onSignedInAccepted() else captureFailed = true
                    }
                },
            )
        }
    }
}

/** Extracted out of BitChordApp to keep its bytecode size well below the JVM 64KB cap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NowPlayingModalSheet(
    playerSheetMotion: com.music.bitchord.ui.player.PlayerSheetMotion,
    playerDock: com.music.bitchord.ui.player.PlayerDock,
    activeDock: com.music.bitchord.ui.player.PlayerDock?,
    reducePlayerMotion: Boolean,
    watchHandledInActivity: Boolean,
    reduceDynamicBlur: Boolean,
    songActions: Song?,
    songMenuOrigin: HeldItem?,
    songMenuAnchor: Rect?,
    menuFromPlayer: Boolean,
    menuFromQueue: Boolean,
    onDismissSheet: () -> Unit,
    onClearSongActions: () -> Unit,
    onOpenPreviewAlbum: (Song) -> Unit,
    nowPlayingContent: @Composable () -> Unit,
    songMenuBody: @Composable (Song) -> Unit,
) {
    val sheetDensity = LocalDensity.current
    val confirmSheetValue: (SheetValue) -> Boolean = { value ->
        if (value == SheetValue.Hidden && !reducePlayerMotion) {
            playerSheetMotion.close()
            false
        } else {
            true
        }
    }
    val sheetPositionalThreshold = { with(sheetDensity) { 56.dp.toPx() } }
    val sheetVelocityThreshold = { with(sheetDensity) { 125.dp.toPx() } }
    val nowPlayingSheetState = rememberSaveable(
        saver = SheetState.Saver(
            skipPartiallyExpanded = true,
            positionalThreshold = sheetPositionalThreshold,
            velocityThreshold = sheetVelocityThreshold,
            confirmValueChange = confirmSheetValue,
            skipHiddenState = false,
        ),
    ) {
        SheetState(
            skipPartiallyExpanded = true,
            positionalThreshold = sheetPositionalThreshold,
            velocityThreshold = sheetVelocityThreshold,
            initialValue = if (playerSheetMotion.holding) SheetValue.Expanded else SheetValue.Hidden,
            confirmValueChange = confirmSheetValue,
            skipHiddenState = false,
        )
    }
        val latestWatchInActivity by rememberUpdatedState(watchHandledInActivity)
    val useContainerMorph = !reducePlayerMotion
    val morphBgColor = MaterialTheme.colorScheme.background
    var sheetOriginOnScreen by remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(nowPlayingSheetState, useContainerMorph) {
        val sheetRef = nowPlayingSheetState
        val offsetProvider: () -> Float = playerSheetMotion::position
        playerSheetMotion.sheet = sheetRef
        playerDock.sheetOffset = offsetProvider
        playerDock.containerMorph = useContainerMorph
        onDispose {
            if (playerDock.containerMorph == useContainerMorph) {
                playerDock.containerMorph = false
            }
            if (playerSheetMotion.sheet === sheetRef) {
                playerSheetMotion.sheet = null
                if (!latestWatchInActivity) {
                    if (playerDock.sheetOffset === offsetProvider) {
                        playerDock.sheetOffset = null
                    }
                    playerSheetMotion.onSheetGone()
                }
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismissSheet,
        sheetState = nowPlayingSheetState,
        scrimColor = if (reducePlayerMotion) BottomSheetDefaults.ScrimColor else Color.Transparent,
        shape = PlayerSheetShape,
        containerColor = Color.Transparent,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        sheetMaxWidth = Dp.Unspecified,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = reducePlayerMotion),
    ) {
        BackHandler(enabled = !reducePlayerMotion) { playerSheetMotion.close() }
        val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(sheetWindow, reducePlayerMotion) {
            if (!reducePlayerMotion) playerSheetMotion.attachWindow(sheetWindow)
            onDispose { }
        }
        val playerMenuHaze = remember { HazeState() }
        Box(
            Modifier
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) sheetOriginOnScreen = coords.positionOnScreen()
                }
                .offset {
                    val y = if (useContainerMorph) {
                        playerSheetMotion.cancelSheetOffsetPx()
                    } else {
                        playerSheetMotion.contentOffsetPx()
                    }
                    IntOffset(0, y)
                }
                .drawBehind {
                    val open = playerDock.openFraction()
                    if (!reducePlayerMotion && open > 0f && !(open >= 1f && playerDock.attached)) {
                        val top = if (useContainerMorph) 0f else (playerSheetMotion.position().takeUnless { it.isNaN() } ?: 0f)
                        drawRect(
                            color = Color.Black.copy(alpha = PLAYER_SCRIM_ALPHA * open),
                            topLeft = Offset(0f, -top.toInt().toFloat()),
                            size = Size(size.width, size.height),
                        )
                    }
                }
                .graphicsLayer {
                    if (useContainerMorph) {
                        val open = playerDock.openFraction()
                        if (open < 0.999f) {
                            val mini = playerDock.miniBarOnScreen()
                            if (mini != null && mini.width > 0f && mini.height > 0f) {
                                val localMini = mini.translate(-sheetOriginOnScreen)
                                val full = Rect(0f, 0f, size.width, size.height)
                                val morphed = lerpRect(localMini, full, open)
                                val miniRadius = (localMini.height / 2f).coerceAtLeast(0f)
                                val radius = (miniRadius * (1f - open)).coerceAtLeast(0f)
                                shape = MorphRectShape(morphed, radius)
                                clip = true
                            } else {
                                val cornerProgress = ((open - 0.55f) / 0.45f).coerceIn(0f, 1f)
                                val radius = 32.dp.toPx() * (1f - cornerProgress)
                                shape = MorphRectShape(Rect(0f, 0f, size.width, size.height), radius)
                                clip = radius > 0f
                            }
                        } else {
                            clip = false
                        }
                    } else {
                        clip = false
                    }
                }
                .drawBehind {
                    if (useContainerMorph) {
                        val open = playerDock.openFraction()
                        if (open < 1f) {
                            val t = ((open - 0.06f) / 0.66f).coerceIn(0f, 1f)
                            val colorAlpha = t * t * (3f - 2f * t)
                            drawRect(color = morphBgColor.copy(alpha = colorAlpha))
                        }
                    }
                }
                .guardSheetFromContentTouches(nowPlayingSheetState)
                .onSizeChanged {
                    playerDock.sheetTravel = it.height.toFloat()
                    playerSheetMotion.laidOut = true
                },
        ) {
            val playerMenuUp = songActions != null && songMenuOrigin == null && menuFromPlayer
            val playerContextMenuRequested = songActions != null && songMenuOrigin != null && menuFromPlayer
            var playerMenuHazeActive by remember { mutableStateOf(false) }
            LaunchedEffect(playerMenuUp, playerContextMenuRequested, reduceDynamicBlur) {
                if (reduceDynamicBlur) {
                    playerMenuHazeActive = false
                } else if (playerMenuUp || playerContextMenuRequested) {
                    playerMenuHazeActive = true
                } else {
                    delay(SNAPSHOT_RELEASE_DELAY_MS)
                    playerMenuHazeActive = false
                }
            }
            Box(
                if (playerMenuHazeActive) Modifier.hazeSource(playerMenuHaze) else Modifier,
            ) {
                CompositionLocalProvider(LocalPlayerDock provides activeDock) {
                    nowPlayingContent()
                }
            }
            IosMenuPopover(
                item = songActions?.takeIf { songMenuOrigin == null && menuFromPlayer },
                anchor = songMenuAnchor,
                onDismiss = onClearSongActions,
                hazeState = playerMenuHaze,
            ) { song ->
                songMenuBody(song)
            }
            HeldContextMenu(
                item = songActions?.takeIf { menuFromPlayer },
                held = songMenuOrigin,
                hazeState = playerMenuHaze,
                inPlayerSheet = true,
                preview = if (menuFromQueue) {
                    { song -> com.music.bitchord.ui.player.QueueSongPreview(song) }
                } else null,
                onDismiss = onClearSongActions,
                onPreviewClick = onOpenPreviewAlbum,
            ) { song ->
                songMenuBody(song)
            }
        }
    }
}

@Composable
private fun AlertOverlays(
    inPip: Boolean,
    pipVideoId: String?,
) {
    if (inPip && pipVideoId != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            var pipRendered by remember(pipVideoId) { mutableStateOf(false) }
            if (!pipRendered) VideoLoadingBackdrop(Modifier.fillMaxSize())
            AndroidMusicVideo(
                videoId = pipVideoId,
                fit = true,
                onRenderedChanged = { pipRendered = it },
                modifier = Modifier.fillMaxSize(),
                priority = 10,
            )
        }
    }
}

/**
 * Frosted Material 3 Expressive sheet showing the active Short's channel info,
 * full title, and description.
 */
@Composable
private fun ShortDescriptionSheet(
    short: ShortVideo,
    hazeState: HazeState,
    bottomPadding: Dp,
    onDismiss: () -> Unit,
    onOpenChannel: (String, String, String?) -> Unit,
) {
    var resolvedShort by remember(short.videoId) { mutableStateOf(short) }
    var loadingDetails by remember(short.videoId) {
        mutableStateOf(short.description.isNullOrBlank())
    }
    LaunchedEffect(short.videoId) {
        if (!short.description.isNullOrBlank() && short.channels.isNotEmpty() && !short.channelName.startsWith("@")) {
            loadingDetails = false
            return@LaunchedEffect
        }
        loadingDetails = true
        val fetched = YtMusicRepository.youtubeShortDetails(short).getOrNull()
        if (fetched != null) {
            resolvedShort = fetched
        }
        loadingDetails = false
    }

    val colorScheme = MaterialTheme.colorScheme
    val cardFill = colorScheme.surfaceContainerHighest.copy(alpha = 0.42f)
    val cardBorder = colorScheme.outlineVariant.copy(alpha = 0.16f)
    com.music.bitchord.ui.player.PlayerDrawer(
        hazeState = hazeState,
        title = "Description",
        onDismiss = onDismiss,
        bottomPadding = bottomPadding,
        titleGap = 10.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val collabChannels = resolvedShort.channels.ifEmpty { short.channels }
            if (collabChannels.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                    collabChannels.forEachIndexed { index, ch ->
                        val top = if (index == 0) 20.dp else 4.dp
                        val bottom = if (index == collabChannels.lastIndex) 20.dp else 4.dp
                        val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(cardFill)
                                .border(0.5.dp, cardBorder, shape)
                                .clickable(enabled = !ch.channelId.isNullOrBlank()) {
                                    ch.channelId?.let { id -> onOpenChannel(id, ch.name, ch.avatarUrl) }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!ch.avatarUrl.isNullOrBlank()) {
                                coil3.compose.AsyncImage(
                                    model = ch.avatarUrl,
                                    contentDescription = ch.name,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = ch.name.firstOrNull()?.uppercaseChar()?.toString() ?: "Y",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = ch.name,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val cleanSub = ch.subtitle
                                    ?.split("•")
                                    ?.map { it.trim() }
                                    ?.filter { it.isNotBlank() && !it.startsWith("@") }
                                    ?.joinToString(" • ")
                                Text(
                                    text = cleanSub?.takeIf { it.isNotBlank() } ?: "View channel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
                val singleCollab = collabChannels.firstOrNull()
                val displayChannel = singleCollab?.name
                    ?: resolvedShort.channelName.takeIf { it.isNotBlank() && !it.startsWith("@") }
                    ?: short.channelName.takeIf { it.isNotBlank() && !it.startsWith("@") }
                    ?: resolvedShort.channelName.ifBlank { short.channelName.ifBlank { "YouTube" } }
                val channelId = singleCollab?.channelId ?: resolvedShort.channelId ?: short.channelId
                val avatarUrl = singleCollab?.avatarUrl ?: resolvedShort.channelAvatarUrl ?: short.channelAvatarUrl
                val shape = RoundedCornerShape(20.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(cardFill)
                        .border(0.5.dp, cardBorder, shape)
                        .then(
                            if (channelId != null) {
                                Modifier.clickable { onOpenChannel(channelId, displayChannel, avatarUrl) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!avatarUrl.isNullOrBlank()) {
                        coil3.compose.AsyncImage(
                            model = avatarUrl,
                            contentDescription = displayChannel,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = displayChannel.firstOrNull()?.uppercaseChar()?.toString() ?: "Y",
                                style = MaterialTheme.typography.titleSmall,
                                color = colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = displayChannel,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (channelId != null) {
                            Text(
                                text = "View channel",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Text(
                text = resolvedShort.title.ifBlank { short.title.ifBlank { "YouTube Short" } },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colorScheme.surfaceContainerHighest.copy(alpha = 0.30f))
                    .border(0.5.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(14.dp),
            ) {
                val desc = resolvedShort.description?.trim().orEmpty()
                when {
                    loadingDetails && desc.isEmpty() -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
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
                                text = "Loading description...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    desc.isEmpty() -> {
                        Text(
                            text = "No description available for this Short",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        com.music.bitchord.ui.player.LinkedDescriptionText(
                            text = desc,
                            links = resolvedShort.descriptionLinks,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface.copy(alpha = 0.92f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
    }
}
