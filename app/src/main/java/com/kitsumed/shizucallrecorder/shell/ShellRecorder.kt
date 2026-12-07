package com.kitsumed.shizucallrecorder.shell

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.kitsumed.shizucallrecorder.core.WavWriter
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Privileged call recorder launched as ADB shell (uid 2000):
 *   CLASSPATH=<apk> app_process /system/bin com.kitsumed.shizucallrecorder.shell.ShellRecorder serve <port>
 *
 * Captures VOICE_CALL stereo PCM to a private raw file. On stop it builds a
 * professionally usable mono "conversation" track:
 *   - per-channel DC offset removal (high-pass) to eliminate rumble/bias
 *   - intelligent channel mix (preserves both sides; avoids per-sample switching artifacts)
 *   - automatic gain control with smooth attack/release and noise gate
 *   - soft limiter to prevent clipping
 *   - proper RIFF/WAVE header
 */
object ShellRecorder {

    private const val SAMPLE_RATE = 48_000
    private const val CHANNELS = 2
    private const val BITS = 16
    private const val RAW_PATH = "/data/local/tmp/listening_capture.pcm"

    // AGC / dynamics targets (16-bit PCM domain)
    private const val TARGET_RMS = 2_200.0          // ~ -23.5 dBFS, natural voice level with headroom
    private const val TARGET_PEAK = 14_000          // ~ -7.4 dBFS ceiling (clean headroom)
    private const val MAX_GAIN = 8.0                // cap amplification of very quiet audio
    private const val MIN_GAIN = 0.20               // cap attenuation of very loud audio
    private const val NOISE_RMS = 180.0             // below this, treat as background noise
    private const val GATE_FLOOR = 0.05             // attenuate noise, don't hard-mute (avoids pumping)
    private const val ATTACK = 0.20                 // fast gain reduction on loud speech
    private const val RELEASE = 0.01                // slow gain recovery to avoid breathing
    private const val HPF_R = 0.995                 // ~38 Hz DC-blocker at 48 kHz

    @Volatile
    private var stopping = false
    private var record: AudioRecord? = null
    private var rawOutput: FileOutputStream? = null
    private var captureThread: Thread? = null
    private var totalBytes = 0
    private var currentPath: String? = null

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            Log.e(TAG, "No mode given")
            return
        }
        when (args[0]) {
            "test" -> {
                val path = args.getOrNull(1) ?: "/sdcard/Music/shell_record_test.wav"
                val seconds = args.getOrNull(2)?.toLongOrNull() ?: 3L
                Log.i(TAG, "test mode: path=$path seconds=$seconds uid=${android.system.Os.getuid()}")
                Log.i(TAG, "test start=${start(path)}")
                try {
                    Thread.sleep(seconds * 1000L)
                } catch (_: InterruptedException) {
                }
                stop()
                Log.i(TAG, "test done: size=${File(path).length()}")
            }

            "ping" -> {
                val port = args.getOrNull(1)?.toIntOrNull() ?: DEFAULT_PORT
                val token = args.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
                val ok = try {
                    val socket = Socket()
                    socket.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 2_000)
                    socket.soTimeout = 2_000
                    val writer = PrintWriter(socket.getOutputStream(), true)
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                    val reply = if (token != null) {
                        writer.println("AUTH $token")
                        if (reader.readLine() == "OK") {
                            writer.println("PING")
                            reader.readLine()
                        } else {
                            null
                        }
                    } else {
                        writer.println("PING")
                        reader.readLine()
                    }
                    runCatching { socket.close() }
                    reply == "OK"
                } catch (t: Throwable) {
                    Log.w(TAG, "ping failed", t)
                    false
                }
                Log.i(TAG, "ping=$ok")
            }

            "serve" -> {
                val port = args.getOrNull(1)?.toIntOrNull() ?: DEFAULT_PORT
                val token = args.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
                val server = ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))
                Log.i(TAG, "serving on 127.0.0.1:$port uid=${android.system.Os.getuid()} auth=${token != null}")
                while (true) {
                    val socket = server.accept()
                    try {
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        val writer = PrintWriter(socket.getOutputStream(), true)
                        var authenticated = token == null
                        var firstLine = true
                        while (true) {
                            val line = reader.readLine() ?: break
                            // A configured token must be presented as the first line.
                            if (firstLine) {
                                firstLine = false
                                if (line.startsWith("AUTH ")) {
                                    val supplied = line.substring(5).trim()
                                    if (token == null || supplied == token) {
                                        authenticated = true
                                        writer.println("OK")
                                        continue
                                    }
                                    writer.println("ERR auth")
                                    break
                                }
                            }
                            if (!authenticated) {
                                writer.println("ERR auth")
                                break
                            }
                            // Split only on the first space: recording paths may contain
                            // spaces (contact names such as "John Doe").
                            val separator = line.indexOf(' ')
                            val command = if (separator < 0) line else line.substring(0, separator)
                            val argument = if (separator < 0) "" else line.substring(separator + 1)
                            val response = when (command) {
                                "PING" -> "OK"
                                "START" -> {
                                    if (argument.isBlank()) "ERR bad_start"
                                    else if (start(argument)) "OK" else "ERR start_failed"
                                }
                                "STOP" -> {
                                    stop()
                                    "OK"
                                }
                                "EXIT" -> {
                                    stop()
                                    writer.println("OK")
                                    return
                                }
                                else -> "ERR unknown"
                            }
                            writer.println(response)
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "client error", t)
                    } finally {
                        runCatching { socket.close() }
                    }
                }
            }
        }
    }

    @Synchronized
    private fun start(path: String): Boolean {
        if (record != null) stop()

        val format = AudioFormat.ENCODING_PCM_16BIT
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, format)
        if (min <= 0) {
            Log.e(TAG, "invalid buffer size $min")
            return false
        }
        val bufferSize = maxOf(min * 4, 64 * 1024)

        // Fallback chain: VOICE_CALL (internal uplink+downlink) -> VOICE_COMMUNICATION -> VOICE_RECOGNITION.
        val audioSources = linkedMapOf(
            "VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL,
            "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION
        )

        var selectedName: String? = null
        var selectedRecord: AudioRecord? = null
        for ((name, source) in audioSources) {
            try {
                val r = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_STEREO,
                    format,
                    bufferSize
                )
                if (r.state == AudioRecord.STATE_INITIALIZED) {
                    selectedName = name
                    selectedRecord = r
                    break
                }
                Log.w(TAG, "Audio source $name not initialized (state=${r.state}), trying next")
                runCatching { r.release() }
            } catch (t: Throwable) {
                Log.w(TAG, "Audio source $name failed, trying next", t)
            }
        }

        val r = selectedRecord
        if (r == null || selectedName == null) {
            Log.e(TAG, "Unable to start capture: no audio source succeeded")
            return false
        }

        return try {
            val raw = File(RAW_PATH)
            val stream = FileOutputStream(raw)
            stopping = false
            totalBytes = 0
            currentPath = path
            r.startRecording()
            rawOutput = stream
            record = r
            captureThread = Thread {
                val buffer = ByteArray(bufferSize)
                try {
                    while (!stopping) {
                        val read = r.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            stream.write(buffer, 0, read)
                            totalBytes += read
                        } else if (read < 0) {
                            Log.w(TAG, "capture read error $read")
                            break
                        }
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "capture loop failed", t)
                }
            }.apply {
                name = "call-capture"
                start()
            }
            Log.i(TAG, "recording started: source=$selectedName sampleRate=$SAMPLE_RATE channels=$CHANNELS bits=$BITS path=$path")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "start failed (source=$selectedName)", t)
            runCatching { r.release() }
            record = null
            runCatching { rawOutput?.close() }
            rawOutput = null
            currentPath = null
            false
        }
    }

    @Synchronized
    private fun stop() {
        val r = record ?: return
        stopping = true
        try {
            r.stop()
        } catch (t: Throwable) {
            Log.w(TAG, "AudioRecord.stop failed", t)
        }
        runCatching { captureThread?.join(3_000) }
        captureThread = null
        runCatching { rawOutput?.flush() }
        runCatching { rawOutput?.close() }
        rawOutput = null
        runCatching { r.release() }
        record = null

        currentPath?.let { path ->
            runCatching { finalizeConversation(path) }
                .onFailure { Log.e(TAG, "finalization failed", it) }
        }
        runCatching { File(RAW_PATH).delete() }
        currentPath = null
        Log.i(TAG, "recording stopped: $totalBytes raw bytes")
    }

    /** Builds a clean mono conversation track from the raw stereo capture. */
    private fun finalizeConversation(targetPath: String) {
        val raw = File(RAW_PATH)
        if (!raw.exists() || totalBytes < 4) {
            Log.w(TAG, "no PCM data to finalize")
            return
        }

        val frames = totalBytes / 4

        // Pass 1: measure per-channel levels on DC-corrected signal to choose a mix strategy.
        var sum0 = 0.0
        var sum1 = 0.0
        var peak0 = 0
        var peak1 = 0
        var x0Prev = 0.0
        var y0Prev = 0.0
        var x1Prev = 0.0
        var y1Prev = 0.0
        forEachFrame(raw) { left, right ->
            val l = left.toDouble()
            val r = right.toDouble()
            // DC blocker (1st-order high-pass) for accurate level measurement
            val y0 = l - x0Prev + HPF_R * y0Prev
            x0Prev = l; y0Prev = y0
            val y1 = r - x1Prev + HPF_R * y1Prev
            x1Prev = r; y1Prev = y1
            sum0 += y0 * y0
            sum1 += y1 * y1
            val a0 = abs(y0.toInt())
            val a1 = abs(y1.toInt())
            if (a0 > peak0) peak0 = a0
            if (a1 > peak1) peak1 = a1
        }
        val rms0 = sqrt(sum0 / frames.coerceAtLeast(1))
        val rms1 = sqrt(sum1 / frames.coerceAtLeast(1))

        // Mix weights: preserve both sides. If one channel is effectively dead, use the other.
        // If both carry signal (typical VOICE_CALL stereo), average them to avoid the
        // combing artifacts caused by per-sample channel switching.
        val dead0 = rms0 < 60 && peak0 < 250
        val dead1 = rms1 < 60 && peak1 < 250
        val (w0, w1) = when {
            dead0 && !dead1 -> 0.0 to 1.0
            dead1 && !dead0 -> 1.0 to 0.0
            rms0 > 0 && rms1 > 0 -> {
                // Slight bias toward the louder channel but never drop the quieter one.
                val total = rms0 + rms1
                val a = (rms0 / total).coerceIn(0.35, 0.65)
                if (rms0 >= rms1) a to (1.0 - a) else (1.0 - a) to a
            }
            else -> 0.5 to 0.5
        }
        Log.i(
            TAG,
            "ch0 rms=${rms0.toInt()}(${db(rms0)}) peak=$peak0 " +
                "ch1 rms=${rms1.toInt()}(${db(rms1)}) peak=$peak1 mix=${"%.2f".format(w0)}/${"%.2f".format(w1)}"
        )

        // Pass 2: DC-block -> mix -> AGC/noise-gate -> soft-limit -> write mono WAV.
        val frameSize = 960 // 20 ms at 48 kHz
        val frame = DoubleArray(frameSize)
        var filled = 0
        var smoothGain = 1.0
        // reset HPF state for pass 2
        x0Prev = 0.0; y0Prev = 0.0; x1Prev = 0.0; y1Prev = 0.0

        val out = FileOutputStream(File(targetPath))
        out.use { stream ->
            stream.write(WavWriter.header(frames * 2, SAMPLE_RATE, 1, BITS))
            val bytes = ByteArray(8192 * 2)
            var written = 0

            fun emit(sample: Int) {
                val s = sample.coerceIn(-32768, 32767)
                bytes[written++] = (s and 0xff).toByte()
                bytes[written++] = ((s shr 8) and 0xff).toByte()
                if (written == bytes.size) {
                    stream.write(bytes)
                    written = 0
                }
            }

            fun softLimit(x: Double): Int {
                // Linear up to TARGET_PEAK, then gentle compression with ample headroom.
                val limit = TARGET_PEAK.toDouble()
                val ceiling = 24_000.0
                val ax = abs(x)
                val shaped = if (ax <= limit) ax
                else limit + (ceiling - limit) * ((ax - limit) / (ax - limit + 3000.0))
                val signed = if (x >= 0) shaped else -shaped
                return signed.toInt().coerceIn(-32768, 32767)
            }

            fun processFrame() {
                if (filled == 0) return
                var peak = 0.0
                var sumSq = 0.0
                for (i in 0 until filled) {
                    val v = frame[i]
                    val a = abs(v)
                    if (a > peak) peak = a
                    sumSq += v * v
                }
                val rms = sqrt(sumSq / filled)

                // Target gain based on RMS, capped by peak headroom.
                val desired = when {
                    rms < 1.0 -> 1.0
                    else -> {
                        val byRms = TARGET_RMS / rms
                        val byPeak = if (peak > 0) (TARGET_PEAK / peak) else MAX_GAIN
                        min(byRms, byPeak).coerceIn(MIN_GAIN, MAX_GAIN)
                    }
                }
                // Smooth gain: fast attack (reduce) / slow release (recover)
                val alpha = if (desired < smoothGain) ATTACK else RELEASE
                smoothGain += (desired - smoothGain) * alpha

                // Noise gate: attenuate very quiet frames instead of hard-muting.
                val gate = when {
                    rms < NOISE_RMS * 0.5 -> GATE_FLOOR
                    rms < NOISE_RMS -> GATE_FLOOR + (1.0 - GATE_FLOOR) * ((rms - NOISE_RMS * 0.5) / (NOISE_RMS * 0.5))
                    else -> 1.0
                }

                for (i in 0 until filled) {
                    emit(softLimit(frame[i] * smoothGain * gate))
                }
                filled = 0
            }

            forEachFrame(raw) { left, right ->
                val l = left.toDouble()
                val r = right.toDouble()
                // DC blocker per channel
                val y0 = l - x0Prev + HPF_R * y0Prev
                x0Prev = l; y0Prev = y0
                val y1 = r - x1Prev + HPF_R * y1Prev
                x1Prev = r; y1Prev = y1

                var mixed = y0 * w0 + y1 * w1
                // If one side is dominant in this moment but both channels are active,
                // keep a floor of the other to avoid losing a quiet talker.
                if (!dead0 && !dead1) {
                    val a0 = abs(y0)
                    val a1 = abs(y1)
                    if (a0 > a1 * 4 && a0 > 400) {
                        mixed = y0 * 0.85 + y1 * 0.15
                    } else if (a1 > a0 * 4 && a1 > 400) {
                        mixed = y0 * 0.15 + y1 * 0.85
                    }
                }
                frame[filled++] = mixed
                if (filled == frameSize) processFrame()
            }
            processFrame()
            if (written > 0) stream.write(bytes, 0, written)
            stream.flush()
        }
        Log.i(TAG, "finalized mono conversation with AGC: $frames frames gainEnd=${"%.2f".format(smoothGain)}")
    }

    private inline fun forEachFrame(file: File, action: (Int, Int) -> Unit) {
        FileInputStream(file).use { input ->
            val chunk = ByteArray(65_536)
            var carry = ByteArray(0)
            while (true) {
                val read = input.read(chunk)
                if (read <= 0) break
                val data = if (carry.isEmpty()) chunk.copyOf(read)
                else carry + chunk.copyOf(read)
                val usable = (data.size / 4) * 4
                var i = 0
                while (i < usable) {
                    val left = (data[i].toInt() and 0xff) or ((data[i + 1].toInt() and 0xff) shl 8)
                    val right = (data[i + 2].toInt() and 0xff) or ((data[i + 3].toInt() and 0xff) shl 8)
                    action(
                        if (left > 32767) left - 65536 else left,
                        if (right > 32767) right - 65536 else right
                    )
                    i += 4
                }
                carry = data.copyOfRange(usable, data.size)
            }
        }
    }

    private fun db(value: Double): String =
        if (value <= 0.0) "-inf" else "${(20 * kotlin.math.log10(value / 32768)).toInt()}dB"

    private const val TAG = "ShizuRecorder.Shell"
    const val DEFAULT_PORT = 27641
}
