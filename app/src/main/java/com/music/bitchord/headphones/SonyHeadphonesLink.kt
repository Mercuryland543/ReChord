package com.music.bitchord.headphones

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Battery
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Noise
import com.music.bitchord.headphones.SonyHeadphonesProtocol.NoiseMode
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Reply
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID

/**
 * Conversations with a paired pair of WF-1000XM5: each [talk] opens one, reads
 * the batteries and the noise setting, and lasts until the earbuds end it or
 * the caller is cancelled.
 *
 * Sony's earbuds hold a single such conversation at a time, so it fails while
 * Sound Connect has one open. Music plays over a separate connection and is
 * left alone.
 */
@SuppressLint("MissingPermission") // Refused, it is reported as NO_PERMISSION.
internal class SonyHeadphonesLink(private val context: Context) {

    enum class Problem { NO_PERMISSION, BLUETOOTH_OFF, NOT_PAIRED, UNREACHABLE }

    enum class Phase { CONNECTING, CONNECTED, FAILED }

    data class State(
        val phase: Phase = Phase.CONNECTING,
        /** Why the last conversation ended; kept while another is being opened. */
        val problem: Problem? = null,
        val noise: Noise? = null,
        val left: Battery? = null,
        val right: Battery? = null,
        val case: Battery? = null,
        /** The mode asked for and not yet confirmed by the earbuds. */
        val changingTo: NoiseMode? = null,
        /** The last change asked for was not taken. */
        val changeFailed: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var session: Session? = null

    /** Returns once the conversation is over, with [State.problem] saying why. */
    suspend fun talk() = withContext(Dispatchers.IO) {
        _state.update { State(problem = it.problem) }
        val problem = try {
            converse()
        } catch (_: SecurityException) {
            Problem.NO_PERMISSION
        } catch (e: IOException) {
            Log.w(TAG, "Bluetooth: ${e.message}")
            Problem.UNREACHABLE
        }
        Log.i(TAG, "Conversation over: $problem")
        _state.value = State(phase = Phase.FAILED, problem = problem)
    }

    /** Forgets why the last conversation ended, so the next attempt reads as a first one. */
    fun forgetProblem() = _state.update { it.copy(problem = null) }

    suspend fun setNoise(mode: NoiseMode) = withContext(Dispatchers.IO) {
        val open = session ?: return@withContext
        val before = _state.value
        if (before.phase != Phase.CONNECTED || before.changingTo != null) return@withContext
        val wanted = Noise(
            mode = mode,
            focusOnVoice = before.noise?.focusOnVoice ?: false,
            ambientLevel = before.noise?.ambientLevel?.takeIf { it > 0 } ?: SonyHeadphonesProtocol.AMBIENT_MAX,
        )
        _state.update { it.copy(changingTo = mode, changeFailed = false) }
        open.send(SonyHeadphonesProtocol.setNoise(wanted))
        // Asked back rather than assumed, so the screen shows what they did.
        delay(SETTLE_MS)
        open.send(SonyHeadphonesProtocol.GET_NOISE)
        delay(SETTLE_MS)
        // A conversation that ended meanwhile has already said so.
        if (session === open) {
            _state.update { it.copy(changingTo = null, changeFailed = it.noise?.mode != mode) }
        }
    }

    suspend fun refreshBattery() {
        withContext(Dispatchers.IO) { session?.askBattery() }
    }

    private suspend fun converse(): Problem = coroutineScope {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) return@coroutineScope Problem.BLUETOOTH_OFF
        val device = find(adapter) ?: return@coroutineScope Problem.NOT_PAIRED
        val socket = device.createRfcommSocketToServiceRecord(UUID.fromString(SonyHeadphonesProtocol.SERVICE_UUID))
        val opened = Session(socket, this)
        // Connecting and reading both block, and only closing the socket ends either.
        val closer = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                opened.close()
            }
        }
        try {
            opened.open()
            ensureActive()
            session = opened
            val greeting = launch { opened.greet() }
            opened.listen()
            greeting.cancel()
            Problem.UNREACHABLE
        } finally {
            session = null
            closer.cancel()
        }
    }

    private fun find(adapter: BluetoothAdapter): BluetoothDevice? {
        val sony = ParcelUuid.fromString(SonyHeadphonesProtocol.SERVICE_UUID)
        val paired = adapter.bondedDevices.orEmpty()
        val named = paired.filter { it.name?.contains(MODEL, ignoreCase = true) == true }
        // A pair can be bonded twice, and only one of the two offers the service.
        return named.firstOrNull { sony in it.uuids.orEmpty() }
            ?: named.firstOrNull()
            // Renamed earbuds are still known by the service they offer.
            ?: paired.firstOrNull { sony in it.uuids.orEmpty() }
    }

    private fun take(reply: Reply) = _state.update {
        when (reply) {
            Reply.Hello -> it
            is Reply.NoiseIs -> it.copy(noise = reply.noise, changeFailed = false)
            is Reply.EarbudsAre -> it.copy(left = reply.left, right = reply.right)
            is Reply.CaseIs -> it.copy(case = reply.case)
        }
    }

    private inner class Session(private val socket: BluetoothSocket, private val scope: CoroutineScope) {
        private val greeted = CompletableDeferred<Unit>()
        private val turn = Mutex()
        private val writing = Any()
        private var sequence = 0
        @Volatile private var awaited: Pair<Int, CompletableDeferred<Unit>>? = null

        /** Throws what Android said when it can't. */
        suspend fun open() {
            val watchdog = scope.launch {
                delay(OPEN_TIMEOUT_MS)
                close()
            }
            try {
                socket.connect()
            } finally {
                watchdog.cancel()
            }
        }

        suspend fun greet() {
            send(SonyHeadphonesProtocol.HELLO)
            if (withTimeoutOrNull(REPLY_TIMEOUT_MS) { greeted.await() } == null) {
                Log.w(TAG, "No answer to the greeting")
                close()
                return
            }
            _state.update { it.copy(phase = Phase.CONNECTED, problem = null) }
            send(SonyHeadphonesProtocol.GET_NOISE)
            askBattery()
        }

        suspend fun askBattery() {
            send(SonyHeadphonesProtocol.GET_EARBUDS_BATTERY)
            send(SonyHeadphonesProtocol.GET_CASE_BATTERY)
        }

        /** Reads until the channel ends. */
        fun listen() {
            val decoder = SonyHeadphonesProtocol.Decoder()
            val buffer = ByteArray(1_024)
            try {
                var count = socket.inputStream.read(buffer)
                while (count >= 0) {
                    decoder.feed(buffer, count).forEach(::handle)
                    count = socket.inputStream.read(buffer)
                }
            } catch (e: IOException) {
                Log.i(TAG, "Channel closed: ${e.message}")
            }
        }

        private fun handle(frame: SonyHeadphonesProtocol.Frame) {
            if (frame.type == SonyHeadphonesProtocol.TYPE_ACK) {
                awaited?.let { (expected, done) -> if (frame.sequence == expected) done.complete(Unit) }
                return
            }
            if (frame.type != SonyHeadphonesProtocol.TYPE_DATA && frame.type != SonyHeadphonesProtocol.TYPE_DATA_2) return
            write(SonyHeadphonesProtocol.encode(SonyHeadphonesProtocol.TYPE_ACK, 1 - (frame.sequence and 1), ByteArray(0)))
            // The second table reuses the first one's numbers for other things.
            if (frame.type != SonyHeadphonesProtocol.TYPE_DATA) return
            val reply = SonyHeadphonesProtocol.read(frame.payload)
            if (reply == Reply.Hello) greeted.complete(Unit)
            if (reply != null) take(reply)
        }

        /** One at a time: the earbuds take the next command only after acknowledging the last. */
        suspend fun send(payload: ByteArray) = turn.withLock {
            val done = CompletableDeferred<Unit>()
            awaited = (1 - sequence) to done
            val frame = SonyHeadphonesProtocol.encode(SonyHeadphonesProtocol.TYPE_DATA, sequence, payload)
            for (tries in 1..SEND_TRIES) {
                if (!write(frame)) break
                if (withTimeoutOrNull(ACK_TIMEOUT_MS) { done.await() } != null) {
                    sequence = 1 - sequence
                    return@withLock
                }
            }
            Log.w(TAG, "A command went unacknowledged")
        }

        private fun write(bytes: ByteArray): Boolean = synchronized(writing) {
            try {
                socket.outputStream.write(bytes)
                true
            } catch (_: IOException) {
                false // The reader ends on the same broken channel and reports it.
            }
        }

        fun close() {
            try {
                socket.close()
            } catch (_: IOException) {
                // Already gone.
            }
        }
    }

    companion object {
        const val MODEL = "WF-1000XM5"
        private const val TAG = "SonyHeadphones"
        private const val OPEN_TIMEOUT_MS = 12_000L
        private const val REPLY_TIMEOUT_MS = 4_000L
        private const val ACK_TIMEOUT_MS = 1_500L
        private const val SETTLE_MS = 500L
        private const val SEND_TRIES = 2
    }
}
