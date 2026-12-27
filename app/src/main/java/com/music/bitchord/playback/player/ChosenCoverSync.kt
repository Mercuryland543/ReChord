package com.music.bitchord.playback.player

import androidx.media3.common.MediaItem
import com.music.bitchord.data.SongCovers
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ArtworkContentProvider
import com.music.bitchord.playback.EXTRA_LOCAL_URI
import com.music.bitchord.playback.EXTRA_ORIGINAL_ARTWORK_URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Puts a cover picked for a song onto the queue entries already in the player, so the player,
 * notification and lock screen change at once. Entries built later get it from `toMediaItem`.
 *
 * Done on the service's own items, which still carry their stream address, so the swap never
 * restarts the song. Device files are updated by the artwork dialog instead.
 */
internal class ChosenCoverSync(private val host: TrackChangeDispatcherHost) {

    fun start() {
        host.scope.launch(Dispatchers.Main) {
            var before = AppSettings.songCovers.value
            AppSettings.songCovers.collect { after ->
                val changes = SongCovers.changes(before, after)
                before = after
                if (changes.isNotEmpty()) apply(changes)
            }
        }
    }

    private fun apply(changes: Map<String, String?>) {
        val player = host.player ?: return
        var currentChanged = false
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (item.mediaId !in changes) continue
            if (item.mediaMetadata.extras?.getString(EXTRA_LOCAL_URI) != null) continue
            val updated = item.withCover(changes[item.mediaId])
            if (index != player.currentMediaItemIndex) {
                player.replaceMediaItem(index, updated)
                continue
            }
            host.swappingMediaId = item.mediaId
            try {
                player.replaceMediaItem(index, updated)
            } finally {
                if (host.swappingMediaId == item.mediaId) host.swappingMediaId = null
            }
            currentChanged = true
        }
        if (currentChanged) host.publishWidgetState()
    }

    private fun MediaItem.withCover(url: String?): MediaItem {
        val extras = android.os.Bundle(mediaMetadata.extras ?: android.os.Bundle()).apply {
            if (url != null) putString(EXTRA_ORIGINAL_ARTWORK_URI, url) else remove(EXTRA_ORIGINAL_ARTWORK_URI)
        }
        return buildUpon().setMediaMetadata(
            mediaMetadata.buildUpon()
                .setArtworkUri(ArtworkContentProvider.proxyUriOrOriginal(url))
                .setExtras(extras)
                .build(),
        ).build()
    }
}
