package com.music.bitchord.data

import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.AccountChannel
import com.music.bitchord.data.model.isExactArtistMatch
import com.music.bitchord.data.model.normalizedArtistName
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeFeed
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.playlistMoves
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShortVideo
import com.music.bitchord.data.model.ShortsFeed
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SongMenu
import com.music.bitchord.data.model.SubscribedChannel
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.VideoCaptionCue
import com.music.bitchord.data.model.VideoCaptionTrack
import com.music.bitchord.data.model.VideoComment
import com.music.bitchord.data.model.VideoCommentsResult
import com.music.bitchord.data.model.VideoWatchInfo
import com.music.bitchord.data.model.WatchTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Suspend API over Innertube. Every call returns a Result so the UI can show a real error. */
object YtMusicRepository {

    private const val TAG = "BitChord"
    private val moodGenreShelfCache = ConcurrentHashMap<String, List<HomeShelf>>()
    private val watchInfoCache = ConcurrentHashMap<String, Pair<VideoWatchInfo, Long>>()
    private val artistPageCache = ConcurrentHashMap<String, Pair<ArtistPage, Long>>()
    private val captionsCache = ConcurrentHashMap<String, List<VideoCaptionTrack>>()
    private val channelAvatarCache = ConcurrentHashMap<String, String>()
    private val channelNameAvatarCache = ConcurrentHashMap<String, String>()
    private val videoAvatarCache = ConcurrentHashMap<String, String>()
    private val attemptedAvatarLookups = ConcurrentHashMap.newKeySet<String>()
    private val inFlightWatchInfo = ConcurrentHashMap<String, Deferred<VideoWatchInfo>>()
    private val inFlightArtistPage = ConcurrentHashMap<String, Deferred<ArtistPage>>()
    private val avatarWarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val avatarWarmSemaphore = Semaphore(4)
    private val _channelAvatarVersion = MutableStateFlow(0)
    val channelAvatarVersion: StateFlow<Int> = _channelAvatarVersion.asStateFlow()
    private const val WATCH_INFO_TTL_MS = 10 * 60 * 1000L
    private const val MAX_WATCH_INFO_CACHE = 32
    private const val MAX_CHANNEL_AVATAR_CACHE = 128

    private fun <K, V> trimMapFraction(map: ConcurrentHashMap<K, V>, maxEntries: Int) {
        if (map.size < maxEntries) return
        val toDrop = (maxEntries / 4).coerceAtLeast(1)
        val keys = map.keys.take(toDrop)
        keys.forEach { map.remove(it) }
    }

    fun rememberChannelAvatar(channelId: String?, avatarUrl: String?) {
        val cid = channelId?.takeIf { it.isNotBlank() } ?: return
        val url = avatarUrl?.takeIf { it.isNotBlank() } ?: return
        trimMapFraction(channelAvatarCache, MAX_CHANNEL_AVATAR_CACHE)
        channelAvatarCache[cid] = url
    }

    fun rememberVideoAvatar(videoId: String?, avatarUrl: String?) {
        val vid = videoId?.takeIf { it.isNotBlank() } ?: return
        val url = avatarUrl?.takeIf { it.isNotBlank() } ?: return
        trimMapFraction(videoAvatarCache, MAX_CHANNEL_AVATAR_CACHE)
        videoAvatarCache[vid] = url
    }

    fun rememberChannelAvatarByName(channelName: String?, avatarUrl: String?) {
        val key = normalizeChannelName(channelName) ?: return
        val url = avatarUrl?.takeIf { it.isNotBlank() } ?: return
        trimMapFraction(channelNameAvatarCache, MAX_CHANNEL_AVATAR_CACHE)
        channelNameAvatarCache[key] = url
    }

    fun cachedChannelAvatar(channelId: String?, videoId: String? = null): String? =
        channelId?.takeIf { it.isNotBlank() }?.let(channelAvatarCache::get)
            ?: videoId?.takeIf { it.isNotBlank() }?.let(videoAvatarCache::get)

    fun cachedChannelAvatarByName(channelName: String?): String? =
        normalizeChannelName(channelName)?.let(channelNameAvatarCache::get)

    private fun normalizeChannelName(channelName: String?): String? =
        channelName?.substringBefore(" • ")?.trim()?.lowercase()?.takeIf { it.length >= 2 }

    fun clearWatchInfoCache() {
        watchInfoCache.clear()
        artistPageCache.clear()
        moodGenreShelfCache.clear()
        captionsCache.clear()
        attemptedAvatarLookups.clear()
    }

    fun trimMemory(aggressive: Boolean = false) {
        if (aggressive) {
            clearWatchInfoCache()
            showByToken.clear()
            webContinuationTokens.clear()
            channelAvatarCache.clear()
            channelNameAvatarCache.clear()
            videoAvatarCache.clear()
        } else {
            if (moodGenreShelfCache.size > MAX_WATCH_INFO_CACHE) moodGenreShelfCache.clear()
            if (captionsCache.size > MAX_WATCH_INFO_CACHE) captionsCache.clear()
            if (showByToken.size > MAX_CONTINUATION_TOKENS) showByToken.clear()
            if (attemptedAvatarLookups.size > 128) attemptedAvatarLookups.clear()
        }
    }

    fun cachedWatchInfo(videoId: String): VideoWatchInfo? {
        val entry = watchInfoCache[videoId] ?: return null
        if (com.music.bitchord.data.MonotonicClock.nowMs() - entry.second > WATCH_INFO_TTL_MS) {
            watchInfoCache.remove(videoId, entry)
            return null
        }
        return entry.first
    }

    private fun warmWatchAvatars(info: VideoWatchInfo) {
        rememberChannelAvatar(info.channelId, info.channelAvatarUrl)
        rememberChannelAvatarByName(info.channelName, info.channelAvatarUrl)
        val missingChannels = LinkedHashSet<String>()
        val missingVideos = LinkedHashSet<String>()
        info.relatedVideos.forEach { video ->
            rememberChannelAvatar(video.artistId, video.channelAvatarUrl)
            rememberChannelAvatarByName(video.artists.firstOrNull()?.name ?: video.artist, video.channelAvatarUrl)
            rememberVideoAvatar(video.videoId, video.channelAvatarUrl)
            val vid = video.videoId.takeIf { it.isNotBlank() }
            val cid = video.artistId?.takeIf { it.startsWith("UC") }
            val name = video.artists.firstOrNull()?.name ?: video.artist
            if (video.channelAvatarUrl.isNullOrBlank() &&
                cachedChannelAvatar(cid, vid) == null &&
                cachedChannelAvatarByName(name) == null
            ) {
                if (cid != null) {
                    missingChannels += cid
                } else if (vid != null) {
                    missingVideos += vid
                }
            }
        }
        warmMissingAvatars(missingChannels, missingVideos)
    }

    private fun warmShelfAvatars(shelves: List<HomeShelf>) {
        val missingChannels = LinkedHashSet<String>()
        val missingVideos = LinkedHashSet<String>()
        shelves.forEach { shelf ->
            shelf.items.forEach { item ->
                rememberChannelAvatar(item.channelId, item.channelAvatarUrl)
                rememberChannelAvatarByName(item.subtitle, item.channelAvatarUrl)
                rememberVideoAvatar(item.videoId, item.channelAvatarUrl)
                val vid = item.videoId?.takeIf { it.isNotBlank() }
                val cid = item.channelId?.takeIf { it.startsWith("UC") }
                if (item.isVideo && item.channelAvatarUrl.isNullOrBlank() && cachedChannelAvatar(cid, vid) == null) {
                    if (cid != null) {
                        missingChannels += cid
                    } else if (vid != null) {
                        missingVideos += vid
                    }
                }
            }
        }
        warmMissingAvatars(missingChannels, missingVideos)
    }

    private fun warmMissingAvatars(
        channelIds: Collection<String>,
        videoIds: Collection<String> = emptyList(),
    ) {
        val channelTargets = channelIds
            .asSequence()
            .filter { it.startsWith("UC") && cachedChannelAvatar(it) == null && attemptedAvatarLookups.add("c:$it") }
            .take(20)
            .toList()
        val videoTargets = videoIds
            .asSequence()
            .filter { it.length == 11 && cachedChannelAvatar(null, it) == null && attemptedAvatarLookups.add("v:$it") }
            .take(20)
            .toList()
        if (channelTargets.isEmpty() && videoTargets.isEmpty()) return
        avatarWarmScope.launch {
            if (attemptedAvatarLookups.size > 256) attemptedAvatarLookups.clear()
            var added = false
            coroutineScope {
                val cJobs = channelTargets.map { cid ->
                    async {
                        avatarWarmSemaphore.withPermit {
                            if (fetchAndCacheChannelAvatar(cid)) added = true
                            else attemptedAvatarLookups.remove("c:$cid")
                        }
                    }
                }
                val vJobs = videoTargets.map { vid ->
                    async {
                        avatarWarmSemaphore.withPermit {
                            if (fetchAndCacheVideoAvatar(vid)) added = true
                            else attemptedAvatarLookups.remove("v:$vid")
                        }
                    }
                }
                (cJobs + vJobs).awaitAll()
            }
            if (added) {
                _channelAvatarVersion.update { it + 1 }
            }
        }
    }

    /** Lazily warms a visible video card's channel avatar when initial feed/search omitted it. */
    suspend fun ensureChannelAvatar(channelId: String?, videoId: String?) {
        val cid = channelId?.takeIf { it.startsWith("UC") }
        val vid = videoId?.takeIf { it.length == 11 }
        if (cid == null && vid == null) return
        if (cachedChannelAvatar(cid, vid) != null) return
        val resolved = withContext(Dispatchers.IO) {
            avatarWarmSemaphore.withPermit {
                if (cachedChannelAvatar(cid, vid) != null) return@withPermit false
                val byChannel = if (cid != null && attemptedAvatarLookups.add("c:$cid")) {
                    fetchAndCacheChannelAvatar(cid).also { ok ->
                        if (!ok) attemptedAvatarLookups.remove("c:$cid")
                    }
                } else {
                    false
                }
                if (byChannel) return@withPermit true
                if (vid != null && attemptedAvatarLookups.add("v:$vid")) {
                    fetchAndCacheVideoAvatar(vid).also { ok ->
                        if (!ok) attemptedAvatarLookups.remove("v:$vid")
                    }
                } else {
                    false
                }
            }
        }
        if (resolved) {
            _channelAvatarVersion.update { it + 1 }
        }
    }

    private suspend fun fetchAndCacheChannelAvatar(channelId: String): Boolean {
        val page = runCatching {
            InnertubeParser.parseWebChannelPage(Innertube.webBrowse(channelId), channelId)
        }.getOrNull() ?: return false
        val avatar = page.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return false
        rememberChannelAvatar(channelId, avatar)
        rememberChannelAvatarByName(page.name, avatar)
        return true
    }

    private suspend fun fetchAndCacheVideoAvatar(videoId: String): Boolean {
        val info = runCatching {
            InnertubeParser.parseWebWatchInfo(Innertube.webNext(videoId, anonymous = true))
        }.getOrNull() ?: return false
        val avatar = info.channelAvatarUrl?.takeIf { it.isNotBlank() } ?: return false
        rememberChannelAvatar(info.channelId, avatar)
        rememberChannelAvatarByName(info.channelName, avatar)
        rememberVideoAvatar(videoId, avatar)
        return true
    }

    /**
     * The core personalised feed. It stays deliberately independent from the
     * optional shelves below: callers can paint this response immediately,
     * rather than making the Play page wait for every supplementary endpoint.
     *
     * FEmusic_home's own continuation token comes back, for [moreHome] —
     * signed in, it keeps paging into mood mixes and more personalised
     * shelves the same way the official app does as you scroll; signed out
     * it's empty and there's nothing more to fetch.
     */
    suspend fun home(): Result<HomeFeed> = call("home") {
        val home = Innertube.browse("FEmusic_home")
        HomeFeed(InnertubeParser.parseHome(home), InnertubeParser.continuationToken(home))
    }

    private val YOUTUBE_EXPLORE_DESTINATIONS = listOf(
        Triple("Trending Gaming", "UCOpNcN46UbXVtpKMrmU4Abg", "Egh0cmVuZGluZw%3D%3D"),
        Triple("Sports", "UCEgdi0XIXXZ-qJOFPf4JSKw", null),
        Triple("Live", "UC4R8DWoMoI7CAwX8_LjQHig", null),
        Triple("Learning", "UCtFRv9O2AHqOZjjynzrv-xg", null),
    )

    /**
     * Regular YouTube video Home feed via the plain `WEB` client (`FEwhat_to_watch`
     * with continuation token when available, supplemented with public YouTube Explore
     * video destinations when anonymous or sparse so Home always shows videos).
     */
    /** Fetches watch metadata, channel info, comments token, and related videos (`next` `WEB`). */
    suspend fun youtubeWatchInfo(
        videoId: String,
        forceRefresh: Boolean = false,
    ): Result<VideoWatchInfo> {
        if (!forceRefresh) {
            cachedWatchInfo(videoId)?.let { cached ->
                warmWatchAvatars(cached)
                cached.likeStatus?.let { LikeState.rememberStated(videoId, it) }
                return Result.success(cached)
            }
        }
        return call("youtube:watch:$videoId") {
            if (forceRefresh) {
                watchInfoCache.remove(videoId)
            }
            inFlightWatchInfo[videoId]?.let { existing ->
                return@call existing.await()
            }
            coroutineScope {
                val deferred = async {
                    InnertubeParser.parseWebWatchInfo(Innertube.webNext(videoId, anonymous = false)).also { info ->
                        info.likeStatus?.let { LikeState.rememberStated(videoId, it) }
                        warmWatchAvatars(info)
                        if (watchInfoCache.size >= MAX_WATCH_INFO_CACHE) {
                            watchInfoCache.entries.minByOrNull { it.value.second }?.key?.let { watchInfoCache.remove(it) }
                        }
                        watchInfoCache[videoId] = info to com.music.bitchord.data.MonotonicClock.nowMs()
                    }
                }
                val active = inFlightWatchInfo.putIfAbsent(videoId, deferred) ?: deferred
                if (active !== deferred) deferred.cancel()
                try {
                    active.await()
                } finally {
                    inFlightWatchInfo.remove(videoId, active)
                }
            }
        }
    }

    /** Fetches paginated YouTube comments, falling back to `webNext(videoId)` when initial token is missing/empty. */
    suspend fun youtubeVideoComments(
        token: String?,
        videoId: String? = null,
    ): Result<VideoCommentsResult> = call("youtube:comments") {
        val cleaned = token?.takeIf { it.isNotBlank() }
        if (cleaned != null) {
            val first = InnertubeParser.parseWebComments(Innertube.webNextContinuation(cleaned))
            if (first.comments.isNotEmpty() || first.continuation != null || videoId.isNullOrBlank()) {
                return@call first
            }
        }
        val vid = videoId?.takeIf { it.isNotBlank() } ?: return@call VideoCommentsResult(emptyList(), null)
        val watchToken = InnertubeParser.parseWebWatchInfo(
            Innertube.webNext(vid, anonymous = false),
        ).commentsContinuation?.takeIf { it.isNotBlank() }
            ?: return@call VideoCommentsResult(emptyList(), null)
        InnertubeParser.parseWebComments(Innertube.webNextContinuation(watchToken))
    }

    /** True when a signed-in YouTube session is available for liking, posting, and replying to comments. */
    val isSignedIn: Boolean get() = Innertube.cookie != null

    /** Likes, unlikes, dislikes, or undislikes a YouTube comment using its server-issued action token. */
    suspend fun youtubeCommentAction(actionToken: String): Result<Unit> =
        call("youtube:comment:action") {
            val resp = Innertube.webCommentAction(actionToken)
            val failedStatus = (resp["actionResults"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.get("status") as? JsonPrimitive }
                ?.mapNotNull { it.contentOrNull }
                ?.firstOrNull { it.startsWith("STATUS_FAIL") || it == "STATUS_ERROR" }
            if (failedStatus != null) {
                error("YouTube rejected the action ($failedStatus)")
            }
            Unit
        }.onFailure { err ->
            TrackLog.w(TAG, "comment action failed: ${err.message}")
        }

    /** Posts a new top-level comment on a YouTube video or Short. */
    suspend fun youtubeCreateComment(createCommentParams: String, text: String): Result<VideoComment?> =
        call("youtube:comment:create") {
            val resp = Innertube.webCreateComment(createCommentParams, text)
            InnertubeParser.parseCreatedComment(resp)
        }.onFailure { err ->
            TrackLog.w(TAG, "create comment failed: ${err.message}")
        }

    /** Posts a reply to an existing YouTube comment. */
    suspend fun youtubeCreateCommentReply(createReplyParams: String, text: String): Result<VideoComment?> =
        call("youtube:comment:reply") {
            val resp = Innertube.webCreateCommentReply(createReplyParams, text)
            InnertubeParser.parseCreatedComment(resp)
        }.onFailure { err ->
            TrackLog.w(TAG, "create reply failed: ${err.message}")
        }

    /** Updates an existing YouTube comment authored by the signed-in account. */
    suspend fun youtubeUpdateComment(updateCommentParams: String, text: String): Result<VideoComment?> =
        call("youtube:comment:update") {
            val resp = Innertube.webUpdateComment(updateCommentParams, text)
            InnertubeParser.parseCreatedComment(resp)
        }.onFailure { err ->
            TrackLog.w(TAG, "update comment failed: ${err.message}")
        }

    suspend fun youtubeHome(): Result<List<HomeShelf>> =
        youtubeVideoHomeFeed().map { it.shelves }

    /** Paginable YouTube Home video feed (`FEwhat_to_watch` + public destination fallbacks). */
    suspend fun youtubeVideoHomeFeed(): Result<HomeFeed> = call("youtube:home") {
        coroutineScope {
            val whatToWatchResponse = runCatching {
                Innertube.webBrowse("FEwhat_to_watch")
            }.getOrNull()
            val primaryShelves = whatToWatchResponse
                ?.let {
                    InnertubeParser.parseWebHome(
                        it,
                        defaultTitle = "Recommended",
                        excludeNewsShelves = true,
                    )
                }
                .orEmpty()
            val continuation = whatToWatchResponse?.let { InnertubeParser.continuationToken(it) }

            if (primaryShelves.isNotEmpty() && primaryShelves.sumOf { it.items.size } >= 6) {
                warmShelfAvatars(primaryShelves)
                return@coroutineScope HomeFeed(primaryShelves, continuation)
            }

            val destinationShelves = YOUTUBE_EXPLORE_DESTINATIONS.map { (title, browseId, params) ->
                async {
                    runCatching {
                        InnertubeParser.parseWebHome(
                            Innertube.webBrowse(browseId, params),
                            defaultTitle = title,
                        )
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()

            val combined = (primaryShelves + destinationShelves).filter { it.items.isNotEmpty() }
            warmShelfAvatars(combined)
            HomeFeed(combined, continuation)
        }
    }

    /** Loads the next page of YouTube `WEB` Home videos. */
    suspend fun youtubeMoreHome(token: String): Result<HomeFeed> = call("youtube:home:more") {
        val response = Innertube.webBrowseContinuation(token)
        val shelves = InnertubeParser.parseWebHome(
            response,
            defaultTitle = "Recommended",
            excludeNewsShelves = true,
        )
        warmShelfAvatars(shelves)
        HomeFeed(
            shelves = shelves,
            continuation = InnertubeParser.continuationToken(response),
        )
    }

    /** Subscriptions video feed from `FEsubscriptions` (signed-in `WEB` client). */
    suspend fun youtubeSubscriptions(continuation: String? = null): Result<HomeFeed> = call("youtube:subscriptions") {
        if (Innertube.cookie == null) return@call HomeFeed(emptyList(), null)
        val response = if (continuation.isNullOrBlank()) {
            Innertube.webBrowse("FEsubscriptions")
        } else {
            Innertube.webBrowseContinuation(continuation)
        }
        val shelves = InnertubeParser.parseWebHome(response, defaultTitle = "Subscriptions")
        warmShelfAvatars(shelves)
        HomeFeed(
            shelves = shelves,
            continuation = InnertubeParser.continuationToken(response),
        )
    }

    /** Subscribed YouTube channels from `FEchannels` for the Subscriptions channel bar. */
    suspend fun youtubeSubscribedChannels(): Result<List<SubscribedChannel>> = call("youtube:channels") {
        if (Innertube.cookie == null) return@call emptyList()
        InnertubeParser.parseWebSubscribedChannels(Innertube.webBrowse("FEchannels"))
    }

    private suspend fun webPlaylistPage(
        browseId: String,
        continuation: String? = null,
        seedLikes: Boolean = false,
    ): SongPage {
        if (Innertube.cookie == null) return SongPage(emptyList(), null)
        val response = if (continuation.isNullOrBlank()) {
            Innertube.webBrowse(browseId)
        } else {
            Innertube.webBrowseContinuation(continuation)
        }
        val songs = InnertubeParser.parseWebPlaylistSongs(response)
        if (seedLikes && songs.isNotEmpty()) {
            LikeState.seedLiked(songs.mapTo(HashSet()) { it.videoId })
        }
        val token = InnertubeParser.continuationToken(response)?.also { rememberWebContinuation(it) }
        val totalCount = if (continuation.isNullOrBlank()) {
            InnertubeParser.parseWebPlaylistTotalCount(response)
        } else {
            null
        }
        return SongPage(songs = songs, continuation = token, totalCount = totalCount)
    }

    /** Signed-in user's liked YouTube videos playlist (`VLLL` / `LL`) via `WEB`. */
    suspend fun youtubeLikedVideos(continuation: String? = null): Result<SongPage> = call("youtube:liked") {
        webPlaylistPage("VLLL", continuation, seedLikes = true)
    }

    /** Signed-in user's YouTube Watch Later playlist (`VLWL` / `WL`) via `WEB`. */
    suspend fun youtubeWatchLater(continuation: String? = null): Result<SongPage> = call("youtube:watchLater") {
        webPlaylistPage("VLWL", continuation, seedLikes = false)
    }

    /** Saves [videoId] to the signed-in user's YouTube Watch Later (`WL`) playlist via `WEB`. */
    suspend fun addToWatchLater(videoId: String): Result<String?> =
        call("youtube:watchLater:add:$videoId") {
            Innertube.addToPlaylist("WL", listOf(videoId), webClient = true)[videoId]
        }

    /** Removes [videoId] from the signed-in user's YouTube Watch Later (`WL`) playlist via `WEB`. */
    suspend fun removeFromWatchLater(videoId: String, setVideoId: String): Result<Unit> =
        call("youtube:watchLater:remove:$videoId") {
            Innertube.removeFromPlaylist("WL", listOf(setVideoId to videoId), webClient = true)
        }

    suspend fun youtubeCaptions(videoId: String): Result<List<VideoCaptionTrack>> {
        captionsCache[videoId]?.let { return Result.success(it) }
        return call("youtube:captions:$videoId") {
            Innertube.youtubeCaptionTracks(videoId).also { tracks ->
                trimMapFraction(captionsCache, MAX_WATCH_INFO_CACHE)
                captionsCache[videoId] = tracks
            }
        }
    }

    suspend fun youtubeCaptionCues(baseUrl: String): Result<List<VideoCaptionCue>> =
        call("youtube:captionCues") { Innertube.fetchCaptionCues(baseUrl) }

    /**
     * Fetches ad-free YouTube Shorts from `reel/reel_watch_sequence`, enriched concurrently
     * with title/channel/like metadata from `reel/reel_item_watch`.
     */
    suspend fun youtubeShorts(
        continuation: String? = null,
        onEntriesReady: ((List<String>) -> Unit)? = null,
    ): Result<ShortsFeed> = call("youtube:shorts") {
        coroutineScope {
            val sequenceJson = Innertube.webReelSequence(continuation = continuation)
            val (entries, nextToken) = InnertubeParser.parseReelSequence(sequenceJson)
            if (continuation == null && entries.isNotEmpty()) {
                onEntriesReady?.invoke(entries.take(1).map { it.videoId })
            }
            val items = entries.take(6).map { entry ->
                async {
                    val overlayJson = runCatching {
                        kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                            Innertube.webReelItemWatch(entry.videoId, entry.playerParams)
                        }
                    }.getOrNull()
                    if (overlayJson != null) {
                        InnertubeParser.parseReelItemWatch(entry, overlayJson)
                    } else {
                        ShortVideo(
                            videoId = entry.videoId,
                            title = "YouTube Short",
                            channelName = "YouTube",
                            thumbnailUrl = entry.posterUrl
                                ?: "https://i.ytimg.com/vi/${entry.videoId}/frame0.jpg",
                            playerParams = entry.playerParams,
                        )
                    }
                }
            }.awaitAll()
            items.forEach { LikeState.rememberStated(it.videoId, it.likeStatus) }
            ShortsFeed(items = items, continuation = nextToken)
        }
    }

    /** Fetches full metadata & description for a single Short when its initial overlay missed it. */
    suspend fun youtubeShortDetails(short: ShortVideo): Result<ShortVideo> = call("youtube:shortDetails") {
        val overlayJson = Innertube.webReelItemWatch(short.videoId, short.playerParams)
        InnertubeParser.parseReelItemWatch(
            InnertubeParser.ReelSequenceEntry(
                videoId = short.videoId,
                playerParams = short.playerParams,
                posterUrl = short.thumbnailUrl,
            ),
            overlayJson,
        ).also { LikeState.rememberStated(it.videoId, it.likeStatus) }
    }

    /** Recently played is rendered independently, at the top of the Play page. */
    suspend fun homeRecentlyPlayed(): Result<HomeShelf?> = call("home:recent") { recentlyPlayed() }

    /** Extra Play shelves are independently fetchable so each can appear as soon as it arrives. */
    suspend fun homeSupplement(browseId: String): Result<List<HomeShelf>> = call("home:$browseId") {
        shelvesOf(browseId)
    }

    val HOME_SUPPLEMENT_BROWSE_IDS = listOf(
        "FEmusic_new_releases",
        "FEmusic_explore",
    )

    /**
     * More Home shelves past [home]'s first page, following FEmusic_home's
     * own continuation — the lever the official app pulls as you scroll
     * rather than a fixed one-shot page. "Recently played" and
     * FEmusic_new_releases are one-shot and don't participate.
     */
    suspend fun moreHome(token: String): Result<HomeFeed> = call("home:more") {
        val response = Innertube.browseContinuation(token)
        HomeFeed(
            shelves = InnertubeParser.parseHomeContinuation(response),
            continuation = InnertubeParser.continuationToken(response),
        )
    }

    /**
     * The lead shelf: the account's listening history, newest first.
     *
     * YouTube's home already carries a "Listen again", but it ranks by how
     * *often* something has been played rather than how recently — so it keeps
     * leading with last month's favourites for days after a change of mood,
     * which reads as the feed being broken. The history feed reflects a play
     * the moment it's registered, so it's what the top of the page is built
     * from. YouTube's own shelf stays below, where its ranking is a feature.
     *
     * Signed-in only; there is no history to read as a guest.
     */
    private suspend fun recentlyPlayed(): HomeShelf? {
        val ytSongs = if (Innertube.cookie != null) {
            runCatching { fetchHistory() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val allSongs = ytSongs.distinctBy { it.videoId }.take(RECENT_LIMIT)
        if (allSongs.isEmpty()) return null
        return HomeShelf(
            title = RECENT_TITLE,
            items = allSongs.map {
                ShelfItem(
                    title = it.title,
                    subtitle = it.artist,
                    thumbnailUrl = it.thumbnailUrl,
                    videoId = it.videoId,
                    browseId = null,
                )
            },
        )
    }

    /**
     * The raw fetch behind both [recentlyPlayed] and [history]: the account's
     * listening history, newest first, one row per play collapsed to one row
     * per track.
     *
     * A track played three times today is three rows in the feed — what that
     * dedupe costs is the times, which is fine for "what you have been
     * listening to" but would matter for a log. YouTube's own page groups them
     * under Today and Yesterday headings that the shelf parser doesn't carry
     * through either.
     */
    private suspend fun fetchHistory(): List<Song> = historyLock.withLock {
        val cookie = Innertube.cookie
        if (cookie == null) return@withLock LocalWatchHistory.entries()
        // Recents and Top Picks both want the history the moment Home opens;
        // whichever asks second waits for the first and shares its answer
        // instead of sending the same request again.
        val remote = historyMemo?.takeIf { it.cookie == cookie && System.currentTimeMillis() - it.at < HISTORY_SHARE_MS }
            ?.songs
            ?: runCatching {
                InnertubeParser.parseWebHistory(Innertube.webBrowse(WEB_HISTORY))
            }.getOrDefault(emptyList()).also {
                historyMemo = HistoryMemo(cookie, System.currentTimeMillis(), it)
            }
        LocalWatchHistory.mergeWithRemote(remote)
    }

    private val historyLock = Mutex()

    /** Two requests for the history this close together are the same request. */
    private const val HISTORY_SHARE_MS = 5_000L

    /**
     * The account's listening history, in the order YouTube Music keeps it.
     *
     * The same feed [recentlyPlayed] reads, without the truncation: that one is
     * a shelf on the home page and stops at [RECENT_LIMIT] so it stays a shelf,
     * whereas this is the page you open when twenty is not enough.
     */
    suspend fun history(): Result<List<Song>> = call("history") { fetchHistory() }

    /** Account listening history for the Recents feed. */
    suspend fun recents(): Result<List<Song>> = call("recents") {
        if (Innertube.cookie != null) {
            val history = runCatching { fetchHistory() }.getOrDefault(emptyList())
            if (history.isNotEmpty()) return@call history
        }
        emptyList()
    }

    /** Removes a track from the account's listening history via its feedback token. */
    suspend fun removeFromHistory(token: String): Result<Unit> = call("removeFromHistory") {
        if (token.startsWith("local:")) {
            LocalWatchHistory.removeByVideoId(token.removePrefix("local:"))
            return@call
        }
        Innertube.sendFeedback(token)
    }

    /** Invalidates the in-memory history cache so the next load fetches fresh data. */
    fun invalidateHistoryCache() {
        historyMemo = null
    }

    /**
     * Recommended discovery tracks for Quick Picks, strictly excluding listening history and recents.
     */
    suspend fun quickPicks(excludeSongIds: Set<String> = emptySet()): Result<List<Song>> = call("quickPicks") {
        val homeRaw = runCatching { Innertube.browse("FEmusic_home") }.getOrNull()
        val shelves = if (homeRaw != null) InnertubeParser.parseHome(homeRaw) else emptyList()

        // 1. Direct "Quick picks" or "Mix" or "Recommendations" shelf
        val qpShelf = shelves.firstOrNull {
            it.title.contains("quick", ignoreCase = true) ||
                it.title.contains("pick", ignoreCase = true) ||
                it.title.contains("mix", ignoreCase = true) ||
                it.title.contains("recommend", ignoreCase = true)
        }
        val qpSongs = qpShelf?.items?.mapNotNull { item ->
            item.videoId?.takeUnless { it in excludeSongIds }?.let { vid ->
                Song(
                    videoId = vid,
                    title = item.title,
                    artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                    thumbnailUrl = item.thumbnailUrl,
                )
            }
        }.orEmpty()
        if (qpSongs.isNotEmpty()) return@call qpSongs

        // 2. All shelves on Home (excluding shelves mentioning recent/history, and skipping top shelf if multiple exist)
        val candidateShelves = if (shelves.size > 1) {
            shelves.drop(1).filterNot {
                it.title.contains("recent", ignoreCase = true) ||
                    it.title.contains("history", ignoreCase = true) ||
                    it.title.contains("listen again", ignoreCase = true)
            }
        } else shelves

        val homeShelfSongs = candidateShelves.flatMap { shelf ->
            shelf.items.mapNotNull { item ->
                item.videoId?.takeUnless { it in excludeSongIds }?.let { vid ->
                    Song(
                        videoId = vid,
                        title = item.title,
                        artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                        thumbnailUrl = item.thumbnailUrl,
                    )
                }
            }
        }.distinctBy { it.videoId }

        if (homeShelfSongs.isNotEmpty()) return@call homeShelfSongs

        // 3. Any shelf items on Home that have videoId
        val allHomeTrackSongs = shelves.flatMap { shelf ->
            shelf.items.mapNotNull { item ->
                item.videoId?.let { vid ->
                    Song(
                        videoId = vid,
                        title = item.title,
                        artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                        thumbnailUrl = item.thumbnailUrl,
                    )
                }
            }
        }.distinctBy { it.videoId }

        val uniqueAllHome = allHomeTrackSongs.filterNot { it.videoId in excludeSongIds }
        if (uniqueAllHome.isNotEmpty()) return@call uniqueAllHome

        // 4. Explore / New releases
        val explore = runCatching { shelvesOf("FEmusic_new_releases") }.getOrDefault(emptyList())
        val exploreSongs = explore.flatMap { shelf ->
            shelf.items.mapNotNull { item ->
                item.videoId?.takeUnless { it in excludeSongIds }?.let { vid ->
                    Song(
                        videoId = vid,
                        title = item.title,
                        artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                        thumbnailUrl = item.thumbnailUrl,
                    )
                }
            }
        }.distinctBy { it.videoId }

        if (exploreSongs.isNotEmpty()) return@call exploreSongs

        // 5. Fallback if everything was filtered out
        allHomeTrackSongs.ifEmpty { exploreSongs }
    }

    private const val HISTORY = "FEmusic_history"
    private const val WEB_HISTORY = "FEhistory"
    const val RECENT_TITLE = "Recents"

    /** Enough to scroll through, short of turning the shelf into the history page. */
    private const val RECENT_LIMIT = 20

    private suspend fun shelvesOf(browseId: String): List<HomeShelf> =
        InnertubeParser.parseHome(Innertube.browse(browseId))

    /** The server-defined mood and genre categories used by Explore. */
    suspend fun moodAndGenres(): Result<List<MoodGenreSection>> = call("moods-and-genres") {
        InnertubeParser.parseMoodAndGenres(Innertube.browse("FEmusic_moods_and_genres"))
    }

    /**
     * The playlist shelves behind one mood/genre category. This result also
     * supplies its tile artwork, so caching it avoids a second request when a
     * user taps a category whose cover has already appeared.
     */
    suspend fun moodGenreShelves(browseId: String, params: String?): Result<List<HomeShelf>> {
        val key = "$browseId:${params.orEmpty()}"
        moodGenreShelfCache[key]?.let { return Result.success(it) }
        return call("mood-genre:$browseId") {
            InnertubeParser.parseHome(Innertube.browse(browseId, params))
        }.also { result ->
            result.getOrNull()?.let {
                trimMapFraction(moodGenreShelfCache, MAX_WATCH_INFO_CACHE)
                moodGenreShelfCache.putIfAbsent(key, it)
            }
        }
    }

    /** A category card borrows the first real cover from the playlists it opens. */
    suspend fun moodGenreArtwork(browseId: String, params: String?): Result<String?> =
        moodGenreShelves(browseId, params).map { shelves ->
            shelves.asSequence().flatMap { it.items.asSequence() }
                .mapNotNull(ShelfItem::thumbnailUrl)
                .firstOrNull()
        }

    /** One page of a search response, with the token for its next page if present. */
    data class SearchPage(
        val rows: List<SearchResult>,
        val continuation: String?,
    )

    /**
     * Fetches only the first search page. Publishing it immediately keeps the
     * search responsive; the UI asks [searchContinuation] for later pages as
     * the listener reaches the end of the list.
     */
    private fun warmSearchAvatars(rows: List<SearchResult>) {
        val missingChannels = LinkedHashSet<String>()
        val missingVideos = LinkedHashSet<String>()
        rows.forEach { row ->
            when (row) {
                is SearchResult.Track -> {
                    rememberChannelAvatar(row.song.artistId, row.song.channelAvatarUrl)
                    rememberVideoAvatar(row.song.videoId, row.song.channelAvatarUrl)
                    val cid = row.song.artistId?.takeIf { it.startsWith("UC") }
                    val vid = row.song.videoId
                    if (row.song.isVideo && row.song.channelAvatarUrl.isNullOrBlank() && cachedChannelAvatar(cid, vid) == null) {
                        if (cid != null) {
                            missingChannels += cid
                        } else if (vid.length == 11) {
                            missingVideos += vid
                        }
                    }
                }
                is SearchResult.Short -> Unit
                is SearchResult.TopTrack -> rememberChannelAvatar(row.song.artistId, row.song.channelAvatarUrl)
                is SearchResult.Browse -> if (row.item.type == BrowseType.ARTIST) {
                    rememberChannelAvatar(row.item.browseId, row.item.thumbnailUrl)
                }
            }
        }
        warmMissingAvatars(missingChannels, missingVideos)
    }

    suspend fun searchPage(query: String, filter: SearchFilter, anonymous: Boolean = true): Result<SearchPage> =
        call("search:${filter.name}") {
            val page = if (filter.isWebYouTube) {
                InnertubeParser.parseWebVideoSearchPage(
                    Innertube.webSearch(query, filter.params, anonymous),
                )
            } else {
                InnertubeParser.parseSearchPage(
                    Innertube.search(query, filter.params, anonymous),
                    includeVideos = filter == SearchFilter.VIDEOS,
                )
            }
            val deduped = page.rows.distinctBy { it.identityKey() }
            warmSearchAvatars(deduped)
            SearchPage(deduped, page.continuation)
        }

    /** Fetches the next page of a search only when the result list needs it. */
    suspend fun searchContinuation(token: String, filter: SearchFilter): Result<SearchPage> = call("search:continuation") {
        val page = if (filter.isWebYouTube) {
            InnertubeParser.parseWebVideoSearchPage(Innertube.webSearchContinuation(token))
        } else {
            InnertubeParser.parseSearchPage(
                Innertube.searchContinuation(token),
                includeVideos = filter == SearchFilter.VIDEOS,
            )
        }
        val deduped = page.rows.distinctBy { it.identityKey() }
        warmSearchAvatars(deduped)
        SearchPage(deduped, page.continuation)
    }

    /**
     * Compatibility helper for callers that need candidates but not a scrolling
     * result screen. Those callers need the first, most relevant page only.
     */
    suspend fun search(query: String, filter: SearchFilter): Result<List<SearchResult>> =
        searchPage(query, filter).map { it.rows }

    private fun SearchResult.identityKey(): String = when (this) {
        is SearchResult.TopTrack -> "v:${song.videoId}"
        is SearchResult.Track -> "v:${song.videoId}"
        is SearchResult.Short -> "s:${short.videoId}"
        is SearchResult.Browse -> "b:${item.browseId}"
    }

    /**
     * What YouTube suggests completing [input] to, for the search field's
     * typeahead.
     */
    suspend fun searchSuggestions(input: String): Result<List<String>> =
        call("suggest") {
            Innertube.youtubeSearchSuggestions(input)
        }

    /**
     * Live YouTube videos, channels and playlists for the typeahead dropdown
     * beneath query completions, queried anonymously so intermediate keystrokes
     * are not written to the account's search history.
     */
    suspend fun searchTypeahead(input: String): Result<SearchPage> =
        call("typeahead:$input") {
            val page = InnertubeParser.parseWebVideoSearchPage(
                Innertube.webSearch(input, params = null, anonymous = true),
            )
            val rows = page.rows.distinctBy { it.identityKey() }.take(8)
            warmSearchAvatars(rows)
            SearchPage(rows, continuation = null)
        }

    /** Signed-in profile for the settings header. Null when signed out. */
    suspend fun account(): Result<Account> = call("account") {
        val viaWeb = runCatching {
            InnertubeParser.parseAccount(Innertube.webAccountMenu())
        }.getOrNull()
        viaWeb
            ?: runCatching { InnertubeParser.parseAccount(Innertube.accountMenu()) }.getOrNull()
            ?: error("No account details")
    }

    /**
     * The channels this login can act as — its own, plus any brand channels.
     *
     * Two endpoints are asked in turn because either can come back with an
     * envelope holding no `accountItem` at all, and the two do not fail
     * together: `accounts_list` is the first-party route and the switcher is
     * what youtube.com's own avatar menu uses. An empty list from the first is
     * not an answer, it is a shape this parser didn't recognise, so it is
     * treated the same as a failure and the other route is tried.
     */
    suspend fun accountChannels(): Result<List<AccountChannel>> = call("channels") {
        val viaInnertube = runCatching {
            InnertubeParser.parseAccountChannels(Innertube.accountsList())
        }.onFailure { Log.w(TAG, "accounts_list unavailable: ${it.message}") }
            .getOrNull()
            .orEmpty()
        if (viaInnertube.isNotEmpty()) return@call viaInnertube
        InnertubeParser.parseAccountChannels(Innertube.accountSwitcher())
    }

    /**
     * The whole library in one shot — requires a signed-in session.
     *
     * YouTube Music has no single "my library" feed: Liked Music is the `LM`
     * auto-playlist, the songs added to the library are a separate feed, and
     * every saved collection has its own browse id. They're fetched in
     * parallel and a feed that fails or is simply empty (a fresh account has
     * no saved albums) is dropped rather than failing the whole page.
     */
    suspend fun library(): Result<LibraryPage> = call("library") {
        coroutineScope {
            // Liked Music is read one page at a time. The first page is what
            // the Library tab needs to fill and is published straight away;
            // the rest of the collection is synced into LikeState in the
            // background, so a liked track past the first page still reads as
            // liked without holding this page open behind the whole list —
            // see [syncLikedMusic] and MainViewModel's fetchLibrary.
            val liked = async { browseSongs(LIKED_MUSIC).getOrNull() }
            val added = async { runCatching { songsPaged(LIBRARY_SONGS) }.getOrDefault(emptyList()) }
            val shelves = LIBRARY_FEEDS
                .map { (title, browseId) ->
                    async {
                        HomeShelf(title, runCatching { libraryItemsPaged(browseId) }.getOrDefault(emptyList()))
                    }
                }
                .awaitAll()
                .filter { it.items.isNotEmpty() }

            val likedPage = liked.await()
            val likedSongs = likedPage?.songs.orEmpty()
            val likedIds = likedSongs.mapTo(HashSet()) { it.videoId }
            LikeState.seedLiked(likedIds)
            LibraryPage(
                likedSongs = likedSongs,
                // Thumbs-up'd tracks are also in the library feed; only what
                // the "Liked Music" list doesn't already cover is worth a
                // second section.
                librarySongs = added.await().filterNot { it.videoId in likedIds },
                shelves = shelves,
                likedContinuation = likedPage?.continuation,
            )
        }
    }

    /**
     * Finishes syncing the liked collection into [LikeState], following
     * [firstToken] page by page until the feed runs dry.
     *
     * Unlike [songsPaged]'s [MAX_PAGES], this is deliberately unbounded: it
     * seeds only video ids (not the full [Song]s), so syncing a long Liked
     * Music library stays cheap, and stopping at a page cap would leave every
     * liked track past that page reading as "not liked" — the very symptom
     * #219 reported.
     *
     * [loadNext] is injectable so the pagination loop is unit-testable; the
     * default reads through [moreSongs] and stops on a failed page rather
     * than surfacing an error for a background sync. Cancellation is
     * cooperative and the caller (a ViewModel scope in the app) decides when
     * this outlives its usefulness.
     *
     * Guards only against a token repeating — a page pointing back at one
     * already read, which would otherwise spin forever — rather than a page
     * count, since a genuinely large library is exactly what this exists to
     * keep reading.
     */
    suspend fun syncLikedMusic(
        firstToken: String?,
        loadNext: suspend (String) -> SongPage? = { moreSongs(it).getOrNull() },
    ) {
        if (firstToken == null) return
        val seen = HashSet<String>()
        var next: String? = firstToken
        while (next != null && seen.add(next)) {
            val page = loadNext(next) ?: return
            LikeState.seedLiked(page.songs.mapTo(HashSet()) { it.videoId })
            next = page.continuation
        }
    }

    /**
     * What YouTube Music would play on after [videoId]. Feeds AutoPlay; the
     * seed track itself comes back first, so callers filter what they have.
     * [preferVideo] takes each song YouTube pairs with its music video as the
     * video — a station played on from a video stays videos.
     */
    suspend fun radio(videoId: String, preferVideo: Boolean = false): Result<List<Song>> =
        call("radio:$videoId:$preferVideo") {
            if (preferVideo) {
                val related = runCatching {
                    InnertubeParser.parseWebNextRelated(Innertube.webNext(videoId, anonymous = false))
                }.getOrDefault(emptyList())
                related.ifEmpty {
                    runCatching {
                        InnertubeParser.parseWatchQueue(Innertube.next(videoId), preferVideo = true)
                    }.getOrDefault(emptyList())
                }
            } else {
                val musicQueue = runCatching {
                    InnertubeParser.parseWatchQueue(Innertube.next(videoId), preferVideo = false)
                }.getOrDefault(emptyList())
                musicQueue.ifEmpty {
                    runCatching {
                        InnertubeParser.parseWebNextRelated(Innertube.webNext(videoId, anonymous = false))
                    }.getOrDefault(emptyList())
                }
            }
        }

    /**
     * The page of the artist called exactly [name], or null when there is none.
     *
     * YouTube does not link every credited artist. On a real two-artist track
     * the byline and even the album header linked only the first name, so
     * there is no channel behind the second name anywhere in the response. A
     * name is all that is left, and the first search hit for one is not it: ask
     * for `2115` and the results are White 2115, Bedoes 2115, Blacha 2115 and
     * Kuqe 2115, four different people.
     *
     * So a hit is accepted only when its own title is the name asked for. That
     * one rule is the whole of the safety here: `Monday Waxie` finds its page,
     * and `2115` finds nothing and opens nothing rather than somebody else.
     * Asking for `Mate` can land on either of two artists of that name, which
     * is the honest answer to an ambiguous question rather than a wrong one.
     */
    suspend fun findArtistPageId(name: String): Result<String?> = call("artistByName:$name") {
        if (normalizedArtistName(name).isEmpty()) return@call null
        val filter = SearchFilter.ARTISTS
        InnertubeParser.parseSearchPage(Innertube.search(name, filter.params)).rows
            .filterIsInstance<SearchResult.Browse>()
            .map { it.item }
            .firstOrNull { it.type == BrowseType.ARTIST && isExactArtistMatch(it.title, name) }
            ?.browseId
    }

    /**
     * The artist and album pages a track links out to.
     *
     * Search rows carry them, but home cards and anything already sitting in a
     * queue often don't — and the credits in the player have to lead somewhere
     * either way. A track's own watch queue entry always names both.
     */
    suspend fun trackLinks(videoId: String): Result<Song> = call("links:$videoId") {
        InnertubeParser.parseWatchQueue(Innertube.next(videoId))
            .firstOrNull { it.videoId == videoId }
            ?: error("no watch entry for $videoId")
    }

    /**
     * Resolves any YouTube or YouTube Music video link into a playable [Song].
     * Regular YouTube links (`youtube.com`, `youtu.be`, `/shorts/`, `/live/`) query
     * YouTube's `WEB` `next` endpoint first so non-music videos never fail with
     * "Couldn't open that link", falling back to [trackLinks] and vice-versa.
     */
    suspend fun resolvePlayableLink(videoId: String, preferVideo: Boolean = false): Result<Song> =
        call("resolveLink:$videoId:$preferVideo") {
            if (!preferVideo) {
                runCatching { trackLinks(videoId).getOrThrow() }.getOrNull()?.let { return@call it }
            }
            val watchInfo = runCatching { youtubeWatchInfo(videoId).getOrThrow() }.getOrNull()
            if (watchInfo != null && (watchInfo.title != null || watchInfo.channelName != null || watchInfo.relatedVideos.isNotEmpty())) {
                return@call Song(
                    videoId = videoId,
                    title = watchInfo.title ?: "YouTube Video",
                    artist = watchInfo.channelName ?: "YouTube",
                    thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hq720.jpg",
                    artistId = watchInfo.channelId,
                    isVideo = true,
                )
            }
            if (preferVideo) {
                runCatching { trackLinks(videoId).getOrThrow() }.getOrNull()?.let { song ->
                    return@call song.copy(isVideo = true)
                }
            }
            error("unable to resolve $videoId")
        }

    /** Resolves a `/@handle`, `/c/...`, or `/user/...` URL path to a YouTube channel browseId. */
    suspend fun resolveBrowseId(urlPath: String): Result<String?> = call("resolveBrowse:$urlPath") {
        val fullUrl = if (urlPath.startsWith("http")) urlPath else "https://www.youtube.com$urlPath"
        Innertube.webResolveBrowseId(fullUrl)
    }

    /**
     * One page of a browse feed's tracks, and the token for the page after
     * it — null once there is nothing more. [suggested] is only ever
     * non-empty for a playlist page — see [InnertubeParser.parsePlaylistShelf].
     */
    data class SongPage(
        val songs: List<Song>,
        val continuation: String?,
        val suggested: List<Song> = emptyList(),
        /**
         * Whether the release this page describes is in the library. Only the
         * first page can answer — a continuation carries rows and nothing else
         * — so it is null from [moreSongs] and must not overwrite what
         * [browseSongs] already established.
         */
        val library: LibraryState? = null,
        /**
         * Whether this page's playlist is one the account made rather than one
         * it saved — see [InnertubeParser.parsePlaylistOwned]. Null for an
         * album, a continuation, or a page that doesn't say.
         */
        val owned: Boolean? = null,
        /**
         * What the page calls itself — only needed by callers that opened it
         * with nothing but a browse id, i.e. a tapped link. Null on a
         * continuation, which carries rows and no header.
         */
        val header: InnertubeParser.BrowseHeader? = null,
        val description: String? = null,
        /** Exact server-reported playlist total when available on page 1 (e.g. `VLLL`). */
        val totalCount: Int? = null,
    )

    /**
     * The first page of an album/playlist's tracks, and nothing more.
     *
     * Deliberately not the whole list. Following every continuation before
     * returning meant a long playlist spent up to ten round trips showing a
     * spinner, when every row needed to fill the first screenful was in the
     * first response. The rest arrives behind a page that is by then already
     * being read — see [moreSongs].
     */
    suspend fun browseSongs(browseId: String, seedVideoId: String? = null): Result<SongPage> = call("browse:$browseId") {
        if (com.music.bitchord.data.model.isMixPlaylistId(browseId)) {
            val mixId = browseId.removePrefix("VL")
            val webMix = runCatching {
                InnertubeParser.parseWebPlaylistSongs(Innertube.webNextPlaylist(mixId, videoId = seedVideoId))
            }.getOrDefault(emptyList())
            val mixSongs = webMix.ifEmpty {
                runCatching {
                    InnertubeParser.parseWatchQueue(Innertube.nextPlaylist(mixId, videoId = seedVideoId), preferVideo = true)
                }.getOrDefault(emptyList())
            }.map { song ->
                song.copy(
                    isVideo = true,
                    playbackSourceType = PlaybackSourceType.BROWSE,
                    playbackSourceId = browseId,
                )
            }
            if (mixSongs.isNotEmpty()) {
                return@call SongPage(
                    songs = mixSongs,
                    continuation = null,
                    owned = false,
                )
            }
        }
        val effectiveBrowseId = if (browseId.startsWith("PL") || browseId.startsWith("UU")) {
            "VL$browseId"
        } else {
            browseId
        }
        val webResponse = runCatching {
            if (effectiveBrowseId.startsWith("VL")) {
                Innertube.webBrowse(effectiveBrowseId)
            } else {
                null
            }
        }.getOrNull()
        val webSongs = webResponse?.let { InnertubeParser.parseWebPlaylistSongs(it) }.orEmpty()
        val webLibrary = webResponse?.let { InnertubeParser.parseWebPlaylistLibraryState(it)?.first }
        val response = Innertube.browse(effectiveBrowseId)
        val page = if (effectiveBrowseId.startsWith("MPREb")) {
            albumPageOf(response)
        } else {
            pageOf(response)
        }
        val finalPage = page.copy(
            songs = if (page.songs.isEmpty() && webSongs.isNotEmpty()) webSongs else page.songs,
            library = page.library ?: webLibrary,
        )
        // Only a playlist has an owner in the sense that matters — see
        // parsePlaylistOwned — and only its own first response can be asked.
        if (!effectiveBrowseId.startsWith("VL")) finalPage
        else finalPage.copy(owned = InnertubeParser.parsePlaylistOwned(response))
    }

    /**
     * Joins an album's metadata page to its authoritative track listing.
     *
     * Catalogue album pages sometimes carry only a handful of preview rows.
     * Their header play action names a backing playlist containing every track,
     * so read songs and pagination from there while retaining the richer album
     * header and controls from the original response.
     *
     * Only when that playlist is actually the better listing — see
     * [albumPlaylistOf]. Otherwise the album's own rows stand.
     */
    private suspend fun albumPageOf(albumResponse: JsonObject): SongPage {
        val metadata = pageOf(albumResponse)
        val playlist = albumPlaylistOf(albumResponse, metadata.songs.size) ?: return metadata
        return pageOf(playlist).copy(
            library = metadata.library,
            header = metadata.header,
            description = metadata.description,
        )
    }

    /**
     * The first response of the playlist backing an album, or null when the
     * album page's own rows are the better listing.
     *
     * Not every backing playlist can be browsed. Drake's "Views"
     * (`MPREb_g9nBVaaauTA`) names `OLAK5uy_mmdeq…` in its play button, and
     * browsing that answers 200 with no `contents` at all — only a `noindex`
     * microformat — while the album page itself lists all twenty tracks.
     * Swapping the playlist in unconditionally showed such an album empty.
     *
     * Row counts alone can't decide it, though: an album page stops at 200
     * rows with no continuation, while its playlist pages 100 at a time —
     * `MPREb_pCTElvzIlpy` is 200 rows on the album, 100 + a token on the
     * playlist, and 233 once that is followed. So the album's rows win only
     * when the playlist has fewer *and* nothing more to page.
     */
    private suspend fun albumPlaylistOf(albumResponse: JsonObject, albumRows: Int): JsonObject? {
        val playlistId = InnertubeParser.parseAlbumPlaylistId(albumResponse) ?: return null
        val response = try {
            Innertube.browse("VL${playlistId.removePrefix("VL")}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "album playlist $playlistId failed, keeping album rows: ${e.message}")
            return null
        }
        val shelf = InnertubeParser.parsePlaylistShelf(response)
        val rows = (shelf?.songs ?: InnertubeParser.collectSongsDeep(response)).size
        val more = (shelf?.continuation ?: InnertubeParser.continuationToken(response)) != null
        if (rows < albumRows && !more) {
            Log.w(TAG, "album playlist $playlistId has $rows rows vs album's $albumRows, keeping album rows")
            return null
        }
        return response
    }

    /** Web continuation tokens belonging to regular YouTube `WEB` channel Videos feeds. */
    private val webContinuationTokens = ConcurrentHashMap.newKeySet<String>()
    private const val MAX_CONTINUATION_TOKENS = 128

    private fun rememberWebContinuation(token: String) {
        if (webContinuationTokens.size >= MAX_CONTINUATION_TOKENS) {
            webContinuationTokens.take(MAX_CONTINUATION_TOKENS / 4).forEach { webContinuationTokens.remove(it) }
        }
        webContinuationTokens += token
    }

    private fun rememberShowForToken(token: String, podcast: String) {
        trimMapFraction(showByToken, MAX_CONTINUATION_TOKENS)
        showByToken[token] = podcast
    }

    /** The page [SongPage.continuation] points at. */
    suspend fun moreSongs(token: String): Result<SongPage> = call("browse:more") {
        if (webContinuationTokens.remove(token)) {
            val response = Innertube.webBrowseContinuation(token)
            val parsed = InnertubeParser.parseWebChannelPage(response, "")
            parsed.moreSongsContinuation?.let { rememberWebContinuation(it) }
            SongPage(songs = parsed.songs, continuation = parsed.moreSongsContinuation)
        } else {
            pageOf(Innertube.browseContinuation(token), showByToken.remove(token))
        }
    }

    /**
     * The podcast each continuation token pages through — see
     * [InnertubeParser.podcastShow].
     *
     * Kept here rather than handed back with the token, because a token goes
     * on to places that know nothing about podcasts — the detail page's
     * fill-in, the playback service's own paging — and each of them only ever
     * calls [moreSongs] with it.
     */
    private val showByToken = ConcurrentHashMap<String, String>()

    /**
     * Whether [browseId] is a playlist the account made — see
     * [InnertubeParser.parsePlaylistOwned].
     *
     * The same question [browseSongs] answers on the way past, asked on its own
     * by whatever needs it without a page open: holding a playlist card offers
     * Rename and Delete, and the card itself cannot say whether either applies.
     * The rows it fetches are thrown away, which is the price of one request for
     * a menu that would otherwise have to guess.
     */
    suspend fun playlistOwned(browseId: String): Result<Boolean?> = call("owner:$browseId") {
        InnertubeParser.parsePlaylistOwned(Innertube.browse(browseId))
    }

    /** [show] is the podcast a continuation [response] pages through, if any — see [showByToken]. */
    private fun pageOf(response: JsonObject, show: String? = null): SongPage {
        val library = InnertubeParser.parseLibraryState(response)
        val header = InnertubeParser.parseBrowseHeader(response)
        // A playlist page is scoped to its own shelf so its "Suggested
        // tracks" never read as songs the user added — see
        // parsePlaylistShelf. Anything else (album, library, history,
        // podcast) has no such shelf, and falls back to the layout-agnostic walk.
        InnertubeParser.parsePlaylistShelf(response)?.let { shelf ->
            return SongPage(shelf.songs, shelf.continuation, shelf.suggested, library, header = header)
        }
        val podcast = InnertubeParser.podcastShow(response) ?: show
        val continuation = InnertubeParser.continuationToken(response)
        if (podcast != null && continuation != null) rememberShowForToken(continuation, podcast)
        return SongPage(
            // One response can name the same track twice — an album page that
            // also carries a "you might also like" shelf, say. Collecting into a
            // map used to take care of that; paging by hand means saying so.
            songs = InnertubeParser.collectSongsDeep(response, podcast).distinctBy { it.videoId },
            continuation = continuation,
            library = library,
            header = header,
            description = InnertubeParser.parseDescription(response),
        )
    }

    /**
     * The complete track listing behind an album or playlist browse id.
     *
     * The whole list rather than [browseSongs]' first page, because the callers
     * are the ones that act on all of it at once — "Add to queue" on a card
     * whose page was never opened. Queueing the first hundred rows of a
     * three-hundred-track playlist and calling it the playlist would be a
     * quieter kind of wrong than failing outright.
     *
     * Takes as long as the list is long — see [songsPaged].
     */
    suspend fun allSongs(browseId: String): Result<List<Song>> = call("all:$browseId") {
        songsPaged(browseId).ifEmpty { error("No tracks here") }
    }

    /**
     * Every track behind a browse id, following continuations.
     *
     * A playlist page returns its first ~100 rows and a token for the rest, so
     * a long list otherwise arrives silently truncated. Capped at
     * [MAX_PAGES] so a runaway feed can't hold the UI open forever, and a
     * failed page keeps whatever was already collected.
     *
     * Holds its caller until the last page lands, so it belongs behind things
     * nobody is watching — the library sync, an artist's back catalogue. For
     * anything a screen is waiting on, use [browseSongs] and [moreSongs].
     */
    private suspend fun songsPaged(browseId: String): List<Song> {
        val out = LinkedHashMap<String, Song>()
        var response = Innertube.browse(browseId)
        if (browseId.startsWith("MPREb")) {
            val albumRows = InnertubeParser.collectSongsDeep(response).size
            albumPlaylistOf(response, albumRows)?.let { response = it }
        }
        var page = 1
        // Named by the first page alone; see [InnertubeParser.podcastShow].
        val show = InnertubeParser.podcastShow(response)
        while (true) {
            // Same shelf-scoping as pageOf: a playlist (Liked Music and the
            // Library Songs auto-playlist included) is read from its own
            // shelf so a trailing "Suggested tracks" shelf never joins in.
            val shelf = InnertubeParser.parsePlaylistShelf(response)
            (shelf?.songs ?: InnertubeParser.collectSongsDeep(response, show)).forEach { out[it.videoId] = it }
            val token = shelf?.continuation ?: InnertubeParser.continuationToken(response)
            if (token == null || page++ >= MAX_PAGES) break
            response = runCatching { Innertube.browseContinuation(token) }.getOrNull() ?: break
        }
        return out.values.toList()
    }

    /**
     * Every saved library card behind a feed browse id, following continuations.
     *
     * The library shelves are capped by YouTube's first page just like search:
     * playlists, albums and artists often stop at about twenty-five rows unless
     * their feed continuation is followed. These are background library loads,
     * so collecting the full bounded set before publishing is preferable to a
     * shelf that looks complete and silently is not.
     */
    private suspend fun itemsPaged(browseId: String, params: String? = null, maxPages: Int = MAX_PAGES): List<ShelfItem> {
        val out = LinkedHashMap<String, ShelfItem>()
        val seenTokens = HashSet<String>()
        var response = Innertube.browse(browseId, params)
        var page = 1
        while (true) {
            val parsed = InnertubeParser.parseLibraryItemPage(response)
            parsed.items.forEach { item ->
                val key = item.browseId ?: item.videoId ?: "${item.title}\n${item.subtitle}"
                out.putIfAbsent(key, item)
            }
            val token = parsed.continuation ?: break
            if (!seenTokens.add(token) || page++ >= maxPages) break
            response = runCatching { Innertube.browseContinuation(token) }.getOrNull() ?: break
        }
        return out.values.toList()
    }

    private suspend fun libraryItemsPaged(browseId: String): List<ShelfItem> =
        itemsPaged(browseId, null, maxPages = PLAYLIST_MAX_PAGES)

    const val MAX_PAGES = 10
    private const val PLAYLIST_MAX_PAGES = 50

    /**
     * Liked Music: the `LM` auto-playlist, addressed as a playlist browse id.
     * Public because it is also the page a track has to disappear from the
     * moment it stops being liked — see MainViewModel's `dropFromLikedLists`.
     */
    const val LIKED_MUSIC = "VLLM"

    /** Songs explicitly added to the library — distinct from Liked Music. */
    private const val LIBRARY_SONGS = "FEmusic_liked_videos"

    /** Saved and own playlists; also what the "add to playlist" picker lists. */
    private const val LIBRARY_PLAYLISTS = "FEmusic_liked_playlists"

    /**
     * What the playlists shelf is called in a [LibraryPage].
     *
     * Coined here, and named here rather than spelt out at each use, because it
     * is the only shelf in the library anything else looks for by name: it is
     * the one the create tile leads (see LibraryScreen) and the one a rename or
     * a delete has to reach into (see MainViewModel's `editPlaylistShelf`).
     * Three copies of a bare "Playlists" is three places a retitling silently
     * turns those features off.
     */
    const val PLAYLISTS_SHELF = "Playlists"

    private val LIBRARY_FEEDS = listOf(
        PLAYLISTS_SHELF to LIBRARY_PLAYLISTS,
        "Albums" to "FEmusic_liked_albums",
        "Artists" to "FEmusic_library_corpus_track_artists",
        "Subscriptions" to "FEmusic_library_corpus_artists",
        "Podcasts" to "FEmusic_library_non_music_audio_list",
    )

    // ---- Writes -------------------------------------------------------------

    /**
     * The account's own state for one track — rating and library membership.
     *
     * Deliberately a lookup rather than something cached with the [Song]: a
     * track reaching the player through the queue has been round-tripped
     * through a MediaItem, which carries an id and little else, and the
     * feedback tokens are per-row anyway. Fetched when a menu is opened, which
     * is the only moment the answer is looked at.
     */
    suspend fun songMenu(videoId: String): Result<SongMenu> = call("menu:$videoId") {
        InnertubeParser.parseSongMenu(Innertube.next(videoId), videoId)
            ?: error("no menu for $videoId")
    }

    suspend fun rate(videoId: String, status: LikeStatus): Result<Unit> =
        call("rate:$videoId") { Innertube.rate(videoId, status) }

    /** Adds or removes a track from the library; [token] says which. */
    suspend fun setLibraryStatus(token: String): Result<Unit> =
        call("library:feedback") { Innertube.sendFeedback(token) }

    /** Sends YouTube `WEB` personalization feedback ("Not interested" / "Don't recommend channel"). */
    suspend fun sendWebFeedback(token: String): Result<Unit> =
        call("web:feedback") { Innertube.webSendFeedback(token) }

    /**
     * Saves an album or playlist to the library, or removes it. [playlistId] is
     * the one the page named — see [LibraryState].
     */
    /**
     * Whether the release at [browseId] is in the library, and the playlist that
     * saving it acts on — read off the release's own page, since a card that
     * only knows the browse id has neither. Null where the page offers no save
     * button (a signed-out response, or a release YouTube marks unsaveable).
     */
    suspend fun releaseLibraryState(browseId: String): Result<LibraryState?> =
        call("library-state:$browseId") { InnertubeParser.parseLibraryState(Innertube.browse(browseId)) }

    suspend fun setSaved(playlistId: String, saved: Boolean): Result<Unit> =
        call("library:$playlistId") { Innertube.ratePlaylist(playlistId, saved) }

    /**
     * Subscribes to an artist's channel, or unsubscribes. [channelId] is the one
     * the page's own subscribe button named — see
     * [com.music.bitchord.data.model.SubscriptionState].
     */
    suspend fun setSubscribed(channelId: String, subscribed: Boolean): Result<Unit> =
        call("subscription:$channelId") { Innertube.setSubscribed(channelId, subscribed) }

    /**
     * The playlists a track can be added to. Paged because accounts with long
     * playlist collections otherwise lose everything past YouTube's first
     * library-feed response.
     */
    suspend fun userPlaylists(): Result<List<UserPlaylist>> = call("playlists") {
        val fromMusic = InnertubeParser.parseUserPlaylists(libraryItemsPaged(LIBRARY_PLAYLISTS))
        val byId = LinkedHashMap<String, UserPlaylist>(fromMusic.size)
        fromMusic.forEach { byId.putIfAbsent(it.playlistId, it) }
        // YouTube Music omits playlists that contain only non-music videos on some accounts;
        // merge YouTube's own playlist shelf when signed in so searches find every playlist.
        val webPlaylists = runCatching {
            itemsPagedWeb("FEplaylist_aggregation", maxPages = PLAYLIST_MAX_PAGES)
        }.getOrNull().orEmpty()
        InnertubeParser.parseUserPlaylists(webPlaylists).forEach { byId.putIfAbsent(it.playlistId, it) }
        byId.values.toList()
    }

    private suspend fun itemsPagedWeb(browseId: String, maxPages: Int = PLAYLIST_MAX_PAGES): List<ShelfItem> {
        val out = LinkedHashMap<String, ShelfItem>()
        val seenTokens = HashSet<String>()
        var response = Innertube.webBrowse(browseId)
        var page = 1
        while (true) {
            val parsed = InnertubeParser.parseLibraryItemPage(response)
            parsed.items.forEach { item ->
                val key = item.browseId ?: item.videoId ?: "${item.title}\n${item.subtitle}"
                out.putIfAbsent(key, item)
            }
            val token = parsed.continuation ?: break
            if (!seenTokens.add(token) || page++ >= maxPages) break
            response = runCatching { Innertube.webBrowseContinuation(token) }.getOrNull() ?: break
        }
        return out.values.toList()
    }

    /**
     * All playlists in user library (including Liked Music and saved playlists).
     */
    suspend fun libraryPlaylists(): Result<List<ShelfItem>> = call("libraryPlaylists") {
        InnertubeParser.parseLibraryItems(Innertube.browse(LIBRARY_PLAYLISTS))
    }

    /** Creates a playlist, optionally seeded with [videoIds]; returns its id. */
    suspend fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String> = emptyList(),
    ): Result<String> = call("playlist:create") {
        Innertube.createPlaylist(title, privacy, videoIds = videoIds)
    }

    /**
     * Adds tracks to a playlist. Succeeds with the per-entry ids YouTube minted
     * for them — see [Innertube.addToPlaylist]. A caller with nothing on screen
     * to update can ignore the map; one splicing the row into a playlist it is
     * looking at needs it for the row's "remove".
     */
    suspend fun addToPlaylist(
        playlistId: String,
        videoIds: List<String>,
    ): Result<Map<String, String>> =
        call("playlist:add") { Innertube.addToPlaylist(playlistId, videoIds) }

    /** [entries] are (setVideoId, videoId) pairs — see [Song.setVideoId]. */
    suspend fun removeFromPlaylist(
        playlistId: String,
        entries: List<Pair<String, String>>,
    ): Result<Unit> = call("playlist:remove") {
        Innertube.removeFromPlaylist(playlistId, entries)
    }

    /**
     * A playlist's entries in their current order, every page of them, for
     * rearranging.
     *
     * Fetched fresh rather than read off the open page, because a reorder is
     * sent as moves relative to neighbours (see [playlistMoves]) and a list
     * that stops short of the end — the open page while it is still filling
     * in — would send the last row it has "to the end" past rows it never saw.
     * Fails when an entry comes back without the set-video-id a move has to
     * name, rather than offering to reorder something it can't.
     */
    suspend fun playlistEntries(browseId: String): Result<List<Song>> = call("entries:$browseId") {
        val out = LinkedHashMap<String, Song>()
        var response = Innertube.browse(browseId)
        var page = 1
        while (true) {
            val shelf = InnertubeParser.parsePlaylistShelf(response) ?: break
            shelf.songs.forEach { song ->
                val setVideoId = song.setVideoId ?: error("playlist entry without an id")
                out.putIfAbsent(setVideoId, song)
            }
            val token = shelf.continuation ?: break
            // Same cap as [songsPaged] — a playlist past it can't be listed
            // whole, and a partial list can't be reordered safely.
            if (page++ >= MAX_PAGES) error("playlist too long to reorder")
            response = Innertube.browseContinuation(token)
        }
        out.values.toList()
    }

    /**
     * Rearranges a playlist from [current] to [target], both its entries'
     * set-video-ids — see [playlistMoves]. Sent in batches so a large
     * rearrangement doesn't become one oversized request.
     */
    suspend fun reorderPlaylist(
        playlistId: String,
        current: List<String>,
        target: List<String>,
    ): Result<Unit> = call("playlist:reorder") {
        playlistMoves(current, target).chunked(MOVE_BATCH).forEach { batch ->
            Innertube.movePlaylistItems(playlistId, batch)
        }
    }

    private const val MOVE_BATCH = 50

    suspend fun renamePlaylist(playlistId: String, title: String): Result<Unit> =
        call("playlist:rename") { Innertube.renamePlaylist(playlistId, title) }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> =
        call("playlist:delete") { Innertube.deletePlaylist(playlistId) }

    /**
     * Artist page. The landing page only lists ~5 songs, so the linked
     * "Top songs" playlist is fetched to fill the list out, and any linked
     * full release shelves (Albums, Singles & EPs) are fetched to populate
     * their complete discography.
     */
    /**
     * Fetches a regular YouTube channel (`UC...`) via `WEB` Videos tab
     * (`EgZ2aWRlb3PyBgQKAjoA`), falling back to channel landing + YT Music if needed.
     */
    private const val ARTIST_PAGE_CACHE_TTL_MS = 300_000L
    private const val ARTIST_PAGE_CACHE_MAX = 16

    suspend fun artistPage(
        browseId: String,
        onInitial: ((ArtistPage) -> Unit)? = null,
        onVideosReady: ((ArtistPage) -> Unit)? = null,
    ): Result<ArtistPage> = call("artist:$browseId") {
        val now = MonotonicClock.nowMs()
        artistPageCache[browseId]?.let { (cached, at) ->
            if (now - at <= ARTIST_PAGE_CACHE_TTL_MS) {
                cached.moreSongsContinuation?.let { rememberWebContinuation(it) }
                return@call cached
            }
            artistPageCache.remove(browseId)
        }
        inFlightArtistPage[browseId]?.let { existing ->
            return@call existing.await()
        }
        coroutineScope {
            val deferred = async {
                val videosDeferred = async {
                runCatching {
                    InnertubeParser.parseWebChannelPage(
                        Innertube.webBrowse(browseId, params = "EgZ2aWRlb3PyBgQKAjoA"),
                        browseId,
                    ).also { parsed ->
                        if (onVideosReady != null && parsed.songs.isNotEmpty()) {
                            onVideosReady(parsed)
                        }
                    }
                }.getOrNull()
            }
            val landingDeferred = async {
                runCatching {
                    val landingJson = Innertube.webBrowse(browseId)
                    InnertubeParser.parseWebChannelPage(landingJson, browseId)
                        .copy(sections = InnertubeParser.parseWebHome(landingJson, "Home"))
                        .also { parsed ->
                            if (onInitial != null &&
                                (parsed.name != null || parsed.bannerUrl != null ||
                                    parsed.sections.isNotEmpty() || parsed.songs.isNotEmpty())
                            ) {
                                onInitial(parsed)
                            }
                        }
                }.getOrNull()
            }
            val playlistsDeferred = async {
                runCatching {
                    InnertubeParser.parseWebChannelPlaylists(
                        Innertube.webBrowse(browseId, params = "EglwbGF5bGlzdHPyBgQKAkIA"),
                    )
                }.getOrDefault(emptyList())
            }
            val shortsDeferred = async {
                runCatching {
                    InnertubeParser.parseWebChannelShorts(
                        Innertube.webBrowse(browseId, params = "EgZzaG9ydHPyBgUKA5oBAA%3D%3D"),
                        channelId = browseId,
                    )
                }.getOrDefault(emptyList())
            }
            val landingPage = landingDeferred.await()
            val videosPage = videosDeferred.await()
            val playlists = playlistsDeferred.await()
            val rawShorts = shortsDeferred.await()
            val chName = videosPage?.name ?: landingPage?.name
            val chAvatar = videosPage?.thumbnailUrl ?: landingPage?.thumbnailUrl
            val shorts = rawShorts.map { s ->
                s.copy(
                    channelName = chName?.takeIf { it.isNotBlank() }?.let { n ->
                        if (s.channelName.isNotBlank() && s.channelName != "Shorts") "$n • ${s.channelName}" else n
                    } ?: s.channelName,
                    channelId = browseId,
                    channelAvatarUrl = s.channelAvatarUrl ?: chAvatar,
                )
            }
            val combinedSub = (landingPage?.subscription ?: videosPage?.subscription)?.let { base ->
                val isSub = (landingPage?.subscription?.subscribed == true) ||
                    (videosPage?.subscription?.subscribed == true)
                base.copy(subscribed = isSub)
            }
            val merged = if (videosPage != null && videosPage.songs.isNotEmpty()) {
                videosPage.copy(
                    name = chName,
                    thumbnailUrl = chAvatar,
                    bannerUrl = videosPage.bannerUrl ?: landingPage?.bannerUrl,
                    channelHandle = videosPage.channelHandle ?: landingPage?.channelHandle,
                    videoCountText = videosPage.videoCountText ?: landingPage?.videoCountText,
                    description = videosPage.description ?: landingPage?.description,
                    subscriberCountText = videosPage.subscriberCountText ?: landingPage?.subscriberCountText,
                    subscription = combinedSub,
                    sections = landingPage?.sections.orEmpty(),
                    channelPlaylists = playlists,
                    shorts = shorts,
                )
            } else if (landingPage != null && (landingPage.songs.isNotEmpty() || landingPage.name != null || shorts.isNotEmpty())) {
                landingPage.copy(
                    subscription = combinedSub,
                    channelPlaylists = playlists,
                    shorts = shorts,
                )
            } else {
                InnertubeParser.parseArtistPage(Innertube.browse(browseId))
            }
            merged.moreSongsContinuation?.let { rememberWebContinuation(it) }
            if (artistPageCache.size >= ARTIST_PAGE_CACHE_MAX) {
                artistPageCache.entries.minByOrNull { it.value.second }?.key?.let { artistPageCache.remove(it) }
            }
            artistPageCache[browseId] = merged to MonotonicClock.nowMs()
            merged
            }
            val active = inFlightArtistPage.putIfAbsent(browseId, deferred) ?: deferred
            if (active !== deferred) deferred.cancel()
            try {
                active.await()
            } finally {
                inFlightArtistPage.remove(browseId, active)
            }
        }
    }

    /**
     * The artist's landing page alone — one request. [artistPage] goes on to
     * page out every song and release, which a Top Picks card has no use for:
     * it needs the header (photo, Mix and Shuffle) and the first card of each
     * shelf.
     */
    suspend fun artistLanding(browseId: String): Result<ArtistPage> = call("artistLanding:$browseId") {
        InnertubeParser.parseArtistPage(Innertube.browse(browseId))
    }

    /**
     * The queue a watch target starts — a mix, a playlist radio, or an artist's
     * Mix or Shuffle button. Music videos are dropped, as everywhere a queue is
     * built for the listener rather than picked by them.
     */
    suspend fun watchQueue(target: WatchTarget): Result<List<Song>> = call("watch:${target.playlistId}") {
        InnertubeParser.parseWatchQueue(
            Innertube.nextPlaylist(target.playlistId, target.videoId, target.params),
        ).filterNot { it.isVideo }
    }

    /**
     * A playlist's tracks as a watch queue, each one as audio where YouTube
     * can say what the audio version is. Editorial playlists list mostly
     * official videos; signed in, `next` pairs each with the song it's a
     * video of, so the song is taken directly instead of being searched for
     * when it comes to play. A row with no pair stays the video — the player's
     * own video-to-audio step still covers it.
     */
    suspend fun playlistAsAudio(playlistId: String): Result<List<Song>> = call("watchAudio:$playlistId") {
        val response = Innertube.nextPlaylist(playlistId)
        val songs = InnertubeParser.parseWatchQueue(response, preferAudio = true)
        val (pairs, audioPairs) = InnertubeParser.watchQueuePairs(response)
        Log.d(TAG, "watchAudio $playlistId rows=${songs.size} pairs=$pairs audioPairs=$audioPairs videosLeft=${songs.count { it.isVideo }}")
        songs
    }

    /**
     * The cards of the signed-in "Mixed for you" page — My Supermix, Discover
     * Mix, New Release Mix and the numbered My Mixes. Home carries the same
     * cards as a shelf, but not always on its first page; this is the page
     * that shelf's More opens, and it answers in one request.
     */
    suspend fun mixedForYou(): Result<List<ShelfItem>> = call("mixedForYou") {
        if (Innertube.cookie == null) return@call emptyList()
        InnertubeParser.parseTwoRowItemsDeep(Innertube.browse("FEmusic_mixed_for_you"))
    }

    /**
     * [mixedForYou], each card beside its English title.
     *
     * The page says what kind of mix a card is only in its title ("Discover
     * Mix", "Chill Mix 2"), and YouTube translates those titles. So the page is
     * read twice when the app is in another language: once in that language,
     * to show, and once in English, to sort by — the two matched up by the
     * mix's playlist id, which is the same in both. In English the one request
     * serves for both. If the English read fails, or a card is missing from
     * it, that card's own title stands in.
     */
    suspend fun mixedForYouKeyed(): Result<List<KeyedMix>> = call("mixedForYouKeyed") {
        if (Innertube.cookie == null) return@call emptyList()
        coroutineScope {
            val shown = async {
                InnertubeParser.parseTwoRowItemsDeep(Innertube.browse("FEmusic_mixed_for_you"))
            }
            val english = if (Innertube.currentLanguage.startsWith("en")) {
                null
            } else {
                async {
                    try {
                        InnertubeParser.parseTwoRowItemsDeep(
                            Innertube.browse("FEmusic_mixed_for_you", language = "en"),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "mixedForYou in English failed; sorting by shown titles: ${e.message}")
                        null
                    }
                }
            }
            val items = shown.await()
            val englishTitles = english?.await().orEmpty()
                .associate { (it.browseId ?: it.title) to it.title }
            items.map { KeyedMix(it, englishTitles[it.browseId ?: it.title] ?: it.title) }
                .also { mixes -> Log.d(TAG, "mixedForYou: ${mixes.joinToString { it.englishTitle }}") }
        }
    }

    /**
     * Listening history for a caller that can live with it being a minute or
     * two old — Top Picks, built right after Recents fetched the same feed.
     * Every real fetch refreshes the memo, so nothing reading [history] or
     * [recentlyPlayed] ever sees a stale copy.
     */
    suspend fun recentHistory(): Result<List<Song>> = call("history:recent") {
        if (Innertube.cookie == null) return@call emptyList()
        val memo = historyMemo
        if (memo != null && memo.cookie == Innertube.cookie &&
            System.currentTimeMillis() - memo.at < HISTORY_MEMO_MS
        ) {
            memo.songs
        } else {
            fetchHistory()
        }
    }

    private class HistoryMemo(val cookie: String?, val at: Long, val songs: List<Song>)

    @Volatile
    private var historyMemo: HistoryMemo? = null

    private const val HISTORY_MEMO_MS = 120_000L

    private suspend fun <T> call(label: String, block: suspend () -> T): Result<T> =
        withContext(Dispatchers.IO) {
            runCatching { block() }.recoverCatching { failure ->
                // Context cookies can rotate while a process is alive. Refresh
                // once and retry; never loop or silently sign the listener out.
                val rejected = failure.message?.contains("401") == true ||
                    failure.message?.contains("403") == true ||
                    failure.message?.contains("rejected", true) == true
                if (!rejected || Innertube.cookie == null) throw failure
                Log.w(TAG, "$label rejected; refreshing active session context once")
                Innertube.refreshSessionScope()
                block()
            }
                // runCatching catches Throwable, cancellation included, which
                // would turn "the user typed another letter" into a failed
                // Result and put the abandoned request's error on screen.
                // Cancellation isn't this call's to answer for.
                .onFailure { if (it is CancellationException) throw it }
                .onSuccess { Log.d(TAG, "$label ok") }
                .onFailure { Log.w(TAG, "$label failed: ${it.message}") }
        }
}
