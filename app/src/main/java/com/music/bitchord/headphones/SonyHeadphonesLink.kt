package com.music.bitchord.headphones

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Battery
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Noise
import com.music.bitchord.headphones.SonyHeadphonesProtocol.NoiseMode
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Reply
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID

/**
 * One conversation with a paired pair of WF-1000XM5: opened by [connect], which
 * reads the batteries and the noise setting, and ended by [close].
 *
 * Sony's earbuds hold a single such conversation at a time, so it fails while
 * Sound Connect has one open. Music plays over a separate connection and is
 * left alone.
 */
@SuppressLint("MissingPermission") // The screen asks for it before calling connect.
internal class SonyHeadphonesLink(private val context: Context) {

    enum class Problem { NO_PERMISSION, BLUETOOTH_OFF, NOT_PAIRED, NOT_CONNECTED, NO_SERVICE, REFUSED, SILENT, DROPPED }

    enum class Phase { IDLE, CONNECTING, CONNECTED, FAILED }

    data class State(
        val phase: Phase = Phase.IDLE,
        val problem: Problem? = null,
        val noise: Noise? = null,
        val left: Battery? = null,
        val right: Battery? = null,
        val case: Battery? = null,
        val batteryRead: Boolean = false,
        /** A change of mode sent and not yet confirmed by the earbuds. */
        val changing: Boolean = false,
        /** The last change asked for was not taken. */
        val changeFailed: Boolean = false,
        /** What happened, step by step, with nothing in it that names the device or its owner. */
        val report: List<String> = emptyList(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var attempt: Job? = null
    @Volatile private var session: Session? = null

    fun connect() {
        val previous = attempt
        attempt = scope.launch {
            session?.close()
            previous?.cancel()
            previous?.join()
            _state.value = State(phase = Phase.CONNECTING)
            note("Android ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER} ${Build.MODEL}")
            val problem = try {
                run()
            } catch (_: SecurityException) {
                Problem.NO_PERMISSION
            } catch (e: IOException) {
                note("Bluetooth: ${e.message}")
                Problem.REFUSED
            }
            if (problem != null) fail(problem)
        }
    }

    fun setNoise(mode: NoiseMode) {
        val current = _state.value
        val open = session ?: return
        if (current.phase != Phase.CONNECTED || current.changing) return
        val last = current.noise
        val wanted = Noise(
            mode = mode,
            focusOnVoice = last?.focusOnVoice ?: false,
            ambientLevel = last?.ambientLevel?.takeIf { it > 0 } ?: SonyHeadphonesProtocol.AMBIENT_MAX,
        )
        _state.update { it.copy(changing = true, changeFailed = false) }
        scope.launch {
            note("Cambio pedido: $mode")
            open.send(SonyHeadphonesProtocol.setNoise(wanted))
            // Asked back rather than assumed, so the screen shows what they did.
            delay(SETTLE_MS)
            open.send(SonyHeadphonesProtocol.GET_NOISE)
            delay(SETTLE_MS)
            val taken = _state.value.noise?.mode == mode
            note(if (taken) "Cambio confirmado" else "Cambio no confirmado")
            _state.update { it.copy(changing = false, changeFailed = !taken) }
        }
    }

    fun refreshBattery() {
        val open = session ?: return
        scope.launch { open.askBattery() }
    }

    fun close() {
        session?.close()
        scope.cancel()
    }

    /** Runs until the conversation ends, and says why it did. */
    private suspend fun run(): Problem? {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) return Problem.BLUETOOTH_OFF
        val device = find(adapter) ?: return Problem.NOT_PAIRED
        val music = adapter.getProfileConnectionState(BluetoothProfile.A2DP)
        note("Audio clásico: ${if (music == BluetoothProfile.STATE_CONNECTED) "conectado" else "sin conectar ($music)"}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val le = adapter.getProfileConnectionState(BluetoothProfile.LE_AUDIO)
            note("LE Audio: ${if (le == BluetoothProfile.STATE_CONNECTED) "conectado" else "sin conectar"}")
        }
        val services = device.uuids.orEmpty()
        val listed = ParcelUuid.fromString(SonyHeadphonesProtocol.SERVICE_UUID) in services
        note("Servicio de Sony: ${if (listed) "sí" else "no"} (${services.size} servicios)")

        val socket = device.createRfcommSocketToServiceRecord(UUID.fromString(SonyHeadphonesProtocol.SERVICE_UUID))
        val opened = Session(socket)
        session = opened
        try {
            opened.open()?.let { error ->
                note("No abrió: $error")
                return when {
                    music != BluetoothProfile.STATE_CONNECTED -> Problem.NOT_CONNECTED
                    !listed -> Problem.NO_SERVICE
                    else -> Problem.REFUSED
                }
            }
            note("Canal abierto")
            val talk = scope.launch { opened.greet() }
            val error = opened.listen()
            talk.cancel()
            note("Canal cerrado: $error")
            return if (opened.greeted.isCompleted) Problem.DROPPED else Problem.SILENT
        } finally {
            opened.close()
            session = null
        }
    }

    private fun find(adapter: BluetoothAdapter): BluetoothDevice? {
        val sony = ParcelUuid.fromString(SonyHeadphonesProtocol.SERVICE_UUID)
        val paired = adapter.bondedDevices.orEmpty()
        val named = paired.filter { it.name?.contains(MODEL, ignoreCase = true) == true }
        note("Enlazados: ${paired.size}; con nombre $MODEL: ${named.size}")
        // Renamed earbuds are still known by the service they offer.
        return named.firstOrNull { sony in it.uuids.orEmpty() }
            ?: named.firstOrNull()
            ?: paired.firstOrNull { sony in it.uuids.orEmpty() }
    }

    private fun fail(problem: Problem) {
        note("Resultado: $problem")
        _state.update {
            State(phase = Phase.FAILED, problem = problem, report = it.report)
        }
    }

    private fun note(line: String) {
        _state.update { it.copy(report = (it.report + line).takeLast(REPORT_LINES)) }
    }

    private fun take(reply: Reply) = _state.update {
        when (reply) {
            Reply.Hello -> it
            is Reply.NoiseIs -> it.copy(noise = reply.noise)
            is Reply.EarbudsAre -> it.copy(left = reply.left, right = reply.right, batteryRead = true)
            is Reply.CaseIs -> it.copy(case = reply.case, batteryRead = true)
        }
    }

    private inner class Session(private val socket: BluetoothSocket) {
        val greeted = CompletableDeferred<Unit>()
        private val turn = Mutex()
        private val writing = Any()
        private var sequence = 0
        @Volatile private var awaited: Pair<Int, CompletableDeferred<Unit>>? = null

        /** Null once open, or what Android said. Closing the socket is the only way to end a stuck attempt. */
        suspend fun open(): String? {
            var timedOut = false
            val watchdog = scope.launch {
                delay(OPEN_TIMEOUT_MS)
                timedOut = true
                close()
            }
            return try {
                socket.connect()
                null
            } catch (e: IOException) {
                if (timedOut) "sin respuesta en ${OPEN_TIMEOUT_MS / 1000} s" else e.message ?: e.javaClass.simpleName
            } finally {
                watchdog.cancel()
            }
        }

        suspend fun greet() {
            send(SonyHeadphonesProtocol.HELLO)
            if (withTimeoutOrNull(REPLY_TIMEOUT_MS) { greeted.await() } == null) {
                note("Sin respuesta al saludo")
                close()
                return
            }
            _state.update { it.copy(phase = Phase.CONNECTED) }
            send(SonyHeadphonesProtocol.GET_NOISE)
            askBattery()
        }

        suspend fun askBattery() {
            send(SonyHeadphonesProtocol.GET_EARBUDS_BATTERY)
            send(SonyHeadphonesProtocol.GET_CASE_BATTERY)
        }

        /** Reads until the channel ends, and says how it did. */
        fun listen(): String {
            val decoder = SonyHeadphonesProtocol.Decoder()
            val buffer = ByteArray(1_024)
            return try {
                var count = socket.inputStream.read(buffer)
                while (count >= 0) {
                    decoder.feed(buffer, count).forEach(::handle)
                    count = socket.inputStream.read(buffer)
                }
                "fin"
            } catch (e: IOException) {
                e.message ?: e.javaClass.simpleName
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
            note("< ${frame.payload.hex()}")
            if (reply == Reply.Hello) greeted.complete(Unit)
            if (reply != null) take(reply)
        }

        /** One at a time: the earbuds take the next command only after acknowledging the last. */
        suspend fun send(payload: ByteArray) = turn.withLock {
            note("> ${payload.hex()}")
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
            note("Sin acuse de recibo")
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

    private fun ByteArray.hex() = joinToString(" ") { "%02x".format(it) }

    private companion object {
        const val MODEL = "WF-1000XM5"
        const val OPEN_TIMEOUT_MS = 12_000L
        const val REPLY_TIMEOUT_MS = 4_000L
        const val ACK_TIMEOUT_MS = 1_500L
        const val SETTLE_MS = 500L
        const val SEND_TRIES = 2
        const val REPORT_LINES = 60
    }
}
