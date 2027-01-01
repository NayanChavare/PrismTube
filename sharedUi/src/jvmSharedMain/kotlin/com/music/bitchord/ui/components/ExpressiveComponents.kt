package com.music.bitchord.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.theme.ExpressiveMotion
import com.music.bitchord.ui.theme.ExpressiveShapeTokens
import com.music.bitchord.ui.theme.ExpressiveSpacing
import com.music.bitchord.ui.theme.ExpressiveStateLayers
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Material 3 Expressive Loading Indicator (`dsdb-m3` v42.1.24):
 * - Default container: `48×48dp`, active shape: `38dp` (scales proportionally).
 * - Smoothly cycles through rounded polygon lobes matching M3E's 7-shape loop.
 * - [delayMillis] avoids flashing on sub-200ms cache hits (per M3E wait-time rule).
 */
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    delayMillis: Long = 0L,
    contentDescription: String? = "Loading",
) {
    var visible by remember(delayMillis) { mutableStateOf(delayMillis <= 0L) }
    LaunchedEffect(delayMillis) {
        if (!visible) {
            delay(delayMillis)
            visible = true
        }
    }
    if (!visible) {
        Spacer(modifier.size(size))
        return
    }

    val animate = LocalPlayingBarsMotion.current
    val transition = if (animate) rememberInfiniteTransition(label = "m3eLoading") else null
    val phase = if (transition != null) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 7f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4550, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "m3eLoadingPhase",
        ).value
    } else {
        0f
    }
    val rotation = if (transition != null) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4550, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "m3eLoadingSpin",
        ).value
    } else {
        0f
    }

    // Lobe count & depth morphing loosely inspired by M3E's 7-shape sequence.
    val lobes = remember { floatArrayOf(4f, 6f, 8f, 12f, 5f, 3f, 7f) }
    val depths = remember { floatArrayOf(0.18f, 0.14f, 0.10f, 0.08f, 0.22f, 0.16f, 0.12f) }
    val samples = 72
    val angles = remember {
        FloatArray(samples + 1) { i -> (i.toFloat() / samples) * (2f * PI.toFloat()) }
    }
    val unitCos = remember { FloatArray(samples + 1) { i -> cos(angles[i]) } }
    val unitSin = remember { FloatArray(samples + 1) { i -> sin(angles[i]) } }
    val path = remember { Path() }

    Canvas(
        modifier = modifier
            .size(size)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        val idx = phase.toInt().coerceIn(0, 6)
        val next = (idx + 1) % 7
        val t = phase - idx
        // Smoothstep between consecutive shapes.
        val s = t * t * (3f - 2f * t)
        val lobeA = lobes[idx]
        val lobeB = lobes[next]
        val depthA = depths[idx]
        val depthB = depths[next]
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val baseR = this.size.minDimension * 0.44f
        path.rewind()
        for (i in 0..samples) {
            val angle = angles[i]
            val rA = baseR * (1f + depthA * cos(lobeA * angle))
            val rB = baseR * (1f + depthB * cos(lobeB * angle))
            val r = rA + (rB - rA) * s
            val x = cx + r * unitCos[i]
            val y = cy + r * unitSin[i]
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        rotate(degrees = rotation, pivot = Offset(cx, cy)) {
            drawPath(path = path, color = color)
        }
    }
}

/**
 * Contained M3E Loading Indicator for pull-to-refresh and busy backgrounds.
 * Exact `dsdb-m3` spec: `48×48dp` circular `primaryContainer`, `38dp` active shape
 * in `onPrimaryContainer`.
 */
@Composable
fun ContainedExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    containerSize: Dp = 48.dp,
    indicatorSize: Dp = 32.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    contentDescription: String? = "Loading",
) {
    Box(
        modifier = modifier
            .size(containerSize)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        ExpressiveLoadingIndicator(
            size = indicatorSize,
            color = indicatorColor,
            contentDescription = contentDescription,
        )
    }
}

/**
 * Material 3 Expressive Wavy Linear Progress Indicator (`dsdb-m3` v42.1.24):
 * - Height `10dp`, track & active stroke `4dp`
 * - Wave amplitude `3dp`, wavelength `40dp` (det.) / `20dp` (indet.)
 * - Gap `4dp`, stop indicator `4dp` circle
 * - Flattens smoothly when paused or at `progress >= 0.999f`.
 */
@Composable
fun LinearWavyProgressIndicator(
    progress: Float?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    activeWave: Boolean = true,
) {
    val waveRunning = activeWave && (progress == null || progress in 0.01f..0.995f)
    val ampFactor by animateFloatAsState(
        targetValue = if (waveRunning) 1f else 0f,
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "wavyAmp",
    )
    val phase = if (waveRunning || ampFactor > 0.01f) {
        rememberInfiniteTransition(label = "wavyPhase").animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wavyPhaseOffset",
        ).value
    } else {
        0f
    }
    val path = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp),
    ) {
        val strokePx = 4.dp.toPx()
        val ampPx = 3.dp.toPx() * ampFactor
        val gapPx = 4.dp.toPx()
        val cy = size.height / 2f
        val halfStroke = strokePx / 2f
        val maxW = size.width

        if (progress == null) {
            // Indeterminate wavy segment sweeping across the track.
            val wavelengthPx = 20.dp.toPx()
            val norm = (phase / (2f * PI.toFloat()))
            val segLen = maxW * 0.42f
            val startX = (norm * (maxW + segLen) - segLen).coerceIn(halfStroke, maxW - halfStroke)
            val endX = (norm * (maxW + segLen)).coerceIn(halfStroke, maxW - halfStroke)
            if (startX > halfStroke + gapPx) {
                drawLine(
                    color = trackColor,
                    start = Offset(halfStroke, cy),
                    end = Offset((startX - gapPx).coerceAtLeast(halfStroke), cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }
            if (endX < maxW - halfStroke - gapPx) {
                drawLine(
                    color = trackColor,
                    start = Offset((endX + gapPx).coerceAtMost(maxW - halfStroke), cy),
                    end = Offset(maxW - halfStroke, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }
            if (endX > startX + 1f) {
                path.rewind()
                var x = startX
                val step = 3.dp.toPx()
                var first = true
                while (x <= endX) {
                    val y = cy + ampPx * sin((x / wavelengthPx) * 2f * PI.toFloat() - phase)
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += step
                }
                val lastY = cy + ampPx * sin((endX / wavelengthPx) * 2f * PI.toFloat() - phase)
                path.lineTo(endX, lastY)
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        } else {
            val clamped = progress.coerceIn(0f, 1f)
            val wavelengthPx = 40.dp.toPx()
            val activeEnd = (halfStroke + (maxW - strokePx) * clamped).coerceIn(halfStroke, maxW - halfStroke)
            if (clamped > 0.002f) {
                if (ampPx < 0.1f) {
                    drawLine(
                        color = color,
                        start = Offset(halfStroke, cy),
                        end = Offset(activeEnd, cy),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                } else {
                    path.rewind()
                    var x = halfStroke
                    val step = 3.dp.toPx()
                    var first = true
                    while (x <= activeEnd) {
                        val y = cy + ampPx * sin((x / wavelengthPx) * 2f * PI.toFloat() - phase)
                        if (first) {
                            path.moveTo(x, y)
                            first = false
                        } else {
                            path.lineTo(x, y)
                        }
                        x += step
                    }
                    val lastY = cy + ampPx * sin((activeEnd / wavelengthPx) * 2f * PI.toFloat() - phase)
                    path.lineTo(activeEnd, lastY)
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            val trackStart = if (clamped > 0.002f) activeEnd + gapPx + strokePx * 0.5f else halfStroke
            if (trackStart < maxW - halfStroke) {
                drawLine(
                    color = trackColor,
                    start = Offset(trackStart, cy),
                    end = Offset(maxW - halfStroke, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }
            // M3E 4dp stop indicator dot at trailing end when track contrast may be low.
            if (clamped < 0.999f) {
                drawCircle(
                    color = color,
                    radius = strokePx / 2f,
                    center = Offset(maxW - halfStroke, cy),
                )
            }
        }
    }
}

/**
 * Material 3 Expressive Split Button (`dsdb-m3` v42.1.24, Small 40dp default):
 * - `2dp` gap between leading action and trailing menu button.
 * - Outer shape `full`; unselected inner corner `4dp`; trailing inner corner
 *   morphs to `full` when [menuExpanded] is true.
 * - Trailing chevron rotates `180°` using **Standard** motion scheme (`0.9 / 1400`).
 */
@Composable
fun ExpressiveSplitButton(
    label: String,
    menuExpanded: Boolean,
    onPrimaryClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    leadingIcon: ImageVector? = null,
    trailingContentDescription: String = "More options",
) {
    val trailingInnerRadius by animateDpAsState(
        targetValue = if (menuExpanded) 20.dp else ExpressiveShapeTokens.ExtraSmall,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "splitInnerRadius",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = ExpressiveMotion.standardFastSpatial(),
        label = "splitChevron",
    )
    val leadingShape = RoundedCornerShape(
        topStart = 20.dp,
        bottomStart = 20.dp,
        topEnd = ExpressiveShapeTokens.ExtraSmall,
        bottomEnd = ExpressiveShapeTokens.ExtraSmall,
    )
    val trailingShape = RoundedCornerShape(
        topStart = trailingInnerRadius.coerceAtLeast(0.dp),
        bottomStart = trailingInnerRadius.coerceAtLeast(0.dp),
        topEnd = 20.dp,
        bottomEnd = 20.dp,
    )

    Row(
        modifier = modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(ExpressiveSpacing.SegmentedGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .height(40.dp)
                .defaultMinSize(minHeight = ExpressiveStateLayers.MinTouchTarget)
                .clip(leadingShape)
                .background(containerColor)
                .clickable(role = Role.Button, onClick = onPrimaryClick)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .height(40.dp)
                .width(42.dp)
                .clip(trailingShape)
                .background(containerColor)
                .clickable(role = Role.Button, onClick = onMenuClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = trailingContentDescription,
                tint = contentColor,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}

/**
 * Material 3 Expressive Filter Chip (`dsdb-m3` v42.1.24):
 * - Height `32dp`
 * - Unselected corner `12dp` → selected corner `full` (`16dp` at `32dp` height)
 * - Outline `1dp` unselected → `0dp` selected
 * - `4dp` internal gap, `16dp` horizontal padding.
 */
@Composable
fun ExpressiveFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    unselectedContainerColor: Color = Color.Transparent,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    outlineColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "chipPressScale",
    )
    val corner by animateDpAsState(
        targetValue = when {
            pressed -> ExpressiveShapeTokens.Small
            selected -> 16.dp
            else -> ExpressiveShapeTokens.Medium
        },
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "chipCorner",
    )
    val bg by animateColorAsState(
        targetValue = if (selected) selectedContainerColor else unselectedContainerColor,
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) selectedContentColor else unselectedContentColor,
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "chipFg",
    )
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Row(
        modifier = modifier
            .height(32.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(bg)
            .then(
                if (!selected) {
                    Modifier.border(1.dp, outlineColor, shape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Checkbox,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
