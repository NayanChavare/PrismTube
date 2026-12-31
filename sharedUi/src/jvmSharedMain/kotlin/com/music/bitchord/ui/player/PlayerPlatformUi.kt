package com.music.bitchord.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Milliseconds on the clock `SystemClock.uptimeMillis` reads on the phone. */
internal expect fun uptimeMillis(): Long

/** Returns a callback that copies plain text to the platform clipboard. */
@Composable
internal expect fun rememberCopyToClipboard(): (String) -> Unit

/** Whether `Modifier.blur` actually blurs here, rather than being a no-op. */
internal expect val renderEffectBlurSupported: Boolean

/**
 * True when Android 17 QPR2 (`RenderNode.setBackdropRenderEffect`) is available
 * at runtime for native hardware backdrop blurring over live video.
 */
internal expect val backdropRenderEffectSupported: Boolean

/** Public alias so screens outside `sharedUi` avoid wrapping native backdrop blur in alpha layers. */
val nativeVideoBackdropBlur: Boolean get() = backdropRenderEffectSupported

/**
 * Draws the Android 17 QPR2 native backdrop blur (`RenderNode.setBackdropRenderEffect`)
 * inside its bounds. Only invoked when [backdropRenderEffectSupported] is true.
 * Pass `cornerRadius < 0.dp` for a capsule / circle outline.
 */
@Composable
internal expect fun VideoControlBackdrop(
    cornerRadius: Dp,
    blurRadius: Dp,
    glassTint: Color,
    modifier: Modifier = Modifier,
)

/** Live video backdrop for frosted controls on Android 12–17 QPR0 (before native QPR2 RenderNode blur). */
val LocalVideoBackdrop = staticCompositionLocalOf<Any?> { null }

/**
 * Container for floating video and Shorts player controls. Matches Android 17
 * QPR2's native backdrop blur radius (`34.dp`, `0.25f` downscale, zero
 * saturation boost, `0.5.dp` hairline border) with PT Music's translucent
 * in-player glass slab (`0.38f` dark / `0.55f` light) so live video light reads
 * through the control instead of looking solid. On Android 17 QPR2+ (with
 * dynamic blur enabled), natively blurs live video frames via
 * `RenderNode.setBackdropRenderEffect`; on Android 12–17 QPR0, uses the live
 * [LocalVideoBackdrop]; on older APIs or when `reduceDynamicBlur` is enabled,
 * renders the solid [fallbackTint] (`alpha = 1f`).
 */
@Composable
fun VideoControlBox(
    shape: Shape = RoundedCornerShape(8.dp),
    cornerRadius: Dp = 8.dp,
    fallbackTint: Color = Color.Unspecified,
    blurRadius: Dp = 34.dp,
    glassTint: Color? = null,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    rimColor: Color? = null,
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduceBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val videoBackdrop = LocalVideoBackdrop.current
    val useQpr2Blur = backdropRenderEffectSupported && !reduceBlur
    val useLayerBlur = !useQpr2Blur && !reduceBlur && videoBackdrop != null
    val scheme = MaterialTheme.colorScheme
    val m3eBaseTint = when {
        active -> lerp(scheme.primaryContainer, scheme.primary, 0.24f)
        else -> expressivePlayerFrostFill(scheme)
    }
    val baseIsLight = m3eBaseTint.luminance() >= 0.5f
    val resolvedGlassTint = glassTint ?: m3eBaseTint.copy(
        alpha = when {
            active -> if (baseIsLight) 0.73f else 0.66f
            baseIsLight -> 0.55f
            else -> 0.38f
        },
    )
    val resolvedFallbackTint = if (fallbackTint == Color.Unspecified) {
        m3eBaseTint.copy(alpha = 1f)
    } else {
        fallbackTint.copy(alpha = 1f)
    }
    val resolvedRimColor = rimColor ?: if (active) {
        scheme.primary.copy(alpha = 0.45f)
    } else {
        Color.White.copy(alpha = 0.10f)
    }
    val host = PlayerPlatform.host
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val togglePop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    var settledActive by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(active) {
        if (settledActive) {
            togglePop.snapTo(1.18f)
            togglePop.animateTo(1f, com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial())
        }
        settledActive = true
    }
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial(),
        label = "videoControlPressScale",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                val s = if (onClick != null) pressScale * togglePop.value else 1f
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .then(
                when {
                    useQpr2Blur -> Modifier
                    useLayerBlur -> with(host) { Modifier.videoControlFrost(videoBackdrop, shape, resolvedGlassTint) }
                    else -> Modifier.background(resolvedFallbackTint)
                },
            )
            .border(0.5.dp, resolvedRimColor, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = contentAlignment,
    ) {
        if (useQpr2Blur) {
            VideoControlBackdrop(
                cornerRadius = cornerRadius,
                blurRadius = blurRadius,
                glassTint = resolvedGlassTint,
                modifier = Modifier.matchParentSize(),
            )
        }
        content()
    }
}

/** Controls window screen brightness (0.01f..1.0f) during video/Shorts swipe gestures. */
interface ScreenBrightnessController {
    fun current(): Float
    fun set(level: Float)
}

@Composable
expect fun rememberScreenBrightnessController(): ScreenBrightnessController

/** Holds off the display's idle timeout for as long as [enabled]. */
@Composable
internal expect fun KeepScreenOn(enabled: Boolean)

/** The app's language, as a BCP 47 tag. */
@Composable
internal expect fun appLanguageTag(): String

/**
 * Back, for one of the player's own layers. Call order is priority order: a
 * later call is the one back reaches first while both are enabled. On the
 * desktop, back is Escape.
 */
@Composable
expect fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit)

/**
 * Whether a scroll that runs out inside a [PlayerDrawer] should drag the drawer
 * with it.
 *
 * True only where scrolling *is* dragging. On the phone a finger both scrolls
 * the list and moves the drawer, so a pull down past the top of the list has to
 * carry the drawer — the way a sheet with a list in it behaves. On the desktop
 * the list is scrolled by the wheel, which is not a drag at all, and by the time
 * it arrives as a nested scroll the two are indistinguishable: a drawer that
 * took its leftover would slide out from under a reader who was only scrolling.
 * There it keeps to its own gesture, a held drag.
 */
internal expect val drawerFollowsListScroll: Boolean

/**
 * Draws [block] clipped to the rectangle given, moved down by [dy] pixels.
 *
 * On the phone this is a plain clip and translate. Skia on the desktop places
 * glyphs at sub-pixel precision across a line but snaps them to whole pixels
 * down it, so a lyric lifted by a fraction of a pixel stays put and then jumps
 * a whole one — a two-pixel rise becomes three steps. The desktop's version
 * moves the fractional part through a filtered layer instead.
 */
internal expect fun DrawScope.clipShiftedDown(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    dy: Float,
    block: DrawScope.() -> Unit,
)
