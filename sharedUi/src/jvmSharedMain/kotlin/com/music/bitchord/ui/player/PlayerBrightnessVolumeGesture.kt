package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

enum class PlayerAdjustKind { BRIGHTNESS, VOLUME }

@Immutable
data class PlayerAdjustHud(
    val kind: PlayerAdjustKind,
    val level: Float,
    val dragging: Boolean,
)

/**
 * Vertical drag gesture adjusting screen brightness (outer left edge) and media
 * volume (outer right edge), keeping the wide center zone free for vertical
 * player gestures (swipe down to exit fullscreen / minimize).
 */
@Composable
fun Modifier.playerBrightnessVolumeGestures(
    enabled: Boolean,
    brightnessController: ScreenBrightnessController = rememberScreenBrightnessController(),
    onHudChanged: (PlayerAdjustHud?) -> Unit,
    onVerticalDragFallbackStart: ((startY: Float) -> Unit)? = null,
    onVerticalDragFallback: ((deltaY: Float) -> Unit)? = null,
): Modifier {
    val latestOnHud by rememberUpdatedState(onHudChanged)
    val latestBrightness by rememberUpdatedState(brightnessController)
    val latestFallbackStart by rememberUpdatedState(onVerticalDragFallbackStart)
    val latestFallbackDrag by rememberUpdatedState(onVerticalDragFallback)
    return pointerInput(enabled) {
        if (!enabled && latestFallbackDrag == null) return@pointerInput
        val topGuardPx = 56.dp.toPx()
        val bottomGuardPx = 40.dp.toPx()
        val sideGuardPx = 18.dp.toPx()
        val maxEdgeZonePx = 96.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = down.position
            if (start.y <= topGuardPx ||
                start.y >= size.height - bottomGuardPx ||
                start.x <= sideGuardPx ||
                start.x >= size.width - sideGuardPx
            ) {
                return@awaitEachGesture
            }
            val width = size.width.toFloat().coerceAtLeast(1f)
            val edgeZonePx = (width * 0.12f).coerceAtMost(maxEdgeZonePx)
            val inLeftZone = start.x < edgeZonePx
            val inRightZone = start.x > width - edgeZonePx
            val activeKind: PlayerAdjustKind? = when {
                enabled && inLeftZone -> PlayerAdjustKind.BRIGHTNESS
                enabled && inRightZone -> PlayerAdjustKind.VOLUME
                else -> null
            }
            val fallback = latestFallbackDrag
            if (activeKind == null && fallback == null) return@awaitEachGesture

            var overSlop = 0f
            val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                change.consume()
                overSlop = over
            } ?: return@awaitEachGesture

            if (activeKind != null) {
                var currentLevel = if (activeKind == PlayerAdjustKind.BRIGHTNESS) {
                    latestBrightness.current()
                } else {
                    PlayerPlatform.host.volume.level.value
                }
                val fullRangePx = (size.height * 0.72f).coerceAtLeast(180.dp.toPx())
                val minVal = if (activeKind == PlayerAdjustKind.BRIGHTNESS) 0.01f else 0f
                val applyDelta: (Float) -> Unit = { dy ->
                    currentLevel = (currentLevel - dy / fullRangePx).coerceIn(minVal, 1f)
                    if (activeKind == PlayerAdjustKind.BRIGHTNESS) {
                        latestBrightness.set(currentLevel)
                    } else {
                        PlayerPlatform.host.volume.set(currentLevel)
                    }
                    latestOnHud(PlayerAdjustHud(activeKind, currentLevel, dragging = true))
                }
                applyDelta(overSlop)
                verticalDrag(drag.id) { change ->
                    val dy = change.positionChange().y
                    if (dy != 0f) {
                        change.consume()
                        applyDelta(dy)
                    }
                }
                latestOnHud(PlayerAdjustHud(activeKind, currentLevel, dragging = false))
            } else if (fallback != null) {
                latestFallbackStart?.invoke(start.y)
                fallback(overSlop)
                verticalDrag(drag.id) { change ->
                    val dy = change.positionChange().y
                    if (dy != 0f) {
                        change.consume()
                        fallback(dy)
                    }
                }
            }
        }
    }
}

/**
 * Compact frosted vertical pill indicator shown on the opposite side of the
 * player while adjusting brightness (left drag -> right HUD) or volume
 * (right drag -> left HUD).
 */
@Composable
fun PlayerAdjustHudOverlay(
    hud: PlayerAdjustHud?,
    modifier: Modifier = Modifier,
) {
    var displayedHud by remember { mutableStateOf<PlayerAdjustHud?>(null) }
    if (hud != null) displayedHud = hud
    val active = hud ?: displayedHud

    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = hud != null,
            enter = if (backdropRenderEffectSupported) androidx.compose.animation.EnterTransition.None else fadeIn(com.music.bitchord.ui.theme.ExpressiveMotion.fastEffects()),
            exit = if (backdropRenderEffectSupported) androidx.compose.animation.ExitTransition.None else fadeOut(com.music.bitchord.ui.theme.ExpressiveMotion.defaultEffects()),
            modifier = Modifier
                .align(
                    if (active?.kind == PlayerAdjustKind.BRIGHTNESS) Alignment.CenterEnd else Alignment.CenterStart,
                )
                .padding(horizontal = 24.dp),
        ) {
            val shown = active ?: return@AnimatedVisibility
            val pct = (shown.level * 100f).roundToInt().coerceIn(0, 100)
            val icon = when (shown.kind) {
                PlayerAdjustKind.BRIGHTNESS -> when {
                    pct < 33 -> Icons.Rounded.BrightnessLow
                    pct < 66 -> Icons.Rounded.BrightnessMedium
                    else -> Icons.Rounded.BrightnessHigh
                }
                PlayerAdjustKind.VOLUME -> when {
                    pct == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                    pct < 40 -> Icons.AutoMirrored.Rounded.VolumeMute
                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                }
            }
            VideoControlBox(
                shape = RoundedCornerShape(24.dp),
                cornerRadius = 24.dp,
                fallbackTint = Color.Black.copy(alpha = 0.72f),
            ) {
                Column(
                    modifier = Modifier
                        .width(48.dp)
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(84.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(shown.level.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Text(
                        text = "$pct%",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
