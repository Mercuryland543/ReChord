package com.music.bitchord.data

import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.screens.LocalSearchGroups

/**
 * The library's albums, artists and genres, grouped once per library rather
 * than once per keystroke, so typing only ever filters names.
 */
internal class LocalSearchIndex(songs: List<Song>) {
    private val albums = LocalGroups.albumsOf(ROOT, songs, emptyList())
    private val artists = LocalGroups.artistsOf(ROOT, songs)
    private val genres = LocalGroups.genresOf(
        ROOT,
        songs.filter { LocalGenreSplitter.split(it.localGenre).isNotEmpty() },
    )

    /** An album is also found by whoever made it, the way its songs are. */
    fun matching(query: String, artistPhoto: (String) -> String?): LocalSearchGroups {
        if (query.isBlank()) return LocalSearchGroups()
        val term = SearchTerm(query)
        return LocalSearchGroups(
            albums = albums
                .filter { term.matches(it.title) || term.matches(it.subtitle) }
                .map { it.asHit(BrowseType.ALBUM) },
            artists = artists
                .filter { term.matches(it.title) }
                .map { it.asHit(BrowseType.ARTIST).copy(thumbnailUrl = artistPhoto(it.title) ?: it.thumbnailUrl) },
            genres = genres
                .filter { term.matches(it.title) }
                .map { it.asHit(BrowseType.OTHER) },
        )
    }

    private fun LocalGroup.asHit(type: BrowseType) = BrowseItem(
        browseId = browseId,
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        type = type,
    )

    private companion object {
        const val ROOT = "local:all"
    }
}
