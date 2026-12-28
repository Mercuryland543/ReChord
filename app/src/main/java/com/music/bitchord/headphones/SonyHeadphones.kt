package com.music.bitchord.headphones

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.music.bitchord.headphones.SonyHeadphonesProtocol.NoiseMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The WF-1000XM5 connected to this phone, for whatever part of the player is
 * showing them. The conversation is opened while somebody is watching [state]
 * and let go of [LINGER_MS] after the last of them stops, so that Sony's own
 * app can have it.
 */
internal class SonyHeadphones(private val context: Context, private val scope: CoroutineScope) {
    private val retries = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var link: SonyHeadphonesLink? = null

    /** Null while no such earbuds are connected. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<SonyHeadphonesLink.State?> = connected()
        .flatMapLatest { if (it) conversations() else flowOf(null) }
        .stateIn(scope, SharingStarted.WhileSubscribed(LINGER_MS), null)

    fun setNoise(mode: NoiseMode) {
        val open = link ?: return
        scope.launch { open.setNoise(mode) }
    }

    /** Tries again now rather than when the wait is up. */
    fun retry() {
        link?.forgetProblem()
        retries.trySend(Unit)
    }

    private fun conversations(): Flow<SonyHeadphonesLink.State?> = channelFlow {
        val open = SonyHeadphonesLink(context)
        link = open
        launch { open.state.collect { send(it) } }
        launch {
            while (true) {
                delay(BATTERY_EVERY_MS)
                open.refreshBattery()
            }
        }
        try {
            var waits = 0
            while (true) {
                retries.tryReceive()
                val started = System.nanoTime()
                open.talk()
                // One that lasted was not a failed attempt; start the waits over.
                if (System.nanoTime() - started > LASTED_NS) waits = 0
                val wait = RETRY_WAITS_MS[waits.coerceAtMost(RETRY_WAITS_MS.lastIndex)]
                waits++
                if (withTimeoutOrNull(wait) { retries.receive() } != null) waits = 0
            }
        } finally {
            if (link === open) link = null
        }
    }

    private fun connected(): Flow<Boolean> = callbackFlow {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fun look() {
            trySend(
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                    it.type in BLUETOOTH_OUTPUTS &&
                        it.productName?.contains(SonyHeadphonesLink.MODEL, ignoreCase = true) == true
                },
            )
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = look()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = look()
        }
        look()
        manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose { manager.unregisterAudioDeviceCallback(callback) }
    }.distinctUntilChanged()

    private companion object {
        const val LINGER_MS = 30_000L
        const val BATTERY_EVERY_MS = 60_000L
        const val LASTED_NS = 60_000_000_000L
        val RETRY_WAITS_MS = longArrayOf(3_000L, 10_000L, 30_000L, 60_000L)
        val BLUETOOTH_OUTPUTS = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET)
    }
}
