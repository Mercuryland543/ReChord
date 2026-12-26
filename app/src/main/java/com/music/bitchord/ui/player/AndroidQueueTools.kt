package com.music.bitchord.ui.player

import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.playback.QueueShuffle
import com.music.bitchord.playback.queue.QueueWaitingFeed
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow

/** A tap on the queue's action bar, for whoever holds the media controller to carry out. */
internal sealed interface QueueToolCommand {
    data class CleanUp(val cleanup: QueueCleanup, val entries: List<QueueEntryIdentity>) : QueueToolCommand
    data object ToggleShuffle : QueueToolCommand
    data object AddTracks : QueueToolCommand
}

/**
 * The phone's side of the queue's action bar.
 *
 * Commands rather than callbacks: the player screen is at its size limit, and
 * the bar reaches the app without a parameter passing through it.
 */
internal object AndroidQueueTools : QueueToolsHost {
    private val _commands = MutableSharedFlow<QueueToolCommand>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val commands: SharedFlow<QueueToolCommand> = _commands.asSharedFlow()

    override val shuffleEnabled: StateFlow<Boolean> get() = QueueShuffle.enabled
    override val waiting: StateFlow<QueueWaiting> get() = QueueWaitingFeed.waiting

    override fun cleanUp(cleanup: QueueCleanup, entries: List<QueueEntryIdentity>) {
        _commands.tryEmit(QueueToolCommand.CleanUp(cleanup, entries))
    }

    override fun toggleShuffle() {
        _commands.tryEmit(QueueToolCommand.ToggleShuffle)
    }

    override fun openAddTracks() {
        _commands.tryEmit(QueueToolCommand.AddTracks)
    }
}
