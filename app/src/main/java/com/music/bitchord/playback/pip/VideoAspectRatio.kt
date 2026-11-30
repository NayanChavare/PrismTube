package com.music.bitchord.playback.pip

import androidx.media3.common.VideoSize

internal const val DEFAULT_VIDEO_ASPECT_RATIO = 16f / 9f

private const val MAX_PIP_ASPECT_RATIO = 2.39f
private const val MIN_PIP_ASPECT_RATIO = 1f / MAX_PIP_ASPECT_RATIO

internal fun sanitizeDisplayAspectRatio(aspectRatio: Float): Float =
    aspectRatio
        .takeIf { it.isFinite() && it > 0f }
        ?: DEFAULT_VIDEO_ASPECT_RATIO

internal fun VideoSize.toDisplayAspectRatioOrNull(): Float? {
    if (width <= 0 || height <= 0) return null
    val par = if (pixelWidthHeightRatio > 0f) pixelWidthHeightRatio else 1f
    return sanitizeDisplayAspectRatio(width * par / height)
}

internal fun sanitizePipAspectRatio(aspectRatio: Float): Float =
    sanitizeDisplayAspectRatio(aspectRatio)
        .coerceIn(MIN_PIP_ASPECT_RATIO, MAX_PIP_ASPECT_RATIO)
