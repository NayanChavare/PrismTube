package com.music.bitchord.ui.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import java.lang.reflect.Method

internal actual fun uptimeMillis(): Long = SystemClock.uptimeMillis()

@Composable
internal actual fun rememberCopyToClipboard(): (String) -> Unit {
    val context = LocalContext.current
    return androidx.compose.runtime.remember(context) {
        { text ->
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            manager?.setPrimaryClip(android.content.ClipData.newPlainText("comment", text))
        }
    }
}

// RenderEffect, API 31+; `Modifier.blur` is a no-op below it.
internal actual val renderEffectBlurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

// Android 17 QPR2 (SDK 37.2+) makes RenderNode.setBackdropRenderEffect public.
// Gate on SDK_INT_FULL >= 37.2 (3_700_002) so Android 17 QPR0 (37.0), where the
// method exists as a blocked hidden API, never logs a hiddenapi denial.
private const val SDK_INT_FULL_ANDROID_17_QPR2 = 3_700_002

internal actual val backdropRenderEffectSupported: Boolean
    get() = Build.VERSION.SDK_INT >= 37 &&
        Build.VERSION.SDK_INT_FULL >= SDK_INT_FULL_ANDROID_17_QPR2 &&
        Qpr2BackdropBlur.supported

@Composable
internal actual fun VideoControlBackdrop(
    cornerRadius: Dp,
    blurRadius: Dp,
    glassTint: Color,
    modifier: Modifier,
) {
    if (!backdropRenderEffectSupported) return
    val density = LocalDensity.current
    val cornerPx = if (cornerRadius.value < 0f) -1f else with(density) { cornerRadius.toPx() }
    val blurPx = with(density) { blurRadius.toPx() }.coerceAtLeast(1f)
    val tintArgb = glassTint.toArgb()
    AndroidView(
        factory = { ctx -> Qpr2BackdropBlur.createView(ctx) },
        update = { view -> Qpr2BackdropBlur.updateView(view, cornerPx, blurPx, tintArgb) },
        modifier = modifier,
    )
}

@RequiresApi(Build.VERSION_CODES.S)
private object Qpr2BackdropBlur {
    private val setBackdropRenderEffectMethod: Method? = runCatching {
        RenderNode::class.java.getMethod("setBackdropRenderEffect", RenderEffect::class.java)
    }.getOrNull()

    val supported: Boolean
        get() = setBackdropRenderEffectMethod != null

    fun createView(context: Context): View = BackdropBlurView(context)

    fun updateView(view: View, cornerRadiusPx: Float, blurRadiusPx: Float, tintColor: Int) {
        (view as? BackdropBlurView)?.configure(cornerRadiusPx, blurRadiusPx, tintColor)
    }

    private class BackdropBlurView(context: Context) : View(context) {
        private val backdropNode = RenderNode("VideoControlBackdrop")
        private val roundOutline = Outline()
        private var cornerRadiusPx = -1f
        private var blurRadiusPx = 0f
        private var tintColor = 0

        init {
            setWillNotDraw(false)
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun configure(cornerPx: Float, blurPx: Float, tint: Int) {
            var changed = false
            if (cornerRadiusPx != cornerPx) {
                cornerRadiusPx = cornerPx
                changed = true
            }
            if (tintColor != tint) {
                tintColor = tint
                changed = true
            }
            if (blurRadiusPx != blurPx) {
                blurRadiusPx = blurPx
                val blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                try { setBackdropRenderEffectMethod?.invoke(backdropNode, blur) } catch (_: Throwable) {}
                changed = true
            }
            if (changed) invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (width <= 0 || height <= 0) return
            if (!canvas.isHardwareAccelerated || setBackdropRenderEffectMethod == null) {
                canvas.drawColor(tintColor)
                return
            }
            backdropNode.setPosition(0, 0, width, height)
            val radius = if (cornerRadiusPx < 0f) minOf(width, height) / 2f else cornerRadiusPx
            roundOutline.setRoundRect(0, 0, width, height, radius)
            backdropNode.setOutline(roundOutline)
            backdropNode.clipToOutline = true
            val recording = backdropNode.beginRecording(width, height)
            recording.drawColor(tintColor)
            backdropNode.endRecording()
            canvas.drawRenderNode(backdropNode)
        }
    }
}

@Composable
actual fun rememberScreenBrightnessController(): ScreenBrightnessController {
    val view = LocalView.current
    val context = LocalContext.current
    return androidx.compose.runtime.remember(view, context) {
        object : ScreenBrightnessController {
            override fun current(): Float {
                val window = com.music.bitchord.ui.theme.findWindow(view)
                val attr = window?.attributes?.screenBrightness ?: -1f
                if (attr in 0.01f..1.0f) return attr
                val sys = try {
                    android.provider.Settings.System.getInt(
                        context.contentResolver,
                        android.provider.Settings.System.SCREEN_BRIGHTNESS,
                        128,
                    )
                } catch (_: Throwable) {
                    128
                }
                return (sys / 255f).coerceIn(0.01f, 1.0f)
            }

            override fun set(level: Float) {
                val window = com.music.bitchord.ui.theme.findWindow(view) ?: return
                val lp = window.attributes
                lp.screenBrightness = level.coerceIn(0.01f, 1.0f)
                window.attributes = lp
            }
        }
    }
}

@Composable
internal actual fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
internal actual fun appLanguageTag(): String {
    val context = LocalContext.current
    return AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
        ?.takeIf { it.isNotBlank() }
        ?: context.resources.configuration.locales.get(0).toLanguageTag()
}

/**
 * Back goes to [onBack] while [enabled], ahead of the sheet the player is drawn
 * in.
 *
 * The BackHandler can't do that on its own. The player is a ModalBottomSheet,
 * and from API 33 the sheet puts its own dismiss straight onto the window's
 * OnBackInvokedDispatcher at PRIORITY_DEFAULT — which is also where the dialog
 * dispatcher that every BackHandler feeds ends up, and at equal priority the
 * platform picks whichever registered last: the sheet's, every time. So on 33+
 * this outranks it with an overlay-priority callback for as long as [enabled]
 * holds, and only that long — otherwise the sheet keeps its own back handling
 * and its predictive-back shrink. Below 33 there is no window dispatcher to
 * outrank and the BackHandler is already the newest callback on the dialog's.
 *
 * Call order is priority order among these: a later call is the one back
 * reaches first while both are enabled.
 */
@Composable
actual fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val view = LocalView.current
        DisposableEffect(view, enabled) {
            val callback = if (enabled) OverlayBack.register(view, onBack) else null
            onDispose { OverlayBack.unregister(view, callback) }
        }
    }
}

/**
 * A back callback that outranks whatever else the window has registered —
 * here, the sheet the player is drawn in. See the call site in
 * [NowPlayingScreen] for why it takes that.
 *
 * Everything that names an `android.window` type lives in this object so those
 * classes, which don't exist below API 33, are only ever *loaded* on a device
 * that has them: the callback comes back as [Any] rather than as the platform
 * interface for the same reason. Gating the calls on [Build.VERSION.SDK_INT]
 * is very likely enough by itself; this way it can't come down to how eagerly
 * a particular runtime resolves a reference it is never going to use.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object OverlayBack {
    /** The registered callback, to hand back to [unregister]; null if it couldn't be. */
    fun register(view: View, onBack: () -> Unit): Any? {
        val dispatcher = view.findOnBackInvokedDispatcher() ?: return null
        val callback = OnBackInvokedCallback { onBack() }
        dispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_OVERLAY,
            callback,
        )
        return callback
    }

    fun unregister(view: View, callback: Any?) {
        if (callback !is OnBackInvokedCallback) return
        view.findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(callback)
    }
}

/**
 * A touch drag is the only thing that can move this platform's drawer, and a
 * drag is also how the list inside it scrolls — so a finger that runs out of
 * list has to take the drawer with it. See [PlayerDrawer].
 */
internal actual val drawerFollowsListScroll: Boolean get() = true

internal actual fun DrawScope.clipShiftedDown(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    dy: Float,
    block: DrawScope.() -> Unit,
) {
    clipRect(left = left, top = top, right = right, bottom = bottom) {
        translate(top = dy) { block() }
    }
}
