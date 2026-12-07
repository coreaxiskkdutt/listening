package com.kitsumed.shizucallrecorder.service

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.Log
import androidx.annotation.Keep
import com.kitsumed.shizucallrecorder.aidl.IRecorderService

/**
 * Runs inside Shizuku's process as UID 2000 (adb shell) or UID 0 (root).
 * This is the only component that touches the low-level audio capture path:
 * VOICE_CALL gives uplink + downlink; wideband AAC/M4A preserves clarity.
 */
class UserService() : IRecorderService.Stub() {

    private var context: Context? = null
    private var recorder: MediaRecorder? = null
    private var output: ParcelFileDescriptor? = null
    private var started = false

    /** Shizuku API v13 passes a package Context when this constructor exists. */
    @Keep
    constructor(context: Context) : this() {
        this.context = context
    }

    override fun destroy() {
        stopRecordingInternal()
        System.exit(0)
    }

    override fun initialize(packageName: String): Int {
        if (!packageName.matches(Regex("[A-Za-z0-9_.]+"))) return 0

        val permissions = arrayOf(
            "android.permission.RECORD_AUDIO",
            "android.permission.READ_PHONE_STATE",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_CONTACTS",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.READ_MEDIA_AUDIO",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.CAPTURE_AUDIO_OUTPUT"
        )
        val commands = mutableListOf<String>()
        permissions.forEach { commands += "pm grant $packageName $it" }
        commands += "dumpsys deviceidle whitelist +$packageName"

        var succeeded = 0
        for (command in commands) {
            try {
                val process = Runtime.getRuntime().exec(command)
                process.inputStream.bufferedReader().use { it.readText() }
                process.errorStream.bufferedReader().use { it.readText() }
                if (process.waitFor() == 0) succeeded++
            } catch (t: Throwable) {
                Log.w(TAG, "Command failed: $command", t)
            }
        }
        Log.i(TAG, "initialize: $succeeded/${commands.size} commands succeeded, uid=${Os.getuid()}")
        return succeeded
    }

    @Synchronized
    override fun startRecording(
        output: ParcelFileDescriptor?,
        bitRate: Int,
        sampleRate: Int
    ): Boolean {
        if (recorder != null || output == null) return false

        val uid = runCatching { Os.getuid() }.getOrDefault(-1)
        val privileged = uid == 0 || uid == 2000
        Log.i(TAG, "startRecording: uid=$uid privileged=$privileged contextBound=${context != null}")
        if (!privileged) {
            Log.w(TAG, "Privileged capture context not detected; VOICE_CALL may be restricted")
        }

        val audioSources = linkedMapOf(
            "VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL,
            "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION
        )

        val targetBitRate = if (bitRate > 0) bitRate else 128_000
        val targetSampleRate = if (sampleRate > 0) sampleRate else 44_100

        for ((name, source) in audioSources) {
            var r: MediaRecorder? = null
            try {
                val ctx = context
                r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ctx != null) {
                    MediaRecorder(ctx)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }

                r.setAudioSource(source)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(targetBitRate)
                r.setAudioSamplingRate(targetSampleRate)
                r.setAudioChannels(1)
                r.setOutputFile(output.fileDescriptor)
                r.prepare()
                r.start()

                recorder = r
                this.output = output
                started = true
                Log.i(TAG, "Recording started: source=$name sampleRate=$targetSampleRate bitRate=$targetBitRate format=MPEG_4/AAC")
                return true
            } catch (t: Throwable) {
                Log.w(TAG, "Audio source $name failed, trying next", t)
                runCatching { r?.reset() }
                runCatching { r?.release() }
            }
        }

        Log.e(TAG, "Unable to start capture: no audio source succeeded")
        recorder = null
        this.output = null
        started = false
        return false
    }

    @Synchronized
    override fun stopRecording() {
        stopRecordingInternal()
    }

    @Synchronized
    override fun isRecording(): Boolean = started

    private fun stopRecordingInternal() {
        val r = recorder ?: run {
            runCatching { output?.close() }
            output = null
            started = false
            return
        }
        try {
            if (started) r.stop()
        } catch (t: Throwable) {
            Log.w(TAG, "MediaRecorder.stop failed", t)
        } finally {
            try {
                r.reset()
            } catch (t: Throwable) {
                Log.w(TAG, "MediaRecorder.reset failed", t)
            }
            try {
                r.release()
            } catch (t: Throwable) {
                Log.w(TAG, "MediaRecorder.release failed", t)
            }
            runCatching { output?.close() }
            recorder = null
            output = null
            started = false
        }
        Log.i(TAG, "Recording stopped")
    }

    private companion object {
        const val TAG = "ShizuRecorder.UserService"
    }
}
