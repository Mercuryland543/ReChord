package com.music.bitchord.data

import androidx.compose.runtime.Immutable
import com.music.bitchord.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The moods a song can be filed under. Stored by [name], so renaming one loses its songs. */
enum class SongMood { ENERGETIC, HAPPY, CALM, SAD, ROMANTIC, PARTY, FOCUS, WORKOUT, SLEEP, NOSTALGIC }

/** The highest star rating a song can be given; 0 means it was never rated. */
const val MAX_SONG_RATING = 5

/**
 * The listener's own stars and moods for one song.
 *
 * Neither exists in audio files or on YouTube, so a song has them only once it
 * was marked here. The song's details travel with the mark: a streamed song has
 * no library entry to look them up in later. Kept as JSON inside
 * [com.music.bitchord.data.settings.AppSettings], which puts it in backups.
 */
@Immutable
@Serializable
data class SongMark(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val art: String? = null,
    val duration: String? = null,
    val rating: Int = 0,
    val moods: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = rating <= 0 && moods.isEmpty()

    fun toSong(): Song = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = art,
        durationText = duration,
        artistId = artistId,
        albumId = albumId,
        albumName = album,
    )
}

private val songMarksJson = Json { ignoreUnknownKeys = true }
private val songMarksSerializer = ListSerializer(SongMark.serializer())

internal fun serializeSongMarks(marks: Map<String, SongMark>): String =
    songMarksJson.encodeToString(songMarksSerializer, marks.values.toList())

internal fun parseSongMarks(raw: String?): Map<String, SongMark> {
    if (raw.isNullOrBlank()) return emptyMap()
    val decoded = runCatching { songMarksJson.decodeFromString(songMarksSerializer, raw) }.getOrNull().orEmpty()
    return decoded
        .map { it.copy(rating = it.rating.coerceIn(0, MAX_SONG_RATING)) }
        .filter { it.id.isNotBlank() && !it.isEmpty }
        .associateBy { it.id }
}

/** [marks] with [song]'s stars and moods set, or without it once it has neither. */
internal fun withSongMark(
    marks: Map<String, SongMark>,
    song: Song,
    rating: Int,
    moods: Set<SongMood>,
): Map<String, SongMark> {
    if (song.videoId.isBlank()) return marks
    val mark = SongMark(
        id = song.videoId,
        title = song.title,
        artist = song.artist,
        album = song.albumName,
        albumId = song.albumId,
        artistId = song.artistId,
        art = song.thumbnailUrl,
        duration = song.durationText,
        rating = rating.coerceIn(0, MAX_SONG_RATING),
        moods = moods.mapTo(LinkedHashSet()) { it.name },
    )
    return if (mark.isEmpty) marks - song.videoId else marks + (song.videoId to mark)
}
