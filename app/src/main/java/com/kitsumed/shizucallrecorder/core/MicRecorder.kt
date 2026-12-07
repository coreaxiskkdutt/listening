package com.kitsumed.shizucallrecorder.core

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Zero-setup fallback recorder. Runs in the app process with the ordinary
 * RECORD_AUDIO permission, capturing whatever the microphone hears (best with
 * the call on speakerphone). No ADB, root, Shizuku or Developer options needed.
 *
 * PCM is buffered in app-private storage; on stop it is enhanced (DC removal,
 * noise gate, automatic gain control, soft limiter) and written as a WAV through
 * MediaStore, because shared-storage FDs cannot be seeked reliably.
 */
object MicRecorder {

    private const val SAMPLE_RATE = 48_000
    private const val CHANNELS = 1
    private const val BITS = 16

    // Enhancement targets (tuned for speakerphone mic capture)
    private const val TARGET_RMS = 2_200.0
    private const val TARGET_PEAK = 14_000
    private const val MAX_GAIN = 8.0
    private const val MIN_GAIN = 0.20
    private const val NOISE_RMS = 220.0
    private const val GATE_FLOOR = 0.05
    private const val ATTACK = 0.20
    private const val RELEASE = 0.01
    private const val HPF_R = 0.995

    @Volatile
    private var stopping = false
    private var record: AudioRecord? = null
    private var rawOutput: FileOutputStream? = null
    private var rawFile: File? = null
    private var thread: Thread? = null
    private var totalBytes = 0
    private var maxSample = 0
    private var context: Context? = null
    private var uri: Uri? = null

    val isRecording: Boolean get() = record != null

    @Synchronized
    fun start(context: Context, uri: Uri): Boolean {
        if (record != null) stop()

        val format = AudioFormat.ENCODING_PCM_16BIT
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, format)
        if (min <= 0) {
            Log.e(TAG, "invalid buffer size $min")
            return false
        }
        val bufferSize = maxOf(min * 4, 32 * 1024)

        // This recorder only runs unprivileged, so MIC must come first: it is the
        // source that actually hears the speakerphone. VOICE_CALL is intentionally
        // omitted because a normal app can never reach the telephony stream.
        val audioSources = linkedMapOf(
            "MIC" to MediaRecorder.AudioSource.MIC,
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
                    AudioFormat.CHANNEL_IN_MONO,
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
            val temp = File(context.cacheDir, "mic_capture.pcm")
            if (temp.exists()) runCatching { temp.delete() }
            val pcm = FileOutputStream(temp)
            stopping = false
            totalBytes = 0
            maxSample = 0
            this.context = context.applicationContext
            this.uri = uri
            rawFile = temp
            rawOutput = pcm
            r.startRecording()
            record = r
            thread = Thread {
                val buffer = ByteArray(bufferSize)
                try {
                    while (!stopping) {
                        val read = r.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            pcm.write(buffer, 0, read)
                            totalBytes += read
                            for (i in 0 until read step 2) {
                                val sample = (buffer[i].toInt() and 0xff) or
                                    ((buffer[i + 1].toInt() and 0xff) shl 8)
                                val signed = if (sample > 32767) sample - 65536 else sample
                                if (abs(signed) > maxSample) maxSample = abs(signed)
                            }
                        } else if (read < 0) {
                            Log.w(TAG, "microphone read error $read")
                            break
                        }
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "microphone capture loop failed", t)
                }
            }.apply {
                name = "mic-capture"
                start()
            }
            Log.i(TAG, "microphone recording started: source=$selectedName sampleRate=$SAMPLE_RATE channels=$CHANNELS bits=$BITS")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "microphone start failed (source=$selectedName)", t)
            runCatching { r.release() }
            record = null
            runCatching { rawOutput?.close() }
            rawOutput = null
            runCatching { rawFile?.delete() }
            rawFile = null
            this.uri = null
            this.context = null
            false
        }
    }

    /** Returns false when the microphone was muted (common during calls). */
    @Synchronized
    fun stop(): Boolean {
        val r = record ?: return false
        stopping = true
        try {
            r.stop()
        } catch (t: Throwable) {
            Log.w(TAG, "AudioRecord.stop failed", t)
        }
        runCatching { thread?.join(2_000) }
        thread = null
        runCatching { rawOutput?.flush() }
        runCatching { rawOutput?.close() }
        rawOutput = null

        val bytes = totalBytes
        val usable = maxSample >= 120 && bytes > 44
        if (!usable) Log.w(TAG, "microphone was silent; no file will be published")
        val target = uri
        val ctx = context
        if (usable && target != null && ctx != null) {
            runCatching { writeEnhancedWav(ctx, target, rawFile, bytes) }
                .onFailure { Log.e(TAG, "failed to finalize WAV", it) }
        }
        runCatching { rawFile?.delete() }
        runCatching { r.release() }
        record = null
        rawFile = null
        uri = null
        context = null
        Log.i(TAG, "microphone recording stopped: $bytes bytes usable=$usable")
        return usable
    }

    /**
     * Reads the raw mono PCM capture, applies DC removal + noise gate + AGC + soft
     * limiting, and writes a clean WAV to MediaStore. This makes speakerphone
     * recordings significantly clearer and more consistent in loudness.
     */
    private fun writeEnhancedWav(context: Context, target: Uri, source: File?, totalBytes: Int) {
        if (source == null || !source.exists()) return
        val frames = totalBytes / 2
        if (frames <= 0) return

        // Pass 1: measure DC offset and signal level for logging / sanity.
        var sumSq = 0.0
        var peak = 0
        var dc = 0.0
        forEachSample(source) { s ->
            dc += s
            val a = abs(s)
            if (a > peak) peak = a
            sumSq += s.toDouble() * s
        }
        val mean = dc / frames
        val rms = sqrt(sumSq / frames)
        Log.i(TAG, "mic levels rms=${rms.toInt()} peak=$peak dc=${mean.toInt()}")

        // Pass 2: enhance and write.
        context.contentResolver.openOutputStream(target, "w")?.use { out ->
            out.write(WavWriter.header(frames * 2, SAMPLE_RATE, CHANNELS, BITS))
            val frameSize = 960 // 20 ms
            val frame = DoubleArray(frameSize)
            var filled = 0
            var smoothGain = 1.0
            var xPrev = 0.0
            var yPrev = 0.0
            val bytes = ByteArray(8192)
            var written = 0

            fun emit(sample: Int) {
                val s = sample.coerceIn(-32768, 32767)
                bytes[written++] = (s and 0xff).toByte()
                bytes[written++] = ((s shr 8) and 0xff).toByte()
                if (written == bytes.size) {
                    out.write(bytes)
                    written = 0
                }
            }

            fun softLimit(x: Double): Int {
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
                var fPeak = 0.0
                var fSumSq = 0.0
                for (i in 0 until filled) {
                    val v = frame[i]
                    val a = abs(v)
                    if (a > fPeak) fPeak = a
                    fSumSq += v * v
                }
                val fRms = sqrt(fSumSq / filled)
                val desired = if (fRms < 1.0) 1.0 else {
                    val byRms = TARGET_RMS / fRms
                    val byPeak = if (fPeak > 0) (TARGET_PEAK / fPeak) else MAX_GAIN
                    min(byRms, byPeak).coerceIn(MIN_GAIN, MAX_GAIN)
                }
                val alpha = if (desired < smoothGain) ATTACK else RELEASE
                smoothGain += (desired - smoothGain) * alpha
                val gate = when {
                    fRms < NOISE_RMS * 0.5 -> GATE_FLOOR
                    fRms < NOISE_RMS -> GATE_FLOOR + (1.0 - GATE_FLOOR) * ((fRms - NOISE_RMS * 0.5) / (NOISE_RMS * 0.5))
                    else -> 1.0
                }
                for (i in 0 until filled) {
                    emit(softLimit(frame[i] * smoothGain * gate))
                }
                filled = 0
            }

            forEachSample(source) { s ->
                val x = s.toDouble()
                // DC blocker / high-pass to remove rumble and bias.
                val y = x - xPrev + HPF_R * yPrev
                xPrev = x
                yPrev = y
                frame[filled++] = y
                if (filled == frameSize) processFrame()
            }
            processFrame()
            if (written > 0) out.write(bytes, 0, written)
            out.flush()
        }
    }

    private inline fun forEachSample(file: File, action: (Int) -> Unit) {
        FileInputStream(file).use { input ->
            val chunk = ByteArray(32 * 1024)
            var carry = ByteArray(0)
            while (true) {
                val read = input.read(chunk)
                if (read <= 0) break
                val data = if (carry.isEmpty()) chunk.copyOf(read) else carry + chunk.copyOf(read)
                val usable = (data.size / 2) * 2
                var i = 0
                while (i < usable) {
                    val lo = data[i].toInt() and 0xff
                    val hi = data[i + 1].toInt() and 0xff
                    val sample = lo or (hi shl 8)
                    action(if (sample > 32767) sample - 65536 else sample)
                    i += 2
                }
                carry = data.copyOfRange(usable, data.size)
            }
        }
    }

    private const val TAG = "ShizuRecorder.Mic"
}
