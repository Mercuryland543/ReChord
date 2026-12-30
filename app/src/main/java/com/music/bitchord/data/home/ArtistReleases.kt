package com.music.bitchord.data.home

import com.music.bitchord.data.LocalArtistSplitter
import com.music.bitchord.data.deezer.DeezerRelease
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.isExactArtistMatch
import com.music.bitchord.data.model.normalizedArtistName
import com.music.bitchord.data.sources.TrackMatcher
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.Serializable

/**
 * Something an artist of the library has put out. [date] is ISO: the day it
 * came out, or the day it was first seen where only YouTube Music has it.
 * [browseId] is its page there, once found, and [soughtAt] when it was last searched for in vain.
 */
@Serializable
internal data class ArtistRelease(
    val id: String,
    val title: String,
    val artist: String,
    val date: String,
    val single: Boolean = false,
    val coverUrl: String? = null,
    val browseId: String? = null,
    val soughtAt: Long = 0,
)

/** One service's side of an artist: who they are there, and when that was last asked. */
@Serializable
internal data class ServiceCheck(val artistId: String? = null, val at: Long = 0)

/** What is known about one artist. [seen] is every YouTube Music release already met on their page. */
@Serializable
internal data class ArtistCheck(
    val youtube: ServiceCheck = ServiceCheck(),
    val deezer: ServiceCheck = ServiceCheck(),
    val seen: Set<String> = emptySet(),
    val releases: List<ArtistRelease> = emptyList(),
)

/** By artist, under [ArtistReleases.Followed.key]. [unannounced] are releases still to be notified. */
@Serializable
internal data class StoredReleases(
    val artists: Map<String, ArtistCheck> = emptyMap(),
    val unannounced: Set<String> = emptySet(),
)

/** A card on an artist's YouTube Music page, which says the year and no more. */
internal data class YouTubeRelease(
    val browseId: String,
    val title: String,
    val year: Int?,
    val single: Boolean,
    val coverUrl: String?,
)

/** Works out what is new by the artists of a library. Pure, so each rule can be tested without a network. */
internal object ArtistReleases {
    /** How far back the list goes. */
    const val WINDOW_DAYS = 90L

    /** A release older than this is listed when it turns up, but is no news. */
    private const val NEWS_DAYS = 14L

    /** Two services date the same release this close to each other. */
    private const val SAME_RELEASE_DAYS = 21L

    private const val RECHECK_MS = 20L * 60 * 60 * 1000

    /** An artist a service does not have is not asked for again for a while. */
    private const val UNKNOWN_RECHECK_MS = 30L * 24 * 60 * 60 * 1000

    /** An artist of the library, and songs of theirs to tell them from a namesake by. */
    class Followed(val key: String, val name: String, val songs: List<Song>)

    /** Who leads the songs of [library], those with most songs first. Guests are not followed. */
    fun artists(library: List<Song>): List<Followed> {
        val protectedNames = LocalArtistSplitter.protectedNamesFromLibrary(library)
        val byArtist = LinkedHashMap<String, Pair<String, ArrayList<Song>>>()
        library.forEach { song ->
            val name = LocalArtistSplitter.split(song.artist, protectedNames).firstOrNull() ?: return@forEach
            val key = normalizedArtistName(name)
            if (key.isEmpty() || key in NOBODY) return@forEach
            byArtist.getOrPut(key) { name to ArrayList() }.second += song
        }
        return byArtist.map { (key, found) -> Followed(key, found.first, found.second) }
            .sortedByDescending { it.songs.size }
    }

    fun isDue(check: ServiceCheck?, now: Long): Boolean {
        val at = check?.at ?: 0
        // A clock set back must not leave an artist waiting for it to catch up.
        return at == 0L || at > now || now - at >= if (check?.artistId == null) UNKNOWN_RECHECK_MS else RECHECK_MS
    }

    /** Whether [release] still lacks its page and has not been searched for today. */
    fun needsPage(release: ArtistRelease, now: Long): Boolean =
        release.browseId == null && (release.soughtAt > now || now - release.soughtAt >= RECHECK_MS)

    /** The releases of an artist's page. */
    fun releasesOf(page: ArtistPage): List<YouTubeRelease> = page.sections.flatMap { it.items }.mapNotNull { item ->
        val id = item.browseId?.takeIf { it.startsWith("MPRE") } ?: return@mapNotNull null
        YouTubeRelease(id, item.title, yearIn(item.subtitle), SINGLE.containsMatchIn(item.subtitle), item.thumbnailUrl)
    }.distinctBy { it.browseId }

    class Update(val check: ArtistCheck, val news: List<ArtistRelease>)

    /**
     * [previous] brought up to date with what each service answered, null for
     * one that was not asked or did not have the artist. The first answer of a
     * service only says where things stand, so it makes no news.
     */
    fun update(
        name: String,
        previous: ArtistCheck,
        youtube: List<YouTubeRelease>?,
        deezer: List<DeezerRelease>?,
        today: LocalDate,
    ): Update {
        // Kept until they are too old rather than until a service leaves them out, or they would be news again.
        val releases = previous.releases.filterTo(ArrayList()) { inWindow(dateOf(it.date), today) }
        val news = ArrayList<String>()
        val dated = deezer.orEmpty().filter { it.kind != COMPILATION }.mapNotNull { found -> dateOf(found.date)?.let { found to it } }

        dated.forEach { (found, date) ->
            if (!inWindow(date, today)) return@forEach
            val same = releases.indexOfFirst { isSame(it, found.title, date) }
            if (same >= 0) {
                releases[same] = releases[same].copy(date = found.date, coverUrl = releases[same].coverUrl ?: found.coverUrl)
                return@forEach
            }
            val release = ArtistRelease("deezer:${found.id}", found.title, name, found.date, found.kind == "single", found.coverUrl)
            releases += release
            if (previous.deezer.artistId != null && isNews(date, today)) news += release.id
        }

        youtube.orEmpty().forEach { found ->
            val title = titleKey(found.title)
            val listed = releases.indices.filter { index ->
                val release = releases[index]
                titleKey(release.title) == title && sameYear(found.year, dateOf(release.date)) &&
                    (release.browseId == null || release.browseId == found.browseId)
            }
            val match = listed.firstOrNull { releases[it].single == found.single } ?: listed.firstOrNull()
            if (match != null) {
                releases[match] = releases[match].copy(browseId = found.browseId)
                return@forEach
            }
            val isNew = previous.youtube.artistId != null && found.browseId !in previous.seen &&
                found.year != null && found.year >= today.minusDays(NEWS_DAYS).year &&
                // Deezer knows it from before: the page only shows it now.
                dated.none { (other, date) -> titleKey(other.title) == title && sameYear(found.year, date) }
            if (!isNew) return@forEach
            val release = ArtistRelease(
                "youtube:${found.browseId}", found.title, name, today.toString(), found.single, found.coverUrl, found.browseId,
            )
            releases += release
            news += release.id
        }
        val seen = previous.seen + youtube.orEmpty().map { it.browseId }
        return Update(previous.copy(releases = releases, seen = seen), releases.filter { it.id in news })
    }

    /** Everything recent by [artists], newest first, each once however many of them are on it. */
    fun list(stored: StoredReleases, artists: List<Followed>, today: LocalDate): List<ArtistRelease> =
        artists.flatMap { stored.artists[it.key]?.releases.orEmpty() }
            .filter { inWindow(dateOf(it.date), today) }
            .distinctBy { it.id }
            .distinctBy { it.browseId ?: it.id }
            .sortedByDescending { it.date }

    /** The one of [found] that is [release], or null when none of them is. */
    fun match(release: ArtistRelease, found: List<BrowseItem>): BrowseItem? {
        val title = titleKey(release.title)
        val date = dateOf(release.date)
        return found.filter { item ->
            item.type == BrowseType.ALBUM && titleKey(item.title) == title &&
                (yearIn(item.subtitle)?.let { sameYear(it, date) } ?: true) &&
                item.subtitle.split(" • ").any { TrackMatcher.sharesArtist(release.artist, it) }
        }.let { same -> same.firstOrNull { SINGLE.containsMatchIn(it.subtitle) == release.single } ?: same.firstOrNull() }
    }

    /** The channel of the artist called [name] behind [song], a YouTube Music track already known to be theirs. */
    fun channelOf(name: String, song: Song): String? =
        song.artists.firstOrNull { isExactArtistMatch(it.name, name) }?.browseId
            ?: song.artistId?.takeIf { isExactArtistMatch(song.artist, name) }

    private fun isSame(release: ArtistRelease, title: String, date: LocalDate): Boolean {
        val other = dateOf(release.date) ?: return false
        return titleKey(release.title) == titleKey(title) && abs(ChronoUnit.DAYS.between(other, date)) <= SAME_RELEASE_DAYS
    }

    private fun inWindow(date: LocalDate?, today: LocalDate): Boolean =
        date != null && !date.isAfter(today) && !date.isBefore(today.minusDays(WINDOW_DAYS))

    private fun isNews(date: LocalDate, today: LocalDate): Boolean = !date.isBefore(today.minusDays(NEWS_DAYS))

    /** A release of the last days of a year can carry the next one, and the other way round. */
    private fun sameYear(year: Int?, date: LocalDate?): Boolean = year != null && date != null && abs(date.year - year) <= 1

    fun dateOf(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()

    /** Some titles are nothing but signs, which the usual key drops. */
    private fun titleKey(title: String): String =
        Discoveries.titleKey(title).ifEmpty { title.trim().lowercase(Locale.ROOT) }

    private fun yearIn(subtitle: String): Int? = YEAR.findAll(subtitle).lastOrNull()?.value?.toIntOrNull()

    private val YEAR = Regex("""\b(19|20)\d{2}\b""")
    private val SINGLE = Regex("""(?i)\b(single|sencillo)\b""")
    private const val COMPILATION = "compile"
    private val NOBODY = Discoveries.UNTAGGED + setOf("various artists", "varios artistas")
}
