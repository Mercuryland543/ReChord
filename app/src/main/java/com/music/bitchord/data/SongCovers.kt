package com.music.bitchord.data

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import kotlinx.serialization.Serializable

/** A cover picked by hand for one song. [original] is what the song showed before, for the way back. */
@Serializable
data class SongCover(val url: String, val original: String? = null)

/**
 * Covers the listener picked for single songs, by [Song.videoId].
 *
 * A song on the device also gets its picture saved as a file (see
 * [LocalTagWriter.saveArtworkBatch]) and is drawn from that, so it needs no connection. Its entry
 * here records that a cover was picked, which is what keeps the animated one from covering it.
 */
object SongCovers {

    fun isChosen(song: Song): Boolean = song.videoId in AppSettings.songCovers.value

    /** The picked cover to draw for [song], or null to draw its own. */
    fun urlFor(song: Song, covers: Map<String, SongCover> = AppSettings.songCovers.value): String? =
        if (song.localUri != null) null else covers[song.videoId]?.url

    fun choose(song: Song, url: String) {
        if (song.videoId.isBlank()) return
        AppSettings.updateSongCovers { covers ->
            val before = covers[song.videoId]
            val original = if (before != null) before.original else song.thumbnailUrl
            covers + (song.videoId to SongCover(url, original))
        }
    }

    fun clear(song: Song) = AppSettings.updateSongCovers { it - song.videoId }

    /** What each song whose cover differs between [before] and [after] should show now. */
    internal fun changes(before: Map<String, SongCover>, after: Map<String, SongCover>): Map<String, String?> =
        (before.keys + after.keys)
            .filter { before[it]?.url != after[it]?.url }
            .associateWith { after[it]?.url ?: before[it]?.original }
}
