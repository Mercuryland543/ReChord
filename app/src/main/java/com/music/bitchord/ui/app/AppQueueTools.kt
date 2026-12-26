package com.music.bitchord.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.QueueGenerators
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.playback.loadAutoplayTracks
import com.music.bitchord.playback.removeQueueEntriesWithUndo
import com.music.bitchord.playback.toggleShuffle
import com.music.bitchord.ui.components.AddTracksDialog
import com.music.bitchord.ui.components.AddTracksRequest
import com.music.bitchord.ui.components.BrowseTarget
import com.music.bitchord.ui.components.SongMarkDialog
import com.music.bitchord.ui.components.SongQueueActions
import com.music.bitchord.ui.player.AndroidQueueTools
import com.music.bitchord.ui.player.QueueToolCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Carries out the queue's action bar and hosts the dialogs it and the song menu open. */
@Composable
internal fun AppQueueToolsHost(shell: AppShellState, actions: AppPlaybackActions) {
    val context = LocalContext.current
    val modals = shell.chromeModals
    LaunchedEffect(actions) {
        AndroidQueueTools.commands.collect { command ->
            if (actions.refusedByHost()) return@collect
            when (command) {
                QueueToolCommand.AddTracks -> modals.showAddTracks = true
                QueueToolCommand.ToggleShuffle -> actions.controller?.toggleShuffle()
                is QueueToolCommand.CleanUp -> if (command.entries.isEmpty()) {
                    shell.showQueueNotice(context.getString(R.string.queue_nothing_to_clean))
                } else {
                    // Launched apart, so a slow player never holds up the next tap.
                    launch {
                        actions.controller?.removeQueueEntriesWithUndo(
                            command.entries,
                            dropWaiting = command.cleanup.dropsWaitingTracks,
                        )
                    }
                }
            }
        }
    }

    modals.markingSong?.let { song ->
        val marks by AppSettings.songMarks.collectAsStateWithLifecycle()
        val mark = marks[song.videoId]
        SongMarkDialog(
            song = song,
            rating = mark?.rating ?: 0,
            moods = remember(mark) { SongMood.entries.filterTo(LinkedHashSet()) { it.name in mark?.moods.orEmpty() } },
            onChange = { rating, moods -> AppSettings.setSongMark(song, rating, moods) },
            onDismiss = { modals.markingSong = null },
        )
    }

    if (modals.showAddTracks) {
        val marks by AppSettings.songMarks.collectAsStateWithLifecycle()
        val mode by AppSettings.appMode.collectAsStateWithLifecycle()
        val localOnly = mode == AppMode.LOCAL_ONLY
        AddTracksDialog(
            seed = actions.player.song,
            marks = marks,
            onPick = { request, count, next ->
                modals.showAddTracks = false
                actions.launchAddTracks(request, count, next, localOnly)
            },
            onDismiss = { modals.showAddTracks = false },
        )
    }
}

/** Finds what [request] asks for; may read the library, the listening history or the network. */
internal suspend fun songsFor(
    request: AddTracksRequest,
    seed: Song?,
    queued: List<Song>,
    count: Int,
    localOnly: Boolean,
): List<Song> = withContext(Dispatchers.Default) {
    val library = LocalLibraryIndex.songs.value
    val marks = AppSettings.songMarks.value.values
    when (request) {
        AddTracksRequest.Random -> {
            val history = if (library.isEmpty()) ListeningStats.exportAll() else emptyList()
            QueueGenerators.random(QueueGenerators.pool(library, history, localOnly), queued, count)
        }
        is AddTracksRequest.TimeRange -> QueueGenerators.timeRange(
            ListeningStats.exportAll(), library, request.from, request.to, queued, count, localOnly,
        )
        is AddTracksRequest.Mood -> QueueGenerators.mood(marks, library, request.mood, queued, count, localOnly)
        is AddTracksRequest.Rating -> QueueGenerators.rating(marks, library, request.minimum, queued, count, localOnly)
        AddTracksRequest.Similar -> {
            val song = seed ?: return@withContext emptyList()
            val local = QueueGenerators.similar(song, library, queued, count)
            if (localOnly || local.size >= count) return@withContext local
            // The device ran out of likenesses: YouTube's own station fills the rest.
            val online = loadAutoplayTracks(queued + local + song, song, count - local.size).getOrNull().orEmpty()
            QueueGenerators.fresh(local + online, queued + song, count)
        }
        AddTracksRequest.Recommended -> {
            val song = seed ?: return@withContext emptyList()
            QueueGenerators.recommended(song, ListeningStats.exportAll(), library, queued, count, localOnly)
        }
    }
}

/** The song menu's queue rows, for [song] as it is opened from the page, the player or the queue. */
internal fun songQueueActions(
    song: Song,
    shell: AppShellState,
    actions: AppPlaybackActions,
    isPlayingRow: Boolean,
    controlsLocked: Boolean,
    fromQueue: Boolean,
): SongQueueActions? {
    if (controlsLocked) return null
    val modals = shell.chromeModals
    fun queueAll(browseId: String, title: String, type: BrowseType) {
        modals.songActions = null
        actions.withBrowseSongs(BrowseTarget(browseId, title, song.artist, type = type)) { songs ->
            actions.addSongsToQueue(songs.map { it.copy(queueEntryId = null) })
        }
    }
    return SongQueueActions(
        onQueueAlbum = { id -> queueAll(id, song.albumName ?: song.title, BrowseType.ALBUM) },
        onQueueArtist = { id -> queueAll(id, song.artist, BrowseType.ARTIST) },
        onQueueFolder = LocalGroups.directoryOf(song)?.takeIf { song.isLocalDeviceFile() }?.let { dir ->
            {
                queueAll(
                    LocalGroups.directoryPageId("local:all", dir),
                    dir.substringAfterLast('/').ifEmpty { dir },
                    BrowseType.PLAYLIST,
                )
            }
        },
        onRepeatMore = if (isPlayingRow) {
            { times ->
                modals.songActions = null
                actions.playSongsNext(List(times) { song.copy(queueEntryId = null) })
            }
        } else null,
        onMark = {
            modals.songActions = null
            modals.markingSong = song
        },
        onPlayNextAgain = if (fromQueue && !isPlayingRow) {
            { modals.songActions = null; actions.playNext(song.copy(queueEntryId = null)) }
        } else null,
        onPlayLastAgain = if (fromQueue && !isPlayingRow) {
            { modals.songActions = null; actions.addToQueue(song.copy(queueEntryId = null)) }
        } else null,
    )
}
