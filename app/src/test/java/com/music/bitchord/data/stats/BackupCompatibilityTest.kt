package com.music.bitchord.data.stats

import com.music.bitchord.data.autoplaylists.AutoPlaylist
import com.music.bitchord.data.autoplaylists.AutoRules
import com.music.bitchord.data.autoplaylists.DEFAULT_AUTO_PLAYLISTS
import com.music.bitchord.data.autoplaylists.parseAutoPlaylists
import com.music.bitchord.data.autoplaylists.serializeAutoPlaylists
import com.music.bitchord.playback.DeviceSound
import com.music.bitchord.playback.SoundProfile
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import com.music.bitchord.data.backup.SavedSong
import com.music.bitchord.data.backup.SongIdentity
import com.music.bitchord.data.model.Song
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCompatibilityTest {

    @Test
    fun `rechord backup round-trips new settings and local view prefs`() {
        val original = Backup.BackupFile(
            versionName = "1.20.0",
            exportedAt = "2026-12-12T00:00:00Z",
            settings = mapOf(
                "replaygain_mode" to Backup.PrefValue.of("SMART")!!,
                "replaygain_preamp_db" to Backup.PrefValue.of(2.5f)!!,
                "playback_fade_ms" to Backup.PrefValue.of(350)!!,
                "continue_next_album" to Backup.PrefValue.of(true)!!,
                "app_mode" to Backup.PrefValue.of("LOCAL_ONLY")!!,
                "local_music_layout" to Backup.PrefValue.of("HUB")!!,
                "equalizer_limiter" to Backup.PrefValue.of(true)!!,
                "local_hub_hidden_categories" to Backup.PrefValue.of(setOf("FOLDERS", "GENRES"))!!,
            ),
            localViewPrefs = mapOf(
                "scroll_style" to Backup.PrefValue.of("BAR")!!,
            ),
        )
        val encoded = Backup.encodeBackup(original)
        val decoded = Backup.decodeBackup(encoded)

        assertEquals("rechord", decoded.app)
        assertEquals(1, decoded.version)
        assertEquals("SMART", decoded.settings["replaygain_mode"]?.decoded())
        assertEquals(2.5f, decoded.settings["replaygain_preamp_db"]?.decoded())
        assertEquals(350, decoded.settings["playback_fade_ms"]?.decoded())
        assertEquals(true, decoded.settings["continue_next_album"]?.decoded())
        assertEquals("LOCAL_ONLY", decoded.settings["app_mode"]?.decoded())
        assertEquals(setOf("FOLDERS", "GENRES"), decoded.settings["local_hub_hidden_categories"]?.decoded())
        assertEquals("BAR", decoded.localViewPrefs["scroll_style"]?.decoded())
    }

    @Test
    fun `imports bitchord and other fork backups cleanly`() {
        val bitchordJson = """
            {
              "app": "bitchord",
              "version": 1,
              "versionName": "1.10.1",
              "exportedAt": "2026-10-01T12:00:00Z",
              "settings": {
                "theme_mode": { "type": "string", "value": "AMOLED" },
                "equalizer_enabled": { "type": "bool", "value": "true" }
              },
              "listening": []
            }
        """.trimIndent()
        val bitchord = Backup.decodeBackup(bitchordJson)
        assertEquals("bitchord", bitchord.app)
        assertEquals("AMOLED", bitchord.settings["theme_mode"]?.decoded())
        assertTrue(bitchord.localViewPrefs.isEmpty())

        val forkJson = """
            {
              "app": "auris",
              "version": 1,
              "versionName": "1.12.0",
              "settings": {
                "crossfade_seconds": { "type": "int", "value": "4" }
              },
              "unknownForkField": true
            }
        """.trimIndent()
        val fork = Backup.decodeBackup(forkJson)
        assertEquals("auris", fork.app)
        assertEquals(4, fork.settings["crossfade_seconds"]?.decoded())
    }

    @Test
    fun `rejects unrelated json and future schema versions`() {
        val unrelated = runCatching { Backup.decodeBackup("""{"hello": "world"}""") }
        assertTrue(unrelated.isFailure)

        val future = runCatching {
            Backup.decodeBackup("""{"app": "rechord", "version": 99, "settings": {"a": {"type": "bool", "value": "true"}}}""")
        }
        assertTrue(future.isFailure)
    }

    private val zipEntry = "backup.json"

    @Test
    fun `playlists, marks and plays leave the old phone's numbers behind`() {
        val id = "content://media/external/audio/media/41"
        val song = Song(videoId = id, title = "Mine", artist = "A", thumbnailUrl = null, localUri = id, localPath = "/storage/emulated/0/Music/m.flac")
        val streamed = Song(videoId = "yt123456789", title = "Theirs", artist = "B", thumbnailUrl = "https://i/x.jpg")
        val file = Backup.BackupFile(
            settings = mapOf("song_marks_json" to Backup.PrefValue.of("""[{"id":"$id","title":"Mine","artist":"A","rating":5}]""")!!),
            listening = listOf(StoredBucket(month = "2026-12", tracks = listOf(TrackEntry(id = id, title = "Mine", ms = 9)))),
            playlists = listOf(Backup.SavedPlaylist("liked", "Liked", listOf(song))),
            importedPlaylists = listOf(Backup.SavedPlaylist("sp", "Mixed", listOf(streamed, song))),
            playCounts = mapOf(id to 3),
            songs = listOf(SavedSong.of(song)!!, SavedSong(id = "content://media/external/audio/media/99", title = "Unused", artist = "C")),
        )
        val clean = Backup.neutralized(Backup.decodeBackup(Backup.encodeBackup(file)), "/covers")
        val placeholder = SongIdentity.placeholder(id)

        assertEquals(placeholder, clean.playlists.single().songs.single().localUri)
        assertEquals(listOf(streamed.videoId, placeholder), clean.importedPlaylists.single().songs.map { it.videoId })
        assertEquals(mapOf(placeholder to 3), clean.playCounts)
        assertEquals(placeholder, clean.listening.single().tracks.single().id)
        assertTrue(placeholder in clean.settings.getValue("song_marks_json").value.orEmpty())
        assertEquals(listOf(id), clean.songs.map { it.id })
        assertTrue(clean.complete)
    }

    @Test
    fun `automatic playlists and each output's sound come back as they were`() {
        val playlists = DEFAULT_AUTO_PLAYLISTS.drop(1) + AutoPlaylist(id = "a1", title = "Rock \"90s\"", rules = AutoRules(genres = setOf("Rock"), limit = 50))
        val serializer = MapSerializer(String.serializer(), DeviceSound.serializer())
        val sounds = mapOf(
            "bt:Andy's WF-1000XM5" to DeviceSound(profile = SoundProfile(equalizerOn = true, toneX = 3)),
            "usb:DAC" to DeviceSound(original = true),
        )
        val file = Backup.BackupFile(
            settings = mapOf(
                "auto_playlists_json" to Backup.PrefValue.of(serializeAutoPlaylists(playlists))!!,
                "device_sounds" to Backup.PrefValue.of(Json.encodeToString(serializer, sounds))!!,
            ),
        )
        val settings = Backup.neutralized(Backup.decodeBackup(Backup.encodeBackup(file)), "/covers").settings

        assertEquals(playlists, parseAutoPlaylists(settings.getValue("auto_playlists_json").decoded() as String))
        assertEquals(sounds, Json.decodeFromString(serializer, settings.getValue("device_sounds").decoded() as String))
    }

    @Test
    fun `plays on the new phone are added to those from the old one`() {
        val bucket = StoredBucket(month = "2027-01", tracks = listOf(TrackEntry(id = "old", ms = 5, plays = 1), TrackEntry(id = "new", ms = 7, plays = 2)))
        val merged = with(ListeningStats) { bucket.withIds { if (it == "old") "new" else it } }.tracks.single()
        assertEquals(12L to 3, merged.ms to merged.plays)
    }

    @Test
    fun `reads both kinds of file and takes only its own pictures`() {
        val dir = Files.createTempDirectory("covers").toFile()
        try {
            val zip = ByteArrayOutputStream().also { out ->
                ZipOutputStream(out).use {
                    for ((name, text) in listOf(zipEntry to "{}", "covers/art_1.jpg" to "pic", "covers/../../evil.jpg" to "x")) {
                        it.putNextEntry(ZipEntry(name))
                        it.write(text.toByteArray())
                        it.closeEntry()
                    }
                }
            }.toByteArray()
            assertEquals("{}", Backup.read(zip.inputStream(), dir))
            assertEquals(listOf("art_1.jpg"), dir.list()?.toList())
            assertEquals("{ }", Backup.read("{ }".byteInputStream(), dir))
        } finally {
            dir.deleteRecursively()
        }
    }
}
