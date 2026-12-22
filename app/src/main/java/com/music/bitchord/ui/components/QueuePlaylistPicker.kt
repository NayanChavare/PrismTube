package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.MainViewModel

/**
 * One picker transaction over a frozen queue selection. Submission removes the
 * sheet, not this host: only an acknowledged result calls [onComplete].
 */
@Composable
fun QueuePlaylistPicker(
    songs: List<Song>,
    viewModel: MainViewModel,
    onNotice: (String) -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val selected = remember { songs.toList() }
    var submitted by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }

    val cancel: () -> Unit = {
        if (!submitted && !finished) {
            finished = true
            onDismiss()
        }
    }
    val complete: (Int, Int, Int) -> Unit = { added, alreadyThere, failed ->
        if (!finished) {
            finished = true
            val base = context.getString(R.string.queue_playlist_added, added, selected.size)
            onNotice(
                if (alreadyThere == 0 && failed == 0) base else context.getString(
                    R.string.queue_playlist_partial, base, 0, alreadyThere, failed,
                ),
            )
            onComplete()
        }
    }

    LaunchedEffect(Unit) {
        if (selected.isEmpty()) cancel() else viewModel.loadPlaylists()
    }
    if (submitted || finished || selected.isEmpty()) return

    val choices by viewModel.playlists.collectAsStateWithLifecycle()
    val loading by viewModel.playlistsLoading.collectAsStateWithLifecycle()

    PlaylistPickerSheet(
        playlists = choices,
        loading = loading,
        songs = selected,
        offline = false,
        onDismiss = cancel,
        onAdd = { picked ->
            if (!submitted && !finished) {
                submitted = true
                viewModel.addSongsToPlaylists(picked, selected, complete)
            }
        },
        onCreate = { title, privacy ->
            if (!submitted && !finished) {
                submitted = true
                viewModel.createPlaylist(title, privacy, selected, complete)
            }
        },
    )
}
