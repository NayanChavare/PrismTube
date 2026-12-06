package com.music.bitchord.playback

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What an intent from outside the app turned out to be asking for. */
sealed interface LinkRequest {
    /** A song or video, by video id — `watch?v=`, `youtu.be`, `/shorts/`, or `/live/`. */
    data class Track(
        val videoId: String,
        val isVideoHost: Boolean = false,
        val isShort: Boolean = false,
    ) : LinkRequest

    /** An album, playlist or artist page, by browse id. */
    data class Page(val browseId: String) : LinkRequest

    /**
     * Words rather than an id: "play Blinding Lights", or a shared search URL.
     *
     * [play] separates the two. A spoken request is an instruction — it should
     * start the best match, not leave a list on screen for someone whose phone
     * is in their pocket — while a search *link* is a page somebody meant to
     * show you.
     */
    data class Search(val query: String, val play: Boolean) : LinkRequest

    /** "Play music", with nothing said about what. */
    data object Resume : LinkRequest

    /**
     * An audio file another app asked to have played — "Open with" from a file
     * manager, a tapped attachment — by the `content://` or `file://` uri it
     * handed over. See [com.music.bitchord.data.LocalMediaRepository.songFromUri].
     */
    data class LocalFile(val uri: Uri) : LinkRequest
}

/**
 * Links and voice requests handed to BitChord from elsewhere on the device.
 *
 * The same relay [PlayerDeepLink] is, and for the same reason: what has to
 * happen — start a queue, push a page, run a search — is all inside
 * `BitChordApp`'s composition, which [MainActivity][com.music.bitchord.MainActivity]
 * has no handle on. The activity reads the intent, this holds the answer, and
 * the composition serves it once its controller and view model exist.
 *
 * Kept apart from [PlayerDeepLink] rather than folded into it because the two
 * are answered by different things at different times: opening the player is a
 * boolean the sheet reads, while this is a request that may take a network
 * round trip before anything happens on screen.
 */
object MusicLink {

    /**
     * Marks an intent as already read.
     *
     * MainActivity is `singleTask` and declares no `configChanges`, so a theme
     * or font-size change destroys and recreates it — with `getIntent()` still
     * returning the link that launched it. Without this, rotating the phone an
     * hour later would replay the shared song over whatever is playing.
     */
    private const val EXTRA_CONSUMED = "bitchord.linkConsumed"

    private val _pending = MutableStateFlow<LinkRequest?>(null)

    /** The outstanding request, or null. Cleared by [handled]. */
    val pending: StateFlow<LinkRequest?> = _pending.asStateFlow()

    /** Reads an incoming intent, and reports whether it carried a request. */
    fun consume(intent: Intent?): Boolean {
        if (intent == null || intent.getBooleanExtra(EXTRA_CONSUMED, false)) return false
        val request = when (intent.action) {
            // Only the audio filter in the manifest takes these two schemes, so
            // either one is a file to play rather than a link to look up.
            Intent.ACTION_VIEW -> intent.data?.let { uri ->
                if (uri.scheme == "content" || uri.scheme == "file") LinkRequest.LocalFile(uri) else parse(uri)
            }
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?.let(::firstUrl)
                ?.let { parse(Uri.parse(it)) }
            // The assistant's "play <something>". An empty query is the whole
            // point of the Resume case: "play music" names nothing, and the
            // useful answer is to carry on with what was already on.
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                val query = intent.getStringExtra(SearchManager.QUERY).orEmpty().trim()
                if (query.isEmpty()) LinkRequest.Resume else LinkRequest.Search(query, play = true)
            }
            else -> null
        } ?: return false
        intent.putExtra(EXTRA_CONSUMED, true)
        _pending.value = request
        return true
    }

    /**
     * Called once the request has actually been acted on.
     *
     * By whoever acted, not by whoever set it — this object outlives the
     * composition, and a request left standing would be served again by the
     * next one, which is the shared song starting over on the first
     * configuration change.
     */
    fun handled() {
        _pending.value = null
    }

    /**
     * What a YouTube or YouTube Music URL points at, or null for one this app
     * has nothing to show for.
     *
     * Deliberately forgiving about YouTube video hosts: `youtube.com`,
     * `m.youtube.com`, and `youtu.be`. (`music.youtube.com` is intentionally
     * excluded so YouTube Music links continue opening in a dedicated music app.)
     *
     * A link is just as likely to arrive through a share sheet — where the
     * manifest's host list never applies — as through the browser.
     */
    fun parse(uri: Uri): LinkRequest? {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "vnd.youtube" || scheme == "vnd.youtube.launch") {
            return parseVndYouTube(uri)
        }
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val segments = uri.pathSegments.orEmpty()
        val list = uri.getQueryParameter("list")?.trim().orEmpty()
        if (host == "youtu.be") {
            val first = segments.firstOrNull()
            return when {
                first.equals("watch", ignoreCase = true) -> uri.getQueryParameter("v")?.let {
                    track(it, isVideoHost = true)
                } ?: playlist(list)
                first.equals("shorts", ignoreCase = true) -> segments.getOrNull(1)?.let {
                    track(it, isVideoHost = true, isShort = true)
                }
                else -> first?.let { track(it, isVideoHost = true) } ?: playlist(list)
            }
        }
        if (host != "youtube.com" && host != "m.youtube.com") {
            return null
        }
        val isVideoHost = true
        val firstSeg = segments.firstOrNull()
        return when (firstSeg) {
            "attribution_link" -> {
                val nested = uri.getQueryParameter("u")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                val resolved = if (nested.startsWith("http")) nested else "https://www.youtube.com$nested"
                parse(Uri.parse(resolved))
            }
            // A watch link often carries the playlist it was opened from as
            // well. The video is what was tapped, so it wins; the list only
            // stands in when the link names no video at all.
            "watch" -> uri.getQueryParameter("v")?.let { track(it, isVideoHost = isVideoHost) }
                ?: playlist(list)
            "playlist" -> playlist(list)
            // A Short, live stream, embed, or `/e/` link carries the id as segment 1.
            "shorts" -> segments.getOrNull(1)?.let { track(it, isVideoHost = true, isShort = true) }
            "live", "embed", "e", "v" -> segments.getOrNull(1)?.let { track(it, isVideoHost = true) }
            // `channel/UC…` is an artist; `browse/MPREb…` is a release. Both
            // are browse ids already, so neither needs rewriting.
            "channel", "browse" -> segments.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?.let(LinkRequest::Page)
            "c", "user" -> segments.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?.let { LinkRequest.Page("/$firstSeg/$it") }
            "search" -> uri.getQueryParameter("q")?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { LinkRequest.Search(it, play = false) }
            "results" -> uri.getQueryParameter("search_query")?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { LinkRequest.Search(it, play = false) }
            // `@handle` channel links and bare `?v=` / `?list=` fallbacks.
            else -> when {
                firstSeg != null && firstSeg.startsWith("@") && firstSeg.length > 1 ->
                    LinkRequest.Page("/$firstSeg")
                uri.getQueryParameter("v") != null ->
                    uri.getQueryParameter("v")?.let { track(it, isVideoHost = isVideoHost) }
                list.isNotEmpty() -> playlist(list)
                else -> null
            }
        }
    }

    private fun parseVndYouTube(uri: Uri): LinkRequest? {
        if (uri.isOpaque) {
            val raw = uri.schemeSpecificPart?.trim()?.removePrefix("//").orEmpty()
            val candidate = raw.substringBefore('?').substringBefore('&').trim('/')
            return track(candidate, isVideoHost = true)
        }
        val host = uri.host?.lowercase().orEmpty()
        if (host.contains("youtube.com") || host == "youtu.be") {
            return parse(uri.buildUpon().scheme("https").build())
        }
        val segments = uri.pathSegments.orEmpty()
        val first = segments.firstOrNull()
        val list = uri.getQueryParameter("list")?.trim().orEmpty()
        return when (host) {
            "watch", "" -> uri.getQueryParameter("v")?.let { track(it, isVideoHost = true) }
                ?: first?.let { track(it, isVideoHost = true) }
                ?: playlist(list)
            "shorts" -> first?.let { track(it, isVideoHost = true, isShort = true) }
            "live", "embed", "v" -> first?.let { track(it, isVideoHost = true) }
            "playlist" -> playlist(list)
            "channel", "browse" -> first?.takeIf { it.isNotBlank() }?.let(LinkRequest::Page)
            "results" -> uri.getQueryParameter("search_query")?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { LinkRequest.Search(it, play = false) }
            else -> track(host, isVideoHost = true)
        }
    }

    private fun track(
        videoId: String,
        isVideoHost: Boolean = false,
        isShort: Boolean = false,
    ): LinkRequest.Track? =
        videoId.trim().takeIf { it.isNotEmpty() }?.let {
            LinkRequest.Track(videoId = it, isVideoHost = isVideoHost, isShort = isShort)
        }

    /**
     * A playlist id as the browse id its page is fetched under.
     *
     * `VL` is the prefix every playlist browse carries — an album's
     * `OLAK5uy_…` share id included, which is the shape a "share this album"
     * link out of YT Music actually has.
     */
    private fun playlist(listId: String): LinkRequest.Page? {
        if (listId.isEmpty()) return null
        return LinkRequest.Page(if (listId.startsWith("VL")) listId else "VL$listId")
    }

    /**
     * The first http(s) URL in shared text.
     *
     * Share sheets rarely send the bare link: YT Music sends the song's title
     * and a newline before it, other apps wrap it in a sentence.
     */
    private fun firstUrl(text: String): String? =
        URL_IN_TEXT.find(text)?.value?.trimEnd('.', ',', ')', ']')

    private val URL_IN_TEXT = Regex("""https?://\S+""")
}
