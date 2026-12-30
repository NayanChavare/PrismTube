package com.music.bitchord.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.theme.LocalAmoledTheme

/**
 * Android switch visual generation resolved from the device's OS version:
 * - [ANDROID_12] (API <= 32): borderless filled 52×28dp Material You pill with
 *   a uniform 20dp circular thumb and no checkmark icon.
 * - [MATERIAL_3] (API 33..35): outlined 52×32dp Material 3 switch with sizing
 *   thumb (16dp off / 24dp on / 28dp pressed) and no checkmark glyph.
 * - [EXPRESSIVE] (API >= 36): Android 16/17 Material 3 Expressive switch with
 *   damped spring motion and a checkmark glyph inside the checked thumb.
 */
enum class AndroidSwitchStyle {
    ANDROID_12,
    MATERIAL_3,
    EXPRESSIVE,
}

fun resolveAndroidSwitchStyle(sdkInt: Int = Build.VERSION.SDK_INT): AndroidSwitchStyle = when {
    sdkInt >= 36 -> AndroidSwitchStyle.EXPRESSIVE
    sdkInt >= 33 -> AndroidSwitchStyle.MATERIAL_3
    else -> AndroidSwitchStyle.ANDROID_12
}

/**
 * Android-native toggle that matches the host OS generation and uses Android's
 * neutral monochrome palette when the pure-black AMOLED theme is active.
 */
@Composable
fun AndroidSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") colors: SwitchColors? = null,
    style: AndroidSwitchStyle = resolveAndroidSwitchStyle(),
) {
    when (style) {
        AndroidSwitchStyle.ANDROID_12 -> Android12Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
        AndroidSwitchStyle.MATERIAL_3 -> MaterialSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            showCheckIcon = false,
            bouncy = false,
        )
        AndroidSwitchStyle.EXPRESSIVE -> MaterialSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            showCheckIcon = true,
            bouncy = true,
        )
    }
}

/**
 * Classic Android 12 Material You switch: filled pill track with no outline,
 * uniform 20dp circular thumb, and damped non-bouncy slide.
 */
@Composable
private fun Android12Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val amoled = LocalAmoledTheme.current
    val dark = scheme.background.luminance() < 0.5f

    val interaction = remember { MutableInteractionSource() }
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.standardFastSpatial(),
        label = "a12SwitchPos",
    )
    val colorSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects<Color>()

    val checkedTrack = when {
        amoled && dark -> MonoDarkCheckedTrack
        amoled -> MonoLightCheckedTrack
        else -> scheme.primary
    }
    val uncheckedTrack = when {
        amoled && dark -> MonoDarkA12UncheckedTrack
        amoled -> MonoLightA12UncheckedTrack
        dark -> lerp(scheme.surfaceContainerHighest, scheme.outline, 0.35f)
        else -> lerp(scheme.surfaceContainerHighest, scheme.outline, 0.25f)
    }
    val checkedThumb = when {
        amoled && dark -> MonoDarkCheckedThumb
        amoled -> MonoLightCheckedThumb
        else -> scheme.onPrimary
    }
    val uncheckedThumb = when {
        amoled && dark -> MonoDarkA12UncheckedThumb
        amoled -> MonoLightA12UncheckedThumb
        dark -> lerp(scheme.onSurfaceVariant, Color.White, 0.35f)
        else -> Color.White
    }

    val trackColor by animateColorAsState(
        targetValue = if (checked) checkedTrack else uncheckedTrack,
        animationSpec = colorSpec,
        label = "a12SwitchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) checkedThumb else uncheckedThumb,
        animationSpec = colorSpec,
        label = "a12SwitchThumb",
    )
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr

    val haptics = rememberHaptics()
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(checked) {
        if (settled) haptics.play(if (checked) Haptic.ToggleOn else Haptic.ToggleOff)
        settled = true
    }

    Box(
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(
                if (onCheckedChange != null) {
                    Modifier.minimumInteractiveComponentSize().toggleable(
                        value = checked,
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            )
            .size(A12TrackWidth, A12TrackHeight)
            .clip(CircleShape)
            .background(trackColor),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val travel = (A12TrackWidth - A12ThumbSize - A12ThumbPadding * 2).toPx()
                    val x = A12ThumbPadding.toPx() + travel * position
                    translationX = if (ltr) x else (A12TrackWidth.toPx() - A12ThumbSize.toPx() - x)
                }
                .size(A12ThumbSize)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

/**
 * Shared Material 3 (Android 13–15) and Material 3 Expressive (Android 16–17)
 * switch implementation with optional spring bounce and checkmark icon.
 */
@Composable
private fun MaterialSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showCheckIcon: Boolean,
    bouncy: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val amoled = LocalAmoledTheme.current
    val dark = scheme.background.luminance() < 0.5f

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (bouncy) {
            com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial()
        } else {
            com.music.bitchord.ui.theme.ExpressiveMotion.standardFastSpatial()
        },
        label = "m3SwitchPos",
    )
    val thumbSize by animateDpAsState(
        targetValue = when {
            pressed -> M3ThumbPressedSize
            checked -> M3ThumbCheckedSize
            showCheckIcon -> M3eThumbUncheckedSize
            else -> M3ThumbUncheckedSize
        },
        animationSpec = if (bouncy) {
            com.music.bitchord.ui.theme.ExpressiveMotion.fastSpatial()
        } else {
            com.music.bitchord.ui.theme.ExpressiveMotion.standardFastSpatial()
        },
        label = "m3SwitchThumbSize",
    )
    val checkAlpha by animateFloatAsState(
        targetValue = if (showCheckIcon && checked) 1f else 0f,
        animationSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects(),
        label = "m3SwitchCheckAlpha",
    )
    val colorSpec = com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects<Color>()

    val checkedTrack = when {
        amoled && dark -> MonoDarkCheckedTrack
        amoled -> MonoLightCheckedTrack
        else -> scheme.primary
    }
    val uncheckedTrack = when {
        amoled && dark -> MonoDarkM3UncheckedTrack
        amoled -> MonoLightM3UncheckedTrack
        else -> scheme.surfaceContainerHighest
    }
    val uncheckedOutline = when {
        amoled && dark -> MonoDarkM3Outline
        amoled -> MonoLightM3Outline
        else -> scheme.outline
    }
    val checkedThumb = when {
        amoled && dark -> MonoDarkCheckedThumb
        amoled -> MonoLightCheckedThumb
        else -> scheme.onPrimary
    }
    val checkTint = checkedTrack

    val trackColor by animateColorAsState(
        targetValue = if (checked) checkedTrack else uncheckedTrack,
        animationSpec = colorSpec,
        label = "m3SwitchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) Color.Transparent else uncheckedOutline,
        animationSpec = colorSpec,
        label = "m3SwitchBorder",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) checkedThumb else uncheckedOutline,
        animationSpec = colorSpec,
        label = "m3SwitchThumbColor",
    )
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr

    val haptics = rememberHaptics()
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(checked) {
        if (settled) haptics.play(if (checked) Haptic.ToggleOn else Haptic.ToggleOff)
        settled = true
    }

    Box(
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(
                if (onCheckedChange != null) {
                    Modifier.minimumInteractiveComponentSize().toggleable(
                        value = checked,
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            )
            .size(M3TrackWidth, M3TrackHeight)
            .clip(CircleShape)
            .background(trackColor)
            .border(M3TrackBorder, borderColor, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val startThumb = if (showCheckIcon) M3eThumbUncheckedSize else M3ThumbUncheckedSize
                    val startCenter = if (showCheckIcon) M3TrackHeight.toPx() / 2f else M3UncheckedInset.toPx() + startThumb.toPx() / 2f
                    val endCenter = if (showCheckIcon) M3TrackWidth.toPx() - M3TrackHeight.toPx() / 2f else M3TrackWidth.toPx() - M3CheckedInset.toPx() - M3ThumbCheckedSize.toPx() / 2f
                    val centerX = startCenter + (endCenter - startCenter) * position
                    val x = centerX - thumbSize.toPx() / 2f
                    translationX = if (ltr) x else (M3TrackWidth.toPx() - thumbSize.toPx() - x)
                }
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center,
        ) {
            if (checkAlpha > 0.01f) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier
                        .size(M3CheckIconSize)
                        .graphicsLayer {
                            alpha = checkAlpha
                            val s = 0.6f + 0.4f * checkAlpha
                            scaleX = s
                            scaleY = s
                        },
                )
            }
            if (showCheckIcon) {
                val closeAlpha = 1f - checkAlpha
                if (closeAlpha > 0.01f) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = uncheckedTrack,
                        modifier = Modifier
                            .size(M3CheckIconSize)
                            .graphicsLayer {
                                alpha = closeAlpha
                                val s = 0.6f + 0.4f * closeAlpha
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }
        }
    }
}

// Android monochrome neutral palette used when AMOLED theme is enabled.
private val MonoDarkCheckedTrack = Color(0xFFE2E2E2)
private val MonoDarkCheckedThumb = Color(0xFF1B1B1B)
private val MonoDarkA12UncheckedTrack = Color(0xFF474747)
private val MonoDarkA12UncheckedThumb = Color(0xFFC6C6C6)
private val MonoDarkM3UncheckedTrack = Color(0xFF1A1A1A)
private val MonoDarkM3Outline = Color(0xFF919191)

private val MonoLightCheckedTrack = Color(0xFF1F1F1F)
private val MonoLightCheckedThumb = Color.White
private val MonoLightA12UncheckedTrack = Color(0xFFD6D6D6)
private val MonoLightA12UncheckedThumb = Color.White
private val MonoLightM3UncheckedTrack = Color(0xFFF0F0F0)
private val MonoLightM3Outline = Color(0xFF757575)

// Android 12 Material You switch metrics (no outline, uniform thumb).
private val A12TrackWidth = 52.dp
private val A12TrackHeight = 28.dp
private val A12ThumbSize = 20.dp
private val A12ThumbPadding = 4.dp

// Material 3 / Material 3 Expressive switch metrics.
private val M3TrackWidth = 52.dp
private val M3TrackHeight = 32.dp
private val M3TrackBorder = 2.dp
private val M3ThumbUncheckedSize = 16.dp
private val M3eThumbUncheckedSize = 24.dp
private val M3ThumbCheckedSize = 24.dp
private val M3ThumbPressedSize = 28.dp
private val M3UncheckedInset = 8.dp
private val M3CheckedInset = 4.dp
private val M3CheckIconSize = 16.dp
