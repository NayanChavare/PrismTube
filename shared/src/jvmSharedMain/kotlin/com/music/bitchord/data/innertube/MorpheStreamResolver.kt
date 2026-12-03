package com.music.bitchord.data.innertube

import com.music.bitchord.data.MonotonicClock
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.innertube.potoken.PoTokenGenerator
import com.music.bitchord.data.model.AudioTrackOption
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Morphe spoofing stream resolver replacing InnerTubeX & NewPipeExtractor.
 *
 * Uses [MorpheClientType] (`TV_SABR` default, configurable via Settings > Miscellaneous)
 * with per-client visitor ID persistence, automatic `pcm2=yes` attestation visitor rotation,
 * [MorpheJavaScript] `n`/`sig` solver, BotGuard PoToken minting, and [SabrProtocol] UMP streams.
 */
object MorpheStreamResolver {

    private const val TAG = "MorpheSpoof"
    private const val YOUTUBE_API = "https://youtubei.googleapis.com/youtubei/v1"
    private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
    private const val VISITOR_TTL_MS = 30L * 24 * 60 * 60 * 1000
    private const val EXCLUDE_MS = 10 * 60 * 1000L
    private const val MAX_REMEMBERED = 64

    class Extracted(
        val videoId: String,
        val url: String,
        val kbps: Int,
        val mimeType: String,
        val loudnessDb: Double?,
        val clientName: String,
        val profileId: String,
        val headers: Map<String, String>,
    )

    class VideoStream(
        val videoId: String,
        val url: String,
        val width: Int,
        val height: Int,
        val mimeType: String,
        val headers: Map<String, String> = emptyMap(),
        val heights: List<Int> = emptyList(),
        val profileId: String? = null,
        val audioUrl: String? = null,
        val isLive: Boolean = false,
    ) {
        val aspect: Float
            get() = if (isLive && width <= 0) 16f / 9f else if (width > 0 && height > 0) width.toFloat() / height else 0f
    }

    interface ConfigStore {
        fun getString(key: String): String?
        fun putString(key: String, value: String)
    }

    data class MorpheFormat(
        val itag: Int,
        val url: String,
        val mimeType: String,
        val bitrate: Int,
        val width: Int,
        val height: Int,
        val contentLength: Long,
        val approxDurationMs: Long,
        val lastModified: Long,
        val initStart: Long,
        val initEnd: Long,
        val indexStart: Long,
        val indexEnd: Long,
        val loudnessDb: Double?,
        val audioTrackId: String?,
        val audioTrackName: String?,
        val audioIsDefault: Boolean,
        val xtags: String?,
    ) {
        val isAudio: Boolean get() = mimeType.startsWith("audio/", ignoreCase = true)
        val isVideo: Boolean get() = mimeType.startsWith("video/", ignoreCase = true)
        /** Effective video quality rung (short side so vertical 1080x1920 Shorts match 1080p). */
        val qualityHeight: Int get() = if (width > 0 && height > 0) minOf(width, height) else height
        val isOriginalAudio: Boolean
            get() = audioTrackId?.endsWith(".4") == true ||
                audioTrackName?.contains("original", ignoreCase = true) == true ||
                xtags?.contains("acont=original", ignoreCase = true) == true
        val isDubbedAudio: Boolean
            get() = xtags?.contains("acont=dubbed", ignoreCase = true) == true ||
                xtags?.contains("acont=dubbed-auto", ignoreCase = true) == true

        /** Prefer hardware-friendly codecs (H.264 / VP9) before heavy software-decoded AV1. */
        fun codecPriority(targetHeight: Int): Int {
            val m = mimeType.lowercase(Locale.ROOT)
            return if (targetHeight <= 1080) {
                when {
                    "avc1" in m || "h264" in m -> 3
                    "vp9" in m || "vp09" in m -> 2
                    "av01" in m -> 1
                    else -> 0
                }
            } else {
                when {
                    "vp9" in m || "vp09" in m -> 3
                    "avc1" in m || "h264" in m -> 2
                    "av01" in m -> 1
                    else -> 0
                }
            }
        }
    }

    data class ClientFetchResult(
        val clientType: MorpheClientType,
        val visitorData: String?,
        val serverAbrStreamingUrl: String?,
        val ustreamerConfig: ByteArray?,
        val poTokenBytes: ByteArray?,
        val hlsManifestUrl: String?,
        val formats: List<MorpheFormat>,
        val isLive: Boolean = false,
        val permanentError: String? = null,
        val botBlocked: Boolean = false,
    )

    @Volatile
    var preferredClient: () -> MorpheClientType = { MorpheClientType.TV_SABR }

    @Volatile
    var spoofingEnabled: () -> Boolean = { true }

    @Volatile
    var allowDirectDownloadFallback: Boolean = true

    private var store: ConfigStore? = null
    private var poTokenGenerator: PoTokenGenerator? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val visitorCache = ConcurrentHashMap<MorpheClientType, Pair<String, Long>>()
    private val minted = ConcurrentHashMap<String, Extracted>()
    private val excluded = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()
    private val pairedAudioCache = ConcurrentHashMap<String, Pair<Extracted, Long>>()
    private val inFlightVideo = ConcurrentHashMap<String, Deferred<VideoStream?>>()
    private val audioTracksCache = ConcurrentHashMap<String, List<AudioTrackOption>>()
    private val preferredAudioTracks = ConcurrentHashMap<String, String>()
    private val clientFetchCache = ConcurrentHashMap<String, Pair<ClientFetchResult, Long>>()
    private val inFlightClientFetch = ConcurrentHashMap<String, Deferred<ClientFetchResult?>>()
    private const val CLIENT_FETCH_TTL_MS = 30_000L

    private val _lastBotBlocked = MutableStateFlow(false)
    val lastBotBlocked: StateFlow<Boolean> = _lastBotBlocked.asStateFlow()

    private val _sessionGeneration = MutableStateFlow(0)
    val sessionGeneration: StateFlow<Int> = _sessionGeneration.asStateFlow()

    private val http = HttpClient(OkHttp) {
        engine { preconfigured = com.music.bitchord.data.Http.client }
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; explicitNulls = false })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 12_000
            connectTimeoutMillis = 8_000
            socketTimeoutMillis = 10_000
        }
        expectSuccess = false
    }

    fun init(
        filesDir: File,
        configStore: ConfigStore,
        poTokens: PoTokenGenerator?,
        jsSolver: MorpheJavaScript.ChallengeSolver,
    ) {
        store = configStore
        poTokenGenerator = poTokens
        MorpheJavaScript.init(filesDir, jsSolver)
        loadVisitorCache()
        scope.launch {
            delay(1_500L)
            runCatching { MorpheJavaScript.ensurePlayerJs() }
            runCatching { getVisitorId(preferredClient()) }
        }
    }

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

    suspend fun signatureTimestamp(): Int? = MorpheJavaScript.getSignatureTimestamp()

    fun headersFor(url: String): Map<String, String>? =
        minted[url]?.headers ?: if (SabrProtocol.isSabrUri(url)) emptyMap() else null

    fun onRefused(url: String): String? {
        val handle = SabrProtocol.handleForUri(url)
        if (handle != null) {
            handle.failed = true
            exclude(handle.videoId, handle.clientType.name)
            return handle.videoId
        }
        val refused = minted.remove(url) ?: return null
        exclude(refused.videoId, refused.profileId)
        return refused.videoId
    }

    fun exclude(videoId: String, profileId: String) {
        TrackLog.w(TAG, "$profileId refused $videoId; excluding for 10m", about = videoId)
        excluded.getOrPut(videoId) { ConcurrentHashMap() }[profileId] = MonotonicClock.nowMs() + EXCLUDE_MS
    }

    fun onSessionChanged() {
        excluded.clear()
        minted.clear()
        pairedAudioCache.clear()
        audioTracksCache.clear()
        clientFetchCache.clear()
        SabrProtocol.clearAll()
        _lastBotBlocked.value = false
        _sessionGeneration.update { it + 1 }
    }

    private fun excludedFor(videoId: String): Set<String> {
        val entries = excluded[videoId] ?: return emptySet()
        val now = MonotonicClock.nowMs()
        entries.entries.removeAll { it.value <= now }
        return entries.keys.toSet()
    }

    /**
     * Resolves an audio stream using Morphe clients. When [allowSabr] is false (e.g. direct
     * file downloads via HTTP Range), SABR-only clients are skipped so a direct HTTP URL is returned.
     */
    suspend fun extractAudio(
        videoId: String,
        maxKbps: Int,
        skipClients: Set<String> = emptySet(),
        requireM4a: Boolean = false,
        allowSabr: Boolean = true,
    ): Extracted? {
        val preferredTrackId = preferredAudioTracks[videoId]
        val excludedSet = excludedFor(videoId) + skipClients
        val canShareVideoResolve = allowSabr && !requireM4a && maxKbps > 64 && skipClients.isEmpty()
        if (canShareVideoResolve) {
            pairedAudioCache.remove(videoId)?.let { (cached, at) ->
                if (MonotonicClock.nowMs() - at <= 30_000L && cached.profileId !in excludedSet) {
                    minted[cached.url] = cached
                    return cached
                }
            }
            inFlightVideo.entries.firstOrNull { it.key.startsWith("$videoId:") }?.value?.let { pending ->
                runCatching { pending.await() }
                pairedAudioCache.remove(videoId)?.let { (cached, at) ->
                    if (MonotonicClock.nowMs() - at <= 30_000L && cached.profileId !in excludedSet) {
                        minted[cached.url] = cached
                        return cached
                    }
                }
            }
        }

        val order = clientOrder(
            skipProfiles = excludedSet,
            requireMultiTrack = !preferredTrackId.isNullOrBlank(),
            allowSabr = allowSabr,
        )
        var lastPermanentError: String? = null
        var sawBotBlock = false
        val failedTvHtml5 = HashSet<String>()

        for (clientType in order) {
            if (clientType.clientName in failedTvHtml5) continue
            val fetched = fetchClientStreams(videoId, clientType) ?: continue
            if (fetched.permanentError != null) lastPermanentError = fetched.permanentError
            if (fetched.botBlocked) sawBotBlock = true
            if (fetched.isLive) continue
            if (fetched.formats.isEmpty()) {
                if (clientType.clientName == "TVHTML5") failedTvHtml5 += clientType.clientName
                continue
            }

            val audioCandidates = selectPreferredAudio(
                fetched.formats
                    .filter { it.isAudio && !StreamResolver.isLiveUrl(it.url) }
                    .filter { if (requireM4a) it.mimeType.contains("mp4", ignoreCase = true) else true },
                preferredTrackId = preferredTrackId,
            )
            val maxBps = if (maxKbps == Int.MAX_VALUE) Int.MAX_VALUE else maxKbps * 1000
            val picked = audioCandidates
                .filter { it.bitrate <= maxBps }
                .maxByOrNull { it.bitrate }
                ?: audioCandidates.minByOrNull { it.bitrate }
                ?: continue

            val resolvedUrl = if (clientType.requireSABR && picked.url.startsWith("sabr-pending://")) {
                val sabrUrl = fetched.serverAbrStreamingUrl ?: continue
                val handle = SabrProtocol.StreamHandle(
                    id = SabrProtocol.createId(),
                    videoId = videoId,
                    clientType = clientType,
                    serverAbrStreamingUrl = sabrUrl,
                    ustreamerConfig = fetched.ustreamerConfig,
                    poToken = fetched.poTokenBytes,
                    isAudio = true,
                    format = picked.toSpec(),
                    allAudioFormats = audioCandidates.map { it.toSpec() },
                    allVideoFormats = fetched.formats.filter { it.isVideo }.map { it.toSpec() },
                    hl = Innertube.currentLanguage,
                    gl = Innertube.currentRegion,
                    visitorData = fetched.visitorData,
                )
                SabrProtocol.register(handle).also { handle.startPrefetch() }
            } else {
                if (!StreamResolver.probeAudioStream(picked.url, headersForClient(clientType))) {
                    TrackLog.w(TAG, "audio probe failed on ${clientType.name} for $videoId", about = videoId)
                    continue
                }
                picked.url
            }

            _lastBotBlocked.value = false
            val extracted = Extracted(
                videoId = videoId,
                url = resolvedUrl,
                kbps = picked.bitrate / 1000,
                mimeType = picked.mimeType,
                loudnessDb = picked.loudnessDb,
                clientName = clientType.clientName,
                profileId = clientType.name,
                headers = headersForClient(clientType),
            )
            if (minted.size >= MAX_REMEMBERED) minted.clear()
            minted[extracted.url] = extracted
            TrackLog.d(TAG, "resolved $videoId audio via ${clientType.name} @ ${extracted.kbps}kbps", about = videoId)
            return extracted
        }

        _lastBotBlocked.value = sawBotBlock
        if (lastPermanentError != null) {
            throw StreamResolver.PermanentlyUnplayableException(lastPermanentError)
        }
        return null
    }

    /** Resolves video + paired audio streams (both progressive/DASH direct & `sabr://` UMP). */
    suspend fun extractVideo(
        videoId: String,
        maxHeight: Int,
        skipClients: Set<String> = emptySet(),
    ): VideoStream? {
        val key = "$videoId:$maxHeight"
        inFlightVideo[key]?.let { existing ->
            return runCatching { existing.await() }.getOrNull()
        }
        val deferred = scope.async {
            try {
                extractVideoUncached(videoId, maxHeight, skipClients)
            } finally {
                inFlightVideo.remove(key)
            }
        }
        val prev = inFlightVideo.putIfAbsent(key, deferred)
        return runCatching { (prev ?: deferred).await() }.getOrNull()
    }

    fun prewarmVideo(videoId: String, maxHeight: Int) {
        scope.launch { runCatching { extractVideo(videoId, maxHeight) } }
    }

    private suspend fun extractVideoUncached(
        videoId: String,
        maxHeight: Int,
        skipClients: Set<String>,
    ): VideoStream? {
        val preferredTrackId = preferredAudioTracks[videoId]
        val excludedSet = excludedFor(videoId) + skipClients
        val order = clientOrder(
            skipProfiles = excludedSet,
            requireMultiTrack = !preferredTrackId.isNullOrBlank(),
            allowSabr = true,
        )
        var sawBotBlock = false
        var sawLiveWithoutHls = false
        val failedFamilies = HashSet<String>()

        for (clientType in order) {
            if (clientType.clientName in failedFamilies) continue
            val fetched = fetchClientStreams(videoId, clientType) ?: continue
            if (fetched.botBlocked) sawBotBlock = true
            if (fetched.isLive && !fetched.hlsManifestUrl.isNullOrBlank()) {
                _lastBotBlocked.value = false
                TrackLog.d(TAG, "live HLS video resolved via ${clientType.name}", about = videoId)
                return VideoStream(
                    videoId = videoId,
                    url = fetched.hlsManifestUrl,
                    width = 1280,
                    height = 720,
                    mimeType = "application/x-mpegURL",
                    headers = headersForClient(clientType),
                    profileId = clientType.name,
                    isLive = true,
                )
            }
            if (fetched.isLive) {
                sawLiveWithoutHls = true
                continue
            }
            val videoFormats = fetched.formats.filter { it.isVideo && it.height > 0 && !StreamResolver.isLiveUrl(it.url) }
            if (videoFormats.isEmpty()) {
                if (!fetched.hlsManifestUrl.isNullOrBlank()) {
                    _lastBotBlocked.value = false
                    return VideoStream(
                        videoId = videoId,
                        url = fetched.hlsManifestUrl,
                        width = 1280,
                        height = 720,
                        mimeType = "application/x-mpegURL",
                        headers = headersForClient(clientType),
                        profileId = clientType.name,
                        isLive = true,
                    )
                }
                if (clientType.clientName == "TVHTML5") failedFamilies += clientType.clientName
                continue
            }

            val pickedVideo = videoFormats
                .filter { it.qualityHeight <= maxHeight }
                .maxWithOrNull(
                    compareBy<MorpheFormat> { it.qualityHeight }
                        .thenBy { it.codecPriority(maxHeight) }
                        .thenBy { it.bitrate },
                )
                ?: videoFormats.minByOrNull { it.qualityHeight }
                ?: continue

            val audioFormats = selectPreferredAudio(
                fetched.formats.filter { it.isAudio && !StreamResolver.isLiveUrl(it.url) },
                preferredTrackId = preferredTrackId,
            )
            val pickedAudio = audioFormats.maxByOrNull { it.bitrate }
            val headers = headersForClient(clientType)

            val resolvedVideoUrl: String
            val resolvedAudioUrl: String?
            if (clientType.requireSABR && pickedVideo.url.startsWith("sabr-pending://")) {
                val sabrUrl = fetched.serverAbrStreamingUrl ?: continue
                val videoHandle = SabrProtocol.StreamHandle(
                    id = SabrProtocol.createId(),
                    videoId = videoId,
                    clientType = clientType,
                    serverAbrStreamingUrl = sabrUrl,
                    ustreamerConfig = fetched.ustreamerConfig,
                    poToken = fetched.poTokenBytes,
                    isAudio = false,
                    format = pickedVideo.toSpec(),
                    allAudioFormats = audioFormats.map { it.toSpec() },
                    allVideoFormats = videoFormats.map { it.toSpec() },
                    hl = Innertube.currentLanguage,
                    gl = Innertube.currentRegion,
                    visitorData = fetched.visitorData,
                )
                resolvedVideoUrl = SabrProtocol.register(videoHandle).also { videoHandle.startPrefetch() }
                resolvedAudioUrl = pickedAudio?.let { audioFmt ->
                    val audioHandle = SabrProtocol.StreamHandle(
                        id = SabrProtocol.createId(),
                        videoId = videoId,
                        clientType = clientType,
                        serverAbrStreamingUrl = sabrUrl,
                        ustreamerConfig = fetched.ustreamerConfig,
                        poToken = fetched.poTokenBytes,
                        isAudio = true,
                        format = audioFmt.toSpec(),
                        allAudioFormats = audioFormats.map { it.toSpec() },
                        allVideoFormats = videoFormats.map { it.toSpec() },
                        hl = Innertube.currentLanguage,
                        gl = Innertube.currentRegion,
                        visitorData = fetched.visitorData,
                    )
                    val audioUri = SabrProtocol.register(audioHandle).also { audioHandle.startPrefetch() }
                    val extractedAudio = Extracted(
                        videoId = videoId,
                        url = audioUri,
                        kbps = audioFmt.bitrate / 1000,
                        mimeType = audioFmt.mimeType,
                        loudnessDb = audioFmt.loudnessDb,
                        clientName = clientType.clientName,
                        profileId = clientType.name,
                        headers = headers,
                    )
                    pairedAudioCache[videoId] = extractedAudio to MonotonicClock.nowMs()
                    if (minted.size >= MAX_REMEMBERED) minted.clear()
                    minted[audioUri] = extractedAudio
                    audioUri
                }
            } else {
                val (videoOk, audioOk) = coroutineScope {
                    val v = async { StreamResolver.probeVideoStream(pickedVideo.url, headers) }
                    val a = async { pickedAudio != null && StreamResolver.probeAudioStream(pickedAudio.url, headers) }
                    v.await() to a.await()
                }
                if (!videoOk) {
                    TrackLog.w(TAG, "video probe failed on ${clientType.name} for $videoId", about = videoId)
                    continue
                }
                resolvedVideoUrl = pickedVideo.url
                resolvedAudioUrl = if (pickedAudio != null && audioOk) {
                    val extractedAudio = Extracted(
                        videoId = videoId,
                        url = pickedAudio.url,
                        kbps = pickedAudio.bitrate / 1000,
                        mimeType = pickedAudio.mimeType,
                        loudnessDb = pickedAudio.loudnessDb,
                        clientName = clientType.clientName,
                        profileId = clientType.name,
                        headers = headers,
                    )
                    pairedAudioCache[videoId] = extractedAudio to MonotonicClock.nowMs()
                    if (minted.size >= MAX_REMEMBERED) minted.clear()
                    minted[pickedAudio.url] = extractedAudio
                    pickedAudio.url
                } else {
                    null
                }
            }

            _lastBotBlocked.value = false
            TrackLog.d(
                TAG,
                "video: ${pickedVideo.width}x${pickedVideo.height} ${pickedVideo.mimeType} via ${clientType.name}",
                about = videoId,
            )
            return VideoStream(
                videoId = videoId,
                url = resolvedVideoUrl,
                width = pickedVideo.width,
                height = pickedVideo.height,
                mimeType = pickedVideo.mimeType,
                headers = headers,
                heights = videoFormats.map { it.qualityHeight }.filter { it > 0 }.distinct().sortedDescending(),
                profileId = clientType.name,
                audioUrl = resolvedAudioUrl,
            )
        }
        if (sawLiveWithoutHls) {
            resolveLiveHlsUrl(videoId)?.let { hlsUrl ->
                _lastBotBlocked.value = false
                return VideoStream(
                    videoId = videoId,
                    url = hlsUrl,
                    width = 1280,
                    height = 720,
                    mimeType = "application/x-mpegURL",
                    headers = headersForClient(MorpheClientType.TV_DASH),
                    profileId = MorpheClientType.TV_DASH.name,
                    isLive = true,
                )
            }
        }
        _lastBotBlocked.value = sawBotBlock
        return null
    }

    /** Resolves HLS manifest URL for live broadcasts directly through Morphe player requests. */
    suspend fun resolveLiveHlsUrl(videoId: String): String? {
        for (clientType in listOf(
            MorpheClientType.VISIONOS_1_02,
            MorpheClientType.TV_DASH,
            MorpheClientType.ANDROID_VR_DASH,
            MorpheClientType.TV_SABR,
        )) {
            val fetched = fetchClientStreams(videoId, clientType) ?: continue
            val hls = fetched.hlsManifestUrl?.takeIf { it.isNotBlank() }
            if (hls != null) return hls
        }
        return null
    }

    /**
     * Fetches audio tracks localized in the user's selected display language ([Innertube.currentLanguage])
     * instead of Norwegian Bokmål (`"nb"`), so language names render properly without misspelled
     * foreign spellings, while identifying original audio via `.4` trackId / `acont=original`.
     */
    suspend fun fetchAudioTrackOptions(videoId: String): List<AudioTrackOption> {
        audioTracksCache[videoId]?.let { return it }
        for (clientType in listOf(MorpheClientType.TV_SABR, MorpheClientType.TV_DASH, MorpheClientType.VISIONOS_1_02)) {
            val fetched = fetchClientStreams(videoId, clientType, hlOverride = Innertube.currentLanguage) ?: continue
            val tracks = fetched.formats
                .asSequence()
                .filter { it.isAudio && !it.audioTrackId.isNullOrBlank() }
                .distinctBy { it.audioTrackId }
                .map { fmt ->
                    val rawName = fmt.audioTrackName?.trim().orEmpty().ifBlank { fmt.audioTrackId!! }
                    AudioTrackOption(
                        trackId = fmt.audioTrackId!!,
                        displayName = rawName,
                        isOriginal = fmt.isOriginalAudio,
                        isDefault = fmt.audioIsDefault,
                    )
                }
                .toList()
                .sortedWith(compareByDescending<AudioTrackOption> { it.isOriginal }.thenBy { it.displayName })
            if (tracks.isNotEmpty()) {
                audioTracksCache[videoId] = tracks
                return tracks
            }
        }
        return emptyList()
    }

    private fun clientOrder(
        skipProfiles: Set<String>,
        requireMultiTrack: Boolean,
        allowSabr: Boolean,
    ): List<MorpheClientType> {
        val preferred = if (spoofingEnabled()) preferredClient() else MorpheClientType.TV_SABR
        return MorpheClientType.fallbackOrder(preferred)
            .filterNot { it.name in skipProfiles }
            .filter { allowSabr || !it.requireSABR }
            .filter { !requireMultiTrack || it.supportsMultiAudioTracks }
            .filter { !it.requireLogin || Innertube.cookie != null }
    }

    private fun selectPreferredAudio(
        audioFormats: List<MorpheFormat>,
        preferredTrackId: String? = null,
    ): List<MorpheFormat> {
        if (audioFormats.size <= 1) return audioFormats
        if (!preferredTrackId.isNullOrBlank()) {
            audioFormats.filter { it.audioTrackId == preferredTrackId }.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return audioFormats.filter { it.isOriginalAudio }.takeIf { it.isNotEmpty() }
            ?: audioFormats.filterNot { it.isDubbedAudio }.takeIf { it.isNotEmpty() }
            ?: audioFormats.filter { it.audioIsDefault }.takeIf { it.isNotEmpty() }
            ?: audioFormats
    }

    private suspend fun fetchClientStreams(
        videoId: String,
        clientType: MorpheClientType,
        hlOverride: String? = null,
    ): ClientFetchResult? {
        val hl = hlOverride ?: Innertube.currentLanguage
        val gl = Innertube.currentRegion
        val cacheKey = "$videoId:${clientType.name}:$hl:$gl"
        if (hlOverride == null) {
            clientFetchCache[cacheKey]?.let { (cached, at) ->
                if (MonotonicClock.nowMs() - at <= CLIENT_FETCH_TTL_MS) return cached
                clientFetchCache.remove(cacheKey, cached to at)
            }
            inFlightClientFetch[cacheKey]?.let { existing ->
                return runCatching { existing.await() }.getOrNull()
            }
        }
        val deferred = scope.async {
            try {
                fetchClientStreamsUncached(videoId, clientType, hlOverride)?.also { result ->
                    if (hlOverride == null && (result.formats.isNotEmpty() || !result.hlsManifestUrl.isNullOrBlank())) {
                        while (clientFetchCache.size > 32) {
                            clientFetchCache.keys.firstOrNull()?.let { clientFetchCache.remove(it) } ?: break
                        }
                        clientFetchCache[cacheKey] = result to MonotonicClock.nowMs()
                    }
                }
            } finally {
                if (hlOverride == null) inFlightClientFetch.remove(cacheKey)
            }
        }
        if (hlOverride == null) {
            val prev = inFlightClientFetch.putIfAbsent(cacheKey, deferred)
            if (prev != null) {
                deferred.cancel()
                return runCatching { prev.await() }.getOrNull()
            }
        }
        return runCatching { deferred.await() }.getOrNull()
    }

    private suspend fun fetchClientStreamsUncached(
        videoId: String,
        clientType: MorpheClientType,
        hlOverride: String? = null,
    ): ClientFetchResult? {
        val cookie = Innertube.cookie?.takeIf { clientType.canLogin }
        val maxAttempts = if (clientType.clientName == "VISIONOS") 2 else 1
        var refreshVisitor = false

        for (attempt in 0 until maxAttempts) {
            if (attempt > 0) refreshVisitor = true
            val visitorId = getVisitorId(clientType, forceRefresh = refreshVisitor)
            val sts = if (clientType.requireJS) MorpheJavaScript.getSignatureTimestamp() else null
            val poTokenResult = if (clientType.requirePoToken && !visitorId.isNullOrBlank()) {
                runCatching { poTokenGenerator?.getWebClientPoToken(videoId, visitorId) }.getOrNull()
            } else {
                null
            }

            val endpoint = if (clientType.usePlayerEndpoint) "player" else "reel/reel_item_watch"
            val authHeader = cookie?.let(::sapisidFrom)?.let(::sapisidHash)
            // Keep English/app-language for TV multi-track clients so displayNames stay legible;
            // non-multi-track fallback clients still use "nb" only when needed? No — TV & visionOS
            // both respect original audio selection via `isOriginalAudio` (`.4` / `acont=original`)!
            val hl = hlOverride ?: Innertube.currentLanguage
            val gl = Innertube.currentRegion

            val response = runCatching {
                withTimeoutOrNull(7_000L) {
                    http.post("$YOUTUBE_API/$endpoint") {
                        parameter("prettyPrint", "false")
                        contentType(ContentType.Application.Json)
                        header("User-Agent", clientType.userAgent)
                        header("X-YouTube-Client-Name", clientType.id.toString())
                        header("X-YouTube-Client-Version", clientType.clientVersion)
                        header("Origin", YOUTUBE_ORIGIN)
                        header("Referer", "$YOUTUBE_ORIGIN/")
                        visitorId?.let { header("X-Goog-Visitor-Id", it) }
                        if (cookie != null && authHeader != null) {
                            header("Cookie", cookie)
                            header("Authorization", authHeader)
                            header("X-Origin", YOUTUBE_ORIGIN)
                        }
                        setBody(
                            buildJsonObject {
                                putJsonObject("context") {
                                    putJsonObject("client") {
                                        put("clientName", clientType.clientName)
                                        put("clientVersion", clientType.clientVersion)
                                        if (clientType.deviceMake.isNotBlank()) put("deviceMake", clientType.deviceMake)
                                        if (clientType.deviceModel.isNotBlank()) put("deviceModel", clientType.deviceModel)
                                        if (clientType.osName.isNotBlank()) put("osName", clientType.osName)
                                        if (clientType.osVersion.isNotBlank()) put("osVersion", clientType.osVersion)
                                        clientType.androidSdkVersion?.let { put("androidSdkVersion", it) }
                                        clientType.clientPlatform?.let { put("platform", it) }
                                        visitorId?.let { put("visitorData", it) }
                                        put("hl", hl)
                                        put("gl", gl)
                                        if (clientType.requireJS) {
                                            putJsonObject("configInfo") { put("appInstallData", "") }
                                        }
                                    }
                                    if (clientType.requireJS) {
                                        putJsonObject("user") { put("lockedSafetyMode", false) }
                                    }
                                }
                                if (clientType.requireJS) {
                                    putJsonObject("playbackContext") {
                                        putJsonObject("contentPlaybackContext") {
                                            val referer = if (clientType.isWebClient) {
                                                "$YOUTUBE_ORIGIN/watch?v=$videoId"
                                            } else {
                                                "$YOUTUBE_ORIGIN/tv#/watch?v=$videoId"
                                            }
                                            put("referer", referer)
                                            put("html5Preference", "HTML5_PREF_WANTS")
                                            sts?.let { put("signatureTimestamp", it) }
                                        }
                                        putJsonObject("devicePlaybackCapabilities") {
                                            put("supportsVp9Encoding", true)
                                            put("supportXhr", true)
                                        }
                                    }
                                }
                                poTokenResult?.playerRequestPoToken?.takeIf { it.isNotBlank() }?.let { pot ->
                                    putJsonObject("serviceIntegrityDimensions") { put("poToken", pot) }
                                }
                                if (clientType.usePlayerEndpoint) {
                                    put("contentCheckOk", true)
                                    put("racyCheckOk", true)
                                    put("videoId", videoId)
                                } else {
                                    putJsonObject("playerRequest") {
                                        put("contentCheckOk", true)
                                        put("racyCheckOk", true)
                                        put("videoId", videoId)
                                    }
                                    put("disablePlayerResponse", false)
                                }
                            },
                        )
                    }.body<JsonObject>()
                }
            }.getOrNull() ?: return null

            val responseVisitor = (response["responseContext"] as? JsonObject)
                ?.get("visitorData")?.let { (it as? JsonPrimitive)?.contentOrNull }
            if (!responseVisitor.isNullOrBlank()) saveVisitorId(clientType, responseVisitor)

            val playerNode = if (clientType.usePlayerEndpoint) {
                response
            } else {
                response["playerResponse"] as? JsonObject ?: response
            }
            val playability = playerNode["playabilityStatus"] as? JsonObject
            val status = (playability?.get("status") as? JsonPrimitive)?.contentOrNull.orEmpty()
            val reason = (playability?.get("reason") as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (!status.equals("OK", ignoreCase = true)) {
                val bot = reason.contains("bot", ignoreCase = true)
                val permanent = when {
                    status.equals("ERROR", ignoreCase = true) || status.equals("CONTENT_CHECK_REQUIRED", ignoreCase = true) -> reason.ifBlank { null }
                    status.equals("UNPLAYABLE", ignoreCase = true) && reason.contains("private", ignoreCase = true) -> reason
                    status.equals("LOGIN_REQUIRED", ignoreCase = true) && reason.contains("private", ignoreCase = true) -> reason
                    else -> null
                }
                TrackLog.d(TAG, "${clientType.name} $videoId status=$status reason=$reason")
                return ClientFetchResult(
                    clientType = clientType,
                    visitorData = visitorId,
                    serverAbrStreamingUrl = null,
                    ustreamerConfig = null,
                    poTokenBytes = null,
                    hlsManifestUrl = null,
                    formats = emptyList(),
                    permanentError = permanent,
                    botBlocked = bot,
                )
            }

            val streamingData = playerNode["streamingData"] as? JsonObject ?: return null
            val videoDetails = playerNode["videoDetails"] as? JsonObject
            val isLiveBroadcast = (videoDetails?.get("isLive") as? JsonPrimitive)?.booleanOrNull == true ||
                (videoDetails?.get("isLiveContent") as? JsonPrimitive)?.booleanOrNull == true
            val rawAbrUrl = (streamingData["serverAbrStreamingUrl"] as? JsonPrimitive)?.contentOrNull
            val hlsUrl = (streamingData["hlsManifestUrl"] as? JsonPrimitive)?.contentOrNull
            val ucfgB64 = ((playerNode["playerConfig"] as? JsonObject)
                ?.get("mediaCommonConfig") as? JsonObject)
                ?.get("mediaUstreamerRequestConfig")?.let { it as? JsonObject }
                ?.get("videoPlaybackUstreamerConfig")?.let { (it as? JsonPrimitive)?.contentOrNull }
            val ucfgBytes = ucfgB64?.let(::decodeBase64Flex)
            val loudness = ((playerNode["playerConfig"] as? JsonObject)
                ?.get("audioConfig") as? JsonObject)
                ?.get("loudnessDb")?.let { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() }

            val adaptiveArray = streamingData["adaptiveFormats"] as? JsonArray
            val rawFormats = buildList {
                adaptiveArray?.let { addAll(it) }
                if (!clientType.requireSABR || rawAbrUrl.isNullOrBlank() || adaptiveArray.isNullOrEmpty()) {
                    (streamingData["formats"] as? JsonArray)?.let { addAll(it) }
                }
            }

            // Per Morphe StreamingDataRequest: visionOS visitorIds put into pcm2=yes attestation A/B test
            // fail after ~1m, so discard that visitorId and retry with a fresh visitorId immediately.
            if (clientType.clientName == "VISIONOS" && attempt == 0) {
                val hasPcm2 = rawFormats.any { entry ->
                    val u = ((entry as? JsonObject)?.get("url") as? JsonPrimitive)?.contentOrNull
                    u?.toHttpUrlOrNull()?.queryParameter("pcm2") == "yes"
                }
                if (hasPcm2) {
                    TrackLog.d(TAG, "${clientType.name} returned pcm2=yes attestation; rotating visitorId")
                    visitorCache.remove(clientType)
                    continue
                }
            }

            // Solve `n` / `signatureCipher` via Morphe JS when client requires JS and formats use direct URLs.
            val rawUrlList = ArrayList<String?>(rawFormats.size)
            val cipherList = ArrayList<String?>(rawFormats.size)
            for (entry in rawFormats) {
                val obj = entry as? JsonObject
                rawUrlList += (obj?.get("url") as? JsonPrimitive)?.contentOrNull
                cipherList += (obj?.get("signatureCipher") as? JsonPrimitive)?.contentOrNull
            }

            val solvedUrls: List<String?> = if (clientType.requireSABR && !rawAbrUrl.isNullOrBlank()) {
                List(rawFormats.size) { i ->
                    if (!rawUrlList[i].isNullOrBlank()) {
                        if (clientType.requireJS) MorpheJavaScript.deobfuscateUrlN(rawUrlList[i]!!) else rawUrlList[i]
                    } else {
                        "sabr-pending://$i"
                    }
                }
            } else if (clientType.requireJS && (cipherList.any { !it.isNullOrBlank() } || rawUrlList.any { it?.contains("n=") == true })) {
                val solved = MorpheJavaScript.deobfuscateUrls(rawUrlList, cipherList)
                val streamPot = poTokenResult?.streamingDataPoToken
                solved.map { u ->
                    if (u != null && !streamPot.isNullOrBlank() && "pot=" !in u) "$u&pot=$streamPot" else u
                }
            } else {
                rawUrlList
            }

            val finalAbrUrl = if (clientType.requireSABR && !rawAbrUrl.isNullOrBlank()) {
                val solved = if (clientType.requireJS) MorpheJavaScript.deobfuscateUrlN(rawAbrUrl) else rawAbrUrl
                val pot = poTokenResult?.streamingDataPoToken
                if (solved != null && !pot.isNullOrBlank() && "pot=" !in solved) "$solved&pot=$pot" else solved
            } else {
                null
            }

            val parsed = rawFormats.mapIndexedNotNull { idx, entry ->
                val obj = entry as? JsonObject ?: return@mapIndexedNotNull null
                val resolvedUrl = solvedUrls.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                val mime = (obj["mimeType"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (mime.isBlank()) return@mapIndexedNotNull null
                val initRange = obj["initRange"] as? JsonObject
                val indexRange = obj["indexRange"] as? JsonObject
                val trackObj = obj["audioTrack"] as? JsonObject
                MorpheFormat(
                    itag = (obj["itag"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                    url = resolvedUrl,
                    mimeType = mime,
                    bitrate = (obj["bitrate"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                    width = (obj["width"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                    height = (obj["height"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                    contentLength = (obj["contentLength"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
                    approxDurationMs = (obj["approxDurationMs"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
                    lastModified = (obj["lastModified"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
                    initStart = (initRange?.get("start") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
                    initEnd = (initRange?.get("end") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: -1L,
                    indexStart = (indexRange?.get("start") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
                    indexEnd = (indexRange?.get("end") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: -1L,
                    loudnessDb = (obj["loudnessDb"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: loudness,
                    audioTrackId = (trackObj?.get("id") as? JsonPrimitive)?.contentOrNull,
                    audioTrackName = (trackObj?.get("displayName") as? JsonPrimitive)?.contentOrNull,
                    audioIsDefault = (trackObj?.get("audioIsDefault") as? JsonPrimitive)?.booleanOrNull ?: false,
                    xtags = (obj["xtags"] as? JsonPrimitive)?.contentOrNull,
                )
            }

            val poBytes = poTokenResult?.streamingDataPoToken?.let(::decodeBase64Flex)
            return ClientFetchResult(
                clientType = clientType,
                visitorData = responseVisitor ?: visitorId,
                serverAbrStreamingUrl = finalAbrUrl,
                ustreamerConfig = ucfgBytes,
                poTokenBytes = poBytes,
                hlsManifestUrl = hlsUrl,
                formats = parsed,
                isLive = isLiveBroadcast && !hlsUrl.isNullOrBlank(),
            )
        }
        return null
    }

    private suspend fun getVisitorId(clientType: MorpheClientType, forceRefresh: Boolean = false): String? {
        if (!forceRefresh) {
            visitorCache[clientType]?.let { (id, at) ->
                if (MonotonicClock.nowMs() - at < VISITOR_TTL_MS && id.isNotBlank()) return id
            }
        }
        val ep = if (clientType.usesGuideForVisitor) "guide" else "visitor_id"
        val res = runCatching {
            withTimeoutOrNull(4_000L) {
                http.post("$YOUTUBE_API/$ep") {
                    parameter("prettyPrint", "false")
                    parameter("fields", "responseContext.visitorData")
                    contentType(ContentType.Application.Json)
                    header("User-Agent", clientType.userAgent)
                    header("Accept-Language", "en-GB, en;q=0.9")
                    header("X-YouTube-Client-Name", clientType.id.toString())
                    header("X-YouTube-Client-Version", clientType.clientVersion)
                    setBody(
                        buildJsonObject {
                            putJsonObject("context") {
                                putJsonObject("client") {
                                    put("clientName", clientType.clientName)
                                    put("clientVersion", clientType.clientVersion)
                                    clientType.clientPlatform?.let { put("platform", it) }
                                    put("hl", "en-GB")
                                    put("gl", "GB")
                                    put("utcOffsetMinutes", 0)
                                }
                                putJsonObject("request") { put("useSsl", true) }
                                putJsonObject("user") { put("lockedSafetyMode", false) }
                            }
                        },
                    )
                }
            }
        }.getOrNull() ?: return null
        if (res.status != HttpStatusCode.OK) return null
        val json = runCatching { res.body<JsonObject>() }.getOrNull() ?: return null
        val visitor = (json["responseContext"] as? JsonObject)
            ?.get("visitorData")?.let { (it as? JsonPrimitive)?.contentOrNull }
            ?.takeIf { it.isNotBlank() } ?: return null
        saveVisitorId(clientType, visitor)
        return visitor
    }

    private fun saveVisitorId(clientType: MorpheClientType, visitorData: String) {
        visitorCache[clientType] = visitorData to MonotonicClock.nowMs()
        persistVisitorCache()
    }

    private fun loadVisitorCache() {
        val raw = store?.getString("morphe_visitor_ids").orEmpty()
        if (raw.isBlank()) return
        runCatching {
            val obj = Json.parseToJsonElement(raw).jsonObject
            for ((k, v) in obj) {
                val client = MorpheClientType.entries.firstOrNull { it.name == k } ?: continue
                val entry = v.jsonObject
                val vid = entry["visitorId"]?.jsonPrimitive?.contentOrNull ?: continue
                val ts = entry["fetchedTime"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                if (vid.isNotBlank() && MonotonicClock.nowMs() - ts < VISITOR_TTL_MS) {
                    visitorCache[client] = vid to ts
                }
            }
        }
    }

    private fun persistVisitorCache() {
        val s = store ?: return
        val obj = buildJsonObject {
            for ((k, v) in visitorCache) {
                putJsonObject(k.name) {
                    put("visitorId", v.first)
                    put("fetchedTime", v.second)
                }
            }
        }
        s.putString("morphe_visitor_ids", obj.toString())
    }

    private fun headersForClient(clientType: MorpheClientType): Map<String, String> = buildMap {
        put("User-Agent", clientType.userAgent)
        if (clientType.isWebClient || clientType.clientName.startsWith("TVHTML5")) {
            put("Origin", YOUTUBE_ORIGIN)
            put("Referer", "$YOUTUBE_ORIGIN/")
        }
    }

    private fun sapisidFrom(cookie: String): String? =
        cookie.split(';')
            .asSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("SAPISID=") || it.startsWith("__Secure-3PAPISID=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotBlank() }

    private fun sapisidHash(sapisid: String): String {
        val ts = System.currentTimeMillis() / 1000
        val input = "$ts $sapisid $YOUTUBE_ORIGIN"
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun decodeBase64Flex(raw: String): ByteArray? = runCatching {
        val normalized = raw.trim().replace('-', '+').replace('_', '/')
        val pad = (4 - normalized.length % 4) % 4
        Base64.getDecoder().decode(normalized + "=".repeat(pad))
    }.getOrNull()

    private fun MorpheFormat.toSpec(): SabrProtocol.FormatSpec = SabrProtocol.FormatSpec(
        itag = itag,
        lastModified = lastModified,
        xtags = xtags,
        mimeType = mimeType,
        contentLength = contentLength,
        approxDurationMs = approxDurationMs,
        initStart = initStart,
        initEnd = initEnd,
        indexStart = indexStart,
        indexEnd = indexEnd,
    )
}
