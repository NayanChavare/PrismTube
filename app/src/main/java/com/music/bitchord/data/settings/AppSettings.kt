package com.music.bitchord.data.settings

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.media3.common.Player
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.innertube.MorpheClientType
import com.music.bitchord.data.innertube.MorpheStreamResolver
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.ui.components.VideoThumbnails
import kotlinx.coroutines.flow.MutableStateFlow

enum class DownloadQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val perTrack: String,
    val keepsLossless: Boolean,
) {
    STANDARD(128, "Standard", "~128 kbps Opus · fits more on the device", "~4 MB", false),
    HIGH(Int.MAX_VALUE, "High", "Best audio on offer", "~8 MB", false),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Best available audio", "~16 MB", true),
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark")
}

enum class AppFont { DEFAULT, LEGACY }

enum class SongSort {
    DEFAULT,
    TRACK_NUMBER,
    TITLE_ASC,
    TITLE_DESC,
    DATE_ADDED_ASC,
    DATE_ADDED_DESC,
}

/**
 * App settings, backed by SharedPreferences and exposed as flows.
 *
 * PlaybackService runs in the same process as the UI, so it observes these
 * same flows and applies changes to the live ExoPlayer instance immediately.
 */
object AppSettings {

    private lateinit var prefs: SharedPreferences

    @Suppress("unused")
    private lateinit var authStore: AuthStore

    val audioQualityWifi = MutableStateFlow(AudioQuality.HIGH)
    val audioQualityCellular = MutableStateFlow(AudioQuality.HIGH)

    val videoQualityWifi = MutableStateFlow(VideoQuality.AUTO)
    val videoQualityCellular = MutableStateFlow(VideoQuality.AUTO)

    val downloadQuality = MutableStateFlow(DownloadQuality.HIGH)
    val wifiOnlyDownloads = MutableStateFlow(true)
    val exportDownloads = MutableStateFlow(false)
    val syncDownloadedPlaylists = MutableStateFlow(false)
    val downloadLikedSongs = MutableStateFlow(false)

    /** Whether the active network charges for data. `null` while offline. */
    val meteredConnection = MutableStateFlow<Boolean?>(null)

    val sleepTimerFadeOut = MutableStateFlow(true)
    val skipSilence = MutableStateFlow(false)
    val youtubePremiumAudio = MutableStateFlow(false)

    val playbackSpeed = MutableStateFlow(1.0f)
    val themeMode = MutableStateFlow(ThemeMode.DARK)
    val amoledTheme = MutableStateFlow(false)
    val appFont = MutableStateFlow(AppFont.DEFAULT)

    val autoplay = MutableStateFlow(true)
    val shuffleEnabled = MutableStateFlow(false)
    val repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)

    val showNerdStats = MutableStateFlow(false)
    val reduceAnimation = MutableStateFlow(false)
    val onboardingComplete = MutableStateFlow(false)
    val performanceRefreshRate = MutableStateFlow(DEFAULT_PERFORMANCE_REFRESH_RATE)
    val stopOnTaskRemoved = MutableStateFlow(true)
    val morpheSpoofEnabled = MutableStateFlow(true)
    val morpheSpoofClient = MutableStateFlow(MorpheClientType.TV_SABR)
    val hideVolumeBar = MutableStateFlow(false)
    val hideStatusBarInPlayer = MutableStateFlow(false)
    val showQueueHistory = MutableStateFlow(false)
    val swipeToPlayNext = MutableStateFlow(false)
    val dontRepeatSuggestions = MutableStateFlow(false)
    val hideRecents = MutableStateFlow(false)
    val hideHomeVideos = MutableStateFlow(false)
    val dismissedHomeVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val dismissedHomeChannels = MutableStateFlow<Set<String>>(emptySet())
    val squareVideoThumbnails = MutableStateFlow(false)
    val reduceDynamicBlur = MutableStateFlow(false)
    val disableBlendEffects = MutableStateFlow(false)
    val liquidGlass = MutableStateFlow(true)
    val glassPerformance = MutableStateFlow(true)
    val progressiveBlur = MutableStateFlow(false)

    val fullBleedArtwork = MutableStateFlow(true)
    val fullBleedDetailArtwork = MutableStateFlow(false)
    val showTotalDuration = MutableStateFlow(true)

    val playerTheme = MutableStateFlow(PlayerTheme.DEFAULT)
    val lastPlayerScreen = MutableStateFlow(LastPlayerScreen.MAIN)
    val audioCacheLimitBytes = MutableStateFlow(UNLIMITED_CACHE_LIMIT_BYTES)
    val detailSongSorts = MutableStateFlow<Map<String, SongSort>>(emptyMap())

    val effectiveAudioQuality: AudioQuality
        get() = ceilingFor(
            wifi = audioQualityWifi.value,
            cellular = audioQualityCellular.value,
            metered = meteredConnection.value,
        )

    fun ceilingFor(
        wifi: AudioQuality,
        cellular: AudioQuality,
        metered: Boolean?,
    ): AudioQuality = if (metered == true) cellular else wifi

    val downloadsAllowedNow: Boolean
        get() = !wifiOnlyDownloads.value || meteredConnection.value != true

    fun init(context: Context, authStore: AuthStore) {
        prefs = context.getSharedPreferences("bitchord_settings", Context.MODE_PRIVATE)
        this.authStore = authStore
        readAll()
        watchConnection(context)
    }

    fun reload() {
        if (!this::prefs.isInitialized) return
        readAll()
    }

    private fun readAll() {
        migrateSingleQuality()
        audioQualityWifi.value = readQuality(KEY_QUALITY_WIFI)
        audioQualityCellular.value = readQuality(KEY_QUALITY_CELLULAR)
        videoQualityWifi.value = readVideoQuality(KEY_VIDEO_QUALITY_WIFI)
        videoQualityCellular.value = readVideoQuality(KEY_VIDEO_QUALITY_CELLULAR)
        migrateDownloadQuality()
        downloadQuality.value = readDownloadQuality()
        wifiOnlyDownloads.value = prefs.getBoolean(KEY_WIFI_ONLY_DOWNLOADS, true)
        exportDownloads.value = prefs.getBoolean(KEY_EXPORT_DOWNLOADS, false)
        syncDownloadedPlaylists.value = prefs.getBoolean(KEY_SYNC_DOWNLOADED_PLAYLISTS, false)
        downloadLikedSongs.value = prefs.getBoolean(KEY_DOWNLOAD_LIKED_SONGS, false)
        sleepTimerFadeOut.value = prefs.getBoolean(KEY_SLEEP_TIMER_FADE_OUT, true)
        skipSilence.value = prefs.getBoolean(KEY_SKIP_SILENCE, false)
        youtubePremiumAudio.value = prefs.getBoolean(KEY_YOUTUBE_PREMIUM_AUDIO, false)
        playbackSpeed.value = prefs.getFloat(KEY_SPEED, 1.0f)
        themeMode.value = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "DARK")
        }.getOrDefault(ThemeMode.DARK)
        amoledTheme.value = if (prefs.contains(KEY_AMOLED_THEME)) {
            prefs.getBoolean(KEY_AMOLED_THEME, false)
        } else if (prefs.contains(KEY_MATERIAL_EXPRESSIVE_LEGACY)) {
            !prefs.getBoolean(KEY_MATERIAL_EXPRESSIVE_LEGACY, Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        } else {
            false
        }
        appFont.value = runCatching {
            AppFont.valueOf(prefs.getString(KEY_APP_FONT, null) ?: AppFont.DEFAULT.name)
        }.getOrDefault(AppFont.DEFAULT)
        autoplay.value = prefs.getBoolean(KEY_AUTOPLAY, true)
        shuffleEnabled.value = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)
        repeatMode.value = prefs.getInt(KEY_REPEAT_MODE, Player.REPEAT_MODE_OFF)
        showNerdStats.value = prefs.getBoolean(KEY_NERD_STATS, false)
        reduceAnimation.value = prefs.getBoolean(KEY_REDUCE_ANIMATION, false)
        onboardingComplete.value = prefs.getBoolean(KEY_ONBOARDING_COMPLETE, false)
        performanceRefreshRate.value = DEFAULT_PERFORMANCE_REFRESH_RATE
        stopOnTaskRemoved.value = prefs.getBoolean(KEY_STOP_ON_TASK_REMOVED, true)
        morpheSpoofEnabled.value = prefs.getBoolean(KEY_MORPHE_SPOOF_ENABLED, true)
        morpheSpoofClient.value = MorpheClientType.fromStorageKey(
            prefs.getString(KEY_MORPHE_SPOOF_CLIENT, null),
        )
        hideVolumeBar.value = prefs.getBoolean(KEY_HIDE_VOLUME_BAR, false)
        hideStatusBarInPlayer.value = prefs.getBoolean(KEY_HIDE_STATUS_BAR_IN_PLAYER, false)
        showQueueHistory.value = prefs.getBoolean(KEY_SHOW_QUEUE_HISTORY, false)
        swipeToPlayNext.value = prefs.getBoolean(KEY_SWIPE_TO_PLAY_NEXT, false)
        dontRepeatSuggestions.value = prefs.getBoolean(KEY_DONT_REPEAT_SUGGESTIONS, false)
        hideRecents.value = prefs.getBoolean(KEY_HIDE_RECENTS, false)
        hideHomeVideos.value = prefs.getBoolean(KEY_HIDE_HOME_VIDEOS, false)
        dismissedHomeVideoIds.value = prefs.getStringSet(KEY_DISMISSED_HOME_VIDEOS, null)?.toSet().orEmpty()
        dismissedHomeChannels.value = prefs.getStringSet(KEY_DISMISSED_HOME_CHANNELS, null)?.toSet().orEmpty()
        squareVideoThumbnails.value = prefs.getBoolean(KEY_SQUARE_VIDEO_THUMBNAILS, false)
        VideoThumbnails.square = squareVideoThumbnails.value
        reduceDynamicBlur.value = prefs.getBoolean(KEY_REDUCE_BLUR, false)
        disableBlendEffects.value = prefs.getBoolean(KEY_DISABLE_BLEND_EFFECTS, false)
        liquidGlass.value = true
        glassPerformance.value = true
        progressiveBlur.value = false
        fullBleedArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_ARTWORK, true)
        fullBleedDetailArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, false)
        showTotalDuration.value = prefs.getBoolean(KEY_SHOW_TOTAL_DURATION, true)
        playerTheme.value = runCatching {
            PlayerTheme.valueOf(prefs.getString(KEY_PLAYER_THEME, null).orEmpty())
        }.getOrElse { PlayerTheme.DEFAULT }
        lastPlayerScreen.value = runCatching {
            LastPlayerScreen.valueOf(
                prefs.getString(KEY_LAST_PLAYER_SCREEN, null) ?: LastPlayerScreen.MAIN.name,
            )
        }.getOrDefault(LastPlayerScreen.MAIN)
        audioCacheLimitBytes.value = UNLIMITED_CACHE_LIMIT_BYTES
        detailSongSorts.value = readDetailSongSorts()
    }

    fun consumeVersionUpdate(currentVersionCode: Int): Boolean {
        val last = prefs.getInt(KEY_LAST_VERSION_CODE, currentVersionCode)
        if (last != currentVersionCode) {
            prefs.edit().putInt(KEY_LAST_VERSION_CODE, currentVersionCode).apply()
        }
        return currentVersionCode > last
    }

    private fun migrateSingleQuality() {
        val legacy = prefs.getString(KEY_QUALITY_LEGACY, null) ?: return
        prefs.edit()
            .putString(KEY_QUALITY_WIFI, legacy)
            .putString(KEY_QUALITY_CELLULAR, legacy)
            .remove(KEY_QUALITY_LEGACY)
            .apply()
    }

    private fun readQuality(key: String): AudioQuality {
        val stored = prefs.getString(key, null) ?: return AudioQuality.HIGH
        val parsed = runCatching { AudioQuality.valueOf(stored) }.getOrDefault(AudioQuality.HIGH)
        return if (parsed == AudioQuality.LOSSLESS) AudioQuality.HIGH else parsed
    }

    private fun readVideoQuality(key: String): VideoQuality {
        val stored = prefs.getString(key, null) ?: return VideoQuality.AUTO
        return runCatching { VideoQuality.valueOf(stored) }.getOrDefault(VideoQuality.AUTO)
    }

    private fun migrateDownloadQuality() {
        if (prefs.contains(KEY_QUALITY_DOWNLOAD)) return
        prefs.edit().putString(KEY_QUALITY_DOWNLOAD, DownloadQuality.HIGH.name).apply()
    }

    private fun readDownloadQuality(): DownloadQuality {
        val stored = prefs.getString(KEY_QUALITY_DOWNLOAD, null) ?: return DownloadQuality.HIGH
        return runCatching { DownloadQuality.valueOf(stored) }.getOrDefault(DownloadQuality.HIGH)
    }

    private fun watchConnection(context: Context) {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val refresh = {
            meteredConnection.value = runCatching {
                if (manager.activeNetwork == null) null else manager.isActiveNetworkMetered
            }.getOrNull()
        }
        refresh()
        runCatching {
            manager.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = refresh()
                    override fun onLost(network: Network) = refresh()
                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities,
                    ) = refresh()
                },
            )
        }
    }

    fun setAutoplay(value: Boolean) {
        autoplay.value = value
        prefs.edit().putBoolean(KEY_AUTOPLAY, value).apply()
    }

    fun setShuffleEnabled(value: Boolean) {
        shuffleEnabled.value = value
        prefs.edit().putBoolean(KEY_SHUFFLE_ENABLED, value).apply()
    }

    fun setRepeatMode(value: Int) {
        repeatMode.value = value
        prefs.edit().putInt(KEY_REPEAT_MODE, value).apply()
    }

    fun setAudioQualityWifi(value: AudioQuality) {
        audioQualityWifi.value = value
        prefs.edit().putString(KEY_QUALITY_WIFI, value.name).apply()
    }

    fun setAudioQualityCellular(value: AudioQuality) {
        audioQualityCellular.value = value
        prefs.edit().putString(KEY_QUALITY_CELLULAR, value.name).apply()
    }

    fun setVideoQualityWifi(value: VideoQuality) {
        videoQualityWifi.value = value
        prefs.edit().putString(KEY_VIDEO_QUALITY_WIFI, value.name).apply()
        com.music.bitchord.ui.player.MusicVideoEngine.onNetworkVideoSettingChanged()
    }

    fun setVideoQualityCellular(value: VideoQuality) {
        videoQualityCellular.value = value
        prefs.edit().putString(KEY_VIDEO_QUALITY_CELLULAR, value.name).apply()
        com.music.bitchord.ui.player.MusicVideoEngine.onNetworkVideoSettingChanged()
    }

    fun setDownloadQuality(value: DownloadQuality) {
        downloadQuality.value = value
        prefs.edit().putString(KEY_QUALITY_DOWNLOAD, value.name).apply()
    }

    fun setWifiOnlyDownloads(value: Boolean) {
        wifiOnlyDownloads.value = value
        prefs.edit().putBoolean(KEY_WIFI_ONLY_DOWNLOADS, value).apply()
    }

    fun setExportDownloads(value: Boolean) {
        exportDownloads.value = value
        prefs.edit().putBoolean(KEY_EXPORT_DOWNLOADS, value).apply()
    }

    fun setSyncDownloadedPlaylists(value: Boolean) {
        syncDownloadedPlaylists.value = value
        prefs.edit().putBoolean(KEY_SYNC_DOWNLOADED_PLAYLISTS, value).apply()
    }

    fun setDownloadLikedSongs(value: Boolean) {
        downloadLikedSongs.value = value
        prefs.edit().putBoolean(KEY_DOWNLOAD_LIKED_SONGS, value).apply()
    }

    fun setSleepTimerFadeOut(value: Boolean) {
        sleepTimerFadeOut.value = value
        prefs.edit().putBoolean(KEY_SLEEP_TIMER_FADE_OUT, value).apply()
    }

    fun setSkipSilence(value: Boolean) {
        skipSilence.value = value
        prefs.edit().putBoolean(KEY_SKIP_SILENCE, value).apply()
    }

    fun setYoutubePremiumAudio(value: Boolean) {
        youtubePremiumAudio.value = value
        prefs.edit().putBoolean(KEY_YOUTUBE_PREMIUM_AUDIO, value).apply()
    }

    fun setPlaybackSpeed(value: Float, persist: Boolean = true) {
        val clamped = value.coerceIn(0.25f, 3.0f)
        playbackSpeed.value = clamped
        if (persist) prefs.edit().putFloat(KEY_SPEED, clamped).apply()
    }

    fun setShowNerdStats(value: Boolean) {
        showNerdStats.value = value
        prefs.edit().putBoolean(KEY_NERD_STATS, value).apply()
    }

    fun setThemeMode(value: ThemeMode) {
        themeMode.value = value
        prefs.edit().putString(KEY_THEME, value.name).apply()
    }

    fun setAmoledTheme(value: Boolean) {
        amoledTheme.value = value
        prefs.edit().putBoolean(KEY_AMOLED_THEME, value).apply()
    }

    fun setAppFont(value: AppFont) {
        appFont.value = value
        prefs.edit().putString(KEY_APP_FONT, value.name).apply()
    }

    fun setReduceAnimation(value: Boolean) {
        reduceAnimation.value = value
        prefs.edit().putBoolean(KEY_REDUCE_ANIMATION, value).apply()
    }

    fun setOnboardingComplete() {
        onboardingComplete.value = true
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETE, true).apply()
    }

    fun setStopOnTaskRemoved(value: Boolean) {
        stopOnTaskRemoved.value = value
        prefs.edit().putBoolean(KEY_STOP_ON_TASK_REMOVED, value).apply()
    }

    fun setMorpheSpoofEnabled(value: Boolean) {
        morpheSpoofEnabled.value = value
        prefs.edit().putBoolean(KEY_MORPHE_SPOOF_ENABLED, value).apply()
        StreamResolver.forgetResolved()
        MorpheStreamResolver.onSessionChanged()
    }

    fun setMorpheSpoofClient(value: MorpheClientType) {
        morpheSpoofClient.value = value
        prefs.edit().putString(KEY_MORPHE_SPOOF_CLIENT, value.name).apply()
        StreamResolver.forgetResolved()
        MorpheStreamResolver.onSessionChanged()
    }

    fun setHideVolumeBar(value: Boolean) {
        hideVolumeBar.value = value
        prefs.edit().putBoolean(KEY_HIDE_VOLUME_BAR, value).apply()
    }

    fun setHideStatusBarInPlayer(value: Boolean) {
        hideStatusBarInPlayer.value = value
        prefs.edit().putBoolean(KEY_HIDE_STATUS_BAR_IN_PLAYER, value).apply()
    }

    fun setShowQueueHistory(value: Boolean) {
        showQueueHistory.value = value
        prefs.edit().putBoolean(KEY_SHOW_QUEUE_HISTORY, value).apply()
    }

    fun setSwipeToPlayNext(value: Boolean) {
        swipeToPlayNext.value = value
        prefs.edit().putBoolean(KEY_SWIPE_TO_PLAY_NEXT, value).apply()
    }

    fun setDontRepeatSuggestions(value: Boolean) {
        dontRepeatSuggestions.value = value
        prefs.edit().putBoolean(KEY_DONT_REPEAT_SUGGESTIONS, value).apply()
    }

    fun setHideRecents(value: Boolean) {
        hideRecents.value = value
        prefs.edit().putBoolean(KEY_HIDE_RECENTS, value).apply()
    }

    fun setHideHomeVideos(value: Boolean) {
        hideHomeVideos.value = value
        prefs.edit().putBoolean(KEY_HIDE_HOME_VIDEOS, value).apply()
    }

    fun setSquareVideoThumbnails(value: Boolean) {
        squareVideoThumbnails.value = value
        VideoThumbnails.square = value
        prefs.edit().putBoolean(KEY_SQUARE_VIDEO_THUMBNAILS, value).apply()
    }

    fun setDisableBlendEffects(value: Boolean) {
        disableBlendEffects.value = value
        prefs.edit().putBoolean(KEY_DISABLE_BLEND_EFFECTS, value).apply()
    }

    fun setReduceDynamicBlur(value: Boolean) {
        reduceDynamicBlur.value = value
        prefs.edit().putBoolean(KEY_REDUCE_BLUR, value).apply()
    }

    fun setPerformanceRefreshRate(value: Int) {
        val normalized = normalizePerformanceRefreshRate(value)
        performanceRefreshRate.value = normalized
        prefs.edit().putInt(KEY_PERFORMANCE_REFRESH_RATE, normalized).apply()
    }

    fun setFullBleedArtwork(value: Boolean) {
        fullBleedArtwork.value = value
        prefs.edit().putBoolean(KEY_FULL_BLEED_ARTWORK, value).apply()
    }

    fun setFullBleedDetailArtwork(value: Boolean) {
        fullBleedDetailArtwork.value = value
        prefs.edit().putBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, value).apply()
    }

    fun setShowTotalDuration(value: Boolean) {
        showTotalDuration.value = value
        prefs.edit().putBoolean(KEY_SHOW_TOTAL_DURATION, value).apply()
    }

    fun setPlayerTheme(value: PlayerTheme) {
        playerTheme.value = value
        prefs.edit().putString(KEY_PLAYER_THEME, value.name).apply()
    }

    fun setLastPlayerScreen(value: LastPlayerScreen) {
        lastPlayerScreen.value = value
        prefs.edit().putString(KEY_LAST_PLAYER_SCREEN, value.name).apply()
    }

    fun dismissHomeVideo(videoId: String) {
        val id = videoId.trim()
        if (id.isBlank()) return
        val next = dismissedHomeVideoIds.value + id
        dismissedHomeVideoIds.value = next
        if (this::prefs.isInitialized) {
            prefs.edit().putStringSet(KEY_DISMISSED_HOME_VIDEOS, next.toHashSet()).apply()
        }
    }

    fun dismissHomeChannel(channelId: String?, channelName: String?) {
        val keys = com.music.bitchord.data.model.HomePersonalization.channelKeys(channelId, channelName)
        if (keys.isEmpty()) return
        val next = dismissedHomeChannels.value + keys
        dismissedHomeChannels.value = next
        if (this::prefs.isInitialized) {
            prefs.edit().putStringSet(KEY_DISMISSED_HOME_CHANNELS, next.toHashSet()).apply()
        }
    }

    fun setDetailSongSort(browseId: String, value: SongSort) {
        detailSongSorts.value = detailSongSorts.value + (browseId to value)
        prefs.edit().putString(
            KEY_DETAIL_SONG_SORTS,
            detailSongSorts.value.entries.joinToString(",") { (id, sort) -> "$id=${sort.name}" },
        ).apply()
    }

    private fun readDetailSongSorts(): Map<String, SongSort> =
        prefs.getString(KEY_DETAIL_SONG_SORTS, null)
            ?.split(",")
            ?.mapNotNull { entry ->
                val id = entry.substringBefore('=', "")
                val sort = SongSort.entries.firstOrNull { it.name == entry.substringAfter('=', "") }
                if (id.isBlank() || sort == null) null else id to sort
            }
            ?.toMap()
            ?: emptyMap()

    fun exportPrefs(): Map<String, Any?> {
        if (!this::prefs.isInitialized) return emptyMap()
        return prefs.all.filterKeys { it !in DEVICE_LOCAL }
    }

    fun importPrefs(values: Map<String, Any?>) {
        if (!this::prefs.isInitialized) return
        val kept = prefs.all.filterKeys { it in DEVICE_LOCAL }
        prefs.edit().apply {
            clear()
            val incoming = values.filterKeys { it !in DEVICE_LOCAL }
            (kept + incoming).forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                    else -> Unit
                }
            }
        }.apply()
        reload()
    }

    private val DEVICE_LOCAL = setOf(
        "downloaded_tracks",
        "downloaded_tracks_metadata",
        "downloaded_collections",
        KEY_LAST_VERSION_CODE,
        KEY_ONBOARDING_COMPLETE,
    )

    const val DEFAULT_CACHE_LIMIT_BYTES = 512L * 1024 * 1024
    const val MAX_CACHE_LIMIT_BYTES = 10L * 1024 * 1024 * 1024
    const val UNLIMITED_CACHE_LIMIT_BYTES = Long.MAX_VALUE

    private const val DEFAULT_PERFORMANCE_REFRESH_RATE = 0

    private fun normalizePerformanceRefreshRate(value: Int): Int =
        if (value <= 0) 0 else value.takeIf { it in 50..240 } ?: DEFAULT_PERFORMANCE_REFRESH_RATE

    private const val KEY_QUALITY_LEGACY = "audio_quality"
    private const val KEY_QUALITY_WIFI = "audio_quality_wifi"
    private const val KEY_QUALITY_CELLULAR = "audio_quality_cellular"
    private const val KEY_VIDEO_QUALITY_WIFI = "video_quality_wifi"
    private const val KEY_VIDEO_QUALITY_CELLULAR = "video_quality_cellular"
    private const val KEY_QUALITY_DOWNLOAD = "audio_quality_download"
    private const val KEY_WIFI_ONLY_DOWNLOADS = "wifi_only_downloads"
    private const val KEY_EXPORT_DOWNLOADS = "export_downloads"
    private const val KEY_SYNC_DOWNLOADED_PLAYLISTS = "sync_downloaded_playlists"
    private const val KEY_DOWNLOAD_LIKED_SONGS = "download_liked_songs"
    private const val KEY_SLEEP_TIMER_FADE_OUT = "sleep_timer_fade_out"
    private const val KEY_SKIP_SILENCE = "skip_silence"
    private const val KEY_YOUTUBE_PREMIUM_AUDIO = "youtube_premium_audio"
    private const val KEY_SPEED = "playback_speed"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_AMOLED_THEME = "amoled_theme"
    private const val KEY_MATERIAL_EXPRESSIVE_LEGACY = "material_expressive"
    private const val KEY_APP_FONT = "app_font"
    private const val KEY_AUTOPLAY = "autoplay"
    private const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
    private const val KEY_REPEAT_MODE = "repeat_mode"
    private const val KEY_NERD_STATS = "show_nerd_stats"
    private const val KEY_REDUCE_ANIMATION = "reduce_animation"
    private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
    private const val KEY_PERFORMANCE_REFRESH_RATE = "performance_refresh_rate"
    private const val KEY_STOP_ON_TASK_REMOVED = "stop_on_task_removed"
    private const val KEY_MORPHE_SPOOF_ENABLED = "morphe_spoof_enabled"
    private const val KEY_MORPHE_SPOOF_CLIENT = "morphe_spoof_client"
    private const val KEY_HIDE_VOLUME_BAR = "hide_volume_bar"
    private const val KEY_HIDE_STATUS_BAR_IN_PLAYER = "hide_status_bar_in_player"
    private const val KEY_SHOW_QUEUE_HISTORY = "show_queue_history"
    private const val KEY_SWIPE_TO_PLAY_NEXT = "swipe_to_play_next"
    private const val KEY_DONT_REPEAT_SUGGESTIONS = "dont_repeat_suggestions"
    private const val KEY_HIDE_RECENTS = "hide_recents"
    private const val KEY_HIDE_HOME_VIDEOS = "hide_home_videos"
    private const val KEY_DISMISSED_HOME_VIDEOS = "dismissed_home_videos"
    private const val KEY_DISMISSED_HOME_CHANNELS = "dismissed_home_channels"
    private const val KEY_SQUARE_VIDEO_THUMBNAILS = "square_video_thumbnails"
    private const val KEY_REDUCE_BLUR = "reduce_dynamic_blur"
    private const val KEY_DISABLE_BLEND_EFFECTS = "disable_blend_effects"
    private const val KEY_FULL_BLEED_ARTWORK = "full_bleed_artwork"
    private const val KEY_FULL_BLEED_DETAIL_ARTWORK = "full_bleed_detail_artwork"
    private const val KEY_SHOW_TOTAL_DURATION = "show_total_duration"
    private const val KEY_PLAYER_THEME = "player_theme"
    private const val KEY_LAST_PLAYER_SCREEN = "last_player_screen"
    private const val KEY_DETAIL_SONG_SORTS = "detail_song_sorts"
    private const val KEY_LAST_VERSION_CODE = "last_version_code"
}
