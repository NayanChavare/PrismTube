package com.music.bitchord.data.model

/**
 * Shared formatter and parser for video/short like counts across Watch and Shorts UI.
 *
 * Ensures numbers under 1,000 increment/decrement immediately when tapped and
 * extracts exact/compact counts from YouTube's button accessibility strings when
 * `buttonViewModel.title` omits them.
 */
object LikeCountFormatter {

    private val ACCESSIBILITY_UNIT_COUNT = Regex(
        """(\d[\d,.]*)\s*(thousand|million|billion|[KMB])\b""",
        RegexOption.IGNORE_CASE,
    )
    private val ACCESSIBILITY_INT_COUNT = Regex(
        """(?:\balong with\s+|^\s*)(\d[\d,]*)(?:\s+(?:other people|likes?|others)\b|$)""",
        RegexOption.IGNORE_CASE,
    )

    fun cleanTitle(text: String?): String? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.equals("Like", ignoreCase = true) || trimmed.equals("N/A", ignoreCase = true)) {
            return null
        }
        return trimmed
    }

    fun extractFromAccessibility(text: String?): String? {
        val raw = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.contains("No likes", ignoreCase = true)) return null
        ACCESSIBILITY_UNIT_COUNT.find(raw)?.let { m ->
            val num = m.groupValues[1]
            val suffix = when (m.groupValues[2].lowercase()) {
                "thousand", "k" -> "K"
                "million", "m" -> "M"
                "billion", "b" -> "B"
                else -> ""
            }
            return "$num$suffix"
        }
        ACCESSIBILITY_INT_COUNT.find(raw)?.let { m ->
            return m.groupValues[1].takeIf { it.isNotBlank() }
        }
        return null
    }

    fun adjustedLabel(
        baseCountText: String?,
        likedCountText: String?,
        baseLiked: Boolean,
        isLiked: Boolean,
    ): String {
        val cleanBase = cleanTitle(baseCountText)
        val cleanLiked = cleanTitle(likedCountText)
        if (isLiked == baseLiked) return cleanBase ?: if (isLiked) "1" else "Like"
        if (isLiked && !baseLiked) {
            if (cleanLiked != null && cleanLiked != cleanBase) {
                return cleanLiked
            }
            if (cleanBase == null) return "1"
            val parsed = cleanBase.replace(",", "").toLongOrNull()
            if (parsed != null) {
                return formatInteger(parsed + 1L, useCommas = cleanBase.contains(','))
            }
            return cleanBase
        }
        // Unliked an item that was originally fetched as liked.
        if (cleanBase != null) {
            val parsed = cleanBase.replace(",", "").toLongOrNull()
            if (parsed != null) {
                val prev = (parsed - 1L).coerceAtLeast(0L)
                return if (prev == 0L) "Like" else formatInteger(prev, useCommas = cleanBase.contains(','))
            }
        }
        return cleanBase ?: "Like"
    }

    private fun formatInteger(value: Long, useCommas: Boolean): String {
        val raw = value.toString()
        if (!useCommas || raw.length <= 3) return raw
        return raw.reversed().chunked(3).joinToString(",").reversed()
    }
}
