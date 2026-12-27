package com.music.bitchord.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/** RC-NA3PCP: Android 15 refused the audio to the player a crossfade moved on to, and the queue stopped. */
@OptIn(ExperimentalCoroutinesApi::class)
class CrossfadeBackgroundFocusTest {

    private class FakePlayer(private val items: List<MediaItem>, var position: Long, var wanted: Boolean) {
        val listeners = mutableListOf<Player.Listener>()
        val calls = mutableListOf<String>()
        var held = false
        val player = Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader, arrayOf(ExoPlayer::class.java),
        ) { proxy, method, args ->
            calls += method.name
            when (method.name) {
                "addListener" -> { listeners += args[0] as Player.Listener; null }
                "removeListener" -> { listeners -= args[0] as Player.Listener; null }
                "setPauseAtEndOfMediaItems" -> { held = args[0] as Boolean; null }
                "getPauseAtEndOfMediaItems" -> held
                "setPlayWhenReady" -> { wanted = args[0] as Boolean; null }
                "play" -> { wanted = true; null }
                "pause" -> { wanted = false; null }
                "getPlayWhenReady", "isPlaying" -> wanted
                "getPlaybackState" -> Player.STATE_READY
                "getDuration" -> DURATION
                "getCurrentPosition" -> position
                "getCurrentMediaItem" -> items[0]
                "getMediaItemAt" -> items[args[0] as Int]
                "getMediaItemCount" -> items.size
                "getNextMediaItemIndex" -> 1
                "hasNextMediaItem" -> true
                "getPlaybackParameters" -> PlaybackParameters.DEFAULT
                "getCurrentTimeline" -> Timeline.EMPTY
                "getVolume" -> 1f
                "equals" -> proxy === args[0]
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakePlayer"
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 1f
                    else -> null
                }
            }
        } as ExoPlayer
    }

    private val queue = listOf("a", "b").map { MediaItem.Builder().setMediaId(it).build() }
    private val playing = FakePlayer(queue, DURATION - 60_000L, wanted = true)
    private val standby = FakePlayer(queue, 0L, wanted = false)
    private val scope = TestScope(StandardTestDispatcher())
    private var allowed = true
    private var handoffs = 0
    private val controller = CrossfadeController(
        scope = scope,
        active = { playing.player },
        standby = { standby.player },
        onHandoff = { _, _ -> handoffs++ },
        mayMoveFocus = { allowed },
    )
    private val secondsBefore = AppSettings.crossfadeSeconds.value
    private val smartBefore = AppSettings.smartFadeEnabled.value

    @Before
    fun crossfadeOn() {
        AppSettings.crossfadeSeconds.value = 6
        AppSettings.smartFadeEnabled.value = false
        controller.start()
    }

    @After
    fun restore() {
        controller.release()
        AppSettings.crossfadeSeconds.value = secondsBefore
        AppSettings.smartFadeEnabled.value = smartBefore
    }

    private fun run(ms: Long) = scope.testScheduler.advanceTimeBy(ms)

    private fun playTo(left: Long) {
        playing.position = DURATION - left
        run(600)
    }

    private fun trackEnds() {
        playing.wanted = false
        playing.listeners.toList().forEach {
            it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        }
    }

    @Test
    fun withoutFocusForASecondPlayerTheQueuePlaysOnOnTheFirst() {
        allowed = false
        playTo(left = 14_000)
        assertFalse("the track may run on into the next", playing.held)
        playTo(left = 5_000)
        assertFalse("prepare" in standby.calls)
        assertFalse(standby.wanted)
    }

    @Test
    fun leavingTheScreenWhileTheBlendIsPreparedDropsIt() {
        playTo(left = 14_000)
        assertTrue(playing.held)
        playTo(left = 7_000)
        assertTrue("prepare" in standby.calls)
        allowed = false
        run(600)
        assertFalse(playing.held)
        assertFalse(controller.isTransitioning())
        playTo(left = 5_000)
        assertFalse(standby.wanted)
    }

    @Test
    fun aTrackThatEndsMidBlendWithoutFocusGoesOnByItself() {
        blend()
        allowed = false
        trackEnds()
        assertTrue("the queue moves on", playing.wanted)
        assertFalse(playing.held)
        assertEquals(0, handoffs)
    }

    @Test
    fun withFocusTheSameEndHandsOver() {
        blend()
        trackEnds()
        assertEquals(1, handoffs)
    }

    private fun blend() {
        playTo(left = 14_000)
        playTo(left = 7_000)
        playTo(left = 5_500)
        assertTrue("fading in", standby.wanted)
        assertEquals(0, handoffs)
    }

    private companion object {
        const val DURATION = 200_000L
    }
}
