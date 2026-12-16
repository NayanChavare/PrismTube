package com.music.bitchord.data.model

import java.util.Locale

/** Formats a non-negative duration in seconds as `M:SS`, switching to `H:MM:SS` at 1 hour and above. */
fun formatDurationSeconds(totalSeconds: Long): String {
    if (totalSeconds <= 0L) return "0:00"
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

/** Formats a duration in milliseconds as `M:SS`, switching to `H:MM:SS` at 1 hour and above. */
fun formatDurationMillis(ms: Long): String =
    if (ms <= 0L) "0:00" else formatDurationSeconds(ms / 1_000L)
