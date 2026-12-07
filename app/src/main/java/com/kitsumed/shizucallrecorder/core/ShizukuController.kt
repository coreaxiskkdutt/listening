package com.kitsumed.shizucallrecorder.core

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.kitsumed.shizucallrecorder.BuildConfig
import com.kitsumed.shizucallrecorder.aidl.IRecorderService
import com.kitsumed.shizucallrecorder.service.CallMonitorService
import com.kitsumed.shizucallrecorder.service.UserService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

/**
 * Single owner of the Shizuku binder, the privileged user service and the
 * foreground monitor. No settings, no preferences screen, no extra toggles.
 */
object ShizukuController {

    enum class Status { DISCONNECTED, REQUESTING, ACTIVE }

    /** PRIVILEGED = full call audio; MIC = speakerphone/microphone fallback. */
    enum class CaptureMode { PRIVILEGED, MIC }

    private val _status = MutableStateFlow(Status.DISCONNECTED)
    val status: StateFlow<Status> = _status

    private val _captureMode = MutableStateFlow(CaptureMode.MIC)
    val captureMode: StateFlow<CaptureMode> = _captureMode

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording

    private lateinit var app: Application
    private var initialized = false
    private var userService: IRecorderService? = null
    private var bound = false
    private var permissionRequested = false
    private var hostActivity: Activity? = null
    private var bridgeWatcher: Thread? = null

    private val requestPermissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode != Constants.REQ_SHIZUKU) return@OnRequestPermissionResultListener
            permissionRequested = false
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                onPermissionGranted()
            } else {
                // Shizuku is optional: denial must still arm the microphone fallback.
                _status.value = Status.ACTIVE
                refreshCaptureMode()
                startMonitor()
            }
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { onBinderAvailable() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        userService = null
        bound = false
        permissionRequested = false
        _status.value = Status.ACTIVE  // microphone fallback is always available
        refreshCaptureMode()
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            userService = IRecorderService.Stub.asInterface(binder)
            bound = true
            runCatching { userService?.initialize(app.packageName) }
            _status.value = Status.ACTIVE
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            bound = false
            _status.value = Status.ACTIVE  // microphone fallback
            refreshCaptureMode()
        }
    }

    fun init(application: Application) {
        if (initialized) return
        initialized = true
        app = application
        ShellBridge.configure(application)
        runCatching {
            Shizuku.addBinderReceivedListener(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(requestPermissionResultListener)
        }
        if (Shizuku.pingBinder()) onBinderAvailable()
        startBridgeWatcher()
    }

    /** The ADB shell bridge is the primary capture path; poll it in the background. */
    private fun startBridgeWatcher() {
        if (bridgeWatcher != null) return
        bridgeWatcher = Thread {
            while (true) {
                val was = ShellBridge.connected.value
                val now = ShellBridge.pingOnce()
                if (now != was) {
                    if (now) {
                        _status.value = Status.ACTIVE
                        startMonitor()
                    } else if (!shizukuActive()) {
                        _status.value = Status.DISCONNECTED
                    }
                    refreshCaptureMode()
                    Log.i(TAG, "ADB shell bridge connected=$now")
                }
                Thread.sleep(2_000)
            }
        }.apply {
            isDaemon = true
            name = "shell-bridge-watcher"
            start()
        }
    }

    private fun shizukuActive(): Boolean = bound && Shizuku.pingBinder() &&
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    private fun refreshCaptureMode() {
        _captureMode.value = if (ShellBridge.connected.value || shizukuActive()) {
            CaptureMode.PRIVILEGED
        } else {
            CaptureMode.MIC
        }
    }

    fun onActivityResume(activity: Activity) {
        hostActivity = activity
        if (!Shizuku.pingBinder()) {
            // No Shizuku: use the ADB bridge if present, otherwise microphone mode.
            _status.value = Status.ACTIVE
            refreshCaptureMode()
            startMonitor()
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            onPermissionGranted()
        } else {
            requestShizukuPermission()
        }
    }

    fun onActivityPause(activity: Activity) {
        if (hostActivity === activity) hostActivity = null
    }

    /** Single-tap reconnect from the status card. */
    fun retry() {
        if (ShellBridge.ping()) {
            _status.value = Status.ACTIVE
            refreshCaptureMode()
            startMonitor()
            return
        }
        if (!Shizuku.pingBinder()) {
            _status.value = Status.ACTIVE  // microphone fallback
            refreshCaptureMode()
            startMonitor()
            return
        }
        permissionRequested = false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            onPermissionGranted()
        } else {
            requestShizukuPermission()
        }
    }

    private fun onBinderAvailable() {
        if (!Shizuku.pingBinder()) return
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            onPermissionGranted()
        } else if (hostActivity != null) {
            requestShizukuPermission()
        }
    }

    private fun requestShizukuPermission() {
        if (permissionRequested) return
        permissionRequested = true
        _status.value = Status.REQUESTING
        runCatching { Shizuku.requestPermission(Constants.REQ_SHIZUKU) }
            .onFailure {
                permissionRequested = false
                _status.value = Status.ACTIVE  // microphone fallback
                refreshCaptureMode()
                startMonitor()
            }
    }

    private fun onPermissionGranted() {
        permissionRequested = false
        _status.value = Status.ACTIVE
        refreshCaptureMode()
        bindUserService()
        startMonitor()
    }

    fun bindUserService() {
        if (bound || !initialized) return
        if (!Shizuku.pingBinder()) return
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return

        val args = Shizuku.UserServiceArgs(
            ComponentName(app.packageName, UserService::class.java.name)
        )
            .processNameSuffix("privileged")
            .daemon(false)
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
        runCatching { Shizuku.bindUserService(args, connection) }
    }

    fun privilegedService(): IRecorderService? {
        if (!bound) bindUserService()
        return userService
    }

    fun startMonitor(context: Context = app) {
        if (!isMasterEnabled(context)) return
        runCatching {
            ContextCompat.startForegroundService(
                context.applicationContext,
                Intent(context.applicationContext, CallMonitorService::class.java)
            )
        }
    }

    fun stopMonitor() {
        runCatching { app.stopService(Intent(app, CallMonitorService::class.java)) }
    }

    fun setMasterEnabled(enabled: Boolean) {
        app.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(Constants.PREF_MASTER_ENABLED, enabled)
            .apply()
        if (enabled) {
            startMonitor()
        } else {
            runCatching { privilegedService()?.stopRecording() }
            setRecording(false)
            stopMonitor()
        }
    }

    fun isMasterEnabled(): Boolean = isMasterEnabled(app)

    private fun isMasterEnabled(context: Context): Boolean =
        context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(Constants.PREF_MASTER_ENABLED, true)

    fun setRecording(recording: Boolean) {
        _isRecording.value = recording
    }

    fun applicationContext(): Context = app

    private const val TAG = "ShizuRecorder.Controller"
}
