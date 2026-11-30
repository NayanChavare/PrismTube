package com.music.bitchord.playback.pip

import android.app.Activity
import android.os.Build
import com.music.bitchord.ui.player.MusicVideoEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Coordinates Picture-in-Picture state between [com.music.bitchord.MainActivity],
 * [com.music.bitchord.ui.player.AndroidPlayerHost], and [MusicVideoEngine].
 */
object PipController {
    private val _isInPip = MutableStateFlow(false)
    val isInPip: StateFlow<Boolean> = _isInPip.asStateFlow()

    @Volatile
    private var activityRef: WeakReference<Activity>? = null

    @Volatile
    private var lastEligible: Boolean = false

    @Volatile
    private var lastPlaying: Boolean = false

    @Volatile
    private var lastHasNext: Boolean = false

    @Volatile
    private var lastEnded: Boolean = false

    fun bind(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    fun unbind(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
        }
    }

    fun setInPip(inPip: Boolean) {
        PictureInPictureHelper.isEnteringPip = false
        _isInPip.value = inPip
    }

    fun isSupported(): Boolean = activityRef?.get()?.let(PictureInPictureHelper::isPipSupported) == true

    fun updateBounds(left: Int, top: Int, right: Int, bottom: Int) {
        val activity = activityRef?.get() ?: return
        PictureInPictureHelper.setVideoViewBounds(activity, PipBounds(left, top, right, bottom))
    }

    fun syncState(
        eligible: Boolean,
        isPlaying: Boolean,
        hasNext: Boolean,
        ended: Boolean = false,
        aspectRatio: Float = MusicVideoEngine.aspect.value,
    ) {
        lastEligible = eligible
        lastPlaying = isPlaying
        lastHasNext = hasNext
        lastEnded = ended
        val activity = activityRef?.get() ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        PictureInPictureHelper.setVideoHasNext(hasNext)
        PictureInPictureHelper.setVideoStop(pipStopOf(ended))
        PictureInPictureHelper.updatePipParams(
            activity = activity,
            aspectRatio = aspectRatio,
            isPlaying = isPlaying,
            autoEnterEnabled = eligible && isPlaying,
            offerBackground = true,
        )
    }

    fun requestPip(): Boolean {
        val activity = activityRef?.get() ?: return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return PictureInPictureHelper.enterPipMode(
            activity = activity,
            aspectRatio = MusicVideoEngine.aspect.value,
            isPlaying = lastPlaying,
            autoEnterEnabled = lastEligible && lastPlaying,
            offerBackground = true,
        )
    }

    fun onUserLeaveHint(): Boolean {
        if (!lastEligible || !lastPlaying) return false
        if (PictureInPictureHelper.systemEntersPipOnLeave()) return false
        return requestPip()
    }
}
