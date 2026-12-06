package com.music.bitchord.data.innertube

import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LiveDashProtocolTest {

    @Test
    fun buildDynamicMpd_escapesUrlsAndIncludesAudioVideoRepresentations() {
        val audio = MorpheStreamResolver.MorpheFormat(
            itag = 140,
            url = "https://rr1---sn.googlevideo.com/videoplayback?source=yt_live_broadcast&itag=140&sq=99",
            mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
            bitrate = 128_000,
            width = 0,
            height = 0,
            contentLength = 0,
            approxDurationMs = 0,
            lastModified = 0,
            initStart = 0,
            initEnd = -1,
            indexStart = 0,
            indexEnd = -1,
            loudnessDb = -5.2,
            audioTrackId = null,
            audioTrackName = null,
            audioIsDefault = true,
            xtags = null,
            targetDurationSec = 5,
            maxDvrDurationSec = 3600,
        )
        val video = audio.copy(
            itag = 137,
            url = "https://rr1---sn.googlevideo.com/videoplayback?source=yt_live_broadcast&itag=137",
            mimeType = "video/mp4; codecs=\"avc1.640028\"",
            bitrate = 2_400_000,
            width = 1920,
            height = 1080,
        )

        val xml = LiveDashProtocol.buildDynamicMpd(
            audioFormats = listOf(audio),
            videoFormats = listOf(video),
            segDurMs = 5_000L,
            startNumber = 12340L,
            presentationTimeOffsetMs = 61_700_000L,
            availabilityStartTimeMs = 1_765_040_000_000L,
            timeShiftBufferDepthSec = 300,
        )

        assertTrue(xml.contains("""type="dynamic""""))
        assertTrue(xml.contains("""startNumber="12340""""))
        assertTrue(xml.contains("""presentationTimeOffset="61700000""""))
        assertTrue(xml.contains("""duration="5000""""))
        assertTrue(xml.contains("""mimeType="audio/mp4""""))
        assertTrue(xml.contains("""mimeType="video/mp4""""))
        assertTrue(xml.contains("""codecs="mp4a.40.2""""))
        assertTrue(xml.contains("""codecs="avc1.640028""""))
        assertTrue(xml.contains("""&amp;itag=140&amp;sq=${'$'}Number${'$'}"""))
        assertTrue(xml.contains("""&amp;itag=137&amp;sq=${'$'}Number${'$'}"""))
    }

    @Test
    fun extractMp4SegmentStartMs_readsMdhdAndTfdtV1() {
        val mdhd = box("mdhd", ByteBuffer.allocate(36).apply {
            put(1) // version 1
            put(byteArrayOf(0, 0, 0))
            putLong(0L) // creationTime
            putLong(0L) // modificationTime
            putInt(48_000) // timescale
            putLong(0L) // duration
        }.array())
        val mdia = box("mdia", mdhd)
        val trak = box("trak", mdia)
        val moov = box("moov", trak)

        val tfdt = box("tfdt", ByteBuffer.allocate(12).apply {
            put(1) // version 1
            put(byteArrayOf(0, 0, 0))
            putLong(48_000L * 61_700L) // baseMediaDecodeTime = 61,700s
        }.array())
        val traf = box("traf", tfdt)
        val moof = box("moof", traf)

        val segment = box("ftyp", "isom\u0000\u0000\u0000\u0000".toByteArray()) + moov + moof
        val parsed = LiveDashProtocol.extractMp4SegmentStartMs(segment)
        assertNotNull(parsed)
        assertEquals(61_700_000L, parsed)
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteBuffer.allocate(8 + payload.size)
        out.putInt(8 + payload.size)
        out.put(type.toByteArray(Charsets.ISO_8859_1))
        out.put(payload)
        return out.array()
    }
}
