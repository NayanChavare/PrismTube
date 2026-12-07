package com.music.bitchord.playback

import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class OutputRebuildOrderTest {

    private fun fakePlayer(name: String, events: MutableList<String>): ExoPlayer = Proxy.newProxyInstance(
        ExoPlayer::class.java.classLoader,
        arrayOf(ExoPlayer::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "release" -> events += "$name.release"
            "setPlayWhenReady" -> events += "$name.playWhenReady"
        }
        null
    } as ExoPlayer

    @Test
    fun `old players are released before the replacement starts`() {
        val events = mutableListOf<String>()
        val oldActive = fakePlayer("oldActive", events)
        val oldSpare = fakePlayer("oldSpare", events)
        val newActive = fakePlayer("newActive", events)

        retireThenStart(oldActive, oldSpare, newActive, playWhenReady = true)

        assertEquals(listOf("oldActive.release", "oldSpare.release", "newActive.playWhenReady"), events)
    }

    @Test
    fun `telephony and SCO devices do not count as media output routes`() {
        assertFalse(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertFalse(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE))
        assertFalse(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_TELEPHONY))

        assertTrue(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertTrue(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertTrue(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertTrue(isMediaAudioOutputDevice(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
    }

    @Test
    fun `output reconfiguration defers during calls or transient focus loss`() {
        assertTrue(
            shouldDeferOutputReconfiguration(
                audioMode = AudioManager.MODE_NORMAL,
                playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS,
            ),
        )
        assertTrue(
            shouldDeferOutputReconfiguration(
                audioMode = AudioManager.MODE_IN_CALL,
                playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE,
            ),
        )
        assertTrue(
            shouldDeferOutputReconfiguration(
                audioMode = AudioManager.MODE_RINGTONE,
                playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE,
            ),
        )
        assertTrue(
            shouldDeferOutputReconfiguration(
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE,
            ),
        )
        assertFalse(
            shouldDeferOutputReconfiguration(
                audioMode = AudioManager.MODE_NORMAL,
                playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE,
            ),
        )
    }
}
