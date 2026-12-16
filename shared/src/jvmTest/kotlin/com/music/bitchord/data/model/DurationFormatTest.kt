package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals

class DurationFormatTest {

    @Test
    fun formatsUnderOneHourAsMinutesAndSeconds() {
        assertEquals("0:00", formatDurationMillis(0L))
        assertEquals("0:00", formatDurationMillis(-5_000L))
        assertEquals("0:09", formatDurationMillis(9_500L))
        assertEquals("59:59", formatDurationMillis(3_599_000L))
    }

    @Test
    fun formatsOneHourAndAboveAsHoursMinutesSeconds() {
        assertEquals("1:00:00", formatDurationMillis(3_600_000L))
        assertEquals("1:10:01", formatDurationMillis((70L * 60L + 1L) * 1_000L))
        assertEquals("12:05:09", formatDurationSeconds(12L * 3_600L + 5L * 60L + 9L))
    }
}
