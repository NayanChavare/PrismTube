package com.music.bitchord.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Official Material 3 Expressive tokens from `dsdb-m3` v42.1.24 (m3.material.io).
 *
 * Shared across Android and JVM desktop so both targets use identical spring
 * physics, corner radii, optical roundness, state-layer alphas, and elevation
 * steps while staying on stable CMP 1.9.0 / AndroidX Material 3 1.4.0.
 */
object ExpressiveMotion {
    // Expressive scheme: lively M3E overshoot so spatial bounces are unmistakably felt.
    fun <T> fastSpatial(): SpringSpec<T> = spring(dampingRatio = 0.48f, stiffness = 460f)
    fun <T> defaultSpatial(): SpringSpec<T> = spring(dampingRatio = 0.56f, stiffness = 320f)
    fun <T> slowSpatial(): SpringSpec<T> = spring(dampingRatio = 0.60f, stiffness = 200f)

    fun <T> fastEffects(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 3800f)
    fun <T> defaultEffects(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 1600f)
    fun <T> slowEffects(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 800f)

    // Standard scheme (non-bouncy): Split button chevron rotation, reduced-bounce UI.
    fun <T> standardFastSpatial(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 1400f)
    fun <T> standardDefaultSpatial(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 700f)
    fun <T> standardSlowSpatial(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 300f)
}

object ExpressiveShapeTokens {
    val None: Dp = 0.dp
    val ExtraSmall: Dp = 4.dp
    val Small: Dp = 8.dp
    val Medium: Dp = 12.dp
    val Large: Dp = 16.dp
    val LargeIncreased: Dp = 20.dp
    val ExtraLarge: Dp = 28.dp
    val ExtraLargeIncreased: Dp = 32.dp
    val ExtraExtraLarge: Dp = 48.dp

    /** Optical roundness rule for nested rounded containers: inner = max(0, outer - padding). */
    fun nestedRadius(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(0.dp)

    /**
     * Segmented list / menu item shape (outer = 16dp for lists, 12dp for menus;
     * inner = 4dp; selected item morphs to `outer` on all four corners).
     */
    fun segmentedItemShape(
        index: Int,
        count: Int,
        selected: Boolean = false,
        outer: Dp = Large,
        inner: Dp = ExtraSmall,
    ): RoundedCornerShape {
        if (selected || count <= 1) return RoundedCornerShape(outer)
        return when (index) {
            0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
            count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
            else -> RoundedCornerShape(inner)
        }
    }
}

object ExpressiveStateLayers {
    const val HoverAlpha = 0.08f
    const val FocusAlpha = 0.10f
    const val PressedAlpha = 0.10f
    const val DraggedAlpha = 0.16f
    const val DisabledAlpha = 0.38f

    val StateLayerSize: Dp = 40.dp
    val MinTouchTarget: Dp = 48.dp
}

object ExpressiveElevation {
    val Level0: Dp = 0.dp
    val Level1: Dp = 1.dp
    val Level2: Dp = 3.dp
    val Level3: Dp = 6.dp
    val Level4: Dp = 8.dp
    val Level5: Dp = 12.dp
    const val ScrimAlpha = 0.32f
}

object ExpressiveSpacing {
    val Unit: Dp = 8.dp
    val CompactMargin: Dp = 16.dp
    val SegmentedGap: Dp = 2.dp
    val GroupGapSmall: Dp = 12.dp
    val GroupGapMedium: Dp = 8.dp
}
