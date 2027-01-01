package com.music.bitchord.data.innertube

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure Kotlin implementation of Morphe's YouTube SABR UMP protocol:
 * - Encodes `VideoPlaybackAbrRequest` (clientInfo, poToken, playbackCookie, sabrContexts,
 *   bufferedRanges, selectedFormatIds, ustreamerConfig).
 * - Decodes UMP binary chunks (`MEDIA_HEADER = 20`, `MEDIA = 21`, `MEDIA_END = 22`,
 *   `NEXT_REQUEST_POLICY = 35`, `SABR_ERROR = 44`, `SABR_SEEK = 45`,
 *   `SABR_CONTEXT_UPDATE = 57`, `STREAM_PROTECTION_STATUS = 58`, `SABR_CONTEXT_SENDING_POLICY = 59`).
 * - Parses MP4 `sidx` / WebM `Cues` byte-to-time segment indices so Media3 ExoPlayer can
 *   open and seek instantaneously over `sabr://` URIs.
 */
object SabrProtocol {

    private const val TAG = "SabrUmp"
    private val PROTOBUF_MEDIA_TYPE = "application/x-protobuf".toMediaType()
    private val sabrClient by lazy {
        Http.client.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
    private const val REUSE_READ_BUDGET_MS = 5_000L
    private const val FETCH_DEADLINE_MS = 10_000L

    private const val PART_MEDIA_HEADER = 20L
    private const val PART_MEDIA = 21L
    private const val PART_MEDIA_END = 22L
    private const val PART_NEXT_REQUEST_POLICY = 35L
    private const val PART_SABR_REDIRECT = 43L
    private const val PART_SABR_ERROR = 44L
    private const val PART_SABR_CONTEXT_UPDATE = 57L
    private const val PART_STREAM_PROTECTION_STATUS = 58L
    private const val PART_SABR_CONTEXT_SENDING_POLICY = 59L

    data class FormatSpec(
        val itag: Int,
        val lastModified: Long,
        val xtags: String?,
        val mimeType: String,
        val contentLength: Long,
        val approxDurationMs: Long,
        val initStart: Long,
        val initEnd: Long,
        val indexStart: Long,
        val indexEnd: Long,
    )

    data class SegmentEntry(
        val index: Int,
        val startByte: Long,
        val endByte: Long,
        val startMs: Long,
        val durationMs: Long,
    )

    class StreamHandle(
        val id: String,
        val videoId: String,
        val clientType: MorpheClientType,
        val serverAbrStreamingUrl: String,
        val ustreamerConfig: ByteArray?,
        val poToken: ByteArray?,
        val isAudio: Boolean,
        val format: FormatSpec,
        val allAudioFormats: List<FormatSpec>,
        val allVideoFormats: List<FormatSpec>,
        val hl: String,
        val gl: String,
        val visitorData: String?,
    ) {
        @Volatile
        var activeAbrUrl: String = serverAbrStreamingUrl

        @Volatile
        var playbackCookie: ByteArray? = null

        @Volatile
        var backoffMs: Long = 0L

        @Volatile
        private var consecutiveBackoffOnlyResponses: Int = 0

        @Volatile
        var failed = false

        @Volatile
        var segments: List<SegmentEntry> = emptyList()

        @Volatile
        private var indexUnavailable = false

        @Volatile
        private var prefetchStarted = false

        private val requestCounter = AtomicInteger(0)

        private val contexts = LinkedHashMap<Int, Pair<ByteArray, Boolean>>()
        private val discoveredSegments = LinkedHashMap<Int, SegmentEntry>()
        private val chunkLock = Any()
        private val streamLock = Any()

        // Sparse sorted ranges of cached bytes [startOffset -> ByteArray].
        private val chunks = LinkedHashMap<Long, ByteArray>()
        private var cachedTotalBytes = 0L

        private class ActiveUmpStream(
            val response: okhttp3.Response,
            val input: InputStream,
            val requestStartByte: Long,
            initialCursor: Long,
        ) {
            val activeHeaders = HashMap<Int, MediaHeaderInfo>()
            val mediaWriteOffsets = HashMap<Int, Long>()
            val headerStartOffsets = HashMap<Int, Long>()
            var cursorHint: Long = requestStartByte
            var nextSeqCursor: Long = initialCursor
            var eof: Boolean = false

            fun closeQuietly() {
                eof = true
                try { input.close() } catch (_: Throwable) {}
                try { response.close() } catch (_: Throwable) {}
            }
        }

        private var activeStream: ActiveUmpStream? = null

        fun buildUri(): String = "sabr://$id/${format.itag}?v=$videoId"

        fun sabrContextsToSend(): Pair<List<ByteArray>, List<Int>> = synchronized(contexts) {
            val msgs = ArrayList<ByteArray>(contexts.size)
            val unsent = ArrayList<Int>()
            for ((type, pair) in contexts) {
                if (!pair.second) {
                    unsent += type
                } else {
                    msgs += ProtoWriter().apply {
                        writeInt32(1, type)
                        writeBytes(2, pair.first)
                    }.toByteArray()
                }
            }
            msgs to unsent
        }

        fun updateContextPart(partType: Long, part: ByteArray) = synchronized(contexts) {
            if (partType == PART_SABR_CONTEXT_UPDATE) {
                val r = ProtoReader(part)
                var type = -1
                var value: ByteArray? = null
                var sendByDefault = false
                var writePolicy = 0
                while (r.nextTag()) {
                    when (r.field) {
                        1 -> type = r.readVarint().toInt()
                        3 -> value = r.readBytes()
                        4 -> sendByDefault = r.readVarint() != 0L
                        5 -> writePolicy = r.readVarint().toInt()
                        else -> r.skip()
                    }
                }
                if (type >= 0 && value != null) {
                    if (writePolicy == 2 && type in contexts) return@synchronized
                    contexts[type] = value to sendByDefault
                }
            } else if (partType == PART_SABR_CONTEXT_SENDING_POLICY) {
                val r = ProtoReader(part)
                while (r.nextTag()) {
                    when (r.field) {
                        1 -> {
                            val type = r.readVarint().toInt()
                            contexts[type]?.let { contexts[type] = it.first to true }
                        }
                        2 -> {
                            val type = r.readVarint().toInt()
                            contexts[type]?.let { contexts[type] = it.first to false }
                        }
                        3 -> contexts.remove(r.readVarint().toInt())
                        else -> r.skip()
                    }
                }
            }
        }

        fun readRange(position: Long, length: Int, out: ByteArray, outOffset: Int): Int {
            if (length <= 0 || (format.contentLength > 0L && position >= format.contentLength)) return -1
            val targetLen = if (format.contentLength > 0L) {
                minOf(length.toLong(), format.contentLength - position).toInt()
            } else {
                length
            }
            readCached(position, out, outOffset, targetLen)?.let { return it }

            fetchForPosition(position)
            return readCached(position, out, outOffset, targetLen) ?: run {
                val firstMedia = maxOf(0L, format.indexEnd + 1L, format.initEnd + 1L)
                if (position <= firstMedia) {
                    TrackLog.w(TAG, "SABR readRange miss at pos=$position for $videoId itag=${format.itag} failed=$failed")
                }
                -1
            }
        }

        fun probeInit(): Boolean {
            if (failed) return false
            val initHeader = ByteArray(16)
            val initRead = runCatching { readRange(0L, 4, initHeader, 0) }.getOrDefault(-1)
            if (initRead <= 0 || failed) return false
            val firstMediaPos = maxOf(0L, format.indexEnd + 1L, format.initEnd + 1L)
            if (firstMediaPos > 0L) {
                val mediaProbe = ByteArray(4)
                val mediaRead = runCatching { readRange(firstMediaPos, 1, mediaProbe, 0) }.getOrDefault(-1)
                if (mediaRead <= 0 || failed) return false
            }
            return true
        }

        private fun markIndexUnavailableAndFillGap() {
            indexUnavailable = true
            val start = format.indexStart
            val end = format.indexEnd
            val gapLen = (end - start + 1).toInt()
            if (start <= 0L || end < start || gapLen < 8 || gapLen > 256 * 1024) return
            if (!format.mimeType.contains("mp4", ignoreCase = true)) return
            val existing = readContiguousIfCached(start, gapLen)
            if (existing != null) return
            // Keep ISO BMFF byte offsets aligned when SABR omits `sidx`: a valid `free` box lets
            // Media3 walk cleanly from `moov` right into the first `moof` at `indexEnd + 1`.
            val placeholder = ByteArray(gapLen)
            placeholder[0] = ((gapLen ushr 24) and 0xFF).toByte()
            placeholder[1] = ((gapLen ushr 16) and 0xFF).toByte()
            placeholder[2] = ((gapLen ushr 8) and 0xFF).toByte()
            placeholder[3] = (gapLen and 0xFF).toByte()
            placeholder[4] = 'f'.code.toByte()
            placeholder[5] = 'r'.code.toByte()
            placeholder[6] = 'e'.code.toByte()
            placeholder[7] = 'e'.code.toByte()
            putChunk(start, placeholder)
        }

        fun warmInit() {
            readRange(0L, 1, ByteArray(1), 0)
            val firstMediaPos = maxOf(0L, format.indexEnd + 1L, format.initEnd + 1L)
            if (firstMediaPos > 0L && !failed) {
                try { readRange(firstMediaPos, 1, ByteArray(1), 0) } catch (_: Throwable) {}
            }
        }

        fun startPrefetch() {
            if (prefetchStarted || failed) return
            prefetchStarted = true
            prefetchScope.launch {
                try { warmInit() } catch (_: Throwable) {}
            }
        }

        fun closeStream() {
            synchronized(streamLock) {
                activeStream?.closeQuietly()
                activeStream = null
            }
        }

        internal fun releaseChunks(keepInit: Boolean = false) {
            synchronized(chunkLock) {
                if (keepInit && chunks.containsKey(0L)) {
                    val init = chunks[0L]
                    chunks.clear()
                    if (init != null) {
                        chunks[0L] = init
                        cachedTotalBytes = init.size.toLong()
                    } else {
                        cachedTotalBytes = 0L
                    }
                } else {
                    chunks.clear()
                    cachedTotalBytes = 0L
                }
            }
            if (!keepInit) {
                synchronized(discoveredSegments) { discoveredSegments.clear() }
                segments = emptyList()
            }
        }

        internal fun releaseAll() {
            closeStream()
            releaseChunks(keepInit = false)
        }

        internal fun currentCachedBytes(): Long = synchronized(chunkLock) { cachedTotalBytes }

        private fun hasCachedByte(position: Long): Boolean = synchronized(chunkLock) {
            for ((start, data) in chunks) {
                if (position >= start && position < start + data.size) return true
            }
            return false
        }

        private fun readCached(position: Long, out: ByteArray, outOffset: Int, len: Int): Int? = synchronized(chunkLock) {
            for ((start, data) in chunks) {
                val end = start + data.size
                if (position >= start && position < end) {
                    val offsetInChunk = (position - start).toInt()
                    val available = minOf(len, data.size - offsetInChunk)
                    System.arraycopy(data, offsetInChunk, out, outOffset, available)
                    return available
                }
            }
            null
        }

        private fun putChunk(start: Long, bytes: ByteArray) {
            if (bytes.isEmpty()) return
            synchronized(chunkLock) {
                val existing = chunks[start]
                if (existing != null && existing.size >= bytes.size) return
                existing?.let { cachedTotalBytes -= it.size }
                chunks[start] = bytes
                cachedTotalBytes += bytes.size
                while (cachedTotalBytes > MAX_CACHE_BYTES && chunks.size > 2) {
                    val firstKey = chunks.keys.firstOrNull() ?: break
                    // Keep offset 0 (init header) hot for quick restarts/seeks
                    val victimKey = if (firstKey == 0L && chunks.size > 2) {
                        chunks.keys.drop(1).firstOrNull() ?: break
                    } else {
                        firstKey
                    }
                    chunks.remove(victimKey)?.let { cachedTotalBytes -= it.size }
                }
            }
            trimGlobalCache(protect = this)
        }

        private fun tryParseSegmentsIfNeeded() {
            if (segments.isNotEmpty()) return
            if (format.indexEnd <= format.indexStart || format.indexStart <= 0L) return
            val indexBytes = readContiguousIfCached(format.indexStart, (format.indexEnd - format.indexStart + 1).toInt())
                ?: return
            val parsed = if (format.mimeType.contains("mp4", ignoreCase = true)) {
                parseSidx(indexBytes, format.indexEnd + 1)
            } else {
                val initBytes = if (format.initEnd >= format.initStart) {
                    readContiguousIfCached(format.initStart, (format.initEnd - format.initStart + 1).toInt())
                } else {
                    null
                }
                parseWebmCues(initBytes, indexBytes, format.indexStart, format.contentLength, format.approxDurationMs)
            }
            if (parsed.isNotEmpty()) {
                segments = parsed
                TrackLog.d(TAG, "parsed ${parsed.size} segments for ${format.itag} (${format.mimeType})")
            }
        }

        private fun readContiguousIfCached(start: Long, len: Int): ByteArray? = synchronized(chunkLock) {
            val out = ByteArray(len)
            var filled = 0
            while (filled < len) {
                val pos = start + filled
                val hit = chunks.entries.firstOrNull { (k, v) -> pos >= k && pos < k + v.size }
                    ?: return@synchronized null
                val off = (pos - hit.key).toInt()
                val copy = minOf(len - filled, hit.value.size - off)
                System.arraycopy(hit.value, off, out, filled, copy)
                filled += copy
            }
            out
        }

        private fun fetchForPosition(position: Long) {
            synchronized(streamLock) {
                if (failed || hasCachedByte(position)) return
                tryParseSegmentsIfNeeded()
                val inDeclaredIndex = format.indexEnd >= format.indexStart &&
                    format.indexStart > 0L &&
                    position in format.indexStart..format.indexEnd
                if (inDeclaredIndex && indexUnavailable) return

                val fetchDeadlineMs = System.currentTimeMillis() + FETCH_DEADLINE_MS

                // 1. Reuse active streaming UMP connection if position is sequential / nearby forward.
                activeStream?.let { live ->
                    val nearInit = position <= maxOf(format.indexEnd + 65_536L, 262_144L)
                    val aheadWithinWindow = !live.eof &&
                        position >= live.requestStartByte &&
                        position <= live.cursorHint + 1024L * 1024L
                    if (!live.eof && (nearInit || aheadWithinWindow)) {
                        val reuseDeadlineMs = System.currentTimeMillis() + REUSE_READ_BUDGET_MS
                        try {
                            while (!live.eof && !failed && System.currentTimeMillis() < reuseDeadlineMs) {
                                val ok = readNextUmpPart(live)
                                tryParseSegmentsIfNeeded()
                                if (hasCachedByte(position)) return
                                if (!ok) break
                            }
                            if (inDeclaredIndex && live.eof && live.cursorHint > format.indexEnd &&
                                !hasCachedByte(position)
                            ) {
                                markIndexUnavailableAndFillGap()
                                live.closeQuietly()
                                activeStream = null
                                return
                            }
                        } catch (e: IOException) {
                            live.closeQuietly()
                            activeStream = null
                            if (e is InterruptedIOException && Thread.currentThread().isInterrupted) throw e
                            TrackLog.d(TAG, "SABR active stream closed at pos=$position (${e.message}), reopening")
                        }
                    }
                    live.closeQuietly()
                    activeStream = null
                }

                // 2. Otherwise open a fresh SABR POST starting at target segment, returning as soon
                // as the requested byte arrives (without buffering the entire HTTP body first!).
                var lastError: IOException? = null
                for (attempt in 0 until 3) {
                    if (failed || hasCachedByte(position)) return
                    if (attempt > 0 && System.currentTimeMillis() >= fetchDeadlineMs) break
                    tryParseSegmentsIfNeeded()
                    val activeSegs = if (segments.isNotEmpty()) {
                        segments
                    } else {
                        synchronized(discoveredSegments) { discoveredSegments.values.sortedBy { it.startByte } }
                    }

                    val targetSeg = activeSegs.firstOrNull { position >= it.startByte && position <= it.endByte }
                        ?: if (activeSegs.isNotEmpty() && position > activeSegs.last().endByte) {
                            activeSegs.last()
                        } else {
                            null
                        }

                    val pastLastSeg = targetSeg != null && position > targetSeg.endByte
                    val targetTimeMs = if (pastLastSeg) {
                        targetSeg.startMs + targetSeg.durationMs
                    } else {
                        targetSeg?.startMs ?: 0L
                    }
                    val reqStartByte = if (pastLastSeg) {
                        targetSeg.endByte + 1L
                    } else {
                        targetSeg?.startByte ?: 0L
                    }
                    val syntheticPrevEndMs = if (pastLastSeg) {
                        targetTimeMs
                    } else {
                        targetSeg?.takeIf { it.index > 1 }?.startMs ?: 0L
                    }
                    val syntheticPrevSegEnd = if (pastLastSeg) {
                        targetSeg.index
                    } else {
                        targetSeg?.takeIf { it.index > 1 }?.let { it.index - 1 } ?: 0
                    }

                    val body = encodeAbrRequest(
                        playerTimeMs = targetTimeMs,
                        syntheticBufferedEndMs = syntheticPrevEndMs,
                        syntheticBufferedEndSeg = syntheticPrevSegEnd,
                        includeInitFormatId = hasCachedByte(0L),
                    )

                    val rn = requestCounter.incrementAndGet()
                    val url = activeAbrUrl.toHttpUrlOrNull()?.newBuilder()
                        ?.apply {
                            setQueryParameter("rn", rn.toString())
                        }?.build()?.toString() ?: activeAbrUrl

                    val req = Request.Builder()
                        .url(url)
                        .post(body.toRequestBody(PROTOBUF_MEDIA_TYPE))
                        .header("User-Agent", clientType.userAgent)
                        .apply {
                            if (clientType.isWebClient || clientType.clientName.startsWith("TVHTML5")) {
                                val origin = if (clientType == MorpheClientType.MWEB) {
                                    "https://m.youtube.com"
                                } else {
                                    "https://www.youtube.com"
                                }
                                header("Origin", origin)
                                header("Referer", "$origin/")
                            }
                        }
                        .build()

                    backoffMs = 0L
                    try {
                        activeStream?.closeQuietly()
                        activeStream = null
                        val response = sabrClient.newCall(req).execute()
                        if (!response.isSuccessful) {
                            val code = response.code
                            response.close()
                            TrackLog.w(TAG, "SABR POST HTTP $code for $videoId itag=${format.itag}")
                            if (code in setOf(403, 404, 410)) failed = true
                            throw IOException("SABR HTTP $code")
                        }
                        val opened = try {
                            val stream = response.body.byteStream()
                            val initMediaCursor = maxOf(0L, format.indexEnd + 1L, format.initEnd + 1L, reqStartByte)
                            ActiveUmpStream(response, stream, reqStartByte, initMediaCursor)
                        } catch (t: Throwable) {
                            try { response.close() } catch (_: Throwable) {}
                            throw t
                        }
                        activeStream = opened
                        val sawMediaBefore = opened.cursorHint
                        while (!opened.eof && !failed && System.currentTimeMillis() < fetchDeadlineMs) {
                            val ok = readNextUmpPart(opened)
                            tryParseSegmentsIfNeeded()
                            if (hasCachedByte(position)) {
                                consecutiveBackoffOnlyResponses = 0
                                return
                            }
                            if (!ok) break
                        }
                        val receivedMedia = opened.cursorHint > sawMediaBefore || opened.activeHeaders.isNotEmpty()
                        if (receivedMedia) {
                            consecutiveBackoffOnlyResponses = 0
                        } else if (backoffMs > 0L) {
                            // Mirror Morphe SabrStallDetector: fail fast instead of spinning when
                            // YouTube sends consecutive backoff-only responses with no media.
                            if (++consecutiveBackoffOnlyResponses >= MAX_CONSECUTIVE_BACKOFF_ONLY_RESPONSES) {
                                TrackLog.w(TAG, "SABR stalled after $consecutiveBackoffOnlyResponses backoff-only responses for $videoId itag=${format.itag}")
                                failed = true
                            }
                        }
                        val skippedDeclaredIndex = inDeclaredIndex && opened.cursorHint > format.indexEnd &&
                            !hasCachedByte(position)
                        opened.closeQuietly()
                        if (activeStream === opened) activeStream = null
                        if (failed) return
                        if (skippedDeclaredIndex) {
                            markIndexUnavailableAndFillGap()
                            return
                        }
                        val wait = backoffMs.coerceIn(0L, 400L)
                        if (wait > 0L) sleepInterruptibly(wait)
                    } catch (e: IOException) {
                        activeStream?.closeQuietly()
                        activeStream = null
                        if (e is InterruptedIOException && Thread.currentThread().isInterrupted) throw e
                        if (failed) throw e
                        lastError = e
                        if (attempt < 2) {
                            TrackLog.d(TAG, "SABR POST attempt ${attempt + 1} failed (${e.message}), retrying")
                            sleepInterruptibly(backoffMs.coerceIn(100L, 400L))
                        }
                    }
                }

                if (!hasCachedByte(position) && !failed) {
                    if (inDeclaredIndex) {
                        markIndexUnavailableAndFillGap()
                        TrackLog.d(TAG, "SABR indexRange [$position] missing after UMP response")
                    } else if (lastError != null) {
                        throw lastError
                    }
                }
            }
        }

        private fun encodeAbrRequest(
            playerTimeMs: Long,
            syntheticBufferedEndMs: Long,
            syntheticBufferedEndSeg: Int,
            includeInitFormatId: Boolean,
        ): ByteArray {
            val formatMsg = ProtoWriter().apply {
                writeInt32(1, format.itag)
                writeUInt64(2, format.lastModified)
                format.xtags?.takeIf { it.isNotBlank() }?.let { writeString(3, it) }
            }.toByteArray()

            val abrState = ProtoWriter().apply {
                writeInt64(23, 8_000_000L) // bandwidth_estimate_bytes_per_sec
                writeInt64(28, playerTimeMs) // player_time_ms
                writeInt32(34, 1) // visibility
                writeFloat(35, 1.0f) // playback_rate
                writeInt32(40, if (isAudio) 1 else 2) // enabled_track_types_bitfield
            }.toByteArray()

            val clientInfo = ProtoWriter().apply {
                writeInt32(16, clientType.id)
                writeString(17, clientType.clientVersion)
                if (clientType.deviceMake.isNotBlank()) writeString(12, clientType.deviceMake)
                if (clientType.deviceModel.isNotBlank()) writeString(13, clientType.deviceModel)
                if (!visitorData.isNullOrBlank()) writeString(14, visitorData)
                if (clientType.osName.isNotBlank()) writeString(18, clientType.osName)
                if (clientType.osVersion.isNotBlank()) writeString(19, clientType.osVersion)
                if (hl.isNotBlank()) writeString(21, hl)
                if (gl.isNotBlank()) writeString(22, gl)
            }.toByteArray()

            val (ctxMsgs, unsent) = sabrContextsToSend()
            val streamerContext = ProtoWriter().apply {
                writeBytes(1, clientInfo)
                poToken?.let { writeBytes(2, it) }
                playbackCookie?.let { writeBytes(3, it) }
                for (ctx in ctxMsgs) writeBytes(5, ctx)
                for (u in unsent) writeInt32(6, u)
            }.toByteArray()

            return ProtoWriter().apply {
                writeBytes(1, abrState)
                if (includeInitFormatId) {
                    writeBytes(2, formatMsg)
                }
                if (syntheticBufferedEndSeg >= 1) {
                    val tr = ProtoWriter().apply {
                        writeInt64(1, 0L)
                        writeInt64(2, syntheticBufferedEndMs)
                        writeInt32(3, 1000)
                    }.toByteArray()
                    val br = ProtoWriter().apply {
                        writeBytes(1, formatMsg)
                        writeInt64(2, 0L)
                        writeInt64(3, syntheticBufferedEndMs)
                        writeInt32(4, 1)
                        writeInt32(5, syntheticBufferedEndSeg)
                        writeBytes(6, tr)
                    }.toByteArray()
                    writeBytes(3, br)
                }
                ustreamerConfig?.let { writeBytes(5, it) }
                if (isAudio) {
                    writeBytes(16, formatMsg)
                } else {
                    writeBytes(17, formatMsg)
                }
                writeBytes(19, streamerContext)
            }.toByteArray()
        }

        private class MediaHeaderInfo(
            val headerId: Int,
            val itag: Int,
            val isInitSeg: Boolean,
            val sequenceNumber: Int,
            val startRange: Long?,
            val startMs: Long,
            val durationMs: Long,
        )

        private fun readNextUmpPart(live: ActiveUmpStream): Boolean {
            val input = live.input
            val partType = readUmpVarInt(input) ?: run {
                live.eof = true
                return false
            }
            val partSize = readUmpVarInt(input)?.toInt() ?: run {
                live.eof = true
                return false
            }
            if (partSize < 0) {
                live.eof = true
                return false
            }

            when (partType) {
                PART_MEDIA_HEADER -> {
                    val payload = readExact(input, partSize) ?: run { live.eof = true; return false }
                    val mh = parseMediaHeader(payload)
                    if (mh != null && mh.itag == format.itag) {
                        live.activeHeaders[mh.headerId] = mh
                        val resolvedStart = mh.startRange ?: run {
                            if (mh.isInitSeg) 0L
                            else segments.firstOrNull { it.index == mh.sequenceNumber }?.startByte
                                ?: synchronized(discoveredSegments) { discoveredSegments[mh.sequenceNumber]?.startByte }
                                ?: if (mh.sequenceNumber <= 1 && format.indexEnd >= 0) format.indexEnd + 1 else live.nextSeqCursor
                        }
                        live.mediaWriteOffsets[mh.headerId] = resolvedStart
                        if (!mh.isInitSeg) {
                            live.headerStartOffsets[mh.headerId] = resolvedStart
                            if (resolvedStart > live.nextSeqCursor) live.nextSeqCursor = resolvedStart
                        }
                    }
                }
                PART_MEDIA -> {
                    if (partSize <= 1) {
                        skipExact(input, partSize)
                        return true
                    }
                    val idPair = readUmpVarIntWithSize(input) ?: run { live.eof = true; return false }
                    val headerId = idPair.first.toInt()
                    val payloadLen = (partSize - idPair.second).coerceAtLeast(0)
                    val bytes = readExact(input, payloadLen) ?: run { live.eof = true; return false }
                    val writeOffset = live.mediaWriteOffsets[headerId]
                    if (writeOffset != null && bytes.isNotEmpty()) {
                        putChunk(writeOffset, bytes)
                        val nextOffset = writeOffset + bytes.size
                        live.mediaWriteOffsets[headerId] = nextOffset
                        if (nextOffset > live.cursorHint) live.cursorHint = nextOffset
                        if (live.activeHeaders[headerId]?.isInitSeg != true && nextOffset > live.nextSeqCursor) {
                            live.nextSeqCursor = nextOffset
                        }
                    }
                }
                PART_MEDIA_END -> {
                    val payload = readExact(input, partSize) ?: run { live.eof = true; return false }
                    val headerId = readUmpVarInt(payload.inputStream())?.toInt()
                    if (headerId != null) {
                        val endOffset = live.mediaWriteOffsets.remove(headerId)
                        val startOffset = live.headerStartOffsets.remove(headerId)
                        val mh = live.activeHeaders.remove(headerId)
                        if (mh != null && !mh.isInitSeg && mh.sequenceNumber > 0 &&
                            startOffset != null && endOffset != null && endOffset > startOffset
                        ) {
                            synchronized(discoveredSegments) {
                                discoveredSegments[mh.sequenceNumber] = SegmentEntry(
                                    index = mh.sequenceNumber,
                                    startByte = startOffset,
                                    endByte = endOffset - 1,
                                    startMs = mh.startMs,
                                    durationMs = mh.durationMs.takeIf { it > 0L }
                                        ?: if (isAudio) 10_000L else 5_000L,
                                )
                            }
                        }
                    }
                }
                PART_NEXT_REQUEST_POLICY -> {
                    val payload = readExact(input, partSize) ?: run { live.eof = true; return false }
                    val r = ProtoReader(payload)
                    while (r.nextTag()) {
                        when (r.field) {
                            4 -> backoffMs = maxOf(backoffMs, r.readVarint())
                            7 -> playbackCookie = r.readBytes()
                            8 -> backoffMs = maxOf(backoffMs, r.readVarint())
                            else -> r.skip()
                        }
                    }
                }
                PART_SABR_REDIRECT -> {
                    val payload = readExact(input, partSize) ?: run { live.eof = true; return false }
                    val r = ProtoReader(payload)
                    while (r.nextTag()) {
                        if (r.field == 1) {
                            val nextUrl = r.readBytes().toString(Charsets.UTF_8)
                            if (nextUrl.startsWith("http")) activeAbrUrl = nextUrl
                        } else {
                            r.skip()
                        }
                    }
                }
                PART_SABR_ERROR -> {
                    val payload = readExact(input, partSize) ?: run { live.eof = true; return false }
                    TrackLog.w(TAG, "SABR_ERROR (${payload.size}B) for $videoId itag=${format.itag}")
                    failed = true
                    live.eof = true
                    return false
                }
                PART_SABR_CONTEXT_UPDATE, PART_SABR_CONTEXT_SENDING_POLICY -> {
                    val payload = readExact(input, partSize) ?: run { live.eof = true; return false }
                    updateContextPart(partType, payload)
                }
                PART_STREAM_PROTECTION_STATUS -> {
                    val payload = readExact(input, partSize) ?: run { live.eof = true; return false }
                    val r = ProtoReader(payload)
                    while (r.nextTag()) {
                        if (r.field == 1) {
                            val st = r.readVarint().toInt()
                            if (st == 3) {
                                TrackLog.w(TAG, "SABR stream protection ATTESTATION_REQUIRED for $videoId")
                                failed = true
                            }
                        } else {
                            r.skip()
                        }
                    }
                }
                else -> skipExact(input, partSize)
            }
            return true
        }

        private fun parseMediaHeader(bytes: ByteArray): MediaHeaderInfo? {
            val r = ProtoReader(bytes)
            var headerId = -1
            var itag = -1
            var isInit = false
            var seq = 0
            var startRange: Long? = null
            var startMs = 0L
            var durationMs = 0L
            while (r.nextTag()) {
                when (r.field) {
                    1 -> headerId = r.readVarint().toInt()
                    3 -> itag = r.readVarint().toInt()
                    6 -> startRange = r.readVarint()
                    8 -> isInit = r.readVarint() != 0L
                    9 -> seq = r.readVarint().toInt()
                    11 -> startMs = r.readVarint()
                    12 -> durationMs = r.readVarint()
                    else -> r.skip()
                }
            }
            if (headerId < 0 || itag <= 0) return null
            return MediaHeaderInfo(headerId, itag, isInit, seq, startRange, startMs, durationMs)
        }
    }

    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val MAX_CACHE_BYTES = 6L * 1024 * 1024
    private const val MAX_CONSECUTIVE_BACKOFF_ONLY_RESPONSES = 5
    private const val MAX_GLOBAL_CACHE_BYTES = 24L * 1024 * 1024
    private const val MAX_HANDLES = 12

    private val handles = object : LinkedHashMap<String, StreamHandle>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StreamHandle>?): Boolean {
            if (size > MAX_HANDLES) {
                eldest?.value?.releaseAll()
                return true
            }
            return false
        }
    }

    fun register(handle: StreamHandle): String {
        synchronized(handles) {
            handles[handle.id] = handle
        }
        trimGlobalCache(protect = handle)
        return handle.buildUri()
    }

    fun createId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    fun isSabrUri(uri: String): Boolean = uri.startsWith("sabr://", ignoreCase = true)

    fun handleForUri(uri: String): StreamHandle? {
        if (!isSabrUri(uri)) return null
        val host = uri.removePrefix("sabr://").substringBefore('/').substringBefore('?')
        return synchronized(handles) { handles[host] }
    }

    fun trimGlobalCache(protect: StreamHandle? = null, maxBytes: Long = MAX_GLOBAL_CACHE_BYTES) {
        val snapshot = synchronized(handles) { handles.values.toList() }
        var total = 0L
        for (h in snapshot) total += h.currentCachedBytes()
        if (total <= maxBytes) return
        for (h in snapshot) {
            if (total <= maxBytes) break
            if (h === protect) continue
            val before = h.currentCachedBytes()
            if (before > 0L) {
                h.releaseChunks(keepInit = false)
                total -= before
            }
        }
        if (total > maxBytes && protect != null) {
            protect.releaseChunks(keepInit = true)
        }
    }

    fun trimMemory(aggressive: Boolean = false) {
        if (aggressive) {
            val snapshot = synchronized(handles) { handles.values.toList() }
            for (h in snapshot) h.releaseChunks(keepInit = true)
        } else {
            trimGlobalCache(maxBytes = MAX_GLOBAL_CACHE_BYTES / 2)
        }
    }

    fun clearAll() {
        synchronized(handles) {
            handles.values.forEach { it.releaseAll() }
            handles.clear()
        }
    }

    /** Parses ISO BMFF `sidx` (Segment Index Box) into exact byte/time segment mappings. */
    internal fun parseSidx(sidxBytes: ByteArray, firstMediaOffset: Long): List<SegmentEntry> {
        if (sidxBytes.size < 32) return emptyList()
        val buf = ByteBuffer.wrap(sidxBytes).order(ByteOrder.BIG_ENDIAN)
        // Find "sidx" box header
        var sidxStart = -1
        for (i in 4..sidxBytes.size - 24) {
            if (sidxBytes[i] == 's'.code.toByte() &&
                sidxBytes[i + 1] == 'i'.code.toByte() &&
                sidxBytes[i + 2] == 'd'.code.toByte() &&
                sidxBytes[i + 3] == 'x'.code.toByte()
            ) {
                sidxStart = i - 4
                break
            }
        }
        if (sidxStart < 0 || sidxStart + 32 > sidxBytes.size) return emptyList()
        buf.position(sidxStart + 8)
        val versionAndFlags = buf.int
        val version = (versionAndFlags ushr 24) and 0xFF
        buf.int // reference_ID
        val timescale = buf.int.toLong() and 0xFFFFFFFFL
        if (timescale <= 0L) return emptyList()
        val earliestPts: Long
        val firstOffset: Long
        if (version == 0) {
            earliestPts = buf.int.toLong() and 0xFFFFFFFFL
            firstOffset = buf.int.toLong() and 0xFFFFFFFFL
        } else {
            earliestPts = buf.long
            firstOffset = buf.long
        }
        buf.short // reserved
        val count = buf.short.toInt() and 0xFFFF
        if (count <= 0 || buf.remaining() < count * 12) return emptyList()

        val out = ArrayList<SegmentEntry>(count)
        var curByte = firstMediaOffset + firstOffset
        var curPts = earliestPts
        for (idx in 1..count) {
            val refWord = buf.int.toLong() and 0xFFFFFFFFL
            val subDuration = buf.int.toLong() and 0xFFFFFFFFL
            buf.int // sap flags
            val size = refWord and 0x7FFFFFFFL
            val startMs = (curPts * 1000L) / timescale
            val durMs = (subDuration * 1000L) / timescale
            out += SegmentEntry(
                index = idx,
                startByte = curByte,
                endByte = curByte + size - 1,
                startMs = startMs,
                durationMs = durMs,
            )
            curByte += size
            curPts += subDuration
        }
        return out
    }

    /** Parses WebM EBML `Cues` (`0x1C53BB6B`) clusters into byte/time segment entries. */
    internal fun parseWebmCues(
        initBytes: ByteArray?,
        cuesBytes: ByteArray,
        cuesStartOffset: Long,
        totalLength: Long,
        approxDurationMs: Long,
    ): List<SegmentEntry> {
        // Compute Segment data start offset from init header (`Segment` ID 0x18538067).
        var segmentPayloadStart = 0L
        if (initBytes != null) {
            for (i in 0 until initBytes.size - 4) {
                if (initBytes[i] == 0x18.toByte() && initBytes[i + 1] == 0x53.toByte() &&
                    initBytes[i + 2] == 0x80.toByte() && initBytes[i + 3] == 0x67.toByte()
                ) {
                    var pos = i + 4
                    val vintSize = readEbmlVintWidth(initBytes, pos)
                    segmentPayloadStart = (pos + vintSize).toLong()
                    break
                }
            }
        }
        if (segmentPayloadStart == 0L) {
            // Fallback: YouTube WebM CueClusterPositions are relative to Segment payload after init header.
            segmentPayloadStart = cuesStartOffset
        }

        // Skip the outer Cues element header (`1C 53 BB 6B` + size VINT) so byte `0xBB` inside
        // the `Cues` element ID is never mistaken for a `CuePoint` (`0xBB`).
        var p = 0
        for (i in 0 until cuesBytes.size - 4) {
            if (cuesBytes[i] == 0x1C.toByte() && cuesBytes[i + 1] == 0x53.toByte() &&
                cuesBytes[i + 2] == 0xBB.toByte() && cuesBytes[i + 3] == 0x6B.toByte()
            ) {
                val cuesLen = readEbmlVint(cuesBytes, i + 4)
                if (cuesLen != null) p = cuesLen.nextPos
                break
            }
        }
        // Scan Cues for CuePoint (0xBB) -> CueTime (0xB3) & CueClusterPosition (0xF1).
        val rawPoints = ArrayList<Pair<Long, Long>>() // timeMs to absByteStart
        while (p < cuesBytes.size - 4) {
            if ((cuesBytes[p].toInt() and 0xFF) == 0xBB) {
                val lenRes = readEbmlVint(cuesBytes, p + 1) ?: break
                val pointEnd = minOf(cuesBytes.size, lenRes.nextPos + lenRes.value.toInt())
                var q = lenRes.nextPos
                var cueTime = -1L
                var cueClusterPos = -1L
                while (q < pointEnd) {
                    val b = cuesBytes[q].toInt() and 0xFF
                    when (b) {
                        0xB3 -> { // CueTime
                            val l = readEbmlVint(cuesBytes, q + 1) ?: break
                            cueTime = readBigEndianUint(cuesBytes, l.nextPos, l.value.toInt())
                            q = l.nextPos + l.value.toInt()
                        }
                        0xB7 -> { // CueTrackPositions
                            val l = readEbmlVint(cuesBytes, q + 1) ?: break
                            val tpEnd = minOf(pointEnd, l.nextPos + l.value.toInt())
                            var t = l.nextPos
                            while (t < tpEnd) {
                                val tb = cuesBytes[t].toInt() and 0xFF
                                val tl = readEbmlVint(cuesBytes, t + 1) ?: break
                                if (tb == 0xF1) {
                                    cueClusterPos = readBigEndianUint(cuesBytes, tl.nextPos, tl.value.toInt())
                                }
                                t = tl.nextPos + tl.value.toInt()
                            }
                            q = tpEnd
                        }
                        else -> {
                            val l = readEbmlVint(cuesBytes, q + 1) ?: break
                            q = l.nextPos + l.value.toInt()
                        }
                    }
                }
                if (cueTime >= 0L && cueClusterPos >= 0L) {
                    rawPoints += cueTime to (segmentPayloadStart + cueClusterPos)
                }
                p = pointEnd
            } else {
                p++
            }
        }
        if (rawPoints.isEmpty()) return emptyList()
        return rawPoints.indices.map { i ->
            val (tMs, startB) = rawPoints[i]
            val nextStart = rawPoints.getOrNull(i + 1)?.second ?: totalLength
            val nextTime = rawPoints.getOrNull(i + 1)?.first ?: approxDurationMs.coerceAtLeast(tMs + 5000L)
            SegmentEntry(
                index = i + 1,
                startByte = startB,
                endByte = (nextStart - 1).coerceAtLeast(startB),
                startMs = tMs,
                durationMs = (nextTime - tMs).coerceAtLeast(1L),
            )
        }
    }

    private data class EbmlVint(val value: Long, val nextPos: Int)

    private fun readEbmlVintWidth(bytes: ByteArray, offset: Int): Int {
        if (offset >= bytes.size) return 0
        val first = bytes[offset].toInt() and 0xFF
        var width = 1
        var mask = 0x80
        while (width <= 8 && (first and mask) == 0) {
            mask = mask ushr 1
            width++
        }
        return width
    }

    private fun readEbmlVint(bytes: ByteArray, offset: Int): EbmlVint? {
        if (offset >= bytes.size) return null
        val first = bytes[offset].toInt() and 0xFF
        val width = readEbmlVintWidth(bytes, offset)
        if (width > 8 || offset + width > bytes.size) return null
        var value = (first and (0xFF ushr width)).toLong()
        for (i in 1 until width) {
            value = (value shl 8) or (bytes[offset + i].toLong() and 0xFFL)
        }
        return EbmlVint(value, offset + width)
    }

    private fun readBigEndianUint(bytes: ByteArray, offset: Int, len: Int): Long {
        if (len <= 0 || offset + len > bytes.size) return 0L
        var v = 0L
        for (i in 0 until len) v = (v shl 8) or (bytes[offset + i].toLong() and 0xFFL)
        return v
    }

    private fun sleepInterruptibly(ms: Long) {
        if (ms <= 0L) return
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("SABR retry interrupted")
        }
    }

    private fun readUmpVarInt(input: InputStream): Long? {
        val first = input.read()
        if (first < 0) return null
        return readUmpVarIntValue(input, first)
    }

    private fun readUmpVarIntWithSize(input: InputStream): Pair<Long, Int>? {
        val first = input.read()
        if (first < 0) return null
        val size = umpVarIntSize(first)
        val value = readUmpVarIntValue(input, first, size) ?: return null
        return value to size
    }

    private fun umpVarIntSize(first: Int): Int = when {
        first < 0x80 -> 1
        first < 0xC0 -> 2
        first < 0xE0 -> 3
        first < 0xF0 -> 4
        else -> 5
    }

    private fun readUmpVarIntValue(input: InputStream, first: Int, size: Int = umpVarIntSize(first)): Long? {
        if (size == 1) return first.toLong()
        val b1 = input.read()
        if (b1 < 0) return null
        if (size == 2) return (first and 0x3F).toLong() or (b1.toLong() shl 6)
        val b2 = input.read()
        if (b2 < 0) return null
        if (size == 3) return (first and 0x1F).toLong() or (b1.toLong() shl 5) or (b2.toLong() shl 13)
        val b3 = input.read()
        if (b3 < 0) return null
        if (size == 4) {
            return (first and 0x0F).toLong() or
                (b1.toLong() shl 4) or
                (b2.toLong() shl 12) or
                (b3.toLong() shl 20)
        }
        val b4 = input.read()
        if (b4 < 0) return null
        return b1.toLong() or (b2.toLong() shl 8) or (b3.toLong() shl 16) or (b4.toLong() shl 24)
    }

    private fun readExact(input: InputStream, count: Int): ByteArray? {
        val out = ByteArray(count)
        var off = 0
        while (off < count) {
            val r = input.read(out, off, count - off)
            if (r < 0) return null
            off += r
        }
        return out
    }

    private fun skipExact(input: InputStream, count: Int) {
        var rem = count.toLong()
        while (rem > 0) {
            val skipped = input.skip(rem)
            if (skipped > 0) {
                rem -= skipped
            } else {
                if (input.read() < 0) break
                rem--
            }
        }
    }

    private class ProtoWriter {
        private val out = ByteArrayOutputStream()

        fun writeInt32(field: Int, value: Int) {
            writeTag(field, 0)
            writeVarint(value.toLong())
        }

        fun writeInt64(field: Int, value: Long) {
            writeTag(field, 0)
            writeVarint(value)
        }

        fun writeUInt64(field: Int, value: Long) {
            writeTag(field, 0)
            writeVarint(value)
        }

        fun writeFloat(field: Int, value: Float) {
            writeTag(field, 5)
            val bits = java.lang.Float.floatToRawIntBits(value)
            out.write(bits and 0xFF)
            out.write((bits ushr 8) and 0xFF)
            out.write((bits ushr 16) and 0xFF)
            out.write((bits ushr 24) and 0xFF)
        }

        fun writeString(field: Int, value: String) {
            writeBytes(field, value.toByteArray(Charsets.UTF_8))
        }

        fun writeBytes(field: Int, bytes: ByteArray) {
            writeTag(field, 2)
            writeVarint(bytes.size.toLong())
            out.write(bytes)
        }

        private fun writeTag(field: Int, wireType: Int) = writeVarint(((field shl 3) or wireType).toLong())

        private fun writeVarint(value: Long) {
            var v = value
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    return
                }
                out.write(((v.toInt() and 0x7F) or 0x80))
                v = v ushr 7
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    private class ProtoReader(private val data: ByteArray) {
        private var pos = 0
        var field = 0
        private var wireType = 0

        fun nextTag(): Boolean {
            if (pos >= data.size) return false
            val tag = readVarint().toInt()
            if (tag == 0) return false
            field = tag ushr 3
            wireType = tag and 7
            return true
        }

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < data.size && shift < 64) {
                val b = data[pos++].toInt()
                result = result or ((b.toLong() and 0x7FL) shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            throw EOFException()
        }

        fun readBytes(): ByteArray {
            val len = readVarint().toInt().coerceAtLeast(0)
            val end = minOf(data.size, pos + len)
            val slice = data.copyOfRange(pos, end)
            pos = end
            return slice
        }

        fun skip() {
            when (wireType) {
                0 -> readVarint()
                1 -> pos = minOf(data.size, pos + 8)
                2 -> {
                    val len = readVarint().toInt().coerceAtLeast(0)
                    pos = minOf(data.size, pos + len)
                }
                5 -> pos = minOf(data.size, pos + 4)
            }
        }
    }
}
