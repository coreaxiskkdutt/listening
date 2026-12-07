@file:Suppress("DEPRECATION")

package com.kitsumed.shizucallrecorder.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Environment
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.provider.MediaStore
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kitsumed.shizucallrecorder.MainActivity
import com.kitsumed.shizucallrecorder.R
import com.kitsumed.shizucallrecorder.core.Constants
import com.kitsumed.shizucallrecorder.core.ContactResolver
import com.kitsumed.shizucallrecorder.core.MicRecorder
import com.kitsumed.shizucallrecorder.core.RecordingsRepository
import com.kitsumed.shizucallrecorder.core.ShellBridge
import com.kitsumed.shizucallrecorder.core.ShizukuController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Always-on foreground monitor. Starts a privileged capture on every call. */
@Suppress("DEPRECATION")
class CallMonitorService : Service() {

    private val telephonyManager: TelephonyManager by lazy {
        getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    }
    private val powerManager: PowerManager by lazy {
        getSystemService(Context.POWER_SERVICE) as PowerManager
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var currentNumber: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private var recording = false
    @Volatile private var callActive = false
    private var usingBridge = false
    private var usingMic = false
    private var previousSpeaker = false
    private var speakerChanged = false
    private var pendingUri: Uri? = null
    private var pendingDescriptor: ParcelFileDescriptor? = null

    private val retryRunnable = Runnable {
        if (callActive && !recording) startCallRecording(currentNumber)
    }

    private val phoneStateListener = object : PhoneStateListener() {
        @Deprecated("Use TelephonyCallback on API 31+")
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            Log.i(TAG, "call state=$state number=$phoneNumber")
            when (state) {
                TelephonyManager.CALL_STATE_RINGING -> currentNumber = phoneNumber
                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    callActive = true
                    startCallRecording(phoneNumber ?: currentNumber)
                }
                TelephonyManager.CALL_STATE_IDLE -> {
                    callActive = false
                    handler.removeCallbacks(retryRunnable)
                    stopCallRecording()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification(getString(R.string.notification_monitoring))
        // Android 14+ grants the phoneCall FGS type only to the default dialer and
        // forbids starting a microphone-type FGS from BOOT_COMPLETED while-in-use.
        // Both attempts are guarded so a blocked start can never crash the process.
        val foregroundStarted = try {
            startForeground(
                Constants.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
            )
            true
        } catch (t: Throwable) {
            Log.i(TAG, "combined FGS types unavailable (${t.javaClass.simpleName}); retrying with microphone")
            try {
                startForeground(
                    Constants.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
                true
            } catch (t2: Throwable) {
                Log.e(TAG, "Cannot start foreground service", t2)
                false
            }
        }
        if (!foregroundStarted) {
            stopSelf()
            return
        }
        runCatching {
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
        }.onFailure { Log.w(TAG, "Phone state listener unavailable", it) }
        ShizukuController.bindUserService()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ShizukuController.isMasterEnabled()) {
            stopCallRecording()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): Nothing? = null

    override fun onDestroy() {
        runCatching {
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
        }
        callActive = false
        handler.removeCallbacks(retryRunnable)
        stopCallRecording()
        super.onDestroy()
    }

    private fun retrySoon() {
        if (!callActive || recording) return
        handler.removeCallbacks(retryRunnable)
        handler.postDelayed(retryRunnable, 500)
    }

    private fun startCallRecording(number: String?) {
        if (recording || !ShizukuController.isMasterEnabled()) return
        currentNumber = number

        // Selection order: ADB shell (full duplex) -> Shizuku -> microphone.
        val bridgeReady = ShellBridge.ping()
        val service = if (bridgeReady) null else ShizukuController.privilegedService()
        val micMode = !bridgeReady && service == null
        if (micMode && ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "microphone permission missing")
            updateNotification(getString(R.string.notification_failed))
            return
        }

        val label = ContactResolver.safeName(ContactResolver.resolve(this, number))
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        // Shell bridge + mic fallback write WAV (PCM 16-bit). Shizuku MediaRecorder path writes M4A/AAC.
        val useM4a = !bridgeReady && !micMode
        val ext = if (useM4a) "m4a" else "wav"
        val mime = if (useM4a) "audio/mp4" else "audio/wav"
        val fileName = "${label}_$stamp.$ext"

        // MediaStore owns the file; the shell process writes to its path directly.
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(
                MediaStore.Audio.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_MUSIC}/CallRecordings"
            )
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = runCatching {
            contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull()
        if (uri == null) {
            updateNotification(getString(R.string.notification_failed))
            return
        }

        var descriptor: ParcelFileDescriptor? = null
        val started: Boolean
        usingBridge = false
        usingMic = false
        if (bridgeReady) {
            started = ShellBridge.start(pathOf(uri, fileName))
            usingBridge = started
        } else if (micMode) {
            started = MicRecorder.start(this, uri)
            usingMic = started
        } else {
            descriptor = runCatching { contentResolver.openFileDescriptor(uri, "w") }.getOrNull()
            started = descriptor != null && runCatching {
                service!!.startRecording(descriptor, Constants.BIT_RATE, Constants.SAMPLE_RATE)
            }.getOrDefault(false)
        }

        if (started) {
            recording = true
            if (usingMic) enableSpeakerphone()
            pendingUri = uri
            pendingDescriptor = descriptor
            currentNumber = number
            ShizukuController.setRecording(true)
            acquireWakeLock()
            val text = getString(
                if (micMode) R.string.notification_recording_mic else R.string.notification_recording,
                label
            )
            updateNotification(text)
            RecordingsRepository.notifyChanged()
        } else {
            runCatching { descriptor?.close() }
            runCatching { MicRecorder.stop() }
            runCatching { contentResolver.delete(uri, null, null) }
            usingBridge = false
            usingMic = false
            Log.w(TAG, "capture refused to start (bridge=$bridgeReady mic=$micMode)")
            updateNotification(getString(R.string.notification_failed))
            retrySoon()
        }
    }

    private fun enableSpeakerphone() {
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        previousSpeaker = manager.isSpeakerphoneOn
        runCatching {
            manager.isSpeakerphoneOn = true
            speakerChanged = true
            Log.i(TAG, "speakerphone enabled for microphone capture")
        }.onFailure { Log.w(TAG, "cannot enable speakerphone", it) }
    }

    private fun restoreSpeakerphone() {
        if (!speakerChanged) return
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching { manager.isSpeakerphoneOn = previousSpeaker }
        speakerChanged = false
    }

    private fun pathOf(uri: Uri, fileName: String): String {
        val stored = contentResolver.query(
            uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (index >= 0) cursor.getString(index) else null
            } else null
        }
        return stored ?: File(RecordingsRepository.directory(), fileName).absolutePath
    }

    private fun stopCallRecording() {
        if (!recording) return
        var discard = false
        when {
            usingBridge -> runCatching { ShellBridge.stop() }
            usingMic -> {
                val usable = runCatching { MicRecorder.stop() }.getOrDefault(false)
                restoreSpeakerphone()
                if (!usable) {
                    discard = true
                    updateNotification(getString(R.string.notification_failed))
                }
            }
            else -> runCatching { ShizukuController.privilegedService()?.stopRecording() }
        }
        runCatching { pendingDescriptor?.close() }

        // Never publish an empty header-only file: a failed finalize/stop would
        // otherwise leave a 0-byte "recording" in the library.
        if (!discard) {
            val size = pendingUri?.let { uri ->
                runCatching {
                    contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                }.getOrNull()
            }
            if (size != null && size <= 44) {
                discard = true
                updateNotification(getString(R.string.notification_failed))
            }
        }

        if (discard) {
            pendingUri?.let { runCatching { contentResolver.delete(it, null, null) } }
        } else {
            pendingUri?.let { uri ->
                runCatching {
                    contentResolver.update(
                        uri,
                        ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                        null,
                        null
                    )
                }
            }
        }
        pendingUri = null
        pendingDescriptor = null
        usingBridge = false
        usingMic = false
        recording = false
        ShizukuController.setRecording(false)
        releaseWakeLock()
        updateNotification(getString(R.string.notification_monitoring))
        RecordingsRepository.notifyChanged()
    }

    private fun acquireWakeLock() {
        if (wakeLock != null) return
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "${packageName}:call_recording"
        ).apply {
            setReferenceCounted(false)
            acquire(java.lang.Long.MAX_VALUE)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { runCatching { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.CHANNEL_ID,
                getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String) =
        NotificationCompat.Builder(this, Constants.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun updateNotification(text: String) {
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(Constants.NOTIFICATION_ID, buildNotification(text))
        }
    }

    private companion object {
        const val TAG = "ShizuRecorder.Monitor"
    }
}
