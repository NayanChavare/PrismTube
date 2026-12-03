package com.music.bitchord.data.innertube

import com.music.bitchord.data.Http
import com.music.bitchord.data.MonotonicClock
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Turns a YouTube `videoId` into a streamable URL (`sabr://` UMP or direct `googlevideo.com` URL)
 * using pure Morphe spoofing ([MorpheStreamResolver]).
 */
object StreamResolver {

    @Volatile
    var maxKbps: () -> Int = { Int.MAX_VALUE }

    @Volatile
    var premiumAudio: () -> Boolean = { false }

    fun forgetResolved() {
        recent.clear()
    }

    private const val TAG = "BitChord"

    suspend fun resolve(videoId: String): String {
        recent[videoId]
            ?.takeIf { MonotonicClock.nowMs() - it.at < URL_TTL_MS }
            ?.let { return it.url }

        unplayableReason(videoId)?.let { throw PermanentlyUnplayableException(it) }

        val stream = coalescedResolve(videoId)
        stream.loudnessDb?.let { loudness[videoId] = it }
        remember(videoId, stream.url)
        return stream.url
    }

    private val loudness = ConcurrentHashMap<String, Double>()

    fun loudnessDbFor(videoId: String): Double? = loudness[videoId]

    class PermanentlyUnplayableException(reason: String) : IOException(reason)

    private val unplayable = ConcurrentHashMap<String, Verdict>()

    private class Verdict(val reason: String, val at: Long)

    private fun unplayableReason(videoId: String): String? {
        val entry = unplayable[videoId] ?: return null
        if (MonotonicClock.nowMs() - entry.at < UNPLAYABLE_TTL_MS) return entry.reason
        unplayable.remove(videoId)
        return null
    }

    private fun rememberUnplayable(videoId: String, reason: String) {
        if (unplayable.size > MAX_REMEMBERED) unplayable.clear()
        unplayable[videoId] = Verdict(reason, MonotonicClock.nowMs())
    }

    fun onSessionChanged() {
        MorpheStreamResolver.onSessionChanged()
        recent.clear()
        unplayable.clear()
        UploadedTracks.clear()
    }

    private const val UNPLAYABLE_TTL_MS = 10 * 60 * 1000L

    private val inFlight = ConcurrentHashMap<String, Deferred<Stream>>()
    private val resolverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun coalescedResolve(videoId: String): Stream {
        inFlight[videoId]?.let { return it.await() }
        val walk = resolverScope.async(TrackLog.about(videoId), start = CoroutineStart.LAZY) {
            resolveUncached(videoId)
        }
        val running = inFlight.putIfAbsent(videoId, walk)
        if (running != null) {
            walk.cancel()
            return running.await()
        }
        walk.invokeOnCompletion { inFlight.remove(videoId, walk) }
        walk.start()
        return walk.await()
    }

    private suspend fun resolveUncached(videoId: String): Stream {
        val start = MonotonicClock.nowMs()
        val found = try {
            MorpheStreamResolver.extractAudio(
                videoId = videoId,
                maxKbps = maxKbps(),
                skipClients = emptySet(),
                requireM4a = false,
                allowSabr = true,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: PermanentlyUnplayableException) {
            rememberUnplayable(videoId, e.message ?: "This track cannot be played")
            throw e
        } catch (e: Exception) {
            TrackLog.w(TAG, "Morphe audio resolve failed for $videoId: ${e.message}", e)
            throw e
        }

        if (found == null) {
            val hls = MorpheStreamResolver.resolveLiveHlsUrl(videoId)
            if (hls != null) {
                return Stream(url = hls, kbps = 0, mimeType = "application/x-mpegURL")
            }
            if (MorpheStreamResolver.lastBotBlocked.value) {
                throw IOException("YouTube blocked anonymous playback. Sign in or switch client in Settings.")
            }
            throw IOException("No Morphe stream available for $videoId")
        }

        TrackLog.d(TAG, "Morphe resolved $videoId in ${MonotonicClock.nowMs() - start}ms")
        return Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
    }

    fun mediaHeadersFor(url: String): Map<String, String> =
        MorpheStreamResolver.headersFor(url) ?: PlayerClient.forStreamUrl(url).mediaHeaders()

    class Stream(val url: String, val kbps: Int, val mimeType: String, val loudnessDb: Double? = null) {
        val downloadExtension: String
            get() = when {
                "mp4" in mimeType || "m4a" in mimeType -> "m4a"
                else -> "webm"
            }

        val downloadMimeType: String
            get() = if (downloadExtension == "m4a") "audio/mp4" else "audio/webm"
    }

    suspend fun resolveForDownload(
        videoId: String,
        maxKbps: Int,
        requireM4a: Boolean = false,
    ): Stream {
        val found = MorpheStreamResolver.extractAudio(
            videoId = videoId,
            maxKbps = maxKbps,
            skipClients = emptySet(),
            requireM4a = requireM4a,
            allowSabr = false,
        ) ?: error("No downloadable audio for this track")
        val stream = Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
        val allowed = if (requireM4a) setOf("m4a") else setOf("m4a", "webm")
        check(stream.downloadExtension in allowed) {
            "Can't save ${stream.mimeType} — try again"
        }
        return stream
    }

    suspend fun signatureTimestamp(videoId: String): Int? =
        MorpheStreamResolver.signatureTimestamp()

    private enum class Probe {
        OK,
        REFUSED,
        UNREACHABLE,
    }

    internal fun probeVideoStream(url: String, headers: Map<String, String>): Boolean {
        if (SabrProtocol.isSabrUri(url)) return true
        return probe(url, sentHeaders = headers, expectedContentPrefix = "video/") == Probe.OK
    }

    internal fun probeAudioStream(url: String, headers: Map<String, String>): Boolean {
        if (SabrProtocol.isSabrUri(url)) return true
        return probe(url, sentHeaders = headers, expectedContentPrefix = "audio/") == Probe.OK
    }

    private fun probe(
        url: String,
        sentHeaders: Map<String, String> = mediaHeadersFor(url),
        expectedContentPrefix: String = "audio/",
    ): Probe {
        val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
        val start = if (length != null && length > AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) AUTH_BOUNDARY_BYTES else 0L
        val window = PlayerClient.rangeBytesFor(url)
        val range = when {
            window != Long.MAX_VALUE -> "bytes=$start-${minOf(start + window, length ?: Long.MAX_VALUE) - 1}"
            length != null -> "bytes=$start-${length - 1}"
            else -> "bytes=$start-"
        }
        val builder = okhttp3.Request.Builder().url(url).header("Range", range)
        sentHeaders.forEach { (name, value) -> builder.header(name, value) }
        return try {
            prober.newCall(builder.build()).execute().use { response ->
                val contentType = response.header("Content-Type")
                when {
                    response.code in REFUSAL_CODES -> Probe.REFUSED
                    response.code !in 200..299 && response.code != 416 -> Probe.UNREACHABLE
                    contentType?.startsWith(expectedContentPrefix) != true -> Probe.REFUSED
                    response.body?.source()?.request(PROBE_READ_BYTES) != true -> Probe.UNREACHABLE
                    else -> Probe.OK
                }
            }
        } catch (_: Exception) {
            Probe.UNREACHABLE
        }
    }

    private val REFUSAL_CODES = setOf(403, 404, 410)

    private val prober by lazy {
        Http.client.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private const val PROBE_TIMEOUT_SECONDS = 6L
    private const val AUTH_BOUNDARY_BYTES = 1024L * 1024
    private const val PROBE_READ_BYTES = 16L * 1024

    fun onPlaybackRefused(url: String, responseCode: Int) {
        if (responseCode !in REFUSAL_CODES) return
        val host = url.toHttpUrlOrNull()?.host
        if (!SabrProtocol.isSabrUri(url) && host?.endsWith("googlevideo.com") != true) return
        val videoId = MorpheStreamResolver.onRefused(url)
            ?: recent.entries.firstOrNull { it.value.url == url }?.key
            ?: return
        recent.remove(videoId)
    }

    fun isLiveUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.queryParameter("live") == "1" ||
            parsed.queryParameter("source") == "yt_live_broadcast"
    }

    suspend fun contentLength(videoId: String): Long? {
        val url = resolve(videoId)
        SabrProtocol.handleForUri(url)?.let { return it.format.contentLength }
        return url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
    }

    private class Resolved(val url: String, val at: Long)

    private val recent = ConcurrentHashMap<String, Resolved>()
    private const val URL_TTL_MS = 20 * 60 * 1000L
    private const val MAX_REMEMBERED = 32

    private fun remember(videoId: String, url: String) {
        if (recent.size >= MAX_REMEMBERED) {
            val cutoff = MonotonicClock.nowMs() - URL_TTL_MS
            recent.entries.removeAll { it.value.at < cutoff }
            if (recent.size >= MAX_REMEMBERED) recent.clear()
        }
        recent[videoId] = Resolved(url, MonotonicClock.nowMs())
    }
}
