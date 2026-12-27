package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.SongCovers
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.remote.RemoteArtworkStore
import com.music.bitchord.data.settings.AppSettings

/**
 * A drawable art URL for [song]: the cover picked for it by hand, else its own thumbnail when it has one, else the
 * embedded picture pulled out of the remote file and cached — else null.
 *
 * The extraction only ever runs for remote-library tracks with no thumbnail;
 * every other row resolves synchronously to what it already had, so this is
 * safe to call from shared components like [SongRow] that draw every library
 * in the app. Keyed on the track id, so a recycled row re-resolves instead
 * of flashing a stranger's cover.
 */
@Composable
fun rememberRemoteArtworkUrl(song: Song?): String? {
    val context = LocalContext.current
    val videoId = song?.videoId
    val covers by AppSettings.songCovers.collectAsStateWithLifecycle()
    val thumb = song?.let { SongCovers.urlFor(it, covers) ?: it.thumbnailUrl }
    var resolved by remember(videoId, thumb) {
        mutableStateOf(
            thumb?.takeIf(String::isNotBlank)
                ?: song?.takeIf(RemoteArtworkStore::isRemoteSong)?.let { RemoteArtworkStore.peekMemory(it.videoId) },
        )
    }
    LaunchedEffect(videoId, thumb) {
        if (song != null && resolved == null && RemoteArtworkStore.isRemoteSong(song)) {
            resolved = RemoteArtworkStore.resolveArt(context, song)
        }
    }
    return resolved
}

/**
 * Resolves a cover for a group of [songs] (album, artist, folder, or playlist) with
 * memory-seeded Frame-0 display and bounded sibling-track fallback across SMB/WebDAV
 * tracks when no folder cover is present.
 */
@Composable
fun rememberRemoteGroupArtworkUrl(songs: List<Song>): String? {
    if (songs.isEmpty()) return null
    val context = LocalContext.current
    val snapshot = remember(songs) { RemoteArtworkStore.inspectGroupMemory(songs) }
    var resolved by remember(songs, snapshot.coverUrl) { mutableStateOf(snapshot.coverUrl) }
    LaunchedEffect(songs, snapshot.hasRemote) {
        if (resolved == null && snapshot.hasRemote) {
            resolved = RemoteArtworkStore.resolveGroupArt(context, songs)
        }
    }
    return resolved
}
