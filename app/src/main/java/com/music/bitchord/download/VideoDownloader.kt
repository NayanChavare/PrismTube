package com.music.bitchord.download

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.music.bitchord.data.Http
import com.music.bitchord.data.innertube.MorpheStreamResolver
import com.music.bitchord.data.innertube.SabrProtocol
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * Downloads real offline video + audio streams (adaptive or progressive) and
 * muxes adaptive pairs locally into a single playable `.mp4` or `.webm` inside
 * PrismTube's private app storage.
 */
internal object VideoDownloader {

    private const val CHUNK_BYTES = 2L * 1024 * 1024
    private const val SABR_READ_BYTES = 256 * 1024
    private const val COPY_BUFFER_BYTES = 64 * 1024

    private val downloadClient by lazy {
        Http.client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun preferredMaxHeight(): Int = if (AppSettings.meteredConnection.value == true) {
        AppSettings.videoQualityCellular.value.maxHeight ?: 720
    } else {
        AppSettings.videoQualityWifi.value.maxHeight ?: 1080
    }

    private fun isManifestStream(stream: MorpheStreamResolver.VideoStream): Boolean =
        stream.isLive ||
            stream.mimeType.contains("mpegURL", ignoreCase = true) ||
            stream.mimeType.contains("dash", ignoreCase = true) ||
            ".m3u8" in stream.url ||
            ".mpd" in stream.url ||
            "/api/manifest/" in stream.url

    suspend fun resolveRoute(context: Context, song: Song): Downloads.Route? {
        val maxHeight = preferredMaxHeight()
        val stream = MorpheStreamResolver.extractVideo(song.videoId, maxHeight) ?: return null
        if (stream.isLive) error("Live videos can't be downloaded")
        if (isManifestStream(stream)) return null

        val isWebm = stream.mimeType.contains("webm", ignoreCase = true)
        val audioUrl = if (!isWebm) {
            runCatching {
                MorpheStreamResolver.extractAudio(
                    videoId = song.videoId,
                    maxKbps = 160,
                    requireM4a = true,
                    allowSabr = true,
                )?.url
            }.getOrNull() ?: stream.audioUrl
        } else {
            stream.audioUrl ?: runCatching {
                MorpheStreamResolver.extractAudio(
                    videoId = song.videoId,
                    maxKbps = 160,
                    allowSabr = true,
                )?.url
            }.getOrNull()
        }
        val extension = if (isWebm) "webm" else "mp4"
        val mimeType = if (extension == "webm") "video/webm" else "video/mp4"
        val badge = stream.height.takeIf { it > 0 }?.let { "${it}p" } ?: extension.uppercase()

        return Downloads.Route(
            extension = extension,
            mimeType = mimeType,
            describe = "video ${stream.height}p ${stream.mimeType}" + if (audioUrl != null) " + audio" else "",
            downloadFormat = badge,
            taggable = false,
            write = { sink, onProgress ->
                downloadAndWrite(
                    context = context,
                    videoId = song.videoId,
                    videoStream = stream,
                    audioUrl = audioUrl,
                    preferWebm = isWebm,
                    sink = sink,
                    onProgress = onProgress,
                )
            },
        )
    }

    private fun downloadAndWrite(
        context: Context,
        videoId: String,
        videoStream: MorpheStreamResolver.VideoStream,
        audioUrl: String?,
        preferWebm: Boolean,
        sink: OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ) {
        if (audioUrl.isNullOrBlank()) {
            // Progressive muxed video+audio stream — write straight into app storage.
            downloadToStream(videoStream.url, videoStream.headers, sink, onProgress = onProgress)
            return
        }

        val isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted }
        val tmpDir = File(context.cacheDir, "video_dl").apply { mkdirs() }
        pruneStaleTempFiles(tmpDir)
        val token = "${videoId}_${System.currentTimeMillis()}"
        val videoFile = File(tmpDir, "$token.video")
        val audioFile = File(tmpDir, "$token.audio")
        val muxedFile = File(tmpDir, "$token.muxed")
        try {
            var lastVideoTotal = 1L
            FileOutputStream(videoFile).use { out ->
                downloadToStream(videoStream.url, videoStream.headers, out, isCancelled) { w, t ->
                    if (t > 0L) lastVideoTotal = t
                    val frac = if (t > 0L) (w.toFloat() / t).coerceIn(0f, 1f) else 0f
                    onProgress((frac * 75f).toLong(), 100L)
                }
            }
            if (isCancelled()) throw CancellationException("Video download cancelled")
            FileOutputStream(audioFile).use { out ->
                downloadToStream(audioUrl, videoStream.headers, out, isCancelled) { w, t ->
                    val frac = if (t > 0L) (w.toFloat() / t).coerceIn(0f, 1f) else 0f
                    onProgress(75L + (frac * 15f).toLong(), 100L)
                }
            }
            if (isCancelled()) throw CancellationException("Video download cancelled")
            onProgress(92L, 100L)
            muxTracks(videoFile, audioFile, muxedFile, preferWebm, isCancelled)
            if (isCancelled()) throw CancellationException("Video download cancelled")
            onProgress(98L, 100L)
            muxedFile.inputStream().use { input ->
                val buf = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    if (isCancelled()) throw CancellationException("Video download cancelled")
                    val read = input.read(buf)
                    if (read <= 0) break
                    sink.write(buf, 0, read)
                }
            }
            val finalSize = maxOf(muxedFile.length(), lastVideoTotal)
            onProgress(finalSize, finalSize)
        } finally {
            videoFile.delete()
            audioFile.delete()
            muxedFile.delete()
        }
    }

    private fun pruneStaleTempFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)
        try {
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        } catch (_: Throwable) {}
    }

    private fun downloadToStream(
        url: String,
        headers: Map<String, String>,
        out: OutputStream,
        isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted },
        onProgress: (written: Long, total: Long) -> Unit,
    ) {
        if (SabrProtocol.isSabrUri(url)) {
            val handle = SabrProtocol.handleForUri(url)
                ?: throw IOException("SABR stream handle expired")
            val total = handle.format.contentLength
            val buf = ByteArray(SABR_READ_BYTES)
            var pos = 0L
            while (total <= 0L || pos < total) {
                if (isCancelled()) throw CancellationException("Video download cancelled")
                val read = handle.readRange(pos, buf.size, buf, 0)
                if (read <= 0) {
                    if (handle.failed) throw IOException("SABR stream failed while downloading")
                    break
                }
                out.write(buf, 0, read)
                pos += read
                onProgress(pos, if (total > 0L) total else -1L)
            }
            if (pos <= 0L) throw IOException("Downloaded empty SABR stream")
            return
        }

        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val clen = parsed?.getQueryParameter("clen")?.toLongOrNull()
        if (clen != null && clen > 0L) {
            var pos = 0L
            val buf = ByteArray(COPY_BUFFER_BYTES)
            while (pos < clen) {
                if (isCancelled()) throw CancellationException("Video download cancelled")
                val end = minOf(clen - 1L, pos + CHUNK_BYTES - 1L)
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=$pos-$end")
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                downloadClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("Download HTTP ${resp.code}")
                    val body = resp.body.byteStream()
                    while (true) {
                        if (isCancelled()) throw CancellationException("Video download cancelled")
                        val read = body.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        pos += read
                        onProgress(pos, clen)
                    }
                }
            }
            return
        }

        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        downloadClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Download HTTP ${resp.code}")
            val total = resp.body.contentLength()
            val body = resp.body.byteStream()
            val buf = ByteArray(COPY_BUFFER_BYTES)
            var pos = 0L
            while (true) {
                if (isCancelled()) throw CancellationException("Video download cancelled")
                val read = body.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
                pos += read
                onProgress(pos, total)
            }
        }
    }

    private fun muxTracks(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        preferWebm: Boolean,
        isCancelled: () -> Boolean,
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)
            val vTrack = findTrack(videoExtractor, "video/")
                ?: throw IOException("No video track found in downloaded stream")
            val aTrack = findTrack(audioExtractor, "audio/")
                ?: throw IOException("No audio track found in downloaded stream")
            videoExtractor.selectTrack(vTrack)
            audioExtractor.selectTrack(aTrack)
            val vFormat = videoExtractor.getTrackFormat(vTrack)
            val aFormat = audioExtractor.getTrackFormat(aTrack)
            val vMime = vFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val aMime = aFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val isWebmVideo = preferWebm ||
                vMime.contains("vp8", ignoreCase = true) ||
                vMime.contains("vp9", ignoreCase = true) ||
                vMime.contains("av01", ignoreCase = true)
            val isWebmAudio = aMime.contains("opus", ignoreCase = true) ||
                aMime.contains("vorbis", ignoreCase = true)
            // Never place H.264/HEVC/AV1 inside WebM (WebmWriter rejects it).
            // Only pick WebM when BOTH tracks are WebM-compatible.
            val format = if (isWebmVideo && isWebmAudio) {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
            } else {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            val activeMuxer = MediaMuxer(outputFile.absolutePath, format)
            muxer = activeMuxer
            val outVideoTrack = activeMuxer.addTrack(vFormat)
            val outAudioTrack = activeMuxer.addTrack(aFormat)
            activeMuxer.start()

            copyTrackSamples(videoExtractor, activeMuxer, outVideoTrack, vFormat, isCancelled)
            copyTrackSamples(audioExtractor, activeMuxer, outAudioTrack, aFormat, isCancelled)
            activeMuxer.stop()
        } finally {
            try { videoExtractor.release() } catch (_: Throwable) {}
            try { audioExtractor.release() } catch (_: Throwable) {}
            try { muxer?.release() } catch (_: Throwable) {}
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return null
    }

    private fun copyTrackSamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        outTrackIndex: Int,
        format: MediaFormat,
        isCancelled: () -> Boolean,
    ) {
        val initialCapacity = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            maxOf(format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), 512 * 1024)
        } else {
            2 * 1024 * 1024
        }
        var buffer = ByteBuffer.allocateDirect(initialCapacity)
        val info = MediaCodec.BufferInfo()
        while (true) {
            if (isCancelled()) throw CancellationException("Video download cancelled")
            var sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            if (sampleSize > buffer.capacity()) {
                buffer = ByteBuffer.allocateDirect(sampleSize * 2)
                sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
            }
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(outTrackIndex, buffer, info)
            if (!extractor.advance()) break
        }
    }
}
