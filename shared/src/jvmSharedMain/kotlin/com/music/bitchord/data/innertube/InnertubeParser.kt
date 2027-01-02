package com.music.bitchord.data.innertube

import com.music.bitchord.auth.normalizeDataSyncId
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.AccountChannel
import com.music.bitchord.data.model.ArtistNameIndex
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.completeArtistCredits
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DescriptionLink
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.isMixPlaylistId
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.ShortVideo
import com.music.bitchord.data.model.ShortsFeed
import com.music.bitchord.data.model.shelfLayoutFor
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SongMenu
import com.music.bitchord.data.model.formatDurationSeconds
import com.music.bitchord.data.model.SubscribedChannel
import com.music.bitchord.data.model.SubscriptionState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.VideoComment
import com.music.bitchord.data.model.VideoCommentsResult
import com.music.bitchord.data.model.VideoWatchInfo
import com.music.bitchord.data.model.WatchChannel
import com.music.bitchord.data.model.WatchTarget
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/**
 * Innertube responses are deeply nested and their shape drifts between
 * layouts (single-column vs two-column browse, shelf vs carousel). Rather
 * than hard-coding every path, structured parsing is used where the layout
 * is stable (search, home) and a recursive scan where it is not (playlists,
 * library) — see [collectSongsDeep].
 */
object InnertubeParser {

    // ---- Search -------------------------------------------------------------

    fun parseSearchSongs(response: JsonObject): List<Song> =
        parseSearch(response).filterIsInstance<SearchResult.Track>().map { it.song }

    /** One page of search rows, plus the token for the next page if YouTube offers one. */
    data class SearchPage(val rows: List<SearchResult>, val continuation: String?)

    /**
     * Search results are heterogeneous: songs carry a videoId, while albums,
     * artists and playlists carry a browseId plus a page type. Both arrive as
     * `musicResponsiveListItemRenderer`, so each row is classified on the way out.
     */
    fun parseSearch(response: JsonObject): List<SearchResult> = parseSearchPage(response).rows

    fun parseSearchPage(response: JsonObject, includeVideos: Boolean = false): SearchPage {
        // The "All" tab spreads results across several shelf types (card shelf
        // for the top result, then one shelf per category). Its promoted top
        // result lives on the card itself, not in a responsive row, so read it
        // first before walking the ordinary result rows.
        val topResults: List<SearchResult> = if (includeVideos) emptyList() else {
            collectRenderers(response, "musicCardShelfRenderer")
                .mapNotNull { card ->
                    parseCardShelfSong(card)?.let(SearchResult::TopTrack)
                        ?: parseCardShelfBrowse(card)?.let(SearchResult::Browse)
                }
        }
        val rows = collectRenderers(response, "musicResponsiveListItemRenderer")

        // The rows tucked inside an artist's promoted card, paired with the
        // credit that card bills them to — see [cardShelfCredit]. Matched by
        // identity below, because these are the same renderer objects the walk
        // above already found; a card row is just a row that also sits here.
        val cardCredits: List<Pair<JsonObject, Credits>> = if (includeVideos) emptyList() else {
            collectRenderers(response, "musicCardShelfRenderer").flatMap { card ->
                val credit = cardShelfCredit(card) ?: return@flatMap emptyList()
                collectRenderers(card, "musicResponsiveListItemRenderer").map { it to credit }
            }
        }

        val seen = HashSet<String>()
        val parsed = buildList {
            topResults.forEach { result ->
                when (result) {
                    is SearchResult.TopTrack -> {
                        // The mixed All page stays music-only; music-video uploads
                        // belong exclusively to the dedicated Videos tab.
                        if (!result.song.isVideo && seen.add("v:${result.song.videoId}")) add(result)
                    }
                    is SearchResult.Browse -> {
                        if (seen.add("b:${result.item.browseId}")) add(result)
                    }
                    is SearchResult.Track -> Unit
                    is SearchResult.Short -> Unit
                }
            }
            rows.forEach { renderer ->
            // Browse rows are tested first: an album row also carries a
            // "play album" videoId in its overlay, so checking for a track
            // first would misread every album as a single song.
                val browse = parseBrowseItem(renderer)
                if (browse != null) {
                    if (seen.add("b:${browse.browseId}")) add(SearchResult.Browse(browse))
                } else {
                    val fallback = cardCredits.firstOrNull { it.first === renderer }?.second
                    parseResponsiveListItem(renderer, fallback ?: Credits())?.let { song ->
                        // The mixed All page stays music-only; the dedicated Videos
                        // filter is the one place music-video uploads belong.
                        if (song.isVideo == includeVideos && seen.add("v:${song.videoId}")) {
                            add(SearchResult.Track(song))
                        }
                    }
                }
            }
        }
        return SearchPage(parsed, continuationToken(response))
    }

    /**
     * Parses a regular YouTube `WEB` search response in its exact document
     * order (`channelRenderer`, `videoRenderer`, `lockupViewModel`,
     * `shortsLockupViewModel`, `reelItemRenderer`, `playlistRenderer`) into [SearchPage].
     */
    fun parseWebVideoSearchPage(response: JsonObject): SearchPage {
        val seen = HashSet<String>()
        val rows = mutableListOf<SearchResult>()
        val knownAvatars = HashMap<String, String>()

        fun parseOfficialCard(renderer: JsonObject) {
            val hdr = renderer.o("header").o("pageHeaderViewModel")
            if (hdr != null) {
                val titleObj = hdr.o("title").o("dynamicTextViewModel")
                val title = titleObj.o("text").s("content")?.takeIf { it.isNotBlank() }
                val browseId = titleObj.o("rendererContext").o("commandContext").o("onTap")
                    .o("innertubeCommand").o("browseEndpoint").s("browseId")
                    ?: hdr.o("rendererContext").o("commandContext").o("onTap")
                        .o("innertubeCommand").o("browseEndpoint").s("browseId")
                    ?: hdr.o("image").o("contentPreviewImageViewModel").o("rendererContext")
                        .o("commandContext").o("onTap").o("innertubeCommand").o("browseEndpoint").s("browseId")
                val thumb = extractPageHeaderAvatar(hdr)
                if (!browseId.isNullOrBlank() && !thumb.isNullOrBlank()) {
                    knownAvatars[browseId] = thumb
                }
                if (!browseId.isNullOrBlank() && !title.isNullOrBlank() && seen.add("b:$browseId")) {
                    val metaTexts = hdr.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
                        .flatMap { it.a("metadataParts").orEmpty() }
                        .mapNotNull { it.o("text").s("content")?.takeIf { t -> t.isNotBlank() } }
                    val subtitle = metaTexts.joinToString(" • ")
                    rows += SearchResult.Browse(BrowseItem(browseId, title, subtitle, thumb, BrowseType.ARTIST))
                }
            }
        }

        fun parseChannel(renderer: JsonObject) {
            val browseId = renderer.s("channelId")
                ?: renderer.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                ?: return
            val title = renderer.o("title").webText().takeIf { it.isNotBlank() } ?: return
            val handle = renderer.o("subscriberCountText").webText()
            val videosCount = renderer.o("videoCountText").webText()
            val subtitle = listOf(handle, videosCount).filter { it.isNotBlank() }.joinToString(" • ")
            val thumb = renderer.o("thumbnail").a("thumbnails").best()
                ?: renderer.o("avatar").a("thumbnails").best()
            if (!thumb.isNullOrBlank()) knownAvatars[browseId] = thumb
            if (seen.add("b:$browseId")) {
                rows += SearchResult.Browse(BrowseItem(browseId, title, subtitle, thumb, BrowseType.ARTIST))
            }
        }

        fun parseShortLockup(renderer: JsonObject) {
            val endpoint = renderer.o("onTap").o("innertubeCommand").o("reelWatchEndpoint")
            val videoId = endpoint.s("videoId") ?: return
            val meta = renderer.o("overlayMetadata")
            val primary = meta.o("primaryText").s("content").orEmpty().trim()
            val secondary = meta.o("secondaryText").s("content").orEmpty().trim()
            val fallback = renderer.s("accessibilityText")?.substringBeforeLast(" - play Short")?.trim().orEmpty()
            val title = primary.ifBlank { fallback }.ifBlank { "Short" }
            val thumb = renderer.o("thumbnail").a("sources").best()
                ?: renderer.o("thumbnailViewModel").o("thumbnailViewModel").o("image").a("sources").best()
                ?: endpoint.o("thumbnail").a("thumbnails").best()
                ?: "https://i.ytimg.com/vi/$videoId/frame0.jpg"
            if (seen.add("s:$videoId")) {
                rows += SearchResult.Short(
                    ShortVideo(
                        videoId = videoId,
                        title = title,
                        channelName = secondary.ifBlank { "Shorts" },
                        thumbnailUrl = thumb,
                    ),
                )
            }
        }

        fun parseReelItem(renderer: JsonObject) {
            val videoId = renderer.s("videoId")
                ?: renderer.o("navigationEndpoint").o("reelWatchEndpoint").s("videoId")
                ?: return
            val title = renderer.o("headline").webText().ifBlank { "Short" }
            val views = renderer.o("viewCountText").webText()
            val thumb = renderer.o("thumbnail").a("thumbnails").best()
                ?: renderer.o("avatar").a("thumbnails").best()
                ?: "https://i.ytimg.com/vi/$videoId/frame0.jpg"
            if (seen.add("s:$videoId")) {
                rows += SearchResult.Short(
                    ShortVideo(
                        videoId = videoId,
                        title = title,
                        channelName = views.ifBlank { "Shorts" },
                        thumbnailUrl = thumb,
                    ),
                )
            }
        }

        fun parsePlaylist(renderer: JsonObject) {
            val playlistId = renderer.s("playlistId") ?: return
            val browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
            val title = renderer.o("title").webText().takeIf { it.isNotBlank() } ?: return
            val subtitle = renderer.o("shortBylineText").webText()
                .ifBlank { renderer.o("longBylineText").webText() }
            val thumb = renderer.a("thumbnails")?.firstOrNull().a("thumbnails").best()
                ?: renderer.o("thumbnailRenderer").o("playlistVideoThumbnailRenderer")
                    .o("thumbnail").a("thumbnails").best()
            if (seen.add("b:$browseId")) {
                rows += SearchResult.Browse(BrowseItem(browseId, title, subtitle, thumb, BrowseType.PLAYLIST))
            }
        }

        fun walk(element: JsonElement?) {
            when (element) {
                is JsonObject -> {
                    element["officialCardViewModel"]?.let { it as? JsonObject }?.let { oc ->
                        parseOfficialCard(oc)
                        oc["contents"]?.let { walk(it) }
                        return
                    }
                    element["channelRenderer"]?.let { it as? JsonObject }?.let { parseChannel(it); return }
                    element["videoRenderer"]?.let { it as? JsonObject }?.let { r ->
                        val reelId = r.o("navigationEndpoint").o("reelWatchEndpoint").s("videoId")
                        if (reelId != null) {
                            val title = r.o("title").webText().ifBlank { "Short" }
                            val channel = r.o("ownerText").webText().ifBlank {
                                r.o("shortBylineText").webText().ifBlank { "Shorts" }
                            }
                            val views = r.o("shortViewCountText").webText()
                                .ifBlank { r.o("viewCountText").webText() }
                            val thumb = r.o("thumbnail").a("thumbnails").best()
                                ?: "https://i.ytimg.com/vi/$reelId/frame0.jpg"
                            if (seen.add("s:$reelId")) {
                                rows += SearchResult.Short(
                                    ShortVideo(
                                        videoId = reelId,
                                        title = title,
                                        channelName = views.ifBlank { channel },
                                        thumbnailUrl = thumb,
                                    ),
                                )
                            }
                            return
                        }
                        parseWebVideoRenderer(r)?.let { raw ->
                            val song = if (raw.channelAvatarUrl == null && raw.artistId != null) {
                                knownAvatars[raw.artistId]?.let { raw.copy(channelAvatarUrl = it) } ?: raw
                            } else raw
                            if (song.artistId != null && !song.channelAvatarUrl.isNullOrBlank()) {
                                knownAvatars.putIfAbsent(song.artistId, song.channelAvatarUrl)
                            }
                            if (seen.add("v:${song.videoId}")) rows += SearchResult.Track(song)
                        }
                        return
                    }
                    element["lockupViewModel"]?.let { it as? JsonObject }?.let { r ->
                        val parsed = parseLockupVideo(r)
                        if (parsed != null) {
                            val song = if (parsed.channelAvatarUrl == null && parsed.artistId != null) {
                                knownAvatars[parsed.artistId]?.let { parsed.copy(channelAvatarUrl = it) } ?: parsed
                            } else parsed
                            if (song.artistId != null && !song.channelAvatarUrl.isNullOrBlank()) {
                                knownAvatars.putIfAbsent(song.artistId, song.channelAvatarUrl)
                            }
                            if (seen.add("v:${song.videoId}")) rows += SearchResult.Track(song)
                        } else {
                            parseWebMixLockupItem(r)?.let { mix ->
                                val id = mix.browseId ?: return@let
                                if (seen.add("b:$id")) {
                                    rows += SearchResult.Browse(
                                        BrowseItem(id, mix.title, mix.subtitle, mix.thumbnailUrl, BrowseType.PLAYLIST),
                                    )
                                }
                            }
                        }
                        return
                    }
                    element["shortsLockupViewModel"]?.let { it as? JsonObject }?.let { parseShortLockup(it); return }
                    element["reelItemRenderer"]?.let { it as? JsonObject }?.let { parseReelItem(it); return }
                    element["playlistRenderer"]?.let { it as? JsonObject }?.let { parsePlaylist(it); return }
                    for (value in element.values) walk(value)
                }
                is JsonArray -> for (item in element) walk(item)
                else -> Unit
            }
        }

        walk(response)
        val nextToken = collectRenderers(response, "continuationItemRenderer").lastOrNull()
            ?.o("continuationEndpoint")
            ?.let { endpoint ->
                (endpoint.o("continuationCommand")
                    ?: endpoint.o("commandExecutorCommand").a("commands")
                        ?.firstNotNullOfOrNull { it.o("continuationCommand") })
                    .s("token")
            } ?: continuationToken(response)
        return SearchPage(rows, nextToken)
    }

    /** A parsed entry from a `reel_watch_sequence` response. */
    data class ReelSequenceEntry(
        val videoId: String,
        val playerParams: String? = null,
        val posterUrl: String? = null,
    )

    private val HIDDEN_HOME_NEWS_SHELVES = setOf(
        "top news",
        "breaking news",
        "top headlines",
        "live news",
        "latest news",
        "news",
    )

    private fun isHiddenHomeNewsShelf(title: String): Boolean {
        val normalized = title.trim().lowercase(Locale.ROOT)
        return normalized in HIDDEN_HOME_NEWS_SHELVES ||
            normalized.contains("top news") ||
            normalized.contains("breaking news")
    }

    private fun isHiddenHomeShortsShelf(title: String): Boolean {
        val normalized = title.trim().lowercase(Locale.ROOT)
        return normalized == "shorts" ||
            normalized.startsWith("shorts ") ||
            normalized.endsWith(" shorts") ||
            normalized.contains("trending shorts") ||
            normalized.contains("youtube shorts")
    }

    /** True for any YouTube Home/Subscriptions card that actually points to a vertical Short. */
    private fun isHomeShortRenderer(renderer: JsonObject?): Boolean {
        if (renderer == null) return false
        val nav = renderer.o("navigationEndpoint")
        if (nav?.o("reelWatchEndpoint") != null) return true
        if (nav?.o("commandMetadata")?.o("webCommandMetadata")?.s("url")
                ?.startsWith("/shorts/", ignoreCase = true) == true
        ) {
            return true
        }
        val onTap = renderer.o("rendererContext")?.o("commandContext")?.o("onTap")?.o("innertubeCommand")
        if (onTap?.o("reelWatchEndpoint") != null) return true
        if (onTap?.o("commandMetadata")?.o("webCommandMetadata")?.s("url")
                ?.startsWith("/shorts/", ignoreCase = true) == true
        ) {
            return true
        }
        if (renderer.s("contentType")?.contains("SHORT", ignoreCase = true) == true) return true
        for (overlay in collectRenderers(renderer, "thumbnailOverlayTimeStatusRenderer")) {
            val style = overlay.s("style")
            val text = overlay.o("text")?.webText()?.trim()
            if (style.equals("SHORTS", ignoreCase = true) || text.equals("SHORTS", ignoreCase = true)) {
                return true
            }
        }
        for (badge in collectRenderers(renderer, "thumbnailBadgeViewModel")) {
            val badgeStyle = badge.s("badgeStyle")
            val text = badge.s("text")?.trim()
            if (badgeStyle?.contains("SHORTS", ignoreCase = true) == true ||
                text.equals("SHORTS", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Parses a regular YouTube `WEB` browse response (`FEwhat_to_watch`,
     * `FEsubscriptions`, channel/destination grids) into video [HomeShelf]s.
     */
    fun parseWebHome(
        response: JsonObject,
        defaultTitle: String,
        excludeNewsShelves: Boolean = false,
    ): List<HomeShelf> {
        val shelves = mutableListOf<HomeShelf>()
        val seenVideos = HashSet<String>()

        fun walkOrderedVideos(
            root: JsonElement,
            items: MutableList<ShelfItem>,
            descendIntoNamedShelves: Boolean = true,
        ) {
            when (root) {
                is JsonObject -> {
                    if (root.keys.any { it in AD_CONTAINER_KEYS }) return
                    if (root.containsKey("reelShelfRenderer") ||
                        root.containsKey("shortsLockupViewModel") ||
                        root.containsKey("reelItemRenderer")
                    ) {
                        return
                    }
                    if (!descendIntoNamedShelves &&
                        (root.containsKey("shelfRenderer") || root.containsKey("richShelfRenderer"))
                    ) {
                        return
                    }
                    val navBrowse = root.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                        ?: root.o("onTap").o("innertubeCommand").o("browseEndpoint").s("browseId")
                    if (navBrowse in BLOCKED_BROWSE_IDS) return

                    val videoNode = root["videoRenderer"] as? JsonObject
                        ?: root["gridVideoRenderer"] as? JsonObject
                        ?: root["compactVideoRenderer"] as? JsonObject
                    if (videoNode != null) {
                        val item = parseWebVideoItem(videoNode)
                        val key = item?.videoId
                        if (item != null && key != null && seenVideos.add(key)) items += item
                        return
                    }
                    (root["lockupViewModel"] as? JsonObject)?.let { lvm ->
                        val item = parseWebMixLockupItem(lvm) ?: parseLockupVideoItem(lvm)
                        val key = item?.browseId ?: item?.videoId
                        if (item != null && key != null && seenVideos.add(key)) items += item
                        return
                    }
                    (root["playlistRenderer"] as? JsonObject ?: root["radioRenderer"] as? JsonObject)?.let { pl ->
                        val pid = pl.s("playlistId") ?: return@let
                        val browseId = if (pid.startsWith("VL")) pid else "VL$pid"
                        val title = pl.o("title").webText().takeIf { it.isNotBlank() } ?: return@let
                        val sub = pl.o("shortBylineText").webText().ifBlank { pl.o("longBylineText").webText() }
                        val thumb = pl.a("thumbnails")?.firstOrNull().a("thumbnails").best()
                            ?: pl.o("thumbnailRenderer").o("playlistVideoThumbnailRenderer").o("thumbnail").a("thumbnails").best()
                        if (seenVideos.add(browseId)) {
                            items += ShelfItem(
                                title = title,
                                subtitle = sub.ifBlank { if (isMixPlaylistId(browseId)) "Mix" else "Playlist" },
                                thumbnailUrl = thumb,
                                videoId = null,
                                browseId = browseId,
                                isVideo = false,
                            )
                        }
                        return
                    }
                    root.values.forEach { walkOrderedVideos(it, items, descendIntoNamedShelves) }
                }
                is JsonArray -> root.forEach { walkOrderedVideos(it, items, descendIntoNamedShelves) }
                else -> Unit
            }
        }

        fun appendVideos(
            title: String,
            root: JsonElement,
            descendIntoNamedShelves: Boolean = true,
        ) {
            val items = mutableListOf<ShelfItem>()
            walkOrderedVideos(root, items, descendIntoNamedShelves)
            if (items.isNotEmpty()) {
                shelves += HomeShelf(
                    title = title,
                    items = items,
                    layout = ShelfLayout.VIDEO,
                )
            }
        }

        fun appendNamedShelves() {
            for (shelf in collectRenderers(response, "shelfRenderer")) {
                val title = shelf.o("title").webText().ifBlank { defaultTitle }
                if (isHiddenHomeShortsShelf(title)) continue
                if (excludeNewsShelves && isHiddenHomeNewsShelf(title)) continue
                appendVideos(title, shelf)
            }
            for (richShelf in collectRenderers(response, "richShelfRenderer")) {
                val title = richShelf.o("title").webText().ifBlank { defaultTitle }
                if (isHiddenHomeShortsShelf(title)) continue
                if (excludeNewsShelves && isHiddenHomeNewsShelf(title)) continue
                appendVideos(title, richShelf)
            }
        }

        if (excludeNewsShelves) {
            // Keep personalized top-level grid recommendations ahead of any secondary shelves.
            appendVideos(defaultTitle, response, descendIntoNamedShelves = false)
            appendNamedShelves()
        } else {
            appendNamedShelves()
            appendVideos(defaultTitle, response)
        }
        return shelves
    }

    /** Parses a regular YouTube `WEB` channel response (Videos tab or landing) into [ArtistPage]. */
    fun parseWebChannelPage(response: JsonObject, requestedId: String): ArtistPage {
        val directMetadata = response.o("metadata").o("channelMetadataRenderer")
        val wantedKeys = if (directMetadata == null) CHANNEL_RENDERER_KEYS_WITH_METADATA else CHANNEL_RENDERER_KEYS
        val buckets = collectRenderersMulti(response, wantedKeys)
        val pageHeader = buckets["pageHeaderViewModel"]?.firstOrNull()
        val legacy = buckets["c4TabbedHeaderRenderer"]?.firstOrNull()
        val metadata = directMetadata ?: buckets["channelMetadataRenderer"]?.firstOrNull()

        val channelId = metadata.s("externalId")
            ?: legacy.s("channelId")
            ?: requestedId

        val name = pageHeader.o("title").o("dynamicTextViewModel").o("text").s("content")
            ?.takeIf { it.isNotBlank() }
            ?: metadata.s("title")?.takeIf { it.isNotBlank() }
            ?: legacy.s("title")?.takeIf { it.isNotBlank() }

        val avatar = extractPageHeaderAvatar(pageHeader)
            ?: metadata.o("avatar").a("thumbnails").best()
            ?: legacy.o("avatar").a("thumbnails").best()

        val bannerUrl = pageHeader.o("banner").o("imageBannerViewModel").o("image").a("sources").best()
            ?: legacy.o("banner").a("thumbnails").best()
            ?: legacy.o("tvBanner").a("thumbnails").best()

        val metadataRows = pageHeader.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
        val metadataTexts = metadataRows.flatMap { it.a("metadataParts").orEmpty() }
            .mapNotNull { it.o("text").s("content")?.takeIf { t -> t.isNotBlank() } }
        val channelHandle = metadataTexts.firstOrNull { it.startsWith("@") }
            ?: legacy.o("channelHandleText").webText().takeIf { it.isNotBlank() }
        val subPart = metadataTexts.firstOrNull { it.contains("subscriber", ignoreCase = true) }
        val videoCountText = metadataTexts.firstOrNull { it.contains("video", ignoreCase = true) }
            ?: legacy.o("videosCountText").webText().takeIf { it.isNotBlank() }
        val subscriberCount = subPart ?: legacy.o("subscriberCountText").webText().takeIf { it.isNotBlank() }
        val description = metadata.s("description")?.takeIf { it.isNotBlank() }
            ?: pageHeader.o("description").o("descriptionPreviewViewModel").o("description").s("content")

        val subscribeRenderer = buckets["subscribeButtonRenderer"]?.firstOrNull()
        val subscribeViewModel = buckets["subscribeButtonViewModel"]?.firstOrNull()
        val stateEntityKey = subscribeViewModel?.s("subscribeStateEntityKey")
        val mutations = response.o("frameworkUpdates").o("entityBatchUpdate").a("mutations").orEmpty()
        val entitySubscribed = mutations.firstNotNullOfOrNull { entry ->
            val key = entry.s("entityKey").orEmpty()
            val state = entry.o("payload").o("subscribeStateEntity") ?: return@firstNotNullOfOrNull null
            if (stateEntityKey == key || key.contains(channelId)) {
                (state["subscribed"] as? JsonPrimitive)?.booleanOrNull
            } else {
                null
            }
        }
        val isSubscribed = subscribeRenderer?.let {
            (it["subscribed"] as? JsonPrimitive)?.booleanOrNull
        } ?: (subscribeViewModel?.get("isSubscribed") as? JsonPrimitive)?.booleanOrNull
            ?: (subscribeViewModel?.o("subscribeButtonContent")?.get("subscribed") as? JsonPrimitive)?.booleanOrNull
            ?: (subscribeViewModel?.o("subscribeButtonContent")?.get("isSubscribed") as? JsonPrimitive)?.booleanOrNull
            ?: entitySubscribed
            ?: false
        val subscription = SubscriptionState(
            channelId = subscribeRenderer.s("channelId") ?: subscribeViewModel.s("channelId") ?: channelId,
            subscribed = isSubscribed,
        )

        val seen = HashSet<String>()
        val videos = buildList {
            for (r in buckets["richItemRenderer"].orEmpty()) {
                val content = r.o("content")
                val video = parseWebVideoItem(content.o("videoRenderer"))
                    ?: parseLockupVideoItem(content.o("lockupViewModel"))
                    ?: continue
                val id = video.videoId ?: continue
                if (!seen.add(id)) continue
                add(
                    Song(
                        videoId = id,
                        title = video.title,
                        artist = listOfNotNull(
                            name?.takeIf { it.isNotBlank() },
                            video.subtitle.takeIf { it.isNotBlank() },
                        ).distinct().joinToString(" • "),
                        thumbnailUrl = video.thumbnailUrl,
                        durationText = video.durationText,
                        artistId = channelId,
                        isVideo = true,
                    ),
                )
            }
            for (rendererName in CHANNEL_VIDEO_RENDERER_KEYS) {
                for (r in buckets[rendererName].orEmpty()) {
                    val v = parseWebVideoItem(r) ?: continue
                    val id = v.videoId ?: continue
                    if (!seen.add(id)) continue
                    add(
                        Song(
                            videoId = id,
                            title = v.title,
                            artist = v.subtitle.ifBlank { name.orEmpty() },
                            thumbnailUrl = v.thumbnailUrl,
                            durationText = v.durationText,
                            artistId = channelId,
                            isVideo = true,
                        ),
                    )
                }
            }
            for (r in buckets["lockupViewModel"].orEmpty()) {
                val v = parseLockupVideoItem(r) ?: continue
                val id = v.videoId ?: continue
                if (!seen.add(id)) continue
                add(
                    Song(
                        videoId = id,
                        title = v.title,
                        artist = v.subtitle.ifBlank { name.orEmpty() },
                        thumbnailUrl = v.thumbnailUrl,
                        durationText = v.durationText,
                        artistId = channelId,
                        isVideo = true,
                    ),
                )
            }
        }

        val nextContinuation = continuationToken(response)
        return ArtistPage(
            songs = videos,
            moreSongsBrowseId = null,
            sections = emptyList(),
            thumbnailUrl = avatar,
            name = name,
            description = description,
            subscriberCountText = subscriberCount,
            bannerUrl = bannerUrl,
            channelHandle = channelHandle,
            videoCountText = videoCountText,
            moreSongsContinuation = nextContinuation,
            subscription = subscription,
        )
    }

    /** Parses Shorts (`shortsLockupViewModel` / `reelItemRenderer`) from a channel's Shorts tab. */
    fun parseWebChannelShorts(
        response: JsonObject,
        channelName: String? = null,
        channelId: String? = null,
        channelAvatar: String? = null,
    ): List<ShortVideo> {
        val seen = HashSet<String>()
        val out = mutableListOf<ShortVideo>()
        for (r in collectRenderers(response, "shortsLockupViewModel")) {
            val endpoint = r.o("onTap").o("innertubeCommand").o("reelWatchEndpoint") ?: continue
            val videoId = endpoint.s("videoId")?.takeIf { it.isNotBlank() } ?: continue
            if (!seen.add(videoId)) continue
            val meta = r.o("overlayMetadata")
            val primary = meta.o("primaryText").s("content").orEmpty().trim()
            val secondary = meta.o("secondaryText").s("content").orEmpty().trim()
            val fallback = r.s("accessibilityText")?.substringBeforeLast(" - play Short")?.trim().orEmpty()
            val title = primary.ifBlank { fallback }.ifBlank { "Short" }
            val thumb = r.o("thumbnail").a("sources").best()
                ?: r.o("thumbnailViewModel").o("thumbnailViewModel").o("image").a("sources").best()
                ?: endpoint.o("thumbnail").a("thumbnails").best()
                ?: "https://i.ytimg.com/vi/$videoId/frame0.jpg"
            out += ShortVideo(
                videoId = videoId,
                title = title,
                channelName = listOfNotNull(
                    channelName?.takeIf { it.isNotBlank() },
                    secondary.takeIf { it.isNotBlank() },
                ).joinToString(" • ").ifBlank { "Shorts" },
                channelId = channelId,
                channelAvatarUrl = channelAvatar,
                thumbnailUrl = upgradeVideoThumb(videoId, thumb),
                playerParams = endpoint.s("playerParams"),
            )
        }
        for (r in collectRenderers(response, "reelItemRenderer")) {
            val videoId = r.s("videoId")
                ?: r.o("navigationEndpoint").o("reelWatchEndpoint").s("videoId")
                ?: continue
            if (!seen.add(videoId)) continue
            val title = r.o("headline").webText().ifBlank { "Short" }
            val views = r.o("viewCountText").webText()
            val thumb = r.o("thumbnail").a("thumbnails").best()
                ?: "https://i.ytimg.com/vi/$videoId/frame0.jpg"
            out += ShortVideo(
                videoId = videoId,
                title = title,
                channelName = listOfNotNull(
                    channelName?.takeIf { it.isNotBlank() },
                    views.takeIf { it.isNotBlank() },
                ).joinToString(" • ").ifBlank { "Shorts" },
                channelId = channelId,
                channelAvatarUrl = channelAvatar,
                thumbnailUrl = upgradeVideoThumb(videoId, thumb),
            )
        }
        return out
    }

    /** Parses playlists from a channel's Playlists tab (`EglwbGF5bGlzdHPyBgQKAkIA`). */
    fun parseWebChannelPlaylists(response: JsonObject): List<ShelfItem> {
        val seen = HashSet<String>()
        return buildList {
            for (r in collectRenderers(response, "gridPlaylistRenderer")) {
                val id = r.s("playlistId") ?: continue
                val browseId = if (id.startsWith("VL")) id else "VL$id"
                if (!seen.add(browseId)) continue
                val title = r.o("title").webText().takeIf { it.isNotBlank() } ?: continue
                val count = r.o("videoCountShortText").webText()
                    .ifBlank { r.o("videoCountText").webText() }
                val thumb = r.o("thumbnail").a("thumbnails").best()
                add(
                    ShelfItem(
                        title = title,
                        subtitle = if (count.isNotBlank()) "$count videos" else "Playlist",
                        thumbnailUrl = thumb,
                        videoId = null,
                        browseId = browseId,
                        isVideo = false,
                    ),
                )
            }
            for (r in collectRenderers(response, "lockupViewModel")) {
                val contentType = r.s("contentType").orEmpty()
                if (!contentType.contains("PLAYLIST", ignoreCase = true)) continue
                val id = r.s("contentId") ?: continue
                val browseId = if (id.startsWith("VL")) id else "VL$id"
                if (!seen.add(browseId)) continue
                val meta = r.o("metadata").o("lockupMetadataViewModel")
                val title = meta.o("title").s("content")?.takeIf { it.isNotBlank() } ?: continue
                val rows = meta.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
                val sub = rows.flatMap { it.a("metadataParts").orEmpty() }
                    .mapNotNull { it.o("text").s("content")?.trim() }
                    .filter { it.isNotBlank() && !it.equals("View full playlist", ignoreCase = true) }
                    .joinToString(" • ")
                    .ifBlank { "Playlist" }
                val thumb = r.o("contentImage").o("collectionThumbnailViewModel")
                    .o("primaryThumbnail").o("thumbnailViewModel")
                    .o("image").a("sources").best()
                add(
                    ShelfItem(
                        title = title,
                        subtitle = sub,
                        thumbnailUrl = thumb,
                        videoId = null,
                        browseId = browseId,
                        isVideo = false,
                    ),
                )
            }
        }
    }

    /** Parses videos from a regular YouTube `WEB` playlist (`playlistVideoRenderer` / `lockupViewModel`). */
    fun parseWebPlaylistSongs(response: JsonObject): List<Song> {
        val seen = HashSet<String>()
        val playlistRows = buildList {
            for (r in collectRenderers(response, "playlistVideoRenderer")) {
                val videoId = r.s("videoId") ?: continue
                if (!seen.add(videoId)) continue
                val title = r.o("title").webText().takeIf { it.isNotBlank() } ?: continue
                val channel = r.o("shortBylineText").webText()
                val duration = extractWebDurationOrLive(r)
                val thumb = upgradeVideoThumb(videoId, r.o("thumbnail").a("thumbnails").best())
                add(
                    Song(
                        videoId = videoId,
                        title = title,
                        artist = channel,
                        thumbnailUrl = thumb,
                        durationText = duration,
                        isVideo = true,
                        setVideoId = r.s("setVideoId"),
                    ),
                )
            }
            for (r in collectRenderers(response, "playlistPanelVideoRenderer")) {
                val videoId = r.s("videoId") ?: continue
                if (!seen.add(videoId)) continue
                val title = r.o("title").webText().takeIf { it.isNotBlank() } ?: continue
                val byline = r.o("shortBylineText").a("runs") ?: r.o("longBylineText").a("runs")
                val channel = byline?.joinToString("") { it.s("text").orEmpty() }?.trim().orEmpty()
                val channelId = byline?.firstNotNullOfOrNull {
                    it.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                }
                val duration = extractWebDurationOrLive(r)
                val thumb = upgradeVideoThumb(videoId, r.o("thumbnail").a("thumbnails").best())
                add(
                    Song(
                        videoId = videoId,
                        title = title,
                        artist = channel,
                        thumbnailUrl = thumb,
                        durationText = duration,
                        artistId = channelId,
                        isVideo = true,
                        setVideoId = r.s("setVideoId"),
                    ),
                )
            }
        }
        // Only fall back to lockupViewModel when the response has no dedicated
        // playlist rows: YouTube's `next` response for a Mix puts unrelated
        // Watch-sidebar recommendations in lockupViewModel alongside the actual
        // Mix items in playlistPanelVideoRenderer.
        if (playlistRows.isNotEmpty()) return playlistRows
        return buildList {
            for (r in collectRenderers(response, "lockupViewModel")) {
                val item = parseLockupVideoItem(r) ?: continue
                val id = item.videoId ?: continue
                if (!seen.add(id)) continue
                add(
                    Song(
                        videoId = id,
                        title = item.title,
                        artist = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        durationText = item.durationText,
                        artistId = item.channelId,
                        channelAvatarUrl = item.channelAvatarUrl,
                        isVideo = true,
                    ),
                )
            }
        }
    }

    /** Parses the signed-in user's subscribed channels from `FEchannels` (`WEB`). */
    fun parseWebSubscribedChannels(response: JsonObject): List<SubscribedChannel> {
        val seen = HashSet<String>()
        return buildList {
            for (name in listOf("channelRenderer", "gridChannelRenderer")) {
                for (r in collectRenderers(response, name)) {
                    val channelId = r.s("channelId")
                        ?: r.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                        ?: continue
                    if (!channelId.startsWith("UC") || !seen.add(channelId)) continue
                    val title = r.o("title").webText().takeIf { it.isNotBlank() } ?: continue
                    var thumb = r.o("thumbnail").a("thumbnails").best()
                    if (thumb != null && thumb.startsWith("//")) thumb = "https:$thumb"
                    add(SubscribedChannel(channelId = channelId, title = title, thumbnailUrl = thumb))
                }
            }
        }
    }

    /** Extracts total item count from a `WEB` playlist header (`playlistHeaderRenderer` / `pageHeaderViewModel` / `playlistSidebarPrimaryInfoRenderer`). */
    fun parseWebPlaylistTotalCount(response: JsonObject): Int? {
        val candidates = buildList {
            for (h in collectRenderers(response, "playlistHeaderRenderer")) {
                add(h.o("numVideosText").webText())
                h.a("briefStats")?.forEach { add(it.webText()) }
                h.a("stats")?.forEach { add(it.webText()) }
            }
            for (s in collectRenderers(response, "playlistSidebarPrimaryInfoRenderer")) {
                s.a("stats")?.forEach { add(it.webText()) }
            }
            for (p in collectRenderers(response, "pageHeaderViewModel")) {
                p.o("metadata").o("contentMetadataViewModel").a("metadataRows")?.forEach { row ->
                    row.a("metadataParts")?.forEach { part ->
                        part.o("text").s("content")?.let(::add)
                    }
                }
            }
        }
        val countRegex = Regex("""^\s*([\d,.\s]+)\s+(?:videos?|tracks?|items?|films?|vidéos?|videos)\b""", RegexOption.IGNORE_CASE)
        for (raw in candidates) {
            val match = countRegex.find(raw) ?: continue
            val digits = match.groupValues[1].replace(Regex("[^0-9]"), "")
            digits.toIntOrNull()?.takeIf { it >= 0 }?.let { return it }
        }
        // Fallback: look for a standalone integer in sidebar stats ("342 videos" or "342").
        for (s in collectRenderers(response, "playlistSidebarPrimaryInfoRenderer")) {
            val firstStat = s.a("stats")?.firstOrNull()?.webText().orEmpty()
            val numMatch = Regex("""(\d[\d,]*)""").find(firstStat)?.groupValues?.get(1)
            val digits = numMatch?.replace(",", "")
            digits?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        }
        return null
    }

    /** Parses metadata, channel info, comments token, and Up Next videos from `next` (`WEB`). */
    fun parseWebWatchInfo(response: JsonObject): VideoWatchInfo {
        val primary = collectRenderers(response, "videoPrimaryInfoRenderer").firstOrNull()
        val videoTitle = primary.o("title").webText().takeIf { it.isNotBlank() }
        val secondary = collectRenderers(response, "videoSecondaryInfoRenderer").firstOrNull()
        val owner = secondary.o("owner").o("videoOwnerRenderer")
        val viewCountText = primary.o("viewCount").o("videoViewCountRenderer").o("shortViewCount").webText()
            .ifBlank { primary.o("viewCount").o("videoViewCountRenderer").o("viewCount").webText() }
            .takeIf { it.isNotBlank() }
        val publishedText = primary.o("relativeDateText").webText()
            .ifBlank { primary.o("dateText").webText() }
            .takeIf { it.isNotBlank() }
        val likeVm = primary.o("videoActions").o("menuRenderer").a("topLevelButtons").orEmpty()
            .firstNotNullOfOrNull { it.o("segmentedLikeDislikeButtonViewModel") }
            .o("likeButtonViewModel").o("likeButtonViewModel")
        val likeButton = likeVm.o("toggleButtonViewModel").o("toggleButtonViewModel")
        val defaultButton = likeButton.o("defaultButtonViewModel").o("buttonViewModel")
        val toggledButton = likeButton.o("toggledButtonViewModel").o("buttonViewModel")
        val likeFactoid = factoidLikeCount(response)
        val defaultLikeCount = extractButtonLikeCount(defaultButton) ?: likeFactoid
        val toggledLikeCount = extractButtonLikeCount(toggledButton) ?: likeFactoid
        val likeStateEntity = likeVm.o("likeStatusEntity")
        val likeStateEntityKey = likeVm.s("likeStatusEntityKey")
        val mutations = response.o("frameworkUpdates").o("entityBatchUpdate").a("mutations").orEmpty()
        val matchedLikeStatus = likeStateEntityKey?.let { key ->
            mutations.firstOrNull { it.s("entityKey") == key }
                ?.o("payload")?.o("likeStatusEntity")?.s("likeStatus")
        } ?: likeStateEntity?.s("likeStatus")
            ?: mutations.firstNotNullOfOrNull { m ->
                m.o("payload").o("likeStatusEntity").s("likeStatus")
            }
        val remoteLikeStatus = when {
            (likeButton?.get("isToggled") as? JsonPrimitive)?.booleanOrNull == true -> LikeStatus.LIKE
            matchedLikeStatus == "LIKE" -> LikeStatus.LIKE
            matchedLikeStatus == "DISLIKE" -> LikeStatus.DISLIKE
            else -> null
        }
        val likeCountText = if (remoteLikeStatus == LikeStatus.LIKE) {
            toggledLikeCount ?: defaultLikeCount
        } else {
            defaultLikeCount ?: toggledLikeCount
        }
        val likedCountText = toggledLikeCount ?: defaultLikeCount
        val collaborators = parseCollaboratorChannels(owner)
        val stackAvatars = owner.o("avatarStack").o("avatarStackViewModel").a("avatars").orEmpty()
            .mapNotNull { it.o("avatarViewModel").o("image").a("sources").best() }
        val channelId = owner.o("navigationEndpoint").o("browseEndpoint").s("browseId")
            ?: secondary.o("subscribeButton").o("subscribeButtonRenderer").s("channelId")
            ?: collaborators.firstOrNull()?.channelId
        val channelName = owner.o("title").webText().takeIf { it.isNotBlank() }
            ?: owner.o("attributedTitle").s("content")?.takeIf { it.isNotBlank() }
            ?: collaborators.takeIf { it.isNotEmpty() }?.joinToString(" & ") { it.name }
        val channelAvatar = owner.o("thumbnail").a("thumbnails").best()
            ?: collaborators.firstOrNull()?.avatarUrl
            ?: stackAvatars.firstOrNull()
        val subCount = owner.o("subscriberCountText").webText().takeIf { it.isNotBlank() }
            ?: collaborators.takeIf { it.size == 1 }?.firstOrNull()?.subtitle
        val attributedDesc = secondary.o("attributedDescription")
        val description = attributedDesc.s("content")
            ?: secondary.o("description").webText()
        val descriptionLinks = extractDescriptionLinks(attributedDesc)

        val contents = response.o("contents").o("twoColumnWatchNextResults")
            .o("results").o("results").a("contents").orEmpty()
        val commentsSection = contents.firstNotNullOfOrNull { entry ->
            entry.o("itemSectionRenderer")?.takeIf {
                it.s("sectionIdentifier") == "comment-item-section"
            }
        }
        val commentsContinuation = commentsSection?.let { continuationToken(it) }
            ?: response.a("engagementPanels").orEmpty().firstNotNullOfOrNull { panel ->
                val p = panel.o("engagementPanelSectionListRenderer")
                if (p.s("panelIdentifier")?.contains("comments") == true) continuationToken(panel) else null
            }
        val commentCount = response.a("engagementPanels").orEmpty()
            .firstNotNullOfOrNull { panel ->
                val p = panel.o("engagementPanelSectionListRenderer")
                if (p.s("panelIdentifier")?.contains("comments") == true) {
                    p.o("header").o("engagementPanelTitleHeaderRenderer").o("contextualInfo").webText()
                        .takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
        return VideoWatchInfo(
            title = videoTitle,
            description = description,
            likeCountText = likeCountText,
            likedCountText = likedCountText,
            commentCountText = commentCount,
            viewCountText = viewCountText,
            publishedText = publishedText,
            channelId = channelId,
            channelName = channelName,
            channelAvatarUrl = channelAvatar,
            subscriberCountText = subCount,
            channels = collaborators,
            descriptionLinks = descriptionLinks,
            commentsContinuation = commentsContinuation,
            relatedVideos = parseWebNextRelated(response),
            likeStatus = remoteLikeStatus,
        )
    }

    /** Parses a page of comments (or replies) from `next` continuation (`commentEntityPayload` or `commentRenderer`). */
    fun parseWebComments(response: JsonObject): VideoCommentsResult {
        val mutations = response.o("frameworkUpdates").o("entityBatchUpdate")
            .a("mutations").orEmpty()
            .mapNotNull { m ->
                val obj = m as? JsonObject ?: return@mapNotNull null
                val key = obj.s("entityKey") ?: return@mapNotNull null
                key to obj["payload"]
            }.toMap()

        // Map commentKey -> (repliesContinuation, pinned) from enclosing commentThreadRenderer nodes.
        val repliesByCommentKey = HashMap<String, String>()
        val repliesByCommentId = HashMap<String, String>()
        val pinnedCommentKeys = HashSet<String>()
        for (thread in collectRenderers(response, "commentThreadRenderer")) {
            val t = thread.o("commentThreadRenderer") ?: thread
            val vm = t.o("commentViewModel")?.o("commentViewModel") ?: t.o("commentViewModel")
            val cKey = vm?.s("commentKey")
            val cId = t.o("comment").o("commentRenderer").s("commentId")
                ?: vm?.s("commentId")
            if (vm?.s("pinnedText")?.isNotBlank() == true && cKey != null) {
                pinnedCommentKeys += cKey
            }
            val replyCont = t.o("replies").o("commentRepliesRenderer").a("contents").orEmpty()
                .firstNotNullOfOrNull { item ->
                    val cont = item.o("continuationItemRenderer") ?: return@firstNotNullOfOrNull null
                    cont.o("continuationEndpoint").o("continuationCommand").s("token")
                        ?.takeIf { it.isNotBlank() }
                        ?: cont.o("button").o("buttonRenderer").o("command").o("continuationCommand").s("token")
                            ?.takeIf { it.isNotBlank() }
                }
            if (replyCont != null) {
                if (cKey != null) repliesByCommentKey[cKey] = replyCont
                if (cId != null) repliesByCommentId[cId] = replyCont
            }
        }

        // Top-level createCommentParams + sort options (Top / Newest) from commentsHeaderRenderer.
        var createCommentParams: String? = null
        val sortTokens = mutableListOf<Pair<String, String>>()
        for (header in collectRenderers(response, "commentsHeaderRenderer")) {
            val h = header.o("commentsHeaderRenderer") ?: header
            if (createCommentParams == null) {
                createCommentParams = h.findString("createCommentParams")?.takeIf { it.isNotBlank() }
            }
            if (sortTokens.isEmpty()) {
                h.o("sortMenu").o("sortFilterSubMenuRenderer").a("subMenuItems").orEmpty()
                    .forEach { item ->
                        val label = item.s("title")?.trim().orEmpty()
                        val token = item.o("serviceEndpoint").o("continuationCommand").s("token")
                            ?.takeIf { it.isNotBlank() }
                        if (label.isNotEmpty() && token != null) {
                            sortTokens += label to token
                        }
                    }
            }
        }
        if (createCommentParams == null) {
            createCommentParams = response.findString("createCommentParams")?.takeIf { it.isNotBlank() }
        }

        fun extractActionToken(obj: JsonObject?, commandName: String): String? =
            obj?.o(commandName)?.o("innertubeCommand")?.o("performCommentActionEndpoint")?.s("action")
                ?.takeIf { it.isNotBlank() }
                ?: obj?.o(commandName)?.findString("action")?.takeIf { it.isNotBlank() }

        fun extractReplyParams(surface: JsonObject?): String? =
            surface?.o("replyCommand")?.findString("createReplyParams")?.takeIf { it.isNotBlank() }
                ?: surface?.findString("createReplyParams")?.takeIf { it.isNotBlank() }

        val comments = mutableListOf<VideoComment>()
        val seen = HashSet<String>()
        var needsChannelCreation = false

        for (vm in collectRenderers(response, "commentViewModel")) {
            val model = vm.o("commentViewModel") ?: vm
            val key = model.s("commentKey") ?: continue
            val entity = mutations[key].o("commentEntityPayload") ?: continue
            val props = entity.o("properties") ?: continue
            val author = entity.o("author")
            val toolbar = entity.o("toolbar")
            val toolbarState = model.s("toolbarStateKey")
                ?.let { mutations[it].o("engagementToolbarStateEntityPayload") }
            val toolbarSurface = model.s("toolbarSurfaceKey")
                ?.let { mutations[it].o("engagementToolbarSurfaceEntityPayload") }
            val commentSurface = model.s("commentSurfaceKey")
                ?.let { mutations[it].o("commentSurfaceEntityPayload") }
            val id = props.s("commentId") ?: continue
            if (!seen.add(id)) continue
            val text = props.o("content").s("content")
                ?.takeIf { it.isNotBlank() }
                ?: props.o("content").webText().takeIf { it.isNotBlank() }
                ?: continue
            var avatar = author.s("avatarThumbnailUrl")?.takeIf { it.isNotBlank() }
                ?: entity.o("avatar").o("image").a("sources")?.lastOrNull().s("url")
            if (avatar != null && avatar.startsWith("//")) avatar = "https:$avatar"
            val likeState = toolbarState?.s("likeState")
            val heartState = toolbarState?.s("heartState")
            val replyCount = toolbar?.s("replyCount")?.trim()?.takeIf { it.isNotBlank() && it != "0" }
            val isPinned = key in pinnedCommentKeys ||
                model.s("pinnedText")?.isNotBlank() == true
            val likeAct = extractActionToken(toolbarSurface, "likeCommand")
            val unlikeAct = extractActionToken(toolbarSurface, "unlikeCommand")
            val dislikeAct = extractActionToken(toolbarSurface, "dislikeCommand")
            val undislikeAct = extractActionToken(toolbarSurface, "undislikeCommand")
            val replyAct = extractReplyParams(toolbarSurface)
                ?: commentSurface?.findString("createReplyParams")?.takeIf { it.isNotBlank() }
                ?: model.findString("createReplyParams")?.takeIf { it.isNotBlank() }
            val editAct = commentSurface?.findString("updateCommentParams")?.takeIf { it.isNotBlank() }
                ?: model.findString("updateCommentParams")?.takeIf { it.isNotBlank() }
                ?: toolbarSurface?.findString("updateCommentParams")?.takeIf { it.isNotBlank() }
                ?: entity.findString("updateCommentParams")?.takeIf { it.isNotBlank() }
            val menuContainers = listOfNotNull(
                commentSurface?.o("menu"),
                commentSurface?.o("actionMenu"),
                model.o("actionMenu"),
                toolbarSurface?.o("actionMenu"),
                entity.o("actionMenu"),
            )
            val deleteAct = menuContainers.firstNotNullOfOrNull { container ->
                collectRenderers(container, "menuServiceItemRenderer").firstNotNullOfOrNull { item ->
                    val label = item.o("text").webText()
                    if (label.contains("delete", ignoreCase = true)) {
                        item.o("serviceEndpoint").o("performCommentActionEndpoint").s("action")
                            ?.takeIf { it.isNotBlank() }
                            ?: item.o("serviceEndpoint").findString("action")?.takeIf { it.isNotBlank() }
                    } else null
                } ?: collectRenderers(container, "listItemViewModel").firstNotNullOfOrNull { item ->
                    val label = item.o("title").s("content").orEmpty()
                    if (label.contains("delete", ignoreCase = true)) {
                        item.findString("action")?.takeIf { it.isNotBlank() }
                    } else null
                }
            }
            val replyLevel = props.s("replyLevel")?.toIntOrNull()
                ?: model.s("replyLevel")?.toIntOrNull()
                ?: 0
            if (likeAct == null && replyAct == null &&
                toolbarSurface?.get("replyCommand")?.toString()?.contains("/create_channel") == true
            ) {
                needsChannelCreation = true
            }
            comments += VideoComment(
                id = id,
                author = author.s("displayName").orEmpty(),
                authorAvatarUrl = avatar,
                publishedText = props.s("publishedTime").orEmpty(),
                text = text,
                likeCountText = toolbar?.s("likeCountNotliked")?.trim()?.takeIf { it.isNotBlank() && it != "0" },
                likedCountText = toolbar?.s("likeCountLiked")?.trim()?.takeIf { it.isNotBlank() && it != "0" },
                isLiked = likeState == "TOOLBAR_LIKE_STATE_LIKED",
                isDisliked = likeState == "TOOLBAR_LIKE_STATE_DISLIKED",
                likeActionToken = likeAct,
                unlikeActionToken = unlikeAct,
                dislikeActionToken = dislikeAct,
                undislikeActionToken = undislikeAct,
                replyCountText = replyCount,
                repliesContinuation = repliesByCommentKey[key] ?: repliesByCommentId[id],
                replyParams = replyAct,
                isPinned = isPinned,
                isHearted = heartState == "TOOLBAR_HEART_STATE_HEARTED",
                isCreator = author?.b("isCreator") == true,
                editParams = editAct,
                deleteActionToken = deleteAct,
                isOwnComment = editAct != null || deleteAct != null,
                replyLevel = replyLevel,
            )
        }

        if (comments.isEmpty()) {
            for (r in collectRenderers(response, "commentRenderer")) {
                val id = r.s("commentId") ?: continue
                if (!seen.add(id)) continue
                val text = r.o("contentText").webText().takeIf { it.isNotBlank() } ?: continue
                val buttons = r.o("actionButtons").o("commentActionButtonsRenderer")
                val likeBtn = buttons?.o("likeButton")?.o("toggleButtonRenderer")
                val dislikeBtn = buttons?.o("dislikeButton")?.o("toggleButtonRenderer")
                val replyBtn = buttons?.o("replyButton")?.o("buttonRenderer")
                val legacyLikeAction = likeBtn?.o("defaultServiceEndpoint")
                    ?.o("performCommentActionEndpoint")?.s("action")?.takeIf { it.isNotBlank() }
                val legacyUnlikeAction = likeBtn?.o("toggledServiceEndpoint")
                    ?.o("performCommentActionEndpoint")?.s("action")?.takeIf { it.isNotBlank() }
                val legacyDislikeAction = dislikeBtn?.o("defaultServiceEndpoint")
                    ?.o("performCommentActionEndpoint")?.s("action")?.takeIf { it.isNotBlank() }
                val legacyUndislikeAction = dislikeBtn?.o("toggledServiceEndpoint")
                    ?.o("performCommentActionEndpoint")?.s("action")?.takeIf { it.isNotBlank() }
                val legacyReplyParams = replyBtn?.findString("createReplyParams")?.takeIf { it.isNotBlank() }
                val legacyEditParams = r.o("actionMenu")?.findString("updateCommentParams")?.takeIf { it.isNotBlank() }
                val legacyDeleteAct = r.o("actionMenu")?.o("menuRenderer")?.a("items").orEmpty()
                    .firstNotNullOfOrNull { item ->
                        val svc = item.o("menuServiceItemRenderer") ?: return@firstNotNullOfOrNull null
                        if (svc.o("text").webText().contains("delete", ignoreCase = true)) {
                            svc.o("serviceEndpoint").o("performCommentActionEndpoint").s("action")
                                ?.takeIf { it.isNotBlank() }
                        } else null
                    }
                val replyCountInt = r.s("replyCount")?.toIntOrNull()
                comments += VideoComment(
                    id = id,
                    author = r.o("authorText").webText(),
                    authorAvatarUrl = r.o("authorThumbnail").a("thumbnails").best(),
                    publishedText = r.o("publishedTimeText").webText(),
                    text = text,
                    likeCountText = r.o("voteCount").webText().takeIf { it.isNotBlank() && it != "0" },
                    isLiked = likeBtn?.b("isToggled") == true,
                    isDisliked = dislikeBtn?.b("isToggled") == true,
                    likeActionToken = legacyLikeAction,
                    unlikeActionToken = legacyUnlikeAction,
                    dislikeActionToken = legacyDislikeAction,
                    undislikeActionToken = legacyUndislikeAction,
                    replyCountText = replyCountInt?.takeIf { it > 0 }?.toString(),
                    repliesContinuation = repliesByCommentId[id],
                    replyParams = legacyReplyParams,
                    isPinned = r.o("pinnedCommentBadge") != null,
                    isHearted = buttons?.o("creatorHeart")?.o("creatorHeartRenderer")?.b("isHearted") == true,
                    isCreator = r.b("authorIsChannelOwner") == true,
                    editParams = legacyEditParams,
                    deleteActionToken = legacyDeleteAct,
                    isOwnComment = legacyEditParams != null || legacyDeleteAct != null,
                )
            }
        }

        // Only return list-level continuation (never accidentally return a thread's reply token).
        val topContinuation = response.a("onResponseReceivedEndpoints").orEmpty()
            .asSequence()
            .flatMap { ep ->
                val obj = ep as? JsonObject ?: return@flatMap emptySequence()
                val items = obj.o("reloadContinuationItemsCommand")?.a("continuationItems")
                    ?: obj.o("appendContinuationItemsAction")?.a("continuationItems")
                    ?: return@flatMap emptySequence()
                items.asSequence()
            }
            .firstNotNullOfOrNull { item ->
                val cont = item.o("continuationItemRenderer") ?: return@firstNotNullOfOrNull null
                cont.o("continuationEndpoint").o("continuationCommand").s("token")
                    ?.takeIf { it.isNotBlank() }
                    ?: cont.o("button").o("buttonRenderer").o("command").o("continuationCommand").s("token")
                        ?.takeIf { it.isNotBlank() }
            }
            ?: continuationToken(response)

        return VideoCommentsResult(
            comments = comments,
            continuation = topContinuation,
            createCommentParams = if (needsChannelCreation) null else createCommentParams,
            sortTokens = sortTokens,
            needsChannelCreation = needsChannelCreation,
        )
    }

    /** Parses the newly created comment/reply returned by `create_comment` or `create_comment_reply`, if present. */
    fun parseCreatedComment(response: JsonObject): VideoComment? =
        parseWebComments(response).comments.firstOrNull()

    /** Parses YouTube Watch History (`FEhistory` via `WEB`) into playable [Song] entries (newest first). */
    fun parseWebHistory(response: JsonObject): List<Song> {
        val seen = HashSet<String>()
        val out = mutableListOf<Song>()

        fun extractFeedbackToken(renderer: JsonObject): String? {
            renderer.o("menu").o("menuRenderer").a("items").orEmpty().forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                val ep = obj.o("menuServiceItemRenderer").o("serviceEndpoint")
                val token = ep.o("feedbackEndpoint").s("feedbackToken")
                if (!token.isNullOrBlank()) return token
            }
            return null
        }

        fun walk(element: JsonElement?) {
            when (element) {
                is JsonObject -> {
                    element["videoRenderer"]?.let { it as? JsonObject }?.let { r ->
                        parseWebVideoRenderer(r)?.let { song ->
                            if (seen.add(song.videoId)) {
                                out += song.copy(feedbackToken = extractFeedbackToken(r))
                            }
                        }
                        return
                    }
                    element["lockupViewModel"]?.let { it as? JsonObject }?.let { r ->
                        parseLockupVideo(r)?.let { song ->
                            if (seen.add(song.videoId)) out += song
                        }
                        return
                    }
                    element["shortsLockupViewModel"]?.let { it as? JsonObject }?.let { r ->
                        val endpoint = r.o("onTap").o("innertubeCommand").o("reelWatchEndpoint")
                        val videoId = endpoint.s("videoId")
                        if (videoId != null && seen.add(videoId)) {
                            val meta = r.o("overlayMetadata")
                            val title = meta.o("primaryText").s("content")?.takeIf { it.isNotBlank() } ?: "Short"
                            val secondary = meta.o("secondaryText").s("content").orEmpty()
                            val thumb = r.o("thumbnailViewModel").o("thumbnailViewModel").o("image").a("sources").best()
                                ?: endpoint.o("thumbnail").a("thumbnails").best()
                                ?: "https://i.ytimg.com/vi/$videoId/frame0.jpg"
                            out += Song(
                                videoId = videoId,
                                title = title,
                                artist = secondary.ifBlank { "Shorts" },
                                thumbnailUrl = thumb,
                                isVideo = true,
                                isShort = true,
                            )
                        }
                        return
                    }
                    element["reelItemRenderer"]?.let { it as? JsonObject }?.let { r ->
                        val videoId = r.s("videoId")
                            ?: r.o("navigationEndpoint").o("reelWatchEndpoint").s("videoId")
                        if (videoId != null && seen.add(videoId)) {
                            val title = r.o("headline").webText().ifBlank { "Short" }
                            val views = r.o("viewCountText").webText()
                            val thumb = r.o("thumbnail").a("thumbnails").best()
                                ?: "https://i.ytimg.com/vi/$videoId/frame0.jpg"
                            out += Song(
                                videoId = videoId,
                                title = title,
                                artist = views.ifBlank { "Shorts" },
                                thumbnailUrl = thumb,
                                isVideo = true,
                                isShort = true,
                            )
                        }
                        return
                    }
                    for (value in element.values) walk(value)
                }
                is JsonArray -> for (item in element) walk(item)
                else -> Unit
            }
        }

        walk(response)
        return out
    }

    /** Parses related/up-next videos from `youtube.com/youtubei/v1/next` (`WEB`). */
    fun parseWebNextRelated(response: JsonObject): List<Song> {
        val seen = HashSet<String>()
        return buildList {
            for (r in collectRenderers(response, "compactVideoRenderer")) {
                parseWebVideoRenderer(r)?.let { if (seen.add(it.videoId)) add(it) }
            }
            for (r in collectRenderers(response, "lockupViewModel")) {
                parseLockupVideo(r)?.let { if (seen.add(it.videoId)) add(it) }
            }
        }
    }

    /**
     * Extracts ad-free Shorts entries and the next-page continuation token from
     * `reel/reel_watch_sequence`. Filters out ad creatives (`REEL_VIDEO_TYPE_AD`
     * and `adClientParams.isAd == true`).
     */
    fun parseReelSequence(response: JsonObject): Pair<List<ReelSequenceEntry>, String?> {
        val entries = response.a("entries").orEmpty().mapNotNull { entry ->
            val endpoint = entry.o("command").o("reelWatchEndpoint") ?: return@mapNotNull null
            val videoId = endpoint.s("videoId")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val isAd = endpoint.s("videoType") == "REEL_VIDEO_TYPE_AD" ||
                (endpoint.o("adClientParams")?.get("isAd") as? JsonPrimitive)?.booleanOrNull == true
            if (isAd) return@mapNotNull null
            ReelSequenceEntry(
                videoId = videoId,
                playerParams = endpoint.s("playerParams"),
                posterUrl = endpoint.o("thumbnail").a("thumbnails").best(),
            )
        }
        val continuation = response.s("continuation")?.takeIf { it.isNotBlank() }
            ?: response.o("continuationEndpoint")?.let { ep ->
                ep.o("continuationCommand").s("token")
                    ?: ep.o("reelWatchSequenceEndpoint").s("sequenceParams")
            }?.takeIf { it.isNotBlank() }
        return entries to continuation
    }

    /** Builds a [ShortVideo] from `reel/reel_item_watch` overlay + sequence fallback. */
    fun parseReelItemWatch(
        entry: ReelSequenceEntry,
        response: JsonObject,
    ): ShortVideo {
        val overlay = response.o("overlay").o("reelPlayerOverlayRenderer")
        val header = overlay.o("reelPlayerHeaderSupportedRenderers").o("reelPlayerHeaderRenderer")
        val playerOverlay = overlay.o("playerOverlay").o("reelPlayerOverlayViewModel")
        val items = (playerOverlay?.get("metapanel") ?: overlay?.get("metapanel"))
            .o("reelMetapanelViewModel").a("metadataItems").orEmpty()
        val channelBar = items.firstNotNullOfOrNull { it.o("reelChannelBarViewModel") }
        val buttons = (playerOverlay?.get("actionBar") ?: overlay?.get("buttonBar"))
            .o("reelActionBarViewModel").a("buttonViewModels").orEmpty()
        val likeButton = buttons.firstNotNullOfOrNull { it.o("likeButtonViewModel") }
            .o("toggleButtonViewModel").o("toggleButtonViewModel")

        val title = items.firstNotNullOfOrNull {
            it.o("shortsVideoTitleViewModel").o("text").s("content")
        }?.takeIf { it.isNotBlank() }
            ?: header.o("reelTitleText").webText().takeIf { it.isNotBlank() }
            ?: "YouTube Short"
        val shortCollaborators = parseShortCollaboratorChannels(channelBar)
        val rawChannelBarName = channelBar.o("channelName").s("content")?.trim()?.takeIf { it.isNotBlank() }
        val descHeaderChannelName = response.a("engagementPanels").orEmpty()
            .firstNotNullOfOrNull { panel ->
                collectRenderers(panel, "videoDescriptionHeaderRenderer")
                    .firstOrNull()
                    ?.o("channel")
                    ?.webText()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
            }
        val authorName = descHeaderChannelName
            ?: response.o("playerResponse").o("videoDetails").s("author")?.trim()?.takeIf { it.isNotBlank() }
            ?: response.o("playerResponse").o("microformat").o("playerMicroformatRenderer").s("ownerChannelName")?.trim()?.takeIf { it.isNotBlank() }
            ?: response.o("videoDetails").s("author")?.trim()?.takeIf { it.isNotBlank() }
        val headerChannelName = header.o("channelTitleText").webText().trim().takeIf { it.isNotBlank() }
        val channelName = when {
            shortCollaborators.isNotEmpty() -> shortCollaborators.joinToString(" and ") { it.name }
            authorName != null && !authorName.startsWith("@") -> authorName
            rawChannelBarName != null && !rawChannelBarName.startsWith("@") -> rawChannelBarName
            headerChannelName != null && !headerChannelName.startsWith("@") -> headerChannelName
            else -> authorName ?: rawChannelBarName ?: headerChannelName ?: "YouTube"
        }
        val channelAvatar = channelBar
            .o("decoratedAvatarViewModel").o("decoratedAvatarViewModel")
            .o("avatar").o("avatarViewModel").o("image").a("sources").best()
            ?: header.o("channelThumbnail").a("thumbnails").best()
        val defaultButton = likeButton.o("defaultButtonViewModel").o("buttonViewModel")
        val toggledButton = likeButton.o("toggledButtonViewModel").o("buttonViewModel")
        val likeFactoid = factoidLikeCount(response)
        val defaultLikeCount = extractButtonLikeCount(defaultButton)
        val toggledLikeCount = extractButtonLikeCount(toggledButton)
        val rendererLikeObj = overlay.o("likeButton").o("likeButtonRenderer")
        val rendererLikeCount = com.music.bitchord.data.model.LikeCountFormatter.cleanTitle(
            rendererLikeObj.o("likeCountText").webText(),
        ) ?: (rendererLikeObj?.get("likeCount") as? JsonPrimitive)?.contentOrNull?.takeIf {
            it.isNotBlank() && it != "0"
        } ?: likeFactoid
        val shortMutations = response.o("frameworkUpdates").o("entityBatchUpdate").a("mutations").orEmpty()
        val shortLikeStatus = when {
            (likeButton?.get("isToggled") as? JsonPrimitive)?.booleanOrNull == true -> LikeStatus.LIKE
            overlay.o("likeButton").o("likeButtonRenderer").s("likeStatus") == "LIKE" -> LikeStatus.LIKE
            overlay.o("likeButton").o("likeButtonRenderer").s("likeStatus") == "DISLIKE" -> LikeStatus.DISLIKE
            shortMutations.any { it.o("payload").o("likeStatusEntity").s("likeStatus") == "LIKE" } -> LikeStatus.LIKE
            shortMutations.any { it.o("payload").o("likeStatusEntity").s("likeStatus") == "DISLIKE" } -> LikeStatus.DISLIKE
            else -> LikeStatus.INDIFFERENT
        }
        val likeCountText = if (shortLikeStatus == LikeStatus.LIKE) {
            toggledLikeCount ?: rendererLikeCount ?: defaultLikeCount
        } else {
            defaultLikeCount ?: rendererLikeCount ?: toggledLikeCount
        }
        val likedCountText = toggledLikeCount ?: defaultLikeCount ?: rendererLikeCount
        val poster = entry.posterUrl
            ?.takeIf { it.isNotBlank() }
            ?: "https://i.ytimg.com/vi/${entry.videoId}/frame0.jpg"
        val channelId = channelBar.o("channelName").a("commandRuns")
            ?.firstNotNullOfOrNull {
                it.o("onTap").o("innertubeCommand").o("browseEndpoint").s("browseId")
            }
            ?: header.o("channelNavigationEndpoint").o("browseEndpoint").s("browseId")
            ?: shortCollaborators.firstOrNull()?.channelId
        val resolvedChannelAvatar = channelAvatar ?: shortCollaborators.firstOrNull()?.avatarUrl
        val commentPanel = response.a("engagementPanels").orEmpty()
            .firstOrNull { panel ->
                val p = panel.o("engagementPanelSectionListRenderer")
                val panelId = p.s("panelIdentifier").orEmpty()
                val headerTitle = p.o("header").o("engagementPanelTitleHeaderRenderer")
                    .o("title").webText()
                panelId.contains("comments", ignoreCase = true) ||
                    headerTitle.contains("comment", ignoreCase = true)
            }
        val commentsToken = commentPanel?.let { continuationToken(it) }
        val commentCountText = commentPanel
            ?.o("engagementPanelSectionListRenderer")
            ?.o("header")
            ?.o("engagementPanelTitleHeaderRenderer")
            ?.o("contextualInfo")
            ?.webText()
            ?.takeIf { it.isNotBlank() }
        var descObj: JsonObject? = null
        val desc = response.a("engagementPanels").orEmpty()
            .firstNotNullOfOrNull { panel ->
                val body = collectRenderers(panel, "expandableVideoDescriptionBodyRenderer").firstOrNull()
                val attrBody = body?.o("attributedDescriptionBodyText")?.takeIf { !it.s("content").isNullOrBlank() }
                val attrDesc = body?.o("attributedDescription")?.takeIf { !it.s("content").isNullOrBlank() }
                descObj = attrBody ?: attrDesc
                attrBody?.s("content")
                    ?: body?.o("descriptionBodyText")?.webText()?.takeIf { it.isNotBlank() }
                    ?: attrDesc?.s("content")
            } ?: header.o("timestampText").webText().takeIf { it.isNotBlank() }
        val shortDescLinks = extractDescriptionLinks(descObj)
        return ShortVideo(
            videoId = entry.videoId,
            title = title,
            channelName = channelName,
            channelId = channelId,
            channelAvatarUrl = resolvedChannelAvatar,
            thumbnailUrl = poster,
            likeCountText = likeCountText,
            likedCountText = likedCountText,
            commentCountText = commentCountText,
            playerParams = entry.playerParams,
            description = desc,
            descriptionLinks = shortDescLinks,
            commentsContinuation = commentsToken,
            likeStatus = shortLikeStatus,
            channels = shortCollaborators,
        )
    }

    private fun parseShortCollaboratorChannels(channelBar: JsonObject?): List<WatchChannel> {
        if (channelBar == null) return emptyList()
        val dialogRoot = channelBar.o("channelName").a("commandRuns")
            ?.firstNotNullOfOrNull { it.o("onTap").o("innertubeCommand").o("showDialogCommand") }
            ?: channelBar.o("avatarStackViewModel").o("avatarStackViewModel")
                .o("rendererContext").o("commandContext").o("onTap")
                .o("innertubeCommand").o("showDialogCommand")
            ?: return emptyList()
        val stackAvatars = channelBar.o("avatarStackViewModel").o("avatarStackViewModel")
            .a("avatars").orEmpty()
            .mapNotNull { it.o("avatarViewModel").o("image").a("sources").best() }
        return parseCollaboratorListItems(dialogRoot, stackAvatars)
    }

    private fun parseCollaboratorChannels(owner: JsonObject?): List<WatchChannel> {
        val dialogRoot = owner?.o("navigationEndpoint")?.o("showDialogCommand") ?: return emptyList()
        val stackAvatars = owner.o("avatarStack").o("avatarStackViewModel").a("avatars").orEmpty()
            .mapNotNull { it.o("avatarViewModel").o("image").a("sources").best() }
        return parseCollaboratorListItems(dialogRoot, stackAvatars)
    }

    private fun parseCollaboratorListItems(
        dialogRoot: JsonObject,
        stackAvatars: List<String>,
    ): List<WatchChannel> {
        val out = mutableListOf<WatchChannel>()
        val seen = HashSet<String>()
        for (item in collectRenderers(dialogRoot, "listItemViewModel")) {
            val browseId = item.o("title").a("commandRuns")
                ?.firstNotNullOfOrNull { it.o("onTap").o("innertubeCommand").o("browseEndpoint").s("browseId") }
                ?: item.o("rendererContext").o("commandContext").o("onTap")
                    .o("innertubeCommand").o("browseEndpoint").s("browseId")
                ?: item.o("trailingAccessory").o("buttonViewModel").o("onTap")
                    .o("innertubeCommand").o("browseEndpoint").s("browseId")
                ?: continue
            val name = item.o("title").s("content")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            if (!seen.add(browseId)) continue
            val avatar = item.o("leadingAccessory").o("avatarViewModel").o("image").a("sources")
                .best()
                ?: stackAvatars.getOrNull(out.size)
            val subtitle = item.o("subtitle").s("content")
                ?.replace(Regex("[\u200E\u200F\u2068\u2069]"), "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            out += WatchChannel(
                name = name,
                channelId = browseId,
                avatarUrl = avatar,
                subtitle = subtitle,
            )
        }
        return out
    }

    private fun extractDescriptionLinks(attributed: JsonObject?): List<DescriptionLink> {
        val content = attributed?.s("content") ?: return emptyList()
        val runs = attributed.a("commandRuns") ?: return emptyList()
        val out = mutableListOf<DescriptionLink>()
        for (el in runs) {
            val obj = el as? JsonObject ?: continue
            val start = (obj["startIndex"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: continue
            val len = (obj["length"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: continue
            if (start < 0 || len <= 0 || start + len > content.length) continue
            val cmd = obj.o("onTap").o("innertubeCommand") ?: continue
            val rawUrl = cmd.o("urlEndpoint").s("url")
                ?: cmd.o("commandMetadata").o("webCommandMetadata")
                    .takeIf { it.s("webPageType") == "WEB_PAGE_TYPE_UNKNOWN" }
                    ?.s("url")
                ?: continue
            val resolved = unwrapYouTubeRedirect(rawUrl) ?: continue
            out += DescriptionLink(startIndex = start, length = len, url = resolved)
        }
        return out
    }

    private fun unwrapYouTubeRedirect(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val normalized = if (trimmed.startsWith("/redirect")) "https://www.youtube.com$trimmed" else trimmed
        if (normalized.contains("youtube.com/redirect")) {
            val query = normalized.substringAfter('?', "")
            for (part in query.split('&')) {
                if (part.startsWith("q=")) {
                    val decoded = runCatching {
                        java.net.URLDecoder.decode(part.removePrefix("q="), "UTF-8")
                    }.getOrNull()
                    if (!decoded.isNullOrBlank()) return decoded
                }
            }
        }
        return normalized
    }

    private fun extractButtonLikeCount(buttonModel: JsonObject?): String? =
        com.music.bitchord.data.model.LikeCountFormatter.cleanTitle(buttonModel.s("title"))
            ?: com.music.bitchord.data.model.LikeCountFormatter.extractFromAccessibility(buttonModel.s("accessibilityText"))

    private fun factoidLikeCount(response: JsonObject): String? {
        for (f in collectRenderers(response, "factoidRenderer")) {
            val label = f.o("label").s("simpleText") ?: f.o("label").webText()
            if (label.equals("Likes", ignoreCase = true) || label.equals("Like", ignoreCase = true)) {
                val value = f.o("value").s("simpleText") ?: f.o("value").webText()
                val clean = com.music.bitchord.data.model.LikeCountFormatter.cleanTitle(value)
                if (clean != null && clean != "0") return clean
            }
        }
        return null
    }

    private fun parseWebVideoItem(renderer: JsonObject?): ShelfItem? {
        if (isHomeShortRenderer(renderer)) return null
        val song = parseWebVideoRenderer(renderer) ?: return null
        val avatar = song.channelAvatarUrl
            ?: renderer.o("channelThumbnailSupportedRenderers")
                .o("channelThumbnailWithLinkRenderer").o("thumbnail").a("thumbnails").best()
            ?: renderer.o("channelThumbnail").a("thumbnails").best()
        val (feedbackToken, channelFeedbackToken) = extractWebHomeFeedbackTokens(renderer)
        return ShelfItem(
            title = song.title,
            subtitle = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            videoId = song.videoId,
            browseId = null,
            isVideo = true,
            durationText = song.durationText,
            channelAvatarUrl = avatar,
            channelId = song.artistId,
            feedbackToken = feedbackToken,
            channelFeedbackToken = channelFeedbackToken,
        )
    }

    private fun parseLockupVideoItem(renderer: JsonObject?): ShelfItem? {
        if (renderer == null) return null
        // Skip vertical Shorts inside home lockups so Shorts live in the Shorts tab.
        if (isHomeShortRenderer(renderer)) return null
        val song = parseLockupVideo(renderer) ?: return null
        val metadata = renderer.o("metadata").o("lockupMetadataViewModel")
        val rows = metadata.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
        val parts = rows.flatMap { row ->
            row.a("metadataParts").orEmpty().mapNotNull { it.o("text")?.s("content")?.takeIf { t -> t.isNotBlank() } }
        }
        val subtitle = parts.ifEmpty { listOfNotNull(song.artist.takeIf { it.isNotBlank() }) }
            .joinToString(" • ")
        val avatar = song.channelAvatarUrl ?: extractLockupAvatar(metadata)
        val channelId = song.artistId ?: extractLockupChannelId(metadata)
        val duration = extractWebDurationOrLive(renderer, subtitle)
        val (feedbackToken, channelFeedbackToken) = extractWebHomeFeedbackTokens(renderer)
        return ShelfItem(
            title = song.title,
            subtitle = subtitle,
            thumbnailUrl = song.thumbnailUrl,
            videoId = song.videoId,
            browseId = null,
            isVideo = true,
            durationText = duration ?: song.durationText,
            channelAvatarUrl = avatar,
            channelId = channelId,
            feedbackToken = feedbackToken,
            channelFeedbackToken = channelFeedbackToken,
        )
    }

    private fun parseWebMixLockupItem(renderer: JsonObject?): ShelfItem? {
        if (renderer == null) return null
        val contentType = renderer.s("contentType").orEmpty()
        val hasCollectionThumb = renderer.o("contentImage")?.o("collectionThumbnailViewModel") != null
        val isPlaylistOrMix = contentType.contains("PLAYLIST", ignoreCase = true) ||
            contentType.contains("MIX", ignoreCase = true) ||
            hasCollectionThumb
        // Regular music videos on Home often carry watchEndpoint.playlistId="RD..."
        // (YouTube's auto-mix). Do not hijack them into Mix playlist cards.
        if (!isPlaylistOrMix) return null
        val watchEndpoint = renderer.o("rendererContext").o("commandContext").o("onTap")
            .o("innertubeCommand").o("watchEndpoint")
        val browseEndpointId = renderer.o("rendererContext").o("commandContext").o("onTap")
            .o("innertubeCommand").o("browseEndpoint").s("browseId")
        val rawPlaylistId = watchEndpoint.s("playlistId")
            ?: renderer.s("contentId")?.takeIf { contentType.contains("PLAYLIST", ignoreCase = true) || isMixPlaylistId(it) }
            ?: browseEndpointId?.takeIf { contentType.contains("PLAYLIST", ignoreCase = true) || isMixPlaylistId(it) }
            ?: return null
        val browseId = if (rawPlaylistId.startsWith("VL") || isMixPlaylistId(rawPlaylistId)) {
            rawPlaylistId
        } else {
            "VL$rawPlaylistId"
        }
        val seedVideoId = watchEndpoint.s("videoId")
        val meta = renderer.o("metadata").o("lockupMetadataViewModel") ?: return null
        val title = meta.o("title").s("content")?.takeIf { it.isNotBlank() } ?: return null
        val rows = meta.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
        val subtitle = rows.flatMap { it.a("metadataParts").orEmpty() }
            .mapNotNull {
                it.o("text")?.s("content")?.trim()?.takeIf { t ->
                    t.isNotBlank() && !t.equals("View full playlist", ignoreCase = true)
                }
            }
            .joinToString(" • ")
            .ifBlank { if (isMixPlaylistId(browseId)) "Mix" else "Playlist" }
        val thumb = renderer.o("contentImage").o("collectionThumbnailViewModel")
            .o("primaryThumbnail").o("thumbnailViewModel")
            .o("image").a("sources").best()
            ?: renderer.o("contentImage").o("thumbnailViewModel").o("image").a("sources").best()
        val (feedbackToken, channelFeedbackToken) = extractWebHomeFeedbackTokens(renderer)
        return ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb,
            videoId = seedVideoId,
            browseId = browseId,
            isVideo = seedVideoId != null,
            feedbackToken = feedbackToken,
            channelFeedbackToken = channelFeedbackToken,
        )
    }

    private fun extractWebHomeFeedbackTokens(renderer: JsonObject?): Pair<String?, String?> {
        if (renderer == null) return null to null
        var notInterested: String? = null
        var dontRecommendChannel: String? = null

        fun inspectEntry(text: String, iconType: String, token: String?) {
            val tok = token?.takeIf { it.isNotBlank() } ?: return
            val lower = text.lowercase(Locale.ROOT)
            val iconUpper = iconType.uppercase(Locale.ROOT)
            when {
                dontRecommendChannel == null && (
                    lower.contains("don't recommend") ||
                        lower.contains("dont recommend") ||
                        iconUpper.contains("CHANNEL_DENY") ||
                        iconUpper.contains("REMOVE_CIRCLE") ||
                        iconUpper.contains("BLOCK") ||
                        iconUpper.contains("DO_NOT_DISTURB")
                    ) -> dontRecommendChannel = tok
                notInterested == null && (
                    lower.contains("not interested") ||
                        iconUpper.contains("NOT_INTERESTED") ||
                        iconUpper.contains("DISMISS") ||
                        iconUpper.contains("HIDE") ||
                        iconUpper.contains("VISIBILITY_OFF") ||
                        iconUpper == "DELETE"
                    ) -> notInterested = tok
            }
        }

        for (item in collectRenderers(renderer, "menuServiceItemRenderer")) {
            val text = item.o("text").webText()
            val iconType = item.o("icon").s("iconType").orEmpty()
            val token = item.o("serviceEndpoint").o("feedbackEndpoint").s("feedbackToken")
            inspectEntry(text, iconType, token)
        }
        for (item in collectRenderers(renderer, "listItemViewModel")) {
            val text = item.o("title").s("content").orEmpty()
            val iconName = item.o("leadingImage").a("sources").orEmpty()
                .firstNotNullOfOrNull { it.o("clientResource").s("imageName") }
                ?: item.o("leadingImage").o("sources").toString()
            val onTap = item.o("rendererContext").o("commandContext").o("onTap")
            val token = onTap.o("innertubeCommand").o("feedbackEndpoint").s("feedbackToken")
                ?: onTap.o("feedbackEndpoint").s("feedbackToken")
            inspectEntry(text, iconName, token)
        }
        return notInterested to dontRecommendChannel
    }

    private fun parseWebVideoRenderer(renderer: JsonObject?): Song? {
        if (renderer == null) return null
        if (renderer.o("navigationEndpoint")?.o("reelWatchEndpoint") != null) return null
        if (isMembersOnlyVideo(renderer)) return null
        val videoId = renderer.s("videoId") ?: return null
        val title = renderer.o("title").webText().takeIf { it.isNotBlank() } ?: return null
        val byline = renderer.o("ownerText").a("runs")
            ?: renderer.o("shortBylineText").a("runs")
            ?: renderer.o("longBylineText").a("runs")
        val artistName = byline?.joinToString("") { it.s("text").orEmpty() }?.trim().orEmpty()
        val artistId = byline?.firstNotNullOfOrNull {
            it.o("navigationEndpoint").o("browseEndpoint").s("browseId")
        }
        val views = renderer.o("shortViewCountText").webText().ifBlank {
            renderer.o("viewCountText").webText()
        }
        val published = renderer.o("publishedTimeText").webText()
        val duration = extractWebDurationOrLive(renderer, "$views $published")
        val thumb = upgradeVideoThumb(videoId, renderer.o("thumbnail").a("thumbnails").best())
        val avatar = renderer.o("channelThumbnailSupportedRenderers")
            .o("channelThumbnailWithLinkRenderer").o("thumbnail").a("thumbnails").best()
            ?: renderer.o("channelThumbnail").a("thumbnails").best()
            ?: renderer.o("avatar").o("decoratedAvatarViewModel")
                .o("avatar").o("avatarViewModel").o("image").a("sources").best()
        val (feedbackToken, channelFeedbackToken) = extractWebHomeFeedbackTokens(renderer)
        val fullArtist = listOfNotNull(
            artistName.takeIf { it.isNotBlank() },
            views.takeIf { it.isNotBlank() },
            published.takeIf { it.isNotBlank() },
        ).joinToString(" • ")
        return Song(
            videoId = videoId,
            title = title,
            artist = fullArtist,
            thumbnailUrl = thumb,
            durationText = duration,
            artistId = artistId,
            artists = if (artistName.isNotBlank()) listOf(ArtistRef(artistName, artistId)) else emptyList(),
            isVideo = true,
            feedbackToken = feedbackToken,
            channelFeedbackToken = channelFeedbackToken,
            channelAvatarUrl = avatar,
        )
    }

    private fun parseLockupVideo(renderer: JsonObject?): Song? {
        if (renderer == null) return null
        if (isMembersOnlyVideo(renderer)) return null
        val videoId = renderer.s("contentId")?.takeIf { it.length == 11 }
            ?: renderer.o("rendererContext").o("commandContext").o("onTap")
                .o("innertubeCommand").o("watchEndpoint").s("videoId")
            ?: return null
        val metadata = renderer.o("metadata").o("lockupMetadataViewModel") ?: return null
        val title = metadata.o("title").s("content")?.takeIf { it.isNotBlank() } ?: return null
        val rows = metadata.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
        val parts = rows.flatMap { row ->
            row.a("metadataParts").orEmpty().mapNotNull { it.o("text")?.s("content")?.takeIf { t -> t.isNotBlank() } }
        }
        val primaryChannel = parts.firstOrNull().orEmpty()
        val fullArtist = parts.joinToString(" • ")
        val avatar = extractLockupAvatar(metadata)
        val channelId = extractLockupChannelId(metadata)
        val rawThumb = renderer.o("contentImage").o("thumbnailViewModel")
            .o("image").a("sources").best()
        val thumb = upgradeVideoThumb(videoId, rawThumb)
        val duration = extractWebDurationOrLive(renderer, fullArtist)
        val (feedbackToken, channelFeedbackToken) = extractWebHomeFeedbackTokens(renderer)
        return Song(
            videoId = videoId,
            title = title,
            artist = fullArtist,
            thumbnailUrl = thumb,
            durationText = duration,
            artistId = channelId,
            artists = if (primaryChannel.isNotBlank()) listOf(ArtistRef(primaryChannel, channelId)) else emptyList(),
            isVideo = true,
            feedbackToken = feedbackToken,
            channelFeedbackToken = channelFeedbackToken,
            channelAvatarUrl = avatar,
        )
    }

    private fun extractPageHeaderAvatar(pageHeader: JsonObject?): String? =
        pageHeader.o("image").o("decoratedAvatarViewModel")
            .o("avatar").o("avatarViewModel").o("image").a("sources").best()
            ?: pageHeader.o("image").o("contentPreviewImageViewModel").o("image").a("sources").best()
            ?: pageHeader.o("image").o("avatarViewModel").o("image").a("sources").best()

    private fun extractLockupAvatar(metadata: JsonObject?): String? {
        val image = metadata.o("image") ?: return null
        return image.o("decoratedAvatarViewModel")
            .o("avatar").o("avatarViewModel").o("image").a("sources").best()
            ?: image.o("avatarStackViewModel").a("avatars")
                ?.firstOrNull()?.o("avatarViewModel")?.o("image")?.a("sources").best()
            ?: image.o("avatarViewModel").o("image").a("sources").best()
            ?: image.o("contentPreviewImageViewModel").o("image").a("sources").best()
    }

    private fun extractLockupChannelId(metadata: JsonObject?): String? {
        if (metadata == null) return null
        val image = metadata.o("image")
        image.o("decoratedAvatarViewModel")
            .o("rendererContext").o("commandContext").o("onTap")
            .o("innertubeCommand").o("browseEndpoint").s("browseId")
            ?.takeIf { it.isNotBlank() }?.let { return it }
        image.o("avatarStackViewModel")
            .o("rendererContext").o("commandContext").o("onTap")
            .o("innertubeCommand").o("browseEndpoint").s("browseId")
            ?.takeIf { it.isNotBlank() }?.let { return it }
        val rows = metadata.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
        for (row in rows) {
            for (part in row.a("metadataParts").orEmpty()) {
                val cmdRuns = part.o("text").a("commandRuns").orEmpty()
                for (run in cmdRuns) {
                    val bid = run.o("onTap").o("innertubeCommand").o("browseEndpoint").s("browseId")
                    if (!bid.isNullOrBlank() && (bid.startsWith("UC") || bid.startsWith("@"))) {
                        return bid
                    }
                }
                val partTap = part.o("rendererContext").o("commandContext").o("onTap")
                    .o("innertubeCommand").o("browseEndpoint").s("browseId")
                if (!partTap.isNullOrBlank() && (partTap.startsWith("UC") || partTap.startsWith("@"))) {
                    return partTap
                }
            }
        }
        return null
    }

    /**
     * Upgrades low-res / cropped YouTube thumbnails (`default`, `mqdefault`, `hqdefault`,
     * `vi_webp` WebP variants, `frame0`, and `?sqp=` crops) to crisp 1280x720 16:9 `hq720.jpg`.
     */
    private fun upgradeVideoThumb(videoId: String, raw: String?): String {
        val url = raw?.let { if (it.startsWith("//")) "https:$it" else it }
        if (url.isNullOrBlank()) return "https://i.ytimg.com/vi/$videoId/hq720.jpg"
        val isYtImg = url.contains("ytimg.com/vi/$videoId/") || url.contains("ytimg.com/vi_webp/$videoId/")
        if (isYtImg) {
            val isAlreadyMax = url.contains("/maxresdefault.") && !url.contains("sqp=")
            if (isAlreadyMax) return url
            val isLowResOrSigned = url.contains("/hqdefault.") ||
                url.contains("/mqdefault.") ||
                url.contains("/sddefault.") ||
                url.contains("/default.") ||
                url.contains("/frame0.") ||
                url.contains("/vi_webp/") ||
                url.contains("sqp=")
            if (isLowResOrSigned) {
                return "https://i.ytimg.com/vi/$videoId/hq720.jpg"
            }
        }
        return url
    }

    /**
     * Resolves video duration text (`12:34`) or normalizes live indicators (`"Live"`) when YouTube
     * omits `lengthText` on live broadcasts across Home, Search, and Watch Up-Next renderers.
     */
    internal fun extractWebDurationOrLive(renderer: JsonObject?, fallbackText: String = ""): String? {
        if (renderer == null) return null
        renderer.o("lengthText")?.webText()?.trim()?.takeIf { it.isNotBlank() }?.let { return it }

        for (overlay in collectRenderers(renderer, "thumbnailOverlayTimeStatusRenderer")) {
            val style = overlay.s("style")
            if (style.equals("LIVE", ignoreCase = true)) return "Live"
            val text = overlay.o("text")?.webText()?.trim()?.takeIf { it.isNotBlank() }
            if (text != null) return if (text.equals("LIVE", ignoreCase = true)) "Live" else text
        }

        for (badge in collectRenderers(renderer, "thumbnailBadgeViewModel")) {
            val badgeStyle = badge.s("badgeStyle")
            val text = badge.s("text")?.trim()?.takeIf { it.isNotBlank() }
            if (badgeStyle?.contains("LIVE", ignoreCase = true) == true || text.equals("LIVE", ignoreCase = true)) {
                return "Live"
            }
            if (text != null) return text
        }

        for (badge in collectRenderers(renderer, "metadataBadgeRenderer")) {
            val style = badge.s("style")
            val label = badge.s("label")
            val icon = badge.o("icon")?.s("iconType")
            if (style.equals("BADGE_STYLE_TYPE_LIVE_NOW", ignoreCase = true) ||
                label.equals("LIVE", ignoreCase = true) ||
                icon.equals("LIVE", ignoreCase = true)
            ) {
                return "Live"
            }
        }

        if (fallbackText.contains("watching", ignoreCase = true)) {
            return "Live"
        }
        return null
    }

    /** True for YouTube channel-membership-only videos that never load for non-members. */
    private fun isMembersOnlyVideo(renderer: JsonObject?): Boolean {
        if (renderer == null) return false
        fun scan(element: JsonElement?): Boolean = when (element) {
            is JsonObject -> {
                val meta = element.o("metadataBadgeRenderer")
                if (meta != null) {
                    val style = meta.s("style").orEmpty()
                    val label = meta.s("label").orEmpty()
                    val icon = meta.o("icon")?.s("iconType").orEmpty()
                    if (style.contains("MEMBERS_ONLY", ignoreCase = true) ||
                        style.contains("SPONSOR", ignoreCase = true) ||
                        label.contains("members only", ignoreCase = true) ||
                        label.contains("members first", ignoreCase = true) ||
                        icon.contains("MEMBERSHIP", ignoreCase = true) ||
                        icon.contains("SPONSOR", ignoreCase = true)
                    ) return true
                }
                val thumb = element.o("thumbnailBadgeViewModel")
                if (thumb != null) {
                    val style = thumb.s("badgeStyle").orEmpty()
                    val text = thumb.s("text").orEmpty()
                    if (style.contains("MEMBERS", ignoreCase = true) ||
                        style.contains("SPONSOR", ignoreCase = true) ||
                        text.contains("members only", ignoreCase = true) ||
                        text.contains("members first", ignoreCase = true)
                    ) return true
                }
                val badge = element.o("badgeViewModel")
                if (badge != null) {
                    val style = badge.s("badgeStyle").orEmpty()
                    val text = badge.s("badgeText").orEmpty()
                    if (style.contains("MEMBERS", ignoreCase = true) ||
                        style.contains("SPONSOR", ignoreCase = true) ||
                        text.contains("members only", ignoreCase = true) ||
                        text.contains("members first", ignoreCase = true)
                    ) return true
                }
                element.values.any { scan(it) }
            }
            is JsonArray -> element.any { scan(it) }
            else -> false
        }
        return scan(renderer)
    }

    private fun JsonElement?.webText(): String =
        this.s("simpleText")?.takeIf { it.isNotBlank() }
            ?: this.runs().trim()

    /**
     * The typeahead queries out of a `music/get_search_suggestions` response.
     *
     * Two sections come back. The first is what this reads: query strings, as
     * `searchSuggestionRenderer`. The second — present signed in, and for
     * some terms signed out — is entity rows for songs and artists, as the
     * same `musicResponsiveListItemRenderer` a search result uses. Those are
     * ignored here: what the field is being filled in with is a query, and a
     * row that navigates straight to a track instead is a different feature
     * with a different tap target — [parseSearchSuggestionEntities] reads them
     * for the dropdown's live cards.
     *
     * `searchEndpoint.query` is preferred over the display text because the
     * display text arrives split into runs purely so the typed prefix can be
     * bold-faced, with no separator of its own to rejoin on.
     */
    fun parseSearchSuggestions(response: JsonObject): List<String> =
        collectRenderers(response, "searchSuggestionRenderer")
            .mapNotNull { renderer ->
                val query = renderer.o("navigationEndpoint").o("searchEndpoint").s("query")
                    ?: renderer.o("suggestion").runs()
                query.takeIf { it.isNotBlank() }
            }
            .distinct()

    /**
     * The songs, artists and albums a `music/get_search_suggestions` response
     * lists under its query strings — YouTube Music's own live cards for a
     * half-typed query. Asked signed in, YouTube ranks them by what the
     * account listens to, and the call is not filed in the account's search
     * history the way a `search` is. Music videos are left out, as on the
     * All tab.
     */
    fun parseSearchSuggestionEntities(response: JsonObject): List<SearchResult> =
        parseSearchPage(response).rows

    private val AD_CONTAINER_KEYS = setOf(
        "adSlotRenderer",
        "inFeedAdLayoutRenderer",
        "promotedSparklesWebRenderer",
        "promotedSparklesTextSearchRenderer",
        "promotedVideoRenderer",
        "searchPyvRenderer",
        "companionAdRenderer",
        "bannerPromoRenderer",
        "statementBannerRenderer",
        "brandVideoShelfRenderer",
        "merchandiseShelfRenderer",
        "productListRenderer",
        "shoppingCarouselRenderer",
        "musicTastebuilderShelfRenderer",
        "paidContentOverlayRenderer",
    )

    private val BLOCKED_BROWSE_IDS = setOf("SPunlimited", "FEstorefront")

    /**
     * Depth-first collection of a named renderer, preserving document order while
     * stripping all YouTube ad, Premium promo, and shopping/merchandise containers.
     */
    private val CHANNEL_VIDEO_RENDERER_KEYS = listOf("videoRenderer", "gridVideoRenderer", "compactVideoRenderer")
    private val CHANNEL_RENDERER_KEYS = setOf(
        "pageHeaderViewModel",
        "c4TabbedHeaderRenderer",
        "subscribeButtonRenderer",
        "subscribeButtonViewModel",
        "richItemRenderer",
        "videoRenderer",
        "gridVideoRenderer",
        "compactVideoRenderer",
        "lockupViewModel",
    )
    private val CHANNEL_RENDERER_KEYS_WITH_METADATA = CHANNEL_RENDERER_KEYS + "channelMetadataRenderer"

    private fun collectRenderersMulti(root: JsonElement, names: Set<String>): Map<String, MutableList<JsonObject>> {
        val buckets = HashMap<String, MutableList<JsonObject>>(names.size)
        fun walk(node: JsonElement) {
            when (node) {
                is JsonObject -> {
                    for (k in node.keys) {
                        if (k in AD_CONTAINER_KEYS) return
                    }
                    val navBrowse = node.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                        ?: node.o("onTap").o("innertubeCommand").o("browseEndpoint").s("browseId")
                    if (navBrowse in BLOCKED_BROWSE_IDS) return
                    for ((k, v) in node) {
                        if (k in names && v is JsonObject) {
                            buckets.getOrPut(k) { mutableListOf() }.add(v)
                        }
                        walk(v)
                    }
                }
                is JsonArray -> node.forEach(::walk)
                else -> Unit
            }
        }
        walk(root)
        return buckets
    }

    private fun collectRenderers(root: JsonElement, name: String): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        fun walk(node: JsonElement) {
            when (node) {
                is JsonObject -> {
                    if (node.keys.any { it in AD_CONTAINER_KEYS }) return
                    val navBrowse = node.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                        ?: node.o("onTap").o("innertubeCommand").o("browseEndpoint").s("browseId")
                    if (navBrowse in BLOCKED_BROWSE_IDS) return
                    (node[name] as? JsonObject)?.let(out::add)
                    node.values.forEach(::walk)
                }
                is JsonArray -> node.forEach(::walk)
                else -> Unit
            }
        }
        walk(root)
        return out
    }

    private fun parseBrowseItem(renderer: JsonObject): BrowseItem? {
        val endpoint = renderer.o("navigationEndpoint").o("browseEndpoint") ?: return null
        val browseId = endpoint.s("browseId") ?: return null
        val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
            .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()

        val columns = renderer.a("flexColumns").orEmpty()
        val title = columns.getOrNull(0)
            .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
        if (title.isBlank()) return null

        val subtitle = columns.getOrNull(1)
            .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
        // A playlist/album billed as a video chart/compilation — "N videos"
        // in the subtitle, or "video" right in the title, e.g. "Daily Top
        // Music Videos" — would have every row dropped by
        // parseResponsiveListItem anyway, so skip the dead-end card rather
        // than link to an empty page.
        if (VIDEO_WORD.containsMatchIn(title) || VIDEO_WORD.containsMatchIn(subtitle)) return null

        return BrowseItem(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = renderer.o("thumbnail").o("musicThumbnailRenderer")
                .o("thumbnail").a("thumbnails").best(),
            type = when {
                "ALBUM" in pageType -> BrowseType.ALBUM
                "ARTIST" in pageType -> BrowseType.ARTIST
                "PLAYLIST" in pageType -> BrowseType.PLAYLIST
                else -> BrowseType.OTHER
            },
        )
    }

    // ---- Home feed ----------------------------------------------------------

    fun parseHome(response: JsonObject): List<HomeShelf> {
        val sections = response.o("contents")
            .o("singleColumnBrowseResultsRenderer").a("tabs")?.firstOrNull()
            .o("tabRenderer").o("content").o("sectionListRenderer").a("contents")
            .orEmpty()

        return sections.mapNotNull { section ->
            section.o("musicCarouselShelfRenderer")?.let(::carouselShelf)
                ?: section.o("musicShelfRenderer")?.let(::plainShelf)
        }
    }

    /**
     * The Moods & genres browse page is a set of navigation-button grids, not
     * a normal carousel. Keep the browse params on every button: they select
     * the playlist shelves that belong to that exact mood or genre.
     *
     * A signed-in page leads with a personalised "For you" grid, which is only
     * shortcuts to buttons the Moods and Genres grids already hold. It's
     * dropped: Explore shows the full set once, not a second copy of a few.
     * The heading is localised, so it's recognised by repeating a later
     * section's button, with the English title as a backstop.
     */
    fun parseMoodAndGenres(response: JsonObject): List<MoodGenreSection> {
        val sections = response.o("contents")
            .o("singleColumnBrowseResultsRenderer").a("tabs")?.firstOrNull()
            .o("tabRenderer").o("content").o("sectionListRenderer").a("contents")
            .orEmpty()
        val parsed = sections.mapNotNull { section ->
            val grid = section.o("gridRenderer") ?: return@mapNotNull null
            val title = grid.o("header").o("gridHeaderRenderer").o("title").runs()
            val items = grid.a("items").orEmpty().mapNotNull { item ->
                val button = item.o("musicNavigationButtonRenderer") ?: return@mapNotNull null
                val endpoint = button.o("clickCommand").o("browseEndpoint")
                    ?: button.o("navigationEndpoint").o("browseEndpoint")
                    ?: return@mapNotNull null
                val browseId = endpoint.s("browseId") ?: return@mapNotNull null
                val label = button.o("buttonText").runs().takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                MoodGenre(
                    title = label,
                    browseId = browseId,
                    params = endpoint.s("params"),
                    stripeColor = button.o("solid").s("leftStripeColor")?.toLongOrNull(),
                )
            }
            if (title.isBlank() || items.isEmpty()) null else MoodGenreSection(title, items)
        }
        return parsed.filterIndexed { index, section ->
            val later = parsed.drop(index + 1)
                .flatMapTo(HashSet()) { it.items.map { item -> item.browseId to item.params } }
            val shortcuts = section.items.any { (it.browseId to it.params) in later }
            !shortcuts && !section.title.equals("For you", ignoreCase = true)
        }
    }

    /**
     * More Home shelves off a continuation response.
     *
     * Unlike the first page, a continuation envelope doesn't repeat the
     * tabs/section-list wrapper [parseHome] reads off a fixed path — so the
     * shelves are walked out wherever they land instead, the same tradeoff
     * [collectSongsDeep] makes for song rows. Preserves the order they were
     * found in, since a carousel and a plain shelf never share a parent node.
     */
    fun parseHomeContinuation(root: JsonElement): List<HomeShelf> {
        val out = mutableListOf<HomeShelf>()
        fun walk(node: JsonElement) {
            when (node) {
                is JsonObject -> {
                    (node["musicCarouselShelfRenderer"] as? JsonObject)
                        ?.let(::carouselShelf)?.let(out::add)
                    (node["musicShelfRenderer"] as? JsonObject)
                        ?.let(::plainShelf)?.let(out::add)
                    node.values.forEach(::walk)
                }
                is JsonArray -> node.forEach(::walk)
                else -> Unit
            }
        }
        walk(root)
        return out
    }

    private fun carouselShelf(carousel: JsonObject): HomeShelf? {
        val header = carousel.o("header").o("musicCarouselShelfBasicHeaderRenderer")
        val title = header.o("title").runs()
        val strapline = header.o("strapline").runs()
        val contents = carousel.a("contents").orEmpty()
        val parsed = contents.mapNotNull { item ->
            parseTwoRowItem(item.o("musicTwoRowItemRenderer"))
                ?: parseResponsiveListItem(item.o("musicResponsiveListItemRenderer"))
                    ?.let { song ->
                        ShelfItem(song.title, song.artist, song.thumbnailUrl, song.videoId, null, isVideo = song.isVideo)
                    }
                // A chart row with nothing to play — "Top artists" lists the
                // artist alone, no track — falls through parseResponsiveListItem
                // (it demands a videoId) and used to drop the whole shelf.
                ?: parseArtistRow(item.o("musicResponsiveListItemRenderer"))
        }
        // A shelf billed as videos ("Video charts", "Recommended music videos")
        // keeps the videos it can play and loses the video compilations, which
        // open onto pages with nothing on them.
        val items = if (VIDEO_WORD.containsMatchIn(title)) parsed.filter { it.videoId != null } else parsed
        if (items.isEmpty()) return null
        val shelfTitle = title.ifBlank { "For you" }
        val fromList = contents.firstOrNull().o("musicResponsiveListItemRenderer") != null
        return HomeShelf(shelfTitle, items, strapline, layout = shelfLayoutFor(shelfTitle, items, fromList))
    }

    private fun plainShelf(shelf: JsonObject): HomeShelf? {
        val title = shelf.o("title").runs()
        val items = shelf.a("contents").orEmpty().mapNotNull {
            parseResponsiveListItem(it.o("musicResponsiveListItemRenderer"))
        }.map { ShelfItem(it.title, it.artist, it.thumbnailUrl, it.videoId, null, isVideo = it.isVideo) }
        if (items.isEmpty()) return null
        val shelfTitle = title.ifBlank { "For you" }
        return HomeShelf(shelfTitle, items, layout = shelfLayoutFor(shelfTitle, items, fromList = true))
    }

    /**
     * Artist landing page: a "Top songs" shelf (only ~5 rows, but its header
     * links to a playlist with the full list) plus carousels for Albums,
     * Singles & EPs and friends.
     */
    fun parseArtistPage(response: JsonObject): ArtistPage {
        val sections = response.o("contents")
            .o("singleColumnBrowseResultsRenderer").a("tabs")?.firstOrNull()
            .o("tabRenderer").o("content").o("sectionListRenderer").a("contents")
            .orEmpty()

        val songs = mutableListOf<Song>()
        var moreSongs: String? = null
        val shelves = mutableListOf<HomeShelf>()
        val header = response["header"]
        // "Top songs" rows are billed by the page they sit on: the subtitle
        // beside them counts plays where a search row names the artist.
        val credit = Credits(artistName = artistName(header))

        sections.forEach { section ->
            section.o("musicShelfRenderer")?.let { shelf ->
                shelf.a("contents").orEmpty().forEach { row ->
                    parseResponsiveListItem(row.o("musicResponsiveListItemRenderer"), credit)
                        ?.let(songs::add)
                }
                if (moreSongs == null) {
                    moreSongs = shelf.o("title").a("runs")?.firstOrNull()
                        .o("navigationEndpoint").o("browseEndpoint").s("browseId")
                }
            }
            section.o("musicCarouselShelfRenderer")?.let { carousel ->
                val header = carousel.o("header").o("musicCarouselShelfBasicHeaderRenderer")
                val title = header.o("title").runs()
                // Releases and playlists open their pages; the Videos shelf's
                // cards play, now that the player can show them.
                val items = carousel.a("contents").orEmpty().mapNotNull {
                    parseTwoRowItem(it.o("musicTwoRowItemRenderer"))
                }.filter { it.browseId != null || it.isVideo }
                val moreEndpoint = header.o("title").a("runs")?.firstNotNullOfOrNull {
                    it.o("navigationEndpoint").o("browseEndpoint")
                }
                    ?: header.o("moreContentButton").o("buttonRenderer")
                        .o("navigationEndpoint").o("browseEndpoint")
                    ?: header.o("moreContentButton").o("musicMoreContentButtonRenderer")
                        .o("navigationEndpoint").o("browseEndpoint")
                    ?: header.a("endIcons")?.firstNotNullOfOrNull {
                        it.o("musicNavigationButtonRenderer").o("clickCommand").o("browseEndpoint")
                            ?: it.o("musicNavigationButtonRenderer").o("navigationEndpoint").o("browseEndpoint")
                    }
                    ?: header.o("navigationEndpoint").o("browseEndpoint")
                val moreBrowseId = moreEndpoint.s("browseId")
                val moreParams = moreEndpoint.s("params")
                if (title.isNotBlank() && items.isNotEmpty()) {
                    shelves += HomeShelf(
                        title = title,
                        items = items,
                        moreBrowseId = moreBrowseId,
                        moreParams = moreParams,
                        layout = shelfLayoutFor(title, items, fromList = false),
                    )
                }
            }
        }
        return ArtistPage(
            songs, moreSongs, shelves,
            thumbnailUrl = artistThumbnail(header),
            name = credit.artistName,
            description = parseDescription(response),
            subscriberCountText = subscriberCount(header),
            monthlyListenerCount = monthlyListeners(header),
            subscription = subscription(header),
            radio = headerWatchTarget(header, "startRadioButton"),
            shuffle = headerWatchTarget(header, "playButton"),
        )
    }

    /**
     * The queue behind one of the artist header's buttons — `startRadioButton`
     * is Mix (an `RDEM…` radio), `playButton` is Shuffle (`RDAO…`). Both are a
     * `watchEndpoint` carrying a seed track and params; the params arrive
     * percent-encoded and are decoded here, since `next` wants them as base64.
     */
    private fun headerWatchTarget(header: JsonElement?, button: String): WatchTarget? {
        val endpoint = header.o("musicImmersiveHeaderRenderer").o(button)
            .o("buttonRenderer").o("navigationEndpoint").o("watchEndpoint")
            ?: return null
        val playlistId = endpoint.s("playlistId") ?: return null
        return WatchTarget(
            playlistId = playlistId,
            videoId = endpoint.s("videoId"),
            params = endpoint.s("params")?.let { java.net.URLDecoder.decode(it, "UTF-8") },
        )
    }

    /**
     * Every card on a page of two-row items, wherever it sits — a carousel on
     * Home, a grid on a "More" page such as Mixed for you. Used where the
     * caller wants the cards and not the shelves they came in.
     */
    fun parseTwoRowItemsDeep(root: JsonElement): List<ShelfItem> =
        collectRenderers(root, "musicTwoRowItemRenderer").mapNotNull(::parseTwoRowItem)

    /**
     * The header's subscribe button, as state rather than as a label — see
     * [SubscriptionState].
     *
     * Same two shapes [subscriberCount] has to cope with, and read in the same
     * order. The channel id is taken off the button rather than off the browse
     * id the page was fetched with: they are usually the same `UC…`, but a page
     * reached through one of YouTube's aliases is the case where they aren't,
     * and the button is the side that knows what it would act on.
     */
    private fun subscription(header: JsonElement?): SubscriptionState? {
        val immersive = header.o("musicImmersiveHeaderRenderer") ?: return null
        // Both shapes are tried rather than the first one found being trusted:
        // the newer button is sometimes only the count, and a page that ships
        // both is one where the state is on the other one.
        return listOfNotNull(
            immersive.o("subscriptionButton2").o("subscribeButtonRenderer"),
            immersive.o("subscriptionButton").o("subscribeButtonRenderer"),
        ).firstNotNullOfOrNull { button ->
            // Absent on a signed-out response, where the button is only ever an
            // invitation to sign in and toggling it would be a write with
            // nothing behind it.
            val subscribed = (button["subscribed"] as? JsonPrimitive)?.booleanOrNull
                ?: return@firstNotNullOfOrNull null
            val channelId = button.s("channelId")
                ?: button.a("serviceEndpoints")?.firstNotNullOfOrNull { endpoint ->
                    (endpoint.o("subscribeEndpoint").a("channelIds")?.firstOrNull()
                        as? JsonPrimitive)?.contentOrNull
                }
                ?: return@firstNotNullOfOrNull null
            SubscriptionState(channelId = channelId, subscribed = subscribed)
        }
    }

    /**
     * "1.2M subscribers" off the artist header's subscribe button — YouTube
     * ships two shapes of it depending on how the page was served, and the
     * button itself carries the count under one of three different keys
     * across those shapes.
     */
    private fun subscriberCount(header: JsonElement?): String? {
        val immersive = header.o("musicImmersiveHeaderRenderer") ?: return null
        val button2 = immersive.o("subscriptionButton2").o("subscribeButtonRenderer")
        val button1 = immersive.o("subscriptionButton").o("subscribeButtonRenderer")
        return button2.o("subscriberCountWithSubscribeText").firstRunText()
            ?: button1.o("longSubscriberCountText").firstRunText()
            ?: button1.o("shortSubscriberCountText").firstRunText()
    }

    /** "3.4M monthly listeners", off the same header as [subscriberCount]. */
    private fun monthlyListeners(header: JsonElement?): String? =
        header.o("musicImmersiveHeaderRenderer").o("monthlyListenerCount").firstRunText()

    /**
     * The name the page bills itself under. A track credited to a trio hands
     * its callers all three names at once, so the page's own header is what
     * says which of them is actually open.
     */
    private fun artistName(header: JsonElement?): String? {
        val renderer = header.o("musicImmersiveHeaderRenderer")
            ?: header.o("musicVisualHeaderRenderer")
            ?: return null
        return renderer.o("title").runs().takeIf { it.isNotBlank() }
    }

    /**
     * The artist's own picture, off whichever header shape came back — the
     * immersive header serves it as `thumbnail`, the visual header as
     * `foregroundThumbnail` over a banner. Callers that arrive from a track
     * only know that track's cover art, so this is what a page is meant to
     * show instead.
     */
    private fun artistThumbnail(header: JsonElement?): String? {
        if (header == null) return null
        val immersive = header.o("musicImmersiveHeaderRenderer")
        val visual = header.o("musicVisualHeaderRenderer")
        val renderer = (
            immersive.o("thumbnail")
                ?: visual.o("foregroundThumbnail")
                ?: visual.o("thumbnail")
            ).o("musicThumbnailRenderer")
            // Header shapes drift; fall back to the first image anywhere under
            // the header rather than to the caller's album art.
            ?: collectRenderers(header, "musicThumbnailRenderer").firstOrNull()
        return renderer.o("thumbnail").a("thumbnails").best()
    }

    // ---- Generic / robust ---------------------------------------------------

    /**
     * Walks the whole response collecting any `musicResponsiveListItemRenderer`
     * that carries a videoId. Layout-agnostic, so it survives the differences
     * between playlist, album, library and history pages.
     *
     * A podcast page's episodes are a different renderer altogether — see
     * [parseMultiRowListItem] — and are credited to [show], since they don't
     * name it themselves; see [podcastShow].
     */
    fun collectSongsDeep(root: JsonElement, show: String? = null): List<Song> {
        val out = LinkedHashMap<String, Song>()
        // A release's own rows are credited by its header, not one by one.
        val pageCredit = pageCredit(root)
        fun walk(node: JsonElement) {
            when (node) {
                is JsonObject -> {
                    node["musicResponsiveListItemRenderer"]?.let { renderer ->
                        parseResponsiveListItem(renderer as? JsonObject, pageCredit)
                            ?.let { out[it.videoId] = it }
                    }
                    node["musicMultiRowListItemRenderer"]?.let { renderer ->
                        parseMultiRowListItem(renderer as? JsonObject, show)
                            ?.let { out[it.videoId] = it }
                    }
                    node.values.forEach(::walk)
                }
                is JsonArray -> node.forEach(::walk)
                else -> Unit
            }
        }
        walk(root)
        return out.values.toList()
    }

    /**
     * The show a podcast page lists episodes for, off its own header — or null
     * on a page that lists no episodes.
     *
     * A show names itself once, at the top of its first response. Its episode
     * rows never repeat it, and a continuation has no header at all, so
     * whoever pages through a show has to carry this from the first page to
     * [collectSongsDeep] on every page after.
     */
    fun podcastShow(root: JsonElement): String? {
        if (collectRenderers(root, "musicMultiRowListItemRenderer").isEmpty()) return null
        return parseBrowseHeader(root)?.title
    }

    /** A playlist page's own tracks, the ones YouTube suggests adding, and the token for the rest. */
    data class PlaylistShelfPage(val songs: List<Song>, val suggested: List<Song>, val continuation: String?)

    /**
     * A playlist page's own track list, scoped rather than walked — plus
     * whatever YouTube offers alongside it to round the playlist out.
     *
     * A playlist the account owns can carry a "Suggestions" shelf below the
     * list actually built by hand — even a two-song playlist's own shelf
     * comes back with a continuation token that, followed, serves it rather
     * than running dry. That continuation is not another
     * `musicPlaylistShelfContinuation` page, though: it lands as a plain
     * `sectionListContinuation` carrying a `musicShelfRenderer` titled
     * "Suggestions", structurally unrelated to the shelf the real tracks
     * came from. Scoping only to the playlist shelf itself — as an earlier
     * version of this function did — reads that continuation as belonging
     * to nothing and drops it, suggestions included. So the scope here is
     * the whole secondary column (or, for a continuation response, the
     * whole `continuationContents`), and what tells a suggested row from a
     * real one is `playlistItemData` — present on every row either way, but
     * only a row actually in the playlist carries a `playlistSetVideoId`
     * inside it, the id "remove from playlist" needs. [collectSongsDeep]
     * has no notion of any of this, so a plain walk reads suggestions as
     * songs the user added. Returns null off a page with nothing
     * playlist-shaped in scope (an album, say), so callers fall back to the
     * generic walk.
     */
    fun parsePlaylistShelf(root: JsonElement): PlaylistShelfPage? {
        // A later page of the playlist's own rows can also come appended by an
        // action, with no `continuationContents` at all: the shape a long
        // playlist's second page now has. Read as nothing, a reorder saw only
        // the first 100 rows (#947).
        val appended = root.a("onResponseReceivedActions")?.firstNotNullOfOrNull { it.o("appendContinuationItemsAction") }
        val scope: JsonElement = root.o("continuationContents")
            ?: appended
            ?: root.o("contents").o("twoColumnBrowseResultsRenderer").o("secondaryContents")
            ?: return null
        val playlistScope = scope.o("musicPlaylistShelfContinuation")
            ?: appended?.takeIf { scope === it }
            ?: collectRenderers(scope, "musicPlaylistShelfRenderer").firstOrNull()
        val suggestionShelves = collectRenderers(scope, "musicShelfRenderer")
            .filter { it.o("title").runs() == "Suggestions" }
        if (playlistScope == null && suggestionShelves.isEmpty()) return null

        val pageCredit = pageCredit(root)
        val songs = playlistScope?.let { playlist ->
            collectRenderers(playlist, "musicResponsiveListItemRenderer")
                .mapNotNull { parseResponsiveListItem(it, pageCredit) }
                .distinctBy { it.videoId }
        }.orEmpty()
        val knownSongs = songs.mapTo(HashSet()) { it.videoId }
        val suggested = suggestionShelves
            .flatMap { collectRenderers(it, "musicResponsiveListItemRenderer") }
            .mapNotNull { parseResponsiveListItem(it, pageCredit) }
            .filterNot { it.videoId in knownSongs }
            .distinctBy { it.videoId }
        // The "Suggestions" shelf's own continuation reloads it with a fresh
        // batch rather than paging it (see its "Refresh" button, wired to a
        // `reloadContinuationData` token). Only the playlist shelf's own
        // continuation means more real tracks.
        val token = playlistScope?.let { continuationToken(it) }
        return PlaylistShelfPage(songs, suggested, token)
    }

    /** One page of saved library cards, plus the token for the next page. */
    data class LibraryItemPage(val items: List<ShelfItem>, val continuation: String?)

    /**
     * The cards on a library feed — saved playlists, albums, artists, podcasts.
     *
     * Library pages remember whether the account last used the grid or the list
     * view, and serve `musicTwoRowItemRenderer` cards for one and
     * `musicResponsiveListItemRenderer` rows for the other, so both are read.
     */
    fun parseLibraryItems(root: JsonElement): List<ShelfItem> = parseLibraryItemPage(root).items

    fun parseLibraryItemPage(root: JsonElement): LibraryItemPage {
        val out = LinkedHashMap<String, ShelfItem>()
        collectRenderers(root, "musicTwoRowItemRenderer").forEach { renderer ->
            val item = parseTwoRowItem(renderer) ?: return@forEach
            item.browseId?.let { out.putIfAbsent(it, item) }
        }
        collectRenderers(root, "musicResponsiveListItemRenderer").forEach { renderer ->
            val item = parseBrowseItem(renderer) ?: return@forEach
            out.putIfAbsent(
                item.browseId,
                ShelfItem(item.title, item.subtitle, item.thumbnailUrl, null, item.browseId),
            )
        }
        collectRenderers(root, "gridPlaylistRenderer").forEach { renderer ->
            val id = renderer.s("playlistId")
                ?: renderer.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                ?: return@forEach
            val browseId = if (id.startsWith("VL")) id else "VL$id"
            val title = renderer.o("title").webText().ifBlank { return@forEach }
            val thumb = renderer.o("thumbnail").a("thumbnails").best()
                ?: renderer.o("thumbnailRenderer").o("playlistVideoThumbnailRenderer").o("thumbnail").a("thumbnails").best()
            val subtitle = renderer.o("videoCountShortText").webText()
                .ifBlank { renderer.o("videoCountText").webText() }
            out.putIfAbsent(browseId, ShelfItem(title, subtitle, thumb, null, browseId))
        }
        collectRenderers(root, "playlistRenderer").forEach { renderer ->
            val id = renderer.s("playlistId")
                ?: renderer.o("navigationEndpoint").o("browseEndpoint").s("browseId")
                ?: return@forEach
            val browseId = if (id.startsWith("VL")) id else "VL$id"
            val title = renderer.o("title").webText().ifBlank { return@forEach }
            val thumb = renderer.a("thumbnails")?.firstOrNull().a("thumbnails").best()
                ?: renderer.o("thumbnail").a("thumbnails").best()
            val subtitle = renderer.o("shortBylineText").webText()
                .ifBlank { renderer.o("videoCountText").webText() }
            out.putIfAbsent(browseId, ShelfItem(title, subtitle, thumb, null, browseId))
        }
        collectRenderers(root, "lockupViewModel").forEach { renderer ->
            val contentType = renderer.s("contentType").orEmpty()
            val hasCollectionThumb = renderer.o("contentImage").o("collectionThumbnailViewModel") != null
            if (!contentType.contains("PLAYLIST", ignoreCase = true) && !hasCollectionThumb) return@forEach
            val id = renderer.s("contentId")
                ?: renderer.o("rendererContext").o("commandContext").o("onTap")
                    .o("innertubeCommand").o("browseEndpoint").s("browseId")
                ?: return@forEach
            if (isMixPlaylistId(id)) return@forEach
            val browseId = if (id.startsWith("VL")) id else "VL$id"
            val meta = renderer.o("metadata").o("lockupMetadataViewModel") ?: return@forEach
            val title = meta.o("title").s("content")?.takeIf { it.isNotBlank() } ?: return@forEach
            val rows = meta.o("metadata").o("contentMetadataViewModel").a("metadataRows").orEmpty()
            val subtitle = rows.flatMap { it.a("metadataParts").orEmpty() }
                .mapNotNull { it.o("text").s("content")?.trim() }
                .filter { it.isNotBlank() && !it.equals("View full playlist", ignoreCase = true) }
                .joinToString(" • ")
                .ifBlank { "Playlist" }
            val thumb = renderer.o("contentImage").o("collectionThumbnailViewModel")
                .o("primaryThumbnail").o("thumbnailViewModel")
                .o("image").a("sources").best()
                ?: renderer.o("contentImage").o("thumbnailViewModel").o("image").a("sources").best()
            out.putIfAbsent(browseId, ShelfItem(title, subtitle, thumb, null, browseId))
        }
        return LibraryItemPage(out.values.toList(), continuationToken(root))
    }

    /**
     * Token for the next page of a paged response, or null once it has run out.
     *
     * Two token formats are in circulation. The older one:
     *   continuationItemRenderer → continuationEndpoint → continuationCommand → token
     *
     * The newer one, where YouTube wraps the command in a commandExecutorCommand
     * alongside a playlist-voting popup command:
     *   continuationItemRenderer → continuationEndpoint → commandExecutorCommand
     *     → commands[n] → continuationCommand → token
     *
     * Both the modern `continuationItemRenderer` and the older `continuations`
     * array are also in circulation at the same time.
     *
     * Only the first renderer's endpoint is read, at exactly those two depths.
     * A page with several shelves can carry several renderers, and a token
     * found anywhere deeper may page a different shelf than the one asked for.
     */
    fun continuationToken(root: JsonElement): String? {
        val endpoint = collectRenderers(root, "continuationItemRenderer").firstOrNull()
            .o("continuationEndpoint")
        (endpoint.o("continuationCommand")
            ?: endpoint.o("commandExecutorCommand").a("commands")
                ?.firstNotNullOfOrNull { it.o("continuationCommand") })
            .s("token")
            ?.let { return it }
        return collectRenderers(root, "nextContinuationData").firstOrNull().s("continuation")
    }

    // ---- Renderers ----------------------------------------------------------

    /**
     * One track row. [fallback] is what the page it came from is billed to —
     * see [pageCredit] — and is used only where the row itself says nothing.
     */
    private fun parseResponsiveListItem(
        renderer: JsonObject?,
        fallback: Credits = Credits(),
    ): Song? {
        if (renderer == null) return null
        val videoId = renderer.o("playlistItemData").s("videoId")
            ?: renderer.o("overlay")
                .o("musicItemThumbnailOverlayRenderer").o("content")
                .o("musicPlayButtonRenderer").o("playNavigationEndpoint")
                .o("watchEndpoint").s("videoId")
            ?: return null

        if (renderer.isPrivateUpload()) UploadedTracks.mark(videoId)

        val columns = renderer.a("flexColumns").orEmpty()
        val title = columns.getOrNull(0)
            .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
        if (title.isBlank()) return null

        val subtitleRuns = columns.getOrNull(1)
            .o("musicResponsiveListItemFlexColumnRenderer").o("text").a("runs").orEmpty()
        val subtitle = subtitleRuns.joinToString("") { it.s("text").orEmpty() }
        val parts = subtitle.split(" • ").filter { it.isNotBlank() }
        // A search row states its runtime in the subtitle; an album's own rows
        // do not — the release is billed once in the header and the per-track
        // duration sits in a `fixedColumns` entry off to the right instead.
        // Nothing here read that column, so every track parsed off an album page
        // came back with a null duration, and two things downstream quietly got
        // worse for it: [LyricsTag.forTrack] fell back to matching on title and
        // artist alone against providers that key on runtime, and
        // [TrackMatcher] lost the one check that separates the album cut from
        // the extended mix sitting beside it in a source's search results.
        val duration = parts.lastOrNull()?.takeIf { it.matches(DURATION) }
            ?: renderer.a("fixedColumns").orEmpty().firstNotNullOfOrNull { column ->
                column.o("musicResponsiveListItemFixedColumnRenderer")
                    .o("text").runs().takeIf { it.matches(DURATION) }
            }
        // On the "All" tab the first segment is the row type ("Song", "Video"),
        // not the artist — skip those so the subtitle reads like a credit.
        val rowType = parts.firstOrNull { it.lowercase(Locale.ROOT) in TYPE_WORDS }?.lowercase(Locale.ROOT)
        // A track row on an album lists its play count where a search row
        // lists the artist, so a segment that reads as a tally is no credit.
        val artist = parts.firstOrNull {
            !it.matches(DURATION) && it.lowercase(Locale.ROOT) !in TYPE_WORDS && !it.matches(TALLY)
        }

        // The artist/album names in the subtitle carry browse endpoints; pull
        // them out so the long-press menu can open those pages.
        val credits = creditsOf(
            columns.flatMap {
                it.o("musicResponsiveListItemFlexColumnRenderer").o("text").a("runs").orEmpty()
            },
        )
        val creditedArtists = artistNamesFromRuns(subtitleRuns)
        // A podcast episode is billed to its show — "Episode • Sep 1 • Huberman
        // Lab" — and the show links to a podcast page, not an artist, so
        // neither credit reader above finds it and the date stood in instead.
        val episode = rowType == "episode" || renderer.isPodcastEpisode()
        val show = if (episode) showNameFromRuns(subtitleRuns) else null

        val thumbnails = renderer.o("thumbnail").o("musicThumbnailRenderer")
            .o("thumbnail").a("thumbnails")

        return Song(
            videoId = videoId,
            title = title,
            // Preserve the whole artist segment even when only some of its
            // names link to artist pages. The "All" tab can list only
            // "Song • 4:30" instead, and an album's own rows can carry no
            // credit at all, so retain the linked and page-level fallbacks.
            artist = creditedArtists
                ?: credits.artistName?.takeIf { it.isNotBlank() }
                ?: show
                ?: artist
                ?: fallback.artistName
                ?: "Unknown artist",
            thumbnailUrl = thumbnails.best(),
            durationText = duration,
            artistId = credits.artistId ?: fallback.artistId,
            artists = completeArtistCredits(artist.orEmpty(), credits.artists.ifEmpty { fallback.artists }),
            albumId = credits.albumId ?: fallback.albumId,
            albumName = credits.albumName ?: fallback.albumName,
            // Only playlist rows carry one; on an album or a search hit this
            // is simply absent, which is what makes "remove from playlist"
            // offer itself exactly where it means something.
            setVideoId = renderer.o("playlistItemData").s("playlistSetVideoId"),
            // The row type word is the clean signal when present ("All" tab);
            // otherwise a music-video upload gives itself away with widescreen
            // art where a catalogue track has square album cover art. Not an
            // episode, whose art is a widescreen still too: it is listened to,
            // and a "video" is dropped from the All tab's results.
            isVideo = !episode && (rowType == "video" || thumbnails.isNotSquare()),
            isExplicit = renderer.hasExplicitBadge(),
            // Extract the "Remove from history" feedback token from the row's menu, if present.
            feedbackToken = extractFeedbackToken(renderer),
        )
    }

    /**
     * One podcast episode, as a show page lists them
     * (`musicMultiRowListItemRenderer`) — the only rows on it, so before this
     * was read a show opened onto nothing to list and nothing to play.
     *
     * Nothing about it is shaped like a track row: the id is on the row's own
     * tap, title and subtitle are plain fields rather than flex columns, and
     * the runtime is in its progress bar as "2 hr 43 min". The show is named
     * only where the row appears away from its own page (`secondTitle`, as on
     * Explore's "Popular episodes"); on the show page, [show] stands in.
     *
     * Never a video, though the art is a widescreen still: an episode is
     * listened to, and it is played from YouTube's audio like any track.
     */
    private fun parseMultiRowListItem(renderer: JsonObject?, show: String?): Song? {
        if (renderer == null) return null
        val videoId = renderer.o("onTap").o("watchEndpoint").s("videoId")
            ?: renderer.o("overlay")
                .o("musicItemThumbnailOverlayRenderer").o("content")
                .o("musicPlayButtonRenderer").o("playNavigationEndpoint")
                .o("watchEndpoint").s("videoId")
            ?: return null
        val title = renderer.o("title").runs()
        if (title.isBlank()) return null
        return Song(
            videoId = videoId,
            title = title,
            artist = renderer.o("secondTitle").runs().takeIf { it.isNotBlank() }
                ?: show
                ?: "Unknown artist",
            thumbnailUrl = renderer.o("thumbnail").o("musicThumbnailRenderer")
                .o("thumbnail").a("thumbnails").best(),
            durationText = episodeRuntime(
                renderer.o("playbackProgress").o("musicPlaybackProgressRenderer")
                    .o("durationText").runs(),
            ),
            isExplicit = renderer.hasExplicitBadge(),
        )
    }

    /**
     * "2 hr 43 min" as the "2:43:00" every other row states its runtime in,
     * which is what [com.music.bitchord.data.model.durationMillis] reads.
     * Null for anything it can't read, such as another language's units.
     */
    private fun episodeRuntime(text: String): String? {
        var seconds = 0L
        RUNTIME_PART.findAll(text).forEach { part ->
            val count = part.groupValues[1].toLong()
            seconds += when (part.groupValues[2].lowercase(Locale.ROOT).first()) {
                'h' -> count * 3_600
                'm' -> count * 60
                else -> count
            }
        }
        if (seconds == 0L) return null
        return formatDurationSeconds(seconds)
    }

    /** The show an episode row's subtitle links to, by the page type that link opens. */
    private fun showNameFromRuns(runs: List<JsonElement>): String? =
        runs.firstOrNull { run ->
            run.o("navigationEndpoint").o("browseEndpoint")
                .o("browseEndpointContextSupportedConfigs")
                .o("browseEndpointContextMusicConfig").s("pageType")
                .orEmpty().contains("PODCAST_SHOW")
        }?.s("text")?.trim()?.takeIf { it.isNotBlank() }

    /**
     * The promoted result at the top of an unfiltered search is a
     * `musicCardShelfRenderer`. Unlike the rows below it, its playable id and
     * credits are placed directly on the card, so it would otherwise vanish
     * from the All tab while remaining first in the Songs tab.
     */
    private fun parseCardShelfSong(renderer: JsonObject): Song? {
        val videoId = renderer.o("onTap").o("watchEndpoint").s("videoId") ?: return null
        val title = renderer.o("title").runs()
        if (title.isBlank()) return null

        val subtitleRuns = renderer.o("subtitle").a("runs").orEmpty()
        val subtitle = subtitleRuns.joinToString("") { it.s("text").orEmpty() }
        val parts = subtitle.split(" • ").filter { it.isNotBlank() }
        val duration = parts.lastOrNull()?.takeIf { it.matches(DURATION) }
        val rowType = parts.firstOrNull { it.lowercase(Locale.ROOT) in TYPE_WORDS }
            ?.lowercase(Locale.ROOT)
        val credits = creditsOf(subtitleRuns)
        val creditedArtists = artistNamesFromRuns(subtitleRuns)
        val artist = parts.firstOrNull {
            !it.matches(DURATION) && it.lowercase(Locale.ROOT) !in TYPE_WORDS && !it.matches(TALLY)
        }
        val thumbnails = renderer.o("thumbnail").o("musicThumbnailRenderer")
            .o("thumbnail").a("thumbnails")

        return Song(
            videoId = videoId,
            title = title,
            artist = creditedArtists
                ?: credits.artistName?.takeIf { it.isNotBlank() }
                ?: artist
                ?: "Unknown artist",
            thumbnailUrl = thumbnails.best(),
            durationText = duration,
            artistId = credits.artistId,
            artists = completeArtistCredits(artist.orEmpty(), credits.artists),
            albumId = credits.albumId,
            albumName = credits.albumName,
            isVideo = rowType == "video" || thumbnails.isNotSquare(),
            isExplicit = renderer["subtitleBadges"].hasExplicitBadge(),
        )
    }

    /**
     * Who the rows inside a promoted card are by, or null if the card isn't
     * one that bills them.
     *
     * An artist card is a header with a track list under it, the same shape a
     * release page has: searching "mc stan" promotes the artist and hangs three
     * of their songs off the card, and those rows say only "Song • 3:16" —
     * the credit is on the card, stated once, so every row read on its own came
     * back as "Unknown artist". This is [pageCredit] for the one page that
     * carries a header without being a page.
     *
     * Only artist cards, which is why this reads `onTap` rather than the
     * subtitle. A song or video card's rows are *related* uploads rather than
     * its own — "Shape of You" promotes the track and lists a dance cover and a
     * choreography video under it, by other people entirely — so lending them
     * the card's credit would put the wrong name on rows that are not missing
     * one to begin with.
     */
    private fun cardShelfCredit(card: JsonObject): Credits? {
        val endpoint = card.o("onTap").o("browseEndpoint") ?: return null
        val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
            .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
        if ("ARTIST" !in pageType) return null
        val name = card.o("title").runs().takeIf { it.isNotBlank() } ?: return null
        // Deliberately no album: the card says who the song is by and nothing
        // about which release it came off, and a guess there would show up as a
        // wrong "go to album" in the row's own long-press menu.
        return Credits(artistId = endpoint.s("browseId"), artistName = name)
    }

    /** Artist, album and playlist cards use the same promoted-search container as a song. */
    private fun parseCardShelfBrowse(renderer: JsonObject): BrowseItem? {
        val endpoint = renderer.o("onTap").o("browseEndpoint") ?: return null
        val browseId = endpoint.s("browseId") ?: return null
        val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
            .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
        // An upload YouTube never matched to the catalogue, billed as an
        // "Episode" and opening an `MPED…` page. Signed out it is often what a
        // big song's own title promotes — "tum hi ho", "o maahi" — while the
        // real track sits in the rows below, so it doesn't get the top slot.
        // Read off the page type rather than the word, which is translated.
        if ("NON_MUSIC_AUDIO_TRACK" in pageType) return null
        val title = renderer.o("title").runs()
        if (title.isBlank()) return null
        val subtitle = renderer.o("subtitle").runs()
        if (VIDEO_WORD.containsMatchIn(title) || VIDEO_WORD.containsMatchIn(subtitle)) return null

        return BrowseItem(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = renderer.o("thumbnail").o("musicThumbnailRenderer")
                .o("thumbnail").a("thumbnails").best(),
            type = when {
                "ALBUM" in pageType -> BrowseType.ALBUM
                "ARTIST" in pageType -> BrowseType.ARTIST
                "PLAYLIST" in pageType -> BrowseType.PLAYLIST
                else -> BrowseType.OTHER
            },
        )
    }

    /**
     * A chart row that names an artist rather than a track — "Top artists"
     * on the Charts page lists 40 of them with no song attached, so there is
     * no `videoId` for [parseResponsiveListItem] to key off and it returns
     * null for every one. Read here off the row's own `navigationEndpoint`
     * instead (the flex columns carry only the name and a subscriber count)
     * and pointed at the artist page rather than dropped.
     */
    private fun parseArtistRow(renderer: JsonObject?): ShelfItem? {
        if (renderer == null) return null
        val endpoint = renderer.o("navigationEndpoint").o("browseEndpoint")
        val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
            .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
        if ("ARTIST" !in pageType) return null
        val browseId = endpoint.s("browseId") ?: return null

        val columns = renderer.a("flexColumns").orEmpty()
        val title = columns.getOrNull(0)
            .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
        if (title.isBlank()) return null
        val subtitle = columns.getOrNull(1)
            .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()

        val thumbnails = renderer.o("thumbnail").o("musicThumbnailRenderer")
            .o("thumbnail").a("thumbnails")
        return ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnails.best(),
            videoId = null,
            browseId = browseId,
        )
    }

    /** The artist / album pages a run list links out to, and their names. */
    private data class Credits(
        val artistId: String? = null,
        val artistName: String? = null,
        /** Every credited artist, not just the lead — see [Song.artists]. */
        val artists: List<ArtistRef> = emptyList(),
        val albumId: String? = null,
        val albumName: String? = null,
    )

    /**
     * The artist and album a run list links out to, and every credited artist.
     *
     * A byline states one navigation endpoint per artist, so a collaboration
     * arrives here as several runs rather than as one run with a longer name.
     * Taking the first and dropping the rest is what left every credit after
     * the lead unopenable: there was no id for it, and a name is not an
     * identity, so searching for one finds whoever else answers to it.
     *
     * Only the first ARTIST and ALBUM run become [artistId] and [albumId],
     * because that is what the rest of the app treats as *the* artist and *the*
     * album. Every ARTIST run is kept in [artists], in the order written.
     *
     * Every link read here is also handed to [ArtistNameIndex], because YouTube
     * is not consistent about which credited artists it links — see that class
     * for the rows that come back with one name linked and the next not.
     */
    private fun creditsOf(runs: List<JsonElement>): Credits {
        var credits = Credits()
        val artists = mutableListOf<ArtistRef>()
        runs.forEach { run ->
            val browse = run.o("navigationEndpoint").o("browseEndpoint")
            val id = browse.s("browseId") ?: return@forEach
            val pageType = browse.o("browseEndpointContextSupportedConfigs")
                .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
            if ("ARTIST" !in pageType && "ALBUM" !in pageType) return@forEach
            val name = run.s("text").orEmpty()
            if ("ARTIST" in pageType) {
                if (name.isNotBlank()) {
                    artists += ArtistRef(name = name, browseId = id)
                }
                if (credits.artistId == null) {
                    credits = credits.copy(artistId = id, artistName = name)
                }
            } else if (credits.albumId == null) {
                credits = credits.copy(albumId = id, albumName = name)
            }
        }
        ArtistNameIndex.record(artists)
        return if (artists.isEmpty()) credits else credits.copy(artists = artists)
    }

    /**
     * Every name in the artist segment, including names without a browse link.
     * YouTube alternates name and separator runs inside a bullet-delimited
     * segment, but only some names are guaranteed to carry an artist endpoint.
     */
    private fun artistNamesFromRuns(runs: List<JsonElement>): String? {
        val groups = mutableListOf<MutableList<JsonElement>>(mutableListOf())
        runs.forEach { run ->
            if (run.s("text")?.trim() == "•") {
                groups += mutableListOf<JsonElement>()
            } else {
                groups.last() += run
            }
        }
        val artistGroup = groups.firstOrNull { group ->
            group.any { run ->
                val pageType = run.o("navigationEndpoint").o("browseEndpoint")
                    .o("browseEndpointContextSupportedConfigs")
                    .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
                "ARTIST" in pageType
            }
        } ?: return null
        return artistGroup.mapIndexedNotNull { index, run ->
            if (index % 2 != 0) return@mapIndexedNotNull null
            run.s("text")?.trim()?.takeIf { it.isNotBlank() }
        }.distinct().joinToString(", ").ifBlank { null }
    }

    /**
     * Who a release page is billed to, off its own header.
     *
     * An album or single doesn't repeat the credit on every track — it says
     * "Single • Dhanda Nyoliwala" once at the top and then lists bare titles,
     * so every row read on its own comes back as "Unknown artist". The header
     * is that missing credit, and carries the artist's browse id with it, so
     * the long-press menu can still open the artist page from those rows.
     *
     * Only releases, never playlists: a playlist's header names whoever put
     * it together, which is not what its tracks are by. Playlist rows carry
     * their own credits anyway.
     */
    private fun pageCredit(root: JsonElement): Credits {
        val header = HEADER_RENDERERS.firstNotNullOfOrNull {
            collectRenderers(root, it).firstOrNull()
        } ?: return Credits()
        // The current header hangs the artist off a strapline above the title;
        // the older one packs it into the subtitle, "Album • Artist • 2024".
        val lines = HEADER_CREDIT_LINES.map { header.o(it).a("runs").orEmpty() }
        // Split per line, not across them: the strapline and the subtitle are
        // separate sentences, and running them together would weld the artist
        // onto the word that says this is a release at all.
        val parts = lines.flatMap { line ->
            line.joinToString("") { it.s("text").orEmpty() }.split(" • ", " · ").map(String::trim)
        }
        if (parts.none { it.lowercase(Locale.ROOT) in RELEASE_WORDS }) return Credits()

        val credits = creditsOf(lines.flatten())
        val creditedArtists = lines.firstNotNullOfOrNull(::artistNamesFromRuns)
        if (creditedArtists != null) return credits.copy(artistName = creditedArtists)
        // An artist YouTube has no page for is named in the same line without
        // a link to follow, leaving the name as the only thing to go on.
        val name = parts.firstOrNull {
            it.isNotBlank() && it.lowercase(Locale.ROOT) !in TYPE_WORDS && !it.matches(TALLY) &&
                !it.matches(YEAR) && !it.matches(DURATION)
        }
        return credits.copy(artistName = name)
    }

    /** How an album or playlist page bills itself, off its own header. */
    data class BrowseHeader(
        val title: String,
        /** The line under it — "Album • Artist • 2024", or a playlist's blurb. */
        val subtitle: String,
        val thumbnailUrl: String?,
    )

    /**
     * What a release or playlist page calls itself.
     *
     * Every other way into a detail page comes from a card that already carried
     * the name and the cover, so nothing used to have to ask. A YouTube Music
     * link tapped outside the app carries a browse id and nothing else — see
     * [com.music.bitchord.playback.MusicLink] — and a page with a blank title
     * over a track list reads as the app having half-loaded.
     */
    fun parseBrowseHeader(root: JsonElement): BrowseHeader? {
        val header = HEADER_RENDERERS.firstNotNullOfOrNull {
            collectRenderers(root, it).firstOrNull()
        } ?: return null
        val title = header.o("title").runs()
        if (title.isBlank()) return null
        // Current headers split the artist and release details across these two
        // lines: the strapline has the artist, while the subtitle holds
        // "Album • 2024". Keep both; taking only the first silently loses the
        // release year on album pages. Older headers put everything in one of
        // the two lines, which is covered as well.
        val subtitle = HEADER_CREDIT_LINES
            .map { header.o(it).runs() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" • ")
        return BrowseHeader(
            title = title,
            subtitle = subtitle,
            // Header shapes drift — a cropped square here, a plain thumbnail
            // there — so the first image under the header is the cover.
            thumbnailUrl = collectRenderers(header, "musicThumbnailRenderer").firstOrNull()
                .o("thumbnail").a("thumbnails").best(),
        )
    }

    /**
     * The playlist that contains a catalogue album's complete track listing.
     *
     * Album browse pages can expose only a short preview even though their
     * header reports the release's full song count. The play action points at
     * the playlist that backs the release, which is the authoritative listing.
     * Keep the search scoped to the page header: recommendation shelves contain
     * play actions for other releases too.
     */
    fun parseAlbumPlaylistId(root: JsonElement): String? {
        val header = HEADER_RENDERERS.firstNotNullOfOrNull {
            collectRenderers(root, it).firstOrNull()
        }
        if (header != null) {
            collectRenderers(header, "musicPlayButtonRenderer")
                .firstNotNullOfOrNull { it.playlistIdFromPlayAction() }
                ?.let { return it }
            collectRenderers(header, "buttonRenderer")
                .firstNotNullOfOrNull { it.playlistIdFromPlayAction() }
                ?.let { return it }
        }

        // Some album layouts omit the header play button but repeat the same
        // playlist in the canonical album URL.
        val canonical = root.o("microformat").o("microformatDataRenderer").s("urlCanonical")
            ?: return null
        return canonical.substringAfter("list=", missingDelimiterValue = "")
            .substringBefore('&')
            .takeIf { it.isNotBlank() }
    }

    private fun JsonElement.playlistIdFromPlayAction(): String? {
        val endpoint = o("playNavigationEndpoint")
            ?: o("navigationEndpoint")
            ?: this
        return endpoint.o("watchPlaylistEndpoint").s("playlistId")
            ?: endpoint.o("watchEndpoint").s("playlistId")
    }

    /**
     * The editorial blurb YouTube Music writes for a release or an artist —
     * "About the album" / "About the artist" on the web player.
     *
     * It arrives as its own shelf (`musicDescriptionShelfRenderer`) on a
     * current-layout page, but the field also turns up directly on the
     * header itself on some responses, so both are tried. Absent from a
     * playlist page — YouTube writes these for its own catalogue, not for
     * something a user put together — which is why callers only surface it
     * for [com.music.bitchord.data.model.BrowseType.ALBUM] and
     * [com.music.bitchord.data.model.BrowseType.ARTIST].
     */
    fun parseDescription(root: JsonElement): String? {
        val shelf = collectRenderers(root, "musicDescriptionShelfRenderer")
            .firstOrNull()?.o("description").runs()
        if (shelf.isNotBlank()) return shelf
        val onHeader = (HEADER_RENDERERS + "musicImmersiveHeaderRenderer")
            .firstNotNullOfOrNull { name ->
                collectRenderers(root, name).firstOrNull()
                    ?.o("description").runs().takeIf { it.isNotBlank() }
            }
        return onHeader
    }

    /**
     * The account header buried in the `account_menu` popup. Not every client
     * gets an `email` back — some return only the @handle — so whichever is
     * present is used as the secondary line.
     */
    fun parseAccount(response: JsonElement): Account? {
        val header = collectRenderers(response, "activeAccountHeaderRenderer").firstOrNull()
            ?: return null
        val name = header.o("accountName").runs()
            .ifBlank { header.o("accountName").s("simpleText").orEmpty() }
        if (name.isBlank()) return null
        val email = header.o("email").runs()
            .ifBlank { header.o("email").s("simpleText").orEmpty() }
            .ifBlank { header.o("channelHandle").runs() }
        return Account(
            name = name,
            email = email,
            thumbnailUrl = header.o("accountPhoto").a("thumbnails").best(),
        )
    }

    /**
     * The channels a switcher response offers, in the order YouTube lists them.
     *
     * Read by scanning for `accountItem` rather than by walking a fixed path:
     * the two endpoints that produce this list ([Innertube.accountsList] and
     * [Innertube.accountSwitcher]) wrap the same item renderer in different
     * envelopes, and the wrapper is not the part worth agreeing on.
     *
     * The two tokens are likewise found by name anywhere inside the item. They
     * arrive as a list of single-key objects under `supportedTokens`, in no
     * promised order and alongside tokens meant for other purposes, so a
     * positional read of that list would be a guess about a structure Google
     * never said was ordered.
     *
     * An entry with neither token is dropped. There would be nothing to send
     * for it, and offering a channel that silently keeps the current one is
     * worse than not listing it.
     */
    fun parseAccountChannels(root: JsonElement): List<AccountChannel> =
        collectRenderers(root, "accountItem").mapNotNull { item ->
            val name = item.o("accountName").runs()
                .ifBlank { item.o("accountName").s("simpleText").orEmpty() }
            if (name.isBlank()) return@mapNotNull null
            val pageId = item.findString("pageId")
            val dataSyncId = normalizeDataSyncId(item.findString("datasyncIdToken"))
            if (pageId == null && dataSyncId == null) return@mapNotNull null
            AccountChannel(
                name = name,
                subtitle = item.o("channelHandle").runs()
                    .ifBlank { item.o("channelHandle").s("simpleText").orEmpty() }
                    .ifBlank { item.o("accountByline").runs() }
                    .ifBlank { item.o("accountByline").s("simpleText").orEmpty() },
                thumbnailUrl = item.o("accountPhoto").a("thumbnails").best(),
                pageId = pageId,
                dataSyncId = dataSyncId,
                activeOnWeb = (item["isSelected"] as? JsonPrimitive)?.content == "true",
            )
        }.distinctBy { it.key }

    /**
     * How many rows of a watch queue YouTube paired with their other version
     * (a `playlistPanelVideoWrapperRenderer`), and how many of those pairs
     * offered an audio track — for the debug log, since signed-out responses
     * carry no pairs at all.
     */
    fun watchQueuePairs(root: JsonElement): Pair<Int, Int> {
        val wrappers = collectRenderers(root, "playlistPanelVideoWrapperRenderer")
        return wrappers.size to wrappers.count { wrapper -> wrapperRenderers(wrapper).any { it.isAudioTrack() } }
    }

    private fun wrapperRenderers(wrapper: JsonObject): List<JsonObject> =
        listOfNotNull(wrapper.o("primaryRenderer").o("playlistPanelVideoRenderer")) +
            wrapper.a("counterpart").orEmpty().mapNotNull { it.o("counterpartRenderer").o("playlistPanelVideoRenderer") }

    /** A catalogue song (ATV), as opposed to a music video upload. */
    private fun JsonObject.isAudioTrack(): Boolean = musicVideoType() == MUSIC_VIDEO_TYPE_ATV

    private fun JsonObject.musicVideoType(): String? =
        o("navigationEndpoint").o("watchEndpoint").o("watchEndpointMusicSupportedConfigs")
            .o("watchEndpointMusicConfig").s("musicVideoType")

    private const val MUSIC_VIDEO_TYPE_ATV = "MUSIC_VIDEO_TYPE_ATV"

    /**
     * Tracks of a watch queue (`next` response) — the AutoPlay radio mix.
     *
     * With [preferAudio], a row YouTube pairs with its other version — an
     * official video and the song it's a video of, the Song/Video switch in
     * YouTube Music — comes back as the song, so it plays as audio straight
     * away instead of being matched to its audio version afterwards. Without
     * it, both halves of a pair are read, as they always have been.
     *
     * [preferVideo] is the other way round: a pair comes back as its music
     * video, for a queue that plays on from a video.
     */
    fun parseWatchQueue(root: JsonElement, preferAudio: Boolean = false, preferVideo: Boolean = false): List<Song> {
        val out = LinkedHashMap<String, Song>()
        // Each pair stands in the queue as one row: the audio half where
        // there is one, and the other half dropped.
        val replacements = HashMap<String, JsonObject>()
        val dropped = HashSet<String>()
        if (preferAudio || preferVideo) {
            collectRenderers(root, "playlistPanelVideoWrapperRenderer").forEach { wrapper ->
                val halves = wrapperRenderers(wrapper)
                val primary = halves.firstOrNull() ?: return@forEach
                val audio = halves.firstOrNull { if (preferVideo) !it.isAudioTrack() else it.isAudioTrack() }
                    ?: return@forEach
                val primaryId = primary.s("videoId") ?: return@forEach
                replacements[primaryId] = audio
                halves.filter { it !== primary }.mapNotNullTo(dropped) { it.s("videoId") }
            }
        }
        collectRenderers(root, "playlistPanelVideoRenderer").forEach { found ->
            val foundId = found.s("videoId") ?: return@forEach
            if (foundId in dropped) return@forEach
            val song = panelSong(replacements[foundId] ?: found) ?: return@forEach
            out[song.videoId] = song
        }
        return out.values.toList()
    }

    /** One row of a watch queue as a [Song], or null for a row with no id or title. */
    private fun panelSong(renderer: JsonObject): Song? {
        val videoId = renderer.s("videoId") ?: return null
        val title = renderer.o("title").runs()
        if (title.isBlank()) return null
        // The byline packs artist, views and likes into one run list; only
        // the leading runs before the first bullet are the credit.
        val bylineRuns = renderer.o("longBylineText").a("runs").orEmpty()
        val byline = bylineRuns.map { it.s("text").orEmpty() }
        val artist = byline.takeWhile { !it.contains("•") }.joinToString("").trim()
        // Those same runs link out to the artist and album pages, which is
        // how a track started from the queue knows where it came from.
        val credits = creditsOf(bylineRuns)
        return Song(
            videoId = videoId,
            title = title,
            artist = artist,
            thumbnailUrl = upgradeVideoThumb(
                videoId,
                renderer.o("thumbnail").a("thumbnails").best(),
            ),
            durationText = renderer.o("lengthText").runs().takeIf { it.isNotBlank() },
            artistId = credits.artistId,
            artists = completeArtistCredits(artist.orEmpty(), credits.artists),
            albumId = credits.albumId,
            albumName = credits.albumName,
            // A catalogue track is credited "Artist • Album • Year"; the
            // matching music video is "Artist • 417M views • 2.4M likes".
            isVideo = byline.any { it.contains("views", ignoreCase = true) },
            isExplicit = renderer.hasExplicitBadge(),
        )
    }

    /**
     * The "Remove from history" feedback token on a history row's menu, or
     * null. The same plain menu items also carry other feedback actions —
     * "Don't recommend this", for one — so only the item wearing the DELETE
     * icon is taken; sending a stranger's token would quietly do something
     * else to the account.
     */
    private fun extractFeedbackToken(renderer: JsonObject): String? =
        renderer.o("menu")
            ?.o("menuRenderer")
            ?.a("items")
            ?.firstNotNullOfOrNull { item ->
                val service = item.o("menuServiceItemRenderer") ?: return@firstNotNullOfOrNull null
                if (service.o("icon")?.s("iconType") != "DELETE") return@firstNotNullOfOrNull null
                service.o("serviceEndpoint")?.o("feedbackEndpoint")?.s("feedbackToken")
            }

    /**
     * The account's own state for one track, read off the watch queue's row
     * menu: the thumbs rating, and the tokens that toggle library membership.
     *
     * Read from `next` rather than from anywhere cheaper because there is
     * nowhere cheaper — no endpoint answers "is this liked" on its own, and
     * library membership is only ever expressed as a pair of opaque tokens
     * attached to a rendered row. The queue's own entry for the track carries
     * both, so one call answers the whole menu.
     *
     * Scoped to [videoId]'s row: a watch queue is a list, and reading the
     * first `likeButtonRenderer` in the response would answer for whichever
     * track happened to be rendered first.
     */
    fun parseSongMenu(root: JsonElement, videoId: String): SongMenu? {
        val row = collectRenderers(root, "playlistPanelVideoRenderer")
            .firstOrNull { it.s("videoId") == videoId }
            ?: return null

        // Null, not INDIFFERENT, for anything this row doesn't actually say —
        // see [SongMenu.likeStatus]. A missing like button and a stated
        // "no rating" are different answers and must not collapse into one.
        val likeStatus = when (
            collectRenderers(row, "likeButtonRenderer").firstOrNull().s("likeStatus")
        ) {
            "LIKE" -> LikeStatus.LIKE
            "DISLIKE" -> LikeStatus.DISLIKE
            "INDIFFERENT" -> LikeStatus.INDIFFERENT
            else -> null
        }

        // A row's menu carries several toggles that all hang a feedback token
        // off the same endpoint — "Don't recommend this", "Remove from
        // history". Only the one wearing a library icon is this one, and
        // taking the first token that turned up meant reading a stranger's
        // state: its default icon isn't LIBRARY_ADD, so every song it matched
        // claimed to already be in the library.
        val toggle = collectRenderers(row, "toggleMenuServiceItemRenderer")
            .firstOrNull { it.feedbackToken("defaultServiceEndpoint") != null && it.isLibraryToggle }
        // A toggle states the action available *now* as its default and the
        // way back as its toggled half, so which icon leads also says whether
        // the track is in the library already.
        val defaultAdds = toggle.o("defaultIcon").s("iconType") == "LIBRARY_ADD"
        val defaultToken = toggle.feedbackToken("defaultServiceEndpoint")
        val toggledToken = toggle.feedbackToken("toggledServiceEndpoint")

        return SongMenu(
            likeStatus = likeStatus,
            inLibrary = toggle != null && !defaultAdds,
            addToLibraryToken = if (defaultAdds) defaultToken else toggledToken,
            removeFromLibraryToken = if (defaultAdds) toggledToken else defaultToken,
        )
    }

    private fun JsonElement?.feedbackToken(endpoint: String): String? =
        this.o(endpoint).o("feedbackEndpoint").s("feedbackToken")

    /**
     * Whether a toggle menu item is the library one, told by its icons rather
     * than by its label — the label is localised, the icon type never is.
     */
    private val JsonElement?.isLibraryToggle: Boolean
        get() = LIBRARY_ICONS.any {
            o("defaultIcon").s("iconType") == it || o("toggledIcon").s("iconType") == it
        }

    private val LIBRARY_ICONS = setOf("LIBRARY_ADD", "LIBRARY_REMOVE", "LIBRARY_SAVED")

    /**
     * Whether the album or playlist a browse response describes is in the
     * library, and the id that would change that — see [LibraryState].
     *
     * Both come off the page header, and both have to. A release's save control
     * is a [toggleButtonRenderer][isSaveToggle] wearing YouTube's bookmark
     * icons, *not* a like button: every track row on the page carries a
     * `likeButtonRenderer` aimed at its own `videoId` and the release carries
     * none at all, so reading a like button here answers for a track. Which is
     * how the first cut of this came back empty on every page — thirteen like
     * buttons on an album, every one of them a row's.
     *
     * The id is read from the header's *play* button, because it isn't the
     * browse id the page was fetched with: an `MPREb…` album is backed by an
     * `OLAK5uy_…` playlist, which the button names as a `watchPlaylistEndpoint`,
     * while a playlist page names its own raw id as a `watchEndpoint`. One of
     * the two answers for either kind of page.
     *
     * Scoped to the header rather than walked for, which matters more here than
     * it looks: an album page's "more from this artist" carousel is full of
     * *other* releases' playlist ids — a dozen of them, ahead of the header in
     * document order — so a page-wide walk would quietly save the wrong record.
     *
     * Null when the header has no save button to read: a continuation, a local
     * page, an auto-playlist, or a release YouTube marks unsaveable.
     */
    fun parseLibraryState(root: JsonElement): LibraryState? {
        val buttons = collectRenderers(root, "musicResponsiveHeaderRenderer")
            .firstOrNull()
            .a("buttons")
            .orEmpty()
        val save = buttons.firstNotNullOfOrNull { it.o("toggleButtonRenderer")?.takeIf { b -> b.isSaveToggle } }
            ?: return null
        if (save.s("isDisabled") == "true") return null
        // A play button states the release as a playlist, which is the one
        // thing on the page that names what saving would act on.
        val play = buttons.firstNotNullOfOrNull { it.o("musicPlayButtonRenderer").o("playNavigationEndpoint") }
        return LibraryState(
            playlistId = play.o("watchPlaylistEndpoint").s("playlistId")
                ?: play.o("watchEndpoint").s("playlistId")
                ?: return null,
            // The toggle carries the answer directly, rather than the
            // which-icon-leads reading a menu toggle needs: a button that is
            // *shown* toggled is one whose release is already saved.
            saved = save.s("isToggled") == "true",
        )
    }

    /**
     * Whether a header toggle is the save-to-library one rather than the
     * description's expander, told by its icons for the same reason
     * [isLibraryToggle] is: the label is localised, the icon type never is.
     *
     * Bookmarks, not the `LIBRARY_*` icons a track's menu uses — YouTube draws
     * the two actions differently even though they land in the same library.
     */
    private val JsonElement?.isSaveToggle: Boolean
        get() = o("defaultIcon").s("iconType") == "BOOKMARK_BORDER" ||
            o("toggledIcon").s("iconType") == "BOOKMARK"

    /**
     * Reads YouTube `WEB`'s playlist save button (`toggleButtonViewModel` with
     * `PLAYLIST_ADD` / `PLAYLIST_ADD_CHECK`) and its `likeEndpoint.likeParams` /
     * `removeLikeParams`. Returns `(libraryState, likeParams, removeLikeParams)`.
     */
    fun parseWebPlaylistLibraryState(root: JsonElement): Triple<LibraryState, String?, String?>? {
        val header = (root as? JsonObject)?.get("header") ?: return null
        val toggle = collectRenderers(header, "toggleButtonViewModel").firstOrNull { vm ->
            val defaultIcon = vm.o("defaultButtonViewModel").o("buttonViewModel").s("iconName")
            val toggledIcon = vm.o("toggledButtonViewModel").o("buttonViewModel").s("iconName")
            defaultIcon == "PLAYLIST_ADD" || toggledIcon == "PLAYLIST_ADD_CHECK"
        } ?: return null
        val defaultLike = toggle.o("defaultButtonViewModel").o("buttonViewModel")
            .o("onTap").o("innertubeCommand").o("likeEndpoint")
        val toggledLike = toggle.o("toggledButtonViewModel").o("buttonViewModel")
            .o("onTap").o("innertubeCommand").o("likeEndpoint")
        val playlistId = defaultLike.o("target").s("playlistId")
            ?: toggledLike.o("target").s("playlistId")
            ?: return null
        val saved = toggle.b("isToggled")
        val likeParams = defaultLike.s("likeParams")
        val removeLikeParams = toggledLike.s("removeLikeParams")
        return Triple(LibraryState(playlistId = playlistId, saved = saved), likeParams, removeLikeParams)
    }

    /**
     * Whether a playlist page is one the account *made*, rather than one it
     * merely saved — null when the response doesn't say either way.
     *
     * The library feed can't answer this. `FEmusic_liked_playlists` lists a
     * stranger's playlist this account saved in exactly the same shape as one
     * this account created (see [parseUserPlaylists]), which is how Rename and
     * Delete came to be offered on someone else's playlist. The page can
     * answer, and does so three ways over:
     *
     *  - An own playlist's header comes wrapped in
     *    `musicEditablePlaylistDetailHeaderRenderer` — YouTube's own words for
     *    "this belongs to whoever is asking".
     *  - Its header menu carries the Edit and Delete rows, read by icon rather
     *    than by label for the same reason [isSaveToggle] is.
     *  - Its header carries no save bookmark, and a saved playlist's always
     *    does: there is nothing to save a playlist already yours *into*. So a
     *    playlist header without one is this account's.
     *
     * Any one of the three is enough, because the two mistakes cost different
     * amounts. Reading "saved" as "own" puts a Delete button on a playlist the
     * account cannot delete; reading "own" as "saved" takes Rename and Delete
     * off the user's own playlist, which is a feature quietly vanishing. Three
     * readings rather than one so a layout change can only ever cause the
     * first, which the edit endpoint would refuse anyway.
     *
     * Only meaningful for a `VL…` playlist page — an album has a save bookmark
     * and no owner in this sense at all, and a continuation has no header.
     */
    fun parsePlaylistOwned(root: JsonElement): Boolean? {
        if (collectRenderers(root, "musicEditablePlaylistDetailHeaderRenderer").isNotEmpty()) {
            return true
        }
        // Scoped to the header, not walked for: every track row on the page
        // carries its own menu, and a row's "Remove from playlist" would
        // answer for the row rather than for the playlist.
        val header = collectRenderers(root, "musicResponsiveHeaderRenderer").firstOrNull()
            ?: return null
        if (collectRenderers(header, "menuNavigationItemRenderer")
                .any { it.o("icon").s("iconType") in OWNER_ICONS }
        ) {
            return true
        }
        return header.a("buttons").orEmpty().none { it.o("toggleButtonRenderer").isSaveToggle }
    }

    /** Header menu icons only the playlist's owner is offered. */
    private val OWNER_ICONS = setOf("DELETE", "EDIT")

    /**
     * The playlists the account can be asked to add a track to.
     *
     * `FEmusic_liked_playlists` also carries the "New playlist" tile (no
     * browse id, so it never survives [parseLibraryItems]), the Liked Music
     * auto-playlist and YouTube's own generated mixes — none of which take an
     * edit.
     *
     * Filtered by exclusion rather than by requiring a `PL` prefix. Playlist
     * ids are not as regular as they look, and a list that quietly drops the
     * user's own playlist is worse than one that offers a playlist the edit
     * endpoint then refuses — which it reports, and which the picker surfaces.
     *
     * Whether a playlist is *owned* rather than merely saved isn't stated on
     * this feed at all, so it isn't decided here: this stays the permissive
     * list the picker wants, and [parsePlaylistOwned] is what rules a saved
     * playlist out of being renamed or deleted.
     */
    fun parseUserPlaylists(root: JsonElement): List<UserPlaylist> =
        parseUserPlaylists(parseLibraryItems(root))

    fun parseUserPlaylists(items: List<ShelfItem>): List<UserPlaylist> =
        items.mapNotNull { item ->
            val browseId = item.browseId ?: return@mapNotNull null
            if (!browseId.startsWith("VL")) return@mapNotNull null
            if (NOT_EDITABLE.any { browseId.startsWith("VL$it") }) return@mapNotNull null
            UserPlaylist(
                playlistId = browseId.removePrefix("VL"),
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
            )
        }

    private fun parseTwoRowItem(renderer: JsonObject?): ShelfItem? {
        if (renderer == null) return null
        val title = renderer.o("title").runs()
        if (title.isBlank()) return null
        val endpoint = renderer.o("navigationEndpoint")
        val browseId = endpoint.o("browseEndpoint").s("browseId")
        // History/"Listen again" cards for tracks YouTube never catalogued
        // as a proper Song carry no watchEndpoint at all — just a browseId
        // to a "non-music audio track page" prefixed MPED<videoId>. That's
        // the actual video id, not a real browsable page.
        val videoId = endpoint.o("watchEndpoint").s("videoId")
            ?: browseId?.takeIf { it.startsWith("MPED") }?.removePrefix("MPED")
        val resolvedBrowseId = browseId?.takeUnless { it.startsWith("MPED") }
        val thumbnails = renderer.o("thumbnailRenderer").o("musicThumbnailRenderer")
            .o("thumbnail").a("thumbnails")
        val subtitle = renderer.o("subtitle").runs()
        // A card with no browse target is a playable track, not an album,
        // playlist or artist; widescreen art on one of those means it's a
        // music-video upload rather than the catalogue track, which the
        // player can now show — same test as parseResponsiveListItem's.
        val isVideo = resolvedBrowseId == null && videoId != null && (
            thumbnails.isNotSquare() ||
                renderer.s("aspectRatio")?.contains("16_9") == true
            )
        // An album/playlist billed as a video chart/compilation — "N videos"
        // in the subtitle, or "video" in the card's own title (e.g. "Daily
        // Top Music Videos") — is the same dead-end as in parseBrowseItem.
        // A plain track card is exempt: a song can legitimately be titled
        // "Video Games" without being a music-video upload.
        if (resolvedBrowseId != null &&
            !resolvedBrowseId.startsWith("VL") &&
            !resolvedBrowseId.startsWith("PL") &&
            !resolvedBrowseId.startsWith("MPRE") &&
            !resolvedBrowseId.startsWith("UC") &&
            (VIDEO_WORD.containsMatchIn(title) || VIDEO_WORD.containsMatchIn(subtitle))
        ) {
            return null
        }
        return ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnails.best(),
            videoId = videoId,
            browseId = resolvedBrowseId,
            isVideo = isVideo,
        )
    }

    /**
     * The credit out of a shelf card's subtitle, which reads "Song • Chelsea
     * Wolfe" rather than just the artist — [parseTwoRowItem] keeps the whole
     * line because the card shows it as billed, but starting a radio off the
     * card and carrying that line into [Song.artist] would print the label
     * everywhere the field is read afterwards: the player, the mini player,
     * a shared link, a scrobble. Same split as [parseResponsiveListItem]'s
     * subtitle, so a "Song" or "Single" heading drops out the same way.
     */
    fun artistFromSubtitle(subtitle: String): String {
        val parts = subtitle.split(" • ").map(String::trim).filter { it.isNotBlank() }
        return parts.firstOrNull {
            it.lowercase() !in TYPE_WORDS && !it.matches(TALLY) && !it.matches(DURATION)
        } ?: subtitle
    }

    /**
     * Playlist-id prefixes nothing can be added to: `LM` is Liked Music (a
     * song joins it by being liked), `SE` is Episodes for Later, `RD` is a
     * generated radio mix, and `OLAK`/`MPRE` are albums wearing a playlist id.
     */
    private val NOT_EDITABLE = listOf("LM", "LL", "WL", "SE", "RD", "OLAK", "MPRE")

    /** YouTube nests this badge differently across search, album and queue renderers. */
    private fun JsonElement?.hasExplicitBadge(): Boolean? =
        true.takeIf {
            when (this) {
                is JsonPrimitive -> contentOrNull == "MUSIC_EXPLICIT_BADGE"
                is JsonArray -> any { it.hasExplicitBadge() == true }
                is JsonObject -> values.any { it.hasExplicitBadge() == true }
                null -> false
            }
        }

    private val DURATION = Regex("""\d+:\d{2}""")
    /** One unit of an episode's runtime — "2 hr", "43 min", "10 sec". */
    private val RUNTIME_PART = Regex("""(\d+)\s*(hours?|hr|min|sec)""", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("""\d{4}""")
    /**
     * A counted quantity rather than a name — "12.4M plays", "13 songs",
     * "1 hour, 4 minutes". Deliberately narrow: it has to leave "21 Savage"
     * and "50 Cent" alone, so a number only disqualifies a segment when it is
     * counting one of the words YouTube counts with.
     */
    private val TALLY = Regex(
        """[\d.,]+\s*[KMB]?\s+(plays|views|likes|songs|tracks|subscribers|""" +
            """hours?|minutes?|seconds?)\b.*""",
        RegexOption.IGNORE_CASE,
    )
    /** Header words that mark a page as a release, whose rows share its credit. */
    private val RELEASE_WORDS = setOf("album", "single", "ep")
    private val HEADER_RENDERERS = listOf(
        "musicResponsiveHeaderRenderer",
        "musicDetailHeaderRenderer",
    )
    /** Header lines that name the artist, in either header shape. */
    private val HEADER_CREDIT_LINES = listOf("straplineTextOne", "subtitle")
    private val TYPE_WORDS = setOf(
        "song", "video", "album", "single", "ep", "artist",
        "playlist", "podcast", "episode",
    )
    /**
     * Flags a browse card as video content: "50 videos" in a subtitle
     * (instead of "50 songs"), or the word right in a title like
     * "Daily Top Music Videos".
     */
    private val VIDEO_WORD = Regex("""\bvideos?\b""", RegexOption.IGNORE_CASE)
}

// ---- Tiny JSON navigation helpers (null-safe, never throw) ------------------

private fun JsonElement?.o(key: String): JsonObject? =
    (this as? JsonObject)?.get(key) as? JsonObject

private fun JsonElement?.a(key: String): JsonArray? =
    (this as? JsonObject)?.get(key) as? JsonArray

private fun JsonElement?.s(key: String): String? =
    ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull

private fun JsonElement?.b(key: String): Boolean =
    s(key)?.equals("true", ignoreCase = true) == true

/**
 * The first string under [key] anywhere in the subtree, by name rather than by
 * path — for a value whose position is not promised. See [InnertubeParser.parseAccountChannels].
 */
private fun JsonElement?.findString(key: String): String? = when (this) {
    is JsonObject -> {
        (this[key] as? JsonPrimitive)?.contentOrNull
            ?: values.firstNotNullOfOrNull { it.findString(key) }
    }
    is JsonArray -> firstNotNullOfOrNull { it.findString(key) }
    else -> null
}

/** Whether [key] appears as an object key anywhere in the subtree. */
private fun JsonElement?.hasKey(key: String): Boolean = when (this) {
    is JsonObject -> containsKey(key) || values.any { it.hasKey(key) }
    is JsonArray -> any { it.hasKey(key) }
    else -> false
}

/** Whether a row plays a podcast episode, by the type its play action states. */
private fun JsonObject.isPodcastEpisode(): Boolean =
    findString("musicVideoType") == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"

/** Whether a track row is one of the signed-in user's own uploads. */
private fun JsonObject.isPrivateUpload(): Boolean =
    hasKey("musicDeletePrivatelyOwnedEntityCommand") ||
        findString("musicVideoType")?.contains("PRIVATELY_OWNED", ignoreCase = true) == true

private fun JsonElement?.runs(): String =
    this.a("runs")?.joinToString("") { it.s("text").orEmpty() }.orEmpty()

/** The first run's text alone — for a field that is a count or a label, never a sentence. */
private fun JsonElement?.firstRunText(): String? =
    this.a("runs")?.firstOrNull().s("text")

/**
 * Last thumbnail is the largest, taken exactly as offered.
 *
 * This used to rewrite the size hint up to 544px on the way past, on the
 * reasoning that YouTube will serve any size asked for and bigger is better.
 * It is, for the one image drawn full-screen — and it is wasteful for every
 * other, which is most of them: YouTube offers a search row's cover at 120px
 * for 7.8kB and will happily serve the same cover at 544px for 84kB, to fill
 * a square the size of a fingertip.
 *
 * So the size is now decided where the image is drawn rather than here, by
 * [com.music.bitchord.data.model.artworkAt] — which trades up just as freely
 * as it trades down, and is what the player calls.
 */
private fun JsonArray?.best(): String? = this?.lastOrNull().s("url")?.let { url ->
    if (url.startsWith("//")) "https:$url" else url
}

/**
 * Catalogue art is always square; a music-video upload's thumbnail is
 * widescreen. Missing dimensions default to "square" so a row is never
 * dropped just because the field wasn't present.
 */
private fun JsonArray?.isNotSquare(): Boolean {
    val last = this?.lastOrNull()
    val width = last.s("width")?.toDoubleOrNull() ?: return false
    val height = last.s("height")?.toDoubleOrNull() ?: return false
    if (width <= 0 || height <= 0) return false
    return width / height !in 0.85..1.15
}
