package com.music.bitchord.data.innertube

import com.music.bitchord.data.MonotonicClock
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities

import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.models.YouTubeLocale
import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** YouTube stream extraction through InnerTubeX's live-benchmarked client catalog and cipher tiers. */
object InnerTubeXResolver {

    private const val TAG = "BitChord"

    /** A stream InnerTubeX found, and the identity its media fetch has to wear. */
    class Extracted(
        val videoId: String,
        val url: String,
        val kbps: Int,
        val mimeType: String,
        val loudnessDb: Double?,
        val clientName: String,
        /** InnerTubeX's catalog id for the exact client variant; what exclusions key on. */
        val profileId: String,
        val headers: Map<String, String>,
    )

    /**
     * Where the remote player config is remembered between runs — the phone's
     * SharedPreferences, a properties file on the desktop.
     */
    interface ConfigStore {
        fun getString(key: String): String?
        fun getLong(key: String): Long?
        fun putString(key: String, value: String)
        fun putLong(key: String, value: Long)
    }

    /** Whether InnerTubeX's DEBUG lines reach the track log — the phone's debug builds. */
    @Volatile
    var debugLogging: Boolean = false

    private var prefs: ConfigStore? = null
    private var poTokens: TokenProvider? = null
    private var playerDir: File? = null
    private var warmup: Job? = null

    /**
     * @param filesDir where the preprocessed EJS players are kept.
     * @param poTokenProvider the platform's BotGuard minter — the phone's
     *   WebView one. Null where there is none, which leaves the clients that
     *   need a PoToken out of the catalog.
     */
    fun init(filesDir: File, store: ConfigStore, poTokenProvider: TokenProvider?) {
        prefs = store
        poTokens = poTokenProvider
        playerDir = File(filesDir, "innertubex_players").apply { mkdirs() }
        scope.launch {
            cipherService.setPreprocessedPlayerCache(::readPlayer, ::writePlayer)
            warm(WARM_DELAY_MS)
        }
    }

    /**
     * Pays the cold costs before a track needs them: the player config, the EJS
     * solver (8.7s in QuickJS when zemer-cipher lacks the player's hash), and the
     * BotGuard WebView behind WEB_REMIX's PoToken. Measured cold, those put an
     * age-restricted track 15-20s from first audio when paid on the play path.
     */
    private fun warm(delayMs: Long) {
        warmup?.cancel()
        warmup = scope.launch {
            delay(delayMs)
            val start = MonotonicClock.nowMs()
            runCatching {
                innerTube.cookie = Innertube.cookie
                innerTube.visitorData = Innertube.ensureVisitorData()
                innerTube.locale = YouTubeLocale(gl = Innertube.currentRegion, hl = ORIGINAL_AUDIO_HL)
                extractor.prewarm()
            }.onFailure { if (it is CancellationException) throw it }
                .onFailure { TrackLog.w(TAG, "InnerTubeX warm-up failed: ${it.message}") }
                .onSuccess { TrackLog.d(TAG, "InnerTubeX warmed in ${MonotonicClock.nowMs() - start}ms") }
        }
    }

    /**
     * EJS preprocessed players, kept across processes. Solving a player from
     * scratch is the 8.7s step; a preprocessed one is reused per player version,
     * so only the first launch after YouTube rotates its player pays it.
     */
    private fun readPlayer(key: String): String? =
        playerDir?.let { File(it, key) }?.takeIf { it.isFile }?.readText()

    private fun writePlayer(key: String, value: String?) {
        val dir = playerDir ?: return
        val file = File(dir, key)
        if (value == null) {
            file.delete()
            return
        }
        val tmp = File(dir, "$key.tmp")
        tmp.writeText(value)
        tmp.renameTo(file)
        // Players rotate every few days; only the newest are worth their megabytes.
        dir.listFiles()?.filter { !it.name.endsWith(".tmp") }?.sortedByDescending { it.lastModified() }
            ?.drop(KEPT_PLAYERS)?.forEach { it.delete() }
    }

    /** The installed PoToken provider, or one that can mint nothing when there is not one. */
    private val tokenProvider = object : TokenProvider {
        override val capabilities: TokenProviderCapabilities
            get() = poTokens?.capabilities ?: TokenProviderCapabilities(providers = emptySet(), usesWebView = false)

        override suspend fun getPoToken(videoId: String, visitorData: String, cookie: String?): PoTokenResult? =
            poTokens?.getPoToken(videoId, visitorData, cookie)

        override suspend fun close() {
            poTokens?.close()
        }
    }

    private val http = HttpClient(OkHttp) {
        engine { preconfigured = Http.client }
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 20_000
        }
        expectSuccess = false
    }

    private val logger = InnerTubeLogger { event ->
        if (event.level == InnerTubeLogLevel.DEBUG && !debugLogging) return@InnerTubeLogger
        val details = if (event.details.isEmpty()) "" else event.details.entries.joinToString(prefix = " [", postfix = "]") { "${it.key}=${it.value}" }
        val line = "ITX ${event.tag}: ${event.message}$details"
        if (event.level == InnerTubeLogLevel.INFO || event.level == InnerTubeLogLevel.DEBUG) TrackLog.d(TAG, line) else TrackLog.w(TAG, line)
    }

    private val repository = object : PlayerConfigRepository {
        override val enabled: Boolean get() = prefs != null
        override val sourceUrl: String = PLAYER_CONFIG_URL
        override val defaultSourceUrl: String = PLAYER_CONFIG_URL
        override var cachedJson: String
            get() = prefs?.getString("json").orEmpty()
            set(value) { prefs?.putString("json", value) }
        override var cachedAtMs: Long
            get() = prefs?.getLong("cached_at_ms") ?: 0L
            set(value) { prefs?.putLong("cached_at_ms", value) }
        override var cachedSourceUrl: String
            get() = prefs?.getString("source_url").orEmpty()
            set(value) { prefs?.putString("source_url", value) }
        override var cachedEtag: String
            get() = prefs?.getString("etag").orEmpty()
            set(value) { prefs?.putString("etag", value) }
    }

    private val innerTube = InnerTube(http, logger = logger)
    private val remoteStore = RemotePlayerConfigStore(http, repository, logger)
    private val cipherService = YouTubeCipherService(http, remoteStore, logger)
    private val extractor = InnerTubeExtractor(
        configParser = YtConfigParserImpl(http, innerTube, remoteStore, logger),
        cipherService = cipherService,
        innerTube = innerTube,
        tokenProvider = tokenProvider,
        logger = logger,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** What each minted URL was, so its fetch can be dressed and its refusal attributed. */
    private val minted = ConcurrentHashMap<String, Extracted>()

    /** Clients refused a track mid-playback, by videoId, and until when. */
    private val excluded = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    /** Paired audio returned during a recent [extractVideo] call so audio+video resolves share one lookup. */
    private val pairedAudioCache = ConcurrentHashMap<String, Pair<Extracted, Long>>()

    /** In-flight video resolves so prewarm, Shorts preload, and active play share one request. */
    private val inFlightVideo = ConcurrentHashMap<String, Deferred<VideoStream?>>()

    /** When InnerTubeX catalog stalls/fails on this network, skip directly to Morphe for 5 minutes. */
    @Volatile
    private var preferMorpheUntilMs: Long = 0L

    private fun shouldTryMorpheFirst(): Boolean = MonotonicClock.nowMs() < preferMorpheUntilMs

    /** Profiles backed directly by Morphe no-JS /player responses; safe to start without pre-play tail probes. */
    fun isFastDirectProfile(profileId: String): Boolean = profileId.startsWith("MORPHE:")

    /**
     * InnerTubeX picks one format per ask and has no bitrate ceiling of its own:
     * [maxKbps] only chooses between its smallest and best rungs, and
     * [requireM4a] asks for its best AAC-in-MP4.
     *
     * [uploaded] says [videoId] is one of the signed-in user's own uploads. That
     * changes which clients InnerTubeX will use — authenticated ones only, login
     * cookies first, no embedded fallback — see [UploadedTracks].
     *
     * [premium] says the signed-in account has YouTube Premium. For an Opus ask
     * it sends InnerTubeX down the route age-restricted tracks already take:
     * the signed-in clients first, instead of the anonymous direct ask that
     * answers everything else. Only a signed-in client is offered Premium's
     * ~256kbps Opus (itag 774); the anonymous one tops out at itag 251. The
     * ask is then [AudioQuality.HIGH] — highest bitrate wins — since AUTO's
     * scoring would happily settle for 251. Signed out, InnerTubeX ignores it.
     *
     * @return a stream for [videoId], or null when every client InnerTubeX would
     *   try is refused or [skipClients] has ruled it out.
     * @throws com.metrolist.innertubex.extraction.StreamResolveException with a
     *   reason when InnerTubeX exhausted its catalog.
     */
    suspend fun extract(
        videoId: String,
        maxKbps: Int,
        skipClients: Set<String> = emptySet(),
        requireM4a: Boolean = false,
        uploaded: Boolean = false,
        premium: Boolean = false,
    ): Extracted? {
        innerTube.cookie = Innertube.cookie
        innerTube.visitorData = Innertube.ensureVisitorData()
        innerTube.locale = YouTubeLocale(gl = Innertube.currentRegion, hl = ORIGINAL_AUDIO_HL)
        // Premium's rung is ~256kbps; a ceiling under that couldn't keep it.
        val premiumOpus = premium && !requireM4a && maxKbps >= PREMIUM_OPUS_KBPS
        val canShareVideoResolve = !requireM4a && !premiumOpus && maxKbps > LOW_KBPS && !uploaded && skipClients.isEmpty()
        if (canShareVideoResolve) {
            pairedAudioCache.remove(videoId)?.let { (cached, at) ->
                if (MonotonicClock.nowMs() - at <= 30_000L && cached.profileId !in excludedFor(videoId)) {
                    minted[cached.url] = cached
                    return cached
                }
            }
            // If extractVideo is already running for this videoId (e.g. Watch prewarm), await it once to reuse its paired audio.
            inFlightVideo.entries.firstOrNull { it.key.startsWith("$videoId:") }?.value?.let { pendingVideo ->
                runCatching { pendingVideo.await() }
                pairedAudioCache.remove(videoId)?.let { (cached, at) ->
                    if (MonotonicClock.nowMs() - at <= 30_000L && cached.profileId !in excludedFor(videoId)) {
                        minted[cached.url] = cached
                        return cached
                    }
                }
            }
        }
        val preferredTrackId = preferredAudioTracks[videoId]
        val excludedSet = excludedFor(videoId) + skipClients
        if (!uploaded && !premiumOpus && (shouldTryMorpheFirst() || preferredTrackId != null)) {
            morpheFallbackAudio(videoId, maxKbps, requireM4a, excludedSet)?.let { return it }
        }
        val stream = try {
            extractor.extract(
                videoId = videoId,
                hints = ContentHints(isUploaded = true.takeIf { uploaded })
                    .withPremium(premiumOpus)
                    .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true),
                excludedClients = excludedSet,
                audioQuality = when {
                    requireM4a -> AudioQuality.MP4
                    maxKbps <= LOW_KBPS -> AudioQuality.LOW
                    premiumOpus -> AudioQuality.HIGH
                    else -> AudioQuality.AUTO
                },
                clientPlaybackNonce = generateClientPlaybackNonce(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackLog.w(TAG, "ITX extract audio exception for $videoId, trying Morphe clients: ${e.message}", about = videoId)
            null
        }
        if (stream == null) {
            return morpheFallbackAudio(
                videoId = videoId,
                maxKbps = maxKbps,
                requireM4a = requireM4a,
                skipProfiles = excludedSet,
            )?.also {
                preferMorpheUntilMs = MonotonicClock.nowMs() + MORPHE_FAST_PATH_MS
            }
        }
        _lastBotBlocked.value = false
        check(stream.sabrBootstrap == null) { "SABR is not supported by this playback engine" }
        val mime = stream.mimeType.orEmpty()
        val extracted = Extracted(
            videoId = videoId,
            url = stream.audioUrl,
            kbps = (stream.bitrate ?: 0) / 1000,
            mimeType = if (stream.codecs.isNullOrBlank()) mime else "$mime; codecs=\"${stream.codecs}\"",
            loudnessDb = stream.loudnessDb,
            clientName = stream.clientName,
            profileId = stream.profileId,
            headers = stream.headers,
        )
        if (minted.size >= MAX_REMEMBERED) minted.clear()
        minted[extracted.url] = extracted
        return extracted
    }

    /** A music video's picture: a video-only stream, and the identity its fetch has to wear. */
    class VideoStream(
        val videoId: String,
        val url: String,
        val width: Int,
        val height: Int,
        val mimeType: String,
        val headers: Map<String, String>,
        /** Every height this video is offered at, largest first — what a quality picker lists. */
        val heights: List<Int>,
        /** InnerTubeX's catalog id for the client that minted [url]; what a refusal skips. */
        val profileId: String,
        /** Paired audio stream URL when available (used by the standalone Shorts player). */
        val audioUrl: String? = null,
    ) {
        val aspect: Float get() = if (height > 0) width.toFloat() / height else 0f
    }

    /**
     * The picture for [videoId], at most [maxHeight] tall, for the player to
     * show over its own audio — as the web player's videoDeck does. The audio
     * this resolves alongside is ignored: the main player already has its own.
     *
     * [ageRestricted] matters more for video than for audio: asked for video,
     * InnerTubeX ranks the TV, VR and iOS clients first and WEB_REMIX last, and
     * several of those front-runners can't serve an age-gated video at all, so
     * the request budget goes on `LOGIN_REQUIRED`s. Saying so drops them, puts
     * the signed-in clients first and retries a refused one with a fresh PoToken.
     *
     * @param skipClients profiles refused for this picture already.
     * @return null when InnerTubeX found no video-only stream, which for a
     *   catalogue track (a still image as its "video") is the normal answer.
     * @throws com.metrolist.innertubex.extraction.StreamResolveException with
     *   [AGE_RESTRICTED][com.metrolist.innertubex.extraction.StreamResolveException.Reason.AGE_RESTRICTED]
     *   when every client asked was turned away by the age gate.
     */
    /**
     * Synchronously registers the in-flight video resolve so [extract] from [PlaybackService]
     * awaits it and shares the same client session / paired audio without racing.
     */
    fun prewarmVideo(videoId: String, maxHeight: Int) {
        startInFlightVideo(videoId, maxHeight)
    }

    private fun startInFlightVideo(videoId: String, maxHeight: Int): Deferred<VideoStream?> {
        val key = "$videoId:$maxHeight"
        inFlightVideo[key]?.let { return it }
        val job = scope.async(TrackLog.about(videoId), start = CoroutineStart.LAZY) {
            extractVideoUncached(videoId, maxHeight, emptySet(), false)
        }
        val existing = inFlightVideo.putIfAbsent(key, job)
        if (existing != null) {
            job.cancel()
            return existing
        }
        job.invokeOnCompletion { inFlightVideo.remove(key, job) }
        job.start()
        return job
    }

    suspend fun extractVideo(
        videoId: String,
        maxHeight: Int,
        skipClients: Set<String> = emptySet(),
        ageRestricted: Boolean = false,
    ): VideoStream? {
        if (skipClients.isNotEmpty() || ageRestricted) {
            return extractVideoUncached(videoId, maxHeight, skipClients, ageRestricted)
        }
        return startInFlightVideo(videoId, maxHeight).await()
    }

    private suspend fun extractVideoUncached(
        videoId: String,
        maxHeight: Int,
        skipClients: Set<String>,
        ageRestricted: Boolean,
    ): VideoStream? {
        innerTube.cookie = Innertube.cookie
        innerTube.visitorData = Innertube.ensureVisitorData()
        innerTube.locale = YouTubeLocale(gl = Innertube.currentRegion, hl = ORIGINAL_AUDIO_HL)
        val excludedSet = (excludedFor(videoId) + skipClients).toMutableSet()
        // Mirror Morphe YouTube defaults: prefer InnerTubeX's TV clients + PoToken/cipher first so
        // video & audio stay on the same reliable client; use VISIONOS/VR fallback only when needed
        // or when a custom multi-track audio language was explicitly picked.
        val triedMorpheFirst = !ageRestricted && (shouldTryMorpheFirst() || preferredAudioTracks.containsKey(videoId))
        if (triedMorpheFirst) {
            morpheFallbackVideo(videoId, maxHeight, excludedSet)?.let { return it }
        }
        var extractError: Exception? = null
        for (attempt in 0 until VIDEO_PROBE_ATTEMPTS) {
            extractError = null
            val stream = try {
                extractor.extract(
                    videoId = videoId,
                    hints = ContentHints(
                        isAgeRestricted = true.takeIf { ageRestricted },
                        wantVideo = true,
                        maxVideoHeight = maxHeight,
                    ).withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true),
                    excludedClients = excludedSet,
                    audioQuality = AudioQuality.AUTO,
                    clientPlaybackNonce = generateClientPlaybackNonce(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                extractError = e
                null
            } ?: break
            // A live broadcast's video-only URL is a window that ends in seconds,
            // like its audio one; no picture beats a frozen one.
            val url = stream.videoUrl?.takeUnless(StreamResolver::isLiveUrl) ?: run {
                excludedSet += stream.profileId
                continue
            }
            if (!StreamResolver.probeVideoStream(url, stream.headers)) {
                TrackLog.w(TAG, "video: ${stream.profileId} failed >1MiB range probe; skipping", about = videoId)
                excludedSet += stream.profileId
                continue
            }
            _lastBotBlocked.value = false
            val pairedAudio = stream.audioUrl.takeUnless { it.isBlank() || StreamResolver.isLiveUrl(it) }
            if (pairedAudio != null && StreamResolver.probeAudioStream(pairedAudio, stream.headers)) {
                val extractedAudio = Extracted(
                    videoId = videoId,
                    url = pairedAudio,
                    kbps = (stream.bitrate ?: 0) / 1000,
                    mimeType = stream.mimeType.orEmpty().let { m ->
                        if (stream.codecs.isNullOrBlank()) m else "$m; codecs=\"${stream.codecs}\""
                    },
                    loudnessDb = stream.loudnessDb,
                    clientName = stream.clientName,
                    profileId = stream.profileId,
                    headers = stream.headers,
                )
                pairedAudioCache[videoId] = extractedAudio to MonotonicClock.nowMs()
                if (minted.size >= MAX_REMEMBERED) minted.clear()
                minted[pairedAudio] = extractedAudio
            }
            val width = stream.videoWidth ?: 0
            val height = stream.videoHeight ?: 0
            val mime = stream.videoMimeType.orEmpty()
            TrackLog.d(
                TAG,
                "video: ${width}x$height $mime ${stream.videoCodecs.orEmpty()} via ${stream.profileId}" +
                    if (ageRestricted) " (age-restricted)" else "",
                about = videoId,
            )
            return VideoStream(
                videoId = videoId,
                url = url,
                width = width,
                height = height,
                mimeType = mime,
                headers = stream.headers,
                heights = (stream.availableVideoHeights.orEmpty() + height)
                    .filter { it > 0 }
                    .distinct()
                    .sortedDescending(),
                profileId = stream.profileId,
                audioUrl = pairedAudio,
            )
        }
        if (!triedMorpheFirst) {
            morpheFallbackVideo(
                videoId = videoId,
                maxHeight = maxHeight,
                skipProfiles = excludedSet,
            )?.let {
                preferMorpheUntilMs = MonotonicClock.nowMs() + MORPHE_FAST_PATH_MS
                return it
            }
        }
        if (extractError != null) throw extractError
        return null
    }

    /**
     * A picture's URL was refused mid-playback: the same signal [onRefused]
     * acts on for audio, minus the exclusion — the picture keeps its own, so a
     * video-only refusal doesn't bench a client the audio is fine on.
     */
    fun onVideoRefused() {
        scope.launch { runCatching { cipherService.refreshAfterStreamRejection() } }
    }

    private val _lastBotBlocked = MutableStateFlow(false)
    val lastBotBlocked: StateFlow<Boolean> = _lastBotBlocked.asStateFlow()

    private val preferredAudioTracks = ConcurrentHashMap<String, String>()

    fun preferredAudioTrack(videoId: String): String? = preferredAudioTracks[videoId]

    fun setPreferredAudioTrack(videoId: String, trackId: String?) {
        if (trackId.isNullOrBlank()) {
            preferredAudioTracks.remove(videoId)
        } else {
            preferredAudioTracks[videoId] = trackId
        }
        pairedAudioCache.remove(videoId)
        minted.entries.removeAll { it.value.videoId == videoId }
    }

    suspend fun fetchAudioTrackOptions(videoId: String): List<com.music.bitchord.data.model.AudioTrackOption> =
        Innertube.fetchMorpheAudioTrackOptions(videoId)

    private fun selectPreferredAudio(
        audioFormats: List<Innertube.MorpheFormat>,
        preferredTrackId: String? = null,
    ): List<Innertube.MorpheFormat> {
        if (audioFormats.size <= 1) return audioFormats
        if (!preferredTrackId.isNullOrBlank()) {
            audioFormats.filter { it.audioTrackId == preferredTrackId }.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return audioFormats.filter { it.isOriginalAudio }.takeIf { it.isNotEmpty() }
            ?: audioFormats.filterNot { it.isDubbedAudio }.takeIf { it.isNotEmpty() }
            ?: audioFormats.filter { it.audioIsDefault }.takeIf { it.isNotEmpty() }
            ?: audioFormats
    }

    private suspend fun morpheFallbackAudio(
        videoId: String,
        maxKbps: Int,
        requireM4a: Boolean,
        skipProfiles: Set<String>,
    ): Extracted? {
        val preferredTrackId = preferredAudioTracks[videoId]
        val result = Innertube.fetchMorphePlayerFormats(
            videoId = videoId,
            skipProfiles = skipProfiles,
            requireMultiTrack = !preferredTrackId.isNullOrBlank(),
        )
        if (result.formats.isEmpty()) {
            if (result.botCheckBlocked) _lastBotBlocked.value = true
            return null
        }
        _lastBotBlocked.value = false
        val audioFormats = selectPreferredAudio(
            result.formats
                .filter { it.isAudio && !StreamResolver.isLiveUrl(it.url) }
                .filter { if (requireM4a) it.mimeType.contains("mp4", ignoreCase = true) else true },
            preferredTrackId = preferredTrackId,
        )
        val maxBps = if (maxKbps == Int.MAX_VALUE) Int.MAX_VALUE else maxKbps * 1000
        val picked = audioFormats
            .filter { it.bitrate <= maxBps }
            .maxByOrNull { it.bitrate }
            ?: audioFormats.minByOrNull { it.bitrate }
            ?: return null
        val extracted = Extracted(
            videoId = videoId,
            url = picked.url,
            kbps = picked.bitrate / 1000,
            mimeType = picked.mimeType,
            loudnessDb = picked.loudnessDb,
            clientName = result.clientName,
            profileId = result.profileId,
            headers = mapOf("User-Agent" to result.userAgent),
        )
        if (minted.size >= MAX_REMEMBERED) minted.clear()
        minted[extracted.url] = extracted
        TrackLog.d(TAG, "resolved $videoId audio via ${result.profileId} @ ${extracted.kbps}kbps", about = videoId)
        return extracted
    }

    private suspend fun morpheFallbackVideo(
        videoId: String,
        maxHeight: Int,
        skipProfiles: MutableSet<String>,
    ): VideoStream? {
        val preferredTrackId = preferredAudioTracks[videoId]
        repeat(MORPHE_VIDEO_PROBE_ATTEMPTS) {
            val result = Innertube.fetchMorphePlayerFormats(
                videoId = videoId,
                skipProfiles = skipProfiles,
                requireMultiTrack = !preferredTrackId.isNullOrBlank(),
            )
            if (result.formats.isEmpty()) {
                if (result.botCheckBlocked) _lastBotBlocked.value = true
                return null
            }
            _lastBotBlocked.value = false
            val videoFormats = result.formats
                .filter { it.isVideo && it.height > 0 && !StreamResolver.isLiveUrl(it.url) }
            if (videoFormats.isEmpty()) {
                skipProfiles += result.profileId
                return@repeat
            }
            val pickedVideo = videoFormats
                .filter { it.height <= maxHeight }
                .maxWithOrNull(compareBy<Innertube.MorpheFormat> { it.height }.thenBy { it.bitrate })
                ?: videoFormats.minByOrNull { it.height }
                ?: run {
                    skipProfiles += result.profileId
                    return@repeat
                }
            val headers = mapOf("User-Agent" to result.userAgent)
            // Reject clients that 403 past the opening megabyte before handing them to ExoPlayer,
            // otherwise video starts normally and dies as soon as the user seeks forward or backward.
            if (!StreamResolver.probeVideoStream(pickedVideo.url, headers)) {
                TrackLog.w(TAG, "video: ${result.profileId} failed >1MiB range probe; skipping", about = videoId)
                skipProfiles += result.profileId
                return@repeat
            }
            val pickedAudio = selectPreferredAudio(
                result.formats.filter { it.isAudio && !StreamResolver.isLiveUrl(it.url) },
                preferredTrackId = preferredTrackId,
            ).maxByOrNull { it.bitrate }
            if (pickedAudio != null && StreamResolver.probeAudioStream(pickedAudio.url, headers)) {
                val extractedAudio = Extracted(
                    videoId = videoId,
                    url = pickedAudio.url,
                    kbps = pickedAudio.bitrate / 1000,
                    mimeType = pickedAudio.mimeType,
                    loudnessDb = pickedAudio.loudnessDb,
                    clientName = result.clientName,
                    profileId = result.profileId,
                    headers = headers,
                )
                pairedAudioCache[videoId] = extractedAudio to MonotonicClock.nowMs()
                if (minted.size >= MAX_REMEMBERED) minted.clear()
                minted[pickedAudio.url] = extractedAudio
            }
            TrackLog.d(
                TAG,
                "video: ${pickedVideo.width}x${pickedVideo.height} ${pickedVideo.mimeType} via ${result.profileId}",
                about = videoId,
            )
            return VideoStream(
                videoId = videoId,
                url = pickedVideo.url,
                width = pickedVideo.width,
                height = pickedVideo.height,
                mimeType = pickedVideo.mimeType,
                headers = headers,
                heights = videoFormats.map { it.height }.filter { it > 0 }.distinct().sortedDescending(),
                profileId = result.profileId,
                audioUrl = pickedAudio?.url,
            )
        }
        return null
    }

    private val _sessionGeneration = MutableStateFlow(0)

    /**
     * Bumped on every sign-in and sign-out, so what's remembered against the
     * old session elsewhere (the picture's "no video here" verdicts) can tell
     * it is stale.
     */
    val sessionGeneration: StateFlow<Int> = _sessionGeneration.asStateFlow()

    /** Headers the media fetch for [url] must carry, when InnerTubeX minted it. */
    fun headersFor(url: String): Map<String, String>? = minted[url]?.headers

    /**
     * Records that googlevideo refused [url] mid-playback.
     *
     * @return the videoId it was minted for, or null when InnerTubeX did not mint it.
     */
    fun onRefused(url: String): String? {
        val refused = minted.remove(url) ?: return null
        exclude(refused.videoId, refused.profileId)
        // A refused ciphered URL is the signal the remote cipher config may be stale; it has its own cooldown.
        scope.launch { runCatching { cipherService.refreshAfterStreamRejection() } }
        return refused.videoId
    }

    fun exclude(videoId: String, profileId: String) {
        TrackLog.w(TAG, "InnerTubeX: $profileId refused $videoId; skipping it for this track", about = videoId)
        excluded.getOrPut(videoId) { ConcurrentHashMap() }[profileId] = MonotonicClock.nowMs() + EXCLUDE_MS
    }

    fun onSessionChanged() {
        excluded.clear()
        minted.clear()
        pairedAudioCache.clear()
        preferMorpheUntilMs = 0L
        _lastBotBlocked.value = false
        // A new cookie or visitor means a new player config and PoToken binding.
        if (prefs != null) warm(0)
        _sessionGeneration.update { it + 1 }
    }

    private fun excludedFor(videoId: String): Set<String> {
        val entries = excluded[videoId] ?: return emptySet()
        val now = MonotonicClock.nowMs()
        entries.entries.removeAll { it.value <= now }
        return entries.keys.toSet()
    }

    private const val PLAYER_CONFIG_URL =
        "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
    private const val LOW_KBPS = 64
    private const val MORPHE_FAST_PATH_MS = 5 * 60 * 1000L
    private const val MORPHE_VIDEO_PROBE_ATTEMPTS = 5
    private const val VIDEO_PROBE_ATTEMPTS = 4
    private const val ORIGINAL_AUDIO_HL = "nb"
    /** Itag 774, Premium's Opus rung. */
    private const val PREMIUM_OPUS_KBPS = 256
    private const val EXCLUDE_MS = 10 * 60 * 1000L
    private const val MAX_REMEMBERED = 64
    /** Off the cold-start path; the first tap on a track is rarely sooner. */
    private const val WARM_DELAY_MS = 2_000L
    private const val KEPT_PLAYERS = 3
}
