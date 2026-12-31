package com.music.bitchord.data

import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Immediate on-device watch/listen history merged with YouTube's server history.
 *
 * Keeps newly played videos, Shorts, and tracks visible immediately on opening
 * History—even when YouTube's `FEmusic_history` omits regular non-music videos,
 * before `FEhistory` finishes indexing a brand-new watch, or while signed out.
 */
object LocalWatchHistory {

    private const val MAX_ENTRIES = 100
    private val YOUTUBE_ID = Regex("""[A-Za-z0-9_-]{11}""")

    @Serializable
    private data class Entry(
        val videoId: String,
        val title: String,
        val artist: String,
        val thumbnailUrl: String,
        val durationText: String? = null,
        val artistId: String? = null,
        val isVideo: Boolean = false,
        val isShort: Boolean = false,
        val recordedAtMs: Long = 0L,
    ) {
        fun toSong(): Song = Song(
            videoId = videoId,
            title = title,
            artist = artist,
            thumbnailUrl = thumbnailUrl,
            durationText = durationText,
            artistId = artistId,
            artists = if (artist.isNotBlank()) listOf(ArtistRef(artist, artistId)) else emptyList(),
            isVideo = isVideo,
            isShort = isShort,
            feedbackToken = "local:$videoId",
        )
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Entry.serializer())
    private val entriesList = CopyOnWriteArrayList<Entry>()
    @Volatile
    private var saveHook: ((String) -> Unit)? = null
    @Volatile
    private var initialized = false

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun bindStorage(load: () -> String?, save: (String) -> Unit) {
        synchronized(this) {
            saveHook = save
            if (!initialized) {
                initialized = true
                val raw = runCatching { load() }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    runCatching { json.decodeFromString(serializer, raw) }
                        .getOrNull()
                        ?.let { loaded ->
                            entriesList.clear()
                            entriesList.addAll(loaded.take(MAX_ENTRIES))
                        }
                }
            }
        }
    }

    fun record(song: Song) {
        if (!YOUTUBE_ID.matches(song.videoId)) return
        val entry = Entry(
            videoId = song.videoId,
            title = song.title.ifBlank { "YouTube Video" },
            artist = song.artist,
            thumbnailUrl = song.thumbnailUrl?.takeIf { it.isNotBlank() }
                ?: "https://i.ytimg.com/vi/${song.videoId}/hq720.jpg",
            durationText = song.durationText,
            artistId = song.artistId,
            isVideo = song.isVideo,
            isShort = song.isShort,
            recordedAtMs = System.currentTimeMillis(),
        )
        synchronized(this) {
            entriesList.removeAll { it.videoId == song.videoId }
            entriesList.add(0, entry)
            while (entriesList.size > MAX_ENTRIES) {
                entriesList.removeAt(entriesList.lastIndex)
            }
            persistLocked()
        }
        _revision.value++
    }

    fun removeByVideoId(videoId: String) {
        synchronized(this) {
            val changed = entriesList.removeAll { it.videoId == videoId }
            if (changed) {
                persistLocked()
                _revision.value++
            }
        }
    }

    fun entries(): List<Song> = entriesList.map { it.toSong() }

    /**
     * Combines recent local plays with remote server history.
     *
     * Remote entries preserve their `feedbackToken` when already indexed;
     * recently recorded local entries (not yet in the top slice of remote, or
     * watched within the last 10 minutes ahead of server indexing) stay first.
     */
    fun mergeWithRemote(remote: List<Song>): List<Song> {
        val now = System.currentTimeMillis()
        val local = entriesList.toList()
        if (local.isEmpty()) return remote
        if (remote.isEmpty()) return local.map { it.toSong() }

        val remoteById = remote.associateBy { it.videoId }
        val result = ArrayList<Song>(local.size + remote.size)
        val seen = HashSet<String>()

        // Keep very recent local plays (<= 15m) at the top with remote feedbackToken if available.
        for (item in local) {
            if (now - item.recordedAtMs <= 15 * 60 * 1000L && seen.add(item.videoId)) {
                val match = remoteById[item.videoId]
                result += if (match != null) {
                    match.copy(
                        isVideo = item.isVideo || match.isVideo,
                        isShort = item.isShort || match.isShort,
                    )
                } else {
                    item.toSong()
                }
            }
        }
        for (r in remote) {
            if (seen.add(r.videoId)) result += r
        }
        for (item in local) {
            if (seen.add(item.videoId)) result += item.toSong()
        }
        return result
    }

    private fun persistLocked() {
        val hook = saveHook ?: return
        val payload = runCatching { json.encodeToString(serializer, entriesList.toList()) }.getOrNull() ?: return
        try { hook(payload) } catch (_: Throwable) {}
    }
}
