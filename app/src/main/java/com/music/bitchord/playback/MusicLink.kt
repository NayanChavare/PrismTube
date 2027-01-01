package com.music.bitchord.playback

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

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

    /** Structured fields supplied by Assistant / Android Auto voice intents. */
    data class VoiceSearchExtras(
        val focus: String? = null,
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val playlist: String? = null,
        val genre: String? = null,
    ) {
        val isEmpty: Boolean
            get() = focus.isNullOrBlank() && title.isNullOrBlank() && artist.isNullOrBlank() &&
                album.isNullOrBlank() && playlist.isNullOrBlank() && genre.isNullOrBlank()

        val hasSearchField: Boolean
            get() = !title.isNullOrBlank() || !artist.isNullOrBlank() ||
                !album.isNullOrBlank() || !playlist.isNullOrBlank() || !genre.isNullOrBlank()
    }

    /** Result of [MusicLink.resolveVoiceSearch], distinguishing playlists/albums from song matches. */
    data class ResolvedVoiceSearch(
        val songs: List<Song>,
        val collectionTitle: String? = null,
    )

    /**
     * Words rather than an id: "play Blinding Lights", or a shared search URL.
     *
     * [play] separates the two. A spoken request is an instruction — it should
     * start the best match, not leave a list on screen for someone whose phone
     * is in their pocket — while a search *link* is a page somebody meant to
     * show you.
     */
    data class Search(
        val query: String,
        val play: Boolean,
        val voice: VoiceSearchExtras? = null,
    ) : LinkRequest

    /** "Play", with nothing said about what. */
    data object Resume : LinkRequest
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
    // Matches MediaStore.EXTRA_MEDIA_PLAYLIST / Playlists.ENTRY_CONTENT_TYPE without triggering
    // Android 17 deprecation warnings for the legacy MediaStore playlist table API.
    internal const val EXTRA_MEDIA_PLAYLIST = "android.intent.extra.playlist"
    internal const val PLAYLIST_ENTRY_CONTENT_TYPE = "vnd.android.cursor.item/playlist"
    internal const val VOICE_SEARCH_TIMEOUT_MS = 8_000L
    private const val MAX_VOICE_QUERY_CHARS = 200

    private val _pending = MutableStateFlow<LinkRequest?>(null)

    /** The outstanding request, or null. Cleared by [handled]. */
    val pending: StateFlow<LinkRequest?> = _pending.asStateFlow()

    /** Reads an incoming intent, and reports whether it carried a request. */
    fun consume(intent: Intent?): Boolean {
        if (intent == null || intent.getBooleanExtra(EXTRA_CONSUMED, false)) return false
        val request = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { uri -> parse(uri) }
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?.let(::firstUrl)
                ?.let { parse(Uri.parse(it)) }
            // The assistant's "play <something>". An empty query is the whole
            // point of the Resume case: "play music" names nothing, and the
            // useful answer is to carry on with what was already on.
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                val rawQuery = intent.getStringExtra(SearchManager.QUERY).orEmpty().trim()
                val focus = intent.getStringExtra(MediaStore.EXTRA_MEDIA_FOCUS)?.trim()?.takeIf { it.isNotEmpty() }
                val title = intent.getStringExtra(MediaStore.EXTRA_MEDIA_TITLE)?.trim()?.takeIf { it.isNotEmpty() }
                val artist = intent.getStringExtra(MediaStore.EXTRA_MEDIA_ARTIST)?.trim()?.takeIf { it.isNotEmpty() }
                val album = intent.getStringExtra(MediaStore.EXTRA_MEDIA_ALBUM)?.trim()?.takeIf { it.isNotEmpty() }
                val playlist = intent.getStringExtra(EXTRA_MEDIA_PLAYLIST)?.trim()?.takeIf { it.isNotEmpty() }
                val genre = intent.getStringExtra(MediaStore.EXTRA_MEDIA_GENRE)?.trim()?.takeIf { it.isNotEmpty() }
                val voice = LinkRequest.VoiceSearchExtras(
                    focus = focus,
                    title = title,
                    artist = artist,
                    album = album,
                    playlist = playlist,
                    genre = genre,
                ).takeUnless { it.isEmpty }
                val query = rawQuery.ifEmpty {
                    when {
                        title != null && artist != null -> "$title $artist"
                        title != null -> title
                        album != null && artist != null -> "$album $artist"
                        playlist != null -> playlist
                        artist != null -> artist
                        genre != null -> genre
                        else -> ""
                    }
                }
                if (query.isEmpty() && voice?.hasSearchField != true) {
                    LinkRequest.Resume
                } else {
                    LinkRequest.Search(query, play = true, voice = voice)
                }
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

    internal fun voiceExtrasFromBundle(extras: android.os.Bundle?): LinkRequest.VoiceSearchExtras? {
        extras ?: return null
        return LinkRequest.VoiceSearchExtras(
            focus = extras.getString(MediaStore.EXTRA_MEDIA_FOCUS)?.trim()?.takeIf { it.isNotEmpty() },
            title = extras.getString(MediaStore.EXTRA_MEDIA_TITLE)?.trim()?.takeIf { it.isNotEmpty() },
            artist = extras.getString(MediaStore.EXTRA_MEDIA_ARTIST)?.trim()?.takeIf { it.isNotEmpty() },
            album = extras.getString(MediaStore.EXTRA_MEDIA_ALBUM)?.trim()?.takeIf { it.isNotEmpty() },
            playlist = extras.getString(EXTRA_MEDIA_PLAYLIST)?.trim()?.takeIf { it.isNotEmpty() },
            genre = extras.getString(MediaStore.EXTRA_MEDIA_GENRE)?.trim()?.takeIf { it.isNotEmpty() },
        ).takeUnless { it.isEmpty }
    }

    /**
     * Resolves a voice search request shared by both the Activity intent path
     * ([consume]) and Media3's [PlaybackService] callback.
     */
    internal suspend fun resolveVoiceSearch(
        query: String?,
        voice: LinkRequest.VoiceSearchExtras?,
        cachedSongs: (String) -> List<Song>? = { null },
    ): LinkRequest.ResolvedVoiceSearch {
        val focus = voice?.focus
        val title = voice?.title.orEmpty()
        val artist = voice?.artist.orEmpty()
        val album = voice?.album.orEmpty()
        val playlist = voice?.playlist.orEmpty()
        val genre = voice?.genre.orEmpty()
        val trimmed = query?.trim().orEmpty()

        // Prefer matching a user playlist when Assistant specifies playlist focus.
        if (focus == PLAYLIST_ENTRY_CONTENT_TYPE || playlist.isNotEmpty()) {
            val target = playlist.ifEmpty { trimmed }
            if (target.isNotEmpty()) {
                val matched = runCatching {
                    withTimeoutOrNull(VOICE_SEARCH_TIMEOUT_MS) {
                        val playlists = YtMusicRepository.userPlaylists().getOrNull().orEmpty()
                        val hit = playlists.firstOrNull { it.title.equals(target, ignoreCase = true) }
                            ?: playlists.firstOrNull { it.title.contains(target, ignoreCase = true) }
                        hit?.let {
                            val songs = YtMusicRepository.browseSongs("VL${it.playlistId}").getOrNull()?.songs
                                ?: YtMusicRepository.browseSongs(it.playlistId).getOrNull()?.songs
                            if (!songs.isNullOrEmpty()) LinkRequest.ResolvedVoiceSearch(songs, it.title) else null
                        }
                    }
                }.getOrNull()
                if (matched != null) return matched
            }
        }

        // Prefer album tracklist when Assistant specifies album focus.
        if (focus == MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE || album.isNotEmpty()) {
            val albumQuery = listOf(album.ifEmpty { trimmed }, artist).filter { it.isNotEmpty() }.joinToString(" ")
            if (albumQuery.isNotEmpty()) {
                val matched = runCatching {
                    withTimeoutOrNull(VOICE_SEARCH_TIMEOUT_MS) {
                        val hit = YtMusicRepository.search(albumQuery, SearchFilter.ALBUMS).getOrNull()
                            ?.filterIsInstance<SearchResult.Browse>()
                            ?.firstOrNull()?.item
                        hit?.let {
                            val songs = YtMusicRepository.browseSongs(it.browseId).getOrNull()?.songs
                            if (!songs.isNullOrEmpty()) LinkRequest.ResolvedVoiceSearch(songs, it.title) else null
                        }
                    }
                }.getOrNull()
                if (matched != null) return matched
            }
        }

        val effectiveQuery = when {
            title.isNotEmpty() && artist.isNotEmpty() -> "$title $artist"
            title.isNotEmpty() -> title
            album.isNotEmpty() && artist.isNotEmpty() -> "$album $artist"
            playlist.isNotEmpty() -> playlist
            artist.isNotEmpty() -> artist
            genre.isNotEmpty() -> genre
            else -> trimmed
        }.take(MAX_VOICE_QUERY_CHARS)
        if (effectiveQuery.isEmpty()) return LinkRequest.ResolvedVoiceSearch(emptyList())

        val cached = cachedSongs(effectiveQuery)
        if (!cached.isNullOrEmpty()) return LinkRequest.ResolvedVoiceSearch(cached)

        val songs = try {
            withTimeoutOrNull(VOICE_SEARCH_TIMEOUT_MS) {
                YtMusicRepository.search(effectiveQuery, SearchFilter.SONGS).getOrNull()
                    ?.mapNotNull {
                        when (it) {
                            is SearchResult.Track -> it.song
                            is SearchResult.TopTrack -> it.song
                            else -> null
                        }
                    }
                    ?.distinctBy { it.videoId }
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        return LinkRequest.ResolvedVoiceSearch(songs)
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
        val firstSeg = segments.firstOrNull()?.lowercase()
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
            "shorts" -> (segments.getOrNull(1) ?: uri.getQueryParameter("v"))
                ?.let { track(it, isVideoHost = true, isShort = true) }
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
            "shorts" -> (first ?: uri.getQueryParameter("v"))
                ?.let { track(it, isVideoHost = true, isShort = true) }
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
