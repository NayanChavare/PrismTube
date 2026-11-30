package com.music.bitchord.data.settings

/**
 * Stream bitrate ceiling on the YouTube fallback path — MEDIUM, HIGH and
 * LOSSLESS all mean "whatever the best available Opus format is" there; what
 * actually tells them apart is which other sources are allowed to answer
 * *before* YouTube gets asked. That part is [permits], and the rungs read:
 *
 * - [LOSSLESS] — the user's own addons and JioSaavn both asked.
 * - [HIGH] — the addons skipped, JioSaavn asked.
 * - [MEDIUM] and [LOW] — both skipped; YouTube's own Opus ladder is all there
 *   is, capped at [maxKbps].
 *
 * [hourly] is what the ceiling costs in data over an hour of listening, which
 * is the only part of this a user actually cares about on a metered plan.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Low", "~64 kbps · lowest data usage", "29 MB/hr"),
    MEDIUM(128, "Medium", "~128 kbps Opus/AAC", "58 MB/hr"),
    HIGH(Int.MAX_VALUE, "High", "Best available · ~171–256 kbps Opus", "115 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "High", "Best available YouTube stream", "144 MB/hr"),
    ;
}

/**
 * Default playback resolution ceiling per network connection, consulted when
 * the user hasn't picked a manual override in the player sheet.
 */
enum class VideoQuality(
    val maxHeight: Int?,
    val label: String,
    val detail: String,
) {
    AUTO(null, "Auto", "1080p on Wi-Fi · 480p on mobile data"),
    Q2160(2160, "2160p (4K)", "Ultra HD · highest data usage"),
    Q1440(1440, "1440p", "Quad HD · very sharp"),
    Q1080(1080, "1080p", "Full HD · balanced & crisp"),
    Q720(720, "720p", "HD · saves data"),
    Q480(480, "480p", "Standard · low data usage"),
    Q360(360, "360p", "Data saver · smallest stream"),
    ;
}

/** What the phone's main player stands on, below the artwork. */
enum class PlayerTheme {
    /** The artwork's own colours hung off its bottom edge, as a mesh. */
    DEFAULT,

    /** v1.5's four quantised blobs, drifting behind the whole screen. */
    LEGACY,

    /** The cover blurred across the whole screen, as the lyrics and queue are. */
    SIMPLE,
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}
