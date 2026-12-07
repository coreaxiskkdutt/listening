package com.kitsumed.shizucallrecorder.core

import android.Manifest
import android.os.Build

object Constants {
    const val REQ_SHIZUKU = 1001

    const val PREF_NAME = "call_recorder_prefs"
    const val PREF_MASTER_ENABLED = "master_enabled"

    // Wideband AAC defaults for privileged MediaRecorder capture (MPEG_4/AAC .m4a).
    const val BIT_RATE = 128_000
    const val SAMPLE_RATE = 44_100

    const val NOTIFICATION_ID = 100
    const val CHANNEL_ID = "call_monitor"

    /** Storage permissions differ by API level; only ask for what exists. */
    fun fallbackPermissions(): Array<String> {
        val common = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            common + arrayOf(
                Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            common + arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }
    }
}
