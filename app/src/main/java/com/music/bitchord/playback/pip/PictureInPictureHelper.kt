package com.music.bitchord.playback.pip

import android.app.Activity
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Rational
import android.view.View
import androidx.annotation.RequiresApi
import com.music.bitchord.R
import kotlin.math.roundToInt

/**
 * Helper for Picture-in-Picture mode support, ported from Flow-Tube/Flow.
 */
object PictureInPictureHelper {
    const val ACTION_PLAY = "com.prismtube.app.action.PIP_PLAY"
    const val ACTION_PAUSE = "com.prismtube.app.action.PIP_PAUSE"
    const val ACTION_PREVIOUS = "com.prismtube.app.action.PIP_PREVIOUS"
    const val ACTION_NEXT = "com.prismtube.app.action.PIP_NEXT"
    const val ACTION_BACKGROUND = "com.prismtube.app.action.PIP_BACKGROUND"
    const val ACTION_REPLAY = "com.prismtube.app.action.PIP_REPLAY"

    private const val REQUEST_CODE_PLAY = 1
    private const val REQUEST_CODE_PAUSE = 2
    private const val REQUEST_CODE_PREVIOUS = 3
    private const val REQUEST_CODE_NEXT = 4
    private const val REQUEST_CODE_BACKGROUND = 6
    private const val REQUEST_CODE_REPLAY = 7
    private const val ACTION_PICTURE_IN_PICTURE_SETTINGS = "android.settings.PICTURE_IN_PICTURE_SETTINGS"

    /** The video player view's bounds in the window; the PiP source hint is the video's part of it. */
    @Volatile
    internal var videoViewBounds: PipBounds? = null
        private set

    private class ArmedParams(
        val isPlaying: Boolean,
        val navigation: PipQueueNavigation?,
        val offerBackground: Boolean,
    )

    @Volatile
    private var armedParams: ArmedParams? = null

    @Volatile
    var videoHasNext: Boolean = false
        private set

    internal fun setVideoHasNext(hasNext: Boolean) {
        videoHasNext = hasNext
    }

    @Volatile
    internal var videoStop: PipStop? = null
        private set

    internal fun setVideoStop(stop: PipStop?) {
        videoStop = stop
    }

    @Volatile
    var currentVideoAspectRatio: Float = DEFAULT_VIDEO_ASPECT_RATIO
        private set

    @Volatile
    var isAutoEnterArmed: Boolean = false
        private set

    @Volatile
    var isEnteringPip: Boolean = false

    internal fun setVideoViewBounds(
        activity: Activity?,
        bounds: PipBounds?,
    ) {
        if (bounds == videoViewBounds) return
        videoViewBounds = bounds
        val armed = armedParams?.takeIf { isAutoEnterArmed } ?: return
        if (activity == null || bounds == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (activity.isInPictureInPictureMode || isEnteringPip) return
        updatePipParams(
            activity = activity,
            isPlaying = armed.isPlaying,
            autoEnterEnabled = true,
            navigation = armed.navigation,
            offerBackground = armed.offerBackground,
        )
    }

    fun systemEntersPipOnLeave(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isAutoEnterArmed

    fun isPipSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun isPipAllowed(context: Context): Boolean {
        if (!isPipSupported(context)) return false
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return true
        return try {
            val mode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                        Process.myUid(),
                        context.packageName,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                        Process.myUid(),
                        context.packageName,
                    )
                }
            mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
        } catch (_: Exception) {
            true
        }
    }

    fun openPipSettings(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val packageUri = Uri.parse("package:${activity.packageName}")
        val intents = listOf(
            Intent(ACTION_PICTURE_IN_PICTURE_SETTINGS, packageUri),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
        )
        for (intent in intents) {
            runCatching {
                activity.startActivity(intent)
                return
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun enterPipMode(
        activity: Activity,
        aspectRatio: Float = currentVideoAspectRatio,
        isPlaying: Boolean = true,
        autoEnterEnabled: Boolean = false,
        navigation: PipQueueNavigation? = null,
        offerBackground: Boolean = false,
    ): Boolean {
        if (!isPipSupported(activity)) return false
        if (!isPipAllowed(activity)) {
            openPipSettings(activity)
            return false
        }
        return try {
            isEnteringPip = true
            val params = buildPipParams(
                activity,
                aspectRatio,
                isPlaying,
                autoEnterEnabled,
                navigation,
                offerBackground,
            )
            val entered = activity.enterPictureInPictureMode(params)
            if (!entered) isEnteringPip = false
            entered
        } catch (_: Exception) {
            isEnteringPip = false
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun updatePipParams(
        activity: Activity,
        aspectRatio: Float = currentVideoAspectRatio,
        isPlaying: Boolean = true,
        autoEnterEnabled: Boolean = false,
        navigation: PipQueueNavigation? = null,
        offerBackground: Boolean = false,
    ) {
        if (!isPipSupported(activity)) return
        armedParams = ArmedParams(isPlaying, navigation, offerBackground).takeIf { autoEnterEnabled }
        try {
            val params = buildPipParams(
                activity,
                aspectRatio,
                isPlaying,
                autoEnterEnabled,
                navigation,
                offerBackground,
            )
            activity.setPictureInPictureParams(params)
        } catch (_: Exception) {
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(
        context: Context,
        requestedAspectRatio: Float,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
        navigation: PipQueueNavigation?,
        offerBackground: Boolean,
    ): PictureInPictureParams {
        val safeAspectRatio = sanitizePipAspectRatio(requestedAspectRatio)
        currentVideoAspectRatio = safeAspectRatio
        val aspectRatio = Rational((safeAspectRatio * 1_000).roundToInt(), 1_000)

        val maxActions = (context as? Activity)?.maxNumPictureInPictureActions ?: Int.MAX_VALUE
        val actions = pipActionSpecs(
            isPlaying = isPlaying,
            navigation = navigation,
            maxActions = maxActions,
            offerBackground = offerBackground,
            videoHasNext = videoHasNext,
            videoStop = videoStop,
            systemRtl = Resources.getSystem().configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL,
        ).map { createRemoteAction(context, it) }

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)
            .setActions(actions)

        videoViewBounds
            ?.let { pipSourceBounds(it, safeAspectRatio) }
            ?.let { builder.setSourceRectHint(Rect(it.left, it.top, it.right, it.bottom)) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            builder.setSeamlessResizeEnabled(true)
        }
        isAutoEnterArmed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && autoEnterEnabled
        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun createRemoteAction(
        context: Context,
        spec: PipActionSpec,
    ): RemoteAction {
        val (iconResId, titleResId, action, requestCode) = when (spec.control) {
            PipControl.BACKGROUND -> PipButton(
                R.drawable.ic_pip_listen_background,
                R.string.pip_listen_in_background,
                ACTION_BACKGROUND,
                REQUEST_CODE_BACKGROUND,
            )
            PipControl.PREVIOUS -> PipButton(
                R.drawable.ic_widget_previous,
                R.string.pip_previous,
                ACTION_PREVIOUS,
                REQUEST_CODE_PREVIOUS,
            )
            PipControl.PLAY -> PipButton(
                R.drawable.ic_widget_play,
                R.string.pip_play,
                ACTION_PLAY,
                REQUEST_CODE_PLAY,
            )
            PipControl.PAUSE -> PipButton(
                R.drawable.ic_widget_pause,
                R.string.pip_pause,
                ACTION_PAUSE,
                REQUEST_CODE_PAUSE,
            )
            PipControl.REPLAY -> PipButton(
                R.drawable.ic_pip_replay,
                R.string.pip_play,
                ACTION_REPLAY,
                REQUEST_CODE_REPLAY,
            )
            PipControl.NEXT -> PipButton(
                R.drawable.ic_widget_next,
                R.string.pip_next,
                ACTION_NEXT,
                REQUEST_CODE_NEXT,
            )
        }
        val title = context.getString(titleResId)
        val intent = Intent(action).apply { setPackage(context.packageName) }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent, flags)
        return RemoteAction(
            Icon.createWithResource(context, iconResId),
            title,
            title,
            pendingIntent,
        ).apply { isEnabled = spec.enabled }
    }

    private data class PipButton(
        val iconResId: Int,
        val titleResId: Int,
        val action: String,
        val requestCode: Int,
    )

    fun createPipActionReceiver(
        onPlay: () -> Unit,
        onPause: () -> Unit,
        onPrevious: () -> Unit = {},
        onNext: () -> Unit = {},
        onBackground: () -> Unit = {},
        onReplay: () -> Unit = {},
    ): BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PLAY -> onPlay()
                ACTION_PAUSE -> onPause()
                ACTION_PREVIOUS -> onPrevious()
                ACTION_NEXT -> onNext()
                ACTION_BACKGROUND -> onBackground()
                ACTION_REPLAY -> onReplay()
            }
        }
    }

    fun getPipIntentFilter(): IntentFilter = IntentFilter().apply {
        addAction(ACTION_PLAY)
        addAction(ACTION_PAUSE)
        addAction(ACTION_PREVIOUS)
        addAction(ACTION_NEXT)
        addAction(ACTION_BACKGROUND)
        addAction(ACTION_REPLAY)
    }
}
