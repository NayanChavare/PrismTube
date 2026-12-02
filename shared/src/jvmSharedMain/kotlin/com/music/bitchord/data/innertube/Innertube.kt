package com.music.bitchord.data.innertube

import com.music.bitchord.auth.normalizeDataSyncId
import com.music.bitchord.data.DebugLog as Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import com.music.bitchord.data.model.AudioTrackOption
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.PlaylistMove
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.VideoCaptionCue
import com.music.bitchord.data.model.VideoCaptionTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

/**
 * Minimal Innertube (youtubei) client.
 *
 * WEB_REMIX against music.youtube.com for browse/search/library. It returns
 * the full YT Music shelf layout and honours the signed-in session. Stream
 * URLs are not fetched here; see [InnerTubeXResolver].
 *
 * Authenticated requests are signed with Google's SAPISIDHASH scheme derived
 * from the stored cookie; no long-lived token is ever minted or stored.
 */
object Innertube {
    /**
     * The app's own language when the platform lets the listener pick one
     * separately from the system's — the phone's per-app locale. Null means
     * follow the JVM default.
     */
    @Volatile
    var appLanguage: () -> String? = { null }

    val currentLocaleTag: String
        get() {
            val raw = appLanguage()?.ifEmpty { null }
                ?: Locale.getDefault().toLanguageTag().ifEmpty { "en" }
            return com.music.bitchord.data.LocaleTags.normalizeAppTag(raw)
        }

    val currentLanguage: String
        get() = com.music.bitchord.data.LocaleTags.ytHl(currentLocaleTag)

    val currentRegion: String
        get() = com.music.bitchord.data.LocaleTags.ytGl(currentLocaleTag)

    /** [currentRegion] for search, where null lets YouTube place us — see [LocaleTags.ytSearchGl]. */
    private val searchRegion: String?
        get() = com.music.bitchord.data.LocaleTags.ytSearchGl(currentLocaleTag)

    private val acceptLanguageHeader: String
        get() = com.music.bitchord.data.LocaleTags.acceptLanguage(currentLocaleTag)

    private const val MUSIC_BASE = "https://music.youtube.com/youtubei/v1"
    private const val MUSIC_ORIGIN = "https://music.youtube.com"
    private const val YOUTUBE_ORIGIN = "https://www.youtube.com"

    /**
     * Fallback WEB_REMIX version, used until [SessionScope] reads the live one
     * out of the music.youtube.com shell. Only a starting point: the real
     * version moves every few days, and the one that matters is the one
     * [webRemixVersion] reports.
     */
    private const val WEB_REMIX_VERSION = "1.20250101.01.00"
    private const val WEB_REMIX_CLIENT_ID = "67"

    /**
     * The plain youtube.com client, for [webNext] only. Kept in step with the
     * WEB entry in [PlayerClient]; `next` is lenient about an old version.
     */
    private const val WEB_CLIENT_VERSION = "2.20260708.00.00"
    private const val WEB_CLIENT_ID = "1"

    /**
     * The Android Music client, which is the only one YouTube serves its timed
     * lyrics to — see [browseMobile]. Everything else in the app keeps asking
     * as the web client.
     */
    private const val ANDROID_MUSIC_CLIENT_ID = "21"
    private const val ANDROID_MUSIC_VERSION = "7.21.50"

    private const val TAG = "BitChord"

    /** Session cookie captured by the login WebView; null = browse as guest. */
    var cookie: String? = null
        set(value) {
            if (field != value) {
                // Both belong to the session that just left. A scope kept across
                // a sign-in would credit the new account's plays to the old one,
                // and a visitor id minted under the old session is not bound to
                // the new one — see [SessionScope] and [visitorData].
                scope = null
                visitorData = null
                visitorDataIsSessionBound = false
                // The chosen channel belonged to the account that just left.
                // A `dataSyncId` from one login sent under another's cookie is
                // answered with 401 on every request, so it goes with it.
                channelOverride = null
            }
            field = value
        }

    /**
     * Google's per-session visitor id.
     *
     * Far more load-bearing than "an id for stats". A `player` request that
     * carries no visitor id is treated as a client with no session at all, and
     * Google answers it in one of two ways: the honest one, `LOGIN_REQUIRED` /
     * "Sign in to confirm you're not a bot", or the quiet one — a perfectly
     * ordinary-looking response whose stream URLs serve a byte to anything that
     * asks and then refuse every real read with 403. The second is what
     * "it loads and then doesn't play" is made of.
     *
     * So it is fetched deliberately by [ensureVisitorData] rather than being
     * hoped for: browse responses carry one only sometimes, and a session that
     * never happened to see one would silently never play anything.
     */
    @Volatile
    private var visitorData: String? = null

    /**
     * Whether [visitorData] came from the signed-in shell rather than being
     * minted anonymously.
     *
     * A session-bound id outranks an anonymous one and must not be replaced by
     * it. Both are fetched near startup and nothing orders them, so without this
     * the better id was lost to whichever request happened to finish second.
     */
    @Volatile
    private var visitorDataIsSessionBound = false

    /**
     * A visitor id for this session, minting one if there isn't one yet.
     *
     * @param refresh discard the current id and take a fresh one — worth doing
     *   exactly once when a request comes back accusing us of being a bot,
     *   since an id can be burned while the session around it is fine.
     */
    suspend fun ensureVisitorData(refresh: Boolean = false): String? {
        if (!refresh && visitorData != null) return visitorData
        runCatching { fetchVisitorData() }
            .onFailure { Log.w(TAG, "could not mint a visitor id: ${it.message}") }
            .getOrNull()
            ?.let {
                if (refresh || !visitorDataIsSessionBound) {
                    visitorData = it
                    visitorDataIsSessionBound = false
                }
            }
        return visitorData
    }

    /**
     * The service worker bootstrap the web player loads before anything else,
     * which is where a fresh visitor id comes from without needing a page.
     * It answers with an anti-hijacking prefix and then plain nested arrays,
     * so the id is found by shape rather than by a path that would rot.
     */
    private suspend fun fetchVisitorData(): String? {
        val body = client.get("https://www.youtube.com/sw.js_data") {
            header("User-Agent", WEB_USER_AGENT)
        }.bodyAsText()
        val payload = Json.parseToJsonElement(body.substringAfter("\n", body.drop(5)))
        return findVisitorData(payload)
    }

    private fun findVisitorData(element: JsonElement): String? = when (element) {
        is JsonArray -> element.firstNotNullOfOrNull { findVisitorData(it) }
        is JsonPrimitive -> element.contentOrNull?.takeIf { VISITOR_DATA.matches(it) }
        else -> null
    }

    /** Protobuf-in-base64; always this shape, and nothing else in there is. */
    private val VISITOR_DATA = Regex("""Cg[A-Za-z0-9_%-]{40,}""")

    // ---- Which account is this, exactly -------------------------------------

    /**
     * Who the session cookie actually acts as, and which client version it acts
     * with — read out of the signed-in music.youtube.com shell.
     *
     * A cookie is not an account. One Google login carries every account the
     * browser has ever signed into, plus every brand channel hanging off them,
     * and *nothing in the cookie says which one is meant*. The web client
     * resolves that from its page config and then says so on every request. An
     * app that skips this step is not making an ambiguous request — it is
     * making a request about the first account in the jar, whoever that is.
     *
     * That is the whole of "history works for me and not for them": for a
     * listener whose YouTube Music account *is* the first one, guessing is
     * indistinguishable from asking. For anyone with two Google accounts, or a
     * brand channel — the account YouTube Music itself pushes you onto when you
     * have one — every play was being credited to the wrong identity, so their
     * own history stayed empty no matter how many pings went out successfully.
     *
     * @param dataSyncId the account, as `context.user.onBehalfOfUser`. Only
     *   ever taken from a shell that reported itself signed in: Google answers
     *   an `onBehalfOfUser` it cannot tie to a session with 401, so a guessed
     *   value would break every request in the app rather than just history.
     * @param pageId the brand channel, as `X-Goog-PageId` — the header the
     *   stats endpoints ask for by name as `PLUS_PAGE_ID`. Absent for a plain
     *   personal account, which is why it is nullable rather than defaulted.
     * @param authUser which entry in the cookie jar, as `X-Goog-AuthUser`.
     *   Hardcoded `0` before this, which is the same guess by another name.
     */
    private class SessionScope(
        val dataSyncId: String?,
        val pageId: String?,
        val authUser: String,
        val clientVersion: String?,
    )

    @Volatile
    private var scope: SessionScope? = null

    private val scopeLock = Mutex()

    /** A channel the listener picked, standing in for the shell's default. */
    class ChannelSelection(
        val pageId: String?,
        val dataSyncId: String?,
        /**
         * Which Google account in the cookie jar the channel belongs to. Null
         * leaves the shell's own answer alone — a brand channel sits under the
         * account that owns it, so this only differs when the listener switched
         * to a channel of a *different* signed-in Google account.
         */
        val authUser: String? = null,
    )

    /**
     * The channel to act as, when the listener has said which.
     *
     * [fetchSessionScope] can only report the one music.youtube.com serves by
     * default, and for an account whose music lives on a brand channel that is
     * the wrong one — the library, the likes and the history all belong to the
     * other identity. Once a channel has been chosen it outranks the shell
     * completely, including when what it chose is the account's own channel and
     * the shell is the one offering a brand page.
     */
    @Volatile
    private var channelOverride: ChannelSelection? = null

    /**
     * Act as this channel from now on; both null goes back to the shell's
     * default. Takes effect on the next request — nothing is cached from it.
     */
    fun selectChannel(pageId: String?, dataSyncId: String?, authUser: String? = null) {
        channelOverride = if (pageId == null && dataSyncId == null) {
            null
        } else {
            ChannelSelection(pageId, dataSyncId, authUser)
        }
        Log.d(
            TAG,
            "acting as channel pageId=${pageId ?: "none"} authUser=${authUser ?: "as-is"} " +
                "(override=${channelOverride != null})",
        )
    }

    /**
     * Takes the session scope from a page the listener was actually looking at,
     * rather than working it out later from a fetch of our own.
     *
     * The shell fetch in [fetchSessionScope] can only ever report the channel
     * music.youtube.com serves this app by default, and the whole reason the
     * in-app browser exists is that the listener has just told it, by hand,
     * that they want a different one. That answer is written into the page's
     * own `ytcfg`, so it is read from there and adopted whole.
     *
     * Adopting also settles [ensureSessionScope] — a scope already in hand is
     * not refetched — so the shell cannot quietly overwrite the choice with its
     * default on the next request.
     *
     * A page that reported itself signed out is ignored apart from its client
     * version: its `DATASYNC_ID` belongs to no account, and sending one Google
     * cannot tie to the session is answered with 401 on every request.
     */
    fun adoptSessionScope(
        pageId: String?,
        dataSyncId: String?,
        authUser: String?,
        visitorData: String?,
        clientVersion: String?,
        loggedIn: Boolean,
    ) {
        val remixVersion = clientVersion?.takeIf { it.startsWith("1.") }
        val version = remixVersion ?: scope?.clientVersion?.takeIf { it.startsWith("1.") }
        if (!loggedIn) {
            Log.w(TAG, "captured page was signed out; not scoping requests to it")
            scope = version?.let { SessionScope(null, null, "0", it) }
            return
        }
        scope = SessionScope(
            dataSyncId = dataSyncId?.takeIf { it.isNotBlank() },
            pageId = pageId?.takeIf { it.isNotBlank() },
            authUser = authUser?.takeIf { it.isNotBlank() } ?: "0",
            clientVersion = version,
        )
        // The page's own visitor id, bound to this session — strictly better
        // than the anonymous one [fetchVisitorData] mints. See [visitorData].
        visitorData?.takeIf { it.isNotBlank() }?.let {
            this.visitorData = it
            visitorDataIsSessionBound = true
        }
        Log.d(TAG, "adopted page scope: pageId=${pageId ?: "none"} authUser=${authUser ?: "0"}")
    }

    /** The brand channel to send, chosen one first. */
    private fun pageIdFor(session: SessionScope?): String? =
        (channelOverride ?: return session?.pageId).pageId

    /**
     * The account to send as `onBehalfOfUser`, chosen one first.
     *
     * No falling back to the shell's value once a channel has been chosen: the
     * shell's id names the default identity, and pairing it with another
     * channel's [pageId] describes an account/page combination that doesn't
     * exist.
     */
    private fun dataSyncIdFor(session: SessionScope?): String? =
        (channelOverride ?: return session?.dataSyncId).dataSyncId

    /** Which account in the cookie jar, chosen channel's first. */
    private fun authUserFor(session: SessionScope?): String =
        channelOverride?.authUser ?: session?.authUser ?: "0"

    /**
     * The WEB_REMIX version to claim, live if the shell has been read.
     *
     * Worth taking from the shell rather than pinning: the stats pings carry it
     * as `cver`, and a version Google has never shipped is a standing invitation
     * to be treated as something other than a music client.
     */
    private val webRemixVersion: String
        get() = scope?.clientVersion?.takeIf { it.startsWith("1.") } ?: WEB_REMIX_VERSION

    /**
     * Reads the session scope, once per cookie, before anything that depends on
     * being the right account.
     *
     * Cheap to be wrong about and expensive to skip, so it fails open: a shell
     * that cannot be fetched or parsed leaves [scope] null and every request
     * behaves exactly as it did before. What it must never do is invent a
     * [SessionScope.dataSyncId] — see that field.
     */
    suspend fun ensureSessionScope() {
        val session = cookie ?: return
        if (scope != null) return
        scopeLock.withLock {
            if (scope != null || cookie != session) return
            runCatching { fetchSessionScope(session) }
                .onFailure { Log.w(TAG, "could not read the session scope: ${it.message}") }
                .getOrNull()
                ?.let { fresh ->
                    // A login/profile switch can happen while the shell is in
                    // flight. Never install the old cookie's answer under the
                    // new one: that is a guaranteed 401 and, worse, can credit
                    // a play to the profile that just left.
                    if (cookie != session) {
                        Log.d(TAG, "discarding a session scope from an account that is no longer active")
                        return@let
                    }
                    scope = fresh
                    channelOverride?.let { selected ->
                        if (selected.pageId != fresh.pageId || selected.dataSyncId != fresh.dataSyncId) {
                            Log.w(TAG, "server shell identity differs from selected profile; retaining override")
                        }
                    }
                    Log.d(
                        TAG,
                        "session scope: authUser=${fresh.authUser} " +
                            "pageId=${fresh.pageId ?: "none"} " +
                            "dataSyncId=${if (fresh.dataSyncId != null) "present" else "none"} " +
                            "cver=${fresh.clientVersion ?: WEB_REMIX_VERSION}",
                    )
                }
        }
    }

    /** Re-read request context once after an authenticated rejection. */
    suspend fun refreshSessionScope() {
        if (cookie == null) return
        scopeLock.withLock { scope = null }
        ensureSessionScope()
    }

    /**
     * The music.youtube.com shell, fetched with the session, for its `ytcfg`.
     *
     * Read by regex rather than by evaluating the config blob: it is one script
     * assignment among hundreds of kilobytes of app JavaScript, and the four
     * values wanted are flat strings in it. A key that moves reads as absent,
     * which is the same as not having asked.
     */
    private suspend fun fetchSessionScope(session: String): SessionScope? {
        val html = client.get("$MUSIC_ORIGIN/") {
            header("User-Agent", WEB_USER_AGENT)
            header("Accept-Language", acceptLanguageHeader)
            header("Cookie", session)
            sapisidFrom(session)?.let { header("Authorization", sapisidHash(it)) }
        }.bodyAsText()

        // The one value that must not be guessed. A shell that says it is
        // signed out either has a dead cookie or was served to nobody in
        // particular; either way its DATASYNC_ID belongs to no account, and
        // sending it would 401 every request in the app.
        val signedIn = CONFIG_LOGGED_IN.find(html)?.groupValues?.get(1) == "true"
        val clientVersion = CONFIG_CLIENT_VERSION.find(html)?.groupValues?.get(1)
        if (!signedIn) {
            Log.w(TAG, "music.youtube.com served a signed-out shell; not scoping requests")
            // Still worth the client version — that part is true either way.
            return clientVersion?.let { SessionScope(null, null, "0", it) }
        }

        val pageId = CONFIG_PAGE_ID.find(html)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
        val dataSyncId = pageId ?: normalizeDataSyncId(
            CONFIG_DATASYNC_ID.find(html)?.groupValues?.get(1),
        )
        val authUser = CONFIG_SESSION_INDEX.find(html)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }

        // The shell's own visitor id, which is bound to this session. Strictly
        // better than the anonymous one [fetchVisitorData] mints: the stats
        // pings are attributed against the visitor the player response was
        // issued to, so a signed-in play reported under an anonymous id is a
        // play reported about nobody.
        CONFIG_VISITOR_DATA.find(html)?.groupValues?.get(1)
            ?.takeIf { it.isNotBlank() }
            ?.let {
                visitorData = it
                visitorDataIsSessionBound = true
            }

        return SessionScope(dataSyncId, pageId, authUser ?: "0", clientVersion)
    }

    private val CONFIG_LOGGED_IN = Regex(""""LOGGED_IN"\s*:\s*(true|false)""")
    private val CONFIG_DATASYNC_ID = Regex(""""DATASYNC_ID"\s*:\s*"([^"]+)"""")
    private val CONFIG_PAGE_ID = Regex(""""DELEGATED_SESSION_ID"\s*:\s*"([^"]+)"""")
    private val CONFIG_SESSION_INDEX = Regex(""""SESSION_INDEX"\s*:\s*"?(\d+)""")
    private val CONFIG_VISITOR_DATA = Regex(""""VISITOR_DATA"\s*:\s*"([^"]+)"""")
    private val CONFIG_CLIENT_VERSION = Regex(""""INNERTUBE_CLIENT_VERSION"\s*:\s*"([^"]+)"""")

    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true }

    private val client = HttpClient(OkHttp) {
        // Same OkHttp instance ExoPlayer streams through — see Http.
        engine { preconfigured = com.music.bitchord.data.Http.client }
        install(ContentNegotiation) { json(json) }
        // Without this the only bound is OkHttp's own read timeout, and the
        // failure it raises reads as "Socket timeout has expired […]
        // socket_timeout=unknown" — Ktor reporting a limit it was never told.
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 20_000
        }
        expectSuccess = true
    }

    /**
     * Runs [block], giving transport failures another go before letting them
     * reach the caller.
     *
     * A connection reset on mobile data is weather, not information: the
     * request was fine and asking again generally answers. That matters most
     * on a shared connection pool, where a socket torn down under one request
     * — an abandoned search, a network handover — surfaces as
     * "Software caused connection abort" on whichever request picked that
     * connection up next, which had nothing to do with it.
     *
     * Only transport failures. An HTTP error status is an answer, and
     * repeating the question won't change it. Cancellation isn't caught at
     * all: [delay] throws when the coroutine is cancelled, so a search the
     * user has typed past stops here instead of retrying on behalf of a query
     * nobody is waiting for.
     */
    private suspend fun <T> withRetry(attempts: Int = 3, block: suspend () -> T): T {
        var backoff = 500L
        repeat(attempts - 1) {
            try {
                return block()
            } catch (e: HttpRequestTimeoutException) {
                // Not weather, and not worth repeating. A timeout is this app's
                // own decision that the request had long enough — so trying it
                // again cannot learn anything the first attempt didn't, and the
                // cost is multiplied rather than shared: [HttpRequestTimeoutException]
                // is an [IOException], so before this branch existed every timed-out
                // `player` call was quietly attempted three times. That turned a
                // six-second ceiling into a nineteen-second one on a walk of
                // seven clients, which is worse than the unbounded call the
                // ceiling was added to prevent. Give up on this client and let
                // the caller move to the next one.
                Log.d(TAG, "not retrying, request timed out: ${e.message}")
                throw e
            } catch (e: IOException) {
                Log.d(TAG, "retrying: ${e.message}")
            }
            delay(backoff)
            backoff *= 2
        }
        return block()
    }

    // ---- Public API ---------------------------------------------------------

    /**
     * @param language an `hl` to ask in instead of the app's own — for a caller
     *   that needs YouTube's titles in one fixed language to read them, rather
     *   than to show them.
     */
    suspend fun browse(browseId: String, params: String? = null, language: String? = null): JsonObject =
        postMusic("browse", language = language) {
            put("browseId", browseId)
            params?.let { put("params", it) }
        }

    /**
     * The same page as [browse], asked as the Android Music client.
     *
     * YouTube Music only hands out its timed lyrics to the mobile clients: the
     * web client is answered with the plain `musicDescriptionShelfRenderer`,
     * while the phone gets an `elementRenderer` carrying `timedLyricsModel`.
     * The lyrics tab's own page is the only thing this is needed for, so it
     * stays a separate call rather than changing the identity of the rest.
     *
     * Anonymous on purpose: lyrics are not tied to an account, and an Android
     * client context paired with a web session's cookie is not a combination
     * Google recognises.
     */
    suspend fun browseMobile(browseId: String, params: String? = null): JsonObject =
        postMusicAnonymous(
            endpoint = "browse",
            clientId = ANDROID_MUSIC_CLIENT_ID,
            clientName = "ANDROID_MUSIC",
            clientVersion = ANDROID_MUSIC_VERSION,
        ) {
            put("browseId", browseId)
            params?.let { put("params", it) }
        }

    /**
     * The next page of a paged browse response — playlists and library feeds
     * come back roughly 100 rows at a time. YouTube Music takes the token as
     * query parameters rather than in the body, and answers with a bare
     * continuation envelope carrying the same row renderers.
     */
    suspend fun browseContinuation(token: String): JsonObject = postMusic(
        endpoint = "browse",
        // The web client passes the token in the body and the older query-string
        // form is still honoured; both are sent so either is enough.
        query = mapOf("ctoken" to token, "continuation" to token, "type" to "next"),
    ) {
        put("continuation", token)
    }

    /** Signed-in profile: display name, email/handle and avatar. */
    suspend fun accountMenu(): JsonObject = postMusic("account/account_menu") {}

    /** Fallback signed-in profile lookup via main YouTube WEB client. */
    suspend fun webAccountMenu(): JsonObject = postWeb("account/account_menu") {}

    /**
     * Every channel this session can act as, as Innertube's account switcher
     * lists them: the account's own channel first, then its brand channels.
     *
     * Each entry carries the two things a request needs to be made *as* that
     * channel — a `pageIdToken` and a `datasyncIdToken` — which is the whole
     * reason to ask rather than to reason about it. See [selectChannel].
     */
    suspend fun accountsList(): JsonObject = postMusic("account/accounts_list") {}

    /**
     * The same list from youtube.com's own switcher, as a second route.
     *
     * Worth having both. `accounts_list` is the tidier call but it is not
     * uniformly answered for every client identity, and a listener whose music
     * is on a brand channel is stuck with the wrong library until *something*
     * enumerates their channels. This endpoint is what the youtube.com avatar
     * menu itself calls, and it answers a plain signed GET.
     *
     * The body is JSON behind Google's XSSI guard — a `)]}'` line that exists
     * to make the response invalid JavaScript — so it is trimmed before parsing
     * rather than being handed to the JSON reader as-is.
     */
    suspend fun accountSwitcher(): JsonObject {
        requireSession()
        ensureSessionScope()
        val session = scope
        val text = withRetry {
            client.get("$YOUTUBE_ORIGIN/getAccountSwitcherEndpoint") {
                header("User-Agent", WEB_USER_AGENT)
                header("Accept-Language", acceptLanguageHeader)
                header("X-Origin", YOUTUBE_ORIGIN)
                header("Referer", "$YOUTUBE_ORIGIN/")
                cookie?.let { c ->
                    header("Cookie", c)
                    header("X-Goog-AuthUser", authUserFor(session))
                    sapisidFrom(c)?.let {
                        header("Authorization", sapisidHash(it, YOUTUBE_ORIGIN))
                    }
                }
            }.bodyAsText()
        }
        val body = text.substringAfter(")]}'", text).trim()
        return json.parseToJsonElement(body).jsonObject
    }

    /**
     * The watch queue that YouTube Music would play after [videoId] — the
     * "RDAMVM" radio mix. Used to keep AutoPlay going past the last track.
     */
    suspend fun next(videoId: String): JsonObject = postMusic("next") {
        put("videoId", videoId)
        put("playlistId", "RDAMVM$videoId")
        put("isAudioOnly", true)
    }

    /**
     * youtube.com's own `next` answer for [videoId], asked as the plain WEB
     * client rather than YouTube Music.
     *
     * Only for what YouTube Music's answer leaves out: the "Most replayed"
     * heat markers the Replay year story uses to start each song on its best
     * part. Same video, same timeline, but only youtube.com's watch page
     * carries the curve.
     *
     * Anonymous on purpose. No cookie, no visitor id, no account: which part
     * of a song the world replays is not something the listener's account has
     * any say in, and asking under it would put a watch-page visit on their
     * history for every song in the story. One retry rather than the usual
     * two, because a miss here only costs a clip starting at a guessed point,
     * and the answer is around half a megabyte.
     */
    suspend fun webNext(videoId: String): JsonObject = withRetry(attempts = 2) {
        client.post("$YOUTUBE_ORIGIN/youtubei/v1/next") {
            contentType(ContentType.Application.Json)
            parameter("prettyPrint", "false")
            header("User-Agent", WEB_USER_AGENT)
            header("Origin", YOUTUBE_ORIGIN)
            header("Referer", "$YOUTUBE_ORIGIN/")
            header("X-YouTube-Client-Name", WEB_CLIENT_ID)
            header("X-YouTube-Client-Version", WEB_CLIENT_VERSION)
            header("Accept-Language", acceptLanguageHeader)
            setBody(
                buildJsonObject {
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", "WEB")
                            put("clientVersion", WEB_CLIENT_VERSION)
                            put("hl", currentLanguage)
                            put("gl", currentRegion)
                        }
                    }
                    put("videoId", videoId)
                },
            )
        }.body<JsonObject>()
    }

    /** Paginates comments or related results from `youtube.com/youtubei/v1/next` (`WEB`). */
    suspend fun webNextContinuation(token: String): JsonObject =
        postWeb("next", query = mapOf("ctoken" to token, "continuation" to token)) {
            put("continuation", token)
        }

    /**
     * A watch queue started from a playlist rather than a track: a mix such as
     * My Supermix, a playlist radio (`RDAMPL…`), or an artist's Mix / Shuffle
     * button, which also carry their own seed [videoId] and [params].
     */
    suspend fun nextPlaylist(playlistId: String, videoId: String? = null, params: String? = null): JsonObject =
        postMusic("next") {
            videoId?.let { put("videoId", it) }
            put("playlistId", playlistId)
            params?.let { put("params", it) }
            put("isAudioOnly", true)
        }

    /** Timed caption transcript used as a last-resort lyrics source. */
    suspend fun transcript(videoId: String): JsonObject = postMusic("get_transcript") {
        // get_transcript expects a tiny protobuf: field 1, length, video id.
        val bytes = byteArrayOf(10, videoId.toByteArray().size.toByte()) + videoId.toByteArray()
        put("params", Base64.getEncoder().encodeToString(bytes))
    }

    /** Available closed-caption tracks for a YouTube video across ANDROID / IOS / ANDROID_VR player clients. */
    suspend fun youtubeCaptionTracks(videoId: String): List<VideoCaptionTrack> {
        data class CaptionClient(
            val name: String,
            val version: String,
            val androidSdk: Int? = null,
            val userAgent: String? = null,
        )
        val clients = listOf(
            CaptionClient("ANDROID", "20.10.38", androidSdk = 34),
            CaptionClient("IOS", "20.10.4"),
            CaptionClient("ANDROID_VR", "1.60.19", androidSdk = 32),
        )
        for (c in clients) {
            val response = runCatching {
                client.post("$YOUTUBE_ORIGIN/youtubei/v1/player") {
                    contentType(ContentType.Application.Json)
                    parameter("prettyPrint", "false")
                    header("User-Agent", c.userAgent ?: WEB_USER_AGENT)
                    header("Origin", YOUTUBE_ORIGIN)
                    header("Referer", "$YOUTUBE_ORIGIN/")
                    setBody(
                        buildJsonObject {
                            putJsonObject("context") {
                                putJsonObject("client") {
                                    put("clientName", c.name)
                                    put("clientVersion", c.version)
                                    c.androidSdk?.let { put("androidSdkVersion", it) }
                                    put("hl", currentLanguage)
                                    put("gl", currentRegion)
                                }
                            }
                            put("videoId", videoId)
                        },
                    )
                }.body<JsonObject>()
            }.getOrNull() ?: continue
            val tracks = (response["captions"] as? JsonObject)
                ?.get("playerCaptionsTracklistRenderer")?.let { it as? JsonObject }
                ?.get("captionTracks")?.let { it as? JsonArray }
                ?: continue
            val parsed = tracks.mapNotNull { entry ->
                val obj = entry as? JsonObject ?: return@mapNotNull null
                val baseUrl = (obj["baseUrl"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val lang = (obj["languageCode"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val vssId = (obj["vssId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val kind = (obj["kind"] as? JsonPrimitive)?.contentOrNull
                val nameObj = obj["name"] as? JsonObject
                val label = (nameObj?.get("simpleText") as? JsonPrimitive)?.contentOrNull
                    ?: (nameObj?.get("runs") as? JsonArray)?.joinToString("") {
                        ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
                    }?.takeIf { it.isNotBlank() }
                    ?: lang.ifBlank { "Captions" }
                VideoCaptionTrack(
                    label = label,
                    languageCode = lang,
                    vssId = vssId,
                    baseUrl = baseUrl,
                    isAutoGenerated = kind == "asr" || vssId.startsWith("a."),
                )
            }
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private const val MORPHE_ORIGINAL_AUDIO_HL = "nb"

    internal data class MorpheFormat(
        val itag: Int,
        val url: String,
        val mimeType: String,
        val bitrate: Int,
        val width: Int,
        val height: Int,
        val loudnessDb: Double?,
        val audioTrackId: String? = null,
        val audioTrackName: String? = null,
        val audioIsDefault: Boolean = false,
        val xtags: String? = null,
    ) {
        val isAudio: Boolean get() = mimeType.startsWith("audio/", ignoreCase = true)
        val isVideo: Boolean get() = mimeType.startsWith("video/", ignoreCase = true)
        val isOriginalAudio: Boolean
            get() = audioTrackId?.endsWith(".4") == true ||
                audioTrackName?.contains("original", ignoreCase = true) == true ||
                xtags?.contains("acont=original", ignoreCase = true) == true
        val isDubbedAudio: Boolean
            get() = xtags?.contains("acont=dubbed", ignoreCase = true) == true ||
                audioTrackName?.contains("dubbed", ignoreCase = true) == true
    }

    internal data class MorphePlayerResult(
        val clientName: String,
        val profileId: String,
        val userAgent: String,
        val formats: List<MorpheFormat>,
        val botCheckBlocked: Boolean,
    )

    private val morpheAudioTracksCache = java.util.concurrent.ConcurrentHashMap<String, List<AudioTrackOption>>()

    /** Fetches selectable audio tracks (original + dubbed languages) from multi-track VISIONOS player formats. */
    internal suspend fun fetchMorpheAudioTrackOptions(videoId: String): List<AudioTrackOption> {
        morpheAudioTracksCache[videoId]?.let { return it }
        val result = fetchMorphePlayerFormats(videoId, requireMultiTrack = true)
        val seen = HashSet<String>()
        val tracks = result.formats
            .asSequence()
            .filter { it.isAudio && !it.audioTrackId.isNullOrBlank() && !it.audioTrackName.isNullOrBlank() }
            .mapNotNull { fmt ->
                val id = fmt.audioTrackId ?: return@mapNotNull null
                if (!seen.add(id)) return@mapNotNull null
                AudioTrackOption(
                    trackId = id,
                    displayName = fmt.audioTrackName ?: id,
                    isOriginal = fmt.isOriginalAudio,
                    isDefault = fmt.audioIsDefault,
                )
            }
            .sortedWith(compareByDescending<AudioTrackOption> { it.isOriginal }.thenByDescending { it.isDefault }.thenBy { it.displayName })
            .toList()
        if (tracks.isNotEmpty()) {
            if (morpheAudioTracksCache.size >= 32) morpheAudioTracksCache.clear()
            morpheAudioTracksCache[videoId] = tracks
        }
        return tracks
    }

    /**
     * Fetches direct non-SABR player formats using client profiles verified by Morphe
     * (`ANDROID_VR_DASH`, `ANDROID_XR_DASH`, `VISIONOS_1_02`, `VISIONOS_1_03`), rotating
     * anonymous visitorData cleanly if YouTube places an anonymous visitor id in A/B attestation.
     */
    internal suspend fun fetchMorphePlayerFormats(
        videoId: String,
        skipProfiles: Set<String> = emptySet(),
        requireMultiTrack: Boolean = false,
    ): MorphePlayerResult {
        data class MorpheClient(
            val profileId: String,
            val clientName: String,
            val clientId: String,
            val version: String,
            val deviceMake: String,
            val deviceModel: String,
            val osName: String,
            val osVersion: String,
            val androidSdk: Int?,
            val userAgent: String,
            val supportsLogin: Boolean,
        )
        // Mirror Morphe YouTube defaults: keep VISIONOS (no login/VR-auth issues) ahead of
        // ANDROID_VR/XR DASH clients, which Morphe disables by default due to un-authenticated refusals.
        val clients = listOf(
            MorpheClient(
                profileId = "MORPHE:VISIONOS_1_02",
                clientName = "VISIONOS",
                clientId = "101",
                version = "1.02",
                deviceMake = "Apple",
                deviceModel = "RealityDevice14,1",
                osName = "visionOS",
                osVersion = "26.6.1",
                androidSdk = null,
                userAgent = "com.google.visionosyoutube/1.02 (RealityDevice14,1; U; CPU visionOS 26_6_1 like Mac OS X; en_US) gzip",
                supportsLogin = false,
            ),
            MorpheClient(
                profileId = "MORPHE:VISIONOS_1_06",
                clientName = "VISIONOS",
                clientId = "101",
                version = "1.06",
                deviceMake = "Apple",
                deviceModel = "RealityDevice14,1",
                osName = "visionOS",
                osVersion = "27.2",
                androidSdk = null,
                userAgent = "com.google.visionosyoutube/1.06 (RealityDevice14,1; U; CPU visionOS 27_2 like Mac OS X; en_US) gzip",
                supportsLogin = false,
            ),
            MorpheClient(
                profileId = "MORPHE:VISIONOS_1_03",
                clientName = "VISIONOS",
                clientId = "101",
                version = "1.03",
                deviceMake = "Apple",
                deviceModel = "RealityDevice17,1",
                osName = "visionOS",
                osVersion = "26.6.1",
                androidSdk = null,
                userAgent = "com.google.visionosyoutube/1.03 (RealityDevice17,1; U; CPU visionOS 26_6_1 like Mac OS X; en_US) gzip",
                supportsLogin = false,
            ),
            MorpheClient(
                profileId = "MORPHE:ANDROID_VR_DASH",
                clientName = "ANDROID_VR",
                clientId = "28",
                version = "1.64.34",
                deviceMake = "Pico",
                deviceModel = "A8110",
                osName = "Android",
                osVersion = "10",
                androidSdk = 29,
                userAgent = "com.google.android.apps.youtube.vr.pico/1.64.34 (Linux; U; Android 10; en_US; A8110 Build/5.13.7) gzip",
                supportsLogin = true,
            ),
            MorpheClient(
                profileId = "MORPHE:ANDROID_XR_DASH",
                clientName = "ANDROID_VR",
                clientId = "28",
                version = "1.69.27",
                deviceMake = "Samsung",
                deviceModel = "SM-I610",
                osName = "Android",
                osVersion = "14",
                androidSdk = 34,
                userAgent = "com.google.android.apps.youtube.xr/1.69.27 (Linux; U; Android 14; en_US; SM-I610 Build/UML1.250710.002.A1) gzip",
                supportsLogin = true,
            ),
        )
        data class MorpheAttempt(
            val result: MorphePlayerResult? = null,
            val loginRequired: Boolean = false,
            val botBlocked: Boolean = false,
        )

        var sawBotBlock = false
        var refreshedVisitor = false
        var sawAnonymousLoginRequired = false

        suspend fun tryRequest(c: MorpheClient, useAuth: Boolean): MorpheAttempt {
            val maxVisitorTries = if (useAuth || refreshedVisitor) 1 else 2
            var activeVisitor = ensureVisitorData(refresh = false)
            var lastLoginRequired = false
            var lastBotBlocked = false
            repeat(maxVisitorTries) { attempt ->
                if (attempt > 0) {
                    refreshedVisitor = true
                    activeVisitor = ensureVisitorData(refresh = true)
                }
                val activeCookie = cookie?.takeIf { useAuth && c.supportsLogin }
                val auth = activeCookie?.let(::sapisidFrom)?.let { sapisidHash(it, YOUTUBE_ORIGIN) }
                val response = runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(4_500L) {
                        client.post("https://youtubei.googleapis.com/youtubei/v1/player") {
                            contentType(ContentType.Application.Json)
                            parameter("prettyPrint", "false")
                            header("User-Agent", c.userAgent)
                            header("X-YouTube-Client-Name", c.clientId)
                            header("X-YouTube-Client-Version", c.version)
                            header("Origin", YOUTUBE_ORIGIN)
                            header("Referer", "$YOUTUBE_ORIGIN/")
                            activeVisitor?.let { header("X-Goog-Visitor-Id", it) }
                            if (activeCookie != null && auth != null) {
                                header("Cookie", activeCookie)
                                header("Authorization", auth)
                                header("X-Origin", YOUTUBE_ORIGIN)
                            }
                            setBody(
                                buildJsonObject {
                                    putJsonObject("context") {
                                        putJsonObject("client") {
                                            put("clientName", c.clientName)
                                            put("clientVersion", c.version)
                                            put("deviceMake", c.deviceMake)
                                            put("deviceModel", c.deviceModel)
                                            put("osName", c.osName)
                                            put("osVersion", c.osVersion)
                                            c.androidSdk?.let { put("androidSdkVersion", it) }
                                            activeVisitor?.let { put("visitorData", it) }
                                            // Per Morphe ForceOriginalAudioPatch: requesting un-dubbed hl="nb"
                                            // avoids YouTube's auto-dubbing on single-track player clients.
                                            put("hl", MORPHE_ORIGINAL_AUDIO_HL)
                                            put("gl", currentRegion)
                                        }
                                    }
                                    put("contentCheckOk", true)
                                    put("racyCheckOk", true)
                                    put("videoId", videoId)
                                },
                            )
                        }.body<JsonObject>()
                    }
                }.getOrNull() ?: return@repeat

                val playability = response["playabilityStatus"] as? JsonObject
                val status = (playability?.get("status") as? JsonPrimitive)?.contentOrNull.orEmpty()
                val reason = (playability?.get("reason") as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (status.equals("LOGIN_REQUIRED", ignoreCase = true)) {
                    lastLoginRequired = true
                    if (reason.contains("bot", ignoreCase = true)) {
                        lastBotBlocked = true
                        sawBotBlock = true
                    }
                    // Signed-in accounts waiting on bot/age gate shouldn't burn an extra anonymous visitor retry.
                    if (cookie != null) return MorpheAttempt(loginRequired = true, botBlocked = lastBotBlocked)
                }
                if (!status.equals("OK", ignoreCase = true)) return@repeat

                val streamingData = response["streamingData"] as? JsonObject ?: return@repeat
                val rawFormats = buildList {
                    (streamingData["adaptiveFormats"] as? JsonArray)?.let { addAll(it) }
                    (streamingData["formats"] as? JsonArray)?.let { addAll(it) }
                }
                val loudness = ((response["playerConfig"] as? JsonObject)
                    ?.get("audioConfig") as? JsonObject)
                    ?.get("loudnessDb")?.let { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() }
                val parsed = rawFormats.mapNotNull { entry ->
                    val obj = entry as? JsonObject ?: return@mapNotNull null
                    val url = (obj["url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val mime = (obj["mimeType"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    if (mime.isBlank()) return@mapNotNull null
                    val audioTrackObj = obj["audioTrack"] as? JsonObject
                    MorpheFormat(
                        itag = (obj["itag"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                        url = url,
                        mimeType = mime,
                        bitrate = (obj["bitrate"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                        width = (obj["width"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                        height = (obj["height"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                        loudnessDb = (obj["loudnessDb"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: loudness,
                        audioTrackId = (audioTrackObj?.get("id") as? JsonPrimitive)?.contentOrNull,
                        audioTrackName = (audioTrackObj?.get("displayName") as? JsonPrimitive)?.contentOrNull,
                        audioIsDefault = (audioTrackObj?.get("audioIsDefault") as? JsonPrimitive)?.contentOrNull
                            ?.toBooleanStrictOrNull() ?: false,
                        xtags = (obj["xtags"] as? JsonPrimitive)?.contentOrNull,
                    )
                }
                if (parsed.isNotEmpty()) {
                    return MorpheAttempt(
                        result = MorphePlayerResult(
                            clientName = c.clientName,
                            profileId = c.profileId,
                            userAgent = c.userAgent,
                            formats = parsed,
                            botCheckBlocked = false,
                        ),
                    )
                }
            }
            return MorpheAttempt(loginRequired = lastLoginRequired, botBlocked = lastBotBlocked)
        }

        val activeClients = clients.filterNot { it.profileId in skipProfiles }
            .let { list -> if (requireMultiTrack) list.filter { it.clientName == "VISIONOS" } else list }
        // Pass 1: unauthenticated + hl="nb" so YouTube does not apply account-language auto-dubs.
        var multiTrackCheckedAfterLoginGate = false
        for (c in activeClients) {
            if (sawAnonymousLoginRequired && cookie != null) {
                if (c.clientName != "VISIONOS" || multiTrackCheckedAfterLoginGate) continue
                multiTrackCheckedAfterLoginGate = true
            }
            val attempt = tryRequest(c, useAuth = false)
            attempt.result?.let { return it }
            if (attempt.loginRequired) sawAnonymousLoginRequired = true
        }
        // Pass 2: if anonymous clients were gated and user is signed in, retry auth clients with hl="nb".
        if (cookie != null) {
            for (c in activeClients.filter { it.supportsLogin }) {
                tryRequest(c, useAuth = true).result?.let { return it }
            }
        }
        return MorphePlayerResult(
            clientName = "",
            profileId = "",
            userAgent = "",
            formats = emptyList(),
            botCheckBlocked = sawBotBlock,
        )
    }

    /** Downloads and parses YouTube `timedtext` XML (`srv3` `<p t d>` or `<text start dur>`) cues. */
    suspend fun fetchCaptionCues(baseUrl: String): List<VideoCaptionCue> {
        val url = if ("fmt=" in baseUrl) baseUrl else "$baseUrl&fmt=srv3"
        val xml = withRetry(attempts = 2) { client.get(url).bodyAsText() }
        val srv3 = Regex("""<p\s+[^>]*t="(\d+)"[^>]*d="(\d+)"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
        val cues = srv3.findAll(xml).mapNotNull { match ->
            val startMs = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val durMs = match.groupValues[2].toLongOrNull()?.coerceAtLeast(250L) ?: 2_000L
            val text = decodeCaptionXmlText(match.groupValues[3])
            text.takeIf { it.isNotEmpty() }?.let { VideoCaptionCue(startMs, startMs + durMs, it) }
        }.toList()
        if (cues.isNotEmpty()) return cues.sortedBy { it.startMs }
        val srv1 = Regex("""<text\s+[^>]*start="([0-9.]+)"[^>]*(?:dur="([0-9.]+)")?[^>]*>(.*?)</text>""", RegexOption.DOT_MATCHES_ALL)
        return srv1.findAll(xml).mapNotNull { match ->
            val startMs = ((match.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null) * 1000.0).toLong()
            val durMs = ((match.groupValues[2].toDoubleOrNull() ?: 2.0) * 1000.0).toLong().coerceAtLeast(250L)
            val text = decodeCaptionXmlText(match.groupValues[3])
            text.takeIf { it.isNotEmpty() }?.let { VideoCaptionCue(startMs, startMs + durMs, it) }
        }.sortedBy { it.startMs }.toList()
    }

    private fun decodeCaptionXmlText(raw: String): String = raw
        .replace(Regex("""<br\s*/?>"""), "\n")
        .replace(Regex("""<[^>]+>"""), "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("""&#(\d+);""")) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
        }
        .replace(Regex("""[ \t]+\n"""), "\n")
        .trim()

    suspend fun search(query: String, params: String? = null, anonymous: Boolean = true): JsonObject =
        if (anonymous) {
            postMusicAnonymous("search", region = searchRegion) {
                put("query", query)
                params?.let { put("params", it) }
            }
        } else {
            postMusic("search", region = searchRegion) {
                put("query", query)
                params?.let { put("params", it) }
            }
        }

    /**
     * Regular YouTube browse (`FEwhat_to_watch`, `FEsubscriptions`, channel pages)
     * using the plain WEB client, authenticated when signed in.
     */
    suspend fun webBrowse(browseId: String, params: String? = null): JsonObject =
        postWeb("browse") {
            put("browseId", browseId)
            params?.let { put("params", it) }
        }

    suspend fun webBrowseContinuation(token: String): JsonObject =
        postWeb("browse", query = mapOf("ctoken" to token, "continuation" to token)) {
            put("continuation", token)
        }

    /** Regular YouTube video search via the plain WEB client. */
    suspend fun webSearch(query: String, params: String? = null, anonymous: Boolean = false): JsonObject =
        postWeb("search", anonymous = anonymous, region = searchRegion) {
            put("query", query)
            params?.let { put("params", it) }
        }

    /** Regular YouTube Shorts sequence feed via the plain WEB client (`reel/reel_watch_sequence`). */
    suspend fun webReelSequence(
        sequenceParams: String = "CA8%3D",
        continuation: String? = null,
    ): JsonObject = postWeb("reel/reel_watch_sequence") {
        if (continuation.isNullOrBlank()) {
            put("sequenceParams", sequenceParams)
        } else {
            put("continuation", continuation)
        }
    }

    /** Metadata and overlay for a single Short (`reel/reel_item_watch`). */
    suspend fun webReelItemWatch(
        videoId: String,
        playerParams: String? = null,
    ): JsonObject = postWeb("reel/reel_item_watch") {
        putJsonObject("playerRequest") {
            put("videoId", videoId)
            playerParams?.let { put("params", it) }
        }
        put("disablePlayerResponse", true)
    }

    suspend fun webSearchContinuation(token: String): JsonObject =
        postWeb("search", query = mapOf("ctoken" to token, "continuation" to token), region = searchRegion) {
            put("continuation", token)
        }

    private suspend fun postWeb(
        endpoint: String,
        anonymous: Boolean = false,
        query: Map<String, String> = emptyMap(),
        region: String? = currentRegion,
        bodyExtras: JsonObjectBuilder.() -> Unit,
    ): JsonObject {
        val session = if (anonymous) null else scope
        val activeCookie = if (anonymous) null else cookie
        val hl = currentLanguage
        val response = withRetry {
            client.post("$YOUTUBE_ORIGIN/youtubei/v1/$endpoint") {
                contentType(ContentType.Application.Json)
                parameter("prettyPrint", "false")
                parameter("hl", hl)
                query.forEach { (k, v) -> parameter(k, v) }
                header("User-Agent", WEB_USER_AGENT)
                header("Accept-Language", acceptLanguageHeader)
                header("X-Origin", YOUTUBE_ORIGIN)
                header("Origin", YOUTUBE_ORIGIN)
                header("Referer", "$YOUTUBE_ORIGIN/")
                header("X-YouTube-Client-Name", WEB_CLIENT_ID)
                header("X-YouTube-Client-Version", WEB_CLIENT_VERSION)
                visitorData?.let { header("X-Goog-Visitor-Id", it) }
                activeCookie?.let { c ->
                    header("Cookie", c)
                    header("X-Goog-AuthUser", authUserFor(session))
                    pageIdFor(session)?.let { header("X-Goog-PageId", it) }
                    sapisidFrom(c)?.let { header("Authorization", sapisidHash(it, YOUTUBE_ORIGIN)) }
                }
                setBody(
                    buildJsonObject {
                        putJsonObject("context") {
                            putJsonObject("client") {
                                put("clientName", "WEB")
                                put("clientVersion", WEB_CLIENT_VERSION)
                                put("hl", hl)
                                region?.let { put("gl", it) }
                                visitorData?.let { put("visitorData", it) }
                            }
                            putJsonObject("user") {
                                put("lockedSafetyMode", false)
                                if (!anonymous) dataSyncIdFor(session)?.let { put("onBehalfOfUser", it) }
                            }
                            putJsonObject("request") { put("useSsl", true) }
                        }
                        bodyExtras()
                    },
                )
            }.body<JsonObject>()
        }
        if (visitorData == null) {
            visitorData = response["responseContext"]?.jsonObject
                ?.get("visitorData")?.jsonPrimitive?.content
        }
        return response
    }

    /**
     * The next page of a filtered search result. */
    suspend fun searchContinuation(token: String): JsonObject = postMusic(
        endpoint = "search",
        query = mapOf("ctoken" to token, "continuation" to token, "type" to "next"),
        region = searchRegion,
    ) {
        put("continuation", token)
    }

    /**
     * The typeahead list YouTube Music's own search box shows for a
     * half-typed query — query strings, not results.
     *
     * A different endpoint from [search] rather than a cheap mode of it, and
     * far cheaper than one: the response is a few hundred bytes of text with
     * no shelves, thumbnails or playback endpoints in it, which is what makes
     * it affordable per keystroke where a search is not.
     */
    suspend fun searchSuggestions(input: String): JsonObject =
        postMusic("music/get_search_suggestions", region = searchRegion) {
            put("input", input)
        }

    /**
     * YouTube (non-music) autocomplete completions via Google's `ds=yt` suggest
     * endpoint, returning query completions tailored to regular YouTube search.
     */
    suspend fun youtubeSearchSuggestions(input: String): List<String> {
        if (input.isBlank()) return emptyList()
        val body = withRetry {
            client.get("https://suggestqueries.google.com/complete/search") {
                parameter("client", "firefox")
                parameter("ds", "yt")
                parameter("hl", currentLanguage)
                searchRegion?.let { parameter("gl", it) }
                parameter("q", input)
            }.bodyAsText()
        }
        val root = Json.parseToJsonElement(body) as? JsonArray ?: return emptyList()
        val items = root.getOrNull(1) as? JsonArray ?: return emptyList()
        return items.mapNotNull { element ->
            (element as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }.distinct()
    }

    /**
     * Live media results for the typeahead phase — same shape as [search] but
     * deliberately unauthenticated so YouTube Music does not log each debounced
     * keystroke to the account's server-side search history.
     *
     * The regular [search] endpoint records every call against the signed-in
     * account, which turns a slow typist's intermediate queries ("P", "Pe",
     * "Perf…") into polluting history entries.  By omitting the session cookie
     * here we still get full search results (tracks, artists, albums) but they
     * land as anonymous lookups that don't touch the user's account history.
     */
    suspend fun searchTypeahead(query: String): JsonObject =
        postMusicAnonymous("search", region = searchRegion) {
            put("query", query)
        }

    /** The stats endpoints a player response nominates for one playback. */
    data class PlaybackTracking(
        val playbackUrl: String,
        val watchtimeUrl: String?,
        /** The ad-tracking ping real clients fire a few seconds in. */
        val atrUrl: String?,
        /** How far in [atrUrl] is due, per the response's own schedule. */
        val atrAfterSeconds: Long,
        /** True when [postWeb] issued the tracking block (regular YouTube videos / Shorts). */
        val useWebOrigin: Boolean = false,
    )

    /**
     * Player response fetched *with* the session cookie, purely to read back
     * `playbackTracking` — [player] deliberately skips auth so its device
     * clients are answered at all, so it never sees this block. Null for
     * guests: there's no account history to update.
     *
     * [signatureTimestamp] is not optional in practice, and that is the bug
     * this whole file was reported for.
     *
     * WEB_REMIX is a browser identity, and a browser proves it is running
     * YouTube's current player by quoting that player's timestamp. Without one
     * — or with a stale one — Google does not refuse the request in any way a
     * caller would notice: it answers HTTP 200, `playabilityStatus` `UNPLAYABLE`,
     * reason "Video unavailable", subreason "The page needs to be reloaded",
     * and simply omits `playbackTracking` entirely. So every play registration
     * this app made returned null here, logged one line, and stopped. No ping
     * was ever sent; no history was ever written. Nothing failed loudly enough
     * to notice, which is why it read as working.
     *
     * It is the *only* gate. Verified against the live endpoint: with a current
     * timestamp and nothing else — no visitor id, no referer, no
     * `html5Preference` — the block comes back. With every one of those and a
     * timestamp one revision old, it does not.
     */
    suspend fun playbackTracking(videoId: String, signatureTimestamp: Int?): PlaybackTracking? {
        if (cookie == null) return null
        ensureSessionScope()
        val musicResponse = runCatching {
            postMusic("player") {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") {
                        put("html5Preference", "HTML5_PREF_WANTS")
                        put("referer", "$MUSIC_ORIGIN/watch?v=$videoId")
                        signatureTimestamp?.let { put("signatureTimestamp", it) }
                    }
                }
            }
        }.getOrNull()
        val musicTracking = musicResponse?.get("playbackTracking") as? JsonObject
        val musicPlaybackUrl = musicTracking?.trackingUrl("videostatsPlaybackUrl")
        if (musicTracking != null && musicPlaybackUrl != null) {
            return PlaybackTracking(
                playbackUrl = musicPlaybackUrl,
                watchtimeUrl = musicTracking.trackingUrl("videostatsWatchtimeUrl"),
                atrUrl = musicTracking.trackingUrl("atrUrl"),
                atrAfterSeconds = musicTracking["atrUrl"]?.jsonObject
                    ?.get("elapsedMediaTimeSeconds")?.jsonPrimitive?.contentOrNull
                    ?.toLongOrNull() ?: DEFAULT_ATR_SECONDS,
                useWebOrigin = false,
            )
        }

        // Regular YouTube videos and Shorts often omit tracking on WEB_REMIX; ask WEB player directly.
        val webResponse = runCatching {
            postWeb("player") {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") {
                        put("html5Preference", "HTML5_PREF_WANTS")
                        put("referer", "$YOUTUBE_ORIGIN/watch?v=$videoId")
                        signatureTimestamp?.let { put("signatureTimestamp", it) }
                    }
                }
            }
        }.getOrNull()
        val webTracking = webResponse?.get("playbackTracking") as? JsonObject
        val webPlaybackUrl = webTracking?.trackingUrl("videostatsPlaybackUrl")
        if (webTracking == null || webPlaybackUrl == null) {
            val playability = (webResponse ?: musicResponse)?.get("playabilityStatus")?.jsonObject
            Log.w(
                TAG,
                "player response has no playbackTracking for $videoId " +
                    "(status=${playability?.get("status")?.jsonPrimitive?.content}, " +
                    "reason=${playability?.get("reason")?.jsonPrimitive?.content}, " +
                    "sts=${signatureTimestamp ?: "none"})",
            )
            return null
        }
        return PlaybackTracking(
            playbackUrl = webPlaybackUrl,
            watchtimeUrl = webTracking.trackingUrl("videostatsWatchtimeUrl"),
            atrUrl = webTracking.trackingUrl("atrUrl"),
            atrAfterSeconds = webTracking["atrUrl"]?.jsonObject
                ?.get("elapsedMediaTimeSeconds")?.jsonPrimitive?.contentOrNull
                ?.toLongOrNull() ?: DEFAULT_ATR_SECONDS,
            useWebOrigin = true,
        )
    }

    /** What YouTube Music itself schedules `atr` for, when it doesn't say. */
    private const val DEFAULT_ATR_SECONDS = 5L

    private fun JsonObject.trackingUrl(key: String): String? =
        this[key]?.jsonObject?.get("baseUrl")?.jsonPrimitive?.content

    /**
     * The "playback started" ping real YouTube Music clients send once a track
     * becomes audible. This is what creates the history entry the home feed
     * feeds off. [cpn] is the client-playback-nonce identifying this one play:
     * it must be the same value used for every [pingWatchtime] that follows.
     *
     * No `el` here. The base URL already carries `el=detailpage` — Google puts
     * it there — and a repeated query parameter is not a stronger statement of
     * the same thing, it is an ambiguous request whose resolution is Google's
     * to decide.
     */
    suspend fun pingPlayback(baseUrl: String, cpn: String, useWebOrigin: Boolean = false) =
        pingStats(baseUrl, cpn, useWebOrigin) {}

    suspend fun pingWatchtime(
        baseUrl: String,
        cpn: String,
        seconds: Long,
        final: Boolean = false,
        useWebOrigin: Boolean = false,
    ) =
        pingStats(baseUrl, cpn, useWebOrigin) {
            parameter("st", "0")
            parameter("et", seconds.toString())
            // Where the playhead is, as distinct from how much was watched.
            // The web client sends both and they are not redundant: `et` bounds
            // a segment, `cmt` is a position.
            parameter("cmt", seconds.toString())
            parameter("state", if (final) "paused" else "playing")
            if (final) parameter("final", "1")
        }

    suspend fun pingAtr(baseUrl: String, cpn: String, useWebOrigin: Boolean = false): Int {
        // Playback can outlive the Activity that restored the session. Ensure
        // the selected profile's headers exist before this first history ping.
        if (cookie != null) ensureSessionScope()
        val session = scope
        return client.get(baseUrl) {
            parameter("cpn", cpn)
            statsHeaders(session, useWebOrigin)
        }.status.value
    }

    /** Shared shape of the s.youtube.com stats pings, including session auth. */
    private suspend fun pingStats(
        baseUrl: String,
        cpn: String,
        useWebOrigin: Boolean = false,
        extras: HttpRequestBuilder.() -> Unit,
    ): Int {
        if (cookie != null) ensureSessionScope()
        val session = scope
        return client.get(baseUrl) {
            parameter("ver", "2")
            parameter("c", if (useWebOrigin) "WEB" else "WEB_REMIX")
            parameter("cver", if (useWebOrigin) WEB_CLIENT_VERSION else webRemixVersion)
            parameter("cpn", cpn)
            // What the web client says about itself. Cheap, and the pings are
            // weighted by how much they look like a real session.
            parameter("cplayer", "UNIPLAYER")
            parameter("cbr", "Chrome")
            parameter("cbrver", "141.0.0.0")
            parameter("cos", "Windows")
            parameter("cosver", "10.0")
            parameter("hl", currentLanguage.replace('-', '_'))
            parameter("cr", currentRegion)
            extras()
            statsHeaders(session, useWebOrigin)
        }.status.value
    }

    /**
     * The three headers the tracking block asks for by name — `USER_AUTH`,
     * `VISITOR_ID` and `PLUS_PAGE_ID`. Google lists them per ping URL in the
     * player response; sending fewer is what makes a ping land somewhere other
     * than the listener's own history.
     */
    private fun HttpRequestBuilder.statsHeaders(session: SessionScope?, useWebOrigin: Boolean = false) {
        val origin = if (useWebOrigin) YOUTUBE_ORIGIN else MUSIC_ORIGIN
        header("X-Origin", origin)
        header("Origin", origin)
        header("Referer", "$origin/")
        header("User-Agent", WEB_USER_AGENT)
        visitorData?.let { header("X-Goog-Visitor-Id", it) }
        cookie?.let { c ->
            header("Cookie", c)
            header("X-Goog-AuthUser", authUserFor(session))
            pageIdFor(session)?.let { header("X-Goog-PageId", it) }
            sapisidFrom(c)?.let { header("Authorization", sapisidHash(it, origin)) }
        }
    }

    // ---- Writes -------------------------------------------------------------
    //
    // Everything below changes something on the account, so all of it needs
    // the session cookie [postMusic] already signs with. None of it needs a
    // new credential or a different client — the same WEB_REMIX identity that
    // reads the library is the one allowed to edit it.

    /** A write attempted without a session; the caller has a sign-in prompt to show. */
    class NotSignedInException : IllegalStateException("Sign in to YouTube Music to do that")

    private fun requireSession() {
        if (cookie == null) throw NotSignedInException()
    }

    /**
     * Thumbs up / down / neither, for [videoId].
     *
     * The response is inspected rather than discarded. Innertube answers a
     * refused write with HTTP 200 and an `error` object in the body, so the
     * status line alone will happily report a rating that never happened.
     */
    suspend fun rate(videoId: String, status: LikeStatus) {
        requireSession()
        val endpoint = when (status) {
            LikeStatus.LIKE -> "like/like"
            LikeStatus.DISLIKE -> "like/dislike"
            LikeStatus.INDIFFERENT -> "like/removelike"
        }
        val response = postMusic(endpoint) {
            putJsonObject("target") { put("videoId", videoId) }
        }
        response["error"]?.let { error ->
            val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            error("YouTube Music refused the rating: ${message ?: error}")
        }
        // YouTube states what it did in the toast it would have shown. Worth
        // keeping: a rating it declines to act on still answers 200, and this
        // one line is the difference between "the call was made" and "the
        // call did something".
        Log.d(TAG, "$endpoint $videoId -> ${findString(response, "text") ?: "no confirmation"}")
    }

    /**
     * Saves an album or playlist to the library, or takes it back out.
     *
     * The same endpoints [rate] uses, aimed at a playlist instead of a video:
     * YouTube has no separate "save" verb for a release — a saved album *is* a
     * liked one, which is why the Library tab's Albums and Playlists shelves and
     * the account's likes are the same list. [playlistId] is the id the page
     * itself named, not its browse id; see
     * [com.music.bitchord.data.model.LibraryState].
     *
     * No dislike half, unlike [rate]: nothing in YouTube Music reads a disliked
     * release, so the only two states worth expressing are saved and not.
     */
    suspend fun ratePlaylist(playlistId: String, saved: Boolean) {
        requireSession()
        val endpoint = if (saved) "like/like" else "like/removelike"
        val response = postMusic(endpoint) {
            putJsonObject("target") { put("playlistId", playlistId) }
        }
        // As in [rate]: a refusal arrives as HTTP 200 with an error in the body.
        response["error"]?.let { error ->
            val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            error("YouTube Music refused the change: ${message ?: error}")
        }
        Log.d(TAG, "$endpoint $playlistId -> ${findString(response, "text") ?: "no confirmation"}")
    }

    /**
     * Subscribes to an artist's channel, or unsubscribes from it.
     *
     * Not one of the `like/…` endpoints: a subscription is a YouTube-wide
     * relationship rather than a Music one, and it is addressed by channel id —
     * the `UC…` the artist page is served under. See
     * [com.music.bitchord.data.model.SubscriptionState].
     *
     * As in [rate], the body is read rather than the status line: Innertube
     * answers a refused write with HTTP 200 and an `error` object.
     */
    suspend fun setSubscribed(channelId: String, subscribed: Boolean) {
        requireSession()
        val endpoint = if (subscribed) "subscription/subscribe" else "subscription/unsubscribe"
        val response = postWeb(endpoint) {
            putJsonArray("channelIds") { add(channelId) }
        }
        response["error"]?.let { error ->
            val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            error("YouTube refused the change: ${message ?: error}")
        }
        Log.d(TAG, "$endpoint $channelId -> ${findString(response, "text") ?: "no confirmation"}")
    }

    /**
     * Adds or removes a track from the library, using a token minted by
     * YouTube for exactly that transition — see [com.music.bitchord.data.model.SongMenu].
     * There is no video-id form of this call; the token *is* the request.
     */
    suspend fun sendFeedback(token: String) {
        requireSession()
        postMusic("feedback") {
            putJsonArray("feedbackTokens") { add(token) }
        }
    }

    /**
     * Creates a playlist and returns its id.
     *
     * [videoIds] seeds it in the same request, which is what "add to a new
     * playlist" is: one round trip rather than a create followed by an edit
     * that could half-succeed.
     */
    suspend fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        description: String? = null,
        videoIds: List<String> = emptyList(),
    ): String {
        requireSession()
        val response = postMusic("playlist/create") {
            put("title", title)
            put("description", description.orEmpty())
            put("privacyStatus", privacy.apiValue)
            if (videoIds.isNotEmpty()) {
                putJsonArray("videoIds") { videoIds.forEach { add(it) } }
            }
        }
        // Normally a bare top-level id; occasionally only inside the command
        // that would navigate the web client to the new page, so fall back to
        // finding it by name rather than by a path that would rot.
        return response["playlistId"]?.jsonPrimitive?.contentOrNull
            ?: findString(response, "playlistId")
            ?: error("playlist created but no id came back")
    }

    suspend fun deletePlaylist(playlistId: String) {
        requireSession()
        postMusic("playlist/delete") { put("playlistId", playlistId.removePrefix("VL")) }
    }

    /**
     * One or more edits to a playlist, applied together.
     *
     * The endpoint answers `STATUS_SUCCEEDED` rather than an HTTP error when
     * it refuses — a playlist the account merely saved rather than owns is
     * the usual reason — so the body is checked as well as the status line.
     */
    private suspend fun editPlaylist(
        playlistId: String,
        actions: JsonArrayBuilder.() -> Unit,
    ): JsonObject {
        requireSession()
        val response = postMusic("browse/edit_playlist") {
            // The edit endpoint takes the raw id; `VL` is the browse prefix.
            put("playlistId", playlistId.removePrefix("VL"))
            putJsonArray("actions", actions)
        }
        val status = response["status"]?.jsonPrimitive?.contentOrNull
        if (status != null && status != "STATUS_SUCCEEDED") {
            error("YouTube Music refused the edit ($status)")
        }
        return response
    }

    /**
     * Adds tracks to a playlist, and reports the per-entry id each one landed
     * under — video id to set-video-id, for the tracks the response named.
     *
     * Worth reading rather than discarding, because it is the only chance to
     * learn it without re-fetching the whole playlist: a set-video-id is minted
     * by this call, and it is what a later removal has to be expressed in (see
     * [removeFromPlaylist]). A row added to a playlist already on screen is
     * otherwise one the user can see but not take back out until the page is
     * reopened.
     *
     * Absences are normal and not an error — the add still happened; only the
     * id for undoing it is unknown.
     */
    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>): Map<String, String> {
        val response = editPlaylist(playlistId) {
            videoIds.forEach { videoId ->
                addJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                }
            }
        }
        return (response["playlistEditResults"] as? JsonArray)
            .orEmpty()
            .mapNotNull { result ->
                val added = (result as? JsonObject)
                    ?.get("playlistEditVideoAddedResultData") as? JsonObject
                    ?: return@mapNotNull null
                val videoId = (added["videoId"] as? JsonPrimitive)?.contentOrNull
                    ?: return@mapNotNull null
                val setVideoId = (added["setVideoId"] as? JsonPrimitive)?.contentOrNull
                    ?: return@mapNotNull null
                videoId to setVideoId
            }
            .toMap()
    }

    /**
     * Removes entries from a playlist. Keyed by set-video-id as well as video
     * id: the same track added twice is two entries, and only the pair says
     * which of them to drop.
     */
    suspend fun removeFromPlaylist(playlistId: String, entries: List<Pair<String, String>>) {
        editPlaylist(playlistId) {
            entries.forEach { (setVideoId, videoId) ->
                addJsonObject {
                    put("action", "ACTION_REMOVE_VIDEO")
                    put("setVideoId", setVideoId)
                    put("removedVideoId", videoId)
                }
            }
        }
    }

    /**
     * Rearranges a playlist, one [PlaylistMove] after another in the order
     * given — see [com.music.bitchord.data.model.playlistMoves] for building
     * them. A move with no successor goes to the end.
     */
    suspend fun movePlaylistItems(playlistId: String, moves: List<PlaylistMove>) {
        if (moves.isEmpty()) return
        editPlaylist(playlistId) {
            moves.forEach { move ->
                addJsonObject {
                    put("action", "ACTION_MOVE_VIDEO_BEFORE")
                    put("setVideoId", move.setVideoId)
                    move.before?.let { put("movedSetVideoIdSuccessor", it) }
                }
            }
        }
    }

    suspend fun renamePlaylist(playlistId: String, title: String) {
        editPlaylist(playlistId) {
            addJsonObject {
                put("action", "ACTION_SET_PLAYLIST_NAME")
                put("playlistName", title)
            }
        }
    }

    /** A fresh client-playback-nonce, identifying one play of one track. */
    fun newCpn(): String = (1..16).map { CPN_ALPHABET.random() }.joinToString("")

    private const val CPN_ALPHABET =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"

    // ---- Request plumbing ---------------------------------------------------

    private suspend fun postMusic(
        endpoint: String,
        query: Map<String, String> = emptyMap(),
        /** The context's `gl`; null sends none. */
        region: String? = currentRegion,
        /** The `hl` to ask in; the app's own language when null. */
        language: String? = null,
        bodyExtras: JsonObjectBuilder.() -> Unit,
    ): JsonObject {
        val hl = language ?: currentLanguage
        // This is the common authenticated request path: Home, Library,
        // likes, playlists, account menus and all their continuations pass
        // through it. Waiting here makes restoration process-wide rather than
        // a special case implemented by whichever screen happened to open.
        if (cookie != null) ensureSessionScope()
        val session = scope
        val clientVersion = webRemixVersion
        val response = withRetry {
            client.post("$MUSIC_BASE/$endpoint") {
                contentType(ContentType.Application.Json)
                parameter("prettyPrint", "false")
                parameter("hl", hl)
                header("Accept-Language", language ?: acceptLanguageHeader)
                query.forEach { (key, value) -> parameter(key, value) }
                header("X-Origin", MUSIC_ORIGIN)
                header("Origin", MUSIC_ORIGIN)
                header("Referer", "$MUSIC_ORIGIN/")
                // Stats pings are only honoured for a session Google recognises
                // as a real client, so identify as one here too — the visitor
                // id is minted on the first call and reused for the session.
                header("X-YouTube-Client-Name", WEB_REMIX_CLIENT_ID)
                header("X-YouTube-Client-Version", clientVersion)
                visitorData?.let { header("X-Goog-Visitor-Id", it) }
                cookie?.let { c ->
                    header("Cookie", c)
                    // Which account in the jar, and which brand channel of it.
                    // Both were fixed at "the first one" before — see
                    // [SessionScope].
                    header("X-Goog-AuthUser", authUserFor(session))
                    pageIdFor(session)?.let { header("X-Goog-PageId", it) }
                    sapisidFrom(c)?.let { header("Authorization", sapisidHash(it)) }
                }
                setBody(
                    buildJsonObject {
                        putJsonObject("context") {
                            putJsonObject("client") {
                                put("clientName", "WEB_REMIX")
                                put("clientVersion", clientVersion)
                                put("hl", hl)
                                region?.let { put("gl", it) }
                                visitorData?.let { put("visitorData", it) }
                            }
                            putJsonObject("user") {
                                put("lockedSafetyMode", false)
                                // Only ever a value read back from a shell that
                                // said it was signed in: Google answers an
                                // `onBehalfOfUser` it cannot tie to the cookie
                                // with 401, so a guess here would take the
                                // whole app down rather than just history.
                                dataSyncIdFor(session)?.let { put("onBehalfOfUser", it) }
                            }
                            putJsonObject("request") { put("useSsl", true) }
                        }
                        bodyExtras()
                    },
                )
            }.body<JsonObject>()
        }

        if (visitorData == null) {
            visitorData = response["responseContext"]?.jsonObject
                ?.get("visitorData")?.jsonPrimitive?.content
        }
        return response
    }

    /**
     * Like [postMusic] but deliberately strips the session cookie so YouTube
     * Music does not record the call against any account.
     *
     * Used for typeahead lookups where intermediate keystrokes must remain
     * anonymous — see [searchTypeahead].
     */
    private suspend fun postMusicAnonymous(
        endpoint: String,
        /** The context's `gl`; null sends none. */
        region: String? = currentRegion,
        /** Which client to ask as; the web one unless a caller needs another. */
        clientId: String = WEB_REMIX_CLIENT_ID,
        clientName: String = "WEB_REMIX",
        clientVersion: String = webRemixVersion,
        bodyExtras: JsonObjectBuilder.() -> Unit,
    ): JsonObject {
        return withRetry {
            client.post("$MUSIC_BASE/$endpoint") {
                contentType(ContentType.Application.Json)
                parameter("prettyPrint", "false")
                header("X-Origin", MUSIC_ORIGIN)
                header("Origin", MUSIC_ORIGIN)
                header("Referer", "$MUSIC_ORIGIN/")
                header("X-YouTube-Client-Name", clientId)
                header("X-YouTube-Client-Version", clientVersion)
                header("Accept-Language", acceptLanguageHeader)
                parameter("hl", currentLanguage)
                visitorData?.let { header("X-Goog-Visitor-Id", it) }
                // No Cookie / Authorization headers — anonymous request.
                setBody(
                    buildJsonObject {
                        putJsonObject("context") {
                            putJsonObject("client") {
                                put("clientName", clientName)
                                put("clientVersion", clientVersion)
                                put("hl", currentLanguage)
                                region?.let { put("gl", it) }
                                visitorData?.let { put("visitorData", it) }
                            }
                            putJsonObject("user") {
                                put("lockedSafetyMode", false)
                                // No onBehalfOfUser — no account context.
                            }
                            putJsonObject("request") { put("useSsl", true) }
                        }
                        bodyExtras()
                    },
                )
            }.body<JsonObject>()
        }
    }

    /** First string value under [key] anywhere in [element], depth-first. */
    private fun findString(element: JsonElement, key: String): String? = when (element) {
        is JsonObject -> (element[key] as? JsonPrimitive)?.contentOrNull
            ?: element.values.firstNotNullOfOrNull { findString(it, key) }
        is JsonArray -> element.firstNotNullOfOrNull { findString(it, key) }
        else -> null
    }

    /**
     * The API-signing secret out of a cookie header.
     *
     * Three names for one value, and all three have to be looked for. `SAPISID`
     * is the one everybody documents, and it is also the one a cookie jar can
     * be missing: on a third-party-cookie-partitioned or `__Host`-prefixed
     * login, Google sets only the `__Secure-` forms. Any of them signs a
     * request; the digest does not care which it came from.
     *
     * The cost of not looking was invisible and total. `AuthStore.isSignedIn`
     * tests the cookie for the *substring* `SAPISID`, which `__Secure-3PAPISID`
     * satisfies — so the app knew it was signed in, sent the cookie, and sent
     * no `Authorization` header, which Google reads as a request from nobody.
     * Every write and every history ping was silently anonymous for those
     * users, while the UI showed them signed in.
     *
     * Order matters: the plain form first because it is what Google's own
     * origin-scoped hash is documented against, then the third-party form, then
     * the first-party one.
     */
    private fun sapisidFrom(cookieHeader: String): String? {
        val jar = cookieHeader.split(';')
            .mapNotNull { entry ->
                val name = entry.substringBefore('=').trim()
                val value = entry.substringAfter('=', "").trim()
                if (name.isEmpty() || value.isEmpty()) null else name to value
            }
            .toMap()
        return SAPISID_NAMES.firstNotNullOfOrNull { jar[it] }
    }

    private val SAPISID_NAMES =
        listOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")

    private fun sapisidHash(sapisid: String, origin: String = MUSIC_ORIGIN): String {
        val timestamp = System.currentTimeMillis() / 1000
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("$timestamp $sapisid $origin".toByteArray())
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
        return "SAPISIDHASH ${timestamp}_$digest"
    }
}
